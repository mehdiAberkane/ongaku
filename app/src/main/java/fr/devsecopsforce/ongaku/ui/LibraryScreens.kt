// Onglets de la bibliothèque, recherche, listes de morceaux, d'albums et d'artistes.
@file:OptIn(ExperimentalMaterial3Api::class)

package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AlbumSort
import fr.devsecopsforce.ongaku.data.AppData
import fr.devsecopsforce.ongaku.data.FolderTree
import fr.devsecopsforce.ongaku.data.GroupRow
import fr.devsecopsforce.ongaku.data.LyricsLoader
import fr.devsecopsforce.ongaku.data.LyricsSearch
import fr.devsecopsforce.ongaku.data.Playlist
import fr.devsecopsforce.ongaku.data.PlaylistEdits
import fr.devsecopsforce.ongaku.data.RecentQueries
import fr.devsecopsforce.ongaku.data.RuleList
import fr.devsecopsforce.ongaku.data.SearchResults
import fr.devsecopsforce.ongaku.data.SmartList
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackGroup
import fr.devsecopsforce.ongaku.data.TrackSort
import fr.devsecopsforce.ongaku.data.albums
import fr.devsecopsforce.ongaku.data.artists
import fr.devsecopsforce.ongaku.data.rows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun LibraryTabs(
    tab: Int,
    onTabChange: (Int) -> Unit,
    tracks: List<Track>,
    /** Index par lettre, calculés avec les listes ; null si le tri n'est pas alphabétique. */
    trackLetters: List<Pair<Char, Int>>?,
    albumLetters: List<Pair<Char, Int>>?,
    artistLetters: List<Pair<Char, Int>>,
    trackSort: TrackSort,
    onTrackSortChange: (TrackSort) -> Unit,
    albums: List<TrackGroup>,
    albumSort: AlbumSort,
    onAlbumSortChange: (AlbumSort) -> Unit,
    artists: List<TrackGroup>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onOpenGroup: (TrackGroup) -> Unit,
    onOpenFavorites: () -> Unit,
    smartSize: Int,
    onOpenSmart: (SmartList) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    ruleCounts: Map<String, Int>,
    onOpenRuleList: (RuleList) -> Unit,
    onCreateRuleList: () -> Unit,
    onOpenTrash: () -> Unit,
    existingIds: Set<Long>,
    folders: FolderTree.View,
    onOpenFolder: (String) -> Unit,
    /** Null tant qu'ils se calculent. */
    genres: List<TrackGroup>?,
    decades: List<TrackGroup>?,
    albumGrid: Boolean,
    onAlbumGridChange: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PlayAllButtons(onPlayAll)
        // Sept onglets : la rangée défile au lieu de tasser les titres.
        PrimaryScrollableTabRow(selectedTabIndex = tab, containerColor = Color.Transparent, edgePadding = 8.dp) {
            LIBRARY_TABS.forEachIndexed { index, title ->
                Tab(
                    selected = tab == index,
                    onClick = { onTabChange(index) },
                    text = { Text(stringResource(title), maxLines = 1) },
                )
            }
        }
        // Chaque onglet retrouve sa position de défilement.
        val tabs = rememberSaveableStateHolder()
        tabs.SaveableStateProvider(tab) {
            when (tab) {
                0 -> {
                    SortSelector(TrackSort.entries, trackSort, { stringResource(it.label) }, onTrackSortChange)
                    TrackList(tracks, currentId, actions, onPlay, letters = trackLetters)
                }
                1 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            SortSelector(AlbumSort.entries, albumSort, { stringResource(it.label) }, onAlbumSortChange)
                        }
                        IconButton(onClick = { onAlbumGridChange(!albumGrid) }) {
                            Icon(
                                if (albumGrid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                stringResource(if (albumGrid) R.string.library_albums_as_list else R.string.library_albums_as_grid),
                            )
                        }
                    }
                    val albumSubtitle: @Composable (TrackGroup) -> String = { album ->
                        if (albumSort == AlbumSort.YEAR) {
                            listOfNotNull(album.subtitle, album.year?.toString()).joinToString(" · ")
                        } else {
                            album.subtitle
                        }
                    }
                    if (albumGrid) {
                        AlbumGrid(albums, onOpenGroup, albumSubtitle)
                    } else {
                        GroupList(albums, onOpenGroup, letters = albumLetters, subtitle = albumSubtitle)
                    }
                }
                2 -> GroupList(artists, onOpenGroup, letters = artistLetters, subtitle = { groupSubtitle(it) })
                GENRES_TAB, DECADES_TAB -> {
                    val groups = if (tab == GENRES_TAB) genres else decades
                    if (groups == null) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        GroupList(groups, onOpenGroup, subtitle = { groupSubtitle(it) })
                    }
                }
                4 -> FolderBrowser(
                    view = folders,
                    allTracks = emptyList(),
                    showPlayAll = false,
                    currentId = currentId,
                    actions = actions,
                    onPlay = onPlay,
                    onPlayAll = { _, _ -> },
                    onOpenFolder = onOpenFolder,
                )
                else -> PlaylistsTab(
                    actions.data,
                    existingIds,
                    onOpenFavorites,
                    smartSize,
                    onOpenSmart,
                    onOpenPlaylist,
                    onCreatePlaylist,
                    onImportPlaylist,
                    ruleCounts,
                    onOpenRuleList,
                    onCreateRuleList,
                    onOpenTrash,
                )
            }
        }
    }
}

