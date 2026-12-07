package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Une écoute comptée : l'heure, le morceau, et ses tags au moment de l'écoute. Les tags gardent
 * les classements justes si le fichier disparaît, et permettent de retrouver le morceau sur un autre
 * téléphone ([PlaylistBackup]). [trackId] vaut 0 pour un morceau introuvable à l'import.
 */
data class Play(val timeMs: Long, val trackId: Long, val title: String, val artist: String, val album: String)

/**
 * Historique d'écoute, dans le stockage privé : les écoutes datées et le temps écouté par jour. Écrit
 * par le service de lecture, lu par l'écran des statistiques, dans le même processus : une seule
 * instance ([get]) tient les deux à jour.
 *
 * Les écoutes sont dans [FILE_NAME], une par ligne : une nouvelle écoute s'ajoute en fin de fichier.
 * Le fichier n'est réécrit en entier que pour un recalage d'identifiants, un oubli ou une fusion
 * d'import. Le fichier est lu et écrit par un fil à part, dans l'ordre des changements : le fil
 * principal ne touche jamais au disque. L'état en mémoire, lui, change tout de suite.
 */
class ListeningHistory private constructor(context: Context) {
    private val file = File(context.filesDir, FILE_NAME)
    private val legacyFile = File(context.filesDir, LEGACY_FILE_NAME)
    private val daysPrefs = context.getSharedPreferences("ongaku_listening_days", Context.MODE_PRIVATE)
    private val lock = Any()

