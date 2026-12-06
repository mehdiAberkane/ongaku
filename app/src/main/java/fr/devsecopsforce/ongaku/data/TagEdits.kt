package fr.devsecopsforce.ongaku.data

import android.net.Uri

/**
 * Corrections des informations d'un morceau, gardées dans Ongaku : le fichier n'est jamais modifié.
 * Un champ null garde la valeur du fichier. [cover] : nom d'une image du dossier des images de fond.
 */
data class TagEdit(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val cover: String? = null,
) {
    val isEmpty: Boolean
        get() = title == null && artist == null && albumArtist == null && album == null &&
            genre == null && year == null && cover == null
}

object TagEdits {

    /**
     * Le morceau tel qu'Ongaku l'affiche. Un album ou un artiste d'album corrigé change l'identifiant
     * d'album : le morceau rejoint l'album du même nom, ou en forme un, au lieu de rester rangé avec
     * ses anciens voisins.
     */
    fun apply(track: Track, edit: TagEdit, coverUri: (String) -> Uri): Track {
        if (edit.isEmpty) return track
        val album = edit.album ?: track.album
        val albumArtist = edit.albumArtist ?: track.albumArtist
        val regrouped = edit.album != null || edit.albumArtist != null
        return track.copy(
            title = edit.title ?: track.title,
            artist = edit.artist ?: track.artist,
            artistMissing = track.artistMissing && edit.artist == null,
            titleMissing = track.titleMissing && edit.title == null,
            albumMissing = track.albumMissing && edit.album == null,
            album = album,
            albumArtist = albumArtist,
            albumId = if (regrouped) albumIdOf(album, albumArtist.ifEmpty { edit.artist ?: track.artist }) else track.albumId,
            genre = edit.genre ?: track.genre,
            year = edit.year ?: track.year,
            artworkUri = edit.cover?.let(coverUri) ?: track.artworkUri,
        )
    }

    fun apply(tracks: List<Track>, edits: Map<Long, TagEdit>, coverUri: (String) -> Uri): List<Track> =
        if (edits.isEmpty()) tracks else tracks.map { track -> edits[track.id]?.let { apply(track, it, coverUri) } ?: track }

    /** Identifiant d'album inventé, négatif : jamais celui d'un album d'Android. */
    fun albumIdOf(album: String, artist: String): Long =
        -1L - ("${album.trim().lowercase()}|${artist.trim().lowercase()}".hashCode().toLong() and 0x7FFF_FFFFL)

    /**
     * Correction tirée du formulaire : un champ vide ou égal à la valeur du fichier n'est pas une
     * correction. [year] vide ou illisible : l'année du fichier.
     */
    fun fromForm(
        original: Track,
        title: String,
        artist: String,
        albumArtist: String,
        album: String,
        genre: String,
        year: String,
        cover: String?,
    ): TagEdit {
        fun field(value: String, fileValue: String) = value.trim().takeIf { it.isNotEmpty() && it != fileValue }
        val fileArtist = if (original.artistMissing) "" else original.artist
        return TagEdit(
            title = field(title, original.title),
            artist = field(artist, fileArtist),
            albumArtist = field(albumArtist, original.albumArtist),
            album = field(album, original.album),
            genre = field(genre, original.genre),
            year = year.trim().toIntOrNull()?.takeIf { it in 1..9999 && it != original.year },
            cover = cover,
        )
    }
}
