package fr.devsecopsforce.ongaku.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.net.toUri
import fr.devsecopsforce.ongaku.BuildConfig
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AppData
import fr.devsecopsforce.ongaku.data.AppDataStore
import fr.devsecopsforce.ongaku.data.AppearanceStore
import fr.devsecopsforce.ongaku.data.AutoBackupRules
import fr.devsecopsforce.ongaku.data.AutoBackupSettings
import fr.devsecopsforce.ongaku.data.BackgroundImage
import fr.devsecopsforce.ongaku.data.BackupArchive
import fr.devsecopsforce.ongaku.data.BackupContent
import fr.devsecopsforce.ongaku.data.BackupSelection
import fr.devsecopsforce.ongaku.data.ImportLimits
import fr.devsecopsforce.ongaku.data.LibraryCache
import fr.devsecopsforce.ongaku.data.LibraryFilterStore
import fr.devsecopsforce.ongaku.data.LibraryIdentity
import fr.devsecopsforce.ongaku.data.ListeningHistory
import fr.devsecopsforce.ongaku.data.M3u
import fr.devsecopsforce.ongaku.data.PlayCounts
import fr.devsecopsforce.ongaku.data.Playlist
import fr.devsecopsforce.ongaku.data.PlaylistBackup
import fr.devsecopsforce.ongaku.data.PlaylistEdits
import fr.devsecopsforce.ongaku.data.Ratings
import fr.devsecopsforce.ongaku.data.RuleList
import fr.devsecopsforce.ongaku.data.SafeFile
import fr.devsecopsforce.ongaku.data.SelectionRules
import fr.devsecopsforce.ongaku.data.SettingsRules
import fr.devsecopsforce.ongaku.data.TagEdit
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackPositions
import fr.devsecopsforce.ongaku.data.UnreadableFiles
import fr.devsecopsforce.ongaku.data.backgroundNames
import fr.devsecopsforce.ongaku.data.emptyTrash
import fr.devsecopsforce.ongaku.data.longOr
import fr.devsecopsforce.ongaku.data.missingTrackBackgrounds
import fr.devsecopsforce.ongaku.data.orphanBackgroundFiles
import fr.devsecopsforce.ongaku.data.purgedTrash
import fr.devsecopsforce.ongaku.data.restorePlaylist
import fr.devsecopsforce.ongaku.data.trashPlaylist
import fr.devsecopsforce.ongaku.data.withoutTracks
import fr.devsecopsforce.ongaku.widget.WidgetDisplay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.util.UUID

/** Sauvegarde lue, pas encore importée : [source] sert à relire ses images à la validation. */
class ImportPreview(val source: Uri, val imported: PlaylistBackup.Imported)

/** Compte rendu d'un import M3U : liste créée (si [added] > 0), morceaux introuvables, adresses web ignorées. */
data class M3uImportResult(val name: String, val added: Int, val missing: List<String>, val ignored: Int)

sealed interface BackgroundTarget {
    data object App : BackgroundTarget
    data object Player : BackgroundTarget
    data class Track(val id: Long) : BackgroundTarget

    /** [key] : clé de l'album ([fr.devsecopsforce.ongaku.data.TrackGroup.key]). */
    data class Album(val key: String) : BackgroundTarget
    data object Widget : BackgroundTarget
}

/**
 * Listes, favoris et images de fond : une seule instance pour tout le processus, comme
 * [fr.devsecopsforce.ongaku.data.AppearanceStore]. L'écran principal et celui du verrouillage
 * partagent ainsi le même état : une modification faite dans l'un ne peut pas être écrasée par
 * l'état en retard de l'autre.
 *
 * Les modifications tournent dans [scope], qui vit autant que le processus : fermer un écran
 * n'interrompt pas un enregistrement en cours.
 */
