package fr.devsecopsforce.ongaku.data

/**
 * Données une fois des morceaux mis à la corbeille d'Android depuis Ongaku : ils quittent les
 * favoris, les listes, les images et les corrections par morceau. Contrairement à un fichier disparu sans qu'on le
 * sache, ils ne sont pas gardés de côté comme introuvables (voir [LibraryIdentity.ignore]).
 */
fun AppData.withoutTracks(ids: Set<Long>): AppData {
    if (ids.isEmpty()) return this
    return copy(
        favorites = favorites - ids,
        playlists = playlists.map { playlist ->
            if (playlist.trackIds.any { it in ids }) playlist.copy(trackIds = playlist.trackIds.filterNot { it in ids }) else playlist
        },
        trackBackgrounds = trackBackgrounds - ids,
        tagEdits = tagEdits - ids,
    )
}
