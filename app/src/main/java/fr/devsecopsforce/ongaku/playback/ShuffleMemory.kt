// L'ordre de lecture aléatoire, pour le retrouver après un redémarrage.
package fr.devsecopsforce.ongaku.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline

/** Les positions de la file dans l'ordre de lecture aléatoire ; null si la file est vide. */
internal fun Timeline.shuffledIndices(): IntArray? {
    if (isEmpty) return null
    val order = ArrayList<Int>(windowCount)
    var index = getFirstWindowIndex(true) // true : en tenant compte de l'ordre aléatoire
    while (index != C.INDEX_UNSET && order.size < windowCount) {
        order += index
        index = getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
    return order.toIntArray().takeIf { it.size == windowCount }
}

internal object ShuffleMemory {
    /**
     * L'ordre à donner à la file [queue], d'après celui enregistré ([order]) pour la file [saved] ;
     * null si ce n'est pas la même file. Quelques morceaux disparus du téléphone sont tolérés (un sur
     * dix au plus) : les autres gardent leur ordre.
     */
    fun restore(saved: List<String>, order: List<Int>, queue: List<String>): IntArray? {
        if (queue.isEmpty() || queue.size * 10 < saved.size * 9) return null
        if (order.size != saved.size || order.toSet() != saved.indices.toSet()) return null
        val newIndex = IntArray(saved.size) { -1 }
        var matched = 0
        saved.forEachIndexed { index, id ->
            if (matched < queue.size && queue[matched] == id) newIndex[index] = matched++
        }
        if (matched != queue.size) return null
        return order.map { newIndex[it] }.filter { it >= 0 }.toIntArray()
    }
}
