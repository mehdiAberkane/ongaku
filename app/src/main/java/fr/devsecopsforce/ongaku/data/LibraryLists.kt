package fr.devsecopsforce.ongaku.data

import android.net.Uri

/** Ce qui décide du contenu des listes de la bibliothèque, en plus des morceaux. */
data class ListOptions(
    val trackSort: TrackSort,
    val albumSort: AlbumSort,
    val mergeFeaturing: Boolean,
    /** Image choisie dans Ongaku pour un album : clé de l'album vers adresse. */
    val albumImages: Map<String, Uri> = emptyMap(),
    /** Écoutes, seulement si le tri des titres porte sur elles : sinon elles ne relancent rien. */
    val plays: Map<Long, Int> = emptyMap(),
    /** Genres et décennies : calculés à partir du moment où on les ouvre. */
    val collections: Boolean = false,
)

/** Noms des groupes de genres et de décennies. */
class CollectionTitles(val unknownGenre: String, val unknownYear: String, val decade: (Int) -> String)

/**
 * Les listes de l'écran principal : titres triés, albums, artistes, dossiers, genres, décennies.
 * Longues à calculer sur une grande bibliothèque, elles le sont hors du fil principal ([build]).
 */
class LibraryLists private constructor(
    val tracks: List<Track>,
    val options: ListOptions,
    val sortedTracks: List<Track>,
    /** Albums avec la pochette de leurs fichiers. */
    val albumGroups: List<TrackGroup>,
    /** Les mêmes avec l'image choisie pour eux, triés par nom. */
    val albums: List<TrackGroup>,
    val sortedAlbums: List<TrackGroup>,
    /** Clé de l'album ([TrackGroup.key]) de chaque morceau. */
    val albumKeys: Map<Long, String>,
    val artists: List<TrackGroup>,
    val folderRoot: FolderTree.View,
    /** Null tant qu'ils ne sont pas demandés ([ListOptions.collections]). */
    val genres: List<TrackGroup>?,
    val decades: List<TrackGroup>?,
    /** Index par lettre ([letterPositions]) ; null quand la liste n'est pas rangée par ordre alphabétique. */
    val trackLetters: List<Pair<Char, Int>>?,
    val albumLetters: List<Pair<Char, Int>>?,
    val artistLetters: List<Pair<Char, Int>>,
) {
    companion object {
        /** Reprend de [previous] tout ce qui ne change pas : seul le reste est recalculé. */
        fun build(tracks: List<Track>, options: ListOptions, titles: CollectionTitles, previous: LibraryLists? = null): LibraryLists {
            val same = previous?.takeIf { it.tracks === tracks }
            val before = same?.options

            val sortedTracks = same?.takeIf { before?.trackSort == options.trackSort && before.plays == options.plays }
                ?.sortedTracks ?: tracks.sorted(options.trackSort, options.plays)
            val albumGroups = same?.albumGroups ?: tracks.albums()
            val sameImages = same?.takeIf { before?.albumImages == options.albumImages }
            val albums = sameImages?.albums ?: albumGroups.withAlbumImages(options.albumImages)
            val sortedAlbums = sameImages?.takeIf { before?.albumSort == options.albumSort }
                ?.sortedAlbums ?: albums.sorted(options.albumSort)
            val artists = same?.takeIf { before?.mergeFeaturing == options.mergeFeaturing }?.artists
                ?: tracks.artists(options.mergeFeaturing)
            return LibraryLists(
                tracks = tracks,
                options = options,
                sortedTracks = sortedTracks,
                albumGroups = albumGroups,
                albums = albums,
                sortedAlbums = sortedAlbums,
                albumKeys = same?.albumKeys ?: albumGroups.flatMap { album -> album.tracks.map { it.id to album.key } }.toMap(),
                artists = artists,
                folderRoot = same?.folderRoot ?: FolderTree.view(tracks, ""),
                genres = same?.genres ?: if (options.collections) tracks.genres(titles.unknownGenre) else null,
                decades = same?.decades ?: if (options.collections) tracks.decades(titles.decade, titles.unknownYear) else null,
                trackLetters = if (same != null && same.sortedTracks === sortedTracks) {
                    same.trackLetters
                } else {
                    options.trackSort.takeIf { it.alphabetical }?.let { sort -> sortedTracks.letterPositions { it.sortText(sort) } }
                },
                albumLetters = if (same != null && same.sortedAlbums === sortedAlbums) {
                    same.albumLetters
                } else {
                    options.albumSort.takeIf { it.alphabetical }?.let { sort -> sortedAlbums.letterPositions { it.sortText(sort) } }
                },
                artistLetters = if (same != null && same.artists === artists) {
                    same.artistLetters
                } else {
                    artists.letterPositions { it.title }
                },
            )
        }
    }
}
