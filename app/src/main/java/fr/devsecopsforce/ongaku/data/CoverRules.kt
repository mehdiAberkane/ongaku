package fr.devsecopsforce.ongaku.data

import org.json.JSONException
import org.json.JSONObject
import java.net.URLEncoder

/** Un album trouvé sur MusicBrainz. */
data class CoverAlbum(val id: String, val title: String, val artist: String, val year: String, val score: Int)

/** Règles de la recherche de pochettes (ONG-100), sans Android ni réseau. */
object CoverRules {
    const val MAX_IMAGE_BYTES = 5L * 1024 * 1024
    const val MAX_SEARCH_BYTES = 1L * 1024 * 1024

    /** MusicBrainz demande au plus une requête par seconde. */
    const val SEARCH_INTERVAL_MS = 1_100L

    private const val MIN_SCORE = 70
    private val MBID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    /** Seuls le nom de l'album et son artiste (s'il est connu) partent sur le réseau. */
    fun searchUrl(album: String, artist: String): String {
        fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val query = "releasegroup:" + quoted(album) + if (artist.isBlank()) "" else " AND artist:" + quoted(artist)
        return "https://musicbrainz.org/ws/2/release-group/?fmt=json&limit=10&query=" + URLEncoder.encode(query, "UTF-8")
    }

    fun imageUrl(id: String): String = "https://coverartarchive.org/release-group/$id/front-500"

    /** Les albums vraisemblables de la réponse : ceux qui portent exactement ce titre d'abord, puis par score. */
    @Throws(JSONException::class)
    fun parse(json: String, album: String): List<CoverAlbum> {
        val groups = JSONObject(json).getJSONArray("release-groups")
        val found = List(groups.length()) { index ->
            val group = groups.getJSONObject(index)
            val credits = group.optJSONArray("artist-credit")
            CoverAlbum(
                id = group.optString("id"),
                title = group.optString("title"),
                artist = credits?.let { list -> List(list.length()) { list.getJSONObject(it).optString("name") } }.orEmpty()
                    .joinToString(", "),
                year = group.optString("first-release-date").take(4),
                score = group.optInt("score"),
            )
        }
        val wanted = album.searchKey()
        return found.filter { MBID.matches(it.id) && it.score >= MIN_SCORE }
            .sortedWith(compareBy<CoverAlbum> { it.title.searchKey() != wanted }.thenByDescending { it.score })
    }

    /**
     * Les pochettes obtenues parmi les essais. Un échec n'est lancé que si aucune n'a été obtenue :
     * l'écran dit alors que la recherche a échoué, et non qu'il n'y a pas de pochette.
     */
    fun <T : Any> keepFound(results: List<Result<T?>>): List<T> {
        val found = results.mapNotNull { it.getOrNull() }
        if (found.isEmpty()) results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        return found
    }

    /** JPEG ou PNG, d'après les premiers octets : le type annoncé par le serveur ne suffit pas. */
    fun isImage(bytes: ByteArray): Boolean {
        fun starts(vararg head: Int) = bytes.size > head.size && head.indices.all { bytes[it] == head[it].toByte() }
        return starts(0xFF, 0xD8, 0xFF) || starts(0x89, 0x50, 0x4E, 0x47)
    }
}

/** Espace les requêtes d'au moins [intervalMs] : [reserve] rend l'attente avant de partir. */
class RateLimiter(private val intervalMs: Long) {
    private var next = 0L

    @Synchronized
    fun reserve(nowMs: Long): Long {
        val start = maxOf(nowMs, next)
        next = start + intervalMs
        return start - nowMs
    }
}
