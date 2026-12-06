package fr.devsecopsforce.ongaku.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {

    @Test
    fun `identifiant du morceau d'un élément de la file`() {
        assertEquals(42L, NotificationRules.trackId("42"))
        assertNull(NotificationRules.trackId(null))
        assertNull(NotificationRules.trackId(""))
        assertNull(NotificationRules.trackId("abc"))
        // Un identifiant négatif désigne un morceau introuvable : rien à mettre en favori.
        assertNull(NotificationRules.trackId("-3"))
        assertNull(NotificationRules.trackId("0"))
    }

    @Test
    fun `favori selon le morceau en cours`() {
        val favorites = setOf(1L, 42L)
        assertTrue(NotificationRules.isFavorite(favorites, "42"))
        assertFalse(NotificationRules.isFavorite(favorites, "7"))
        assertFalse(NotificationRules.isFavorite(favorites, null))
        assertFalse(NotificationRules.isFavorite(emptySet(), "42"))
    }
}
