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
 * requête. Chaque étape et chaque échec vont dans le journal de débogage, s'il est allumé.
 */
object CoverSearch {
    private const val MAX_CANDIDATES = 4
    private const val MAX_TRIES = 8
    private val userAgent = "Ongaku/${BuildConfig.VERSION_NAME} ( https://github.com/mehdiAberkane/ongaku )"
    private val limiter = RateLimiter(CoverRules.SEARCH_INTERVAL_MS)

    @Throws(IOException::class)
    suspend fun search(context: Context, album: String, artist: String): List<CoverCandidate> = withContext(Dispatchers.IO) {
        if (!PlaybackSettings(context).onlineCovers) return@withContext emptyList()
        fun log(text: String) = DebugLog.add(context, "pochettes : $text")
        log("recherche de « $album » (artiste : ${artist.ifBlank { "inconnu" }})")
        delay(limiter.reserve(SystemClock.elapsedRealtime()))
        val url = CoverRules.searchUrl(album, artist)
        val albums = try {
            val body = NetworkGate.open(url, NetworkPurpose.COVERS, userAgent, accept = "application/json")
                .use { it.readAll(CoverRules.MAX_SEARCH_BYTES) }
            CoverRules.parse(String(body, Charsets.UTF_8), album)
        } catch (e: IOException) {
            log("échec de la recherche sur MusicBrainz : ${describe(e)}")
            throw e
        } catch (e: JSONException) {
            log("réponse illisible de MusicBrainz : ${describe(e)}")
            throw IOException("réponse illisible", e)
        }
        log("${albums.size} album(s) vraisemblable(s)")
        // Les images d'un même lot arrivent en parallèle : une par une, l'attente dépasse la demi-minute.
        val results = mutableListOf<Result<CoverCandidate?>>()
        for (batch in albums.take(MAX_TRIES).chunked(MAX_CANDIDATES)) {
            results += batch.map { candidate -> async { candidate(candidate, ::log) } }.awaitAll()
            if (results.count { it.getOrNull() != null } >= MAX_CANDIDATES) break
        }
        val found = CoverRules.keepFound(results).take(MAX_CANDIDATES)
        log("${found.size} pochette(s) proposée(s)")
        found
    }

    /**
     * La pochette de [album] ; null s'il n'en a pas, ou pas une image acceptable. Un échec est rendu et
     * non lancé : il ne doit pas faire perdre les autres pochettes.
     */
    private fun candidate(album: CoverAlbum, log: (String) -> Unit): Result<CoverCandidate?> {
        val url = CoverRules.imageUrl(album.id)
        val name = "« ${album.title} » (${album.year})"
        return try {
            val bytes = NetworkGate.open(url, NetworkPurpose.COVERS, userAgent)
                .use { it.readAll(CoverRules.MAX_IMAGE_BYTES) }
            if (CoverRules.isImage(bytes)) {
                log("$name : image de ${bytes.size / 1024} Ko")
                Result.success(CoverCandidate(album, bytes))
            } else {
                log("$name : ni JPEG ni PNG, ignorée ($url)")
                Result.success(null)
            }
        } catch (e: HttpStatusException) {
            log("$name : ${describe(e)} ($url)")
            if (e.code == 404) Result.success(null) else Result.failure(e)
        } catch (e: IOException) {
            log("$name : ${describe(e)} ($url)")
            Result.failure(e)
        }
    }

    private fun describe(e: Exception) = "${e.javaClass.simpleName} : ${e.message}"
}
