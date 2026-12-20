// Écran principal : état partagé, navigation entre les écrans, dialogues ouverts depuis plusieurs écrans.
@file:OptIn(ExperimentalMaterial3Api::class)

package fr.devsecopsforce.ongaku.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AlbumSort
import fr.devsecopsforce.ongaku.data.AppData
import fr.devsecopsforce.ongaku.data.AppDataStore
import fr.devsecopsforce.ongaku.data.AutoBackupRules
import fr.devsecopsforce.ongaku.data.AutoBackupSettings
import fr.devsecopsforce.ongaku.data.FolderTree
import fr.devsecopsforce.ongaku.data.LibraryIdentity
import fr.devsecopsforce.ongaku.data.LibrarySortStore
import fr.devsecopsforce.ongaku.data.ListOptions
import fr.devsecopsforce.ongaku.data.PlayCounts
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.Playlist
import fr.devsecopsforce.ongaku.data.PlaylistEdits
import fr.devsecopsforce.ongaku.data.RuleList
import fr.devsecopsforce.ongaku.data.SelectionRules
import fr.devsecopsforce.ongaku.data.SmartList
import fr.devsecopsforce.ongaku.data.SmartLists
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackGroup
import fr.devsecopsforce.ongaku.data.TrackSort
import fr.devsecopsforce.ongaku.data.artistKey
import fr.devsecopsforce.ongaku.data.isAlbum
import fr.devsecopsforce.ongaku.data.missingTrackBackgrounds
import fr.devsecopsforce.ongaku.data.search
import kotlinx.coroutines.launch
import java.io.File

internal val audioPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

/** Actions du menu d'un morceau, partagées par les listes et l'écran de lecture. */
internal data class TrackActions(
    val data: AppData,
    val toggleFavorite: (Long) -> Unit,
    val addToPlaylist: (Long) -> Unit,
    val pickBackground: (Long) -> Unit,
    val removeBackground: (Long) -> Unit,
    val playNext: (Long) -> Unit,
    val addToQueue: (Long) -> Unit,
    val removeFromPlaylist: ((Long) -> Unit)? = null,
    /** « Lancer un mix » à partir du morceau ; null par-dessus le verrouillage. */
    val startMix: ((Long) -> Unit)? = null,
    /** Mettre le fichier à la corbeille d'Android ; null où ce n'est pas proposé (verrouillage, Android 10 et avant). */
    val trashFile: ((Long) -> Unit)? = null,
    /** Ouvrir « Modifier les informations » ; null par-dessus le verrouillage. */
    val editTags: ((Long) -> Unit)? = null,
    /** Ouvrir la page de l'album ou de l'artiste du morceau ; null par-dessus le verrouillage. */
    val goToAlbum: ((Long) -> Unit)? = null,
    val goToArtist: ((Long) -> Unit)? = null,
    /** Informations du fichier (format, débit, taille, chemin, écoutes…) ; null par-dessus le verrouillage. */
    val showInfo: ((Long) -> Unit)? = null,
    /** Envoyer le fichier à une autre application (sélecteur de partage d'Android) ; null par-dessus le verrouillage. */
    val shareFile: ((Long) -> Unit)? = null,
    /** Noter le morceau ; null par-dessus le verrouillage. */
    val rate: ((Long) -> Unit)? = null,
) {
    companion object {
        /** Écran du verrouillage : seul le favori agit, les autres actions n'y sont pas proposées. */
        fun favoriteOnly(data: AppData, toggleFavorite: (Long) -> Unit) = TrackActions(
            data = data,
            toggleFavorite = toggleFavorite,
            addToPlaylist = {},
            pickBackground = {},
            removeBackground = {},
            playNext = {},
            addToQueue = {},
        )
    }
}

/** Racine des dossiers tant que les listes se calculent. */
private val EMPTY_FOLDER = FolderTree.View("", emptyList(), emptyList())

