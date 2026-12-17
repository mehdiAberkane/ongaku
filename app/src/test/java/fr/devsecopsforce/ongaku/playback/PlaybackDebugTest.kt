package fr.devsecopsforce.ongaku.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import fr.devsecopsforce.ongaku.data.DebugLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PlaybackDebugTest {
    private val context = RuntimeEnvironment.getApplication()
    private val debug = PlaybackDebug(context)

    private fun item(id: String, title: String) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        .build()

    private fun position(item: MediaItem?, ms: Long) = Player.PositionInfo(null, 0, item, null, 0, ms, ms, -1, -1)

    private fun last() = DebugLog.lines(context).last().substringAfter("  ")

    @Before
    fun enabled() {
        DebugLog.reset()
        File(context.filesDir, "debug.log").delete()
        DebugLog.setEnabled(context, true)
    }

    @Test
    fun `un changement de morceau note le morceau et sa cause`() {
        debug.onMediaItemTransition(item("12", "Aube"), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertEquals("morceau : #12 Aube [AUTO]", last())

        debug.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        assertEquals("morceau : aucun [PLAYLIST_CHANGED]", last())
    }

    @Test
    fun `un saut de position note d'où il vient et sa cause`() {
        val aube = item("12", "Aube")

        debug.onPositionDiscontinuity(position(aube, 31_000), position(aube, 0), Player.DISCONTINUITY_REASON_SEEK)

        assertEquals("position : #12 Aube à 31000 ms -> #12 Aube à 0 ms [SEEK]", last())
    }

    @Test
    fun `pauses et lecture avec leur cause`() {
        debug.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        assertEquals("lecture suspendue [AUDIO_FOCUS_LOSS]", last())

        debug.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
        assertEquals("lecture demandée [REMOTE]", last())

        debug.onIsPlayingChanged(true)
        assertEquals("lecture", last())
        debug.onIsPlayingChanged(false)
        assertEquals("arrêt du son", last())

        debug.onPlaybackStateChanged(Player.STATE_BUFFERING)
        assertEquals("état du lecteur : BUFFERING", last())

        debug.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS)
        assertEquals("lecture retenue par le système : oui", last())
        debug.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
        assertEquals("lecture retenue par le système : non", last())
    }

    @Test
    fun `réglages de répétition et d'ordre, erreurs`() {
        debug.onRepeatModeChanged(Player.REPEAT_MODE_ONE)
        assertEquals("répétition : 1", last())
        debug.onShuffleModeEnabledChanged(true)
        assertEquals("lecture aléatoire : true", last())

        debug.onPlayerError(PlaybackException("fichier illisible", null, PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertEquals("ERREUR ERROR_CODE_DECODING_FAILED : fichier illisible", last())
    }

    @Test
    fun `seul un changement de file est noté, pas une mise à jour de durée`() {
        val before = DebugLog.lines(context).size
        debug.onTimelineChanged(androidx.media3.common.Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        assertEquals(before, DebugLog.lines(context).size)

        debug.onTimelineChanged(androidx.media3.common.Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        assertEquals("file modifiée : 0 morceaux", last())
    }

    @Test
    fun `éteint, rien n'est noté`() {
        DebugLog.setEnabled(context, false)
        val before = DebugLog.lines(context).size

        debug.onIsPlayingChanged(true)
        debug.log("fondu : début")

        assertEquals(before, DebugLog.lines(context).size)
    }

    @Test
    fun `noms des causes inconnues et des commandes suivies`() {
        assertEquals("?99", PlaybackDebug.transitionReason(99))
        assertEquals("?99", PlaybackDebug.discontinuityReason(99))
        assertEquals("?99", PlaybackDebug.playWhenReadyReason(99))
        assertEquals("?99", PlaybackDebug.stateName(99))
        assertEquals("aucun", PlaybackDebug.describe(null))
        assertEquals("#7", PlaybackDebug.describe(MediaItem.Builder().setMediaId("7").build()))
        assertEquals("précédent", PlaybackDebug.commandName(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertNull(PlaybackDebug.commandName(Player.COMMAND_SET_VOLUME))
    }

    @Test
    fun `un long titre est coupé`() {
        val text = PlaybackDebug.describe(item("1", "x".repeat(100)))

        assertTrue(text, text.length < 60)
    }
}