/** « Lire » et « Lecture aléatoire » : remplacent la lecture en cours par toute la liste affichée. */
@Composable
internal fun PlayAllButtons(onPlayAll: (shuffled: Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = { onPlayAll(false) },
            modifier = Modifier.weight(1f).height(56.dp),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.library_play), maxLines = 1)
        }
        FilledTonalButton(
            onClick = { onPlayAll(true) },
            modifier = Modifier.weight(1f).height(56.dp),
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.library_shuffle), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** « Trier par : Titre ▾ », avec le choix dans un menu. */
@Composable
internal fun <T> SortSelector(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = 8.dp)) {
        TextButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.library_sort_by, label(selected)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            label(option),
                            fontWeight = if (option == selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

private const val SEARCH_DEBOUNCE_MS = 180L

/** Recherche dans toute la bibliothèque affichée, avec les résultats groupés par type. */
@Composable
internal fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    /** Résultat de la recherche précédente et son texte, affiché tant que le nouveau n'est pas prêt. */
    previous: Pair<String, SearchResults>?,
    /** Cherche hors du fil principal. */
    search: suspend (String) -> SearchResults,
    /** Change quand la bibliothèque change : la recherche est alors refaite. */
    library: Any,
    /** Les morceaux dont on peut lire les paroles à la demande. */
    allTracks: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onOpenGroup: (TrackGroup) -> Unit,
) {
    val context = LocalContext.current
    val recentStore = remember { RecentQueries(context) }
    var recent by remember { mutableStateOf(recentStore.all()) }
    // Une recherche n'est retenue que lorsqu'elle a servi : pas chaque début de mot tapé.
    val remember = { recent = recentStore.add(query) }
    // Paroles : cherchées seulement sur demande, et arrêtées dès que le texte change.
    var lyricsQuery by remember { mutableStateOf<String?>(null) }
    var lyrics by remember { mutableStateOf<LyricsSearch.Progress?>(null) }
    LaunchedEffect(lyricsQuery, query) {
        lyrics = null
        if (lyricsQuery != query) return@LaunchedEffect
        withContext(Dispatchers.Default) {
            LyricsSearch.run(query, allTracks, { LyricsLoader.load(context, it) }) { lyrics = it }
        }
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Clavier ouvert d'emblée, sauf au retour d'un album ouvert depuis les résultats.
    LaunchedEffect(Unit) { if (query.isEmpty()) focusRequester.requestFocus() }
    var found by remember { mutableStateOf(previous?.takeIf { it.first == query }) }
    val latestSearch by rememberUpdatedState(search)
    LaunchedEffect(query, library) {
        if (query.isBlank()) {
            found = null
            return@LaunchedEffect
        }
        // Une lettre de plus annule cette recherche avant qu'elle commence.
        if (found?.first != query) delay(SEARCH_DEBOUNCE_MS)
        found = query to latestSearch(query)
    }
    // Pendant la frappe, le résultat précédent reste affiché.
    val shown = found?.takeIf { query.isNotBlank() }
    SelectableTracks(shown?.second?.tracks.orEmpty())

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.search_placeholder)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.search_clear))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    remember()
                    keyboard?.hide()
                },
            ),
        )
        when {
            query.isBlank() && recent.isEmpty() -> CenteredMessage(stringResource(R.string.search_hint))
            query.isBlank() -> RecentSearchList(recent, onQueryChange) {
                recentStore.clear()
                recent = emptyList()
            }
            shown == null -> Unit
            else -> LazyColumn(Modifier.fillMaxSize()) {
                val results = shown.second
                if (results.isEmpty) {
                    item(key = "rien") {
                        Text(
                            stringResource(R.string.search_no_result, shown.first.trim()),
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                if (results.tracks.isNotEmpty()) {
                    item(key = "titres") { SectionHeader(stringResource(R.string.search_section_tracks, results.tracks.size)) }
                    itemsIndexed(results.tracks, key = { _, track -> "t${track.id}" }) { index, track ->
                        TrackRow(track, track.id.toString() == currentId, actions) {
                            keyboard?.hide()
                            remember()
                            onPlay(results.tracks, index)
                        }
                    }
                }
                if (results.albums.isNotEmpty()) {
                    item(key = "albums") { SectionHeader(stringResource(R.string.search_section_albums, results.albums.size)) }
                    items(results.albums, key = { "a${it.key}" }) { album ->
                        ListRow(album.title, album.subtitle, album.artworkUri, onClick = {
                            remember()
                            onOpenGroup(album)
                        })
                    }
                }
                if (results.artists.isNotEmpty()) {
                    item(key = "artistes") { SectionHeader(stringResource(R.string.search_section_artists, results.artists.size)) }
                    items(results.artists, key = { "r${it.key}" }) { artist ->
                        ListRow(artist.title, groupSubtitle(artist), artist.artworkUri, onClick = {
                            remember()
                            onOpenGroup(artist)
                        })
                    }
                }
                val progress = lyrics
                if (progress == null) {
                    item(key = "paroles") {
                        TextButton(onClick = { lyricsQuery = query }, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(stringResource(R.string.search_in_lyrics))
                        }
                    }
                } else {
                    item(key = "paroles") {
                        SectionHeader(
                            if (progress.done < progress.total) {
                                stringResource(R.string.search_lyrics_progress, progress.done, progress.total)
                            } else {
                                stringResource(R.string.search_section_lyrics, progress.found.size)
                            },
                        )
                    }
                    itemsIndexed(progress.found, key = { _, track -> "p${track.id}" }) { index, track ->
                        TrackRow(track, track.id.toString() == currentId, actions) {
                            keyboard?.hide()
                            remember()
                            onPlay(progress.found, index)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSearchList(recent: List<String>, onChoose: (String) -> Unit, onClear: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "titre") { SectionHeader(stringResource(R.string.search_recent)) }
        items(recent, key = { it }) { past ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onChoose(past) }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(past) }
        }
        item(key = "effacer") {
            TextButton(onClick = onClear, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.search_recent_clear))
            }
        }
    }
}

/** Au-dessus d'une liste : les morceaux dont le fichier a disparu, et de quoi les retirer. */
@Composable
internal fun WithMissingBanner(missing: Int, onRemove: () -> Unit, content: @Composable () -> Unit) {
    if (missing == 0) {
        content()
        return
    }
    Column(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.library_missing_banner, missing, missing),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                TextButton(onClick = onRemove) { Text(stringResource(R.string.common_remove)) }
            }
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun PlaylistsTab(
    data: AppData,
    existingIds: Set<Long>,
    onOpenFavorites: () -> Unit,
    smartSize: Int,
    onOpenSmart: (SmartList) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    ruleCounts: Map<String, Int>,
    onOpenRuleList: (RuleList) -> Unit,
    onCreateRuleList: () -> Unit,
    onOpenTrash: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionHeader(stringResource(R.string.playlists_section_smart)) }
        item {
            ListRow(
                title = stringResource(R.string.main_title_favorites),
                subtitle = countLabel(data.favorites, existingIds),
                artworkUri = null,
                icon = Icons.Rounded.Favorite,
                onClick = onOpenFavorites,
            )
        }
        items(SmartList.entries, key = { "smart:${it.name}" }) { kind ->
            ListRow(
                title = smartTitle(kind, smartSize),
                subtitle = smartSubtitle(kind, smartSize),
                artworkUri = null,
                icon = smartIcon(kind),
                onClick = { onOpenSmart(kind) },
            )
        }
        item { SectionHeader(stringResource(R.string.playlists_section_mine)) }
        item {
            ListRow(
                title = stringResource(R.string.playlist_new),
                subtitle = stringResource(R.string.playlists_new_subtitle),
                artworkUri = null,
                icon = Icons.Rounded.Add,
                onClick = onCreatePlaylist,
            )
        }
        item {
            ListRow(
                title = stringResource(R.string.playlists_import_m3u),
                subtitle = stringResource(R.string.playlists_import_m3u_subtitle),
                artworkUri = null,
                icon = Icons.Rounded.FileOpen,
                onClick = onImportPlaylist,
            )
        }
        items(data.playlists, key = { it.id }) { playlist ->
            ListRow(
                title = playlist.name,
                subtitle = countLabel(playlist.trackIds, existingIds),
                artworkUri = null,
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                onClick = { onOpenPlaylist(playlist) },
            )
        }
        if (data.trashedPlaylists.isNotEmpty()) {
            item(key = "trash") {
                val count = data.trashedPlaylists.size
                ListRow(
                    title = stringResource(R.string.playlist_trash_title),
                    subtitle = pluralStringResource(R.plurals.playlist_trash_subtitle, count, count),
                    artworkUri = null,
                    icon = Icons.Rounded.DeleteOutline,
                    onClick = onOpenTrash,
                )
            }
        }
        item { SectionHeader(stringResource(R.string.rule_section)) }
        item {
            ListRow(
                title = stringResource(R.string.rule_new),
                subtitle = stringResource(R.string.rule_new_subtitle),
                artworkUri = null,
                icon = Icons.Rounded.Add,
                onClick = onCreateRuleList,
            )
        }
        items(data.ruleLists, key = { "rule:${it.id}" }) { rule ->
            ListRow(
                title = rule.name,
                subtitle = listOf(countLabel(ruleCounts[rule.id] ?: 0), ruleSummary(rule)).joinToString(" · "),
                artworkUri = null,
                icon = Icons.Rounded.FilterList,
                onClick = { onOpenRuleList(rule) },
            )
        }
    }
}

