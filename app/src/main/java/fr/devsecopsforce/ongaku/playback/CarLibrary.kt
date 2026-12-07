// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.CarBrowser
import fr.devsecopsforce.ongaku.data.LibraryCache
import fr.devsecopsforce.ongaku.data.LibraryFilterStore
import fr.devsecopsforce.ongaku.data.PlayCounts
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.SmartLists
import fr.devsecopsforce.ongaku.data.toMediaItem
import fr.devsecopsforce.ongaku.ui.AppDataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * La bibliothèque vue depuis la voiture : traduit [CarBrowser] en éléments Media3, répond à la
 * recherche (y compris vocale) et transforme un choix fait dans la voiture en file de lecture.
 */
class CarLibrary(private val context: Context, private val scope: CoroutineScope) {

    private val labels by lazy {
        CarBrowser.Labels(
            favorites = context.getString(R.string.main_title_favorites),
            playlists = context.getString(R.string.library_tab_playlists),
            albums = context.getString(R.string.library_tab_albums),
            artists = context.getString(R.string.library_tab_artists),
            recent = context.getString(R.string.main_title_recent),
            more = context.getString(R.string.car_more),
            mostPlayed = context.getString(R.string.car_most_played),
            genres = context.getString(R.string.car_genres),
            rules = context.getString(R.string.car_rules),
            folders = context.getString(R.string.car_folders),
            unknownGenre = context.getString(R.string.car_unknown_genre),
        )
    }

    /** Derniers résultats de recherche, par demande : la voiture les relit page par page. */
    private val searches = RecentSearches<List<MediaItem>>(MAX_SEARCHES)

    /** Bibliothèque filtrée, gardée tant que la musique, le filtre, les données et le réglage n'ont pas changé. */
    private val sources = LastValueCache<CarBrowser.Source>()

    fun root(params: LibraryParams?): LibraryResult<MediaItem> =
        LibraryResult.ofItem(folder(CarBrowser.ROOT, context.getString(R.string.app_name)), params)

    fun children(parentId: String, page: Int, pageSize: Int, params: LibraryParams?) = load<LibraryResult<ImmutableList<MediaItem>>> {
        val nodes = CarBrowser.children(parentId, source(), labels)
            ?: return@load LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        LibraryResult.ofItemList(nodes.page(page, pageSize).map(::toMediaItem), params)
    }

    fun item(mediaId: String) = load<LibraryResult<MediaItem>> {
        if (mediaId == CarBrowser.ROOT) return@load root(null)
        val source = source()
        val node =
            CarBrowser.playFrom(mediaId, source)?.let { (tracks, index) ->
                CarBrowser.trackNode(mediaId.substringBeforeLast('#'), tracks[index])
            }
                ?: CarBrowser.folder(mediaId, source, labels)
                ?: return@load LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        LibraryResult.ofItem(toMediaItem(node), null)
    }

    fun search(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?) =
        load<LibraryResult<Void>> {
            val results = resultItems(query)
            searches[query] = results
            session.notifySearchResultChanged(browser, query, results.size, params)
            LibraryResult.ofVoid()
        }

    fun searchResult(query: String, page: Int, pageSize: Int, params: LibraryParams?) = load<LibraryResult<ImmutableList<MediaItem>>> {
        val results = searches[query] ?: resultItems(query)
        LibraryResult.ofItemList(results.page(page, pageSize), params)
    }

