// Listes M3U : compte rendu d'un import.
package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R

/** Type proposé au sélecteur de fichiers pour l'export. */
internal const val M3U_MIME = "audio/x-mpegurl"

/** Au-delà, les introuvables ne sont plus énumérés un par un. */
private const val MAX_LISTED = 100

@Composable
internal fun M3uReportDialog(result: M3uImportResult, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
        title = {
            Text(stringResource(if (result.added > 0) R.string.m3u_report_title else R.string.m3u_report_none_title))
        },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (result.added > 0) {
                    Text(pluralStringResource(R.plurals.m3u_report_added, result.added, result.added, result.name))
                }
                if (result.ignored > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(pluralStringResource(R.plurals.m3u_report_ignored, result.ignored, result.ignored))
                }
                if (result.missing.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(pluralStringResource(R.plurals.m3u_report_missing, result.missing.size, result.missing.size))
                    result.missing.take(MAX_LISTED).forEach { name ->
                        Text(
                            "• $name",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (result.missing.size > MAX_LISTED) {
                        Text(
                            stringResource(R.string.m3u_report_more, result.missing.size - MAX_LISTED),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
    )
}
