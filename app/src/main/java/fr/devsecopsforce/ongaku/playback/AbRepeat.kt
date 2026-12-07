// Répétition d'un passage : un point de départ A, un point de fin B, et la lecture revient à A.
// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.os.Bundle
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.PlayerMessage
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Passage répété ; [endMs] vaut null tant que seul le départ est marqué. */
data class AbRepeatState(val startMs: Long, val endMs: Long?)

internal object AbRepeatRules {
    const val MIN_LENGTH_MS = 1_000L

    /** Laisse au lecteur le temps de revenir avant la fin du morceau. */
    const val END_MARGIN_MS = 500L

    /** Fin du passage marquée à [positionMs] ; null s'il serait trop court. */
    fun end(startMs: Long, positionMs: Long, durationMs: Long?): Long? {
        val end = if (durationMs == null) positionMs else minOf(positionMs, durationMs - END_MARGIN_MS)
        return end.takeIf { it - startMs >= MIN_LENGTH_MS }
    }
}

/**
 * Côté service, pour que le passage tourne écran éteint. Une seule commande, trois temps : marquer A,
 * marquer B, arrêter. Un autre morceau ou une autre file arrête la répétition.
 */
class AbRepeat(private val crossfade: () -> CrossfadeController?) : Player.Listener {
    private var listened: Player? = null
    private var message: PlayerMessage? = null

    fun next() {
        val controller = crossfade() ?: return
        val player = controller.player
        val current = _state.value
        when {
            current == null -> {
                if (player.mediaItemCount == 0) return
                listened = player.also { it.addListener(this) }
                // Pas de fondu vers le suivant tant qu'un passage se marque ou se répète.
                controller.holdTrack = true
                _state.value = AbRepeatState(player.currentPosition, null)
            }
            current.endMs == null -> {
                val duration = player.duration.takeUnless { it == C.TIME_UNSET }
                val end = AbRepeatRules.end(current.startMs, player.currentPosition, duration) ?: return clear()
                message = player.createMessage { _, _ -> player.seekTo(current.startMs) }
                    .setLooper(Looper.getMainLooper())
                    .setPosition(player.currentMediaItemIndex, end)
                    .setDeleteAfterDelivery(false)
                    .send()
                _state.value = current.copy(endMs = end)
                player.seekTo(current.startMs)
            }
            else -> clear()
        }
    }

    fun clear() {
        if (_state.value == null) return
        message?.cancel()
        message = null
        listened?.removeListener(this)
        listened = null
        _state.value = null
        crossfade()?.holdTrack = false
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = clear()

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        // Les positions de la file ont pu bouger : le point B viserait un autre morceau.
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) clear()
    }

    companion object {
        val COMMAND = SessionCommand("fr.devsecopsforce.ongaku.AB_REPEAT", Bundle.EMPTY)

        private val _state = MutableStateFlow<AbRepeatState?>(null)
        val state: StateFlow<AbRepeatState?> = _state.asStateFlow()
    }
}
