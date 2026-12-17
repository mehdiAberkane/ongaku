package fr.devsecopsforce.ongaku.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

/**
 * Les identifiants Android changent d'un téléphone à l'autre : la sauvegarde décrit donc chaque
 * morceau par ses tags, et l'import le retrouve dans la bibliothèque du moment.
 */
object PlaylistBackup {
    private const val FORMAT = "ongaku-backup"

    /** 2 : sauvegarde complète (réglages, écoutes, images), dans une archive ([BackupArchive]). */
    private const val VERSION = 2

    /** Fichiers de préférences emportés : lecture, apparence, filtres, tri, égaliseur. */
    val SETTINGS_FILES = listOf(
        "ongaku_settings",
        "ongaku_appearance",
        "ongaku_library_filter",
        "ongaku_library_sort",
        "ongaku_equalizer",
    )

    /** Ce que la sauvegarde complète ajoute aux listes et à l'historique. */
    data class Extras(
        val playCounts: Map<Long, Int> = emptyMap(),
        val lastPlayed: Map<Long, Long> = emptyMap(),
        /** Préférences par fichier, parmi [SETTINGS_FILES]. */
        val settings: Map<String, Map<String, *>> = emptyMap(),
        /** Chemins des images de fond dans l'archive. */
        val appImage: String? = null,
        val playerImage: String? = null,
        val widgetImage: String? = null,
        val trackImages: Map<Long, String> = emptyMap(),
        /** Image de fond par album : clé de l'album ([AppData.albumBackgrounds]) → chemin dans l'archive. */
        val albumImages: Map<String, String> = emptyMap(),
        /** Pochettes corrigées ([TagEdit.cover]) : chemin dans l'archive. */
        val coverImages: Map<Long, String> = emptyMap(),
    )

    data class Imported(
        val favorites: Set<Long>,
        val playlists: List<Pair<String, List<Long>>>,
        val missingTracks: Int,
        /** Listes par règle : sans morceau, elles se recopient telles quelles. */
        val ruleLists: List<RuleList> = emptyList(),
        /** Historique d'écoute ; l'identifiant vaut 0 pour un morceau absent de ce téléphone. */
        val history: List<Play> = emptyList(),
        val listeningDays: Map<LocalDate, Long> = emptyMap(),
        /** Écoutes par morceau de ce téléphone : nombre et heure de la dernière. */
        val playCounts: Map<Long, Pair<Int, Long>> = emptyMap(),
        val settings: Map<String, Map<String, Any>> = emptyMap(),
        val appImage: String? = null,
        val playerImage: String? = null,
        val widgetImage: String? = null,
        /** Image de fond par morceau de ce téléphone : chemin dans l'archive. */
        val trackImages: Map<Long, String> = emptyMap(),
        /** Corrections par morceau de ce téléphone ; [TagEdit.cover] y est un chemin dans l'archive. */
        val tagEdits: Map<Long, TagEdit> = emptyMap(),
        /** Image de fond par album : clé de l'album → chemin dans l'archive. */
        val albumImages: Map<String, String> = emptyMap(),
        /** Version d'Ongaku qui a écrit la sauvegarde ; null pour une sauvegarde plus ancienne. */
        val appVersion: String? = null,
        /** Morceaux de la sauvegarde absents de ce téléphone, sans doublon (au plus [MAX_LISTED_MISSING]). */
        val missingList: List<MissingTrack> = emptyList(),
        /** Heure de l'écriture de la sauvegarde ; null pour une sauvegarde plus ancienne. */
        val createdAtMs: Long? = null,
        /** Notes par morceau de ce téléphone. */
        val ratings: Map<Long, Int> = emptyMap(),
    )

    /** Un morceau de la sauvegarde que ce téléphone n'a pas : de quoi le recopier. */
    data class MissingTrack(val title: String, val artist: String, val album: String)

