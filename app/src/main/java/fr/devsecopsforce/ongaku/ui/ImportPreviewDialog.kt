// Import d'une sauvegarde : aperçu de son contenu et choix de ce qu'on reprend.
package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.BackupSelection
import fr.devsecopsforce.ongaku.data.BackupSelection.Part
import fr.devsecopsforce.ongaku.data.PlaylistBackup
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Contenu de la sauvegarde lue, avec une case par partie : rien n'est écrit avant [onConfirm], et
 * [onDismiss] ne laisse aucune trace. Une partie vide dans la sauvegarde ne se coche pas.
 */
@Composable
internal fun ImportPreviewDialog(preview: ImportPreview, onConfirm: (Set<Part>) -> Unit, onDismiss: () -> Unit) {
    val summary = remember(preview) { BackupSelection.summarize(preview.imported) }
    var selected by remember(preview) { mutableStateOf(BackupSelection.DEFAULT_PARTS.filter { summary.countOf(it) > 0 }.toSet()) }
    var showMissing by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_preview_title)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(backupDateText(summary))
                Spacer(Modifier.height(4.dp))
                Hint(stringResource(R.string.backup_preview_hint))
                Spacer(Modifier.height(8.dp))
                Part.entries.forEach { part ->
                    val count = summary.countOf(part)
                    PartRow(
                        label = stringResource(partLabel(part)),
                        detail = if (count > 0) partDetail(part, summary) else stringResource(R.string.backup_preview_nothing),
                        checked = part in selected,
                        enabled = count > 0,
                        onChange = { on -> selected = if (on) selected + part else selected - part },
                    )
                    if (part == Part.SETTINGS) Hint(stringResource(R.string.backup_import_settings_note))
                }
                if (summary.missing > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.backup_preview_missing, summary.missing))
                    TextButton(onClick = { showMissing = true }) { Text(stringResource(R.string.backup_preview_missing_show)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }, enabled = selected.isNotEmpty()) {
                Text(stringResource(R.string.backup_preview_import))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
    if (showMissing) MissingTracksDialog(preview.imported.missingList) { showMissing = false }
}

@Composable
private fun PartRow(label: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(label)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Les morceaux de la sauvegarde que ce téléphone n'a pas : de quoi savoir quoi y recopier. */
@Composable
private fun MissingTracksDialog(missing: List<PlaylistBackup.MissingTrack>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
        title = { Text(stringResource(R.string.backup_missing_title)) },
        text = {
            Column {
                Hint(stringResource(R.string.backup_missing_hint))
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(missing) { track ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(track.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    )
}

private fun partLabel(part: Part) = when (part) {
    Part.PLAYLISTS -> R.string.backup_part_playlists
    Part.RULE_LISTS -> R.string.backup_part_rules
    Part.HISTORY -> R.string.backup_part_history
    Part.TAG_EDITS -> R.string.backup_part_tags
    Part.IMAGES -> R.string.backup_part_images
    Part.SETTINGS -> R.string.backup_part_settings
}

@Composable
private fun partDetail(part: Part, summary: BackupSelection.Summary): String = when (part) {
    Part.PLAYLISTS -> stringResource(R.string.backup_detail_playlists, summary.playlists, summary.favorites, summary.ratings)
    Part.RULE_LISTS -> stringResource(R.string.backup_detail_rules, summary.ruleLists)
    Part.HISTORY -> stringResource(R.string.backup_detail_history, summary.plays, summary.playCounts)
    Part.TAG_EDITS -> stringResource(R.string.backup_detail_tags, summary.tagEdits)
    Part.IMAGES -> stringResource(R.string.backup_detail_images, summary.images)
    Part.SETTINGS -> stringResource(R.string.backup_detail_settings, summary.settingsFiles)
}

@Composable
private fun backupDateText(summary: BackupSelection.Summary): String {
    val date = summary.createdAtMs?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.FRANCE).format(Date(it))
    }
    val base = if (date !=
        null
    ) {
        stringResource(R.string.backup_preview_date, date)
    } else {
        stringResource(R.string.backup_preview_date_unknown)
    }
    return if (summary.appVersion != null) stringResource(R.string.backup_preview_with_version, base, summary.appVersion) else base
}
