// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import fr.devsecopsforce.ongaku.data.DebugLog

/**
 * Écoute le lecteur actif pour le journal de débogage ([DebugLog], ONG-98) : chaque changement de
 * morceau, saut de position, pause ou erreur y est noté avec sa cause, ce qui montre d'où vient un
 * morceau qui repart du début. Sans effet quand le journal est éteint.
 */
class PlaybackDebug(private val context: Context) : Player.Listener {
    private var attached: Player? = null

    /** Suit [player] à la place du lecteur précédent (le fondu enchaîné change de lecteur). */
    fun attach(player: Player) {
        attached?.removeListener(this)
        player.addListener(this)
        attached = player
    }

    fun release() {
        attached?.removeListener(this)
        attached = null
    }

    fun log(text: String) = DebugLog.add(context, text)

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
        log("morceau : ${describe(mediaItem)} [${transitionReason(reason)}]")

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) =
        log("position : ${at(oldPosition)} -> ${at(newPosition)} [${discontinuityReason(reason)}]")

    override fun onPlaybackStateChanged(playbackState: Int) = log("état du lecteur : ${stateName(playbackState)}")

    override fun onIsPlayingChanged(isPlaying: Boolean) = log(if (isPlaying) "lecture" else "arrêt du son")

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
        log("lecture ${if (playWhenReady) "demandée" else "suspendue"} [${playWhenReadyReason(reason)}]")

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = log(
        "lecture retenue par le système : ${if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) "non" else "oui"}",
    )

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        // Les mises à jour de durée sont trop fréquentes : seuls les changements de file comptent.
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) log("file modifiée : ${timeline.windowCount} morceaux")
    }

    override fun onRepeatModeChanged(repeatMode: Int) = log("répétition : $repeatMode")

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = log("lecture aléatoire : $shuffleModeEnabled")

    override fun onPlayerError(error: PlaybackException) = log("ERREUR ${error.errorCodeName} : ${error.message}")

    companion object {
        private const val TITLE_LENGTH = 40

        fun describe(item: MediaItem?): String = item?.let {
            "#${it.mediaId} ${it.mediaMetadata.title?.toString().orEmpty().take(TITLE_LENGTH)}".trimEnd()
        } ?: "aucun"

        private fun at(position: Player.PositionInfo) = "${describe(position.mediaItem)} à ${position.positionMs} ms"

        fun transitionReason(reason: Int) = when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
            else -> "?$reason"
        }

        fun discontinuityReason(reason: Int) = when (reason) {
            Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> "AUTO_TRANSITION"
            Player.DISCONTINUITY_REASON_SEEK -> "SEEK"
            Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> "SEEK_ADJUSTMENT"
            Player.DISCONTINUITY_REASON_SKIP -> "SKIP"
            Player.DISCONTINUITY_REASON_REMOVE -> "REMOVE"
            Player.DISCONTINUITY_REASON_INTERNAL -> "INTERNAL"
            else -> "?$reason"
        }

        fun playWhenReadyReason(reason: Int) = when (reason) {
            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "USER_REQUEST"
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "AUDIO_BECOMING_NOISY"
            Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE"
            Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "END_OF_MEDIA_ITEM"
            Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "SUPPRESSED_TOO_LONG"
            else -> "?$reason"
        }

        fun stateName(state: Int) = when (state) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "?$state"
        }

        /** Commandes reçues d'une application ou de la voiture qui peuvent déplacer la lecture ; null pour les autres. */
        fun commandName(command: Int): String? = when (command) {
            Player.COMMAND_PLAY_PAUSE -> "lecture/pause"
            Player.COMMAND_PREPARE -> "préparation"
            Player.COMMAND_STOP -> "arrêt"
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION -> "début du morceau"
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> "saut dans le morceau"
            Player.COMMAND_SEEK_TO_PREVIOUS -> "précédent"
            Player.COMMAND_SEEK_TO_NEXT -> "suivant"
            Player.COMMAND_SEEK_TO_MEDIA_ITEM -> "saut vers un morceau"
            Player.COMMAND_SET_MEDIA_ITEM -> "nouveau morceau"
            Player.COMMAND_CHANGE_MEDIA_ITEMS -> "changement de file"
            else -> null
        }
    }
}
