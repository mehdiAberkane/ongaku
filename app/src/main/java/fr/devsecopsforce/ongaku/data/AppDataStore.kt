package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class Playlist(val id: String, val name: String, val trackIds: List<Long> = emptyList())

/** Tout ce que l'utilisateur crée dans Ongaku ; rien de tout cela n'est écrit dans les fichiers audio. */
data class AppData(
    val favorites: Set<Long> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
    val appBackground: String? = null,
    val playerBackground: String? = null,
    val trackBackgrounds: Map<Long, String> = emptyMap(),
    /**
     * Image de fond par album, rangée sous la clé de l'album ([TrackGroup.key], son nom et son
     * artiste) : elle ne dépend pas des identifiants d'Android. Champ facultatif, absent des fichiers d'avant.
     */
    val albumBackgrounds: Map<String, String> = emptyMap(),
    /** Image du widget : prioritaire sur l'image du morceau, la pochette et l'image par défaut. */
    val widgetBackground: String? = null,
    /** Listes par règle ; champ facultatif, absent des fichiers d'avant. */
    val ruleLists: List<RuleList> = emptyList(),
    /** Corrections des informations par morceau ([TagEdit]) ; champ facultatif, absent des fichiers d'avant. */
    val tagEdits: Map<Long, TagEdit> = emptyMap(),
    /** Listes supprimées, gardées trente jours ([PlaylistTrash]) ; champ facultatif, absent des fichiers d'avant. */
    val trashedPlaylists: List<TrashedPlaylist> = emptyList(),
    /** Note de 1 à [Ratings.MAX] étoiles par morceau ; champ facultatif, absent des fichiers d'avant. */
    val ratings: Map<Long, Int> = emptyMap(),
)

/**
 * Fichier des listes, favoris et images de fond (`ongaku.json`).
 *
 * - Un champ absent prend sa valeur par défaut ; un champ présent mais illisible rend le fichier
 *   « abîmé » : on ne l'interprète pas à moitié, ce qui effacerait des données sans prévenir.
 * - Le fichier porte un numéro de version ; [migrate] fait passer un ancien fichier au format actuel.
 *   Les champs inconnus (écrits par une version plus récente) sont conservés à l'enregistrement.
 * - Avant chaque enregistrement, l'état précédent est gardé dans `ongaku.json.prev`. Un fichier abîmé
 *   est mis de côté sous un nom daté (les [MAX_CORRUPT_COPIES] derniers), puis remplacé par cette
 *   copie si elle est lisible. L'utilisateur est prévenu par [pendingNotice].
 * - Un fichier qui existe mais ne se lit pas pour l'instant n'est pas un fichier vide : [load] lève
 *   [UnreadableException] et [save] refuse d'écrire tant qu'une lecture n'a pas réussi.
 */
class AppDataStore(context: Context, private val read: (File) -> String = { it.readText(Charsets.UTF_8) }) {
    private val dir = context.filesDir
    private val file = File(dir, FILE_NAME)
    private val previous = File(dir, "$FILE_NAME.prev")

    /** Champs inconnus du dernier fichier lu, réécrits tels quels. */
    private var extras = JSONObject()

    /** Version du dernier fichier lu, si elle est plus récente que celle de cette application. */
    private var newerVersion: Int? = null

    /** La dernière lecture a échoué : écrire effacerait ce que le fichier contient. */
    private var unreadable = false

    class UnreadableException(cause: Throwable? = null) : IOException("ongaku.json illisible", cause)

    @Throws(UnreadableException::class)
    fun load(): AppData {
        unreadable = true
        return readData().also { unreadable = false }
    }

    private fun readData(): AppData {
        // Copie laissée par une ancienne version d'AtomicFile interrompue en pleine écriture.
        val legacyBackup = File(dir, "$FILE_NAME.bak")
        if (!file.exists() && legacyBackup.exists() && !legacyBackup.renameTo(file)) throw UnreadableException()
        if (!file.exists()) return AppData()

        val text = readOrThrow(file)
        return try {
            parse(text)
        } catch (e: Exception) {
            Log.w(TAG, "fichier abîmé", e)
            recover()
        }
    }

    /** Illisible pour l'instant (stockage occupé…) : on ne déplace rien et on le dit. */
    private fun readOrThrow(source: File): String = try {
        read(source)
    } catch (e: IOException) {
        Log.w(TAG, "lecture impossible", e)
        throw UnreadableException(e)
    }