class AppDataRepository private constructor(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Un seul à la fois : deux modifications rapprochées s'appliquent dans l'ordre demandé. */
    private val mutations = Dispatchers.IO.limitedParallelism(1)
    private val store = AppDataStore(app)
    private val backgroundsDir = File(app.filesDir, "backgrounds")
    private val mutex = Mutex()
    private val autoBackupMutex = Mutex()

    private val _state = MutableStateFlow(AppData())
    val state: StateFlow<AppData> = _state.asStateFlow()

    /** Correction des identifiants ([LibraryIdentity]) déjà prise en compte dans [_state]. */
    private var loadedGeneration = -1

    private val _unreadable = MutableStateFlow(false)

    /** ongaku.json ne se lit pas pour l'instant : rien n'est modifié tant que c'est le cas ([retry]). */
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    /**
     * Lit le fichier s'il ne l'est pas encore ou s'il a été corrigé depuis. Faux s'il ne se lit pas :
     * [state] n'est alors pas à jour et ne doit pas être enregistré. À appeler sous [AppDataStore.lock].
     */
    private fun reloadIfCorrected(): Boolean {
        val generation = LibraryIdentity.generation.value
        if (generation != loadedGeneration) {
            try {
                _state.value = store.load()
                loadedGeneration = generation
            } catch (e: AppDataStore.UnreadableException) {
                Log.w("OngakuData", "données illisibles pour l'instant", e)
            }
        }
        return (generation == loadedGeneration).also { _unreadable.value = !it }
    }

    private val loading = scope.launch {
        // Images orphelines : seulement d'après des données lues, sinon toutes le paraîtraient.
        if (synchronized(AppDataStore.lock) { reloadIfCorrected() }) deleteOrphanBackgrounds()
    }

    private suspend fun readable(): Boolean = mutex.withLock { synchronized(AppDataStore.lock) { reloadIfCorrected() } }

    /** « Réessayer » après une lecture en échec. */
    fun retry() {
        scope.launch {
            loading.join()
            if (readable()) {
                deleteOrphanBackgrounds()
                LibraryCache.editsChanged()
                WidgetDisplay.render(app)
            }
        }
    }

    init {
        // Listes de la corbeille de plus de trente jours : effacées au démarrage.
        scope.launch {
            loading.join()
            val now = System.currentTimeMillis()
            if (_state.value.purgedTrash(now) !== _state.value) applyChange { it.purgedTrash(now) }
        }
        // Le fichier a été corrigé par la mise à jour des identifiants : on le relit.
        scope.launch {
            LibraryIdentity.generation.collect {
                loading.join()
                mutex.withLock { synchronized(AppDataStore.lock) { reloadIfCorrected() } }
            }
        }
    }

    fun backgroundFile(name: String?): File? = name?.let { File(backgroundsDir, it) }

    /** Les données, une fois le fichier lu : pour le service de lecture, qui peut démarrer avant l'écran. */
    suspend fun loaded(): AppData {
        loading.join()
        return _state.value
    }

    private fun mutate(transform: (AppData) -> AppData) {
        scope.launch(mutations) { applyChange(transform) }
    }

    private suspend fun applyChange(transform: (AppData) -> AppData) {
        loading.join()
        mutex.withLock {
            val saved = synchronized(AppDataStore.lock) {
                // Jamais d'écriture à partir d'identifiants périmés, ni sans avoir lu le fichier.
                if (!reloadIfCorrected()) return@synchronized false
                val updated = transform(_state.value)
                _state.value = updated
                try {
                    store.save(updated)
                    true
                } catch (e: IOException) {
                    false
                }
            }
            if (!saved) toast(R.string.data_save_failed)
        }
    }

    /** Retire des favoris les morceaux qui ne sont plus sur le téléphone. */
    fun removeMissingFavorites(existing: Set<Long>) = mutate { data ->
        data.copy(favorites = data.favorites.filterTo(HashSet()) { it in existing })
    }

    /** Retire d'une liste les morceaux qui ne sont plus sur le téléphone. */
    fun removeMissingFromPlaylist(id: String, existing: Set<Long>) = updatePlaylist(id) { playlist ->
        playlist.copy(trackIds = playlist.trackIds.filter { it in existing })
    }

    private suspend fun toast(@StringRes message: Int, vararg args: Any) = withContext(Dispatchers.Main) {
        Toast.makeText(app, app.getString(message, *args), Toast.LENGTH_SHORT).show()
    }

    /** Cœur de la barre de sélection : voir [SelectionRules.favoritesAfter]. */
    fun toggleFavorites(selected: List<Long>) = mutate { data ->
        data.copy(favorites = SelectionRules.favoritesAfter(data.favorites, selected))
    }

    /** Note par étoiles d'un morceau ; 0 la retire. */
    fun rate(trackId: Long, stars: Int) = mutate { data -> Ratings.set(data, trackId, stars) }

    fun toggleFavorite(trackId: Long) = mutate { data ->
        data.copy(
            favorites = if (trackId in data.favorites) {
                data.favorites - trackId
            } else {
                data.favorites + trackId
            },
        )
    }

    /**
     * Création ou renommage : refusé si une autre liste porte déjà ce nom (l'import fusionne les
     * listes par nom). Vérifié ici aussi, l'écran pouvant afficher un état en retard.
     */
    private fun mutateNamed(name: String, exceptId: String?, transform: (AppData) -> AppData) {
        scope.launch {
            var taken = false
            applyChange { data ->
                if (PlaylistEdits.isNameTaken(data.playlists, name, exceptId)) {
                    taken = true
                    data
                } else {
                    transform(data)
                }
            }
            if (taken) toast(R.string.data_playlist_name_exists, name.trim())
        }
    }

    /** Nouvelle liste, vide ou déjà remplie (un morceau, un album, la file d'attente…). */
    fun createPlaylist(name: String, trackIds: List<Long> = emptyList()) = mutateNamed(name, null) { data ->
        data.copy(
            playlists = data.playlists + Playlist(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                trackIds = trackIds.distinct(),
            ),
        )
    }

    fun renamePlaylist(id: String, name: String) = mutateNamed(name, id) { data ->
        data.copy(playlists = data.playlists.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    /** Nouvelle liste par règle si [rule] n'a pas encore d'identifiant, sinon modification. */
    fun saveRuleList(rule: RuleList) = mutate { data ->
        if (rule.id.isEmpty()) {
            data.copy(ruleLists = data.ruleLists + rule.copy(id = UUID.randomUUID().toString()))
        } else {
            data.copy(ruleLists = data.ruleLists.map { if (it.id == rule.id) rule else it })
        }
    }

    fun deleteRuleList(id: String) = mutate { data ->
        data.copy(ruleLists = data.ruleLists.filterNot { it.id == id })
    }

    /** La liste part dans la corbeille, d'où [restorePlaylist] la ramène pendant trente jours. */
    fun deletePlaylist(id: String) = mutate { data -> data.trashPlaylist(id, System.currentTimeMillis()) }

    fun restorePlaylist(id: String) = mutate { data -> data.restorePlaylist(id) }

    /** Effacement définitif d'une liste de la corbeille, ou de toute la corbeille si [id] est null. */
    fun emptyPlaylistTrash(id: String? = null) = mutate { data -> data.emptyTrash(id) }

    /** Ajoute à la fin de la liste les morceaux qui n'y sont pas encore. */
    fun addToPlaylist(id: String, trackIds: List<Long>) = updatePlaylist(id) { playlist ->
        playlist.copy(trackIds = PlaylistEdits.append(playlist.trackIds, trackIds))
    }

    /** [visibleOrder] : nouvel ordre des morceaux affichés ; les morceaux masqués ne bougent pas. */
    fun reorderPlaylist(id: String, visibleOrder: List<Long>) = updatePlaylist(id) { playlist ->
        playlist.copy(trackIds = PlaylistEdits.reorderVisible(playlist.trackIds, visibleOrder))
    }

    fun removeFromPlaylist(id: String, trackId: Long) = updatePlaylist(id) { playlist ->
        playlist.copy(trackIds = playlist.trackIds - trackId)
    }

    fun removeAllFromPlaylist(id: String, trackIds: Set<Long>) = updatePlaylist(id) { playlist ->
        playlist.copy(trackIds = playlist.trackIds.filterNot { it in trackIds })
    }

    private fun updatePlaylist(id: String, transform: (Playlist) -> Playlist) = mutate { data ->
        data.copy(playlists = data.playlists.map { if (it.id == id) transform(it) else it })
    }

    fun exportBackup(target: Uri, tracks: List<Track>) {
        scope.launch {
            loading.join()
            if (!readable()) {
                toast(R.string.backup_export_failed)
                return@launch
            }
            val raw = fileTags(tracks)
            try {
                val output = app.contentResolver.openOutputStream(target)
                    ?: throw IOException("destination inaccessible")
                output.use { writeBackup(it, raw) }
                toast(R.string.backup_exported)
            } catch (e: IOException) {
                toast(R.string.backup_export_failed)
            } catch (e: SecurityException) {
                toast(R.string.backup_export_failed)
            }
        }
    }

    /**
     * Morceaux mis à la corbeille d'Android : retirés des favoris, des listes, des images, des
     * compteurs et de l'historique (qui garde leurs écoutes par leurs tags). [then] est appelé sur le
     * fil principal une fois tout enregistré.
     */
    fun forgetTracks(ids: Set<Long>, then: () -> Unit) {
        scope.launch {
            applyChange { it.withoutTracks(ids) }
            PlayCounts(app).forget(ids)
            UnreadableFiles(app).forget(ids)
            TrackPositions(app).forget(ids)
            ListeningHistory.get(app).forget(ids)
            withContext(Dispatchers.Main) { then() }
        }
    }

    /**
     * Enregistre les corrections du morceau [trackId] ([edit] vide : retour aux tags du fichier).
     * [newCover] : image choisie, copiée comme une image de fond ; [TagEdit.cover] de [edit] garde
     * sinon la pochette déjà choisie, ou null pour revenir à celle du fichier. [then] reçoit, sur le
     * fil principal, le morceau tel qu'il s'affiche désormais.
     */
    fun saveTagEdit(trackId: Long, edit: TagEdit, newCover: Uri?, then: (Track?) -> Unit) {
        scope.launch {
            loading.join()
            var cover = edit.cover
            if (newCover != null) {
                val name = "${UUID.randomUUID()}.img"
                cover = try {
                    val bytes = BackgroundImage.prepare(app, newCover)
                    if (bytes == null) {
                        toast(R.string.background_not_image)
                        edit.cover
                    } else {
                        backgroundsDir.mkdirs()
                        SafeFile.write(File(backgroundsDir, name), bytes)
                        name
                    }
                } catch (e: IOException) {
                    toast(R.string.background_copy_failed)
                    edit.cover
                } catch (e: SecurityException) {
                    toast(R.string.background_read_failed)
                    edit.cover
                } catch (e: OutOfMemoryError) {
                    toast(R.string.background_too_large)
                    edit.cover
                }
            }
            val final = edit.copy(cover = cover)
            var previousCover: String? = null
            applyChange { data ->
                previousCover = data.tagEdits[trackId]?.cover
                data.copy(tagEdits = if (final.isEmpty) data.tagEdits - trackId else data.tagEdits + (trackId to final))
            }
            previousCover?.let(::deleteIfUnused)
            LibraryCache.editsChanged()
            val shown = runCatching { LibraryCache.tracks(app).firstOrNull { it.id == trackId } }.getOrNull()
            WidgetDisplay.render(app)
            withContext(Dispatchers.Main) { then(shown) }
        }
    }

    /** Une pochette d'album sert à plusieurs morceaux : son fichier part quand plus rien ne la désigne. */
    private fun deleteIfUnused(name: String) {
        if (name !in _state.value.backgroundNames()) backgroundFile(name)?.delete()
    }

    /**
     * Garde la pochette trouvée en ligne ([image], JPEG ou PNG) comme correction des morceaux
     * [trackIds] : dans le stockage d'Ongaku, jamais dans les fichiers audio.
     */
    fun saveAlbumCover(trackIds: List<Long>, image: ByteArray) {
        scope.launch {
            loading.join()
            val name = "${UUID.randomUUID()}.img"
            val temporary = File(app.cacheDir, name)
            try {
                temporary.writeBytes(image)
                val bytes = BackgroundImage.prepare(app, temporary)
                if (bytes == null) {
                    toast(R.string.background_not_image)
                    return@launch
                }
                backgroundsDir.mkdirs()
                SafeFile.write(File(backgroundsDir, name), bytes)
            } catch (e: IOException) {
                toast(R.string.background_copy_failed)
                return@launch
            } catch (e: OutOfMemoryError) {
                toast(R.string.background_too_large)
                return@launch
            } finally {
                temporary.delete()
            }
            var previous = emptyList<String>()
            applyChange { data ->
                previous = trackIds.mapNotNull { data.tagEdits[it]?.cover }.distinct()
                val edits = trackIds.associateWith { (data.tagEdits[it] ?: TagEdit()).copy(cover = name) }
                data.copy(tagEdits = data.tagEdits + edits)
            }
            previous.forEach(::deleteIfUnused)
            LibraryCache.editsChanged()
            WidgetDisplay.render(app)
        }
    }

    /** Écrit la liste en .m3u8 dans [target] ; ses morceaux introuvables sont laissés de côté. */
    fun exportM3u(target: Uri, playlistId: String, tracks: List<Track>) {
        scope.launch {
            loading.join()
            val playlist = _state.value.playlists.firstOrNull { it.id == playlistId } ?: return@launch
            val byId = tracks.associateBy { it.id }
            val found = playlist.trackIds.mapNotNull(byId::get)
            try {
                val output = app.contentResolver.openOutputStream(target, "wt")
                    ?: throw IOException("destination inaccessible")
                output.use { it.write(M3u.write(found, documentFolder(target)).toByteArray(Charsets.UTF_8)) }
                val missing = playlist.trackIds.size - found.size
                val done = app.resources.getQuantityString(R.plurals.m3u_exported, found.size, found.size)
                toastText(
                    if (missing ==
                        0
                    ) {
                        done
                    } else {
                        done + " " + app.resources.getQuantityString(R.plurals.m3u_export_skipped, missing, missing)
                    },
                )
            } catch (e: IOException) {
                toast(R.string.m3u_export_failed)
            } catch (e: SecurityException) {
                toast(R.string.m3u_export_failed)
            }
        }
    }

    /**
     * Nouvelle liste à partir d'un .m3u ou .m3u8 ; [onDone] reçoit le compte rendu (sur le fil
     * principal). Rien n'est créé si aucun morceau n'est retrouvé.
     */
    fun importM3u(source: Uri, tracks: List<Track>, onDone: (M3uImportResult) -> Unit) {
        scope.launch {
            loading.join()
            val fileName = displayName(source).orEmpty()
            if (!fileName.endsWith(".m3u", ignoreCase = true) && !fileName.endsWith(".m3u8", ignoreCase = true)) {
                toast(R.string.m3u_not_playlist)
                return@launch
            }
            val bytes = try {
                val input = app.contentResolver.openInputStream(source) ?: throw IOException("fichier illisible")
                input.use { ImportLimits.readLimited(it, M3u.MAX_BYTES) }
            } catch (e: IOException) {
                toast(R.string.m3u_read_failed)
                return@launch
            } catch (e: SecurityException) {
                toast(R.string.m3u_read_failed)
                return@launch
            }
            if (bytes == null) {
                toast(R.string.m3u_too_large)
                return@launch
            }
            val entries = M3u.parse(M3u.decode(bytes))
            if (entries.isEmpty()) {
                toast(R.string.m3u_empty)
                return@launch
            }
            val report = M3u.resolve(entries, tracks, documentFolder(source))
            val base = fileName.substringBeforeLast('.').trim().ifEmpty { app.getString(R.string.m3u_default_name) }
            var name = base
            if (report.trackIds.isNotEmpty()) {
                applyChange { data ->
                    name = PlaylistEdits.uniqueName(data.playlists, base)
                    data.copy(playlists = data.playlists + Playlist(UUID.randomUUID().toString(), name, report.trackIds))
                }
            }
            val result = M3uImportResult(name, report.trackIds.size, report.missing, report.ignored)
            withContext(Dispatchers.Main) { onDone(result) }
        }
    }

    private fun documentFolder(uri: Uri): String? =
        runCatching { M3u.folderOf(uri.authority, DocumentsContract.getDocumentId(uri)) }.getOrNull()

    private fun displayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private suspend fun toastText(text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(app, text, Toast.LENGTH_LONG).show()
    }

    /** Sauvegarde automatique, si elle est due ; voir [AutoBackupRules]. */
    fun autoBackupIfDue() {
        scope.launch { runAutoBackup(force = false) }
    }

    /** « Sauvegarder maintenant » dans les réglages. */
    fun autoBackupNow() {
        scope.launch {
            toast(
                when (runAutoBackup(force = true)) {
                    AutoBackupResult.DONE -> R.string.auto_backup_done
                    AutoBackupResult.EMPTY -> R.string.auto_backup_empty
                    else -> R.string.auto_backup_failed
                },
            )
        }
    }

    private enum class AutoBackupResult { DONE, NOT_DUE, EMPTY, FAILED }

    /**
     * Écrit une archive datée dans le dossier choisi, puis supprime les plus anciennes sauvegardes
     * d'Ongaku au-delà du nombre gardé. Rien n'est écrit s'il n'y a rien à sauvegarder
     * ([AutoBackupRules.hasContent]) ; une archive dont l'écriture échoue est supprimée.
     */
    private suspend fun runAutoBackup(force: Boolean): AutoBackupResult = autoBackupMutex.withLock {
        loading.join()
        val settings = AutoBackupSettings(app)
        // Archive laissée à moitié écrite par un arrêt de l'application : supprimée dès la première
        // occasion, même si aucune sauvegarde n'est due, pour qu'elle ne compte pas parmi les gardées.
        settings.pendingDocument?.let { leftover ->
            if (deleteDocument(leftover.toUri())) settings.pendingDocument = null
        }
        val folder = settings.folderUri?.toUri() ?: return@withLock AutoBackupResult.NOT_DUE
        val now = System.currentTimeMillis()
        if (!force && !AutoBackupRules.isDue(settings.enabled, true, settings.lastRunMs, now, settings.intervalDays)) {
            return@withLock AutoBackupResult.NOT_DUE
        }
        // Sauvegarder des données non lues écrirait une archive vide de listes.
        if (!readable()) return@withLock AutoBackupResult.FAILED
        val resolver = app.contentResolver
        val plays = PlayCounts(app).all().size + ListeningHistory.get(app).allPlays().size
        val data = _state.value
        if (!AutoBackupRules.hasContent(data, plays)) return@withLock AutoBackupResult.EMPTY
        val content = BackupContent(data.playlists.size + data.ruleLists.size, data.favorites.size, plays)
        try {
            val tracks = LibraryCache.rawTracks(app)
            val dir = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
            val name = AutoBackupRules.fileName(LocalDateTime.now())
            val document = DocumentsContract.createDocument(resolver, dir, "application/zip", name)
                ?: throw IOException("création impossible")
            settings.pendingDocument = document.toString()
            try {
                val output = resolver.openOutputStream(document) ?: throw IOException("écriture impossible")
                output.use { writeBackup(it, tracks) }
                // Relue avant d'être comptée : une archive illisible ne doit pas en chasser une bonne.
                val description = resolver.openInputStream(document)?.use(BackupArchive::readDescription)
                    ?: throw IOException("relecture impossible")
                JSONObject(description)
            } catch (e: Exception) {
                // Stockage plein, Drive indisponible : pas de fichier incomplet sous un nom de sauvegarde.
                if (deleteDocument(document)) settings.pendingDocument = null
                throw e
            }
            settings.pendingDocument = null
            settings.lastRunMs = now
            settings.failures = 0
            // Beaucoup moins de données que la dernière fois : les anciennes archives sont toutes gardées,
            // et la référence reste celle d'avant, jusqu'à ce que l'utilisateur confirme.
            settings.held = AutoBackupRules.sharpDrop(settings.reference, content)
            if (!settings.held) {
                settings.reference = content
                rotate(folder, dir, settings.keep)
            }
            AutoBackupResult.DONE
        } catch (e: Exception) {
            // Dossier supprimé, accès retiré, stockage plein : signalé dans les réglages, puis à
            // l'ouverture s'il se répète.
            Log.w("OngakuBackup", "sauvegarde automatique impossible", e)
            settings.failures = settings.failures + 1
            AutoBackupResult.FAILED
        }
    }

    /** Rotation : seulement les fichiers d'Ongaku, jamais ceux du dossier qui ne sont pas à lui. */
    private fun rotate(folder: Uri, dir: Uri, keep: Int) {
        val resolver = app.contentResolver
        try {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(dir))
            val existing = HashMap<String, String>()
            resolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) existing[cursor.getString(1)] = cursor.getString(0)
            }
            AutoBackupRules.toDelete(existing.keys.toList(), keep).forEach { old ->
                existing[old]?.let { id -> deleteDocument(DocumentsContract.buildDocumentUriUsingTree(folder, id)) }
            }
        } catch (e: Exception) {
            // La nouvelle sauvegarde est écrite : les anciennes partiront à la prochaine.
            Log.w("OngakuBackup", "rotation impossible", e)
        }
    }

    /** Vrai si le document n'existe plus (supprimé, ou déjà absent). */
    private fun deleteDocument(document: Uri): Boolean = try {
        DocumentsContract.deleteDocument(app.contentResolver, document)
    } catch (e: java.io.FileNotFoundException) {
        true
    } catch (e: Exception) {
        Log.w("OngakuBackup", "suppression impossible", e)
        false
    }

    /**
     * Les morceaux avec les tags de leurs fichiers : la sauvegarde les décrit ainsi, pour les retrouver
     * sur un autre téléphone, où les corrections s'appliquent ensuite par-dessus.
     */
    private suspend fun fileTags(fallback: List<Track>): List<Track> = try {
        LibraryCache.rawTracks(app)
    } catch (e: SecurityException) {
        fallback
    }

    /** [tracks] : avec les tags de leurs fichiers, voir [fileTags]. */
    private fun writeBackup(output: OutputStream, tracks: List<Track>) {
        val data = _state.value
        val history = ListeningHistory.get(app)
        val counts = PlayCounts(app)
        // Images de fond : copiées telles quelles dans l'archive, une seule fois chacune.
        val images = LinkedHashMap<String, File>()
        fun image(name: String?): String? {
            val file = backgroundFile(name)?.takeIf { it.isFile } ?: return null
            return (BackupArchive.IMAGES_DIR + file.name).also { images[it] = file }
        }
        val extras = PlaylistBackup.Extras(
            playCounts = counts.all(),
            lastPlayed = counts.lastPlayed(),
            // Seulement les réglages qui existent : une section vide ne créerait rien d'utile.
            settings = PlaylistBackup.SETTINGS_FILES
                .associateWith { app.getSharedPreferences(it, Context.MODE_PRIVATE).all }
                .filterValues { it.isNotEmpty() },
            appImage = image(data.appBackground),
            playerImage = image(data.playerBackground),
            widgetImage = image(data.widgetBackground),
            trackImages = data.trackBackgrounds.mapNotNull { (id, name) -> image(name)?.let { id to it } }.toMap(),
            albumImages = data.albumBackgrounds.mapNotNull { (key, name) -> image(name)?.let { key to it } }.toMap(),
            coverImages = data.tagEdits.mapNotNull { (id, edit) -> image(edit.cover)?.let { id to it } }.toMap(),
        )
        // Toutes les écoutes, même celles pas encore écrites sur le disque.
        val json = PlaylistBackup.serialize(
            data,
            tracks,
            history.allPlays(),
            history.days.value,
            extras,
            appVersion = BuildConfig.VERSION_NAME,
            createdAtMs = System.currentTimeMillis(),
        )
        BackupArchive.write(output, json, images)
    }

    /**
     * Première étape d'un import : lit la sauvegarde sans rien écrire ni copier, et rend ([onReady],
     * sur le fil principal) de quoi montrer un aperçu. Annuler ensuite ne laisse aucune trace.
     */
    fun previewBackup(source: Uri, tracks: List<Track>, onReady: (ImportPreview) -> Unit) {
        scope.launch {
            val raw = fileTags(tracks)
            val imported = guardBackupRead(emptyMap()) {
                val description = app.contentResolver.openInputStream(source)?.use { BackupArchive.readDescription(it) }
                    ?: throw IOException("fichier illisible")
                PlaylistBackup.parse(description, raw)
            } ?: return@launch
            withContext(Dispatchers.Main) { onReady(ImportPreview(source, imported)) }
        }
    }

    /**
     * Seconde étape : fusionne avec l'existant les [parts] choisies de la sauvegarde ; un import
     * n'efface jamais rien. Les images ne sont lues qu'ensuite, une à la fois : seules celles qui
     * trouveront une place libre sont copiées, après la même préparation qu'une image choisie dans l'app.
     */
    fun importBackup(preview: ImportPreview, parts: Set<BackupSelection.Part>) {
        scope.launch {
            loading.join()
            // Fusionner avec des données non lues reviendrait à les remplacer.
            if (!readable()) {
                toast(R.string.data_save_failed)
                return@launch
            }
            val imported = BackupSelection.select(preview.imported, parts)
            val saved = HashMap<String, String>()
            guardBackupRead(saved) {
                val needed = PlaylistBackup.neededImages(_state.value, imported)
                if (needed.isNotEmpty()) {
                    val input = app.contentResolver.openInputStream(preview.source) ?: throw IOException("fichier illisible")
                    input.use {
                        BackupArchive.readImages(it, needed, File(app.cacheDir, "import")) { path, file ->
                            saveImportedImage(file)?.let { name -> saved[path] = name }
                        }
                    }
                }
            } ?: return@launch
            applyChange { data ->
                val merged = PlaylistBackup.merge(data, imported) { UUID.randomUUID().toString() }
                PlaylistBackup.mergeImages(merged, imported, saved)
            }
            if (imported.tagEdits.isNotEmpty()) LibraryCache.editsChanged()
            ListeningHistory.get(app).merge(imported.history, imported.listeningDays)
            PlayCounts(app).mergeMax(imported.playCounts)
            restoreSettings(imported.settings, true)
            WidgetDisplay.render(app)
            val missing = if (imported.missingTracks > 0 && BackupSelection.Part.PLAYLISTS in parts) {
                app.getString(R.string.backup_import_missing, imported.missingTracks)
            } else {
                ""
            }
            toast(R.string.backup_import_done, imported.playlists.size, missing)
        }
    }

    /**
     * Lit la sauvegarde avec [block] ; en cas d'échec, dit pourquoi, jette les images déjà copiées
     * ([saved]) et rend null.
     */
    private suspend fun <T> guardBackupRead(saved: Map<String, String>, block: () -> T): T? = try {
        block()
    } catch (e: BackupArchive.TooLargeException) {
        failImport(R.string.backup_too_large, saved)
        null
    } catch (e: OutOfMemoryError) {
        failImport(R.string.backup_too_large, saved)
        null
    } catch (e: JSONException) {
        failImport(R.string.backup_not_ongaku, saved)
        null
    } catch (e: IOException) {
        failImport(R.string.backup_read_failed, saved)
        null
    } catch (e: SecurityException) {
        failImport(R.string.backup_read_failed, saved)
        null
    }

    /**
     * Réglages d'une sauvegarde, déjà triés par [SettingsRules] : repris si [replace], sauf le temps
     * total d'écoute, toujours fusionné comme l'historique (on garde le plus grand : réimporter sur
     * le même téléphone ne le double pas). Les réglages déjà chargés en mémoire (apparence, filtres)
     * sont relus aussitôt.
     */
    private fun restoreSettings(settings: Map<String, Map<String, Any>>, replace: Boolean) {
        if (settings.isEmpty()) return
        settings.forEach { (name, values) ->
            if (name !in PlaylistBackup.SETTINGS_FILES || values.isEmpty()) return@forEach
            val prefs = app.getSharedPreferences(name, Context.MODE_PRIVATE)
            prefs.edit(commit = true) {
                values.forEach { (key, value) ->
                    if (name == SETTINGS_PREFS && key == SettingsRules.LISTENED_KEY) {
                        if (value is Long && value > prefs.longOr(key, 0L)) putLong(key, value)
                        return@forEach
                    }
                    if (!replace) return@forEach
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                        is Float -> putFloat(key, value)
                        is String -> putString(key, value)
                        is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
            }
        }
        AppearanceStore.get(app).reload()
        LibraryFilterStore.get(app).reload()
    }

    /**
     * Image d'une sauvegarde, décodée, redressée et réduite comme une image choisie : un fichier qui
     * ne se décode pas, ou trop grand pour la mémoire, est ignoré. Rend le nom du fichier enregistré.
     */
    private fun saveImportedImage(file: File): String? {
        val bytes = try {
            BackgroundImage.prepare(app, file)
        } catch (e: IOException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        } ?: return null
        val name = "${UUID.randomUUID()}.img"
        return try {
            backgroundsDir.mkdirs()
            SafeFile.write(File(backgroundsDir, name), bytes)
            name
        } catch (e: IOException) {
            // Image perdue, le reste de l'import continue.
            null
        }
    }

    /** Import abandonné : les images déjà copiées ne servent à rien. */
    private suspend fun failImport(@StringRes message: Int, saved: Map<String, String>) {
        saved.values.forEach { backgroundFile(it)?.delete() }
        toast(message)
    }

    /**
     * Le sélecteur ne donne qu'un accès temporaire à l'image : on en garde une copie privée. L'image
     * est décodée (un fichier qui n'en est pas une est refusé), redressée et réduite à la taille de
     * l'écran : une photo de 50 Mo ne s'installe pas telle quelle dans le stockage de l'application.
     */
    fun setBackground(target: BackgroundTarget, source: Uri) {
        scope.launch {
            val name = "${UUID.randomUUID()}.img"
            val saved = try {
                val bytes = BackgroundImage.prepare(app, source)
                if (bytes == null) {
                    toast(R.string.background_not_image)
                    false
                } else {
                    backgroundsDir.mkdirs()
                    SafeFile.write(File(backgroundsDir, name), bytes)
                    true
                }
            } catch (e: IOException) {
                toast(R.string.background_copy_failed)
                false
            } catch (e: SecurityException) {
                toast(R.string.background_read_failed)
                false
            } catch (e: OutOfMemoryError) {
                toast(R.string.background_too_large)
                false
            }
            if (saved) replaceBackground(target, name)
        }
    }

    /** Retire les images des morceaux qui ne sont plus sur le téléphone, et leurs fichiers. */
    fun removeMissingBackgrounds(existing: Set<Long>) {
        scope.launch {
            var removed = emptyMap<Long, String>()
            var stillUsed = emptySet<String>()
            applyChange { data ->
                removed = data.missingTrackBackgrounds(existing)
                data.copy(trackBackgrounds = data.trackBackgrounds - removed.keys).also {
                    stillUsed = it.backgroundNames()
                }
            }
            removed.values.filterNot { it in stillUsed }.forEach { backgroundFile(it)?.delete() }
            WidgetDisplay.render(app)
        }
    }

    /** Fichiers d'images que plus rien ne désigne : voir [orphanBackgroundFiles]. */
    private fun deleteOrphanBackgrounds() {
        val files = backgroundsDir.listFiles()?.map { it.name to it.lastModified() } ?: return
        val orphans = synchronized(AppDataStore.lock) {
            orphanBackgroundFiles(_state.value, files, System.currentTimeMillis(), ORPHAN_MIN_AGE_MS)
        }
        orphans.forEach { File(backgroundsDir, it).delete() }
    }

    fun removeBackground(target: BackgroundTarget) {
        scope.launch { replaceBackground(target, null) }
    }

    private suspend fun replaceBackground(target: BackgroundTarget, name: String?) {
        var previous: String? = null
        applyChange { data ->
            when (target) {
                BackgroundTarget.App -> {
                    previous = data.appBackground
                    data.copy(appBackground = name)
                }
                BackgroundTarget.Player -> {
                    previous = data.playerBackground
                    data.copy(playerBackground = name)
                }
                is BackgroundTarget.Track -> {
                    previous = data.trackBackgrounds[target.id]
                    data.copy(
                        trackBackgrounds = if (name == null) {
                            data.trackBackgrounds - target.id
                        } else {
                            data.trackBackgrounds + (target.id to name)
                        },
                    )
                }
                is BackgroundTarget.Album -> {
                    previous = data.albumBackgrounds[target.key]
                    data.copy(
                        albumBackgrounds = if (name == null) {
                            data.albumBackgrounds - target.key
                        } else {
                            data.albumBackgrounds + (target.key to name)
                        },
                    )
                }
                BackgroundTarget.Widget -> {
                    previous = data.widgetBackground
                    data.copy(widgetBackground = name)
                }
            }
        }
        backgroundFile(previous)?.delete()
        // Toutes ces images peuvent apparaître dans le widget : il se redessine aussitôt.
        WidgetDisplay.render(app)
    }

    companion object {
        /** Une image en cours d'enregistrement n'est inscrite dans les données qu'à la fin. */
        private const val ORPHAN_MIN_AGE_MS = 60L * 60 * 1000
        private const val SETTINGS_PREFS = "ongaku_settings"

        @Volatile
        private var instance: AppDataRepository? = null

        fun get(context: Context): AppDataRepository = instance ?: synchronized(this) {
            instance ?: AppDataRepository(context.applicationContext as Application).also { instance = it }
        }
    }
}
