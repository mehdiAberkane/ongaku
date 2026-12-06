package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PlaybackRulesTest {

    private val context = RuntimeEnvironment.getApplication()
    private val hour = 3_600_000L

    @Before
    fun setUp() {
        PlaybackSettings(context).prefs.edit().clear().commit()
        TrackPositions(context).prefs.edit().clear().commit()
    }

    @Test
    fun `la vitesse reste entre 0,5 et 2`() {
        assertEquals(0.5f, PlaybackRules.speed(0.1f), 0f)
        assertEquals(2f, PlaybackRules.speed(3f), 0f)
        assertEquals(1.25f, PlaybackRules.speed(1.25f), 0f)
    }

    @Test
    fun `hauteur gardée ou qui suit la vitesse`() {
        assertEquals(1f, PlaybackRules.pitch(1.5f, keepPitch = true), 0f)
        assertEquals(1.5f, PlaybackRules.pitch(1.5f, keepPitch = false), 0f)
        assertEquals(2f, PlaybackRules.pitch(9f, keepPitch = false), 0f)
    }

    @Test
    fun `libellé de la vitesse sans zéro inutile`() {
        assertEquals("1×", PlaybackRules.speedLabel(1f))
        assertEquals("1,5×", PlaybackRules.speedLabel(1.5f))
        assertEquals("0,75×", PlaybackRules.speedLabel(0.75f))
        assertEquals("1,25×", PlaybackRules.speedLabel(1.25f))
        assertEquals("2×", PlaybackRules.speedLabel(2f))
        assertEquals("0,5×", PlaybackRules.speedLabel(0.5f))
    }

    @Test
    fun `morceau long selon le seuil, 0 pour jamais`() {
        assertTrue(PlaybackRules.isLong(20 * 60_000L, 20))
        assertFalse(PlaybackRules.isLong(20 * 60_000L - 1, 20))
        assertFalse(PlaybackRules.isLong(hour, 0))
    }

    @Test
    fun `position retenue seulement au milieu d'un morceau long`() {
        val duration = hour
        assertEquals(1_800_000L, PlaybackRules.positionToStore(1_800_000, duration, 10))
        // Tout début, quasi fin : rien à retenir.
        assertNull(PlaybackRules.positionToStore(5_000, duration, 10))
        assertNull(PlaybackRules.positionToStore(duration - 5_000, duration, 10))
        // Morceau court, ou reprise désactivée.
        assertNull(PlaybackRules.positionToStore(120_000, 4 * 60_000L, 10))
        assertNull(PlaybackRules.positionToStore(1_800_000, duration, 0))
    }

    @Test
    fun `reprise au départ du morceau seulement`() {
        assertEquals(1_800_000L, PlaybackRules.resumeAt(1_800_000, 0, hour, 10))
        // Le morceau démarre déjà plus loin (reprise de la file, saut voulu) : on n'y touche pas.
        assertNull(PlaybackRules.resumeAt(1_800_000, 42_000, hour, 10))
        assertNull(PlaybackRules.resumeAt(null, 0, hour, 10))
        // Le seuil a été relevé depuis : le morceau n'est plus « long ».
        assertNull(PlaybackRules.resumeAt(1_800_000, 0, hour, 0))
        assertNull(PlaybackRules.resumeAt(hour - 1_000, 0, hour, 10))
    }

    @Test
    fun `saut sans sortir du morceau`() {
        assertEquals(55_000L, PlaybackRules.skipTarget(25_000, 180_000, 30_000, forward = true))
        assertEquals(0L, PlaybackRules.skipTarget(25_000, 180_000, 30_000, forward = false))
        assertEquals(180_000L, PlaybackRules.skipTarget(170_000, 180_000, 30_000, forward = true))
        assertEquals(35_000L, PlaybackRules.skipTarget(5_000, 0, 30_000, forward = true))
    }

    @Test
    fun `réglages par défaut et valeurs hors liste ramenées`() {
        val settings = PlaybackSettings(context)
        assertEquals(1f, settings.playbackSpeed, 0f)
        assertTrue(settings.keepPitch)
        assertEquals(10, settings.resumeThresholdMinutes)
        assertEquals(10, settings.skipSeconds)
        settings.prefs.edit().putInt("resume_threshold_minutes", 7).putInt("skip_seconds", 15).putFloat("playback_speed", 5f).commit()
        assertEquals(10, settings.resumeThresholdMinutes)
        assertEquals(10, settings.skipSeconds)
        assertEquals(2f, settings.playbackSpeed, 0f)
        settings.playbackSpeed = 1.5f
        settings.keepPitch = false
        assertEquals(1.5f, settings.playbackSpeed, 0f)
        assertFalse(settings.keepPitch)
    }

    @Test
    fun `positions retenues, effacées, oubliées et recalées`() {
        val positions = TrackPositions(context)
        positions.remember(1, 100_000)
        positions.remember(2, 200_000)
        positions.remember(3, 300_000)
        assertEquals(100_000L, positions.get(1))
        assertNull(positions.get(9))
        positions.clear(1)
        assertNull(positions.get(1))

        // Deux anciens identifiants vers un même morceau : la position la plus avancée.
        positions.remap(mapOf(2L to 7L, 3L to 7L))
        assertEquals(mapOf(7L to 300_000L), positions.all())
        positions.forget(setOf(7))
        assertEquals(emptyMap<Long, Long>(), positions.all())
    }
}