    /** Met le fichier abîmé de côté et repart de la copie précédente si elle est lisible. */
    private fun recover(): AppData {
        // Lue avant de toucher au fichier : si elle ne se lit pas pour l'instant, rien ne bouge.
        val copy = if (previous.exists()) readOrThrow(previous) else null
        val setAside = setAside()
        val restored = if (copy != null) {
            try {
                parse(copy).also { data ->
                    try {
                        SafeFile.write(file, serialize(data).toByteArray(Charsets.UTF_8))
                    } catch (e: IOException) {
                        Log.w(TAG, "copie précédente non réécrite", e)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "copie précédente abîmée aussi", e)
                null
            }
        } else {
            null
        }
        // Ni mis de côté ni remplacé : le fichier abîmé reste là, à ne pas écraser.
        if (setAside == null && restored == null) throw UnreadableException()
        _pendingNotice.value = Notice(setAside?.name, restoredFromCopy = restored != null)
        return restored ?: AppData().also { extras = JSONObject() }
    }

    /** Renomme le fichier abîmé avec la date, et ne garde que les dernières copies. */
    private fun setAside(): File? {
        val prefix = "$FILE_NAME.corrupt-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        // Numéro toujours au-dessus des copies de la même seconde : un nom libéré par la suppression
        // d'une vieille copie n'est jamais repris, sinon la nouvelle passerait pour la plus ancienne.
        val next = corruptCopies(dir)
            .filter { it.name.startsWith("$prefix-") }
            .maxOfOrNull { it.name.substringAfterLast('-').toIntOrNull() ?: 0 }
            ?.plus(1) ?: 1
        val target = File(dir, "$prefix-%03d".format(Locale.ROOT, next))
        if (!file.renameTo(target)) return null
        corruptCopies(dir).drop(MAX_CORRUPT_COPIES).forEach { it.delete() }
        return target
    }

    @Throws(IOException::class)
    fun save(data: AppData) {
        if (unreadable) throw UnreadableException()
        // L'état actuel devient la copie de secours, s'il est lisible : on ne remplace jamais une
        // bonne copie par un fichier abîmé.
        if (file.exists() && isReadable(file)) SafeFile.write(previous, file.readBytes())
        SafeFile.write(file, serialize(data).toByteArray(Charsets.UTF_8))
    }

    private fun isReadable(source: File): Boolean = try {
        parseJson(source.readText(Charsets.UTF_8))
        true
    } catch (e: Exception) {
        false
    }

    private fun serialize(data: AppData): String {
        val json = JSONObject(extras.toString())
        return json
            .put("version", maxOf(VERSION, newerVersion ?: 0))
            .put("favorites", JSONArray(data.favorites.toList()))
            .put(
                "playlists",
                JSONArray(data.playlists.map(::playlistJson)),
            )
            .put(
                "trashedPlaylists",
                JSONArray(
                    data.trashedPlaylists.map { entry ->
                        playlistJson(entry.playlist).put("deletedAt", entry.deletedAt).put("index", entry.index)
                    },
                ),
            )
            .put("appBackground", data.appBackground ?: JSONObject.NULL)
            .put("playerBackground", data.playerBackground ?: JSONObject.NULL)
            .put("widgetBackground", data.widgetBackground ?: JSONObject.NULL)
            .put("ruleLists", JSONArray(data.ruleLists.map(::ruleListJson)))
            .put(
                "trackBackgrounds",
                JSONObject().apply {
                    data.trackBackgrounds.forEach { (id, name) -> put(id.toString(), name) }
                },
            )
            .put(
                "albumBackgrounds",
                JSONObject().apply { data.albumBackgrounds.forEach { (key, name) -> put(key, name) } },
            )
            .put(
                "tagEdits",
                JSONObject().apply { data.tagEdits.forEach { (id, edit) -> put(id.toString(), tagEditJson(edit)) } },
            )
            .put("ratings", JSONObject().apply { data.ratings.forEach { (id, stars) -> put(id.toString(), stars) } })
            .toString()
    }

    private fun parse(text: String): AppData {
        val (data, unknown, version) = parseJson(text)
        extras = unknown
        newerVersion = version.takeIf { it > VERSION }
        return data
    }

    private data class Parsed(val data: AppData, val extras: JSONObject, val version: Int)

    @Throws(JSONException::class)
    private fun parseJson(text: String): Parsed {
        val raw = JSONObject(text)
        val version = if (raw.has("version")) raw.getInt("version") else 0
        val json = migrate(raw, version)

        val favorites = json.optArray("favorites")?.longs()?.toSet() ?: emptySet()
        val playlists = json.optArray("playlists")?.let { array ->
            List(array.length()) { index -> parsePlaylist(array.getJSONObject(index)) }
        } ?: emptyList()
        val trashedPlaylists = json.optArray("trashedPlaylists")?.let { array ->
            List(array.length()) { index ->
                val entry = array.getJSONObject(index)
                TrashedPlaylist(
                    playlist = parsePlaylist(entry),
                    deletedAt = entry.optLongStrict("deletedAt"),
                    index = entry.optIntStrict("index"),
                )
            }
        } ?: emptyList()
        val backgrounds = if (json.has("trackBackgrounds") && !json.isNull("trackBackgrounds")) {
            val objects = json.getJSONObject("trackBackgrounds")
            objects.keys().asSequence().associate { key ->
                (key.toLongOrNull() ?: throw JSONException("identifiant illisible : $key")) to
                    objects.getStringStrict(key)
            }
        } else {
            emptyMap()
        }
        val albumBackgrounds = if (json.has("albumBackgrounds") && !json.isNull("albumBackgrounds")) {
            val objects = json.getJSONObject("albumBackgrounds")
            objects.keys().asSequence().associateWith { key -> objects.getStringStrict(key) }
        } else {
            emptyMap()
        }
        val ruleLists = json.optArray("ruleLists")?.let { array ->
            List(array.length()) { index -> parseRuleList(array.getJSONObject(index)) }
        } ?: emptyList()
        val tagEdits = if (json.has("tagEdits") && !json.isNull("tagEdits")) {
            val objects = json.getJSONObject("tagEdits")
            objects.keys().asSequence().associate { key ->
                (key.toLongOrNull() ?: throw JSONException("identifiant illisible : $key")) to
                    parseTagEdit(objects.getJSONObject(key))
            }
        } else {
            emptyMap()
        }
        val ratings = if (json.has("ratings") && !json.isNull("ratings")) {
            val objects = json.getJSONObject("ratings")
            objects.keys().asSequence().associate { key ->
                (key.toLongOrNull() ?: throw JSONException("identifiant illisible : $key")) to
                    (objects.optIntStrict(key).takeIf { it in 1..Ratings.MAX } ?: throw JSONException("note illisible : $key"))
            }
        } else {
            emptyMap()
        }
        val data = AppData(
            favorites = favorites,
            playlists = playlists,
            appBackground = json.optStringStrict("appBackground"),
            playerBackground = json.optStringStrict("playerBackground"),
            trackBackgrounds = backgrounds,
            albumBackgrounds = albumBackgrounds,
            widgetBackground = json.optStringStrict("widgetBackground"),
            ruleLists = ruleLists,
            tagEdits = tagEdits,
            trashedPlaylists = trashedPlaylists,
            ratings = ratings,
        )
        val unknown = JSONObject()
        json.keys().forEach { key -> if (key !in KNOWN_FIELDS) unknown.put(key, json.get(key)) }
        return Parsed(data, unknown, version)
    }

    /** Fait passer un fichier ancien au format actuel. Version 0 : fichiers d'avant la numérotation. */
    private fun migrate(json: JSONObject, from: Int): JSONObject {
        var current = json
        if (from < 1) {
            // 0 → 1 : même contenu, seul le numéro de version apparaît.
            current = json
        }
        // Prochaine évolution du format : ajouter ici « if (from < 2) { … } ».
        return current
    }

    private fun playlistJson(playlist: Playlist) = JSONObject()
        .put("id", playlist.id)
        .put("name", playlist.name)
        .put("tracks", JSONArray(playlist.trackIds))

    private fun parsePlaylist(json: JSONObject) = Playlist(
        id = json.optStringStrict("id") ?: UUID.randomUUID().toString(),
        name = json.optStringStrict("name") ?: "Liste sans nom",
        trackIds = json.optArray("tracks")?.longs() ?: emptyList(),
    )

    private fun ruleListJson(list: RuleList) = JSONObject()
        .put("id", list.id)
        .put("name", list.name)
        .put("genre", list.genre)
        .put("yearFrom", list.yearFrom)
        .put("yearTo", list.yearTo)
        .put("minSeconds", list.minSeconds)
        .put("maxSeconds", list.maxSeconds)
        .put("folder", list.folder)
        .put("composer", list.composer)
        .put("minRating", list.minRating)

    /** Seuls les champs corrigés sont écrits. */
    private fun tagEditJson(edit: TagEdit) = JSONObject().apply {
        edit.title?.let { put("title", it) }
        edit.artist?.let { put("artist", it) }
        edit.albumArtist?.let { put("albumArtist", it) }
        edit.album?.let { put("album", it) }
        edit.genre?.let { put("genre", it) }
        edit.year?.let { put("year", it) }
        edit.cover?.let { put("cover", it) }
    }

    private fun parseTagEdit(json: JSONObject) = TagEdit(
        title = json.optStringStrict("title"),
        artist = json.optStringStrict("artist"),
        albumArtist = json.optStringStrict("albumArtist"),
        album = json.optStringStrict("album"),
        genre = json.optStringStrict("genre"),
        year = json.optIntStrict("year").takeIf { it != 0 },
        cover = json.optStringStrict("cover"),
    )

    /** Chaque condition est facultative ; présente, elle doit avoir le bon type. */
    private fun parseRuleList(json: JSONObject) = RuleList(
        id = json.optStringStrict("id") ?: UUID.randomUUID().toString(),
        name = json.optStringStrict("name") ?: "Liste sans nom",
        genre = json.optStringStrict("genre").orEmpty(),
        yearFrom = json.optIntStrict("yearFrom"),
        yearTo = json.optIntStrict("yearTo"),
        minSeconds = json.optIntStrict("minSeconds"),
        maxSeconds = json.optIntStrict("maxSeconds"),
        folder = json.optStringStrict("folder").orEmpty(),
        composer = json.optStringStrict("composer").orEmpty(),
        minRating = json.optIntStrict("minRating"),
    )

    private fun JSONObject.optIntStrict(key: String): Int =
        if (!has(key) || isNull(key)) 0 else get(key) as? Int ?: throw JSONException("$key n'est pas un nombre")

    private fun JSONObject.optLongStrict(key: String): Long = if (!has(key) || isNull(key)) {
        0
    } else {
        when (val value = get(key)) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw JSONException("$key n'est pas un nombre")
        }
    }

