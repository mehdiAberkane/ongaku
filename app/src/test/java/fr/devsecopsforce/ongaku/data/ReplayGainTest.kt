package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {

    private val tags = ReplayGainTags(trackDb = -8f, albumDb = -5f)

    @Test
    fun `un gain s'écrit avec ou sans unité, signe, majuscules ou virgule`() {
        assertEquals(-6.54f, ReplayGain.parseDb("-6.54 dB")!!, 0.001f)
        assertEquals(3.2f, ReplayGain.parseDb("+3,2 dB")!!, 0.001f)
        assertEquals(-1f, ReplayGain.parseDb(" -1.00DB ")!!, 0.001f)
        assertEquals(0f, ReplayGain.parseDb("0")!!, 0.001f)
    }

    @Test
    fun `un gain illisible ou absurde est ignoré`() {
        assertNull(ReplayGain.parseDb(null))
        assertNull(ReplayGain.parseDb(""))
        assertNull(ReplayGain.parseDb("fort"))
        assertNull(ReplayGain.parseDb("NaN"))
        assertNull(ReplayGain.parseDb("Infinity dB"))
        assertNull(ReplayGain.parseDb("-900 dB"))
    }

    @Test
    fun `les étiquettes se reconnaissent quelle que soit la casse, la première gagne`() {
        val read = ReplayGain.fromEntries(
            listOf(
                "TITLE" to "Aube",
                "REPLAYGAIN_TRACK_GAIN" to "-8.5 dB",
                "replaygain_album_gain" to "-6.0 dB",
                "REPLAYGAIN_TRACK_GAIN" to "-1 dB",
                "REPLAYGAIN_TRACK_PEAK" to "0.98",
            ),
        )

        assertEquals(ReplayGainTags(trackDb = -8.5f, albumDb = -6f), read)
        assertTrue(ReplayGain.fromEntries(listOf("TITLE" to "Aube")).isEmpty)
    }

    @Test
    fun `une étiquette illisible laisse la suivante valable`() {
        val read = ReplayGain.fromEntries(
            listOf("REPLAYGAIN_TRACK_GAIN" to "?", "REPLAYGAIN_TRACK_GAIN" to "-4 dB"),
        )

        assertEquals(-4f, read.trackDb!!, 0.001f)
    }

    @Test
    fun `le mode choisit le gain de la piste ou de l'album, et se rabat sur l'autre`() {
        assertNull(ReplayGain.gainDb(tags, ReplayGainMode.OFF))
        assertEquals(-8f, ReplayGain.gainDb(tags, ReplayGainMode.TRACK)!!, 0f)
        assertEquals(-5f, ReplayGain.gainDb(tags, ReplayGainMode.ALBUM)!!, 0f)
        assertEquals(-5f, ReplayGain.gainDb(ReplayGainTags(albumDb = -5f), ReplayGainMode.TRACK)!!, 0f)
        assertEquals(-8f, ReplayGain.gainDb(ReplayGainTags(trackDb = -8f), ReplayGainMode.ALBUM)!!, 0f)
        assertNull(ReplayGain.gainDb(ReplayGainTags.NONE, ReplayGainMode.TRACK))
    }

    @Test
    fun `sans étiquette ou réglage coupé, le volume ne change pas`() {
        assertEquals(1f, ReplayGain.volume(ReplayGainTags.NONE, ReplayGainMode.TRACK, 6), 0f)
        assertEquals(1f, ReplayGain.volume(tags, ReplayGainMode.OFF, 0), 0f)
    }

    @Test
    fun `un morceau trop fort est baissé du gain, plus la préamplification`() {
        // -6 dB, c'est à peu près la moitié de l'amplitude.
        assertEquals(0.5012f, ReplayGain.volume(ReplayGainTags(trackDb = -6f), ReplayGainMode.TRACK, 0), 0.001f)
        assertEquals(0.3162f, ReplayGain.volume(ReplayGainTags(trackDb = -6f), ReplayGainMode.TRACK, -4), 0.001f)
        assertEquals(0.7943f, ReplayGain.volume(ReplayGainTags(trackDb = -6f), ReplayGainMode.TRACK, 4), 0.001f)
    }

    @Test
    fun `un morceau n'est jamais amplifié, le volume ne dépasse pas 1`() {
        assertEquals(1f, ReplayGain.volume(ReplayGainTags(trackDb = 5f), ReplayGainMode.TRACK, 0), 0f)
        assertEquals(1f, ReplayGain.volume(ReplayGainTags(trackDb = -2f), ReplayGainMode.TRACK, 6), 0f)
    }

    @Test
    fun `la préamplification est bornée`() {
        val gain = ReplayGainTags(trackDb = -20f)
        val max = ReplayGain.volume(gain, ReplayGainMode.TRACK, 99)
        val min = ReplayGain.volume(gain, ReplayGainMode.TRACK, -99)

        assertEquals(ReplayGain.volume(gain, ReplayGainMode.TRACK, ReplayGain.MAX_PREAMP_DB), max, 0f)
        assertEquals(ReplayGain.volume(gain, ReplayGainMode.TRACK, ReplayGain.MIN_PREAMP_DB), min, 0f)
        assertTrue(min in 0f..max)
    }

    @Test
    fun `l'écran d'infos décrit les gains lus, ou rien`() {
        assertEquals("-8,5 dB (piste), -6,0 dB (album)", ReplayGain.describe(ReplayGainTags(-8.5f, -6f)))
        assertEquals("+2,5 dB (piste)", ReplayGain.describe(ReplayGainTags(trackDb = 2.5f)))
        assertNull(ReplayGain.describe(ReplayGainTags.NONE))
    }
}
