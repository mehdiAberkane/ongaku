package fr.devsecopsforce.ongaku.data

/**
 * Sélection de plusieurs morceaux (appui long). La sélection garde l'ordre dans lequel les morceaux
 * ont été choisis : c'est l'ordre de lecture et d'ajout à une liste.
 */
object SelectionRules {
    /** Ajoute le morceau à la fin de la sélection, ou l'en retire s'il y était. */
    fun toggle(selected: List<Long>, id: Long): List<Long> = if (id in selected) selected - id else selected + id

    /** Au-delà, la mise à la corbeille est refusée : la demande faite à Android deviendrait trop grosse. */
    const val MAX_TRASH_AT_ONCE = 500

    /** Tout ce que montre la liste, ajouté à la suite de ce qui était déjà choisi. */
    fun selectAll(selected: List<Long>, shown: List<Long>): List<Long> {
        val present = selected.toHashSet()
        return selected + shown.filter { present.add(it) }
    }

    /**
     * Appui long pendant une sélection : ajoute tout ce qui va du dernier morceau choisi à [id], dans
     * l'ordre où la liste les montre. Sur un morceau déjà choisi, le retire.
     */
    fun range(selected: List<Long>, shown: List<Long>, id: Long): List<Long> {
        if (id in selected) return selected - id
        val positions = HashMap<Long, Int>(shown.size)
        shown.forEachIndexed { index, shownId -> positions[shownId] = index }
        val from = selected.lastOrNull { it in positions }?.let(positions::get)
        val to = positions[id]
        if (from == null || to == null) return selected + id
        val span = if (from <= to) shown.subList(from, to + 1) else shown.subList(to, from + 1).asReversed()
        return selectAll(selected, span)
    }

    /**
     * Le cœur de la barre de sélection : si tous les morceaux choisis sont déjà des favoris, il les
     * retire ; sinon, il ajoute ceux qui manquent.
     */
    fun allFavorites(favorites: Set<Long>, selected: List<Long>): Boolean = selected.isNotEmpty() && selected.all { it in favorites }

    fun favoritesAfter(favorites: Set<Long>, selected: List<Long>): Set<Long> =
        if (allFavorites(favorites, selected)) favorites - selected.toSet() else favorites + selected

    /** Morceaux encore présents, dans l'ordre de la sélection. */
    fun tracks(selected: List<Long>, byId: Map<Long, Track>): List<Track> = selected.mapNotNull(byId::get)
}
