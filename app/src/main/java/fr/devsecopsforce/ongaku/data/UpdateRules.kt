package fr.devsecopsforce.ongaku.data

import org.json.JSONException
import org.json.JSONObject
import java.net.URI

/** Dernière release publiée sur GitHub : version, notes, page, APK et son empreinte. */
data class AppRelease(
    val version: String,
    val notes: String,
    val pageUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256Url: String,
)

/** Règles des mises à jour, sans Android ni réseau : testables telles quelles. */
object UpdateRules {
    const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    /** Un APK plus gros n'est pas téléchargé : ce ne peut pas être Ongaku. */
    const val MAX_APK_BYTES = 100L * 1024 * 1024

    /** Réponse de l'API au-delà de laquelle on abandonne. */
    const val MAX_API_BYTES = 1L * 1024 * 1024

    /** Aucune installation demandée : identifiant qu'Android ne donne à aucune session. */
    const val NO_SESSION = -1

    /** Un résultat d'installation n'est pris en compte que pour la session qu'Ongaku attend. */
    fun isCurrentSession(received: Int, expected: Int): Boolean = expected != NO_SESSION && received == expected

    /** Adresses de GitHub autorisées : l'API, la page des releases et ses redirections de téléchargement. */
    val GITHUB_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    /** La page des releases d'Ongaku. */
    const val RELEASES_PAGE = "https://github.com/mehdiAberkane/ongaku/releases"

    /** La page à ouvrir pour une release : [url] si elle est bien chez GitHub, sinon [RELEASES_PAGE]. */
    fun pageToOpen(url: String): String = url.takeIf { isAllowedUrl(it, GITHUB_HOSTS) } ?: RELEASES_PAGE

    /** « v1.2.3 » ou « 1.2.3 » → [1, 2, 3] ; null si ce n'est pas une version de cette forme. */
    fun parseVersion(text: String): List<Int>? {
        val parts = text.trim().removePrefix("v").split('.')
        if (parts.size != 3) return null
        return parts.map { part -> part.takeIf { it.isNotEmpty() && it.all(Char::isDigit) && it.length <= 6 }?.toInt() ?: return null }
    }

    /** [candidate] est strictement plus récente que [installed]. Une version illisible ne l'est jamais. */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = parseVersion(candidate) ?: return false
        val b = parseVersion(installed) ?: return true
        for (i in 0 until 3) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    /**
     * Réponse de « releases/latest ». Null si la release est un brouillon, une préversion, ou s'il ne
     * s'y trouve pas exactement un APK « ongaku-….apk » accompagné de son fichier « .sha256 » : sans
     * empreinte publiée, rien n'est installé.
     */
    @Throws(JSONException::class)
    fun parseRelease(json: String): AppRelease? {
        val root = JSONObject(json)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null
        val tag = root.getString("tag_name")
        if (parseVersion(tag) == null) return null
        val assets = root.optJSONArray("assets") ?: return null
        val files = List(assets.length()) { assets.getJSONObject(it) }
        val apks = files.filter { APK_NAME.matches(it.optString("name")) }
        val apk = apks.singleOrNull() ?: return null
        val apkName = apk.getString("name")
        val sha = files.firstOrNull { it.optString("name") == "$apkName.sha256" } ?: return null
        return AppRelease(
            version = tag.removePrefix("v"),
            notes = root.optString("body").takeUnless { root.isNull("body") }.orEmpty().trim(),
            pageUrl = root.optString("html_url"),
            apkName = apkName,
            apkUrl = apk.getString("browser_download_url"),
            apkSize = apk.optLong("size"),
            sha256Url = sha.getString("browser_download_url"),
        )
    }

    /** Contenu d'un fichier « empreinte  nom » (format de sha256sum) : l'empreinte de [fileName], en minuscules. */
    fun parseSha256(text: String, fileName: String): String? = text.lineSequence()
        .map { it.trim() }
        .mapNotNull { line ->
            val hash = line.substringBefore(' ').lowercase()
            val name = line.substringAfter(' ', "").trim().removePrefix("*")
            hash.takeIf { HEX_64.matches(it) && name == fileName }
        }
        .firstOrNull()

    /**
     * Adresse qu'Ongaku accepte de contacter : HTTPS vers [hosts] seulement. [allowHttp] ne sert
     * qu'aux essais de la version de débogage (faux serveur sur l'ordinateur).
     */
    fun isAllowedUrl(url: String, hosts: Set<String>, allowHttp: Boolean = false): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val schemeOk = uri.scheme == "https" || (allowHttp && uri.scheme == "http")
        return schemeOk && uri.userInfo == null && uri.host?.lowercase() in hosts
    }

    /** Vérification automatique due : activée, et la dernière date d'au moins un jour (ou d'une heure future). */
    fun autoCheckDue(enabled: Boolean, lastCheckMs: Long, nowMs: Long): Boolean =
        enabled && (nowMs - lastCheckMs >= CHECK_INTERVAL_MS || nowMs < lastCheckMs)

    private val APK_NAME = Regex("""ongaku-[0-9A-Za-z.\-]+\.apk""")
    private val HEX_64 = Regex("[0-9a-f]{64}")
}
