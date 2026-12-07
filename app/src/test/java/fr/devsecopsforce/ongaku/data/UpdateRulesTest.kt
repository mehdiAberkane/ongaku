package fr.devsecopsforce.ongaku.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateRulesTest {

    private val hash = "a".repeat(64)

    @Test
    fun `une page de release hors de GitHub n'est jamais ouverte`() {
        val page = "https://github.com/mehdiAberkane/ongaku/releases/tag/v0.4.1"
        assertEquals(page, UpdateRules.pageToOpen(page))
        listOf("https://exemple.test/ongaku", "http://github.com/x", "intent://x#Intent;end", "https://github.com@exemple.test/", "")
            .forEach { assertEquals(UpdateRules.RELEASES_PAGE, UpdateRules.pageToOpen(it)) }
    }

    private fun asset(name: String, size: Long = 10) = JSONObject()
        .put("name", name)
        .put("size", size)
        .put("browser_download_url", "https://github.com/mehdiAberkane/ongaku/releases/download/v0.3.0/$name")

    private fun release(vararg assets: JSONObject, tag: String = "v0.3.0") = JSONObject()
        .put("tag_name", tag)
        .put("draft", false)
        .put("prerelease", false)
        .put("body", "  Nouveautés  ")
        .put("html_url", "https://github.com/mehdiAberkane/ongaku/releases/tag/$tag")
        .put("assets", JSONArray(assets.toList()))
        .toString()

    @Test
    fun `comparaison des versions`() {
        assertEquals(listOf(1, 2, 3), UpdateRules.parseVersion("v1.2.3"))
        assertNull(UpdateRules.parseVersion("1.2"))
        assertNull(UpdateRules.parseVersion("1.2.3-beta"))
        assertTrue(UpdateRules.isNewer("v0.10.0", "0.9.9"))
        assertTrue(UpdateRules.isNewer("1.0.0", "0.99.99"))
        assertFalse(UpdateRules.isNewer("0.2.0", "0.2.0"))
        assertFalse(UpdateRules.isNewer("0.1.9", "0.2.0"))
        assertFalse(UpdateRules.isNewer("n'importe quoi", "0.2.0"))
    }

    @Test
    fun `release lue avec son APK et son empreinte`() {
        val parsed = UpdateRules.parseRelease(release(asset("ongaku-0.3.0.apk", 5_000_000), asset("ongaku-0.3.0.apk.sha256")))
        assertEquals(
            AppRelease(
                version = "0.3.0",
                notes = "Nouveautés",
                pageUrl = "https://github.com/mehdiAberkane/ongaku/releases/tag/v0.3.0",
                apkName = "ongaku-0.3.0.apk",
                apkUrl = "https://github.com/mehdiAberkane/ongaku/releases/download/v0.3.0/ongaku-0.3.0.apk",
                apkSize = 5_000_000,
                sha256Url = "https://github.com/mehdiAberkane/ongaku/releases/download/v0.3.0/ongaku-0.3.0.apk.sha256",
            ),
            parsed,
        )
    }

    @Test
    fun `sans empreinte, avec deux APK ou en préversion, rien n'est proposé`() {
        assertNull(UpdateRules.parseRelease(release(asset("ongaku-0.3.0.apk"))))
        assertNull(
            UpdateRules.parseRelease(
                release(asset("ongaku-0.3.0.apk"), asset("ongaku-autre.apk"), asset("ongaku-0.3.0.apk.sha256")),
            ),
        )
        assertNull(UpdateRules.parseRelease(release(asset("autre.apk"), asset("autre.apk.sha256"))))
        assertNull(UpdateRules.parseRelease(release(asset("ongaku-1.apk"), asset("ongaku-1.apk.sha256"), tag = "nightly")))
        val pre = JSONObject(release(asset("ongaku-0.3.0.apk"), asset("ongaku-0.3.0.apk.sha256"))).put("prerelease", true)
        assertNull(UpdateRules.parseRelease(pre.toString()))
    }

    @Test
    fun `empreinte au format de sha256sum`() {
        assertEquals(hash, UpdateRules.parseSha256("${hash.uppercase()}  ongaku-0.3.0.apk\n", "ongaku-0.3.0.apk"))
        assertEquals(hash, UpdateRules.parseSha256("$hash *ongaku-0.3.0.apk", "ongaku-0.3.0.apk"))
        assertNull(UpdateRules.parseSha256("$hash  autre.apk", "ongaku-0.3.0.apk"))
        assertNull(UpdateRules.parseSha256("abc  ongaku-0.3.0.apk", "ongaku-0.3.0.apk"))
        assertNull(UpdateRules.parseSha256("", "ongaku-0.3.0.apk"))
    }

    @Test
    fun `seules les adresses HTTPS de GitHub sont contactées`() {
        val hosts = UpdateRules.GITHUB_HOSTS
        assertTrue(UpdateRules.isAllowedUrl("https://api.github.com/repos/x/y/releases/latest", hosts))
        assertTrue(UpdateRules.isAllowedUrl("https://release-assets.githubusercontent.com/a?b=c", hosts))
        assertFalse(UpdateRules.isAllowedUrl("http://github.com/x", hosts))
        assertFalse(UpdateRules.isAllowedUrl("https://github.com.example.org/x", hosts))
        assertFalse(UpdateRules.isAllowedUrl("https://evil@github.com/x", hosts))
        assertFalse(UpdateRules.isAllowedUrl("file:///sdcard/x.apk", hosts))
        assertFalse(UpdateRules.isAllowedUrl("pas une adresse", hosts))
        // Version de débogage seulement : faux serveur en clair.
        assertTrue(UpdateRules.isAllowedUrl("http://10.0.2.2:8000/latest", hosts + "10.0.2.2", allowHttp = true))
    }

    @Test
    fun `vérification automatique au plus une fois par jour`() {
        val day = UpdateRules.CHECK_INTERVAL_MS
        assertTrue(UpdateRules.autoCheckDue(enabled = true, lastCheckMs = 0, nowMs = day))
        assertFalse(UpdateRules.autoCheckDue(enabled = true, lastCheckMs = day, nowMs = day + day - 1))
        assertFalse(UpdateRules.autoCheckDue(enabled = false, lastCheckMs = 0, nowMs = 10 * day))
        // Horloge revenue en arrière : on vérifie plutôt que d'attendre indéfiniment.
        assertTrue(UpdateRules.autoCheckDue(enabled = true, lastCheckMs = 10 * day, nowMs = day))
    }

    @Test
    fun `un résultat d'installation ne compte que pour la session attendue`() {
        assertTrue(UpdateRules.isCurrentSession(received = 42, expected = 42))
        assertFalse(UpdateRules.isCurrentSession(received = 41, expected = 42))
        // Aucune installation en cours, ou résultat sans numéro de session.
        assertFalse(UpdateRules.isCurrentSession(received = 42, expected = UpdateRules.NO_SESSION))
        assertFalse(UpdateRules.isCurrentSession(UpdateRules.NO_SESSION, UpdateRules.NO_SESSION))
    }
}
