package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentColorsTest {

    private fun assertColor(expected: Int, actual: Int, tolerance: Int = 1) {
        for (shift in listOf(16, 8, 0)) {
            val e = expected shr shift and 0xFF
            val a = actual shr shift and 0xFF
            assertTrue("canal $shift : attendu $e, obtenu $a", kotlin.math.abs(e - a) <= tolerance)
        }
    }

    @Test
    fun `conversions entre RVB et teinte, saturation, luminosité`() {
        val red = AccentColors.toHsl(0xFFFF0000.toInt())
        assertEquals(0f, red.hue, 0.5f)
        assertEquals(1f, red.saturation, 0.01f)
        assertEquals(0.5f, red.lightness, 0.01f)
        assertEquals(120f, AccentColors.toHsl(0xFF00FF00.toInt()).hue, 0.5f)
        assertEquals(240f, AccentColors.toHsl(0xFF0000FF.toInt()).hue, 0.5f)
        val grey = AccentColors.toHsl(0xFF808080.toInt())
        assertEquals(0f, grey.saturation, 0.001f)
        assertEquals(0xFFFF0000.toInt(), AccentColors.fromHsl(0f, 1f, 0.5f))
        assertEquals(0xFF0000FF.toInt(), AccentColors.fromHsl(240f, 1f, 0.5f))
        assertEquals(0xFFFFFFFF.toInt(), AccentColors.fromHsl(77f, 0.3f, 1f))
    }

    @Test
    fun `aller-retour sur des couleurs usuelles`() {
        listOf(0xFF5C6BC0, 0xFFFFB300, 0xFF009688, 0xFFEC407A, 0xFF78909C).forEach { value ->
            val color = value.toInt()
            val hsl = AccentColors.toHsl(color)
            assertColor(color, AccentColors.fromHsl(hsl.hue, hsl.saturation, hsl.lightness))
        }
    }

    @Test
    fun `une teinte hors de 0 à 360 est ramenée dans le cercle`() {
        assertEquals(AccentColors.fromHsl(10f, 0.7f, 0.5f), AccentColors.fromHsl(370f, 0.7f, 0.5f))
        assertEquals(AccentColors.fromHsl(350f, 0.7f, 0.5f), AccentColors.fromHsl(-10f, 0.7f, 0.5f))
    }

    @Test
    fun `une couleur dans les bornes reste telle quelle`() {
        val adjusted = AccentColors.adjust(0xFF5C6BC0.toInt())
        assertFalse(adjusted.changed)
        assertEquals(0xFF5C6BC0.toInt(), adjusted.color)
    }

    @Test
    fun `une couleur trop sombre, trop claire ou trop grise est corrigée`() {
        val dark = AccentColors.adjust(0xFF0A0A30.toInt())
        assertTrue(dark.changed)
        assertEquals(AccentColors.MIN_LIGHTNESS, AccentColors.toHsl(dark.color).lightness, 0.01f)

        val light = AccentColors.adjust(0xFFFFF0F5.toInt())
        assertTrue(light.changed)
        assertEquals(AccentColors.MAX_LIGHTNESS, AccentColors.toHsl(light.color).lightness, 0.01f)

        val grey = AccentColors.adjust(0xFF808080.toInt())
        assertTrue(grey.changed)
        assertEquals(AccentColors.MIN_SATURATION, AccentColors.toHsl(grey.color).saturation, 0.01f)
    }

    @Test
    fun `une couleur corrigée n'a plus à l'être`() {
        listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080, 0xFF101040).forEach { value ->
            assertFalse(AccentColors.adjust(AccentColors.adjust(value.toInt()).color).changed)
        }
    }

    @Test
    fun `la luminosité du thème suit celle de la couleur, dans des limites`() {
        assertEquals(0f, AccentColors.lightnessShift(0.5f), 0.0001f)
        assertEquals(0.06f, AccentColors.lightnessShift(0.75f), 0.0001f)
        assertEquals(-0.06f, AccentColors.lightnessShift(0.25f), 0.0001f)
        assertEquals(0.06f, AccentColors.lightnessShift(1f), 0.0001f)
        assertEquals(-0.06f, AccentColors.lightnessShift(0f), 0.0001f)
    }

    @Test
    fun `contraste et couleur du texte`() {
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        assertEquals(21f, AccentColors.contrast(white, black), 0.01f)
        assertEquals(1f, AccentColors.contrast(white, white), 0.001f)
        assertEquals(white, AccentColors.onColor(0xFF1A237E.toInt()))
        assertEquals(black, AccentColors.onColor(0xFFFFEB3B.toInt()))
        // Quelle que soit la couleur choisie, le texte dessus se lit (4,5 : seuil WCAG du texte courant).
        for (hue in 0 until 360 step 15) {
            for (lightness in listOf(0.25f, 0.5f, 0.75f)) {
                val background = AccentColors.fromHsl(hue.toFloat(), 1f, lightness)
                assertTrue(AccentColors.contrast(background, AccentColors.onColor(background)) >= 4.5f)
            }
        }
    }
}
