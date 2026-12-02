package fr.devsecopsforce.ongaku.data

import kotlin.math.abs

/** Gestes de l'écran de lecture et du mini-lecteur, sans Android : testables tels quels. */
object PlayerGestures {
    const val SEEK_STEP_MS = 10_000L

    /** Un geste doit être nettement plus long dans son sens que dans l'autre. */
    private const val DOMINANCE = 1.5f

    enum class Swipe { NEXT, PREVIOUS, CLOSE }

    enum class Side { BACK, FORWARD }

    /**
     * Fin d'un glissement de [dx], [dy] pixels : vers la gauche, morceau suivant ; vers la droite,
     * précédent ; vers le bas, fermeture si [canClose]. null pour un geste trop court ou en biais.
     */
    fun swipe(dx: Float, dy: Float, threshold: Float, canClose: Boolean): Swipe? {
        val ax = abs(dx)
        val ay = abs(dy)
        return when {
            ax >= threshold && ax > ay * DOMINANCE -> if (dx < 0) Swipe.NEXT else Swipe.PREVIOUS
            canClose && dy >= threshold && dy > ax * DOMINANCE -> Swipe.CLOSE
            else -> null
        }
    }

    /** Double appui : le tiers gauche recule, le tiers droit avance, le milieu ne fait rien. */
    fun side(x: Float, width: Float): Side? = when {
        width <= 0f -> null
        x < width / 3 -> Side.BACK
        x > width * 2 / 3 -> Side.FORWARD
        else -> null
    }

    /** Position après un saut de dix secondes, sans sortir du morceau ([durationMs] ≤ 0 : inconnue). */
    fun seekTarget(positionMs: Long, durationMs: Long, side: Side): Long {
        val target = positionMs + if (side == Side.FORWARD) SEEK_STEP_MS else -SEEK_STEP_MS
        return target.coerceIn(0L, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }
}
