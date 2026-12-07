// Ce que les listes de morceaux ont en commun : ce qui s'y sélectionne, le retour au morceau en cours
// et le tri d'une page.
package fr.devsecopsforce.ongaku.ui

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackSort
import fr.devsecopsforce.ongaku.data.sorted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** Le résultat de [read], ou null s'il échoue ; une annulation, elle, remonte. */
internal inline fun <T> orNullIfUnreadable(read: () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("Ongaku", "Lecture impossible", e)
    null
}

/** Les morceaux de la liste affichée, déclarés par elle ([SelectableTracks]). */
internal class ShownTracks {
    var tracks: List<Track> = emptyList()

    fun ids(): List<Long> = tracks.map { it.id }
}

@Composable
internal fun SelectableTracks(tracks: List<Track>) {
    val shown = LocalTrackSelection.current?.shown ?: return
    DisposableEffect(shown, tracks) {
        shown.tracks = tracks
        onDispose { if (shown.tracks === tracks) shown.tracks = emptyList() }
    }
}

/** Position du morceau en cours ([currentId], identifiant du lecteur) ; -1 s'il n'est pas là. */
internal fun List<Track>.indexOfId(currentId: String?): Int {
    val id = currentId?.toLongOrNull() ?: return -1
    return indexOfFirst { it.id == id }
}

/** Une liste avec, quand le morceau en cours n'est pas à l'écran, un bouton qui y ramène. */
@Composable
internal fun WithJumpToCurrent(listState: LazyListState, index: Int, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val away by remember(listState, index) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            index >= 0 && visible.isNotEmpty() && visible.none { it.index == index }
        }
    }
    Box(Modifier.fillMaxSize()) {
        content()
        if (away) {
            SmallFloatingActionButton(
                // Deux lignes au-dessus : le morceau se voit dans sa suite.
                onClick = { scope.launch { listState.scrollToItem((index - 2).coerceAtLeast(0)) } },
                // À gauche de l'index par lettre.
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 16.dp),
            ) {
                Icon(Icons.Rounded.MyLocation, stringResource(R.string.list_jump_current))
            }
        }
    }
}

/** Tris proposés dans une page ; null garde son ordre d'origine. */
private val PAGE_SORTS = listOf(null, TrackSort.TITLE, TrackSort.DATE_ADDED, TrackSort.DURATION, TrackSort.PLAYS)

@Composable
internal fun PageSortSelector(selected: TrackSort?, onSelect: (TrackSort?) -> Unit) {
    SortSelector(PAGE_SORTS, selected, { stringResource(it?.label ?: R.string.sort_original) }, onSelect)
}

/** [tracks] dans l'ordre [sort], calculé hors du fil principal. */
@Composable
internal fun sortedPage(tracks: List<Track>, sort: TrackSort?, counts: Map<Long, Int>): List<Track> {
    if (sort == null) return tracks
    val plays = if (sort == TrackSort.PLAYS) counts else emptyMap()
    val sorted by produceState(tracks, tracks, sort, plays) {
        value = withContext(Dispatchers.Default) { tracks.sorted(sort, plays) }
    }
    return sorted
}
