package fr.devsecopsforce.ongaku.data

import fr.devsecopsforce.ongaku.data.PlayerGestures.Side
import fr.devsecopsforce.ongaku.data.PlayerGestures.Swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerGesturesTest {

    @Test
    fun `balayage horizontal, suivant vers la gauche et précédent vers la droite`() {
        assertEquals(Swipe.NEXT, PlayerGestures.swipe(-200f, 20f, 100f, canClose = true))
        assertEquals(Swipe.PREVIOUS, PlayerGestures.swipe(150f, -30f, 100f, canClose = false))
    }

    @Test
    fun `balayage vers le bas, seulement quand l'écran peut se fermer`() {
        assertEquals(Swipe.CLOSE, PlayerGestures.swipe(10f, 300f, 100f, canClose = true))
        assertNull(PlayerGestures.swipe(10f, 300f, 100f, canClose = false))
        // Vers le haut : rien.
        assertNull(PlayerGestures.swipe(0f, -300f, 100f, canClose = true))
    }

    @Test
    fun `geste trop court ou en biais, rien`() {
        assertNull(PlayerGestures.swipe(-80f, 0f, 100f, canClose = true))
        assertNull(PlayerGestures.swipe(-200f, 180f, 100f, canClose = true))
    }

    @Test
    fun `double appui, tiers gauche et tiers droit`() {
        assertEquals(Side.BACK, PlayerGestures.side(50f, 900f))
        assertNull(PlayerGestures.side(450f, 900f))
        assertEquals(Side.FORWARD, PlayerGestures.side(850f, 900f))
        assertNull(PlayerGestures.side(10f, 0f))
    }

    @Test
    fun `saut de dix secondes sans sortir du morceau`() {
        assertEquals(35_000L, PlayerGestures.seekTarget(25_000, 180_000, Side.FORWARD))
        assertEquals(15_000L, PlayerGestures.seekTarget(25_000, 180_000, Side.BACK))
        assertEquals(0L, PlayerGestures.seekTarget(4_000, 180_000, Side.BACK))
        assertEquals(180_000L, PlayerGestures.seekTarget(175_000, 180_000, Side.FORWARD))
        // Durée inconnue : pas de limite haute.
        assertEquals(15_000L, PlayerGestures.seekTarget(5_000, 0, Side.FORWARD))
    }
}
