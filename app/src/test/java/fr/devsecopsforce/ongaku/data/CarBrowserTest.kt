package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CarBrowserTest {

    private val labels = CarBrowser.Labels(
        "Favoris",
        "Listes",
        "Albums",
        "Artistes",
        "Ajouts récents",
        "Plus",
        "Les plus écoutés",
        "Genres",
        "Listes par règle",
        "Dossiers",
        "Genre inconnu",
    )
    private val tracks = listOf(
        track(1, title = "One", artist = "Daft Punk", album = "Discovery", albumId = 1, trackNumber = 1, dateAddedSeconds = 10),
        track(2, title = "Two", artist = "Daft Punk", album = "Discovery", albumId = 1, trackNumber = 2, dateAddedSeconds = 30),
        track(3, title = "Punk Song", artist = "Other", album = "R&B/Soul #1", albumId = 2, dateAddedSeconds = 20),
    )
    private val source = CarBrowser.Source(
        tracks,
        AppData(favorites = setOf(3, 1), playlists = listOf(Playlist("p1", "Route", listOf(3, 1, 99)))),
        mergeFeaturing = true,
    )

    @Test
    fun `la racine tient en quatre entrées, le reste est sous Plus`() {
        val root = CarBrowser.children(CarBrowser.ROOT, source, labels)!!
        assertEquals(listOf("Favoris", "Listes", "Albums", "Plus"), root.map { it.title })
        assertTrue(root.all { it.browsable })
        assertEquals(
            listOf("Artistes", "Ajouts récents", "Les plus écoutés", "Genres", "Listes par règle", "Dossiers"),
            CarBrowser.children(CarBrowser.MORE, source, labels)!!.map { it.title },
        )
    }

    @Test
    fun `genres, listes par règle, plus écoutés et dossiers`() {
        val library = listOf(
            track(1, genre = "Rock", folder = "Music"),
            track(2, genre = "", folder = "Music/Live #2"),
            track(3, genre = "Rock", folder = "Music/Live #2/Soir"),
        )
        val car = CarBrowser.Source(
            library,
            AppData(ruleLists = listOf(RuleList("r1", "Cinq étoiles", minRating = 5)), ratings = mapOf(2L to 5, 3L to 4)),
            mergeFeaturing = true,
            counts = mapOf(3L to 7, 1L to 2),
        )
        fun ids(parent: String) = CarBrowser.children(parent, car, labels)!!.map { it.id }

        assertEquals(listOf("genre/genre:rock", "genre/genre:"), ids(CarBrowser.GENRES))
        assertEquals(listOf(2L), CarBrowser.tracksOf("genre/genre:", car)!!.map { it.id })
        assertEquals(listOf("rule/r1"), ids(CarBrowser.RULES))
        assertEquals(listOf(2L), CarBrowser.tracksOf("rule/r1", car)!!.map { it.id })
        assertEquals(listOf(3L, 1L), CarBrowser.tracksOf(CarBrowser.MOST_PLAYED, car)!!.map { it.id })

        assertEquals(listOf("folder/Music"), ids(CarBrowser.FOLDERS))
        assertEquals(listOf("folder/Music/Live #2", "folder/Music#1"), ids("folder/Music"))
        val inside = ids("folder/Music/Live #2")
        assertEquals(listOf("folder/Music/Live #2/Soir", "folder/Music/Live #2#2"), inside)
        assertEquals(listOf(2L) to 0, CarBrowser.playFrom(inside.last(), car)?.let { (list, i) -> list.map { it.id } to i })
        assertNull(CarBrowser.children("folder/Disparu", car, labels))

        assertEquals("Soir", CarBrowser.folder("folder/Music/Live #2/Soir", car, labels)?.title)
        assertEquals("Music", CarBrowser.folder("folder/Music", car, labels)?.title)
        assertEquals("Rock", CarBrowser.folder("genre/genre:rock", car, labels)?.title)
        assertEquals("Dossiers", CarBrowser.folder(CarBrowser.FOLDERS, car, labels)?.title)
        assertNull(CarBrowser.folder("rule/disparue", car, labels))
    }

    @Test
    fun `listes, albums et artistes s'ouvrent sur leurs morceaux`() {
        val playlists = CarBrowser.children(CarBrowser.PLAYLISTS, source, labels)!!
        assertEquals(listOf("playlist/p1"), playlists.map { it.id })
        // Morceau disparu (99) ignoré, ordre de la liste gardé.
        assertEquals(listOf(3L, 1L), CarBrowser.children("playlist/p1", source, labels)!!.map { it.track?.id })

        val album = CarBrowser.children(CarBrowser.ALBUMS, source, labels)!!.first { it.title == "Discovery" }
        assertEquals(listOf(1L, 2L), CarBrowser.children(album.id, source, labels)!!.map { it.track?.id })

        val artist = CarBrowser.children(CarBrowser.ARTISTS, source, labels)!!.first { it.title == "Daft Punk" }
        assertEquals(2, CarBrowser.children(artist.id, source, labels)!!.size)
    }

    @Test
    fun `favoris et ajouts récents`() {
        assertEquals(listOf(1L, 3L), CarBrowser.tracksOf(CarBrowser.FAVORITES, source)!!.map { it.id })
        assertEquals(listOf(2L, 3L, 1L), CarBrowser.tracksOf(CarBrowser.RECENT, source)!!.map { it.id })
    }

    @Test
    fun `un morceau touché lance tout son dossier à partir de lui, même si la clé contient des signes`() {
        val album = CarBrowser.children(CarBrowser.ALBUMS, source, labels)!!.first { it.title == "R&B/Soul #1" }
        val song = CarBrowser.children(album.id, source, labels)!!.single()
        assertEquals(album.id to 3L, CarBrowser.parseTrackId(song.id))
        assertEquals(listOf(3L) to 0, CarBrowser.playFrom(song.id, source)?.let { (list, i) -> list.map { it.id } to i })

        val second = CarBrowser.playFrom("${CarBrowser.FAVORITES}#3", source)!!
        assertEquals(1, second.second)
    }

    @Test
    fun `identifiants inconnus ou périmés`() {
        assertNull(CarBrowser.children("inconnu", source, labels))
        assertNull(CarBrowser.parseTrackId(CarBrowser.ALBUMS))
        assertNull(CarBrowser.playFrom("playlist/disparue#1", source))
        assertNull(CarBrowser.playFrom("${CarBrowser.FAVORITES}#2", source))
    }

    @Test
    fun `recherche vocale, l'artiste nommé exactement passe devant`() {
        assertEquals(listOf(1L, 2L), CarBrowser.search("daft punk", source).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), CarBrowser.search("PUNK", source).map { it.id }.sorted())
        assertEquals(emptyList<Track>(), CarBrowser.search("  ", source))
    }
}
