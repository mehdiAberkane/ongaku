package fr.devsecopsforce.ongaku.data

/** Ce pour quoi Ongaku se connecte : chaque usage a sa liste fermée d'adresses. */
enum class NetworkPurpose { UPDATE, COVERS }

/** Adresses que [NetworkGate] accepte, sans Android ni réseau : testables telles quelles. */
object NetworkRules {
    private val COVER_HOSTS = setOf("musicbrainz.org", "coverartarchive.org", "archive.org")

    /**
     * Serveurs de fichiers d'Internet Archive, où Cover Art Archive redirige (« ia801234.us.archive.org »,
     * « dn721806.ca.archive.org »). Pas de « *.archive.org » : seulement ces noms-là.
     */
    private val ARCHIVE_SERVER = Regex("""(ia|dn)\d{1,9}\.(us|ca)\.archive\.org""")

    /** [debugHost] : le faux serveur d'essai des mises à jour, dans la version de débogage seulement. */
    fun isAllowed(url: String, purpose: NetworkPurpose, debugHost: String? = null, allowHttp: Boolean = false): Boolean = when (purpose) {
        NetworkPurpose.UPDATE -> UpdateRules.isAllowedUrl(url, UpdateRules.GITHUB_HOSTS + listOfNotNull(debugHost), allowHttp)
        NetworkPurpose.COVERS -> isCoverUrl(url)
    }

    private fun isCoverUrl(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return false
        val known = host in COVER_HOSTS || ARCHIVE_SERVER.matches(host)
        return known && UpdateRules.isAllowedUrl(url, setOf(host))
    }
}