    fun serialize(
        data: AppData,
        tracks: List<Track>,
        history: List<Play> = emptyList(),
        listeningDays: Map<LocalDate, Long> = emptyMap(),
        extras: Extras = Extras(),
        /** Version d'Ongaku qui écrit la sauvegarde ; champ facultatif, seulement informatif. */
        appVersion: String? = null,
        /** Heure d'écriture, pour que l'aperçu à l'import date la sauvegarde ; facultative. */
        createdAtMs: Long? = null,
    ): String {
        val byId = tracks.associateBy { it.id }
        fun refs(ids: Iterable<Long>) = JSONArray(ids.mapNotNull(byId::get).map(::toRef))
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .apply { if (appVersion != null) put("appVersion", appVersion) }
            .apply { if (createdAtMs != null) put("createdAt", createdAtMs) }
            .put("favorites", refs(data.favorites))
            .put("ratings", JSONArray(data.ratings.mapNotNull { (id, stars) -> byId[id]?.let { toRef(it).put("stars", stars) } }))
            .put(
                "playlists",
                JSONArray(
                    data.playlists.map {
                        JSONObject().put("name", it.name).put("tracks", refs(it.trackIds))
                    },
                ),
            )
            .put(
                "ruleLists",
                JSONArray(
                    data.ruleLists.map {
                        JSONObject().put("name", it.name).put("genre", it.genre)
                            .put("yearFrom", it.yearFrom).put("yearTo", it.yearTo)
                            .put("minSeconds", it.minSeconds).put("maxSeconds", it.maxSeconds)
                            .put("folder", it.folder)
                            .put("composer", it.composer).put("minRating", it.minRating)
                    },
                ),
            )
            .put("history", historyJson(history, listeningDays))
            .put(
                "playCounts",
                JSONArray(
                    (extras.playCounts.keys + extras.lastPlayed.keys).mapNotNull(byId::get).map { track ->
                        toRef(track).put("count", extras.playCounts[track.id] ?: 0).put("last", extras.lastPlayed[track.id] ?: 0L)
                    },
                ),
            )
            .put(
                "settings",
                JSONObject().apply {
                    extras.settings.filterKeys { it in SETTINGS_FILES }.forEach { (name, values) -> put(name, PrefsCodec.encode(values)) }
                },
            )
            .put(
                "images",
                JSONObject()
                    .put("app", extras.appImage ?: JSONObject.NULL)
                    .put("player", extras.playerImage ?: JSONObject.NULL)
                    .put("widget", extras.widgetImage ?: JSONObject.NULL)
                    .put(
                        "tracks",
                        JSONArray(extras.trackImages.mapNotNull { (id, path) -> byId[id]?.let { toRef(it).put("path", path) } }),
                    )
                    .put(
                        "albums",
                        JSONArray(extras.albumImages.map { (key, path) -> JSONObject().put("key", key).put("path", path) }),
                    ),
            )
            // Les morceaux y sont décrits par les tags de leurs fichiers ([tracks] sans corrections).
            .put(
                "tagEdits",
                JSONArray(
                    data.tagEdits.mapNotNull { (id, edit) ->
                        val track = byId[id] ?: return@mapNotNull null
                        val fields = JSONObject().apply {
                            edit.title?.let { put("title", it) }
                            edit.artist?.let { put("artist", it) }
                            edit.albumArtist?.let { put("albumArtist", it) }
                            edit.album?.let { put("album", it) }
                            edit.genre?.let { put("genre", it) }
                            edit.year?.let { put("year", it) }
                            extras.coverImages[id]?.let { put("cover", it) }
                        }
                        toRef(track).put("edit", fields)
                    },
                ),
            )
            .toString(2)
    }

    /**
     * Forme compacte : chaque morceau écouté est décrit une fois (titre, artiste, album), et chaque
     * écoute ne garde que son heure et le numéro de ce morceau. Des années d'écoute tiennent ainsi
     * sous la limite d'import ([ImportLimits.MAX_BACKUP_BYTES]).
     */
    private fun historyJson(history: List<Play>, days: Map<LocalDate, Long>): JSONObject {
        val index = LinkedHashMap<Triple<String, String, String>, Int>()
        val plays = JSONArray()
        history.forEach { play ->
            val number = index.getOrPut(Triple(play.title, play.artist, play.album)) { index.size }
            plays.put(JSONArray().put(play.timeMs).put(number))
        }
        return JSONObject()
            .put("tracks", JSONArray(index.keys.map { JSONArray().put(it.first).put(it.second).put(it.third) }))
            .put("plays", plays)
            .put("days", JSONObject().apply { days.forEach { (day, ms) -> put(day.toString(), ms) } })
    }

    private fun toRef(track: Track) = JSONObject()
        .put("title", track.title)
        .put("artist", track.artist)
        .put("album", track.album)

