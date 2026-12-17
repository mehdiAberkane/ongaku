// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import fr.devsecopsforce.ongaku.data.DebugLog
import fr.devsecopsforce.ongaku.data.LibraryCache
import fr.devsecopsforce.ongaku.data.LibraryFilterStore
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** File à rejouer quand le lecteur démarre sans rien à lire. */
object ResumeQueue {
    suspend fun load(context: Context): MediaSession.MediaItemsWithStartPosition {
        val library = LibraryCache.tracks(context)
        // Rien à reprendre : on lance la bibliothèque, telle que filtrée dans les réglages.
        val tracks = savedTracks(context, library)
            .ifEmpty { library.filter(LibraryFilterStore.get(context).state.value::matches) }
        check(tracks.isNotEmpty()) { "aucun morceau à lire" }
        return positioned(context, tracks)
    }

    /** Dernière file enregistrée, ou null si aucune lecture n'a encore eu lieu. */
    suspend fun loadSaved(context: Context): MediaSession.MediaItemsWithStartPosition? {
        val tracks = savedTracks(context, LibraryCache.tracks(context))
        return if (tracks.isEmpty()) null else positioned(context, tracks)
    }

    private fun savedTracks(context: Context, library: List<Track>): List<Track> {
        val byId = library.associateBy { it.id.toString() }
        return PlaybackStateKeeper.queuePrefs(context).getString(PlaybackStateKeeper.KEY_QUEUE, null).orEmpty()
            .split(',')
            .mapNotNull(byId::get)
    }

    /** Toute la file en éléments du lecteur : hors du fil principal, d'où le service appelle. */
    private suspend fun positioned(context: Context, tracks: List<Track>): MediaSession.MediaItemsWithStartPosition {
        val prefs = PlaybackStateKeeper.prefs(context)
        val currentId = prefs.getString(PlaybackStateKeeper.KEY_CURRENT, null)
        val index = tracks.indexOfFirst { it.id.toString() == currentId }
        return MediaSession.MediaItemsWithStartPosition(
            withContext(Dispatchers.Default) { tracks.map { it.toMediaItem() } },
            index.coerceAtLeast(0),
            if (index >= 0) prefs.getLong(PlaybackStateKeeper.KEY_POSITION, 0) else C.TIME_UNSET,
        )
    }
}

/**
 * Réponses de la session : reprise déclenchée par le système (casque Bluetooth…), commandes de
 * file propres à Ongaku ([QueueCommands]), et bibliothèque parcourue depuis la voiture ([CarLibrary]).
 */
class ResumptionCallback(
    private val context: Context,
    private val scope: CoroutineScope,
    private val autoplay: AutoplayGuard,
    private val sleepTimer: () -> SleepTimer?,
    private val abRepeat: AbRepeat,
    private val onAccepted: () -> Unit,
    /** Android Auto ou l'Assistant installés avec le système : voir [SessionAccess]. */
    private val isCarSystemApp: (String) -> Boolean,
    /** Ajoute ou retire des favoris le morceau dont l'identifiant est donné. */
    private val toggleFavorite: (Long) -> Unit,
) : MediaLibrarySession.Callback {
    private val car = CarLibrary(context, scope)

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(car.root(params))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = car.children(parentId, page, pageSize, params)

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = car.item(mediaId)

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = car.search(session, browser, query, params)

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = car.searchResult(query, page, pageSize, params)

    /**
     * Ongaku envoie des morceaux complets ; la voiture n'envoie qu'un identifiant ou une demande
     * vocale, que [CarLibrary] transforme en file. Une adresse donnée par un autre contrôleur que
     * Ongaku n'est jamais lue telle quelle ([SessionAccess.mayProvideAddresses]).
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        if (fromOngaku(controller) && mediaItems.isNotEmpty() && mediaItems.all { it.localConfiguration != null }) {
            super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        } else {
            car.resolve(mediaItems)
        }

    /** Ajout à la file : réservé à Ongaku, seul à pouvoir donner l'adresse des fichiers. */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = if (fromOngaku(controller)) {
        super.onAddMediaItems(mediaSession, controller, mediaItems)
    } else {
        Futures.immediateFailedFuture(UnsupportedOperationException("ajout à la file réservé à Ongaku"))
    }

    private fun fromOngaku(controller: MediaSession.ControllerInfo) =
        SessionAccess.mayProvideAddresses(controller.packageName, context.packageName)

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        // Le vrai demandeur, y compris quand il s'est lié par l'ancienne interface (Android Auto).
        val pkg = controller.packageName
        if (!SessionAccess.allowed(pkg, context.packageName, controller.isTrusted, isCarSystemApp(pkg))) {
            return MediaSession.ConnectionResult.reject()
        }
        onAccepted()
        // Les commandes de file ne sont proposées qu'à Ongaku lui-même ; les autres applications
        // reçoivent la réponse par défaut de Media3.
        if (pkg != context.packageName) return super.onConnect(session, controller)
        return MediaSession.ConnectionResult.accept(
            MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(QueueCommands.ADD)
                .add(QueueCommands.MOVE)
                .add(AutoplayGuard.START)
                .add(SleepTimer.COMMAND)
                .add(AbRepeat.COMMAND)
                .add(NotificationActions.FAVORITE)
                .add(NotificationActions.SHUFFLE)
                .build(),
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
        )
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction == AutoplayGuard.START.customAction) {
            val address = AutoplayGuard.address(args)
                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            autoplay.start(address, AutoplayGuard.name(args))
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        if (customCommand.customAction == NotificationActions.FAVORITE.customAction) {
            val id = NotificationRules.trackId(session.player.currentMediaItem?.mediaId)
                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            toggleFavorite(id)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        if (customCommand.customAction == NotificationActions.SHUFFLE.customAction) {
            session.player.shuffleModeEnabled = !session.player.shuffleModeEnabled
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        if (customCommand.customAction == SleepTimer.COMMAND.customAction) {
            val timer = sleepTimer()
                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_SESSION_DISCONNECTED))
            timer.handle(args)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        if (customCommand.customAction == AbRepeat.COMMAND.customAction) {
            abRepeat.next()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        val player = session.player as? ExoPlayer
        val handled = player != null && QueueCommands.apply(player, customCommand, args)
        return Futures.immediateFuture(
            SessionResult(if (handled) SessionResult.RESULT_SUCCESS else SessionError.ERROR_NOT_SUPPORTED),
        )
    }

    /** Signale à la surveillance de la lecture automatique qui met en pause ou relance. */
    override fun onPlayerCommandRequest(session: MediaSession, controller: MediaSession.ControllerInfo, playerCommand: Int): Int {
        PlaybackDebug.commandName(playerCommand)?.let { DebugLog.add(context, "commande « $it » de ${controller.packageName}") }
        if (playerCommand == Player.COMMAND_PLAY_PAUSE || playerCommand == Player.COMMAND_STOP) {
            autoplay.onPlayPauseRequest(controller.packageName)
        }
        return super.onPlayerCommandRequest(session, controller, playerCommand)
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        DebugLog.add(context, "reprise de la file demandée par ${controller.packageName}")
        scope.launch {
            try {
                result.set(ResumeQueue.load(context))
            } catch (e: Exception) {
                result.setException(e)
            }
        }
        return result
    }
}
