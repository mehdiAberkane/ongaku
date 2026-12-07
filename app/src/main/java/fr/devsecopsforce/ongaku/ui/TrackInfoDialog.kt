// « Informations du fichier » du menu d'un morceau : ce qu'Android sait du fichier, en lecture seule.
package fr.devsecopsforce.ongaku.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AudioDetails
import fr.devsecopsforce.ongaku.data.Ratings
import fr.devsecopsforce.ongaku.data.ReplayGain
import fr.devsecopsforce.ongaku.data.ReplayGainTags
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackDetails
import fr.devsecopsforce.ongaku.playback.ReplayGainReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun TrackInfoDialog(track: Track, plays: Int, rating: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // L'en-tête du fichier se lit hors du fil principal ; null tant qu'il n'est pas lu.
    val details by produceState<AudioDetails?>(null, track.uri) {
        value = withContext(Dispatchers.IO) { TrackDetails.read(context, track.uri) }
    }
    val gain by produceState<ReplayGainTags?>(null, track.uri) {
        value = ReplayGainReader.readFile(context, track.uri)
    }
    val unknown = stringResource(R.string.info_unknown)
    val reading = stringResource(R.string.info_reading)
    val read = details
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(track.title) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    InfoLine(R.string.info_format, TrackDetails.format(track.extension, read?.mimeType))
                    InfoLine(
                        R.string.info_bitrate,
                        if (read == null) reading else TrackDetails.bitrate(read.bitrate) ?: unknown,
                    )
                    InfoLine(
                        R.string.info_sample_rate,
                        if (read == null) reading else TrackDetails.sampleRate(read.sampleRate) ?: unknown,
                    )
                    InfoLine(
                        R.string.info_replaygain,
                        gain?.let { ReplayGain.describe(it) ?: stringResource(R.string.info_replaygain_none) } ?: reading,
                    )
                    InfoLine(R.string.info_duration, formatTime(track.durationMs))
                    InfoLine(R.string.info_size, TrackDetails.size(track.sizeBytes))
                    InfoLine(R.string.info_path, track.relativePath.ifEmpty { unknown })
                    InfoLine(R.string.info_date_added, TrackDetails.dateAdded(track.dateAddedSeconds) ?: unknown)
                    InfoLine(R.string.info_plays, plays.toString())
                    if (track.composer.isNotEmpty()) InfoLine(R.string.info_composer, track.composer)
                    InfoLine(R.string.info_rating, if (rating > 0) Ratings.stars(rating) else stringResource(R.string.info_no_rating))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
    )
}

@Composable
private fun InfoLine(@StringRes label: Int, value: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
