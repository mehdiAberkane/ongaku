// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.SessionCommand
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Minuteur en cours, lu par l'écran de lecture (même processus que le service). */
sealed interface SleepTimerState {
    /** Arrêt à [deadlineMs], sur l'horloge [SystemClock.elapsedRealtime]. */
    data class Until(val deadlineMs: Long) : SleepTimerState

    /** Arrêt à la fin d'un morceau : le lecteur s'arrête lui-même. */
    sealed interface AtEnd : SleepTimerState

    /** À la fin du morceau en cours. */
    data object TrackEnd : AtEnd

    /** À la fin du dernier morceau de l'album en cours, tel que la file l'enchaîne. */
    data object AlbumEnd : AtEnd

    /** À la fin de la file, même avec la répétition ou la file sans fin. */
    data object QueueEnd : AtEnd
}

/**
 * Minuteur de sommeil, côté service : il continue écran éteint et application fermée. Les
 * décisions sont dans [SleepTimerRules] ; le volume passe par le fondu enchaîné
 * ([CrossfadeController.volumeScale]) pour que les deux baisses se combinent au lieu de se
 * contredire.
 */
class SleepTimer(context: Context, private val settings: PlaybackSettings, private val crossfade: () -> CrossfadeController?) :
    Player.Listener {
    /** Le minuteur en cours, gardé si le processus meurt. */
    private val saved = context.getSharedPreferences("ongaku_sleep", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val wakeUp = Runnable { evaluate() }

    /** Lecteur écouté ; il change quand le fondu enchaîné passe la main au lecteur de relève. */
    private var listened: Player? = null

    /** Depuis quand la lecture est demandée sans interruption ; null à l'arrêt. */
    private var requestedSinceMs: Long? = null

    fun handle(args: Bundle) {
        val minutes = args.getInt(ARG_MINUTES, CANCEL)
        when {
            minutes > 0 -> start(SleepTimerState.Until(SystemClock.elapsedRealtime() + minutes * 60_000L))
            minutes == TRACK_END -> start(SleepTimerState.TrackEnd)
            minutes == ALBUM_END -> start(SleepTimerState.AlbumEnd)
            minutes == QUEUE_END -> start(SleepTimerState.QueueEnd)
            minutes == EXTEND -> (_state.value as? SleepTimerState.Until)?.let {
                start(SleepTimerState.Until(it.deadlineMs + SleepTimerRules.EXTEND_MS))
            }
            else -> cancel()
        }
    }

    /** Au démarrage du service : reprend le minuteur que la mort du processus avait interrompu. */
    fun restore() {
        val kind = saved.getString(KEY_KIND, null) ?: return
        val timer = SleepTimerRules.restored(
            kind = kind,
            deadlineWallMs = saved.getLong(KEY_DEADLINE, 0),
            savedAtWallMs = saved.getLong(KEY_SAVED_AT, 0),
            nowWallMs = System.currentTimeMillis(),
            nowElapsedMs = SystemClock.elapsedRealtime(),
        )
        if (timer == null) saved.edit { clear() } else attach(timer)
    }

    private fun start(timer: SleepTimerState) {
        cancel()
        val now = System.currentTimeMillis()
        saved.edit {
            putString(KEY_KIND, SleepTimerRules.kindOf(timer))
            if (timer is SleepTimerState.Until) putLong(KEY_DEADLINE, now + timer.deadlineMs - SystemClock.elapsedRealtime())
            putLong(KEY_SAVED_AT, now)
        }
        attach(timer)
    }

    private fun attach(timer: SleepTimerState) {
        val controller = crossfade() ?: return
        _state.value = timer
        listened = controller.player.also { it.addListener(this) }
        evaluate()
    }

    fun cancel() {
        saved.edit { clear() }
        detach()
    }

    private fun detach() {
        handler.removeCallbacks(wakeUp)
        listened?.removeListener(this)
        listened = null
        requestedSinceMs = null
        crossfade()?.apply {
            stopAtTrackEnd = false
            volumeScale = 1f
        }
        _state.value = null
    }

    /** Le morceau en cours est-il celui après lequel le minuteur arrête la lecture ? */
    private fun stopsAfterCurrent(timer: SleepTimerState.AtEnd, player: Player): Boolean {
        val timeline = player.currentTimeline
        val next = if (timeline.isEmpty) {
            C.INDEX_UNSET
        } else {
            timeline.getNextWindowIndex(player.currentMediaItemIndex, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        }
        val album = player.currentMediaItem?.mediaMetadata
        val nextAlbum = if (next == C.INDEX_UNSET) null else player.getMediaItemAt(next).mediaMetadata
        val sameAlbum = nextAlbum != null && album?.albumTitle == nextAlbum.albumTitle && album?.artworkUri == nextAlbum.artworkUri
        return SleepTimerRules.stopsAfterCurrent(timer, hasNext = next != C.INDEX_UNSET, sameAlbumNext = sameAlbum)
    }

    /** Le fondu enchaîné a confié la lecture à un autre lecteur. */
    fun onPlayerSwapped(next: ExoPlayer) {
        val previous = listened ?: return
        previous.removeListener(this)
        listened = next.also { it.addListener(this) }
        evaluate()
    }

    private fun evaluate() {
        handler.removeCallbacks(wakeUp)
        val timer = _state.value ?: return
        val controller = crossfade() ?: return
        val player = controller.player
        val atTrackEnd = timer is SleepTimerState.AtEnd
        if (timer is SleepTimerState.AtEnd) {
            val stop = stopsAfterCurrent(timer, player)
            if (controller.stopAtTrackEnd != stop) controller.stopAtTrackEnd = stop
            if (!stop) {
                controller.volumeScale = 1f
                return
            }
        }
        val now = SystemClock.elapsedRealtime()
        requestedSinceMs = if (player.playWhenReady) requestedSinceMs ?: now else null
        val deadline = (timer as? SleepTimerState.Until)?.deadlineMs ?: 0L
        val remaining = SleepTimerRules.remainingMs(
            atTrackEnd = atTrackEnd,
            nowMs = now,
            deadlineMs = deadline,
            positionMs = player.currentPosition,
            durationMs = player.duration.takeUnless { it == C.TIME_UNSET },
            speed = player.playbackParameters.speed,
        )
        if (SleepTimerRules.expired(atTrackEnd, remaining)) {
            // Arrêt d'abord, volume rétabli ensuite : la prochaine lecture repart à plein volume.
            if (SleepTimerRules.shouldPause(requestedSinceMs, deadline)) player.pause()
            cancel()
            return
        }
        controller.volumeScale = SleepTimerRules.volume(remaining, settings.sleepFade)
        SleepTimerRules.nextWakeUpMs(remaining, settings.sleepFade, player.isPlaying, atTrackEnd)
            ?.let { handler.postDelayed(wakeUp, it) }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // Arrêté par le lecteur à la fin du morceau, comme demandé : le minuteur a fait son travail.
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
            _state.value is SleepTimerState.AtEnd && crossfade()?.stopAtTrackEnd == true
        ) {
            cancel()
            return
        }
        evaluate()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = evaluate()

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = evaluate()

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = evaluate()

    override fun onTimelineChanged(timeline: Timeline, reason: Int) = evaluate()

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = evaluate()

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = evaluate()

    override fun onRepeatModeChanged(repeatMode: Int) = evaluate()

    /** Fin du service : le minuteur reste enregistré. */
    fun release() = detach()

    companion object {
        val COMMAND = SessionCommand("fr.devsecopsforce.ongaku.SLEEP_TIMER", Bundle.EMPTY)
        private const val ARG_MINUTES = "minutes"
        private const val TRACK_END = 0
        private const val CANCEL = -1
        private const val EXTEND = -2
        private const val ALBUM_END = -3
        private const val QUEUE_END = -4
        private const val KEY_KIND = "kind"
        private const val KEY_DEADLINE = "deadline"
        private const val KEY_SAVED_AT = "saved_at"

        private val _state = MutableStateFlow<SleepTimerState?>(null)
        val state: StateFlow<SleepTimerState?> = _state.asStateFlow()

        fun minutesArgs(minutes: Int) = Bundle().apply { putInt(ARG_MINUTES, minutes) }
        fun trackEndArgs() = Bundle().apply { putInt(ARG_MINUTES, TRACK_END) }
        fun cancelArgs() = Bundle().apply { putInt(ARG_MINUTES, CANCEL) }
        fun extendArgs() = Bundle().apply { putInt(ARG_MINUTES, EXTEND) }
        fun albumEndArgs() = Bundle().apply { putInt(ARG_MINUTES, ALBUM_END) }
        fun queueEndArgs() = Bundle().apply { putInt(ARG_MINUTES, QUEUE_END) }
    }
}
