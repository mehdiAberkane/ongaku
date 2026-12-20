package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NetworkRulesTest {

    private fun covers(url: String) = NetworkRules.isAllowed(url, NetworkPurpose.COVERS)

    @Test
    fun `les adresses des pochettes et leurs redirections sont acceptées`() {
        assertTrue(covers("https://musicbrainz.org/ws/2/release-group/?fmt=json"))
        assertTrue(covers("https://coverartarchive.org/release-group/x/front-500"))
        assertTrue(covers("https://archive.org/download/mbid-x/x.jpg"))
        assertTrue(covers("https://dn721806.ca.archive.org/0/items/x/x.jpg"))
        assertTrue(covers("https://ia800505.us.archive.org/0/items/x/x.jpg"))
    }

    @Test
    fun `toute autre adresse est refusée`() {
        assertFalse(covers("http://musicbrainz.org/ws/2/"))
        assertFalse(covers("https://musicbrainz.org.evil.com/"))
        assertFalse(covers("https://evil.com/?u=https://musicbrainz.org"))
        assertFalse(covers("https://musicbrainz.org@evil.com/"))
        assertFalse(covers("https://user@musicbrainz.org/"))
        assertFalse(covers("https://web.archive.org/x"))
        assertFalse(covers("https://ia1.us.archive.org.evil.com/x"))
        assertFalse(covers("https://api.github.com/"))
        assertFalse(covers("pas une adresse"))
    }

    @Test
    fun `les mises à jour ne vont que chez GitHub`() {
        assertTrue(NetworkRules.isAllowed("https://api.github.com/x", NetworkPurpose.UPDATE))
        assertFalse(NetworkRules.isAllowed("https://musicbrainz.org/", NetworkPurpose.UPDATE))
        assertFalse(NetworkRules.isAllowed("http://api.github.com/x", NetworkPurpose.UPDATE))
    }

    @Test
    fun `seul NetworkGate ouvre des connexions`() {
        val forbidden = Regex(
            """openConnection|openStream\(|HttpsURLConnection|okhttp|java\.net\.(Socket|URL\b)|SSLSocket|DownloadManager|WebView\(|android\.webkit""",
        )
        val sources = File("src/main/java").walk().filter { it.extension == "kt" || it.extension == "java" }.toList()
        assertTrue("sources introuvables", sources.size > 50)
        val offenders = sources.filter { it.name != "NetworkGate.kt" && forbidden.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("connexion hors de NetworkGate : $offenders", offenders.isEmpty())
    }
}
