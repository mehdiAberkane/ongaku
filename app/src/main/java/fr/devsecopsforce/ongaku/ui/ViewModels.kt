// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.ui

import android.app.Application
import android.content.ComponentName
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AppShortcut
import fr.devsecopsforce.ongaku.data.CollectionTitles
import fr.devsecopsforce.ongaku.data.LibraryCache
import fr.devsecopsforce.ongaku.data.LibraryFilterStore
import fr.devsecopsforce.ongaku.data.LibraryLists
import fr.devsecopsforce.ongaku.data.ListOptions
import fr.devsecopsforce.ongaku.data.ListeningHistory
import fr.devsecopsforce.ongaku.data.Mix
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.SearchIndex
import fr.devsecopsforce.ongaku.data.SearchResults
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackGroup
import fr.devsecopsforce.ongaku.data.toMediaItem
import fr.devsecopsforce.ongaku.playback.AbRepeat
import fr.devsecopsforce.ongaku.playback.AbRepeatState
import fr.devsecopsforce.ongaku.playback.PlaybackService
import fr.devsecopsforce.ongaku.playback.QueueCommands
import fr.devsecopsforce.ongaku.playback.ResumeQueue
import fr.devsecopsforce.ongaku.playback.SleepTimer
import fr.devsecopsforce.ongaku.playback.SleepTimerState
import fr.devsecopsforce.ongaku.playback.playOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    /** Morceaux visibles, après application du filtre. */
    val tracks: List<Track> = emptyList(),
    /** Tous les morceaux du téléphone : sert aux choix du filtre et à la sauvegarde. */
    val allTracks: List<Track> = emptyList(),
    val error: String? = null,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    // Gardés ici plutôt que dans l'état enregistré de l'activité : des milliers d'identifiants y seraient
    // trop gros. Ils survivent à une rotation.
    /** Morceaux sélectionnés, dans l'ordre des choix ; vide hors du mode sélection. */
    var selectedTracks by mutableStateOf(emptyList<Long>())

    /** Morceaux à ajouter à une liste, tant que la fenêtre du choix est ouverte. */
    var addingTracks by mutableStateOf<List<Long>?>(null)

    /** Albums dont la pochette reste à chercher en ligne, gardés d'une rotation à l'autre. */
    var coverQueue by mutableStateOf(emptyList<TrackGroup>())

    /** Compte rendu d'un import M3U et aperçu d'une sauvegarde à importer, tant que leur fenêtre est ouverte. */
    var m3uReport by mutableStateOf<M3uImportResult?>(null)
    var importPreview by mutableStateOf<ImportPreview?>(null)

    @Volatile
    private var searchIndex: SearchIndex? = null

    /** Dernière recherche et son résultat, réaffiché sans attendre au retour d'un album ouvert depuis elle. */
    var lastSearch: Pair<String, SearchResults>? = null
        private set

    /** Hors du fil principal ; la bibliothèque n'est préparée qu'une fois par version de ses listes. */
    suspend fun search(query: String, tracks: List<Track>, albums: List<TrackGroup>, artists: List<TrackGroup>): SearchResults {
        val results = withContext(Dispatchers.Default) {
            // Rangé ici et pas au retour : une lettre tapée pendant la préparation ne la fait pas refaire.
            val index = searchIndex?.takeIf { it.isFor(tracks, albums, artists) }
                ?: SearchIndex(tracks, albums, artists).also { searchIndex = it }
            index.search(query)
        }
        lastSearch = query to results
        return results
    }

    private val filterStore = LibraryFilterStore.get(application)
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private val listOptions = MutableStateFlow<ListOptions?>(null)
    private val _lists = MutableStateFlow<LibraryLists?>(null)

    /** Listes de l'écran principal, calculées hors du fil principal ; null tant que les premières ne sont pas prêtes. */
    val lists: StateFlow<LibraryLists?> = _lists.asStateFlow()

    private var reloadJob: Job? = null
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = scheduleReload()
    }

    init {
        viewModelScope.launch {
            filterStore.state.collect {
                if (_state.value.loaded) _state.value = loadedState(_state.value.allTracks)
            }
        }
        viewModelScope.launch {
            val titles = CollectionTitles(
                unknownGenre = application.getString(R.string.library_unknown_genre),
                unknownYear = application.getString(R.string.library_unknown_year),
                decade = { application.getString(R.string.library_decade, it) },
            )
            val tracks = _state.filter { it.loaded }.map { it.tracks }.distinctUntilChanged { a, b -> a === b }
            combine(tracks, listOptions.filterNotNull(), ::Pair)
                // Un calcul à la fois ; seuls les derniers morceaux et réglages comptent ensuite.
                .conflate()
                .collect { (visible, options) ->
                    _lists.value = withContext(Dispatchers.Default) { LibraryLists.build(visible, options, titles, _lists.value) }
                }
        }
        // Une correction d'informations enregistrée (ou importée) : la bibliothèque affichée suit.
        viewModelScope.launch {
            LibraryCache.editsGeneration.drop(1).collect { if (_state.value.loaded) load() }
        }
        application.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            mediaObserver,
        )
    }

    /** Tris et réglages choisis à l'écran : les listes suivent. */
    fun setListOptions(options: ListOptions) {
        listOptions.value = options
    }

    private fun loadedState(allTracks: List<Track>) = LibraryState(
        loaded = true,
        tracks = allTracks.filter(filterStore.state.value::matches),
        allTracks = allTracks,
    )

    /** Android envoie des rafales de notifications pendant une copie de fichiers. */
    private fun scheduleReload() {
        if (!_state.value.loaded) return
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(RELOAD_DELAY_MS)
            load()
        }
    }

    /** Relecture demandée pendant qu'une autre tourne : elle se fait juste après. */
    private var reloadRequested = false

    fun load() {
        if (_state.value.loading) {
            reloadRequested = true
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                _state.value = loadedState(LibraryCache.tracks(getApplication()))
            } catch (e: SecurityException) {
                _state.value = LibraryState(error = getApplication<Application>().getString(R.string.library_error_permission))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // MediaStore indisponible (carte retirée, base en reconstruction…) : l'écran le dit et propose de réessayer.
                Log.w(TAG, "bibliothèque illisible", e)
                _state.value = LibraryState(
                    error = getApplication<Application>().getString(R.string.library_error_unavailable),
                )
            }
            if (reloadRequested) {
                reloadRequested = false
                load()
            }
        }
    }

    /** « Rechercher à nouveau » : relit MediaStore même si rien n'a été signalé. */
    fun refresh() {
        LibraryCache.invalidate()
        load()
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
    }

    private companion object {
        const val TAG = "OngakuLibrary"
        const val RELOAD_DELAY_MS = 1500L
    }
}

