package fr.devsecopsforce.ongaku.data

/**
 * Santé de la bibliothèque : ce qui mérite d'être rangé ou corrigé. Rien ici ne modifie un fichier ;
 * ce sont des listes à lire. Les morceaux sont ceux qu'Ongaku affiche : une correction de tags
 * ([TagEdits]) a déjà été appliquée, donc un morceau corrigé n'est plus signalé.
 */
object LibraryHealth {
    /** Deux fichiers dont les durées diffèrent de moins que cela peuvent être le même morceau. */
    const val DURATION_TOLERANCE_MS = 3_000L

    /** Tag manquant d'un morceau. */
    enum class MissingTag { TITLE, ARTIST, ALBUM }

    fun missingTags(track: Track): List<MissingTag> = buildList {
        if (track.titleMissing) add(MissingTag.TITLE)
        if (track.artistMissing) add(MissingTag.ARTIST)
        if (track.albumMissing) add(MissingTag.ALBUM)
    }

    /** Morceaux qui n'ont pas leur titre, leur artiste ou leur album, rangés par dossier puis par titre. */
    fun withMissingTags(tracks: List<Track>): List<Track> = tracks
        .filter { missingTags(it).isNotEmpty() }
        .sortedWith(compareBy({ it.folder.searchKey() }, { it.relativePath.searchKey() }))

    /**
     * Doublons probables : même titre et même artiste (sans tenir compte de la casse, des accents ni
     * d'un « feat. »), à des durées proches. Les morceaux sans titre ou sans artiste ne sont pas
     * comparés : « Sans titre » par « Artiste inconnu » les rapprocherait tous. Chaque groupe a au
     * moins deux morceaux, rangés par dossier ; les groupes se suivent par titre.
     */
    fun duplicates(tracks: List<Track>): List<List<Track>> = tracks
        .filter { !it.titleMissing && !it.artistMissing }
        .groupBy { it.title.searchKey() to primaryArtist(it.artist, mergeFeaturing = true).searchKey() }
        .toSortedMap(compareBy<Pair<String, String>>({ it.first }, { it.second }))
        .values
        .flatMap(::closeInDuration)
        .map { group -> group.sortedWith(compareBy({ it.folder.searchKey() }, { it.relativePath.searchKey() })) }

    /** Les morceaux d'un même titre et artiste, découpés en groupes de durées proches ; seuls ceux de deux morceaux ou plus restent. */
    private fun closeInDuration(sameName: List<Track>): List<List<Track>> {
        if (sameName.size < 2) return emptyList()
        val groups = mutableListOf<MutableList<Track>>()
        sameName.sortedBy { it.durationMs }.forEach { track ->
            val last = groups.lastOrNull()
            if (last != null && track.durationMs - last.first().durationMs <= DURATION_TOLERANCE_MS) {
                last += track
            } else {
                groups += mutableListOf(track)
            }
        }
        return groups.filter { it.size >= 2 }
    }

    /** Les morceaux de [duplicates], à plat, dans l'ordre des groupes. */
    fun duplicateTracks(tracks: List<Track>): List<Track> = duplicates(tracks).flatten()

    /** Albums dont aucun morceau n'a de pochette ([hasCover] vrai) : un album par pochette absente. */
    fun albumsWithoutCover(albums: List<TrackGroup>, hasCover: (TrackGroup) -> Boolean): List<TrackGroup> = albums.filter { !hasCover(it) }

    /** Morceaux que le lecteur n'a pas pu lire, encore dans la bibliothèque, rangés par dossier. */
    fun unreadable(tracks: List<Track>, failedIds: Set<Long>): List<Track> = tracks
        .filter { it.id in failedIds }
        .sortedWith(compareBy({ it.folder.searchKey() }, { it.relativePath.searchKey() }))
}
