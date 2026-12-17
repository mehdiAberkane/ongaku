// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import fr.devsecopsforce.ongaku.data.DebugLog
import fr.devsecopsforce.ongaku.data.PlaybackRules
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.TrackPositions
import fr.devsecopsforce.ongaku.widget.WidgetDisplay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

/**
 * Retient la file d'attente pour la reprise et tient le widget à jour. Retient aussi la position des
 * morceaux longs et la rend au morceau qui démarre ([PlaybackRules]).
 */
class PlaybackStateKeeper(
    private val context: Context,
    private var player: ExoPlayer,
    private val scope: CoroutineScope,
    private val settings: PlaybackSettings,
) : Player.Listener {

    private val prefs: SharedPreferences = prefs(context)
    private val positions = TrackPositions(context)

    /**
     * Morceau qui vient de démarrer : tant que sa durée est inconnue ou que la reprise n'est pas
     * décidée, sa position ne doit pas effacer celle qui a été retenue.
     */
    private var resumePendingFor: String? = null

    /** Durée du dernier morceau dont elle a été vue : le morceau quitté n'a plus de durée à lire. */
    private var lastDuration: Pair<String, Long>? = null
    private val handler = Handler(Looper.getMainLooper())

    // Si Android coupe brutalement l'application, on ne perd que quelques secondes.
    private val periodicSave = object : Runnable {
        override fun run() {
            savePosition()
            handler.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    init {
        player.shuffleModeEnabled = prefs.getBoolean(KEY_SHUFFLE, false)
        player.repeatMode = prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        player.addListener(this)
    }

    /** Le fondu enchaîné a passé la main à un autre lecteur, qui joue déjà le morceau suivant. */
    fun switchTo(newPlayer: ExoPlayer) {
        player.removeListener(this)
        player = newPlayer
        newPlayer.addListener(this)
        resumePendingFor = newPlayer.currentMediaItem?.mediaId
        resumeIfDue()
        onIsPlayingChanged(newPlayer.isPlaying)
        savePosition()
        publish(newPlayer.isPlaying || newPlayer.playWhenReady)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        handler.removeCallbacks(periodicSave)
        if (isPlaying) handler.postDelayed(periodicSave, SAVE_EVERY_MS)
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_SHUFFLE, shuffleModeEnabled) }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        prefs.edit { putInt(KEY_REPEAT, repeatMode) }
    }

    // Seulement quand la file elle-même change : une durée découverte en cours de lecture change aussi
    // la chronologie, et la file entière serait réécrite à chaque morceau.
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
        if (!queueSeen && player.mediaItemCount > 0) {
            queueSeen = true
            restoreShuffleOrder()
        }
        saveQueue()
    }

    /** La première file depuis le démarrage du service : la seule qui puisse être celle enregistrée. */
    private var queueSeen = false

    private fun restoreShuffleOrder() {
        val saved = queuePrefs(context)
        val queue = saved.getString(KEY_QUEUE, null)?.split(',') ?: return
        val order = saved.getString(KEY_ORDER, null)?.split(',')?.map { it.toIntOrNull() ?: return } ?: return
        val restored = ShuffleMemory.restore(queue, order, queueIds()) ?: return
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(restored, SystemClock.elapsedRealtime()))
    }

    private fun queueIds(): List<String> = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // Un morceau relancé en boucle repart du début voulu : rien à reprendre.
        resumePendingFor = if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) null else mediaItem?.mediaId
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        // Le morceau qu'on quitte : sa position exacte, ou rien s'il est allé au bout. Un saut dans le
        // même morceau n'en est pas un.
        val oldId = oldPosition.mediaItem?.mediaId ?: return
        if (oldId == newPosition.mediaItem?.mediaId) return
        val id = oldId.toLongOrNull() ?: return
        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
            positions.clear(id)
        } else if (lastDuration?.first == oldId) {
            rememberPosition(id, oldPosition.positionMs, lastDuration?.second ?: C.TIME_UNSET)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        noteDuration()
        if (resumePendingFor != null) resumeIfDue()
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
            )
        ) {
            savePosition()
            publish(player.isPlaying || player.playWhenReady)
        }
    }

    private fun saveQueue() {
        // Une file vide n'efface rien : la reprise doit survivre à l'arrêt du lecteur.
        if (player.mediaItemCount == 0) return
        val order = player.currentTimeline.shuffledIndices()
        queuePrefs(context).edit {
            putString(KEY_QUEUE, queueIds().joinToString(","))
            putString(KEY_ORDER, order?.joinToString(","))
        }
    }

    private fun noteDuration() {
        val id = player.currentMediaItem?.mediaId ?: return
        if (player.duration != C.TIME_UNSET) lastDuration = id to player.duration
    }

    private fun savePosition() {
        val current = player.currentMediaItem ?: return
        noteDuration()
        prefs.edit {
            putString(KEY_CURRENT, current.mediaId)
            putLong(KEY_POSITION, player.currentPosition)
        }
        if (current.mediaId != resumePendingFor) {
            current.mediaId.toLongOrNull()?.let { rememberPosition(it, player.currentPosition, player.duration) }
        }
    }

    /** Morceau long : sa position est retenue ; court, au début ou fini : celle d'avant est effacée. */
    private fun rememberPosition(trackId: Long, positionMs: Long, durationMs: Long) {
        if (durationMs == C.TIME_UNSET) return
        val stored = PlaybackRules.positionToStore(positionMs, durationMs, settings.resumeThresholdMinutes)
        if (stored != null) positions.remember(trackId, stored) else positions.clear(trackId)
    }

    /** Dès que la durée du morceau est connue, il reprend là où il avait été laissé. */
    private fun resumeIfDue() {
        val current = player.currentMediaItem ?: return
        if (current.mediaId != resumePendingFor || player.duration == C.TIME_UNSET) return
        resumePendingFor = null
        val id = current.mediaId.toLongOrNull() ?: return
        val target = PlaybackRules.resumeAt(positions.get(id), player.currentPosition, player.duration, settings.resumeThresholdMinutes)
        if (target != null) {
            val where = "saut à $target ms dans ${PlaybackDebug.describe(current)} (position ${player.currentPosition} ms)"
            DebugLog.add(context, "reprise d'un long morceau : $where")
            player.seekTo(target)
        }
    }

    /** Dernier affichage envoyé au widget : un saut dans le morceau ne le redessine pas. */
    private var published: List<Any?>? = null

    private fun publish(playing: Boolean) {
        val item = player.currentMediaItem ?: return
        val metadata = item.mediaMetadata
        val trackId = item.mediaId.toLongOrNull()
        val title = metadata.title?.toString()
        val artist = metadata.artist?.toString()
        val artwork = metadata.artworkUri
        val shown = listOf(trackId, title, artist, artwork, playing)
        if (shown == published) return
        published = shown
        scope.launch(Dispatchers.IO) {
            WidgetDisplay.save(context, trackId, title, artist, artwork, playing)
            WidgetDisplay.render(context)
        }
    }

    /** Appelé avant la libération du lecteur, tant que sa position est encore lisible. */
    fun release() {
        handler.removeCallbacks(periodicSave)
        savePosition()
        player.removeListener(this)
        val item = player.currentMediaItem ?: return
        val metadata = item.mediaMetadata
        WidgetDisplay.save(
            context,
            item.mediaId.toLongOrNull(),
            metadata.title?.toString(),
            metadata.artist?.toString(),
            metadata.artworkUri,
            false,
        )
        // Lecture du fichier des listes et décodage d'image : hors du fil principal. Pas dans [scope],
        // que le service annule juste après.
        val app = context.applicationContext
        thread(name = "OngakuWidget") { WidgetDisplay.render(app) }
    }

    companion object {
        const val KEY_QUEUE = "queue"
        const val KEY_CURRENT = "current"
        const val KEY_POSITION = "position"
        private const val KEY_ORDER = "shuffle_order"
        private const val SAVE_EVERY_MS = 15_000L
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_REPEAT = "repeat"

        /** Morceau en cours, position, aléatoire et répétition : un petit fichier, écrit souvent. */
        fun prefs(context: Context): SharedPreferences = context.getSharedPreferences("ongaku_resume", Context.MODE_PRIVATE)

        /**
         * La file ([KEY_QUEUE]), à part : SharedPreferences réécrit tout son fichier à chaque
         * enregistrement, et elle peut compter des milliers de morceaux. Une file enregistrée à
         * l'ancienne place y est déplacée.
         */
        fun queuePrefs(context: Context): SharedPreferences {
            val queue = context.getSharedPreferences("ongaku_queue", Context.MODE_PRIVATE)
            val old = prefs(context)
            old.getString(KEY_QUEUE, null)?.let { saved ->
                queue.edit { putString(KEY_QUEUE, saved) }
                old.edit { remove(KEY_QUEUE) }
            }
            return queue
        }
    }
}
