// Santé de la bibliothèque : doublons probables, tags manquants, albums sans pochette, fichiers
// illisibles. Des listes à lire : l'écran ne modifie ni ne supprime rien.
package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.LibraryHealth
import fr.devsecopsforce.ongaku.data.LibraryHealth.MissingTag
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackDetails
import fr.devsecopsforce.ongaku.data.TrackGroup
import fr.devsecopsforce.ongaku.data.UnreadableFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class HealthSection(val label: Int) {
    DUPLICATES(R.string.health_duplicates),
    TAGS(R.string.health_tags),
    COVERS(R.string.health_covers),
    UNREADABLE(R.string.health_unreadable),
}

@Composable
internal fun HealthScreen(
    tracks: List<Track>,
    /** Albums de ces morceaux, avec la pochette de leurs fichiers. */
    albums: List<TrackGroup>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onOpenAlbum: (TrackGroup) -> Unit,
    /** Chercher en ligne les pochettes de ces albums ; null si la recherche est désactivée. */
    onFindCovers: ((List<TrackGroup>) -> Unit)? = null,
) {
    val context = LocalContext.current
    var section by rememberSaveable { mutableStateOf(HealthSection.DUPLICATES.ordinal) }
    val duplicates = remember(tracks) { LibraryHealth.duplicates(tracks) }
    val duplicateTracks = remember(duplicates) { duplicates.flatten() }
    val missingTags = remember(tracks) { LibraryHealth.withMissingTags(tracks) }
    val unreadableIds = remember { UnreadableFiles(context).all() }
    val unreadable = remember(tracks) { LibraryHealth.unreadable(tracks, unreadableIds.keys) }
    // La pochette se cherche dans la base d'Android, hors du fil principal : la liste arrive ensuite.
    var withoutCover by remember(albums) { mutableStateOf<List<TrackGroup>?>(null) }
    LaunchedEffect(albums) {
        withoutCover = withContext(Dispatchers.IO) { LibraryHealth.albumsWithoutCover(albums) { hasCover(context, it) } }
    }
    val counts = listOf(duplicates.size, missingTags.size, withoutCover?.size, unreadable.size)

    Column(Modifier.fillMaxSize()) {
        Hint(stringResource(R.string.health_hint))
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HealthSection.entries.forEachIndexed { index, entry ->
                FilterChip(
                    selected = section == index,
                    onClick = { section = index },
                    label = { Text(stringResource(entry.label) + (counts[index]?.let { " ($it)" } ?: "")) },
                )
            }
        }
        when (HealthSection.entries[section]) {
            HealthSection.DUPLICATES -> TrackList(
                tracks = duplicateTracks,
                currentId = currentId,
                actions = actions,
                onPlay = onPlay,
                emptyMessage = stringResource(R.string.health_duplicates_empty),
                extraLabel = { track -> duplicateLabel(track) },
            )
            HealthSection.TAGS -> TrackList(
                tracks = missingTags,
                currentId = currentId,
                actions = actions,
                onPlay = onPlay,
                emptyMessage = stringResource(R.string.health_tags_empty),
                extraLabel = { track -> missingTagsLabel(track) },
            )
            HealthSection.COVERS -> when (val albumsWithoutCover = withoutCover) {
                null -> CenteredMessage(stringResource(R.string.health_covers_searching))
                else -> if (albumsWithoutCover.isEmpty()) {
                    CenteredMessage(stringResource(R.string.health_covers_empty))
                } else {
                    Column {
                        val searchable = albumsWithoutCover.filterNot { it.tracks.first().albumMissing }
                        if (onFindCovers != null && searchable.isNotEmpty()) {
                            OutlinedButton(onClick = { onFindCovers(searchable) }, Modifier.padding(horizontal = 16.dp)) {
                                Text(stringResource(R.string.covers_find_all))
                            }
                        }
                        GroupList(albumsWithoutCover, onOpen = onOpenAlbum)
                    }
                }
            }
            HealthSection.UNREADABLE -> TrackList(
                tracks = unreadable,
                currentId = currentId,
                actions = actions,
                onPlay = onPlay,
                emptyMessage = stringResource(R.string.health_unreadable_empty),
                extraLabel = { track -> unreadableLabel(track, unreadableIds[track.id]) },
            )
        }
    }
}

/** Dossier, format et taille : de quoi choisir lequel des doublons garder. */
private fun duplicateLabel(track: Track): String =
    listOf(track.folder, TrackDetails.format(track.extension, null), TrackDetails.size(track.sizeBytes))
        .filter { it.isNotBlank() }
        .joinToString(" · ")

@Composable
private fun missingTagsLabel(track: Track): String {
    // joinToString n'est pas « inline » : les textes sont lus avant.
    val names = mapOf(
        MissingTag.TITLE to stringResource(R.string.health_missing_title),
        MissingTag.ARTIST to stringResource(R.string.health_missing_artist),
        MissingTag.ALBUM to stringResource(R.string.health_missing_album),
    )
    return LibraryHealth.missingTags(track).joinToString(", ") { names.getValue(it) }
}

@Composable
private fun unreadableLabel(track: Track, failedAtMs: Long?): String {
    val date = failedAtMs?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.FRANCE).format(Date(it)) }
    return listOfNotNull(track.folder.takeIf { it.isNotBlank() }, date?.let { stringResource(R.string.health_unreadable_since, it) })
        .joinToString(" · ")
}

/** Une pochette corrigée dans Ongaku, ou une que la base d'Android sait servir. */
private fun hasCover(context: android.content.Context, album: TrackGroup): Boolean {
    val uri = album.artworkUri ?: return false
    if (uri.scheme == "file") return true
    return try {
        context.contentResolver.openInputStream(uri)?.use { it.read() != -1 } ?: false
    } catch (e: IOException) {
        false
    } catch (e: SecurityException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }
}
