package fr.devsecopsforce.ongaku.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Couleur en teinte (0 à 360), saturation et luminosité (0 à 1). */
data class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

/** Une couleur d'accent, ramenée dans les bornes où le thème reste lisible ; [changed] : elle a dû être corrigée. */
data class AdjustedAccent(val color: Int, val changed: Boolean)

/**
 * Couleur d'accent choisie dans le sélecteur, sans Android : testable tel quel. Le thème est tiré de
 * cette couleur (voir `schemeFromSeed`) : trop grise, trop sombre ou trop claire, il deviendrait
 * illisible, donc la couleur est bornée et l'écran montre quand elle l'a été.
 */
object AccentColors {
    /** Le thème ne descend jamais sous cette saturation. */
    const val MIN_SATURATION = 0.15f
    const val MIN_LIGHTNESS = 0.25f
    const val MAX_LIGHTNESS = 0.75f

    /** Écart maximal de la luminosité du thème par rapport à la luminosité de la couleur choisie. */
    private const val MAX_SHIFT = 0.06f
    private const val TOLERANCE = 0.01f

    fun toHsl(color: Int): Hsl {
        val r = (color shr 16 and 0xFF) / 255f
        val g = (color shr 8 and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val lightness = (maxC + minC) / 2f
        if (delta == 0f) return Hsl(0f, 0f, lightness)
        val saturation = delta / (1f - abs(2f * lightness - 1f))
        val sector = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        }
        return Hsl((sector * 60f + 360f) % 360f, saturation.coerceIn(0f, 1f), lightness)
    }

    /** ARGB opaque. */
    fun fromHsl(hue: Float, saturation: Float, lightness: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)
        val chroma = (1f - abs(2f * l - 1f)) * s
        val x = chroma * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - chroma / 2f
        val (r, g, b) = when {
            h < 60f -> Triple(chroma, x, 0f)
            h < 120f -> Triple(x, chroma, 0f)
            h < 180f -> Triple(0f, chroma, x)
            h < 240f -> Triple(0f, x, chroma)
            h < 300f -> Triple(x, 0f, chroma)
            else -> Triple(chroma, 0f, x)
        }
        fun channel(value: Float) = Math.round((value + m) * 255f).coerceIn(0, 255)
        return 0xFF shl 24 or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }

    /** La couleur dans les bornes du thème : saturation et luminosité minimales ou maximales. */
    fun adjust(color: Int): AdjustedAccent {
        val hsl = toHsl(color)
        // Tolérance : une couleur déjà corrigée, relue en octets, retombe à un cheveu de la borne.
        val inBounds = hsl.saturation >= MIN_SATURATION - TOLERANCE &&
            hsl.lightness in (MIN_LIGHTNESS - TOLERANCE)..(MAX_LIGHTNESS + TOLERANCE)
        if (inBounds) return AdjustedAccent(color or (0xFF shl 24), false)
        return AdjustedAccent(
            fromHsl(hsl.hue, hsl.saturation.coerceAtLeast(MIN_SATURATION), hsl.lightness.coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS)),
            true,
        )
    }

    /** De combien la luminosité du thème suit celle de la couleur : une couleur claire donne un thème un peu plus clair. */
    fun lightnessShift(seedLightness: Float): Float =
        ((seedLightness.coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS) - 0.5f) * (MAX_SHIFT / 0.25f)).coerceIn(-MAX_SHIFT, MAX_SHIFT)

    /** Luminance relative (WCAG) d'une couleur opaque. */
    fun luminance(color: Int): Float {
        fun linear(channel: Int): Float {
            val c = channel / 255f
            return if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }
        return 0.2126f * linear(color shr 16 and 0xFF) + 0.7152f * linear(color shr 8 and 0xFF) + 0.0722f * linear(color and 0xFF)
    }

    /** Rapport de contraste (WCAG) entre deux couleurs : de 1 à 21. */
    fun contrast(a: Int, b: Int): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /** Blanc ou noir, selon ce qui se lit le mieux sur [background] (texte d'un bouton, par exemple). */
    fun onColor(background: Int): Int {
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        return if (contrast(background, white) >= contrast(background, black)) white else black
    }
}
