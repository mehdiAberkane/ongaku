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
        trashedPlaylists = trashedPlaylists.map { entry ->
            if (entry.playlist.trackIds.any { it in ids }) {
                entry.copy(playlist = entry.playlist.copy(trackIds = entry.playlist.trackIds.filterNot { it in ids }))
            } else {
                entry
            }
        },
        trackBackgrounds = trackBackgrounds - ids,
        tagEdits = tagEdits - ids,
        ratings = ratings - ids,
    )
}
