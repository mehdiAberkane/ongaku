package fr.devsecopsforce.ongaku.data

/**
 * Vitesse de lecture, sauts et reprise des morceaux longs, sans Android : testables tels quels.
 * Podcasts et livres audio : un fichier de plusieurs dizaines de minutes se reprend là où on l'a laissé.
 */
object PlaybackRules {
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 2f
    const val DEFAULT_SPEED = 1f

    /** Vitesses proposées dans le lecteur. */
    val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    /** Durée à partir de laquelle un morceau est « long » (en minutes) ; 0 : pas de reprise. */
    val RESUME_THRESHOLDS_MIN = listOf(0, 5, 10, 20, 30)
    const val DEFAULT_RESUME_MIN = 10

    /** Durée des sauts d'avance et de recul (en secondes). */
    val SKIP_SECONDS = listOf(10, 30)
    const val DEFAULT_SKIP_SECONDS = 10

    /** Avant ces premières secondes, il n'y a rien à reprendre ; après la fin moins cette marge, le morceau est fini. */
    const val MIN_RESUME_MS = 10_000L
    const val END_MARGIN_MS = 15_000L

    /** Une position plus proche du début que cela est un départ : seul le départ d'un morceau se reprend. */
    const val START_WINDOW_MS = 3_000L

    fun speed(value: Float): Float = value.coerceIn(MIN_SPEED, MAX_SPEED)

    /**
     * Hauteur à donner à Media3 pour une [speed] : 1 garde la hauteur du son (le son est étiré dans
     * le temps) ; la hauteur égale à la vitesse la fait suivre, comme une bande qu'on accélère.
     */
    fun pitch(speed: Float, keepPitch: Boolean): Float = if (keepPitch) 1f else speed(speed)

    /** « 1,25× », « 1× » : la vitesse sans zéros inutiles. */
    fun speedLabel(speed: Float): String {
        val hundredths = Math.round(speed * 100)
        val text = when {
            hundredths % 100 == 0 -> (hundredths / 100).toString()
            hundredths % 10 == 0 -> "${hundredths / 100},${hundredths / 10 % 10}"
            else -> "${hundredths / 100},${hundredths % 100}"
        }
        return "$text×"
    }

    fun isLong(durationMs: Long, thresholdMinutes: Int): Boolean = thresholdMinutes > 0 && durationMs >= thresholdMinutes * 60_000L

    /**
     * Position à retenir pour un morceau en cours, ou null s'il n'y a rien à retenir (morceau court,
     * tout début, quasi fin) : la position retenue auparavant est alors à effacer.
     */
    fun positionToStore(positionMs: Long, durationMs: Long, thresholdMinutes: Int): Long? = when {
        !isLong(durationMs, thresholdMinutes) -> null
        positionMs < MIN_RESUME_MS || positionMs > durationMs - END_MARGIN_MS -> null
        else -> positionMs
    }

    /** Où reprendre un morceau qui démarre à [positionMs], ou null pour le jouer depuis le début. */
    fun resumeAt(storedMs: Long?, positionMs: Long, durationMs: Long, thresholdMinutes: Int): Long? {
        if (storedMs == null || positionMs >= START_WINDOW_MS) return null
        return storedMs.takeIf { positionToStore(it, durationMs, thresholdMinutes) != null }
    }

    /** Position après un saut de [stepMs] vers l'avant ou l'arrière, sans sortir du morceau ([durationMs] ≤ 0 : inconnue). */
    fun skipTarget(positionMs: Long, durationMs: Long, stepMs: Long, forward: Boolean): Long {
        val target = positionMs + if (forward) stepMs else -stepMs
        return target.coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }
}
