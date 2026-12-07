// Corrections des informations d'un morceau, gardées dans Ongaku : le fichier n'est jamais modifié.
package fr.devsecopsforce.ongaku.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.LibraryCache
import fr.devsecopsforce.ongaku.data.TagEdit
import fr.devsecopsforce.ongaku.data.TagEdits
import fr.devsecopsforce.ongaku.data.Track
import java.io.File

/**
 * Formulaire « Modifier les informations ». Les champs montrent ce qu'Ongaku affiche ; sous chacun,
 * la valeur du fichier. Un champ vidé reprend la valeur du fichier.
 */
@Composable
internal fun TagEditDialog(trackId: Long, edit: TagEdit?, onSave: (edit: TagEdit, newCover: Uri?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var original by remember(trackId) { mutableStateOf<Track?>(null) }
    var missing by remember(trackId) { mutableStateOf(false) }
    LaunchedEffect(trackId) {
        original = orNullIfUnreadable { LibraryCache.rawTracks(context) }?.firstOrNull { it.id == trackId }
        missing = original == null
    }
    val file = original
    if (file == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
            text = {
                if (missing) {
                    Text(stringResource(R.string.tags_missing))
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            },
        )
        return
    }
    val fileArtist = if (file.artistMissing) "" else file.artist
    var title by rememberSaveable(trackId) { mutableStateOf(edit?.title ?: file.title) }
    var artist by rememberSaveable(trackId) { mutableStateOf(edit?.artist ?: fileArtist) }
    var albumArtist by rememberSaveable(trackId) { mutableStateOf(edit?.albumArtist ?: file.albumArtist) }
    var album by rememberSaveable(trackId) { mutableStateOf(edit?.album ?: file.album) }
    var genre by rememberSaveable(trackId) { mutableStateOf(edit?.genre ?: file.genre) }
    var year by rememberSaveable(trackId) { mutableStateOf((edit?.year ?: file.year).takeIf { it > 0 }?.toString().orEmpty()) }
    // Pochette : celle déjà choisie dans Ongaku, une nouvelle image, ou celle du fichier (null).
    var keptCover by rememberSaveable(trackId) { mutableStateOf(edit?.cover) }
    var pickedCover by rememberSaveable(trackId) { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedCover = uri
    }
    val coverShown: Uri? = pickedCover
        ?: keptCover?.let { Uri.fromFile(File(File(context.filesDir, "backgrounds"), it)) }
        ?: file.artworkUri

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tags_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.tags_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(coverShown, Modifier.size(72.dp), iconSize = 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        ) { Text(stringResource(R.string.tags_cover_choose)) }
                        if (pickedCover != null || keptCover != null) {
                            TextButton(
                                onClick = {
                                    pickedCover = null
                                    keptCover = null
                                },
                            ) { Text(stringResource(R.string.tags_cover_file)) }
                        }
                    }
                }
                TagField(stringResource(R.string.tags_field_title), title, file.title) { title = it }
                TagField(stringResource(R.string.tags_field_artist), artist, fileArtist) { artist = it }
                TagField(stringResource(R.string.tags_field_album_artist), albumArtist, file.albumArtist) { albumArtist = it }
                TagField(stringResource(R.string.tags_field_album), album, file.album) { album = it }
                TagField(stringResource(R.string.tags_field_genre), genre, file.genre) { genre = it }
                TagField(
                    stringResource(R.string.tags_field_year),
                    year,
                    file.year.takeIf { it > 0 }?.toString().orEmpty(),
                    number = true,
                ) { value -> year = value.filter(Char::isDigit).take(4) }
                if (edit != null) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { onSave(TagEdit(), null) }) { Text(stringResource(R.string.tags_reset)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val form = TagEdits.fromForm(file, title, artist, albumArtist, album, genre, year, cover = keptCover)
                    onSave(form, pickedCover)
                },
            ) { Text(stringResource(R.string.tags_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun TagField(label: String, value: String, fileValue: String, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        supportingText = {
            Text(
                if (fileValue.isEmpty()) stringResource(R.string.tags_file_empty) else stringResource(R.string.tags_file_value, fileValue),
                maxLines = 1,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