    /** Champ absent ou null : null. Présent mais d'un autre type : fichier abîmé. */
    private fun JSONObject.optArray(key: String): JSONArray? = if (!has(key) || isNull(key)) null else getJSONArray(key)

    private fun JSONObject.optStringStrict(key: String): String? = if (!has(key) || isNull(key)) null else getStringStrict(key)

    private fun JSONObject.getStringStrict(key: String): String = get(key) as? String ?: throw JSONException("$key n'est pas un texte")

    private fun JSONArray.longs(): List<Long> = List(length()) { index ->
        when (val value = get(index)) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw JSONException("identifiant illisible : $value")
        }
    }

    /** Fichier mis de côté ([setAsideName]) et, si c'est le cas, rétabli depuis la copie précédente. */
    data class Notice(val setAsideName: String?, val restoredFromCopy: Boolean)

    companion object {
        private const val TAG = "OngakuData"
        private const val FILE_NAME = "ongaku.json"
        const val VERSION = 1
        const val MAX_CORRUPT_COPIES = 5
        private val KNOWN_FIELDS = setOf(
            "version", "favorites", "playlists", "appBackground", "playerBackground", "trackBackgrounds",
            "albumBackgrounds", "widgetBackground", "ruleLists", "tagEdits", "trashedPlaylists", "ratings",
        )

        /**
         * Verrou de toute lecture-modification-écriture de ongaku.json : l'interface et la
         * vérification des identifiants ([LibraryIdentity]) peuvent y écrire en même temps.
         */
        val lock = Any()

        private val _pendingNotice = MutableStateFlow<Notice?>(null)

        /** Fichier abîmé mis de côté, pas encore signalé à l'utilisateur ; voir [noticeShown]. */
        val pendingNotice: StateFlow<Notice?> = _pendingNotice.asStateFlow()

        fun noticeShown() {
            _pendingNotice.value = null
        }

        /** Copies abîmées mises de côté, de la plus récente à la plus ancienne. */
        internal fun corruptCopies(dir: File): List<File> = dir.listFiles { candidate -> candidate.name.startsWith("$FILE_NAME.corrupt") }
            .orEmpty()
            .sortedByDescending { it.name }
    }
}
