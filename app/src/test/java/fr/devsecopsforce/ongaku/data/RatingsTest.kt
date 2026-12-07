package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RatingsTest {

    private val library = listOf(track(1, composer = "Satie"), track(2), track(3))
    private val data = AppData(ratings = mapOf(1L to 5, 2L to 3))

    @Test
    fun `noter, changer et retirer une note`() {
        assertEquals(mapOf(1L to 5, 2L to 3, 3L to 4), Ratings.set(data, 3, 4).ratings)
        assertEquals(mapOf(1L to 5), Ratings.set(data, 2, 0).ratings)
        assertEquals(Ratings.MAX, Ratings.set(data, 3, 12).ratings[3L])
        assertEquals("★★★☆☆", Ratings.stars(3))
    }

    @Test
    fun `listes par règle sur la note et le compositeur`() {
        assertEquals(listOf(1L), RuleList("r", "Top", minRating = 4).tracks(library, data.ratings).map { it.id })
        assertEquals(listOf(1L), RuleList("r", "Satie", composer = "satie").tracks(library).map { it.id })
        assertTrue(RuleList("r", "Top", minRating = 1).hasRule)
    }

    @Test
    fun `les notes suivent le morceau et partent avec lui`() {
        assertEquals(setOf(1L, 2L), data.referencedIds())
        assertEquals(mapOf(10L to 5, 2L to 3), data.remapped(mapOf(1L to 10L)).ratings)
        assertEquals(mapOf(2L to 3), data.withoutTracks(setOf(1L)).ratings)
    }

    @Test
    fun `les notes et les nouvelles conditions sont gardées dans le fichier`() {
        val context = RuntimeEnvironment.getApplication()
        val saved = data.copy(ruleLists = listOf(RuleList("r", "Top", composer = "Satie", minRating = 4)))
        AppDataStore(context).save(saved)

        assertEquals(saved, AppDataStore(context).load())
    }

    @Test
    fun `une sauvegarde reprend les notes sans remplacer celles du téléphone`() {
        val json = PlaylistBackup.serialize(data.copy(ruleLists = listOf(RuleList("r", "Top", minRating = 4))), library)
        val imported = PlaylistBackup.parse(json, library)

        assertEquals(data.ratings, imported.ratings)
        assertEquals(4, imported.ruleLists.single().minRating)
        val merged = PlaylistBackup.merge(AppData(ratings = mapOf(1L to 1)), imported) { "id" }
        assertEquals(mapOf(1L to 1, 2L to 3), merged.ratings)
        assertEquals(2, BackupSelection.summarize(imported).ratings)
        assertEquals(emptyMap<Long, Int>(), BackupSelection.select(imported, emptySet()).ratings)
    }
}
