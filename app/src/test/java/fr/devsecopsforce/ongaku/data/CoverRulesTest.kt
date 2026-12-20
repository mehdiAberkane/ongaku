package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.URLDecoder

@RunWith(RobolectricTestRunner::class)
class CoverRulesTest {

    private fun group(n: Int, title: String, score: Int, id: String = "00000000-0000-0000-0000-00000000000$n") =
        """{"id":"$id","title":"$title","score":$score,"first-release-date":"2001-02-26","artist-credit":[{"name":"Daft Punk"}]}"""

    @Test
    fun `le titre exact passe devant, les résultats peu sûrs ou mal formés sont écartés`() {
        val json = """{"release-groups":[""" + listOf(
            group(1, "Discovery Remixes", 100),
            group(2, "discovery", 90),
            group(3, "Discovery", 40),
            group(4, "Discovery", 99, id = "../../x"),
        ).joinToString(",") + "]}"

        val found = CoverRules.parse(json, "Discovery")

        assertEquals(listOf("discovery", "Discovery Remixes"), found.map { it.title })
        assertEquals("Daft Punk", found.first().artist)
        assertEquals("2001", found.first().year)
    }

    @Test
    fun `la recherche n'envoie que l'album et l'artiste, guillemets protégés`() {
        val url = CoverRules.searchUrl("Le \"Grand\" album", "AC/DC")
        assertTrue(url.startsWith("https://musicbrainz.org/ws/2/release-group/?"))
        assertEquals(
            """releasegroup:"Le \"Grand\" album" AND artist:"AC/DC"""",
            URLDecoder.decode(url.substringAfter("query="), "UTF-8"),
        )
        assertFalse(CoverRules.searchUrl("Album", "").contains("artist"))
    }

    @Test
    fun `seules les images JPEG et PNG sont acceptées`() {
        assertTrue(CoverRules.isImage(byteArrayOf(-1, -40, -1, 0)))
        assertTrue(CoverRules.isImage(byteArrayOf(-119, 80, 78, 71, 0)))
        assertFalse(CoverRules.isImage("<html>".toByteArray()))
        assertFalse(CoverRules.isImage(ByteArray(0)))
    }

    @Test
    fun `les requêtes sont espacées`() {
        val limiter = RateLimiter(1_100)
        assertEquals(0, limiter.reserve(5_000))
        assertEquals(1_100, limiter.reserve(5_000))
        assertEquals(1_200, limiter.reserve(6_000))
        assertEquals(0, limiter.reserve(20_000))
    }

    @Test
    fun `une pochette en échec n'écarte pas les autres`() {
        val results = listOf(Result.failure(IOException("réponse 503")), Result.success(null), Result.success("image"))

        assertEquals(listOf("image"), CoverRules.keepFound(results))
    }

    @Test
    fun `sans aucune pochette, l'échec est lancé, et pas d'échec sans erreur`() {
        val failed = listOf<Result<String?>>(Result.success(null), Result.failure(IOException("réponse 503")))

        assertThrows(IOException::class.java) { CoverRules.keepFound(failed) }
        assertEquals(emptyList<String>(), CoverRules.keepFound(listOf(Result.success<String?>(null))))
    }
}
