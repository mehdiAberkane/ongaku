package fr.devsecopsforce.ongaku.playback

/** Quand la « file sans fin » ajoute des morceaux ; [EndlessQueue] ne fait qu'appliquer. */
object EndlessQueueRules {
    /** On complète quand il reste au plus ce nombre de morceaux après celui en cours. */
    const val WHEN_LEFT = 2

    /** Morceaux ajoutés à chaque fois. */
    const val BATCH = 10

    /**
     * [playing] : la lecture est demandée (une file reprise en pause n'est pas touchée). [repeating] :
     * un mode de répétition est actif. [stopsAtTrackEnd] : le minuteur de sommeil arrête à la fin du
     * morceau. [left] : morceaux après celui en cours, dans l'ordre de lecture.
     */
    fun shouldExtend(enabled: Boolean, playing: Boolean, repeating: Boolean, stopsAtTrackEnd: Boolean, left: Int): Boolean =
        enabled && playing && !repeating && !stopsAtTrackEnd && left <= WHEN_LEFT
}