    /**
     * Éléments choisis dans la voiture, qui n'ont qu'un identifiant : un morceau lance tout son
     * dossier à partir de lui ; une demande vocale lance les résultats de la recherche ; une demande
     * vide (« mets de la musique ») reprend la dernière file.
     */
    fun resolve(items: List<MediaItem>) = load<MediaSession.MediaItemsWithStartPosition> {
        val item = items.singleOrNull() ?: throw IllegalArgumentException("un seul élément attendu")
        val source = source()
        val query = item.requestMetadata.searchQuery
        val mediaId = item.mediaId
        val (tracks, index) = when {
            mediaId.startsWith(SEARCH_PREFIX) && CarBrowser.parseTrackId(mediaId) != null -> {
                val (parent, trackId) = CarBrowser.parseTrackId(mediaId)!!
                val results = find(parent.removePrefix(SEARCH_PREFIX), source)
                results to results.indexOfFirst { it.id == trackId }.coerceAtLeast(0)
            }
            mediaId.isEmpty() && query != null ->
                if (query.isBlank()) return@load ResumeQueue.load(context) else find(query, source) to 0
            else -> CarBrowser.playFrom(mediaId, source)
                ?: CarBrowser.tracksOf(mediaId, source)?.let { it to 0 }
                ?: throw IllegalArgumentException("élément inconnu : $mediaId")
        }
        check(tracks.isNotEmpty()) { "rien à lire" }
        val queue = withContext(Dispatchers.Default) { tracks.map { it.toMediaItem() } }
        MediaSession.MediaItemsWithStartPosition(queue, index, C.TIME_UNSET)
    }

    /** La recherche parcourt toute la bibliothèque : hors du fil principal. */
    private suspend fun find(query: String, source: CarBrowser.Source) =
        withContext(Dispatchers.Default) { CarBrowser.search(query, source).take(MAX_RESULTS) }

    private suspend fun resultItems(query: String): List<MediaItem> =
        find(query, source()).map { toMediaItem(CarBrowser.trackNode(SEARCH_PREFIX + query, it)) }

    /**
     * Bibliothèque telle qu'affichée dans Ongaku (filtre compris), listes et favoris. Les listes et
     * favoris viennent de l'état en mémoire d'Ongaku, sans relire le fichier ; la bibliothèque n'est
     * refiltrée que si l'une de ses sources a changé.
     */
    private suspend fun source(): CarBrowser.Source = withContext(Dispatchers.IO) {
        val filter = LibraryFilterStore.get(context).state.value
        val tracks = LibraryCache.tracks(context)
        val data = AppDataRepository.get(context).loaded()
        val mergeFeaturing = PlaybackSettings(context).mergeFeaturing
        val playCounts = PlayCounts(context)
        val counts = playCounts.all()
        val lastPlayed = playCounts.lastPlayed()
        val smartSize = SmartLists.size(PlaybackSettings(context).smartListSize)
        sources.get(listOf(tracks, filter, data, mergeFeaturing, counts, lastPlayed, smartSize)) {
            CarBrowser.Source(tracks.filter(filter::matches), data, mergeFeaturing, counts, lastPlayed, smartSize)
        }
    }

    private fun <T> load(block: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(block())
            } catch (e: Exception) {
                result.setException(e)
            }
        }
        return result
    }

    private fun folder(id: String, title: String) = toMediaItem(CarBrowser.Node(id, title, browsable = true))

    private fun toMediaItem(node: CarBrowser.Node): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(node.title)
            .setArtist(node.subtitle.ifEmpty { null })
            .setIsBrowsable(node.browsable)
            .setIsPlayable(!node.browsable)
            .setArtworkUri(node.artworkUri)
            .setMediaType(if (node.browsable) MediaMetadata.MEDIA_TYPE_FOLDER_MIXED else MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        return MediaItem.Builder().setMediaId(node.id).setMediaMetadata(metadata).build()
    }

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> =
        if (page < 0 || pageSize <= 0) this else drop(page * pageSize).take(pageSize)

    private companion object {
        /** Assez pour une demande vocale ; une recherche trop large ne remplit pas la file de milliers de morceaux. */
        const val MAX_RESULTS = 200
        const val SEARCH_PREFIX = "search/"

        /** Recherches dont les résultats sont gardés : la voiture ne relit que les plus récentes. */
        const val MAX_SEARCHES = 10
    }
}
