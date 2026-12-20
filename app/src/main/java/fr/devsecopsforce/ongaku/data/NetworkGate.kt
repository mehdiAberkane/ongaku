package fr.devsecopsforce.ongaku.data

import fr.devsecopsforce.ongaku.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/** Le serveur a répondu autre chose que « 200 ». */
class HttpStatusException(val code: Int, url: String) : IOException("réponse $code de $url")

/**
 * La seule porte de sortie d'Ongaku vers Internet (ONG-100) : un test interdit d'ouvrir une connexion
 * ailleurs. Chaque adresse, y compris celle de chaque redirection (suivie à la main), doit être dans la
 * liste de son usage ([NetworkRules]). Aucun cookie, délais courts.
 */
object NetworkGate {
    private const val MAX_REDIRECTS = 5

    class Response(private val connection: HttpURLConnection, val input: InputStream) : AutoCloseable {
        val contentLength: Long get() = connection.contentLengthLong

        /** Le contenu entier, refusé au-delà de [maxBytes]. */
        @Throws(IOException::class)
        fun readAll(maxBytes: Long): ByteArray {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > maxBytes) throw IOException("réponse trop longue")
            }
            return out.toByteArray()
        }

        override fun close() {
            runCatching { input.close() }
            connection.disconnect()
        }
    }

    private val debugUpdateHost: String? by lazy {
        if (BuildConfig.DEBUG) runCatching { URI(BuildConfig.UPDATE_API).host }.getOrNull() else null
    }

    @Throws(IOException::class)
    fun open(url: String, purpose: NetworkPurpose, userAgent: String, accept: String = "*/*"): Response {
        var current = url
        repeat(MAX_REDIRECTS) {
            if (!NetworkRules.isAllowed(current, purpose, debugUpdateHost, allowHttp = BuildConfig.DEBUG)) {
                throw IOException("adresse refusée : $current")
            }
            // Le même analyseur que la vérification ci-dessus.
            val connection = URI(current).toURL().openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("User-Agent", userAgent)
            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                throw IOException("${e.javaClass.simpleName} sur $current : ${e.message}", e)
            }
            if (code in 300..399) {
                val location = connection.getHeaderField("Location") ?: throw IOException("redirection sans adresse")
                connection.disconnect()
                current = try {
                    URI(current).resolve(location).toString()
                } catch (e: IllegalArgumentException) {
                    throw IOException("redirection illisible", e)
                }
                return@repeat
            }
            if (code != HttpURLConnection.HTTP_OK) {
                connection.disconnect()
                throw HttpStatusException(code, current)
            }
            return Response(connection, connection.inputStream)
        }
        throw IOException("trop de redirections")
    }
}