@Composable
internal fun TrackList(
    tracks: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    emptyMessage: String = "",
    extraLabel: @Composable (Track) -> String? = { null },
    letters: List<Pair<Char, Int>>? = null,
) {
    if (tracks.isEmpty()) {
        CenteredMessage(emptyMessage)
        return
    }
    SelectableTracks(tracks)
    val listState = rememberLazyListState()
    val currentIndex = remember(tracks, currentId) { tracks.indexOfId(currentId) }
    WithJumpToCurrent(listState, currentIndex) {
        FastScrollList(listState, letters, tracks.size) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                    TrackRow(track, track.id.toString() == currentId, actions, extraLabel(track)) {
                        onPlay(tracks, index)
                    }
                }
            }
        }
    }
}

/**
 * Morceaux d'une liste : la poignée à droite de chaque ligne se fait glisser pour la déplacer. Un
 * appui long sur la ligne commence la sélection, comme ailleurs.
 */
@Composable
internal fun ReorderableTrackList(
    tracks: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onReorder: (List<Long>) -> Unit,
    emptyMessage: String,
) {
    if (tracks.isEmpty()) {
        CenteredMessage(emptyMessage)
        return
    }
    // Ordre affiché après un glissement, le temps que la liste enregistrée suive.
    var pendingOrder by remember { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(tracks) { pendingOrder = null }
    val listState = rememberLazyListState()
    val base = pendingOrder ?: tracks
    val currentBase by rememberUpdatedState(base)
    val drag = rememberDragReorder(listState, base.size)
    val shown = drag.from?.let { PlaylistEdits.move(base, it, drag.target) } ?: base
    SelectableTracks(base)
    val selection = LocalTrackSelection.current
    val selecting = selection?.active == true
    val haptics = LocalHapticFeedback.current
    val currentIndex = remember(base, currentId) { base.indexOfId(currentId) }
    WithJumpToCurrent(listState, currentIndex) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            itemsIndexed(shown, key = { _, track -> track.id }) { position, track ->
                val isDragged = drag.from?.let { from -> position == drag.target && base.getOrNull(from) == track } == true
                val currentPos by rememberUpdatedState(position)
                Box(
                    Modifier
                        .onSizeChanged { drag.rowHeight = it.height.coerceAtLeast(1) }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            // Lu au dessin, parfois après le relâchement : le glissement peut déjà être fini.
                            if (isDragged && drag.from != null) {
                                translationY = drag.translation()
                                shadowElevation = 8f
                            }
                        }
                        .background(if (isDragged) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent),
                ) {
                    val selected = selection?.isSelected(track.id) == true
                    ListRow(
                        title = track.title,
                        subtitle = listOf(track.artist, formatTime(track.durationMs)).joinToString(" · "),
                        artworkUri = if (selected) null else track.artworkUri,
                        highlighted = track.id.toString() == currentId,
                        icon = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.MusicNote,
                        selected = selected,
                        onClick = {
                            if (selection?.active == true) {
                                selection.onToggle(track.id)
                            } else {
                                onPlay(base, base.indexOf(track).coerceAtLeast(0))
                            }
                        },
                        onLongClick = selection?.let { current ->
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (current.active) current.onRange(track.id) else current.onToggle(track.id)
                            }
                        },
                        trailing = trailing@{
                            if (selecting) return@trailing
                            FavoriteButton(track.id, actions)
                            TrackMenuButton(track.id, actions)
                            val move = { from: Int, to: Int ->
                                val moved = PlaylistEdits.move(currentBase, from, to)
                                pendingOrder = moved
                                onReorder(moved.map { it.id })
                            }
                            ReorderHandle(
                                position = currentPos,
                                lastIndex = currentBase.lastIndex,
                                modifier = Modifier.pointerInput(track.id) {
                                    detectDragGestures(
                                        onDragStart = { drag.start(currentPos) },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            drag.drag(amount.y)
                                        },
                                        onDragEnd = { drag.end()?.let { (from, to) -> move(from, to) } },
                                        onDragCancel = { drag.cancel() },
                                    )
                                },
                                onMove = move,
                            )
                        },
                    )
                }
            }
        }
    }
}