    /** Bornes de l'historique importé : un fichier trafiqué ne peut pas le gonfler sans limite. */
    const val MAX_IMPORTED_PLAYS = 200_000
    const val MAX_TAG_LENGTH = 500

    /** Au-delà, les morceaux introuvables ne sont plus listés (le fichier peut être trafiqué). */
    const val MAX_LISTED_MISSING = 5_000

    /** Plus ancienne date plausible pour une écoute (1er janvier 2000). */
    const val MIN_PLAY_TIME_MS = 946_684_800_000L
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** [nowMs] : une écoute datée de plus d'un jour dans le futur est ignorée. */
    @Throws(JSONException::class)
    fun parse(text: String, tracks: List<Track>, nowMs: Long = System.currentTimeMillis()): Imported {
        val root = JSONObject(text)
        if (root.getString("format") != FORMAT) throw JSONException("format inconnu")

        val exact = tracks.associateBy { Triple(it.title.norm(), it.artist.norm(), it.album.norm()) }
        val loose = tracks.associateBy { it.title.norm() to it.artist.norm() }
        // Kanade note le premier nom d'un tag à plusieurs artistes : à défaut, on cherche par ce premier nom.
        val byFirstArtist = tracks.associateBy { it.title.norm() to primaryArtist(it.artist, false).norm() }
        var missing = 0
        val missingRefs = LinkedHashMap<Triple<String, String, String>, MissingTrack>()
        fun noteMissing(ref: JSONObject) {
            if (missingRefs.size >= MAX_LISTED_MISSING) return
            val title = ref.getString("title")
            val artist = ref.getString("artist")
            val album = ref.getString("album")
            missingRefs.getOrPut(Triple(title.norm(), artist.norm(), album.norm())) {
                MissingTrack(title.take(MAX_TAG_LENGTH), artist.take(MAX_TAG_LENGTH), album.take(MAX_TAG_LENGTH))
            }
        }

        fun resolve(array: JSONArray): List<Long> = List(array.length()) { index ->
            val ref = array.getJSONObject(index)
            val title = ref.getString("title").norm()
            val artist = ref.getString("artist").norm()
            val track = exact[Triple(title, artist, ref.getString("album").norm())]
                ?: loose[title to artist]
                ?: byFirstArtist[title to primaryArtist(ref.getString("artist"), false).norm()]
            if (track == null) {
                missing++
                noteMissing(ref)
            }
            track?.id
        }.filterNotNull().distinct()

        val favorites = resolve(root.getJSONArray("favorites")).toSet()
        val playlists = root.getJSONArray("playlists").let { array ->
            List(array.length()) { index ->
                val playlist = array.getJSONObject(index)
                playlist.getString("name") to resolve(playlist.getJSONArray("tracks"))
            }
        }
        // Absent des sauvegardes d'avant les listes par règle.
        val ruleLists = root.optJSONArray("ruleLists")?.let { array ->
            List(array.length()) { index ->
                val rule = array.getJSONObject(index)
                RuleList(
                    id = "",
                    name = rule.getString("name"),
                    genre = rule.optString("genre"),
                    yearFrom = rule.optInt("yearFrom"),
                    yearTo = rule.optInt("yearTo"),
                    minSeconds = rule.optInt("minSeconds"),
                    maxSeconds = rule.optInt("maxSeconds"),
                    folder = rule.optString("folder"),
                    composer = rule.optString("composer"),
                    minRating = rule.optInt("minRating").coerceIn(0, Ratings.MAX),
                )
            }
        }.orEmpty()
        // Absent des sauvegardes d'avant l'historique.
        val historyJson = root.optJSONObject("history")
        // Bornes : textes coupés, écoutes aux dates impossibles ou au morceau inconnu ignorées, et
        // seulement les plus récentes au-delà de MAX_IMPORTED_PLAYS.
        val playTimes = MIN_PLAY_TIME_MS..nowMs + DAY_MS
        val history = historyJson?.let { json ->
            val described = json.getJSONArray("tracks").let { array ->
                List(array.length()) { index ->
                    val entry = array.getJSONArray(index)
                    Triple(
                        entry.getString(0).take(MAX_TAG_LENGTH),
                        entry.getString(1).take(MAX_TAG_LENGTH),
                        entry.getString(2).take(MAX_TAG_LENGTH),
                    )
                }
            }
            json.getJSONArray("plays").let { array ->
                (0 until array.length()).mapNotNull { index ->
                    val entry = array.getJSONArray(index)
                    val time = entry.getLong(0)
                    if (time !in playTimes) return@mapNotNull null
                    val (title, artist, album) = described.getOrNull(entry.getInt(1)) ?: return@mapNotNull null
                    val track = exact[Triple(title.norm(), artist.norm(), album.norm())] ?: loose[title.norm() to artist.norm()]
                    Play(time, track?.id ?: 0L, title, artist, album)
                }
            }.sortedBy { it.timeMs }.takeLast(MAX_IMPORTED_PLAYS)
        }.orEmpty()
        val dayRange = ListeningHistory.dayOf(MIN_PLAY_TIME_MS)..ListeningHistory.dayOf(nowMs + DAY_MS)
        val days = historyJson?.optJSONObject("days")?.let { json ->
            json.keys().asSequence().mapNotNull { key ->
                runCatching { LocalDate.parse(key) to json.getLong(key) }.getOrNull()
                    ?.takeIf { (day, ms) -> day in dayRange && ms in 0..DAY_MS }
            }.toMap()
        }.orEmpty()
        fun trackOf(ref: JSONObject): Track? {
            val title = ref.getString("title").norm()
            val artist = ref.getString("artist").norm()
            val track = exact[Triple(title, artist, ref.getString("album").norm())] ?: loose[title to artist]
            if (track == null) noteMissing(ref)
            return track
        }
        // Absents des sauvegardes d'avant la sauvegarde complète.
        val playCounts = root.optJSONArray("playCounts")?.let { array ->
            buildMap {
                for (index in 0 until array.length()) {
                    val entry = array.getJSONObject(index)
                    val track = trackOf(entry) ?: continue
                    put(track.id, entry.optInt("count") to entry.optLong("last"))
                }
            }
        }.orEmpty()
        // Seuls les réglages connus, du bon type et dans leurs bornes ([SettingsRules]).
        val settings = root.optJSONObject("settings")?.let { json ->
            SettingsRules.sanitize(
                SETTINGS_FILES.mapNotNull { name -> json.optJSONObject(name)?.let { name to PrefsCodec.decode(it) } }.toMap(),
            )
        }.orEmpty()
        val images = root.optJSONObject("images")
        fun imagePath(key: String) = images?.optString(key)?.takeIf { BackupArchive.isSafeImagePath(it) }
        val trackImages = images?.optJSONArray("tracks")?.let { array ->
            buildMap {
                for (index in 0 until array.length()) {
                    val entry = array.getJSONObject(index)
                    val path = entry.optString("path").takeIf { BackupArchive.isSafeImagePath(it) } ?: continue
                    val track = trackOf(entry) ?: continue
                    put(track.id, path)
                }
            }
        }.orEmpty()
        // Absentes des sauvegardes d'avant les images par album.
        val albumImages = images?.optJSONArray("albums")?.let { array ->
            buildMap {
                for (index in 0 until array.length()) {
                    val entry = array.optJSONObject(index) ?: continue
                    val key = entry.optString("key").takeIf { it.startsWith("album:") } ?: continue
                    val path = entry.optString("path").takeIf { BackupArchive.isSafeImagePath(it) } ?: continue
                    put(key, path)
                }
            }
        }.orEmpty()
        // Absentes des sauvegardes d'avant les notes ; une note impossible est ignorée.
        val ratings = root.optJSONArray("ratings")?.let { array ->
            buildMap {
                for (index in 0 until array.length()) {
                    val entry = array.optJSONObject(index) ?: continue
                    val stars = entry.optInt("stars").takeIf { it in 1..Ratings.MAX } ?: continue
                    val track = trackOf(entry) ?: continue
                    put(track.id, stars)
                }
            }
        }.orEmpty()
        // Absentes des sauvegardes d'avant les corrections.
        val tagEdits = root.optJSONArray("tagEdits")?.let { array ->
            buildMap {
                for (index in 0 until array.length()) {
                    val entry = array.getJSONObject(index)
                    val track = trackOf(entry) ?: continue
                    val fields = entry.optJSONObject("edit") ?: continue
                    fun text(key: String) = if (fields.has(key)) fields.getString(key) else null
                    val edit = TagEdit(
                        title = text("title"),
                        artist = text("artist"),
                        albumArtist = text("albumArtist"),
                        album = text("album"),
                        genre = text("genre"),
                        year = fields.optInt("year").takeIf { it in 1..9999 },
                        cover = text("cover")?.takeIf { BackupArchive.isSafeImagePath(it) },
                    )
                    if (!edit.isEmpty) put(track.id, edit)
                }
            }
        }.orEmpty()
        return Imported(
            favorites, playlists, missing, ruleLists, history, days,
            playCounts, settings, imagePath("app"), imagePath("player"), imagePath("widget"), trackImages, tagEdits,
            albumImages,
            root.optString("appVersion").ifBlank { null },
            missingRefs.values.toList(),
            root.optLong("createdAt").takeIf { it > 0 },
            ratings,
        )
    }

