package fr.devsecopsforce.ongaku.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TagEditsTest {

    private val cover = { name: String -> Uri.parse("file:///covers/$name") }
    private val aube = track(1, title = "Aube", artist = "Les Essais", album = "Premier Jour", albumId = 10, year = 2020)
    private val midi = track(2, title = "Midi", artist = "Les Essais", album = "Premier Jour", albumId = 10, year = 2020)
    private val nuit = track(3, title = "Nuit", artist = "Trio", album = "Nocturnes", albumId = 20)

    @Test
    fun `les champs corrigés remplacent ceux du fichier, les autres restent`() {
        val edited = TagEdits.apply(aube, TagEdit(title = "L'aube", year = 2021, cover = "a.img"), cover)
        assertEquals("L'aube", edited.title)
        assertEquals("Les Essais", edited.artist)
        assertEquals(2021, edited.year)
        assertEquals(Uri.parse("file:///covers/a.img"), edited.artworkUri)
        // Ni l'album ni son artiste corrigés : l'album reste le même.
        assertEquals(10L, edited.albumId)
        assertSame(aube, TagEdits.apply(aube, TagEdit(), cover))
    }

    @Test
    fun `un artiste ajouté à un morceau sans tag n'est plus « inconnu »`() {
        val unknown = track(4, artist = "Artiste inconnu", artistMissing = true)
        val edited = TagEdits.apply(unknown, TagEdit(artist = "Trio"), cover)
        assertEquals("Trio", edited.artist)
        assertFalse(edited.artistMissing)
    }

    @Test
    fun `un album corrigé range le morceau avec l'album du même nom`() {
        val library = TagEdits.apply(listOf(aube, midi, nuit), mapOf(2L to TagEdit(album = "Nocturnes", artist = "Trio")), cover)
        val albums = library.albums().associate { it.title to it.tracks.map(Track::id) }
        assertEquals(listOf(1L), albums["Premier Jour"])
        assertEquals(setOf(2L, 3L), albums["Nocturnes"]?.toSet())
    }

    @Test
    fun `formulaire, seules les vraies différences sont des corrections`() {
        val same = TagEdits.fromForm(aube, "Aube", "Les Essais", "", "Premier Jour", "", "2020", null)
        assertTrue(same.isEmpty)
        // Champ vidé : la valeur du fichier.
        val cleared = TagEdits.fromForm(aube, " ", "", "", "", "", "", null)
        assertTrue(cleared.isEmpty)
        val changed = TagEdits.fromForm(aube, " L'aube ", "Les Essais", "Divers", "Premier Jour", "Rock", "1999", "c.img")
        assertEquals(TagEdit(title = "L'aube", albumArtist = "Divers", genre = "Rock", year = 1999, cover = "c.img"), changed)
        assertNull(TagEdits.fromForm(aube, "Aube", "", "", "", "", "abc", null).year)
    }

    @Test
    fun `morceau sans artiste, le champ vide n'invente pas d'artiste`() {
        val unknown = track(4, artist = "Artiste inconnu", artistMissing = true)
        assertNull(TagEdits.fromForm(unknown, unknown.title, "", "", unknown.album, "", "", null).artist)
    }

    @Test
    fun `une pochette corrigée n'est pas un fichier orphelin`() {
        val data = AppData(tagEdits = mapOf(1L to TagEdit(cover = "p.img"), 2L to TagEdit(title = "X")))
        assertEquals(setOf("p.img"), data.backgroundNames())
    }

    @Test
    fun `un morceau mis à la corbeille perd ses corrections`() {
        val data = AppData(tagEdits = mapOf(1L to TagEdit(title = "X"), 2L to TagEdit(title = "Y")))
        assertEquals(setOf(2L), data.withoutTracks(setOf(1)).tagEdits.keys)
    }
}
