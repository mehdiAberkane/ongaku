package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Bibliothèque gardée en mémoire et partagée par l'écran, le service, le widget et la lecture
 * automatique : un appui sur le widget ou une connexion Bluetooth ne relit plus tout MediaStore.
 * Elle est relue quand Android signale un changement de la musique du téléphone.
 *
 * Deux versions : [rawTracks], les tags des fichiers (reconnaissance des morceaux, sauvegarde), et
 * [tracks], avec les corrections de l'utilisateur ([TagEdit]) : celle que tout le reste affiche.
 */
object LibraryCache {
    private val mutex = Mutex()

    @Volatile
    private var tracks: List<Track>? = null

    /** Incrémenté à chaque changement signalé : une lecture commencée avant reste périmée. */
    @Volatile
    private var version = 0

    @Volatile
    private var observing = false

    /** [tracks] avec les corrections ; null après une correction ou une relecture. */
    @Volatile
    private var edited: List<Track>? = null

    @Volatile
    private var editsVersion = 0

    private val _editsGeneration = MutableStateFlow(0)

    /** Change à chaque correction enregistrée : l'écran relit alors [tracks]. */
    val editsGeneration: StateFlow<Int> = _editsGeneration.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = invalidate()
    }

    /** Les morceaux tels qu'Ongaku les affiche, avec les corrections de l'utilisateur. */
    suspend fun tracks(context: Context): List<Track> {
        edited?.let { return it }
        val startEdits = editsVersion
        val raw = rawTracks(context)
        // Lecture de ongaku.json et corrections : hors du fil principal, d'où l'écran appelle.
        var complete = true
        val result = withContext(Dispatchers.IO) {
            val edits = synchronized(AppDataStore.lock) {
                try {
                    AppDataStore(context.applicationContext).load().tagEdits
                } catch (e: AppDataStore.UnreadableException) {
                    // Sans les corrections pour cette fois : la liste n'est pas gardée.
                    complete = false
                    emptyMap()
                }
            }
            val covers = File(context.filesDir, "backgrounds")
            TagEdits.apply(raw, edits) { name -> Uri.fromFile(File(covers, name)) }
        }
        // Gardée seulement si rien n'a changé entre-temps.
        if (complete && raw === tracks && startEdits == editsVersion) edited = result
        return result
    }

    /** Une correction vient d'être enregistrée : [tracks] la prendra en compte. */
    fun editsChanged() {
        editsVersion++
        edited = null
        _editsGeneration.value++
    }

    /** Les morceaux du téléphone avec les tags de leurs fichiers, relus seulement si la musique a changé. */
    suspend fun rawTracks(context: Context): List<Track> {
        tracks?.let { return it }
        return mutex.withLock {
            tracks?.let { return@withLock it }
            observe(context.applicationContext)
            val startVersion = version
            val loaded = MusicRepository(context.applicationContext).loadTracks()
            // Un changement signalé pendant la lecture : on rend ce qu'on a, sans le garder.
            if (version == startVersion) tracks = loaded
            loaded
        }
    }

    /** La musique a changé, ou l'utilisateur demande une nouvelle recherche. */
    fun invalidate() {
        version++
        tracks = null
        edited = null
    }

    private fun observe(context: Context) {
        if (observing) return
        observing = true
        // Tout le processus : la bibliothèque sert tant que l'application tourne.
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer,
        )
    }
}
