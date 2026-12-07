package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import fr.devsecopsforce.ongaku.playback.PlaybackStateKeeper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Garde les listes, favoris, images par morceau, compteurs d'écoutes et la file enregistrée sur les
 * bons fichiers quand Android redistribue ses identifiants (restauration du téléphone, base
 * multimédia effacée, carte SD). Voir [TrackIdentity] pour la manière de retrouver un morceau.
 */
object LibraryIdentity {
    private const val TAG = "OngakuIdentity"
    private const val FILE_NAME = "track_index.json"
    private const val VERSION = 1

    /** Correction commencée : tant que ce fichier existe, elle est à terminer (voir [finish]). */
    private const val PENDING_NAME = "remap_pending.json"

    /** Ajouté aux nouveaux identifiants entre les deux passes : aucun morceau n'a un tel numéro. */
    private const val HELD = 1L shl 61

    private class Pending(val phase: Int, val remap: Map<Long, Long>, val index: Map<Long, TrackKey>)

    /** Pour les tests : appelé après l'écriture du fichier des listes, où ils interrompent la correction. */
    internal var afterListsSaved: () -> Unit = {}

    /** Empreinte déjà lue dans ce processus : évite de relire le fichier à chaque chargement. */
    private var cached: Map<Long, TrackKey>? = null

    private val _generation = MutableStateFlow(0)

    /** Change à chaque correction du fichier des listes : l'interface doit alors le relire. */
    val generation: StateFlow<Int> = _generation.asStateFlow()

    data class Report(val recovered: Int, val missing: Int)

    /**
     * Morceaux que l'utilisateur met à la corbeille depuis Ongaku : leur disparition est voulue, ils ne
     * sont pas gardés de côté comme introuvables, même si la bibliothèque est relue avant que les
     * listes en soient nettoyées. Sous [AppDataStore.lock].
     */
    private val trashed = HashSet<Long>()

    /** À appeler avant la demande de mise à la corbeille. */
    fun ignore(ids: Set<Long>): Unit = synchronized(AppDataStore.lock) { trashed += ids }

    /** Mise à la corbeille refusée : ces morceaux redeviennent suivis. */
    fun unignore(ids: Set<Long>): Unit = synchronized(AppDataStore.lock) { trashed -= ids }

    private val _pendingReport = MutableStateFlow<Report?>(null)

    /** Dernière correction, pas encore montrée à l'utilisateur ; voir [reportShown]. */
    val pendingReport: StateFlow<Report?> = _pendingReport.asStateFlow()

    fun reportShown() {
        _pendingReport.value = null
    }

    fun check(context: Context, library: List<Track>): Unit = synchronized(AppDataStore.lock) {
        val file = File(context.filesDir, FILE_NAME)
        val pendingFile = File(context.filesDir, PENDING_NAME)
        // Correction interrompue (processus tué) : terminée avant toute autre comparaison.
        readPending(pendingFile)?.let { if (!finish(context, it)) return }
        val previous = cached ?: readIndex(file)
        // Stockage pas encore monté au démarrage : rien ne prouve que les morceaux ont disparu.
        if (library.isEmpty() && !previous.isNullOrEmpty()) return

        val store = AppDataStore(context)
        // Fichier illisible pour l'instant : rien n'est corrigé, nouvel essai au prochain chargement.
        val data = try {
            store.load()
        } catch (e: AppDataStore.UnreadableException) {
            return
        }
        val counts = PlayCounts(context)
        val history = ListeningHistory.get(context)
        val unreadable = UnreadableFiles(context)
        val positions = TrackPositions(context)
        val resume = PlaybackStateKeeper.prefs(context)
        val savedQueue = PlaybackStateKeeper.queuePrefs(context)
        val queue = savedQueue.getString(PlaybackStateKeeper.KEY_QUEUE, null).orEmpty()
            .split(',').mapNotNull { it.toLongOrNull() }
        val current = resume.getString(PlaybackStateKeeper.KEY_CURRENT, null)?.toLongOrNull()
        val referenced =
            data.referencedIds() + counts.referencedIds() + history.referencedIds() + unreadable.referencedIds() +
                positions.referencedIds() + queue +
                listOfNotNull(current) -
                trashed

        val result = TrackIdentity.reconcile(previous, library, referenced)

        if (result.remap.isNotEmpty()) {
            Log.i(TAG, "corrections ${result.remap.size}, retrouvés ${result.recovered}, introuvables ${result.missing}")
            val pending = Pending(1, result.remap, result.index)
            // Notée avant de toucher à quoi que ce soit. En échec : nouvel essai au prochain chargement,
            // l'empreinte n'étant pas mise à jour.
            if (!writePending(pendingFile, pending) || !finish(context, pending)) return
            _pendingReport.value = Report(result.recovered, result.missing)
            return
        }
        if (result.index != previous) writeIndex(file, result.index)
        cached = result.index
    }

