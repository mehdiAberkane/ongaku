package fr.devsecopsforce.ongaku.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShuffleMemoryTest {

    private val saved = (1..10).map { "$it" }
    private val order = listOf(4, 0, 9, 2, 7, 1, 8, 3, 6, 5)

    @Test
    fun `la même file retrouve son ordre`() {
        assertArrayEquals(order.toIntArray(), ShuffleMemory.restore(saved, order, saved))
    }

    @Test
    fun `un morceau disparu, les autres gardent leur ordre`() {
        // Sans le troisième morceau (position 2), les positions suivantes reculent d'un cran.
        val restored = ShuffleMemory.restore(saved, order, saved - "3")
        assertArrayEquals(intArrayOf(3, 0, 8, 6, 1, 7, 2, 5, 4), restored)
    }

    @Test
    fun `une autre file n'hérite pas de l'ordre`() {
        assertNull(ShuffleMemory.restore(saved, order, saved.reversed()))
        assertNull(ShuffleMemory.restore(saved, order, saved.take(5)))
        assertNull(ShuffleMemory.restore(saved, order, saved + "11"))
        assertNull(ShuffleMemory.restore(saved, order, emptyList()))
    }

    @Test
    fun `un ordre abîmé est ignoré`() {
        assertNull(ShuffleMemory.restore(saved, order.drop(1), saved))
        assertNull(ShuffleMemory.restore(saved, order.drop(1) + 0, saved))
    }
}
