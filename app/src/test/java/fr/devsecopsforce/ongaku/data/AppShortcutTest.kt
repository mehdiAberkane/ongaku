package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppShortcutTest {

    @Test
    fun `action reconnue ou non`() {
        assertEquals(AppShortcut.RESUME, AppShortcut.fromAction("fr.devsecopsforce.ongaku.action.RESUME"))
        assertEquals(AppShortcut.SHUFFLE_ALL, AppShortcut.fromAction("fr.devsecopsforce.ongaku.action.SHUFFLE_ALL"))
        assertEquals(AppShortcut.FAVORITES, AppShortcut.fromAction("fr.devsecopsforce.ongaku.action.FAVORITES"))
        assertNull(AppShortcut.fromAction("android.intent.action.MAIN"))
        assertNull(AppShortcut.fromAction(null))
    }

    @Test
    fun `les favoris gardent l'ordre de la bibliothèque et ignorent les morceaux disparus`() {
        val library = listOf(track(1), track(2), track(3), track(4))
        assertEquals(listOf(1L, 3L), AppShortcut.favoriteTracks(library, setOf(3L, 1L, 99L)).map { it.id })
        assertEquals(emptyList<Track>(), AppShortcut.favoriteTracks(library, emptySet()))
    }
}