    /**
     * Applique la correction notée, en deux passes qu'on peut rejouer sans rien déplacer deux fois :
     * les anciens identifiants vont d'abord vers des numéros d'attente, puis ceux-ci vers les
     * nouveaux. Sans cela, des identifiants redistribués en chaîne (5 devient 9, 9 devient 12) se
     * suivraient à la reprise.
     */
    private fun finish(context: Context, pending: Pending): Boolean {
        val pendingFile = File(context.filesDir, PENDING_NAME)
        if (pending.phase == 1) {
            if (!apply(context, pending.remap.mapValues { it.value + HELD })) return false
            if (!writePending(pendingFile, Pending(2, pending.remap, pending.index))) return false
        }
        if (!apply(context, pending.remap.values.associate { it + HELD to it })) return false
        _generation.value++
        // La note reste tant que la nouvelle empreinte n'est pas écrite.
        if (writeIndex(File(context.filesDir, FILE_NAME), pending.index)) pendingFile.delete()
        cached = pending.index
        return true
    }

    /** Remplace les identifiants partout où ils sont enregistrés, sur le disque avant de rendre la main. */
    private fun apply(context: Context, remap: Map<Long, Long>): Boolean {
        val store = AppDataStore(context)
        try {
            val data = store.load()
            val updated = data.remapped(remap)
            if (updated != data) store.save(updated)
        } catch (e: AppDataStore.UnreadableException) {
            return false
        } catch (e: IOException) {
            // Sans le fichier des listes corrigé, on ne touche à rien d'autre.
            Log.w(TAG, "fichier des listes non corrigé", e)
            return false
        }
        afterListsSaved()
        PlayCounts(context).remap(remap)
        ListeningHistory.get(context).apply {
            remap(remap)
            awaitWrites()
        }
        UnreadableFiles(context).remap(remap)
        TrackPositions(context).remap(remap)
        val savedQueue = PlaybackStateKeeper.queuePrefs(context)
        savedQueue.getString(PlaybackStateKeeper.KEY_QUEUE, null)?.let { queue ->
            val ids = queue.split(',').mapNotNull { it.toLongOrNull() }
            savedQueue.edit(commit = true) { putString(PlaybackStateKeeper.KEY_QUEUE, ids.joinToString(",") { "${remap[it] ?: it}" }) }
        }
        val resume = PlaybackStateKeeper.prefs(context)
        resume.getString(PlaybackStateKeeper.KEY_CURRENT, null)?.toLongOrNull()?.let { current ->
            resume.edit(commit = true) { putString(PlaybackStateKeeper.KEY_CURRENT, "${remap[current] ?: current}") }
        }
        return true
    }

    private fun writePending(file: File, pending: Pending): Boolean {
        val remap = JSONArray()
        pending.remap.forEach { (from, to) -> remap.put(JSONArray().put(from).put(to)) }
        val root = JSONObject().put("phase", pending.phase).put("remap", remap).put("tracks", indexJson(pending.index))
        return try {
            SafeFile.write(file, root.toString().toByteArray(Charsets.UTF_8))
            true
        } catch (e: IOException) {
            Log.w(TAG, "correction non notée", e)
            false
        }
    }

