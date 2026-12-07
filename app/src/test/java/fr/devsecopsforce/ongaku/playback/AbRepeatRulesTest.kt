package fr.devsecopsforce.ongaku.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AbRepeatRulesTest {

    @Test
    fun `le passage finit là où la fin est marquée`() {
        assertEquals(12_000L, AbRepeatRules.end(startMs = 4_000, positionMs = 12_000, durationMs = 60_000))
        assertEquals(12_000L, AbRepeatRules.end(startMs = 4_000, positionMs = 12_000, durationMs = null))
    }

    @Test
    fun `marquée à la toute fin, la répétition revient avant le morceau suivant`() {
        assertEquals(59_500L, AbRepeatRules.end(startMs = 4_000, positionMs = 59_900, durationMs = 60_000))
    }

    @Test
    fun `un passage de moins d'une seconde n'est pas répété`() {
        assertNull(AbRepeatRules.end(startMs = 4_000, positionMs = 4_500, durationMs = 60_000))
        // Retour en arrière avant le départ.
        assertNull(AbRepeatRules.end(startMs = 4_000, positionMs = 1_000, durationMs = 60_000))
    }
}