    /**
     * Ajoute la sauvegarde à l'existant sans rien effacer : une liste du même nom (sans tenir compte
     * de la casse ni des espaces autour) reçoit les morceaux qui lui manquent, les autres sont créées.
     */
    fun merge(data: AppData, imported: Imported, newId: () -> String): AppData {
        val playlists = data.playlists.toMutableList()
        imported.playlists.forEach { (name, ids) ->
            val index = playlists.indexOfFirst { it.name.trim().equals(name.trim(), ignoreCase = true) }
            if (index >= 0) {
                playlists[index] = playlists[index].let {
                    it.copy(trackIds = (it.trackIds + ids).distinct())
                }
            } else {
                playlists += Playlist(newId(), name.trim(), ids)
            }
        }
        // Une liste par règle du même nom existe déjà : on la garde telle quelle.
        val ruleLists = data.ruleLists + imported.ruleLists
            .filter { rule -> data.ruleLists.none { it.name.trim().equals(rule.name.trim(), ignoreCase = true) } }
            .map { it.copy(id = newId(), name = it.name.trim()) }
        // Une note déjà donnée sur ce téléphone n'est pas remplacée.
        return data.copy(
            favorites = data.favorites + imported.favorites,
            playlists = playlists,
            ruleLists = ruleLists,
            ratings = imported.ratings + data.ratings,
        )
    }

