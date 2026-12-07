package fr.devsecopsforce.ongaku.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchWiderTest {

    private val library = listOf(
        track(1, title = "Aube", genre = "Jazz", year = 1999, composer = "Érik Satie", folder = "Music/Calme"),
        track(2, title = "Jazz band", folder = "Music", relativePath = "Music/07 piste cachée.mp3"),
    )

    private fun found(query: String) = search(query, library, emptyList(), emptyList()).tracks.map { it.id }

    @Test
    fun `genre, année, compositeur, dossier et nom de fichier`() {
        assertEquals(listOf(1L), found("1999"))
        assertEquals(listOf(1L), found("satie"))
        assertEquals(listOf(1L), found("calme"))
        assertEquals(listOf(2L), found("piste cachee"))
        // Un mot dans le titre, l'autre dans un détail.
        assertEquals(listOf(1L), found("aube jazz"))
    }

    @Test
    fun `un titre qui correspond passe avant un genre qui correspond`() {
        assertEquals(listOf(2L, 1L), found("jazz"))
    }

    @Test
    fun `les paroles sont lues à la demande, avec l'avancement`() = runBlocking {
        val lyrics = mapOf(2L to Lyrics(listOf(LyricLine(null, "Le matin"), LyricLine(null, "se lève"))))
        val reports = mutableListOf<LyricsSearch.Progress>()

        LyricsSearch.run("LEVE matin", library, { lyrics[it.id] }) { reports += it }

        assertEquals(listOf(2L), reports.last().found.map { it.id })
        assertEquals(2 to 2, reports.last().done to reports.last().total)
    }

    @Test
    fun `les recherches récentes, sans doublon, la dernière en tête`() {
        var recent = RecentQueries.added(emptyList(), "  Daft ")
        recent = RecentQueries.added(recent, "satie")
        recent = RecentQueries.added(recent, "DAFT")
        assertEquals(listOf("DAFT", "satie"), recent)
        assertEquals(recent, RecentQueries.added(recent, "   "))
        assertEquals(RecentQueries.MAX, (1..20).fold(recent) { list, i -> RecentQueries.added(list, "q$i") }.size)
    }
}
