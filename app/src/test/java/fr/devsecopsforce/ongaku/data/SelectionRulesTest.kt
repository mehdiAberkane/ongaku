package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SelectionRulesTest {

    @Test
    fun `la sélection garde l'ordre des choix, un second appui retire`() {
        var selected = emptyList<Long>()
        selected = SelectionRules.toggle(selected, 3)
        selected = SelectionRules.toggle(selected, 1)
        selected = SelectionRules.toggle(selected, 2)
        assertEquals(listOf(3L, 1L, 2L), selected)
        assertEquals(listOf(3L, 2L), SelectionRules.toggle(selected, 1))
    }

    @Test
    fun `le cœur ajoute les morceaux qui manquent aux favoris`() {
        assertEquals(setOf(1L, 2L, 3L), SelectionRules.favoritesAfter(setOf(1L), listOf(2L, 3L)))
        assertEquals(setOf(1L, 2L, 9L), SelectionRules.favoritesAfter(setOf(1L, 9L), listOf(1L, 2L)))
    }

    @Test
    fun `si tous sont déjà favoris, le cœur les retire`() {
        assertTrue(SelectionRules.allFavorites(setOf(1L, 2L, 9L), listOf(1L, 2L)))
        assertEquals(setOf(9L), SelectionRules.favoritesAfter(setOf(1L, 2L, 9L), listOf(1L, 2L)))
        assertFalse(SelectionRules.allFavorites(setOf(1L), emptyList()))
    }

    @Test
    fun `les morceaux disparus sont ignorés, l'ordre de la sélection est gardé`() {
        val byId = listOf(track(1), track(2), track(3)).associateBy { it.id }
        assertEquals(listOf(3L, 1L), SelectionRules.tracks(listOf(3L, 99L, 1L), byId).map { it.id })
    }

    @Test
    fun `tout sélectionner ajoute le reste à la suite des choix`() {
        assertEquals(listOf(3L, 1L, 2L, 4L), SelectionRules.selectAll(listOf(3L), listOf(1L, 2L, 3L, 4L)))
        assertEquals(listOf(9L), SelectionRules.selectAll(listOf(9L), emptyList()))
    }

    @Test
    fun `une plage va du dernier choisi à celui touché, dans les deux sens`() {
        val shown = listOf(10L, 20L, 30L, 40L, 50L)
        assertEquals(listOf(20L, 30L, 40L), SelectionRules.range(listOf(20L), shown, 40L))
        assertEquals(listOf(40L, 30L, 20L), SelectionRules.range(listOf(40L), shown, 20L))
        assertEquals(listOf(30L, 10L, 20L, 40L), SelectionRules.range(listOf(30L, 10L), shown, 40L))
    }

    @Test
    fun `sans repère affiché, la plage se réduit au morceau touché, et un morceau choisi est retiré`() {
        val shown = listOf(10L, 20L, 30L)
        assertEquals(listOf(99L, 20L), SelectionRules.range(listOf(99L), shown, 20L))
        assertEquals(listOf(10L), SelectionRules.range(listOf(10L, 20L), shown, 20L))
    }
}
