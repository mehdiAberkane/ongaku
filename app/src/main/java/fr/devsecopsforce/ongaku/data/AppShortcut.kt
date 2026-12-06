package fr.devsecopsforce.ongaku.data

/**
 * Raccourcis de l'icône d'Ongaku (appui long) : reprendre, tout en aléatoire, favoris. Sans Android :
 * testables tels quels. L'action d'une intention vient du fichier `res/xml/shortcuts.xml`.
 */
enum class AppShortcut(val action: String) {
    /** Reprend la dernière file, ou la bibliothèque s'il n'y en a pas. */
    RESUME("fr.devsecopsforce.ongaku.action.RESUME"),

    /** Toute la bibliothèque (telle que filtrée dans les réglages), en lecture aléatoire. */
    SHUFFLE_ALL("fr.devsecopsforce.ongaku.action.SHUFFLE_ALL"),

    /** Les favoris, dans l'ordre de la bibliothèque. */
    FAVORITES("fr.devsecopsforce.ongaku.action.FAVORITES"),
    ;

    companion object {
        /** null pour une action inconnue ou absente : l'intention n'est alors pas un raccourci. */
        fun fromAction(action: String?): AppShortcut? = entries.firstOrNull { it.action == action }

        /** Morceaux des favoris encore présents dans la bibliothèque, dans son ordre. */
        fun favoriteTracks(library: List<Track>, favorites: Set<Long>): List<Track> = library.filter { it.id in favorites }
    }
}
