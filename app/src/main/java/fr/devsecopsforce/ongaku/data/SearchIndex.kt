package fr.devsecopsforce.ongaku.data

data class SearchResults(val tracks: List<Track>, val albums: List<TrackGroup>, val artists: List<TrackGroup>) {
    val isEmpty: Boolean get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

/**
 * La bibliothèque préparée pour la recherche : sans accents ni majuscules une fois pour toutes, pas à
 * chaque lettre tapée. Chaque mot de la recherche doit apparaître, dans n'importe quel ordre : « daft
 * live » trouve un morceau de Daft Punk sur un album « Alive ». Les morceaux sont cherchés dans leur
 * titre, leur artiste et leur album, puis aussi leur compositeur, leur genre, leur année, leur dossier
 * et leur nom de fichier : ceux-là passent après. Les albums sont cherchés dans leur nom et leur
 * artiste ; les artistes dans leur nom.
 */
class SearchIndex(private val tracks: List<Track>, private val albums: List<TrackGroup>, private val artists: List<TrackGroup>) {
    private val keys = SearchKeys()
    private val trackTexts = tracks.map { text(it.title, it.artist, it.album) }

    // Le nom de fichier est propre à chaque morceau : pas la peine de le retenir dans [keys].
    private val detailTexts = tracks.map {
        text(it.composer, it.genre, if (it.year > 0) it.year.toString() else "", it.folder) + " " +
            it.relativePath.substringAfterLast('/').searchKey()
    }
    private val albumTexts = albums.map { text(it.title, it.subtitle) }
    private val artistTexts = artists.map { text(it.title) }

    // Les mêmes noms d'artiste et d'album reviennent sur des milliers de morceaux.
    private fun text(vararg fields: String): String = fields.joinToString(" ") { keys[it] }

    /** Cet index vaut-il encore pour ces listes ? */
    fun isFor(tracks: List<Track>, albums: List<TrackGroup>, artists: List<TrackGroup>): Boolean =
        this.tracks === tracks && this.albums === albums && this.artists === artists

    fun search(query: String): SearchResults {
        val words = query.searchKey().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return SearchResults(emptyList(), emptyList(), emptyList())
        fun <T> List<T>.matching(texts: List<String>) = filterIndexed { index, _ -> words.all { it in texts[index] } }
        val main = mutableListOf<Track>()
        val others = mutableListOf<Track>()
        tracks.forEachIndexed { index, track ->
            when {
                words.all { it in trackTexts[index] } -> main += track
                words.all { it in trackTexts[index] || it in detailTexts[index] } -> others += track
            }
        }
        return SearchResults(main + others, albums.matching(albumTexts), artists.matching(artistTexts))
    }
}

/** Une recherche isolée ; pour une saisie, garder un [SearchIndex]. */
fun search(query: String, tracks: List<Track>, albums: List<TrackGroup>, artists: List<TrackGroup>): SearchResults =
    SearchIndex(tracks, albums, artists).search(query)