/**
 * Tout l'état du lecteur sauf la position : il ne change qu'aux événements du lecteur, pas pendant
 * la lecture. L'écran principal le lit et ne se recompose donc pas toutes les demi-secondes.
 */
data class PlayerState(
    val current: MediaItem? = null,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queue: List<MediaItem> = emptyList(),
    val currentIndex: Int = 0,
    /** Positions de [queue] dans l'ordre où elles seront jouées (mélangé en lecture aléatoire). */
    val playOrder: List<Int> = emptyList(),
)

/** Position dans le morceau en cours : à part, lue seulement par la barre de progression. */
data class PlayerProgress(val positionMs: Long = 0, val durationMs: Long = 0)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(PlayerProgress())
    val progress: StateFlow<PlayerProgress> = _progress.asStateFlow()

    private var controller: MediaController? = null
    private var restoreJob: Job? = null
    private val controllerFuture: ListenableFuture<MediaController> =
        MediaController.Builder(
            application,
            SessionToken(application, ComponentName(application, PlaybackService::class.java)),
        ).buildAsync()

    /** La liste de la file a changé depuis la dernière copie (ajout, retrait, déplacement…). */
    private var queueChanged = true

    /** Demande vocale arrivée avant la connexion au lecteur. */
    private var pendingSearch: String? = null

    /** Raccourci de l'icône arrivé avant la connexion au lecteur. */
    private var pendingShortcut: AppShortcut? = null

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Une durée découverte en cours de lecture change aussi la chronologie, pas la file.
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) queueChanged = true
        }

        override fun onEvents(player: Player, events: Player.Events) =
            syncState(player, orderChanged = events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED))
    }

    init {
        controllerFuture.addListener(
            {
                if (controllerFuture.isCancelled) return@addListener
                val connected = runCatching { controllerFuture.get() }.getOrNull()
                    ?: return@addListener
                controller = connected
                connected.addListener(listener)
                syncState(connected)
                val search = pendingSearch
                val shortcut = pendingShortcut
                if (search != null) {
                    pendingSearch = null
                    playFromSearch(search)
                } else if (shortcut != null) {
                    pendingShortcut = null
                    playShortcut(shortcut)
                } else {
                    restoreSavedQueue(connected)
                }
            },
            ContextCompat.getMainExecutor(application),
        )
        // Le minuteur ne tourne que si une barre de progression est affichée : elle cesse d'être
        // lue quand l'écran passe en arrière-plan ou s'éteint.
        viewModelScope.launch {
            _progress.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { watched ->
                    if (!watched) return@collectLatest
                    controller?.let(::syncProgress)
                    while (isActive) {
                        delay(PROGRESS_EVERY_MS)
                        controller?.takeIf { it.isPlaying }?.let(::syncProgress)
                    }
                }
        }
    }

    private fun syncProgress(player: Player) {
        _progress.value = PlayerProgress(player.currentPosition, player.safeDuration())
    }

    private fun Player.safeDuration(): Long = duration.takeUnless { it == C.TIME_UNSET }?.coerceAtLeast(0) ?: 0

    /**
     * Copie l'état du lecteur. La file (des milliers de morceaux après « Lire » sur toute la
     * bibliothèque) n'est recopiée que si elle a changé, et son ordre que s'il a pu changer.
     */
    private fun syncState(player: Player, orderChanged: Boolean = false) {
        val previous = _state.value
        val rebuildQueue = queueChanged || previous.queue.size != player.mediaItemCount
        queueChanged = false
        _state.value = PlayerState(
            current = player.currentMediaItem,
            isPlaying = player.isPlaying,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            queue = if (rebuildQueue) List(player.mediaItemCount) { player.getMediaItemAt(it) } else previous.queue,
            currentIndex = player.currentMediaItemIndex,
            playOrder = if (rebuildQueue || orderChanged) player.playOrder() else previous.playOrder,
        )
        syncProgress(player)
    }

    /** Remet la dernière lecture en place, en pause, pour que le mini-lecteur puisse la reprendre. */
    private fun restoreSavedQueue(player: MediaController) {
        if (player.mediaItemCount > 0) return
        restoreJob = viewModelScope.launch {
            val saved = try {
                ResumeQueue.loadSaved(getApplication())
            } catch (e: SecurityException) {
                // Premier lancement : l'accès à la musique n'est pas encore accordé.
                null
            } ?: return@launch
            if (player.mediaItemCount > 0) return@launch
            player.setMediaItems(saved.mediaItems, saved.startIndex, saved.startPositionMs)
            player.prepare()
        }
    }

    fun play(tracks: List<Track>, startIndex: Int) {
        restoreJob?.cancel()
        controller?.run {
            setMediaItems(tracks.map(Track::toMediaItem), startIndex, 0L)
            prepare()
            play()
        }
    }

    /** Remplace la file par le morceau suivi d'une cinquantaine de titres proches (voir [Mix]). */
    fun startMix(trackId: Long) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val library = LibraryCache.tracks(app)
            val seed = library.firstOrNull { it.id == trackId } ?: return@launch
            val filter = LibraryFilterStore.get(app).state.value
            val mix = Mix.build(
                seed = seed,
                library = library.filter(filter::matches),
                plays = ListeningHistory.get(app).plays.value,
                mergeFeaturing = PlaybackSettings(app).mergeFeaturing,
            )
            // L'ordre du mix compte : pas de lecture aléatoire par-dessus.
            controller?.shuffleModeEnabled = false
            play(listOf(seed) + mix, 0)
        }
    }

    /** Remplace la lecture en cours par toute la liste, depuis le début ou au hasard. */
    fun playAll(tracks: List<Track>, shuffled: Boolean) {
        if (tracks.isEmpty()) return
        controller?.shuffleModeEnabled = shuffled
        play(tracks, if (shuffled) tracks.indices.random() else 0)
    }

    /** « Lire ensuite » : juste après le morceau en cours, même en lecture aléatoire. */
    fun playNext(tracks: List<Track>) = enqueue(tracks, next = true)

    /** « Ajouter à la file » : après tous les morceaux restants. */
    fun addToQueue(tracks: List<Track>) = enqueue(tracks, next = false)

    private fun enqueue(tracks: List<Track>, next: Boolean) {
        if (tracks.isEmpty()) return
        val player = controller ?: return
        if (player.mediaItemCount == 0) {
            play(tracks, 0)
            return
        }
        restoreJob?.cancel()
        if (!player.shuffleModeEnabled) {
            val start = if (next) player.currentMediaItemIndex + 1 else player.mediaItemCount
            player.addMediaItems(start, tracks.map(Track::toMediaItem))
            return
        }
        // En lecture aléatoire, Media3 rangerait les ajouts au hasard : le service les ajoute et les
        // range lui-même. Par paquets, et à l'envers pour « Lire ensuite » : chaque paquet se place
        // juste après le morceau en cours, devant le précédent.
        val chunks = tracks.chunked(QueueCommands.MAX_ITEMS_PER_COMMAND)
        (if (next) chunks.asReversed() else chunks).forEach { chunk ->
            player.sendCustomCommand(QueueCommands.ADD, QueueCommands.addArgs(chunk, next))
        }
    }

    /** Retire de la file le morceau à cette position de la file (pas de l'ordre de lecture). */
    fun removeFromQueue(index: Int) {
        controller?.takeIf { index in 0 until it.mediaItemCount }?.removeMediaItem(index)
    }

    /**
     * Informations corrigées : les éléments de la file pour ce morceau sont remplacés par la nouvelle
     * version (même fichier : la lecture continue sans coupure).
     */
    fun updateMetadata(track: Track) {
        val player = controller ?: return
        val id = track.id.toString()
        for (index in 0 until player.mediaItemCount) {
            if (player.getMediaItemAt(index).mediaId == id) player.replaceMediaItem(index, track.toMediaItem())
        }
    }

    /** Retire de la file les morceaux mis à la corbeille ; le morceau en cours laisse place au suivant. */
    fun removeTracks(ids: Set<Long>) {
        val player = controller ?: return
        for (index in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(index).mediaId.toLongOrNull() in ids) player.removeMediaItem(index)
        }
    }

    /** Déplace un morceau dans l'ordre de lecture, de la position [from] à [to]. */
    fun moveInQueue(from: Int, to: Int) {
        val player = controller ?: return
        if (player.shuffleModeEnabled) {
            player.sendCustomCommand(QueueCommands.MOVE, QueueCommands.moveArgs(from, to))
        } else {
            // Sans lecture aléatoire, l'ordre de lecture est celui de la file.
            player.moveMediaItem(from, to)
        }
    }

    /** Vide la file en gardant le morceau en cours. */
    fun clearQueue() {
        controller?.run {
            val current = currentMediaItemIndex
            if (current + 1 < mediaItemCount) removeMediaItems(current + 1, mediaItemCount)
            if (current > 0) removeMediaItems(0, current)
        }
    }

    fun togglePlayPause() {
        controller?.run {
            if (isPlaying) {
                pause()
            } else {
                // Le lecteur restauré à l'ouverture peut encore être inactif.
                if (playbackState == Player.STATE_IDLE) prepare()
                play()
            }
        }
    }

    /**
     * « Joue … sur Ongaku » : la session cherche dans la bibliothèque (voir CarLibrary) ; une
     * demande vide reprend la dernière file.
     */
    fun playFromSearch(query: String) {
        val player = controller ?: run {
            pendingSearch = query
            return
        }
        restoreJob?.cancel()
        player.setMediaItem(
            MediaItem.Builder()
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).build())
                .build(),
        )
        player.prepare()
        player.play()
    }

    /**
     * Raccourci de l'icône d'Ongaku ([AppShortcut]) : reprendre, tout en aléatoire, ou les favoris.
     * Arrivé avant la connexion au lecteur, il attend.
     */
    fun playShortcut(shortcut: AppShortcut) {
        if (controller == null) {
            pendingShortcut = shortcut
            return
        }
        val app = getApplication<Application>()
        when (shortcut) {
            AppShortcut.RESUME -> playFromSearch("")
            AppShortcut.SHUFFLE_ALL -> viewModelScope.launch {
                val filter = LibraryFilterStore.get(app).state.value
                playAll(LibraryCache.tracks(app).filter(filter::matches), shuffled = true)
            }
            AppShortcut.FAVORITES -> viewModelScope.launch {
                val favorites = AppDataRepository.get(app).loaded().favorites
                val tracks = AppShortcut.favoriteTracks(LibraryCache.tracks(app), favorites)
                if (tracks.isEmpty()) {
                    Toast.makeText(app, R.string.shortcut_no_favorites, Toast.LENGTH_SHORT).show()
                } else {
                    controller?.shuffleModeEnabled = false
                    play(tracks, 0)
                }
            }
        }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
        _progress.update { it.copy(positionMs = positionMs) }
    }

    fun playQueueItem(index: Int) {
        controller?.run {
            seekToDefaultPosition(index)
            play()
        }
    }

    fun toggleShuffle() {
        controller?.run { shuffleModeEnabled = !shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.run {
            repeatMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    /** Minuteur de sommeil en cours ; tenu par le service, qui continue sans cet écran. */
    val sleepTimer: StateFlow<SleepTimerState?> = SleepTimer.state

    fun setSleepTimer(minutes: Int) {
        controller?.sendCustomCommand(SleepTimer.COMMAND, SleepTimer.minutesArgs(minutes))
    }

    fun sleepAtTrackEnd() {
        controller?.sendCustomCommand(SleepTimer.COMMAND, SleepTimer.trackEndArgs())
    }

    fun sleepAtAlbumEnd() {
        controller?.sendCustomCommand(SleepTimer.COMMAND, SleepTimer.albumEndArgs())
    }

    fun sleepAtQueueEnd() {
        controller?.sendCustomCommand(SleepTimer.COMMAND, SleepTimer.queueEndArgs())
    }

    fun extendSleepTimer() {
        controller?.sendCustomCommand(SleepTimer.COMMAND, SleepTimer.extendArgs())
    }

    /** Passage répété, tenu par le service : marquer le début, puis la fin, puis arrêter. */
    val abRepeat: StateFlow<AbRepeatState?> = AbRepeat.state

    fun nextAbRepeatStep() {
        controller?.sendCustomCommand(AbRepeat.COMMAND, Bundle.EMPTY)
    }

    fun cancelSleepTimer() {
        controller?.sendCustomCommand(SleepTimer.COMMAND, SleepTimer.cancelArgs())
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }

    private companion object {
        const val PROGRESS_EVERY_MS = 500L
    }
}