    private fun readPending(file: File): Pending? {
        if (!file.exists()) return null
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val pairs = root.getJSONArray("remap")
            val remap = (0 until pairs.length()).associate { pairs.getJSONArray(it).let { pair -> pair.getLong(0) to pair.getLong(1) } }
            Pending(root.getInt("phase"), remap, parseIndex(root.getJSONArray("tracks")))
        } catch (e: Exception) {
            // Écrite en tout ou rien : illisible, elle ne peut pas être terminée.
            Log.w(TAG, "correction notée illisible", e)
            file.delete()
            null
        }
    }

    private fun readIndex(file: File): Map<Long, TrackKey>? {
        if (!file.exists()) return null
        return try {
            parseIndex(JSONObject(file.readText(Charsets.UTF_8)).getJSONArray("tracks"))
        } catch (e: Exception) {
            // Empreinte illisible : on repart de la bibliothèque actuelle, comme au premier lancement.
            Log.w(TAG, "empreinte illisible", e)
            null
        }
    }

    private fun parseIndex(tracks: JSONArray): Map<Long, TrackKey> = buildMap {
        for (i in 0 until tracks.length()) {
            val entry = tracks.getJSONArray(i)
            put(
                entry.getLong(0),
                TrackKey(
                    path = entry.getString(1),
                    size = entry.getLong(2),
                    title = entry.getString(3),
                    artist = entry.getString(4),
                    album = entry.getString(5),
                ),
            )
        }
    }

    private fun indexJson(index: Map<Long, TrackKey>): JSONArray {
        val tracks = JSONArray()
        index.entries.sortedBy { it.key }.forEach { (id, key) ->
            tracks.put(JSONArray().put(id).put(key.path).put(key.size).put(key.title).put(key.artist).put(key.album))
        }
        return tracks
    }

    private fun writeIndex(file: File, index: Map<Long, TrackKey>): Boolean {
        val text = JSONObject().put("version", VERSION).put("tracks", indexJson(index)).toString()
        return try {
            SafeFile.write(file, text.toByteArray(Charsets.UTF_8))
            true
        } catch (e: IOException) {
            Log.w(TAG, "empreinte non enregistrée", e)
            false
        }
    }

    /** Pour les tests : oublie l'empreinte gardée en mémoire. */
    internal fun resetForTests() {
        cached = null
        synchronized(AppDataStore.lock) { trashed.clear() }
        _generation.value = 0
        _pendingReport.value = null
        afterListsSaved = {}
    }
}

/** Tous les identifiants de morceaux que désignent les données de l'utilisateur. */
fun AppData.referencedIds(): Set<Long> = favorites + playlists.flatMap { it.trackIds } + trackBackgrounds.keys + tagEdits.keys +
    trashedPlaylists.flatMap { it.playlist.trackIds } + ratings.keys

fun AppData.remapped(remap: Map<Long, Long>): AppData {
    if (remap.isEmpty()) return this
    fun Long.mapped() = remap[this] ?: this
    return copy(
        favorites = favorites.map { it.mapped() }.toSet(),
        playlists = playlists.map { playlist ->
            playlist.copy(trackIds = playlist.trackIds.map { it.mapped() }.distinct())
        },
        trashedPlaylists = trashedPlaylists.map { entry ->
            entry.copy(playlist = entry.playlist.copy(trackIds = entry.playlist.trackIds.map { it.mapped() }.distinct()))
        },
        trackBackgrounds = trackBackgrounds.entries.associate { (id, name) -> id.mapped() to name },
        tagEdits = tagEdits.entries.associate { (id, edit) -> id.mapped() to edit },
        ratings = ratings.entries.associate { (id, stars) -> id.mapped() to stars },
    )
}
