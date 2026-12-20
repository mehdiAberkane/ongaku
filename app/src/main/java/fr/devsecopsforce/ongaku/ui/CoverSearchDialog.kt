package fr.devsecopsforce.ongaku.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.CoverCandidate
import fr.devsecopsforce.ongaku.data.CoverSearch
import fr.devsecopsforce.ongaku.data.TrackGroup
import fr.devsecopsforce.ongaku.data.artistNames
import java.io.IOException

/**
 * Pochettes proposées pour le premier album de [queue] : on en garde une, on passe au suivant, ou on
 * arrête. [onNext] retire cet album de la file.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CoverSearchDialog(queue: List<TrackGroup>, onKeep: (TrackGroup, ByteArray) -> Unit, onNext: () -> Unit, onStop: () -> Unit) {
    val album = queue.first()
    val context = LocalContext.current
    var found by remember(album.key) { mutableStateOf<List<CoverCandidate>?>(null) }
    var failed by remember(album.key) { mutableStateOf(false) }
    var chosen by remember(album.key) { mutableStateOf<CoverCandidate?>(null) }
    val first = album.tracks.first()
    // « Artiste inconnu » n'est pas un artiste à chercher.
    val artist = if (first.artistMissing && first.albumArtist.isEmpty()) "" else artistNames(album.subtitle).first()

    LaunchedEffect(album.key) {
        try {
            found = CoverSearch.search(context, album.title, artist)
        } catch (e: IOException) {
            failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onStop,
        title = { Text(album.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (queue.size > 1) Text(stringResource(R.string.covers_remaining, queue.size))
                val results = found
                when {
                    failed -> Text(stringResource(R.string.covers_failed))
                    results == null -> CircularProgressIndicator(Modifier.padding(16.dp))
                    results.isEmpty() -> Text(stringResource(R.string.covers_none))
                    else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        results.forEach { candidate ->
                            CandidateImage(candidate, candidate === chosen) { chosen = candidate }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosen != null,
                onClick = {
                    chosen?.let { onKeep(album, it.image) }
                    onNext()
                },
            ) { Text(stringResource(R.string.covers_keep)) }
        },
        dismissButton = {
            Row {
                if (queue.size > 1) TextButton(onClick = onNext) { Text(stringResource(R.string.covers_skip)) }
                TextButton(onClick = onStop) { Text(stringResource(R.string.covers_close)) }
            }
        },
    )
}

@Composable
private fun CandidateImage(candidate: CoverCandidate, selected: Boolean, onClick: () -> Unit) {
    val bitmap = remember(candidate) { BitmapFactory.decodeByteArray(candidate.image, 0, candidate.image.size)?.asImageBitmap() }
    val label = listOf(candidate.album.title, candidate.album.artist, candidate.album.year).filter { it.isNotBlank() }.joinToString(" · ")
    Column(Modifier.width(112.dp).clickable(onClick = onClick)) {
        if (bitmap != null) {
            val frame = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null
            Image(bitmap, label, Modifier.size(112.dp).then(frame?.let { Modifier.border(it) } ?: Modifier))
        }
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
