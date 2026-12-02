package fr.devsecopsforce.ongaku.data

/** Liste supprimée, gardée dans la corbeille : sa place d'origine ([index]) sert à la remettre au même endroit. */
data class TrashedPlaylist(
    val playlist: Playlist,
    val deletedAt: Long,
    val index: Int = 0,
)

/** Corbeille des listes, sans Android : une liste supprimée y reste [RETENTION_MS], puis disparaît. */
object PlaylistTrash {
    const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000

    /** Jours pleins restants avant l'effacement (au moins 1 tant que la liste est là). */
    fun daysLeft(entry: TrashedPlaylist, nowMs: Long): Int {
        val left = entry.deletedAt + RETENTION_MS - nowMs
        return ((left + DAY_MS - 1) / DAY_MS).toInt().coerceIn(1, 30)
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000
}

/** La liste quitte « Mes listes » pour la corbeille ; les listes trop anciennes de la corbeille sont effacées. */
fun AppData.trashPlaylist(id: String, nowMs: Long): AppData {
    val index = playlists.indexOfFirst { it.id == id }
    if (index < 0) return this
    val entry = TrashedPlaylist(playlists[index], deletedAt = nowMs, index = index)
    return copy(
        playlists = playlists.filterIndexed { i, _ -> i != index },
        trashedPlaylists = listOf(entry) + trashedPlaylists.filterNot { it.playlist.id == id },
    ).purgedTrash(nowMs)
}

/**
 * Remet la liste à sa place d'origine (ou à la fin si la liste a raccourci). Si une liste du même
 * nom a été créée entre-temps, la liste rendue prend « Nom (2) » : deux listes ne portent jamais le même nom.
 */
fun AppData.restorePlaylist(id: String): AppData {
    val entry = trashedPlaylists.firstOrNull { it.playlist.id == id } ?: return this
    val restored = entry.playlist.copy(name = PlaylistEdits.uniqueName(playlists, entry.playlist.name))
    val at = entry.index.coerceIn(0, playlists.size)
    return copy(
        playlists = playlists.toMutableList().apply { add(at, restored) },
        trashedPlaylists = trashedPlaylists - entry,
    )
}

/** Efface définitivement une liste de la corbeille, ou toute la corbeille si [id] est null. */
fun AppData.emptyTrash(id: String? = null): AppData =
    copy(trashedPlaylists = if (id == null) emptyList() else trashedPlaylists.filterNot { it.playlist.id == id })

/** Sans les listes de la corbeille plus vieilles que [PlaylistTrash.RETENTION_MS]. */
fun AppData.purgedTrash(nowMs: Long): AppData {
    val kept = trashedPlaylists.filter { nowMs - it.deletedAt < PlaylistTrash.RETENTION_MS }
    return if (kept.size == trashedPlaylists.size) this else copy(trashedPlaylists = kept)
}
