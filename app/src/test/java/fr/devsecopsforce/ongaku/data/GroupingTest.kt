package fr.devsecopsforce.ongaku.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GroupingTest {

    @Test
    fun `un même album réparti dans deux dossiers est fusionné et trié par piste`() {
        val albums = listOf(
            track(1, title = "B", album = "Hybrid", albumId = 10, trackNumber = 2),
            track(2, title = "A", album = "Hybrid", albumId = 20, trackNumber = 1),
        ).albums()

        assertEquals(1, albums.size)
        assertEquals(listOf(2L, 1L), albums.single().tracks.map { it.id })
    }

    @Test
    fun `la fusion ignore la casse et les espaces autour du nom`() {
        val albums = listOf(
            track(1, album = "Hybrid ", albumId = 10),
            track(2, album = "hybrid", albumId = 20),
        ).albums()

        assertEquals(1, albums.size)
    }

    @Test
    fun `deux albums de même nom mais d'artistes différents restent séparés`() {
        val albums = listOf(
            track(1, album = "Best of", artist = "A", albumId = 10),
            track(2, album = "Best of", artist = "B", albumId = 20),
        ).albums()

        assertEquals(2, albums.size)
    }

    @Test
    fun `une compilation reste entière et prend l'artiste le plus présent`() {
        val albums = listOf(
            track(1, album = "Compil", artist = "A", albumId = 10, trackNumber = 1),
            track(2, album = "Compil", artist = "B", albumId = 10, trackNumber = 2),
            track(3, album = "Compil", artist = "B", albumId = 10, trackNumber = 3),
        ).albums()

        assertEquals(1, albums.size)
        assertEquals("B", albums.single().subtitle)
        assertEquals(3, albums.single().tracks.size)
    }

    @Test
    fun `albums triés par nom sans tenir compte de la casse`() {
        val albums = listOf(
            track(1, album = "zeta", albumId = 1),
            track(2, album = "Alpha", albumId = 2),
            track(3, album = "beta", albumId = 3),
        ).albums()

        assertEquals(listOf("Alpha", "beta", "zeta"), albums.map { it.title })
    }

    @Test
    fun `artistes regroupés, comptés et triés`() {
        val artists = listOf(
            track(1, artist = "Zed", album = "Z"),
            track(2, artist = "abba", album = "B", trackNumber = 2),
            track(3, artist = "abba", album = "B", trackNumber = 1),
        ).artists()

        assertEquals(listOf("abba", "Zed"), artists.map { it.title })
        // Le nombre de titres affiché sous l'artiste vient de la taille de sa liste.
        assertEquals(2, artists[0].tracks.size)
        assertEquals(1, artists[1].tracks.size)
        assertEquals(listOf("", ""), artists.map { it.subtitle })
        assertEquals(listOf(3L, 2L), artists[0].tracks.map { it.id })
    }

    @Test
    fun `l'artiste de l'album réunit une compilation répartie dans deux dossiers`() {
        val albums = listOf(
            track(1, album = "Compil", artist = "A", albumId = 10, albumArtist = "Divers"),
            track(2, album = "Compil", artist = "B", albumId = 20, albumArtist = "Divers"),
        ).albums()

        assertEquals(1, albums.size)
        assertEquals("Divers", albums.single().subtitle)
    }

    @Test
    fun `sans artiste d'album, rien ne change`() {
        val albums = listOf(
            track(1, album = "Best of", artist = "A", albumId = 10),
            track(2, album = "Best of", artist = "B", albumId = 20),
        ).albums()

        assertEquals(listOf("A", "B"), albums.map { it.subtitle }.sorted())
    }

    @Test
    fun `les feat sont rattachés à l'artiste principal si l'option est active`() {
        val tracks = listOf(
            track(1, artist = "Ke\$ha"),
            track(2, artist = "Ke\$ha feat. 3OH!3"),
            track(3, artist = "Ke\$ha (ft. Pitbull)"),
            track(4, artist = "Ke\$ha Featuring Iggy"),
            track(5, artist = "Ke\$ha [feat Lil Wayne]"),
        )

        val merged = tracks.artists(mergeFeaturing = true)
        assertEquals(5, merged.size)
        assertEquals(5, merged.single { it.title == "Ke\$ha" }.tracks.size)
        assertEquals(listOf(3L), merged.single { it.title == "Pitbull" }.tracks.map { it.id })
        assertEquals(5, tracks.artists(mergeFeaturing = false).size)
    }

    @Test
    fun `les artistes d'un tag sont coupes aux points-virgules seulement`() {
        assertEquals(listOf("Sum 41", "Nelly", "Ja Rule"), artistNames("Sum 41; Nelly; Ja Rule"))
        assertEquals(listOf("Persona 4 Animation"), artistNames("Persona 4 Animation;"))
        assertEquals(listOf("A", "B"), artistNames(" A ;; B\u0000"))
        assertEquals(listOf("Earth, Wind & Fire"), artistNames("Earth, Wind & Fire"))
        assertEquals(listOf("Simon & Garfunkel"), artistNames("Simon & Garfunkel"))
        assertEquals(listOf("AC/DC"), artistNames("AC/DC"))
        assertEquals(listOf(""), artistNames(""))
    }

    @Test
    fun `chaque nom d'un tag n'est gardé qu'une fois sans casse ni accents`() {
        assertEquals(listOf("\u00c9lectro"), artistNames("\u00c9lectro; electro; ELECTRO"))
    }

    @Test
    fun `feat est coupe dans chaque nom`() {
        assertEquals(listOf("A", "B", "C"), artistNames("A feat. B; C", mergeFeaturing = true))
        assertEquals(listOf("A", "B", "C"), artistNames("A; B (ft. C)", mergeFeaturing = true))
        assertEquals(listOf("A feat. B", "C"), artistNames("A feat. B; C", mergeFeaturing = false))
    }

    @Test
    fun `un morceau a plusieurs artistes est sous chacun une seule fois`() {
        val tracks = listOf(
            track(1, artist = "Sum 41; Nelly; Ja Rule; nelly"),
            track(2, artist = "Nelly", albumId = 2, album = "Autre"),
        )
        val pages = tracks.artists().associateBy { it.title }
        assertEquals(setOf("Sum 41", "Nelly", "Ja Rule"), pages.keys)
        assertEquals(listOf(1L), pages.getValue("Sum 41").tracks.map { it.id })
        assertEquals(2, pages.getValue("Nelly").tracks.size)
        assertEquals("artist:sum 41", tracks[0].artistKey())
    }

    @Test
    fun `un album de plusieurs artistes reste un seul album, reconnu par le premier`() {
        val tracks = listOf(
            track(1, album = "Duo", albumId = 1, albumArtist = "Camille; Zo\u00e9", artist = "Camille; Zo\u00e9"),
            track(2, album = "Duo", albumId = 2, albumArtist = "Camille"),
            track(3, album = "Duo", albumId = 3, albumArtist = "Zo\u00e9; Camille"),
        )
        val albums = tracks.albums()
        assertEquals(2, albums.size)
        assertEquals(listOf(1L, 2L), albums.single { it.tracks.size == 2 }.tracks.map { it.id }.sorted())
        assertEquals("Camille; Zo\u00e9", albums.single { it.tracks.size == 2 }.subtitle)
        val pages = tracks.take(1).artists().associateBy { it.title }
        assertEquals(1, pages.getValue("Camille").tracks.size)
        assertEquals(1, pages.getValue("Zo\u00e9").tracks.size)
    }

    @Test
    fun `un nom qui contient feat n'est pas coupé`() {
        assertEquals("Feather Lane", primaryArtist("Feather Lane", true))
        assertEquals("Swift Featherweight", primaryArtist("Swift Featherweight", true))
        assertEquals("Daft Punk", primaryArtist("Daft Punk", true))
        assertEquals("A", primaryArtist(" A ft. B", true))
        assertEquals("A feat. B", primaryArtist("A feat. B", false))
    }

    @Test
    fun `la casse de l'artiste ne crée pas deux artistes`() {
        val artists = listOf(track(1, artist = "Abba"), track(2, artist = "ABBA"), track(3, artist = "Abba")).artists()

        assertEquals(listOf("Abba"), artists.map { it.title })
    }

    @Test
    fun `un morceau sans artiste prend celui de l'album`() {
        val artists = listOf(track(1, artist = "Artiste inconnu", artistMissing = true, albumArtist = "Zaz")).artists()

        assertEquals(listOf("Zaz"), artists.map { it.title })
    }

    @Test
    fun `la page d'un artiste est découpée par album, du plus récent au plus ancien`() {
        val artist = listOf(
            track(1, album = "Ancien", year = 2001, trackNumber = 2),
            track(2, album = "Récent", year = 2020, trackNumber = 1),
            track(3, album = "Ancien", year = 2001, trackNumber = 1),
            track(4, album = "Sans date"),
        ).artists().single()

        assertEquals(listOf(2L, 3L, 1L, 4L), artist.tracks.map { it.id })
        val rows = artist.rows()
        assertEquals(
            listOf("Récent", "2", "Ancien", "3", "1", "Sans date", "4"),
            rows.map {
                when (it) {
                    is GroupRow.AlbumHeader -> it.title
                    is GroupRow.Song -> it.track.id.toString()
                    is GroupRow.DiscHeader -> "disque ${it.disc}"
                }
            },
        )
        val ancien = rows[2] as GroupRow.AlbumHeader
        assertEquals(2001, ancien.year)
        assertEquals(2, ancien.trackCount)
        // L'index renvoie à la liste de lecture du groupe.
        rows.filterIsInstance<GroupRow.Song>().forEach { assertEquals(it.track, artist.tracks[it.index]) }
    }

    @Test
    fun `un album à plusieurs disques affiche le numéro de chaque disque`() {
        val album = listOf(
            track(1, trackNumber = 2001),
            track(2, trackNumber = 1002),
            track(3, trackNumber = 1001),
        ).albums().single()

        assertEquals(
            listOf("disque 1", "3", "2", "disque 2", "1"),
            album.rows().map {
                when (it) {
                    is GroupRow.AlbumHeader -> it.title
                    is GroupRow.Song -> it.track.id.toString()
                    is GroupRow.DiscHeader -> "disque ${it.disc}"
                }
            },
        )
    }

    @Test
    fun `un album d'un seul disque n'a pas d'en-tête de disque`() {
        val album = listOf(track(1, trackNumber = 1001), track(2, trackNumber = 1002)).albums().single()

        assertEquals(listOf(1L, 2L), album.rows().map { (it as GroupRow.Song).track.id })
    }

    @Test
    fun `les clés des lignes sont uniques`() {
        val artist = listOf(
            track(1, album = "X", trackNumber = 1001),
            track(2, album = "X", trackNumber = 2001),
            track(3, album = "Y", trackNumber = 1001),
            track(4, album = "Y", trackNumber = 2001),
        ).artists().single()

        val keys = artist.rows().map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `la clé d'artiste d'un morceau mène à la page où il est rangé`() {
        val tracks = listOf(
            track(1, artist = "Daft Punk"),
            track(2, artist = "daft punk feat. Pharrell"),
            track(3, artist = "Artiste inconnu", artistMissing = true, albumArtist = "Air"),
        )
        for (merge in listOf(false, true)) {
            val pages = tracks.artists(merge)
            tracks.forEach { track ->
                val page = pages.single { it.key == track.artistKey(merge) }
                assertTrue("${track.id} absent de ${page.key}", track in page.tracks)
            }
        }
        assertEquals("artist:daft punk", tracks[1].artistKey(mergeFeaturing = true))
        assertEquals("artist:air", tracks[2].artistKey())
    }

    private val library = Uri.parse("content://media/external/audio/albumart/10")
    private val own = Uri.parse("file:///data/files/backgrounds/pochette.img")

    @Test
    fun `la pochette choisie dans Ongaku sur un morceau devient celle de l'album, même s'il n'est pas le premier`() {
        val tracks = listOf(
            track(1, album = "Aube", albumId = 10, trackNumber = 1, artworkUri = library),
            track(2, album = "Aube", albumId = 10, trackNumber = 2, artworkUri = own),
        )

        assertEquals(own, tracks.albums().single().artworkUri)
        assertEquals(own, tracks.artists().single().artworkUri)
        assertEquals(own, tracks.genres("?").single().artworkUri)
    }

    @Test
    fun `sans pochette choisie, l'album garde celle du premier morceau`() {
        val tracks = listOf(
            track(1, album = "Aube", albumId = 10, trackNumber = 1, artworkUri = library),
            track(2, album = "Aube", albumId = 10, trackNumber = 2, artworkUri = library),
        )

        assertEquals(library, tracks.albums().single().artworkUri)
    }

    @Test
    fun `la page d'un artiste montre la pochette choisie dans l'en-tête de l'album`() {
        val group = listOf(
            track(1, album = "Aube", albumId = 10, trackNumber = 1, artworkUri = library),
            track(2, album = "Aube", albumId = 10, trackNumber = 2, artworkUri = own),
        ).artists().single()

        assertEquals(own, group.rows().filterIsInstance<GroupRow.AlbumHeader>().single().artworkUri)
    }

    @Test
    fun `la pochette d'un artiste ou d'un genre est celle de son premier album, pas d'un autre`() {
        val other = Uri.parse("file:///data/files/backgrounds/autre.img")
        val tracks = listOf(
            track(1, album = "Aube", albumId = 10, year = 2020, artworkUri = library),
            track(2, album = "Zénith", albumId = 20, year = 2010, artworkUri = other),
        )

        // Le plus récent d'abord : « Aube ». La pochette de « Zénith » ne lui est pas prêtée.
        assertEquals(library, tracks.artists().single().artworkUri)
    }

    @Test
    fun `l'image choisie pour un album remplace sa pochette dans les listes, et pour lui seul`() {
        val chosen = Uri.parse("file:///data/files/backgrounds/fond.img")
        val albums = listOf(
            track(1, album = "Aube", albumId = 10, artworkUri = library),
            track(2, album = "Zénith", albumId = 20, artworkUri = library),
        ).albums()

        val shown = albums.withAlbumImages(mapOf(albums.first().key to chosen))

        assertEquals(listOf(chosen, library), shown.map { it.artworkUri })
        assertEquals(albums, albums.withAlbumImages(emptyMap()))
    }
}