    /** Un seul fil : les écritures restent dans l'ordre des changements. */
    private val writer: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "OngakuHistory").apply { isDaemon = true }
    }
    private val loaded = CountDownLatch(1)

    /** Augmente à chaque changement autre qu'un ajout : le fichier doit alors être réécrit. */
    private var epoch = 0

    // État du fichier, connu du seul fil d'écriture : écoutes écrites, et à quelle [epoch].
    private var writtenEpoch = -1
    private var writtenCount = 0

    private val _plays = MutableStateFlow<List<Play>>(emptyList())

    /** Vide jusqu'à la fin du chargement, fait sur le fil d'écriture. */
    val plays: StateFlow<List<Play>> = _plays.asStateFlow()

    private val _days = MutableStateFlow(readDays())

    /** Temps écouté par jour (date locale), en millisecondes. */
    val days: StateFlow<Map<LocalDate, Long>> = _days.asStateFlow()

    init {
        writer.execute(::load)
    }

    /** Appelé par le lecteur, sur le fil principal : l'écriture part sur le fil de l'historique. */
    fun record(play: Play) {
        synchronized(lock) { _plays.value = _plays.value + play }
        writer.execute(::flush)
    }

    /** Ajoute [listenedMs] au jour de [nowMs]. */
    fun addListening(listenedMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (listenedMs <= 0) return
        val day = dayOf(nowMs)
        synchronized(lock) {
            val total = (_days.value[day] ?: 0L) + listenedMs
            daysPrefs.edit { putLong(day.toString(), total) }
            _days.value = _days.value + (day to total)
        }
    }

    /**
     * Toutes les écoutes, y compris celles pas encore écrites sur le disque : pour la sauvegarde.
     * Attend la fin du chargement : à ne pas appeler sur le fil principal.
     */
    fun allPlays(): List<Play> {
        awaitLoaded()
        return _plays.value
    }

    /** Identifiants désignés par l'historique : voir [LibraryIdentity]. Attend le chargement. */
    fun referencedIds(): Set<Long> = allPlays().mapTo(HashSet()) { it.trackId }.apply { remove(0L) }

    fun remap(remap: Map<Long, Long>) = rewrite { plays ->
        if (plays.none { it.trackId in remap }) {
            null
        } else {
            plays.map { play -> remap[play.trackId]?.let { play.copy(trackId = it) } ?: play }
        }
    }

    /**
     * Morceaux mis à la corbeille : leurs écoutes restent dans les statistiques, par leurs tags, mais
     * ne désignent plus de fichier (identifiant 0, comme un morceau introuvable à l'import).
     */
    fun forget(ids: Set<Long>) = rewrite { plays ->
        if (plays.none { it.trackId in ids }) {
            null
        } else {
            plays.map { play -> if (play.trackId in ids) play.copy(trackId = 0L) else play }
        }
    }

    /**
     * Ajoute une sauvegarde sans rien effacer : une écoute déjà présente (même heure, même titre)
     * n'est pas doublée ; pour un jour connu des deux côtés, le plus grand temps l'emporte (c'est le
     * même jour vu par deux sauvegardes, pas deux écoutes à additionner).
     */
    fun merge(imported: List<Play>, importedDays: Map<LocalDate, Long>) {
        // Rien de nouveau : aucun fichier n'est écrit.
        rewrite { plays ->
            val known = plays.mapTo(HashSet()) { it.timeMs to it.title.searchKey() }
            val added = imported.filter { (it.timeMs to it.title.searchKey()) !in known }
            if (added.isEmpty()) null else (plays + added).sortedBy { it.timeMs }
        }
        if (importedDays.isEmpty()) return
        synchronized(lock) {
            val merged = _days.value.toMutableMap()
            importedDays.forEach { (day, ms) -> merged[day] = maxOf(merged[day] ?: 0L, ms) }
            daysPrefs.edit { merged.forEach { (day, ms) -> putLong(day.toString(), ms) } }
            _days.value = merged
        }
    }

    /** [transform] rend null quand rien ne change : le fichier n'est alors pas réécrit. */
    private fun rewrite(transform: (List<Play>) -> List<Play>?) {
        awaitLoaded()
        val changed = synchronized(lock) {
            val updated = transform(_plays.value) ?: return@synchronized false
            _plays.value = updated
            epoch++
            true
        }
        if (changed) writer.execute(::flush)
    }

    private fun awaitLoaded() = loaded.await()

    /** Attend que les écritures demandées soient sur le disque. */
    fun awaitWrites() {
        writer.submit {}.get()
    }

    /** Sur le fil d'écriture, avant toute écriture. Les écoutes comptées entre-temps sont gardées. */
    private fun load() {
        try {
            val stored = readStored()
            synchronized(lock) {
                _plays.value = stored.plays + _plays.value
                writtenCount = stored.plays.size
                // Fichier abîmé ou à l'ancien format : réécrit en entier au premier enregistrement.
                writtenEpoch = if (stored.clean) epoch else -1
            }
            flush()
        } finally {
            loaded.countDown()
        }
    }

    private class Stored(val plays: List<Play>, val clean: Boolean)

    private fun readStored(): Stored {
        if (file.exists()) {
            // L'ancien fichier n'est supprimé qu'après l'écriture complète du nouveau : il ne sert plus.
            if (legacyFile.exists()) legacyFile.delete()
            return try {
                val log = parseLog(file.readText(Charsets.UTF_8))
                if (log.plays.isEmpty() && log.skipped > 0) {
                    setAside(file, "aucune écoute lisible")
                    Stored(emptyList(), clean = true)
                } else {
                    if (!log.clean) Log.w(TAG, "historique abîmé : ${log.skipped} ligne(s) ignorée(s)")
                    Stored(log.plays, log.clean)
                }
            } catch (e: IOException) {
                Log.w(TAG, "historique illisible", e)
                setAside(file, "illisible")
                Stored(emptyList(), clean = true)
            }
        }
        if (!legacyFile.exists()) return Stored(emptyList(), clean = true)
        return try {
            Stored(parse(legacyFile.readText(Charsets.UTF_8)), clean = false)
        } catch (e: Exception) {
            // Illisible : on le met de côté plutôt que de l'écraser au prochain enregistrement.
            Log.w(TAG, "ancien historique illisible", e)
            setAside(legacyFile, "ancien format illisible")
            Stored(emptyList(), clean = true)
        }
    }

    private fun setAside(source: File, reason: String) {
        Log.w(TAG, "historique mis de côté : $reason")
        source.renameTo(File(source.parentFile, "${source.name}.corrupt-${System.currentTimeMillis()}"))
        val copies = source.parentFile?.list().orEmpty().filter { it.startsWith("${source.name}.corrupt-") }
        staleCopies(copies).forEach { File(source.parentFile, it).delete() }
    }

    /**
     * Sur le fil d'écriture : ajoute les écoutes nouvelles en fin de fichier, ou réécrit tout après
     * un autre changement (ou un échec, qui a pu laisser une ligne coupée).
     */
    private fun flush() {
        val (plays, current) = synchronized(lock) { _plays.value to epoch }
        if (current == writtenEpoch && plays.size == writtenCount) return
        try {
            if (current == writtenEpoch && plays.size > writtenCount) {
                FileOutputStream(file, true).use { output ->
                    output.write(formatLines(plays.subList(writtenCount, plays.size)).toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
            } else {
                SafeFile.write(file, formatLines(plays).toByteArray(Charsets.UTF_8))
                if (legacyFile.exists()) legacyFile.delete()
            }
            writtenEpoch = current
            writtenCount = plays.size
        } catch (e: IOException) {
            // Gardé en mémoire : le prochain enregistrement réécrira tout le fichier.
            Log.w(TAG, "historique non enregistré", e)
            writtenEpoch = -1
        }
    }

    private fun readDays(): Map<LocalDate, Long> = daysPrefs.all.entries.mapNotNull { (key, value) ->
        val day = runCatching { LocalDate.parse(key) }.getOrNull()
        if (day != null && value is Long) day to value else null
    }.toMap()

    /** Lignes lues : les écoutes, celles ignorées, et si le fichier peut recevoir des ajouts tel quel. */
    class LogContents(val plays: List<Play>, val skipped: Int, val clean: Boolean)

    companion object {
        private const val TAG = "OngakuHistory"

        /** Une écoute par ligne, au format de [formatLine]. */
        internal const val FILE_NAME = "history.jsonl"

        /** Version 1 : tout l'historique en un seul objet JSON, réécrit à chaque écoute. */
        internal const val LEGACY_FILE_NAME = "history.json"
        private const val VERSION = 1
        private const val MAX_CORRUPT_COPIES = 5

        /** Parmi des copies mises de côté (nom terminé par leur date), celles à effacer. */
        internal fun staleCopies(names: List<String>): List<String> =
            names.sortedByDescending { it.substringAfterLast('-').toLongOrNull() ?: 0 }.drop(MAX_CORRUPT_COPIES)

        @Volatile
        private var instance: ListeningHistory? = null

        fun get(context: Context): ListeningHistory = instance ?: synchronized(this) {
            instance ?: ListeningHistory(context.applicationContext).also { instance = it }
        }

        /** Pour les tests : attend les écritures en cours, puis relit les fichiers au prochain [get]. */
        internal fun resetForTests() = synchronized(this) {
            instance?.writer?.let {
                it.shutdown()
                it.awaitTermination(10, TimeUnit.SECONDS)
            }
            instance = null
        }

        fun dayOf(timeMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()

        /** Une écoute : [heure, id, titre, artiste, album], sur une ligne (JSON échappe les sauts de ligne). */
        fun formatLine(play: Play): String =
            JSONArray().put(play.timeMs).put(play.trackId).put(play.title).put(play.artist).put(play.album).toString()

        fun formatLines(plays: List<Play>): String = buildString {
            plays.forEach { append(formatLine(it)).append('\n') }
        }

        /**
         * Relit le fichier ligne par ligne. Une ligne illisible (la dernière, coupée par un arrêt en
         * pleine écriture) est ignorée et le reste gardé ; le fichier n'est alors plus propre, et sera
         * réécrit en entier avant le prochain ajout.
         */
        fun parseLog(text: String): LogContents {
            val plays = ArrayList<Play>()
            var skipped = 0
            text.split('\n').forEach { line ->
                if (line.isBlank()) return@forEach
                val play = runCatching { playOf(JSONArray(line)) }.getOrNull()
                if (play == null) skipped++ else plays += play
            }
            val clean = skipped == 0 && (text.isEmpty() || text.endsWith('\n'))
            return LogContents(plays, skipped, clean)
        }

        /** Ancien format (version 1) : `{"version":1,"plays":[[heure, id, titre, artiste, album], …]}`. */
        fun serialize(plays: List<Play>): String = JSONObject()
            .put("version", VERSION)
            .put(
                "plays",
                JSONArray(plays.map { JSONArray().put(it.timeMs).put(it.trackId).put(it.title).put(it.artist).put(it.album) }),
            )
            .toString()

        fun parse(text: String): List<Play> {
            val array = JSONObject(text).getJSONArray("plays")
            return List(array.length()) { index -> playOf(array.getJSONArray(index)) }
        }

        private fun playOf(entry: JSONArray) =
            Play(entry.getLong(0), entry.getLong(1), entry.getString(2), entry.getString(3), entry.getString(4))
    }
}