/** Page d'un album ou d'un artiste : morceaux rangés par album, puis par disque. */
@Composable
internal fun GroupTrackList(group: TrackGroup, currentId: String?, actions: TrackActions, onPlay: (List<Track>, Int) -> Unit) {
    val rows = remember(group) { group.rows() }
    SelectableTracks(group.tracks)
    val listState = rememberLazyListState()
    val currentIndex = remember(rows, currentId) {
        rows.indexOfFirst { it is GroupRow.Song && it.track.id.toString() == currentId }
    }
    WithJumpToCurrent(listState, currentIndex) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is GroupRow.AlbumHeader -> AlbumHeaderRow(row)
                    is GroupRow.DiscHeader -> Text(
                        stringResource(R.string.library_disc, row.disc),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    )
                    is GroupRow.Song -> TrackRow(row.track, row.track.id.toString() == currentId, actions) {
                        onPlay(group.tracks, row.index)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AlbumHeaderRow(header: GroupRow.AlbumHeader) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(header.artworkUri, Modifier.size(64.dp), iconSize = 28.dp, icon = Icons.Rounded.Album)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                header.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    header.year?.toString(),
                    countLabel(header.trackCount),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun GroupList(
    groups: List<TrackGroup>,
    onOpen: (TrackGroup) -> Unit,
    letters: List<Pair<Char, Int>>? = null,
    subtitle: @Composable (TrackGroup) -> String = { it.subtitle },
) {
    val listState = rememberLazyListState()
    FastScrollList(listState, letters, groups.size) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(groups, key = { it.key }) { group ->
                ListRow(
                    title = group.title,
                    subtitle = subtitle(group),
                    artworkUri = group.artworkUri,
                    onClick = { onOpen(group) },
                )
            }
        }
    }
}

/** Onglets de la bibliothèque, dans l'ordre de leur index (voir aussi l'onglet au démarrage). */

// Positions des genres et des décennies dans LIBRARY_TABS : calculés quand on les ouvre.
internal const val GENRES_TAB = 5
internal const val DECADES_TAB = 6

internal val LIBRARY_TABS = listOf(
    R.string.library_tab_tracks,
    R.string.library_tab_albums,
    R.string.library_tab_artists,
    R.string.library_tab_playlists,
    R.string.library_tab_folders,
    R.string.library_tab_genres,
    R.string.library_tab_decades,
)

/** Albums en grille de pochettes, autant de colonnes que la largeur en permet. */
@Composable
internal fun AlbumGrid(albums: List<TrackGroup>, onOpen: (TrackGroup) -> Unit, subtitle: @Composable (TrackGroup) -> String) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(albums, key = { it.key }) { album ->
            Column(Modifier.clickable { onOpen(album) }) {
                Artwork(
                    album.artworkUri,
                    Modifier.fillMaxWidth().aspectRatio(1f),
                    iconSize = 48.dp,
                    icon = Icons.Rounded.Album,
                )
                Spacer(Modifier.height(6.dp))
                Text(album.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(
                    subtitle(album),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
