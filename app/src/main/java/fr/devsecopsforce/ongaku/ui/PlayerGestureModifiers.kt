// Gestes de l'écran de lecture et du mini-lecteur ; les règles sont dans PlayerGestures.
package fr.devsecopsforce.ongaku.ui

import android.content.SharedPreferences
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.PlayerGestures

/** Réglage des gestes, suivi en direct : en deux colonnes, l'écran de lecture reste affiché. */
@Composable
internal fun rememberPlayerGestures(): Boolean {
    val context = LocalContext.current
    val settings = remember { PlaybackSettings(context) }
    var enabled by remember { mutableStateOf(settings.playerGestures) }
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PlaybackSettings.KEY_PLAYER_GESTURES) enabled = settings.playerGestures
        }
        settings.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled
}

/**
 * Glissement : [onDrag] suit le doigt (déplacement depuis le début, puis zéro au relâchement),
 * [onSwipe] reçoit le geste reconnu. Seulement horizontal si [vertical] est faux, pour laisser
 * défiler une liste (paroles). Les fonctions passées doivent lire un état à jour
 * (rememberUpdatedState) : le geste n'est pas relancé quand elles changent.
 */
internal fun Modifier.swipeGestures(
    enabled: Boolean,
    vertical: Boolean,
    canClose: Boolean,
    threshold: Dp,
    onDrag: (Offset) -> Unit,
    onSwipe: (PlayerGestures.Swipe) -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(vertical, canClose, threshold) {
        val limit = threshold.toPx()
        var total = Offset.Zero
        val start = { _: Offset -> total = Offset.Zero }
        val end = {
            PlayerGestures.swipe(total.x, total.y, limit, canClose)?.let(onSwipe)
            total = Offset.Zero
            onDrag(Offset.Zero)
        }
        val cancel = {
            total = Offset.Zero
            onDrag(Offset.Zero)
        }
        if (vertical) {
            detectDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = cancel) { change, amount ->
                change.consume()
                total += amount
                onDrag(total)
            }
        } else {
            detectHorizontalDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = cancel) { change, amount ->
                change.consume()
                total += Offset(amount, 0f)
                onDrag(total)
            }
        }
    }
}

/** Double appui sur un bord : recul ou avance de dix secondes (voir [PlayerGestures.side]). */
internal fun Modifier.seekTaps(enabled: Boolean, onSeek: (PlayerGestures.Side) -> Unit): Modifier = if (!enabled) {
    this
} else {
    pointerInput(Unit) {
        detectTapGestures(
            onDoubleTap = { position -> PlayerGestures.side(position.x, size.width.toFloat())?.let(onSeek) },
        )
    }
}
