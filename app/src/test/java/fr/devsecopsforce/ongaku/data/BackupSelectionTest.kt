package fr.devsecopsforce.ongaku.data

import fr.devsecopsforce.ongaku.data.BackupSelection.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class BackupSelectionTest {

    private val library = listOf(
        track(1, title = "Intro", artist = "Alpha", album = "Premier"),
        track(2, title = "Outro", artist = "Alpha", album = "Premier"),
    )
    private val elsewhere = library.take(1)

    private fun everything(): PlaylistBackup.Imported {
        val data = AppData(
            favorites = setOf(1, 2),
            playlists = listOf(Playlist("p", "Route", listOf(1, 2))),
            ruleLists = listOf(RuleList(id = "r", name = "Rock", genre = "Rock")),
            tagEdits = mapOf(1L to TagEdit(title = "Autre")),
            appBackground = "fond.img",
        )
        val extras = PlaylistBackup.Extras(
            playCounts = mapOf(1L to 3),
            lastPlayed = mapOf(1L to 5L),
            settings = mapOf(
                "ongaku_settings" to mapOf("listened_ms" to 9000L, "crossfade_seconds" to 4),
                "ongaku_appearance" to mapOf("pure_black" to true),
            ),
            appImage = "images/a.img",
        )
        val plays = listOf(Play(PlaylistBackup.MIN_PLAY_TIME_MS + 1000, 1, "Intro", "Alpha", "Premier"))
        val text = PlaylistBackup.serialize(
            data,
            library,
            plays,
            mapOf(LocalDate.of(2025, 5, 1) to 1000L),
            extras,
            appVersion = "0.3.1",
            createdAtMs = 1_700_000_000_000L,
        )
        return PlaylistBackup.parse(text, library)
    }

    @Test
    fun `la date et la version de la sauvegarde se relisent, absentes d'une ancienne`() {
        val imported = everything()
        assertEquals(1_700_000_000_000L, imported.createdAtMs)
        assertEquals("0.3.1", imported.appVersion)
        assertNull(PlaylistBackup.parse(PlaylistBackup.serialize(AppData(), library), library).createdAtMs)
    }

    @Test
    fun `l'aperçu compte chaque partie`() {
        val summary = BackupSelection.summarize(everything())

        assertEquals(1, summary.playlists)
        assertEquals(2, summary.favorites)
        assertEquals(1, summary.ruleLists)
        assertEquals(1, summary.plays)
        assertEquals(1, summary.playCounts)
        assertEquals(1, summary.tagEdits)
        assertEquals(1, summary.images)
        assertEquals(2, summary.settingsFiles)
        assertEquals(3, summary.countOf(Part.PLAYLISTS))
        assertEquals(2, summary.countOf(Part.HISTORY))
        assertEquals(0, summary.missing)
    }

    @Test
    fun `les morceaux introuvables sont listés une fois chacun`() {
        val data = AppData(favorites = setOf(1, 2), playlists = listOf(Playlist("p", "Route", listOf(2, 1, 2))))
        val imported = PlaylistBackup.parse(PlaylistBackup.serialize(data, library), elsewhere)

        assertEquals(listOf(PlaylistBackup.MissingTrack("Outro", "Alpha", "Premier")), imported.missingList)
        assertEquals(1, BackupSelection.summarize(imported).missing)
        // Le compteur de l'import compte chaque occurrence, comme avant.
        assertEquals(3, imported.missingTracks)
    }

    @Test
    fun `par défaut tout sauf les réglages`() {
        assertEquals(Part.entries.toSet() - Part.SETTINGS, BackupSelection.DEFAULT_PARTS)
    }

    @Test
    fun `sans rien de coché, rien ne reste`() {
        val none = BackupSelection.select(everything(), emptySet())

        assertTrue(none.favorites.isEmpty() && none.playlists.isEmpty() && none.ruleLists.isEmpty())
        assertTrue(none.history.isEmpty() && none.listeningDays.isEmpty() && none.playCounts.isEmpty())
        assertTrue(none.tagEdits.isEmpty() && none.settings.isEmpty())
        assertNull(none.appImage)
        assertEquals(emptySet<String>(), PlaylistBackup.neededImages(AppData(), none))
        assertEquals(AppData(), PlaylistBackup.merge(AppData(), none) { "id" })
    }

    @Test
    fun `les parties par défaut laissent les réglages de côté`() {
        val picked = BackupSelection.select(everything(), BackupSelection.DEFAULT_PARTS)

        assertEquals(setOf(1L, 2L), picked.favorites)
        assertEquals(1, picked.ruleLists.size)
        assertEquals(1, picked.history.size)
        assertEquals(1, picked.tagEdits.size)
        assertEquals("images/a.img", picked.appImage)
        // Seul le temps total écouté suit l'historique.
        assertEquals(mapOf("ongaku_settings" to mapOf<String, Any>("listened_ms" to 9000L)), picked.settings)
    }

    @Test
    fun `une partie décochée n'écrit rien d'elle`() {
        val picked = BackupSelection.select(everything(), setOf(Part.PLAYLISTS))

        assertEquals(1, picked.playlists.size)
        assertTrue(picked.ruleLists.isEmpty())
        assertTrue(picked.history.isEmpty() && picked.playCounts.isEmpty())
        assertTrue(picked.settings.isEmpty())
        assertTrue(picked.tagEdits.isEmpty())
        assertNull(picked.appImage)
        assertFalse(PlaylistBackup.neededImages(AppData(), picked).isNotEmpty())
    }

    @Test
    fun `les réglages cochés passent en entier`() {
        val picked = BackupSelection.select(everything(), setOf(Part.SETTINGS))

        assertEquals(everything().settings, picked.settings)
    }

    @Test
    fun `les images cochées sont les seules copiées`() {
        val picked = BackupSelection.select(everything(), setOf(Part.IMAGES))

        assertEquals(setOf("images/a.img"), PlaylistBackup.neededImages(AppData(), picked))
        assertTrue(picked.tagEdits.isEmpty())
    }
}
