package fr.devsecopsforce.ongaku.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryListsTest {
    private val titles = CollectionTitles("Genre inconnu", "Année inconnue") { "Années $it" }
    private val tracks = listOf(
        track(1, title = "Été", artist = "Zoé", album = "B", albumId = 1, genre = "Rock", year = 1994),
        track(2, title = "Aube", artist = "Ana", album = "A", albumId = 2, genre = "Jazz", year = 2005),
        track(3, title = "etoile", artist = "ana", album = "A", albumId = 2),
    )
    private val options = ListOptions(TrackSort.TITLE, AlbumSort.NAME, mergeFeaturing = false)

    private fun build(options: ListOptions = this.options, previous: LibraryLists? = null) =
        LibraryLists.build(tracks, options, titles, previous)

    @Test
    fun `les listes sont celles des regroupements`() {
        val lists = build()

        assertEquals(tracks.sorted(TrackSort.TITLE, emptyMap()), lists.sortedTracks)
        assertEquals(tracks.albums(), lists.albums)
        assertEquals(tracks.albums().sorted(AlbumSort.NAME), lists.sortedAlbums)
        assertEquals(tracks.artists(), lists.artists)
        assertEquals(FolderTree.view(tracks, ""), lists.folderRoot)
        assertEquals(tracks.albumKeys(), lists.albumKeys)
        assertEquals(lists.sortedTracks.letterPositions { it.title }, lists.trackLetters)
        assertEquals(lists.artists.letterPositions { it.title }, lists.artistLetters)
        assertNull(build(options.copy(trackSort = TrackSort.DURATION)).trackLetters)
    }

    @Test
    fun `genres et décennies seulement quand on les demande, puis gardés`() {
        val without = build()
        assertNull(without.genres)
        assertNull(without.decades)

        val with = build(options.copy(collections = true), without)
        assertEquals(tracks.genres("Genre inconnu"), with.genres)
        assertEquals(tracks.decades({ "Années $it" }, "Année inconnue"), with.decades)

        val sortedAgain = build(options.copy(collections = true, trackSort = TrackSort.ARTIST), with)
        assertSame(with.genres, sortedAgain.genres)
    }

    @Test
    fun `une image d'album ne refait ni le regroupement ni le tri des titres`() {
        val before = build()
        val key = before.albums.first().key
        val image = Uri.parse("file:///fond.img")

        val after = build(options.copy(albumImages = mapOf(key to image)), before)

        assertSame(before.albumGroups, after.albumGroups)
        assertSame(before.sortedTracks, after.sortedTracks)
        assertSame(before.artists, after.artists)
        assertEquals(image, after.albums.first().artworkUri)
        assertEquals(image, after.sortedAlbums.first { it.key == key }.artworkUri)
    }

    @Test
    fun `de nouveaux morceaux refont tout`() {
        val before = build()

        val after = LibraryLists.build(tracks.dropLast(1), options, titles, before)

        assertNotSame(before.albumGroups, after.albumGroups)
        assertEquals(2, after.sortedTracks.size)
    }

    @Test
    fun `la forme de comparaison et la lettre d'index restent les mêmes`() {
        assertEquals("ete 2", "  Été 2 ".searchKey())
        assertEquals("abc", "ABC".searchKey())
        assertEquals('E', "  élan".indexLetter())
        assertEquals('#', "7 jours".indexLetter())
        assertEquals('#', "   ".indexLetter())
    }
}