    /**
     * Images de fond de la sauvegarde, déjà copiées ([saved] : chemin dans l'archive → nom du
     * fichier enregistré) : elles ne prennent que les places libres, sans jamais remplacer une image
     * déjà choisie sur ce téléphone.
     */
    fun mergeImages(data: AppData, imported: Imported, saved: Map<String, String>): AppData = mergeImagesInto(data, imported, saved)

    /** Images de la sauvegarde qui trouveront une place libre : seules celles-ci sont copiées. */
    fun neededImages(data: AppData, imported: Imported): Set<String> = buildSet {
        if (data.appBackground == null) imported.appImage?.let(::add)
        if (data.playerBackground == null) imported.playerImage?.let(::add)
        if (data.widgetBackground == null) imported.widgetImage?.let(::add)
        imported.trackImages.forEach { (id, path) -> if (id !in data.trackBackgrounds) add(path) }
        imported.albumImages.forEach { (key, path) -> if (key !in data.albumBackgrounds) add(path) }
        imported.tagEdits.forEach { (id, edit) -> if (id !in data.tagEdits) edit.cover?.let(::add) }
    }

    private fun mergeImagesInto(data: AppData, imported: Imported, saved: Map<String, String>): AppData {
        fun pick(current: String?, path: String?) = current ?: path?.let(saved::get)
        val tracks = data.trackBackgrounds.toMutableMap()
        imported.trackImages.forEach { (id, path) -> if (id !in tracks) saved[path]?.let { tracks[id] = it } }
        val albums = data.albumBackgrounds.toMutableMap()
        imported.albumImages.forEach { (key, path) -> if (key !in albums) saved[path]?.let { albums[key] = it } }
        // Corrections : seulement pour les morceaux qui n'en ont pas déjà sur ce téléphone.
        val edits = data.tagEdits.toMutableMap()
        imported.tagEdits.forEach { (id, edit) ->
            if (id in edits) return@forEach
            val withCover = edit.copy(cover = edit.cover?.let(saved::get))
            if (!withCover.isEmpty) edits[id] = withCover
        }
        return data.copy(
            tagEdits = edits,
            appBackground = pick(data.appBackground, imported.appImage),
            playerBackground = pick(data.playerBackground, imported.playerImage),
            widgetBackground = pick(data.widgetBackground, imported.widgetImage),
            trackBackgrounds = tracks,
            albumBackgrounds = albums,
        )
    }

    private fun String.norm() = trim().lowercase()
}
