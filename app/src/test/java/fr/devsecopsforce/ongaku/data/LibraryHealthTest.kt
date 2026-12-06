package fr.devsecopsforce.ongaku.data

import androidx.media3.common.PlaybackException
import fr.devsecopsforce.ongaku.data.LibraryHealth.MissingTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LibraryHealthTest {

    @Test
    fun `les doublons ont le même titre et le même artiste, sans casse, accents ni feat`() {
        val tracks = listOf(
            track(1, title = "Été", artist = "Zaz", folder = "Music/B", durationMs = 200_000),
            track(2, title = "ete", artist = "ZAZ feat. Invité", folder = "Music/A", durationMs = 201_500),
            track(3, title = "Autre", artist = "Zaz", durationMs = 200_000),
        )

        val groups = LibraryHealth.duplicates(tracks)

        // Rangés par dossier dans le groupe.
        assertEquals(listOf(listOf(2L, 1L)), groups.map { group -> group.map { it.id } })
    }

    @Test
    fun `deux morceaux de même nom mais de durées éloignées ne sont pas des doublons`() {
        val tracks = listOf(
            track(1, title = "Intro", artist = "Alpha", durationMs = 60_000),
            track(2, title = "Intro", artist = "Alpha", durationMs = 60_000 + LibraryHealth.DURATION_TOLERANCE_MS + 1),
        )

        assertEquals(emptyList<List<Track>>(), LibraryHealth.duplicates(tracks))
    }

    @Test
    fun `un groupe de durées proches se détache d'un morceau plus long de même nom`() {
        val tracks = listOf(
            track(1, title = "Live", artist = "Alpha", durationMs = 100_000),
            track(2, title = "Live", artist = "Alpha", durationMs = 101_000),
            track(3, title = "Live", artist = "Alpha", durationMs = 400_000),
        )

        assertEquals(listOf(setOf(1L, 2L)), LibraryHealth.duplicates(tracks).map { group -> group.map { it.id }.toSet() })
    }

    @Test
    fun `sans titre ou sans artiste, un morceau n'est comparé à aucun autre`() {
        val tracks = listOf(
            track(1, title = "Sans titre", titleMissing = true, artist = "Alpha"),
            track(2, title = "Sans titre", titleMissing = true, artist = "Alpha"),
            track(3, title = "Intro", artist = "Artiste inconnu", artistMissing = true),
            track(4, title = "Intro", artist = "Artiste inconnu", artistMissing = true),
        )

        assertEquals(emptyList<List<Track>>(), LibraryHealth.duplicates(tracks))
    }

    @Test
    fun `les groupes de doublons se suivent par titre`() {
        val tracks = listOf(
            track(1, title = "Zèbre", artist = "A"),
            track(2, title = "Zèbre", artist = "A"),
            track(3, title = "Aube", artist = "A"),
            track(4, title = "Aube", artist = "A"),
        )

        assertEquals(listOf("Aube", "Zèbre"), LibraryHealth.duplicates(tracks).map { it.first().title })
        assertEquals(4, LibraryHealth.duplicateTracks(tracks).size)
    }

    @Test
    fun `les tags manquants sont listés avec lesquels manquent`() {
        val tracks = listOf(
            track(1, title = "Sans titre", titleMissing = true, folder = "Music/B"),
            track(2, artist = "Artiste inconnu", artistMissing = true, albumMissing = true, folder = "Music/A"),
            track(3),
        )

        assertEquals(listOf(2L, 1L), LibraryHealth.withMissingTags(tracks).map { it.id })
        assertEquals(listOf(MissingTag.ARTIST, MissingTag.ALBUM), LibraryHealth.missingTags(tracks[1]))
        assertEquals(emptyList<MissingTag>(), LibraryHealth.missingTags(tracks[2]))
    }

    @Test
    fun `un tag corrigé dans Ongaku n'est plus signalé`() {
        val file = track(1, title = "Sans titre", titleMissing = true, artist = "Artiste inconnu", artistMissing = true)

        val shown = TagEdits.apply(file, TagEdit(title = "Aube"), coverUri = { android.net.Uri.EMPTY })

        assertEquals(listOf(MissingTag.ARTIST), LibraryHealth.missingTags(shown))
        assertTrue(LibraryHealth.withMissingTags(listOf(file)).isNotEmpty())
    }

    @Test
    fun `les albums sans pochette sont ceux que le test refuse`() {
        val withCover = TrackGroup("album:a", "A", "", null, emptyList())
        val without = TrackGroup("album:b", "B", "", null, emptyList())

        assertEquals(listOf(without), LibraryHealth.albumsWithoutCover(listOf(withCover, without)) { it === withCover })
    }

    @Test
    fun `les fichiers illisibles sont ceux de la bibliothèque encore présents`() {
        val tracks = listOf(track(1, folder = "Music/B"), track(2, folder = "Music/A"), track(3))

        assertEquals(listOf(2L, 1L), LibraryHealth.unreadable(tracks, setOf(1, 2, 99)).map { it.id })
    }

    @Test
    fun `seules les erreurs dues au fichier sont retenues`() {
        assertTrue(UnreadableFiles.isFileFault(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertTrue(UnreadableFiles.isFileFault(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertTrue(UnreadableFiles.isFileFault(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(UnreadableFiles.isFileFault(PlaybackException.ERROR_CODE_IO_NO_PERMISSION))
        assertFalse(UnreadableFiles.isFileFault(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertFalse(UnreadableFiles.isFileFault(PlaybackException.ERROR_CODE_UNSPECIFIED))
    }

    @Test
    fun `les erreurs de lecture se notent, s'effacent et suivent les identifiants`() {
        val unreadable = UnreadableFiles(RuntimeEnvironment.getApplication())
        unreadable.prefs.edit().clear().commit()

        unreadable.record(1, nowMs = 1_000)
        unreadable.record(2, nowMs = 2_000)
        unreadable.record(3, nowMs = 3_000)
        unreadable.clear(3)
        assertEquals(mapOf(1L to 1_000L, 2L to 2_000L), unreadable.all())
        assertEquals(setOf(1L, 2L), unreadable.referencedIds())

        // Deux anciens identifiants vers un même morceau : la plus récente erreur reste.
        unreadable.remap(mapOf(1L to 20L, 2L to 20L))
        assertEquals(mapOf(20L to 2_000L), unreadable.all())

        unreadable.forget(setOf(20))
        assertEquals(emptyMap<Long, Long>(), unreadable.all())
    }
}
