package fr.devsecopsforce.ongaku.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndlessQueueRulesTest {
    private fun extend(
        enabled: Boolean = true,
        playing: Boolean = true,
        repeating: Boolean = false,
        stopsAtTrackEnd: Boolean = false,
        left: Int = 0,
    ) = EndlessQueueRules.shouldExtend(enabled, playing, repeating, stopsAtTrackEnd, left)

    @Test
    fun `la file se complète à l'approche de la fin`() {
        assertTrue(extend(left = 0))
        assertTrue(extend(left = EndlessQueueRules.WHEN_LEFT))
        assertFalse(extend(left = EndlessQueueRules.WHEN_LEFT + 1))
    }

    @Test
    fun `rien sans le réglage, en pause, en répétition ou avant un arrêt à la fin du morceau`() {
        assertFalse(extend(enabled = false))
        assertFalse(extend(playing = false))
        assertFalse(extend(repeating = true))
        assertFalse(extend(stopsAtTrackEnd = true))
    }
}
