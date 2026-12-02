// Corbeille des listes : les listes supprimées, gardées trente jours avant d'être effacées.
package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.PlaylistTrash
import fr.devsecopsforce.ongaku.data.TrashedPlaylist

@Composable
internal fun PlaylistTrashDialog(
    trash: List<TrashedPlaylist>,
    existingIds: Set<Long>,
    onRestore: (id: String) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmEmpty by rememberSaveable { mutableStateOf(false) }
    // Dernière liste remise ou corbeille vidée : plus rien à montrer.
    LaunchedEffect(trash.isEmpty()) { if (trash.isEmpty()) onDismiss() }
    val now = remember { System.currentTimeMillis() }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(stringResource(R.string.playlist_trash_empty_title)) },
            text = { Text(stringResource(R.string.playlist_trash_empty_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEmpty = false
                        onEmpty()
                    },
                ) { Text(stringResource(R.string.playlist_trash_empty)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_trash_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.playlist_trash_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn {
                    items(trash, key = { it.playlist.id }) { entry ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val days = PlaylistTrash.daysLeft(entry, now)
                                Text(
                                    countLabel(entry.playlist.trackIds, existingIds) + " · " +
                                        pluralStringResource(R.plurals.playlist_trash_days_left, days, days),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { onRestore(entry.playlist.id) }) {
                                Text(stringResource(R.string.playlist_trash_restore))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
        dismissButton = {
            TextButton(onClick = { confirmEmpty = true }) { Text(stringResource(R.string.playlist_trash_empty)) }
        },
    )
}
