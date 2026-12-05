package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class TrackDetailsTest {

    @Test
    fun `le format donne l'extension, et le type annoncé quand il est connu`() {
        assertEquals("FLAC", TrackDetails.format("flac", null))
        assertEquals("MP3 (audio/mpeg)", TrackDetails.format("mp3", "audio/mpeg"))
        assertEquals("OGG", TrackDetails.format(" ogg ", " "))
        assertEquals("?", TrackDetails.format("", null))
    }

    @Test
    fun `le débit est arrondi au kilobit`() {
        assertEquals("320 kb/s", TrackDetails.bitrate(320_000))
        assertEquals("129 kb/s", TrackDetails.bitrate(128_700))
        assertNull(TrackDetails.bitrate(null))
        assertNull(TrackDetails.bitrate(0))
    }

    @Test
    fun `la fréquence s'écrit en kilohertz avec une virgule`() {
        assertEquals("44,1 kHz", TrackDetails.sampleRate(44_100))
        assertEquals("48 kHz", TrackDetails.sampleRate(48_000))
        assertEquals("96 kHz", TrackDetails.sampleRate(96_000))
        assertNull(TrackDetails.sampleRate(null))
        assertNull(TrackDetails.sampleRate(-1))
    }

    @Test
    fun `la taille prend l'unité qui convient`() {
        assertEquals("850 o", TrackDetails.size(850))
        assertEquals("12 Ko", TrackDetails.size(12_345))
        assertEquals("4,2 Mo", TrackDetails.size(4_200_000))
        assertEquals("1,1 Go", TrackDetails.size(1_100_000_000))
    }

    @Test
    fun `la date d'ajout s'écrit en français, et rien si elle est inconnue`() {
        // 2026-12-05 12:00 UTC
        assertEquals("5 décembre 2026", TrackDetails.dateAdded(1_796_472_000, ZoneOffset.UTC))
        assertNull(TrackDetails.dateAdded(0, ZoneOffset.UTC))
    }
}
