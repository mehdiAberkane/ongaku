package fr.devsecopsforce.ongaku.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CarCachesTest {

    @Test
    fun `la valeur est gardée tant que les sources sont les mêmes objets`() {
        val cache = LastValueCache<List<String>>()
        val tracks = listOf("a", "b")
        val data = Any()
        var computed = 0

        val first = cache.get(listOf(tracks, data, true)) {
            computed++
            tracks.filter { it != "b" }
        }
        val second = cache.get(listOf(tracks, data, true)) {
            computed++
            emptyList()
        }

        assertEquals(1, computed)
        assertSame(first, second)
    }

    @Test
    fun `une source remplacée refait le calcul, même si elle est égale`() {
        val cache = LastValueCache<String>()
        val data = Any()
        cache.get(listOf(listOf("a"), data)) { "1" }

        // Bibliothèque relue : un nouvel objet, même de contenu égal.
        assertEquals("2", cache.get(listOf(listOf("a"), data)) { "2" })
        // Réglage changé.
        assertEquals("3", cache.get(listOf(listOf("a"), Any())) { "3" })
    }

    @Test
    fun `seules les dernières recherches sont gardées`() {
        val searches = RecentSearches<Int>(capacity = 3)
        (1..5).forEach { searches["demande $it"] = it }

        assertEquals(3, searches.size())
        assertNull(searches["demande 1"])
        assertNull(searches["demande 2"])
        assertEquals(5, searches["demande 5"])
    }

    @Test
    fun `une recherche relue reste parmi les récentes`() {
        val searches = RecentSearches<Int>(capacity = 2)
        searches["a"] = 1
        searches["b"] = 2
        searches["a"]
        searches["c"] = 3

        assertEquals(1, searches["a"])
        assertNull(searches["b"])
    }
}