@Composable
fun OngakuApp(libraryViewModel: LibraryViewModel, playerViewModel: PlayerViewModel, appData: AppDataRepository) {
    val context = LocalContext.current
    // Textes lus hors composition (messages des clics) : suivent la configuration en cours.
    val resources = LocalResources.current
    val access = rememberPermissionAccess(audioPermission)
    val granted = access.granted
    // Demandée d'elle-même une seule fois ; ensuite, par le bouton.
    var autoRequested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(granted) {
        if (granted) {
            libraryViewModel.load()
        } else if (!autoRequested) {
            autoRequested = true
            access.request()
        }
    }

    if (!granted) {
        if (access.blocked) {
            CenteredMessage(stringResource(R.string.main_permission_blocked)) {
                Button(onClick = access.request) { Text(stringResource(R.string.main_permission_settings)) }
            }
        } else {
            CenteredMessage(stringResource(R.string.main_permission_needed)) {
                Button(onClick = access.request) { Text(stringResource(R.string.main_permission_allow)) }
            }
        }
        return
    }

    val library by libraryViewModel.state.collectAsStateWithLifecycle()
    val player by playerViewModel.state.collectAsStateWithLifecycle()
    val data by appData.state.collectAsStateWithLifecycle()
    val settings = remember { PlaybackSettings(context) }
    ArtworkAccentEffect(player.current?.mediaMetadata?.artworkUri)

    // Sauvegardés : une rotation ou un changement de thème recrée l'activité.
    var detail by rememberSaveable(stateSaver = DetailSaver) { mutableStateOf<Detail?>(null) }
    // Gardé ici : les onglets quittent la composition quand une liste ou un album est ouvert.
    val startTab = LocalAppearance.current.startTab
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    // Morceaux à ajouter à une liste : un seul, un album, un artiste, la file…
    var adding by libraryViewModel::addingTracks
    var creatingPlaylist by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var trashOpen by rememberSaveable { mutableStateOf(false) }
    // Bandeau « Annuler » après la suppression d'une liste : elle part dans la corbeille des listes.
    val snackbars = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val appResources = LocalResources.current
    val trashPlaylist = { playlist: Playlist ->
        appData.deletePlaylist(playlist.id)
        detail = null
        snackbarScope.launch {
            snackbars.currentSnackbarData?.dismiss()
            val result = snackbars.showSnackbar(
                message = appResources.getString(R.string.playlist_trashed, playlist.name),
                actionLabel = appResources.getString(R.string.playlist_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) appData.restorePlaylist(playlist.id)
        }
        Unit
    }
    // Sauvegarde automatique qui échoue plusieurs fois de suite : prévenu une fois par ouverture,
    // avec un accès direct au réglage (sinon l'échec ne se voit que dans les réglages).
    var backupWarned by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (backupWarned) return@LaunchedEffect
        backupWarned = true
        val backup = AutoBackupSettings(context)
        val failures = backup.failures
        val active = backup.enabled && backup.folderUri != null
        val warning = when {
            AutoBackupRules.shouldWarn(active, failures) ->
                appResources.getQuantityString(R.plurals.auto_backup_warning, failures, failures)
            active && backup.held -> appResources.getString(R.string.auto_backup_held_warning)
            else -> null
        }
        if (warning != null) {
            val result = snackbars.showSnackbar(
                message = warning,
                actionLabel = appResources.getString(R.string.main_title_settings),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) detail = Detail.Settings
        }
    }
    // Morceaux sélectionnés par appui long, dans l'ordre des choix ; vide hors du mode sélection.
    var selected by libraryViewModel::selectedTracks
    val selection = selected
    // Changer d'écran ou d'onglet ferme la sélection ; une rotation, qui garde l'écran, la garde.
    val screenKey = "${detail?.let(DetailCodec::encode)}|$tab"
    var selectionScreen by rememberSaveable { mutableStateOf(screenKey) }
    LaunchedEffect(screenKey) {
        if (selectionScreen != screenKey) {
            selectionScreen = screenKey
            selected = emptyList()
        }
    }
    // Liste par règle en cours de modification : "" pour une nouvelle.
    var editingRuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingRuleId by rememberSaveable { mutableStateOf<String?>(null) }

    // Conservée en texte : le sélecteur d'images peut provoquer la recréation de l'activité.
    var pendingTarget by rememberSaveable { mutableStateOf<String?>(null) }
    // Listes M3U : export de la liste ouverte, import en nouvelle liste avec son compte rendu.
    var exportingId by rememberSaveable { mutableStateOf<String?>(null) }
    val m3uExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(M3U_MIME)) { uri ->
        val id = exportingId
        exportingId = null
        if (uri != null && id != null) appData.exportM3u(uri, id, library.allTracks)
    }
    var m3uReport by libraryViewModel::m3uReport
    // Corbeille : Android demande lui-même la confirmation ; rien n'est touché sans elle.
    var trashing by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var editingTags by rememberSaveable { mutableStateOf<Long?>(null) }
    // Morceau dont les informations du fichier sont affichées.
    var infoTrack by rememberSaveable { mutableStateOf<Long?>(null) }
    var ratingTrack by rememberSaveable { mutableStateOf<Long?>(null) }
    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val ids = trashing?.toSet().orEmpty()
        trashing = null
        if (result.resultCode == Activity.RESULT_OK && ids.isNotEmpty()) {
            playerViewModel.removeTracks(ids)
            appData.forgetTracks(ids) { libraryViewModel.refresh() }
            Toast.makeText(context, resources.getQuantityString(R.plurals.trash_done, ids.size, ids.size), Toast.LENGTH_LONG).show()
        } else {
            LibraryIdentity.unignore(ids)
        }
    }
    val m3uImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) appData.importM3u(uri, library.allTracks) { m3uReport = it }
    }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        val target = decodeTarget(pendingTarget)
        if (uri != null && target != null) appData.setBackground(target, uri)
        pendingTarget = null
    }
    val pickImage: (String) -> Unit = { target ->
        pendingTarget = target
        imagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    val tracksById = remember(library.tracks) { library.tracks.associateBy { it.id } }
    // Tous les morceaux du téléphone : un morceau masqué par le filtre n'est pas introuvable.
    val existingIds = remember(library.allTracks) { library.allTracks.mapTo(HashSet()) { it.id } }
    val allTracksById = remember(library.allTracks) { library.allTracks.associateBy { it.id } }
    val trashTracks: ((List<Long>) -> Unit)? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        { ids ->
            val tracks = ids.distinct().mapNotNull(allTracksById::get)
            if (tracks.size > SelectionRules.MAX_TRASH_AT_ONCE) {
                val message = resources.getString(R.string.trash_too_many, SelectionRules.MAX_TRASH_AT_ONCE)
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } else if (tracks.isNotEmpty()) {
                val chosen = tracks.mapTo(HashSet()) { it.id }
                LibraryIdentity.ignore(chosen)
                trashing = chosen.toLongArray()
                val request = MediaStore.createTrashRequest(context.contentResolver, tracks.map { it.uri }, true)
                trashLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }
        }
    } else {
        null
    }
    val enqueue: (List<Track>, Boolean) -> Unit = { tracks, next ->
        if (next) playerViewModel.playNext(tracks) else playerViewModel.addToQueue(tracks)
        val what = tracks.singleOrNull()?.title ?: resources.getString(R.string.queue_n_tracks, tracks.size)
        val message = resources.getString(if (next) R.string.queue_toast_play_next else R.string.queue_toast_added, what)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    val identityReport by LibraryIdentity.pendingReport.collectAsStateWithLifecycle()
    val dataNotice by AppDataStore.pendingNotice.collectAsStateWithLifecycle()
    val playCounts = remember { PlayCounts(context) }
    var counts by remember { mutableStateOf(playCounts.all()) }
    var lastPlayed by remember { mutableStateOf(playCounts.lastPlayed()) }
    DisposableEffect(playCounts) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (changed === playCounts.prefs) {
                counts = playCounts.updated(counts, key)
            } else {
                lastPlayed = playCounts.updatedLastPlayed(lastPlayed, key)
            }
        }
        playCounts.prefs.registerOnSharedPreferenceChangeListener(listener)
        playCounts.lastPlayedPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            playCounts.prefs.unregisterOnSharedPreferenceChangeListener(listener)
            playCounts.lastPlayedPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    var smartSize by remember { mutableIntStateOf(settings.smartListSize) }
    val sortStore = remember { LibrarySortStore(context) }
    var trackSort by remember { mutableStateOf(sortStore.trackSort) }
    var albumSort by remember { mutableStateOf(sortStore.albumSort) }
    var mergeFeaturing by remember { mutableStateOf(settings.mergeFeaturing) }
    // Genres et décennies : demandés à la première visite, puis tenus à jour.
    var collections by rememberSaveable { mutableStateOf(false) }
    val groupKey = (detail as? Detail.Group)?.key
    val needsCollections = tab == GENRES_TAB || tab == DECADES_TAB || editingRuleId != null ||
        groupKey?.startsWith("genre:") == true || groupKey?.startsWith("decade:") == true
    LaunchedEffect(needsCollections) { if (needsCollections) collections = true }
    val albumImages = remember(data.albumBackgrounds) {
        data.albumBackgrounds.mapNotNull { (key, name) -> appData.backgroundFile(name)?.let { key to Uri.fromFile(it) } }.toMap()
    }
    // Les écoutes changent souvent : elles ne relancent le tri que s'il porte sur elles.
    val options = ListOptions(
        trackSort = trackSort,
        albumSort = albumSort,
        mergeFeaturing = mergeFeaturing,
        albumImages = albumImages,
        plays = if (trackSort == TrackSort.PLAYS) counts else emptyMap(),
        collections = collections,
    )
    LaunchedEffect(options) { libraryViewModel.setListOptions(options) }
    // Calculées hors du fil principal (voir LibraryLists).
    val lists by libraryViewModel.lists.collectAsStateWithLifecycle()
    val sortedTracks = lists?.sortedTracks.orEmpty()
    val albums = lists?.albums.orEmpty()
    val sortedAlbums = lists?.sortedAlbums.orEmpty()
    // Pour l'image de fond propre à l'album du morceau en cours.
    val albumKeys = lists?.albumKeys.orEmpty()
    val artists = lists?.artists.orEmpty()
    val genres = lists?.genres
    val decades = lists?.decades
    var albumGrid by remember { mutableStateOf(sortStore.albumGrid) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Chaque écran garde son état (position de défilement…) quand un autre le remplace.
    val screens = rememberSaveableStateHolder()
    val goBack: () -> Unit = {
        // Un écran quitté par Retour repartira du haut à sa prochaine ouverture.
        detail?.let { screens.removeState(it.stateKey()) }
        detail = when (val open = detail) {
            is Detail.Group -> open.from
            // Ouvert depuis les réglages : on y revient.
            Detail.Equalizer, Detail.Health -> Detail.Settings
            Detail.Review -> Detail.Stats
            is Detail.Folder -> FolderTree.parent(open.path)?.takeIf { it.isNotEmpty() }?.let(Detail::Folder)
            else -> null
        }
    }

    // Page d'album ou d'artiste ouverte depuis le menu d'un morceau ; l'écran de lecture se ferme,
    // le retour ramène là où on était.
    val openGroupOf: (Long, (Track) -> String?) -> Unit = { id, keyOf ->
        val key = tracksById[id]?.let(keyOf)
        if (key == null) {
            // Morceau masqué par le filtre de la bibliothèque : ni son album ni son artiste n'y sont.
            Toast.makeText(context, resources.getString(R.string.menu_group_hidden), Toast.LENGTH_SHORT).show()
        } else {
            playerOpen = false
            val current = detail
            if (!(current is Detail.Group && current.key == key)) detail = Detail.Group(key, from = current)
        }
    }
    val shareTrack: (Long) -> Unit = { id ->
        allTracksById[id]?.let { track ->
            // Le fichier lui-même, prêté en lecture à l'application choisie ; Ongaku n'envoie rien.
            // Le ClipData prête aussi le fichier au sélecteur d'Android, qui affiche alors son nom.
            val send = Intent(Intent.ACTION_SEND)
                .setType(context.contentResolver.getType(track.uri) ?: "audio/*")
                .putExtra(Intent.EXTRA_STREAM, track.uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newUri(context.contentResolver, track.title, track.uri)
            runCatching {
                context.startActivity(Intent.createChooser(send, resources.getString(R.string.share_chooser, track.title)))
            }.onFailure {
                Toast.makeText(context, resources.getString(R.string.share_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Mémorisé : un objet neuf à chaque recomposition empêcherait Compose de sauter les lignes visibles.
    val actions = remember(data, allTracksById, tracksById, albumKeys, mergeFeaturing) {
        TrackActions(
            data = data,
            toggleFavorite = appData::toggleFavorite,
            addToPlaylist = { adding = listOf(it) },
            pickBackground = { pickImage("track:$it") },
            removeBackground = { appData.removeBackground(BackgroundTarget.Track(it)) },
            playNext = { id -> allTracksById[id]?.let { enqueue(listOf(it), true) } },
            addToQueue = { id -> allTracksById[id]?.let { enqueue(listOf(it), false) } },
            trashFile = trashTracks?.let { trash -> { id: Long -> trash(listOf(id)) } },
            startMix = playerViewModel::startMix,
            editTags = { editingTags = it },
            goToAlbum = { id -> openGroupOf(id) { albumKeys[it.id] } },
            goToArtist = { id -> openGroupOf(id) { it.artistKey(mergeFeaturing) } },
            showInfo = { infoTrack = it },
            shareFile = shareTrack,
            rate = { ratingTrack = it },
        )
    }

    val currentDetail = detail
    if (libraryViewModel.coverQueue.isNotEmpty()) {
        CoverSearchDialog(
            queue = libraryViewModel.coverQueue,
            onKeep = { album, image -> appData.saveAlbumCover(album.tracks.map { it.id }, image) },
            onNext = { libraryViewModel.coverQueue = libraryViewModel.coverQueue.drop(1) },
            onStop = { libraryViewModel.coverQueue = emptyList() },
        )
    }
    val currentPlaylist = (currentDetail as? Detail.PlaylistDetail)
        ?.let { open -> data.playlists.firstOrNull { it.id == open.id } }
    // Dossiers : la racine pour l'onglet, le dossier ouvert et tous ses morceaux pour la lecture.
    val folderRoot = lists?.folderRoot ?: EMPTY_FOLDER
    val folderPath = (currentDetail as? Detail.Folder)?.path
    val folderView = remember(folderPath, library.tracks) { folderPath?.let { FolderTree.view(library.tracks, it) } }
    val folderTracks = remember(folderPath, library.tracks) {
        folderPath?.let { FolderTree.tracksUnder(library.tracks, it) }.orEmpty()
    }
    // Liste automatique ouverte : recalculée quand les écoutes, les favoris ou la taille changent.
    val smartKind = (currentDetail as? Detail.Smart)?.kind
    val smartTracks = remember(smartKind, library.tracks, counts, lastPlayed, data.favorites, smartSize) {
        smartKind?.let {
            SmartLists.build(it, library.tracks, counts, lastPlayed, data.favorites, System.currentTimeMillis(), smartSize)
        }.orEmpty()
    }
    val neverPlayedCount = remember(smartKind, library.tracks, counts) {
        if (smartKind == SmartList.NEVER_PLAYED) SmartLists.neverPlayedCount(library.tracks, counts) else 0
    }
    val renamingPlaylist = renamingId?.let { id -> data.playlists.firstOrNull { it.id == id } }
    val currentRule = (currentDetail as? Detail.RuleListDetail)?.let { open -> data.ruleLists.firstOrNull { it.id == open.id } }
    val ruleTracks = remember(currentRule, library.tracks, data.ratings) {
        currentRule?.tracks(library.tracks, data.ratings).orEmpty()
    }
    val ruleCounts = remember(data.ruleLists, library.tracks, data.ratings) {
        data.ruleLists.associate { rule -> rule.id to library.tracks.count { rule.matches(it, data.ratings) } }
    }
    // Retrouvé dans la bibliothèque actuelle : la page suit un morceau ajouté ou retiré.
    val openGroup = remember(groupKey, albums, artists, genres, decades) {
        groupKey?.let { findGroup(it, albums, artists, genres.orEmpty(), decades.orEmpty()) }
    }
    // Faux tant que les listes qui devraient contenir ce groupe ne sont pas calculées.
    val groupListed = lists != null && (!needsCollections || genres != null)
    LaunchedEffect(groupKey, openGroup, groupListed) {
        // Album ou artiste disparu (morceaux supprimés, filtre) : retour à l'écran précédent.
        if (groupListed && groupKey != null && openGroup == null) {
            detail = (detail as? Detail.Group)?.from
        }
    }
    val favoriteTracks = remember(library.tracks, data.favorites) {
        library.tracks.filter { it.id in data.favorites }
    }
    val playlistTracks = remember(currentPlaylist, tracksById) {
        currentPlaylist?.trackIds.orEmpty().mapNotNull(tracksById::get)
    }
    // Tri d'une page d'artiste, de genre, de décennie, de liste ou des favoris : pour l'affichage et la
    // lecture seulement, l'ordre enregistré d'une liste ne change pas. Oublié en quittant la page.
    val pageKey = currentDetail?.let(DetailCodec::encode).toString()
    var pageSort by rememberSaveable(pageKey) { mutableStateOf<TrackSort?>(null) }
    val sortableGroup = openGroup?.takeIf { it.isArtist || it.isCollection }
    val pageTracks = sortedPage(
        when (currentDetail) {
            is Detail.Group -> openGroup?.tracks.orEmpty()
            Detail.Favorites -> favoriteTracks
            is Detail.PlaylistDetail -> playlistTracks
            else -> emptyList()
        },
        pageSort,
        counts,
    )
    val detailTitle = when (currentDetail) {
        is Detail.Group -> openGroup?.title.orEmpty()
        Detail.Search -> stringResource(R.string.main_title_search)
        Detail.Favorites -> stringResource(R.string.main_title_favorites)
        is Detail.Smart -> smartTitle(currentDetail.kind, smartSize)
        is Detail.PlaylistDetail -> currentPlaylist?.name.orEmpty()
        is Detail.RuleListDetail -> currentRule?.name.orEmpty()
        Detail.Settings -> stringResource(R.string.main_title_settings)
        Detail.Stats -> stringResource(R.string.main_title_stats)
        Detail.Appearance -> stringResource(R.string.main_title_appearance)
        Detail.Equalizer -> stringResource(R.string.eq_title)
        Detail.Health -> stringResource(R.string.health_title)
        Detail.Review -> stringResource(R.string.review_title)
        is Detail.Folder -> FolderTree.name(currentDetail.path)
        null -> stringResource(R.string.app_name)
    }

    // Paysage et grand écran : la bibliothèque à gauche, le lecteur toujours visible à droite.
    val windowSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val widthDp = with(density) { windowSize.width.toDp().value.toInt() }
    val heightDp = with(density) { windowSize.height.toDp().value.toInt() }
    val twoPane = PaneLayout.twoPane(widthDp, heightDp)

    // Sélection par appui long, proposée à toutes les listes de morceaux de cet écran. Mémorisée : un
    // objet neuf à chaque recomposition ferait redessiner toutes les lignes visibles.
    val shownTracks = remember { ShownTracks() }
    val trackSelection = remember(selection) {
        TrackSelection(
            selected = selection,
            shown = shownTracks,
            onToggle = { id -> selected = SelectionRules.toggle(selection, id) },
            onRange = { id -> selected = SelectionRules.range(selection, shownTracks.ids(), id) },
        )
    }
    CompositionLocalProvider(
        LocalTrackSelection provides trackSelection,
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            BackgroundImage(appData.backgroundFile(data.appBackground))

            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        topBar = {
                            if (selection.isNotEmpty()) {
                                val selectedTracks = remember(selection, allTracksById) {
                                    SelectionRules.tracks(selection, allTracksById)
                                }
                                val clear = { selected = emptyList() }
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                                    title = { Text(pluralStringResource(R.plurals.selection_count, selection.size, selection.size)) },
                                    navigationIcon = {
                                        IconButton(onClick = clear) {
                                            Icon(Icons.Rounded.Close, stringResource(R.string.selection_close))
                                        }
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { selected = SelectionRules.selectAll(selection, shownTracks.ids()) },
                                        ) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.selection_all)) }
                                        IconButton(
                                            onClick = {
                                                if (selectedTracks.isNotEmpty()) playerViewModel.play(selectedTracks, 0)
                                                clear()
                                            },
                                        ) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.selection_play)) }
                                        val allFavorites = SelectionRules.allFavorites(data.favorites, selection)
                                        IconButton(
                                            onClick = {
                                                appData.toggleFavorites(selection)
                                                clear()
                                            },
                                        ) {
                                            Icon(
                                                if (allFavorites) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                stringResource(
                                                    if (allFavorites) {
                                                        R.string.selection_favorite_remove
                                                    } else {
                                                        R.string.selection_favorite_add
                                                    },
                                                ),
                                            )
                                        }
                                        QueueMenuButton(
                                            onPlayNext = {
                                                enqueue(selectedTracks, true)
                                                clear()
                                            },
                                            onAddToQueue = {
                                                enqueue(selectedTracks, false)
                                                clear()
                                            },
                                            onAddToPlaylist = {
                                                adding = selectedTracks.map { it.id }
                                                clear()
                                            },
                                            onTrash = trashTracks?.let { trash ->
                                                {
                                                    trash(selectedTracks.map { it.id })
                                                    clear()
                                                }
                                            },
                                            onRemoveFromPlaylist = currentPlaylist?.let { playlist ->
                                                {
                                                    appData.removeAllFromPlaylist(playlist.id, selection.toHashSet())
                                                    clear()
                                                }
                                            },
                                        )
                                    },
                                )
                            } else {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = Color.Transparent,
                                    ),
                                    title = { Text(detailTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    navigationIcon = {
                                        if (currentDetail != null) {
                                            IconButton(onClick = goBack) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back))
                                            }
                                        }
                                    },
                                    actions = {
                                        // Album, artiste, favoris ou liste ouverts : tout ajouter à la file.
                                        val detailTracks = when (currentDetail) {
                                            is Detail.Group -> pageTracks
                                            Detail.Favorites -> pageTracks
                                            is Detail.Smart -> smartTracks
                                            is Detail.Folder -> folderTracks
                                            is Detail.PlaylistDetail -> pageTracks
                                            is Detail.RuleListDetail -> ruleTracks
                                            else -> emptyList()
                                        }
                                        if (detailTracks.isNotEmpty()) {
                                            val album = openGroup?.takeIf { currentDetail is Detail.Group && it.isAlbum }
                                            QueueMenuButton(
                                                onPlayNext = { enqueue(detailTracks, true) },
                                                onAddToQueue = { enqueue(detailTracks, false) },
                                                onAddToPlaylist = { adding = detailTracks.map { it.id } },
                                                onPickBackground = album?.let { { pickImage(albumTarget(it.key)) } },
                                                onRemoveBackground = album?.takeIf { it.key in data.albumBackgrounds }?.let {
                                                    { appData.removeBackground(BackgroundTarget.Album(it.key)) }
                                                },
                                                onFindCover = album?.takeIf { settings.onlineCovers && !it.tracks.first().albumMissing }
                                                    ?.let { { libraryViewModel.coverQueue = listOf(it) } },
                                            )
                                        }
                                        if (currentPlaylist != null) {
                                            IconButton(onClick = { renamingId = currentPlaylist.id }) {
                                                Icon(Icons.Rounded.Edit, stringResource(R.string.main_rename_playlist))
                                            }
                                            IconButton(
                                                onClick = {
                                                    exportingId = currentPlaylist.id
                                                    m3uExporter.launch("${currentPlaylist.name}.m3u8")
                                                },
                                            ) {
                                                Icon(Icons.Rounded.SaveAlt, stringResource(R.string.playlist_export_m3u))
                                            }
                                            IconButton(onClick = { trashPlaylist(currentPlaylist) }) {
                                                Icon(Icons.Rounded.Delete, stringResource(R.string.main_delete_playlist))
                                            }
                                        } else if (currentRule != null) {
                                            IconButton(onClick = { editingRuleId = currentRule.id }) {
                                                Icon(Icons.Rounded.Edit, stringResource(R.string.rule_edit))
                                            }
                                            IconButton(onClick = { deletingRuleId = currentRule.id }) {
                                                Icon(Icons.Rounded.Delete, stringResource(R.string.rule_delete))
                                            }
                                        } else if (currentDetail == null) {
                                            IconButton(onClick = { detail = Detail.Search }) {
                                                Icon(Icons.Rounded.Search, stringResource(R.string.main_title_search))
                                            }
                                            IconButton(onClick = { detail = Detail.Appearance }) {
                                                Icon(Icons.Rounded.Palette, stringResource(R.string.main_title_appearance))
                                            }
                                            IconButton(onClick = { detail = Detail.Stats }) {
                                                Icon(Icons.Rounded.Info, stringResource(R.string.main_title_stats))
                                            }
                                            IconButton(onClick = { detail = Detail.Settings }) {
                                                Icon(Icons.Rounded.Settings, stringResource(R.string.main_title_settings))
                                            }
                                        }
                                    },
                                )
                            }
                        },
                        snackbarHost = { SnackbarHost(snackbars) },
                        bottomBar = {
                            // En deux colonnes, le lecteur est déjà affiché à droite.
                            if (player.current != null && !twoPane) {
                                MiniPlayer(
                                    player = player,
                                    onOpen = { playerOpen = true },
                                    onPlayPause = playerViewModel::togglePlayPause,
                                    onNext = playerViewModel::next,
                                    onPrevious = playerViewModel::previous,
                                )
                            }
                        },
                    ) { padding ->
                        Box(Modifier.padding(padding).fillMaxSize()) {
                            val currentId = player.current?.mediaId
                            screens.SaveableStateProvider(currentDetail?.stateKey() ?: "home") {
                                when {
                                    library.error != null -> CenteredMessage(library.error.orEmpty()) {
                                        Button(onClick = libraryViewModel::refresh) { Text(stringResource(R.string.main_retry)) }
                                    }
                                    !library.loaded || lists == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                    // Les réglages restent accessibles, sinon un filtre trop strict serait sans retour.
                                    library.tracks.isEmpty() && currentDetail != Detail.Settings &&
                                        currentDetail != Detail.Appearance && currentDetail != Detail.Stats &&
                                        currentDetail != Detail.Review &&
                                        currentDetail != Detail.Equalizer -> CenteredMessage(
                                        stringResource(
                                            if (library.allTracks.isEmpty()) R.string.main_no_music else R.string.main_all_filtered,
                                        ),
                                    ) {
                                        Button(onClick = libraryViewModel::refresh) { Text(stringResource(R.string.main_search_again)) }
                                    }
                                    // Le temps de retrouver le groupe ou de revenir en arrière : rien à afficher.
                                    currentDetail is Detail.Group -> if (openGroup != null) {
                                        Column(Modifier.fillMaxSize()) {
                                            if (sortableGroup != null) PageSortSelector(pageSort) { pageSort = it }
                                            // Trié : une seule suite de morceaux, sans les en-têtes d'albums.
                                            if (pageSort == null) {
                                                GroupTrackList(
                                                    group = openGroup,
                                                    currentId = currentId,
                                                    actions = actions,
                                                    onPlay = playerViewModel::play,
                                                )
                                            } else {
                                                key(pageSort) { TrackList(pageTracks, currentId, actions, playerViewModel::play) }
                                            }
                                        }
                                    }
                                    currentDetail == Detail.Search -> SearchScreen(
                                        query = searchQuery,
                                        onQueryChange = { searchQuery = it },
                                        previous = libraryViewModel.lastSearch,
                                        search = { libraryViewModel.search(it, sortedTracks, sortedAlbums, artists) },
                                        library = lists ?: Unit,
                                        allTracks = sortedTracks,
                                        currentId = currentId,
                                        actions = actions,
                                        onPlay = playerViewModel::play,
                                        onOpenGroup = { detail = Detail.Group(it.key, from = Detail.Search) },
                                    )
                                    currentDetail == Detail.Favorites -> WithMissingBanner(
                                        missing = data.favorites.count { it !in existingIds },
                                        onRemove = { appData.removeMissingFavorites(existingIds) },
                                    ) {
                                        Column(Modifier.fillMaxSize()) {
                                            if (favoriteTracks.isNotEmpty()) {
                                                PlayAllButtons { shuffled -> playerViewModel.playAll(pageTracks, shuffled) }
                                                PageSortSelector(pageSort) { pageSort = it }
                                            }
                                            key(pageSort) {
                                                TrackList(
                                                    tracks = pageTracks,
                                                    currentId = currentId,
                                                    actions = actions,
                                                    onPlay = playerViewModel::play,
                                                    emptyMessage = stringResource(R.string.library_favorites_empty),
                                                )
                                            }
                                        }
                                    }
                                    currentDetail is Detail.Smart -> SmartListScreen(
                                        kind = currentDetail.kind,
                                        tracks = smartTracks,
                                        counts = counts,
                                        currentId = currentId,
                                        actions = actions,
                                        onPlay = playerViewModel::play,
                                        onPlayAll = playerViewModel::playAll,
                                        neverPlayedCount = neverPlayedCount,
                                    )
                                    currentDetail is Detail.RuleListDetail -> Column(Modifier.fillMaxSize()) {
                                        if (ruleTracks.isNotEmpty()) {
                                            PlayAllButtons { shuffled -> playerViewModel.playAll(ruleTracks, shuffled) }
                                        }
                                        TrackList(
                                            tracks = ruleTracks,
                                            currentId = currentId,
                                            actions = actions,
                                            onPlay = playerViewModel::play,
                                            emptyMessage = stringResource(R.string.rule_empty),
                                        )
                                    }
                                    currentDetail is Detail.PlaylistDetail -> WithMissingBanner(
                                        missing = currentPlaylist?.trackIds.orEmpty().count { it !in existingIds },
                                        onRemove = {
                                            appData.removeMissingFromPlaylist(currentDetail.id, existingIds)
                                        },
                                    ) {
                                        val playlistActions = remember(actions, currentDetail.id) {
                                            actions.copy(
                                                removeFromPlaylist = { trackId -> appData.removeFromPlaylist(currentDetail.id, trackId) },
                                            )
                                        }
                                        Column(Modifier.fillMaxSize()) {
                                            if (playlistTracks.size > 1) PageSortSelector(pageSort) { pageSort = it }
                                            // Trié, rien à faire glisser : l'ordre enregistré de la liste reste intact.
                                            if (pageSort == null) {
                                                ReorderableTrackList(
                                                    tracks = playlistTracks,
                                                    onReorder = { order -> appData.reorderPlaylist(currentDetail.id, order) },
                                                    currentId = currentId,
                                                    actions = playlistActions,
                                                    onPlay = playerViewModel::play,
                                                    emptyMessage = stringResource(R.string.library_playlist_empty),
                                                )
                                            } else {
                                                key(pageSort) { TrackList(pageTracks, currentId, playlistActions, playerViewModel::play) }
                                            }
                                        }
                                    }
                                    currentDetail == Detail.Settings -> SettingsScreen(
                                        settings = settings,
                                        allTracks = library.allTracks,
                                        visibleCount = library.tracks.size,
                                        mergeFeaturing = mergeFeaturing,
                                        onMergeFeaturingChange = {
                                            mergeFeaturing = it
                                            settings.mergeFeaturing = it
                                        },
                                        // Tous les morceaux : un filtre ne doit pas vider la sauvegarde des listes.
                                        onExport = { appData.exportBackup(it, library.allTracks) },
                                        onPreviewImport = { uri, onReady -> appData.previewBackup(uri, library.allTracks, onReady) },
                                        onImport = appData::importBackup,
                                        preview = libraryViewModel.importPreview,
                                        onPreviewChange = { libraryViewModel.importPreview = it },
                                        onOpenEqualizer = { detail = Detail.Equalizer },
                                        onOpenHealth = { detail = Detail.Health },
                                        onAutoBackupNow = appData::autoBackupNow,
                                        smartSize = smartSize,
                                        onSmartSizeChange = {
                                            smartSize = it
                                            settings.smartListSize = it
                                        },
                                    )
                                    currentDetail == Detail.Stats -> StatsScreen(library.tracks, settings, albums.size, artists.size) {
                                        detail =
                                            Detail.Review
                                    }
                                    currentDetail == Detail.Review -> ReviewScreen()
                                    currentDetail == Detail.Equalizer -> EqualizerScreen()
                                    currentDetail == Detail.Health -> HealthScreen(
                                        tracks = library.tracks,
                                        albums = lists?.albumGroups.orEmpty(),
                                        currentId = currentId,
                                        actions = actions,
                                        onPlay = playerViewModel::play,
                                        onOpenAlbum = { group -> detail = Detail.Group(group.key, from = Detail.Health) },
                                        onFindCovers = { albums: List<TrackGroup> -> libraryViewModel.coverQueue = albums }
                                            .takeIf { settings.onlineCovers },
                                    )
                                    currentDetail is Detail.Folder -> FolderBrowser(
                                        view = folderView ?: FolderTree.View(currentDetail.path, emptyList(), emptyList()),
                                        allTracks = folderTracks,
                                        showPlayAll = true,
                                        currentId = currentId,
                                        actions = actions,
                                        onPlay = playerViewModel::play,
                                        onPlayAll = playerViewModel::playAll,
                                        onOpenFolder = { detail = Detail.Folder(it) },
                                    )
                                    currentDetail == Detail.Appearance -> AppearanceScreen(
                                        data = data,
                                        backgroundFile = appData::backgroundFile,
                                        onPick = pickImage,
                                        onRemove = appData::removeBackground,
                                        // Tous les morceaux : un morceau masqué par le filtre n'a pas disparu.
                                        missingTrackImages = data.missingTrackBackgrounds(existingIds).size,
                                        onRemoveMissing = { appData.removeMissingBackgrounds(existingIds) },
                                    )
                                    else -> LibraryTabs(
                                        tab = tab,
                                        onTabChange = { tab = it },
                                        tracks = sortedTracks,
                                        trackLetters = lists?.trackLetters,
                                        albumLetters = lists?.albumLetters,
                                        artistLetters = lists?.artistLetters.orEmpty(),
                                        trackSort = trackSort,
                                        onTrackSortChange = {
                                            trackSort = it
                                            sortStore.trackSort = it
                                        },
                                        albums = sortedAlbums,
                                        albumSort = albumSort,
                                        onAlbumSortChange = {
                                            albumSort = it
                                            sortStore.albumSort = it
                                        },
                                        artists = artists,
                                        currentId = currentId,
                                        actions = actions,
                                        onPlay = playerViewModel::play,
                                        // « Lire » suit l'ordre affiché.
                                        onPlayAll = { shuffled -> playerViewModel.playAll(sortedTracks, shuffled) },
                                        onOpenGroup = { detail = Detail.Group(it.key) },
                                        onOpenFavorites = { detail = Detail.Favorites },
                                        smartSize = smartSize,
                                        onOpenSmart = { detail = Detail.Smart(it) },
                                        onOpenPlaylist = { detail = Detail.PlaylistDetail(it.id) },
                                        onCreatePlaylist = { creatingPlaylist = true },
                                        onImportPlaylist = { m3uImporter.launch(arrayOf("*/*")) },
                                        ruleCounts = ruleCounts,
                                        onOpenRuleList = { detail = Detail.RuleListDetail(it.id) },
                                        onCreateRuleList = { editingRuleId = "" },
                                        onOpenTrash = { trashOpen = true },
                                        existingIds = existingIds,
                                        folders = folderRoot,
                                        onOpenFolder = { detail = Detail.Folder(it) },
                                        genres = genres,
                                        decades = decades,
                                        albumGrid = albumGrid,
                                        onAlbumGridChange = {
                                            albumGrid = it
                                            sortStore.albumGrid = it
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (twoPane) {
                    VerticalDivider()
                    Box(Modifier.width(PaneLayout.playerWidthDp(widthDp).dp).fillMaxHeight()) {
                        if (player.current != null) {
                            val trackId = player.current?.mediaId?.toLongOrNull()
                            FullPlayer(
                                player = player,
                                viewModel = playerViewModel,
                                trackId = trackId,
                                actions = actions,
                                background = appData.backgroundFile(playerBackgroundName(data, trackId, trackId?.let(albumKeys::get))),
                                onClose = null,
                                onAddQueueToPlaylist = { ids -> adding = ids },
                            )
                        } else {
                            CenteredMessage(stringResource(R.string.player_nothing_playing))
                        }
                    }
                }
            }

            val playerOverlay = playerOpen && player.current != null && !twoPane
            if (detail != null && !playerOverlay) {
                BackHandler(onBack = goBack)
            }
            // Déclaré après : le retour ferme d'abord la sélection.
            if (selection.isNotEmpty() && !playerOverlay) {
                BackHandler { selected = emptyList() }
            }

            if (playerOverlay) {
                BackHandler { playerOpen = false }
                val trackId = player.current?.mediaId?.toLongOrNull()
                FullPlayer(
                    player = player,
                    viewModel = playerViewModel,
                    trackId = trackId,
                    actions = actions,
                    background = appData.backgroundFile(playerBackgroundName(data, trackId, trackId?.let(albumKeys::get))),
                    onClose = { playerOpen = false },
                    onAddQueueToPlaylist = { ids -> adding = ids },
                )
            }
        }
    }

    adding?.let { trackIds ->
        AddToPlaylistDialog(
            playlists = data.playlists,
            trackCount = trackIds.size,
            onSelect = { playlist ->
                val added = trackIds.distinct().count { it !in playlist.trackIds }
                appData.addToPlaylist(playlist.id, trackIds)
                adding = null
                val message = when {
                    added == 0 -> resources.getString(R.string.playlist_already_in, playlist.name)
                    trackIds.size > 1 -> resources.getQuantityString(
                        R.plurals.playlist_tracks_added,
                        added,
                        added,
                        playlist.name,
                    )
                    else -> null
                }
                message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            },
            onCreate = { name ->
                appData.createPlaylist(name, trackIds)
                adding = null
            },
            onDismiss = { adding = null },
        )
    }

    if (creatingPlaylist) {
        NameDialog(
            title = stringResource(R.string.playlist_new),
            initial = "",
            taken = { PlaylistEdits.isNameTaken(data.playlists, it) },
            onConfirm = {
                appData.createPlaylist(it)
                creatingPlaylist = false
            },
            onDismiss = { creatingPlaylist = false },
        )
    }

    m3uReport?.let { report -> M3uReportDialog(report) { m3uReport = null } }

    infoTrack?.let { id ->
        val track = allTracksById[id]
        if (track == null) {
            infoTrack = null
        } else {
            TrackInfoDialog(track, plays = counts[id] ?: 0, rating = data.ratings[id] ?: 0, onDismiss = { infoTrack = null })
        }
    }

    editingTags?.let { id ->
        TagEditDialog(
            trackId = id,
            edit = data.tagEdits[id],
            onSave = { edit, cover ->
                editingTags = null
                appData.saveTagEdit(id, edit, cover) { shown -> shown?.let(playerViewModel::updateMetadata) }
            },
            onDismiss = { editingTags = null },
        )
    }

    renamingPlaylist?.let { playlist ->
        NameDialog(
            title = stringResource(R.string.main_rename_playlist),
            initial = playlist.name,
            taken = { PlaylistEdits.isNameTaken(data.playlists, it, exceptId = playlist.id) },
            onConfirm = {
                appData.renamePlaylist(playlist.id, it)
                renamingId = null
            },
            onDismiss = { renamingId = null },
        )
    }

    // Fichier des listes illisible pour l'instant : rien n'est modifié, l'utilisateur peut réessayer.
    val dataUnreadable by appData.unreadable.collectAsStateWithLifecycle()
    var unreadableHidden by remember { mutableStateOf(false) }
    if (dataUnreadable && !unreadableHidden) {
        AlertDialog(
            onDismissRequest = { unreadableHidden = true },
            title = { Text(stringResource(R.string.data_unreadable_title)) },
            text = { Text(stringResource(R.string.data_unreadable_text)) },
            confirmButton = { TextButton(onClick = appData::retry) { Text(stringResource(R.string.main_retry)) } },
            dismissButton = {
                TextButton(onClick = { unreadableHidden = true }) { Text(stringResource(R.string.data_unreadable_later)) }
            },
        )
    }

    dataNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = AppDataStore::noticeShown,
            title = { Text(stringResource(R.string.data_notice_title)) },
            text = {
                val unreadable = stringResource(R.string.data_notice_unreadable)
                val outcome = stringResource(
                    if (notice.restoredFromCopy) R.string.data_notice_restored else R.string.data_notice_reset,
                )
                val setAside = notice.setAsideName?.let { stringResource(R.string.data_notice_set_aside, it) }
                Text(unreadable + outcome + setAside.orEmpty())
            },
            confirmButton = {
                TextButton(onClick = AppDataStore::noticeShown) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }

    identityReport?.let { report ->
        AlertDialog(
            onDismissRequest = LibraryIdentity::reportShown,
            title = { Text(stringResource(R.string.identity_title)) },
            text = {
                val intro = stringResource(R.string.identity_intro)
                val recovered = if (report.recovered > 0) {
                    pluralStringResource(R.plurals.identity_recovered, report.recovered, report.recovered)
                } else {
                    ""
                }
                val missing = if (report.missing > 0) {
                    pluralStringResource(R.plurals.identity_missing, report.missing, report.missing)
                } else {
                    ""
                }
                Text(intro + recovered + missing)
            },
            confirmButton = {
                TextButton(onClick = LibraryIdentity::reportShown) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }

    ratingTrack?.let { id ->
        // Morceau disparu entre-temps : rien à noter.
        val track = allTracksById[id]
        if (track == null) {
            ratingTrack = null
        } else {
            RatingDialog(
                track = track,
                rating = data.ratings[id] ?: 0,
                onRate = {
                    appData.rate(id, it)
                    ratingTrack = null
                },
                onDismiss = { ratingTrack = null },
            )
        }
    }

    editingRuleId?.let { id ->
        val genreNames = remember(genres) { genres.orEmpty().filter { it.key != "genre:" }.map { it.title } }
        val folderPaths = remember(library.tracks) { FolderTree.allPaths(library.tracks) }
        RuleListDialog(
            initial = data.ruleLists.firstOrNull { it.id == id } ?: RuleList(id = "", name = ""),
            library = library.tracks,
            ratings = data.ratings,
            genres = genreNames,
            folders = folderPaths,
            onConfirm = {
                appData.saveRuleList(it)
                editingRuleId = null
            },
            onDismiss = { editingRuleId = null },
        )
    }

    data.ruleLists.firstOrNull { it.id == deletingRuleId }?.let { rule ->
        AlertDialog(
            onDismissRequest = { deletingRuleId = null },
            title = { Text(stringResource(R.string.playlist_delete_title, rule.name)) },
            text = { Text(stringResource(R.string.rule_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        appData.deleteRuleList(rule.id)
                        deletingRuleId = null
                        detail = null
                    },
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingRuleId = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    // Nouvelle version trouvée sur GitHub (vérification quotidienne ou bouton des réglages).
    UpdateDialog()

    if (trashOpen) {
        PlaylistTrashDialog(
            trash = data.trashedPlaylists,
            existingIds = existingIds,
            onRestore = { appData.restorePlaylist(it) },
            onEmpty = { appData.emptyPlaylistTrash() },
            onDismiss = { trashOpen = false },
        )
    }
}

/**
 * Image de l'écran de lecture : celle du morceau, sinon celle de son album ([albumKey], voir
 * [fr.devsecopsforce.ongaku.data.albumKeys]), sinon celle de l'écran de lecture, sinon celle de l'application.
 */
internal fun playerBackgroundName(data: AppData, trackId: Long?, albumKey: String? = null): String? =
    trackId?.let(data.trackBackgrounds::get)
        ?: albumKey?.let(data.albumBackgrounds::get)
        ?: data.playerBackground
        ?: data.appBackground

/** Cible du sélecteur d'image pour le fond d'un album, relue par [decodeTarget]. */
internal fun albumTarget(key: String) = "$ALBUM_TARGET$key"

private const val ALBUM_TARGET = "albumbg:"

internal fun decodeTarget(value: String?): BackgroundTarget? = when {
    value == "app" -> BackgroundTarget.App
    value == "player" -> BackgroundTarget.Player
    value == "widget" -> BackgroundTarget.Widget
    value?.startsWith("track:") == true ->
        value.removePrefix("track:").toLongOrNull()?.let(BackgroundTarget::Track)
    value?.startsWith(ALBUM_TARGET) == true ->
        value.removePrefix(ALBUM_TARGET).takeIf { it.startsWith("album:") }?.let(BackgroundTarget::Album)
    else -> null
}
