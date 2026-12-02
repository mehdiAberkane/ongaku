package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TrackRemovalTest {

    private val data = AppData(
        favorites = setOf(1, 2, 3),
        playlists = listOf(Playlist("a", "Route", listOf(3, 1, 4)), Playlist("b", "Sport", listOf(5))),
        trackBackgrounds = mapOf(1L to "x.img", 5L to "y.img"),
        appBackground = "fond.img",
    )

    @Test
    fun `les morceaux supprimés quittent favoris, listes et images`() {
        val after = data.withoutTracks(setOf(1, 5))
        assertEquals(setOf(2L, 3L), after.favorites)
        assertEquals(listOf(listOf(3L, 4L), emptyList()), after.playlists.map { it.trackIds })
        // Les listes restent, même vides, avec leur nom.
        assertEquals(listOf("Route", "Sport"), after.playlists.map { it.name })
        assertEquals(emptyMap<Long, String>(), after.trackBackgrounds)
        assertEquals("fond.img", after.appBackground)
    }

    @Test
    fun `rien à retirer, rien ne change`() {
        assertSame(data, data.withoutTracks(emptySet()))
        assertEquals(data, data.withoutTracks(setOf(99)))
    }
}
