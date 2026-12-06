package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AccentColors

/**
 * Sélecteur de la couleur d'accent : une barre de teinte, un carré saturation / luminosité, et un aperçu du
 * thème obtenu, clair et sombre. [color] est la couleur enregistrée ; [onPicked] reçoit la couleur choisie une fois
 * le doigt levé, déjà bornée par [AccentColors.adjust] (l'écran dit alors qu'elle a été corrigée).
 */
@Composable
internal fun AccentPicker(color: Int?, onPicked: (Int) -> Unit) {
    val start = AccentColors.toHsl(color ?: DEFAULT_COLOR)
    var hue by remember(color) { mutableFloatStateOf(start.hue) }
    var saturation by remember(color) { mutableFloatStateOf(start.saturation) }
    var lightness by remember(color) { mutableFloatStateOf(start.lightness) }
    var corrected by remember { mutableStateOf(false) }
    val current = AccentColors.fromHsl(hue, saturation, lightness)
    val finish = {
        // Lu au moment du geste : un appui change puis valide dans le même instant, avant toute recomposition.
        val adjusted = AccentColors.adjust(AccentColors.fromHsl(hue, saturation, lightness))
        corrected = adjusted.changed
        onPicked(adjusted.color)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SaturationLightnessSquare(
            hue = hue,
            saturation = saturation,
            lightness = lightness,
            onChange = { s, l ->
                saturation = s
                lightness = l
            },
            onFinish = finish,
        )
        HueBar(hue = hue, onChange = { hue = it }, onFinish = finish)
        if (corrected) {
            Text(
                stringResource(R.string.appearance_accent_adjusted),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        val preview = AccentColors.adjust(current).color
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val light = stringResource(R.string.appearance_theme_light)
            val dark = stringResource(R.string.appearance_theme_dark)
            ThemePreview(light, schemeFromSeed(preview, dark = false), Modifier.weight(1f))
            ThemePreview(dark, schemeFromSeed(preview, dark = true), Modifier.weight(1f))
        }
    }
}

private const val DEFAULT_COLOR = 0xFF5C6BC0.toInt()
private const val SQUARE_ROWS = 48

@Composable
private fun SaturationLightnessSquare(
    hue: Float,
    saturation: Float,
    lightness: Float,
    onChange: (Float, Float) -> Unit,
    onFinish: () -> Unit,
) {
    val description = stringResource(R.string.appearance_accent_square)
    val low = AccentColors.MIN_LIGHTNESS
    val high = AccentColors.MAX_LIGHTNESS
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(12.dp))
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                fun pick(at: Offset) = change(
                    (at.x / size.width).coerceIn(0f, 1f),
                    high - (at.y / size.height).coerceIn(0f, 1f) * (high - low),
                )
                detectTapGestures(onTap = {
                    pick(it)
                    finish()
                })
            }
            .pointerInput(Unit) {
                fun pick(at: Offset) = change(
                    (at.x / size.width).coerceIn(0f, 1f),
                    high - (at.y / size.height).coerceIn(0f, 1f) * (high - low),
                )
                detectDragGestures(onDragStart = ::pick, onDragEnd = { finish() }, onDragCancel = { finish() }) { c, _ ->
                    pick(c.position)
                }
            },
    ) {
        val rowHeight = size.height / SQUARE_ROWS
        for (row in 0 until SQUARE_ROWS) {
            val l = high - (row + 0.5f) / SQUARE_ROWS * (high - low)
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color(AccentColors.fromHsl(hue, 0f, l)), Color(AccentColors.fromHsl(hue, 1f, l))),
                ),
                topLeft = Offset(0f, row * rowHeight),
                // Léger recouvrement : pas de filet entre les rangées.
                size = Size(size.width, rowHeight + 1f),
            )
        }
        val center = Offset(saturation * size.width, (high - lightness) / (high - low) * size.height)
        drawCircle(Color.White, 12.dp.toPx(), center, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.4f), 14.dp.toPx(), center, style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun HueBar(hue: Float, onChange: (Float) -> Unit, onFinish: () -> Unit) {
    val description = stringResource(R.string.appearance_accent_hue)
    val stops = remember { (0..6).map { Color(AccentColors.fromHsl(it * 60f, 1f, 0.5f)) } }
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    change((it.x / size.width).coerceIn(0f, 1f) * 359f)
                    finish()
                })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { change((it.x / size.width).coerceIn(0f, 1f) * 359f) },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                ) { c, _ -> change((c.position.x / size.width).coerceIn(0f, 1f) * 359f) }
            },
    ) {
        drawRect(Brush.horizontalGradient(stops))
        val x = hue / 359f * size.width
        drawCircle(Color.White, 12.dp.toPx(), Offset(x, size.height / 2f), style = Stroke(3.dp.toPx()))
    }
}

/** Petite maquette d'un thème : fond, bouton principal, carte et texte. */
@Composable
private fun ThemePreview(label: String, scheme: ColorScheme, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.background)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = scheme.onBackground, style = MaterialTheme.typography.labelMedium)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.primary)
                .padding(vertical = 6.dp),
        ) {
            Text("Aa", Modifier.padding(horizontal = 10.dp), color = scheme.onPrimary, style = MaterialTheme.typography.labelLarge)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.primaryContainer)
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(scheme.tertiary))
            Spacer(Modifier.size(6.dp))
            Text("Aa", color = scheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
        }
    }
}
