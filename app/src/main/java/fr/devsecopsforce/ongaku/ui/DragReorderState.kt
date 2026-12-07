// Glisser une ligne pour la déplacer, avec la liste qui défile quand le doigt approche d'un bord :
// partagé par les listes et la file d'attente.
package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.PlaylistEdits
import kotlin.math.roundToInt

@Stable
internal class DragReorderState(private val listState: LazyListState) {
    /** Position de départ de la ligne déplacée ; null hors d'un glissement. */
    var from by mutableStateOf<Int?>(null)
        private set

    /** Position où la ligne tomberait. */
    var target by mutableIntStateOf(0)
        private set

    /** Chemin du doigt depuis le départ, défilement de la liste compris. */
    private var offset by mutableFloatStateOf(0f)
    var rowHeight by mutableIntStateOf(1)
    var lastIndex = 0

    fun start(position: Int) {
        from = position
        target = position
        offset = 0f
    }

    fun drag(amount: Float) {
        val start = from ?: return
        offset += amount
        val next = (start + (offset / rowHeight).roundToInt()).coerceIn(0, lastIndex)
        if (next == target) return
        // Sans cela, la liste suivrait la ligne déplacée quand c'est la première visible.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        target = next
    }

    /** Fin du geste : de quelle position à quelle autre, ou null si rien ne bouge. */
    fun end(): Pair<Int, Int>? {
        val start = from
        val end = target
        cancel()
        return if (start == null || start == end) null else start to end
    }

    fun cancel() {
        from = null
        offset = 0f
    }

    /** Décalage vertical de la ligne déplacée par rapport à sa place du moment. */
    fun translation(): Float = from?.let { offset - (target - it) * rowHeight } ?: 0f

    /** Fait défiler la liste tant que la ligne est tenue près d'un bord ; annulé à la fin du geste. */
    suspend fun autoScroll() {
        while (true) {
            withFrameNanos {}
            val step = edgeStep()
            if (step != 0f) drag(listState.scrollBy(step))
        }
    }

    private fun edgeStep(): Float {
        val layout = listState.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == target } ?: return 0f
        val center = item.offset + translation() + item.size / 2f
        val step = PlaylistEdits.edgeScroll(center, layout.viewportStartOffset, layout.viewportEndOffset, rowHeight)
        // Seulement dans le sens du geste : prendre la dernière ligne visible ne fait pas défiler.
        return if (step * offset > 0f) step else 0f
    }
}

@Composable
internal fun rememberDragReorder(listState: LazyListState, itemCount: Int): DragReorderState {
    val state = remember(listState) { DragReorderState(listState) }
    state.lastIndex = (itemCount - 1).coerceAtLeast(0)
    val dragging = state.from != null
    LaunchedEffect(state, dragging) { if (dragging) state.autoScroll() }
    return state
}

/**
 * Poignée de déplacement : [modifier] porte le glissement, sur toute la zone tactile. TalkBack propose
 * aussi « Monter » et « Descendre », sans glisser.
 */
@Composable
internal fun ReorderHandle(position: Int, lastIndex: Int, modifier: Modifier, onMove: (from: Int, to: Int) -> Unit) {
    val description = stringResource(R.string.library_move)
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    Box(
        modifier
            .size(48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                customActions = buildList {
                    if (position > 0) {
                        add(
                            CustomAccessibilityAction(up) {
                                onMove(position, position - 1)
                                true
                            },
                        )
                    }
                    if (position < lastIndex) {
                        add(
                            CustomAccessibilityAction(down) {
                                onMove(position, position + 1)
                                true
                            },
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.DragHandle, contentDescription = null)
    }
}
