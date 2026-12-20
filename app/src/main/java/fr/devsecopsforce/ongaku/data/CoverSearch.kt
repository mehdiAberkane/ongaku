package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.os.SystemClock
import fr.devsecopsforce.ongaku.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException

/** Une pochette proposée, montrée avant d'être gardée. */
class CoverCandidate(val album: CoverAlbum, val image: ByteArray)

/**
 * Cherche des pochettes sur MusicBrainz puis Cover Art Archive (ONG-100). Sans le réglage, aucune
 * requête.
 */
object CoverSearch {
    private const val MAX_CANDIDATES = 4
    private const val MAX_TRIES = 8
    private val userAgent = "Ongaku/${BuildConfig.VERSION_NAME} ( https://github.com/mehdiAberkane/ongaku )"
    private val limiter = RateLimiter(CoverRules.SEARCH_INTERVAL_MS)

    @Throws(IOException::class)
    suspend fun search(context: Context, album: String, artist: String): List<CoverCandidate> = withContext(Dispatchers.IO) {
        if (!PlaybackSettings(context).onlineCovers) return@withContext emptyList()
        delay(limiter.reserve(SystemClock.elapsedRealtime()))
        val url = CoverRules.searchUrl(album, artist)
        val body = NetworkGate.open(url, NetworkPurpose.COVERS, userAgent, accept = "application/json")
            .use { it.readAll(CoverRules.MAX_SEARCH_BYTES) }
        val albums = try {
            CoverRules.parse(String(body, Charsets.UTF_8), album)
        } catch (e: JSONException) {
            throw IOException("réponse illisible", e)
        }
        // Les images d'un même lot arrivent en parallèle : une par une, l'attente dépasse la demi-minute.
        val found = mutableListOf<CoverCandidate>()
        for (batch in albums.take(MAX_TRIES).chunked(MAX_CANDIDATES)) {
            found += batch.map { candidate -> async { image(candidate.id)?.let { CoverCandidate(candidate, it) } } }
                .awaitAll()
                .filterNotNull()
            if (found.size >= MAX_CANDIDATES) break
        }
        found.take(MAX_CANDIDATES)
    }

    /** Null si cet album n'a pas de pochette, ou pas une image acceptable. */
    private fun image(id: String): ByteArray? = try {
        NetworkGate.open(CoverRules.imageUrl(id), NetworkPurpose.COVERS, userAgent)
            .use { it.readAll(CoverRules.MAX_IMAGE_BYTES) }
            .takeIf(CoverRules::isImage)
    } catch (e: HttpStatusException) {
        if (e.code != 404) throw e
        null
    }
}
