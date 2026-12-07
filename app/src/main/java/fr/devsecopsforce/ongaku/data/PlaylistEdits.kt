package fr.devsecopsforce.ongaku.data

/** Règles d'édition des listes, sans Android : testables telles quelles. */
object PlaylistEdits {

    private fun String.nameKey() = trim().lowercase()

    /** Une autre liste que [exceptId] porte déjà ce nom (casse et espaces ignorés). */
    fun isNameTaken(playlists: List<Playlist>, name: String, exceptId: String? = null): Boolean =
        playlists.any { it.id != exceptId && it.name.nameKey() == name.nameKey() }

    /** [name], ou « [name] (2) », « [name] (3) »… : le premier qu'aucune liste ne porte. */
    fun uniqueName(playlists: List<Playlist>, name: String): String {
        val base = name.trim()
        if (!isNameTaken(playlists, base)) return base
        return generateSequence(2) { it + 1 }.map { "$base ($it)" }.first { !isNameTaken(playlists, it) }
    }

    /** Ajoute à la fin les morceaux qui n'y sont pas encore, sans doublon. */
    fun append(trackIds: List<Long>, added: List<Long>): List<Long> {
        val present = trackIds.toHashSet()
        return trackIds + added.filter { present.add(it) }
    }

    /** Déplace l'élément en position [from] vers la position [to]. */
    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * Défilement par image pendant un glissement, quand le centre de la ligne tenue est à moins d'une
     * ligne d'un bord : négatif vers le haut, nul au milieu, d'autant plus vite que le bord est proche.
     */
    fun edgeScroll(center: Float, top: Int, bottom: Int, rowHeight: Int): Float {
        val zone = rowHeight.coerceAtLeast(1).toFloat()
        val near = when {
            center < top + zone -> -((top + zone - center) / zone)
            center > bottom - zone -> (center - (bottom - zone)) / zone
            else -> 0f
        }
        // Au plus un tiers de ligne par image, soit une vingtaine de lignes par seconde.
        return near.coerceIn(-1f, 1f) * zone / 3f
    }

    /**
     * Nouvel ordre d'une liste dont seule une partie est affichée (morceaux introuvables ou masqués
     * par le filtre) : les morceaux affichés reprennent leurs places dans l'ordre [visibleOrder], les
     * autres ne bougent pas.
     */
    fun reorderVisible(trackIds: List<Long>, visibleOrder: List<Long>): List<Long> {
        val visible = visibleOrder.toHashSet()
        val next = visibleOrder.iterator()
        return trackIds.map { id -> if (id in visible && next.hasNext()) next.next() else id }
    }
}
