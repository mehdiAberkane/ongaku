package fr.devsecopsforce.ongaku.data

import kotlin.math.abs
import kotlin.random.Random

/**
 * Morceaux « dans le même esprit » qu'un morceau de départ, calculés sur le téléphone à partir des tags
 * et de l'historique d'écoute. Sans lecteur ni Android : testable tel quel.
 */
object Mix {
    /** Taille d'un mix lancé depuis le menu d'un morceau. */
    const val SIZE = 50

    private const val SAME_ARTIST = 4
    private const val SAME_GENRE = 3
    private const val SAME_DECADE = 2

    /** Par enchaînement avec le morceau de départ dans l'historique, dans la limite de [MAX_FOLLOWED]. */
    private const val FOLLOWED = 2
    private const val MAX_FOLLOWED = 6

    /** Deux écoutes rapprochées de moins de cette durée se suivent. */
    private const val FOLLOW_WINDOW_MS = 30L * 60 * 1000

    /**
     * Au plus [size] morceaux de [library], sans [seed] ni ceux de [exclude] : les plus proches d'abord,
     * au hasard entre égaux, et jamais deux fois de suite le même artiste tant qu'un autre reste (le
     * premier ne reprend pas non plus celui de [seed]). Les morceaux sans rien de commun complètent la
     * file quand les proches manquent.
     */
    fun build(
        seed: Track,
        library: List<Track>,
        plays: List<Play>,
        size: Int = SIZE,
        exclude: Set<Long> = emptySet(),
        mergeFeaturing: Boolean = true,
        random: Random = Random.Default,
    ): List<Track> {
        val followed = followed(seed.id, plays)
        val artist = seed.artistKey(mergeFeaturing)
        val genres = seed.genreKeys()
        val decade = seed.year / 10

        fun score(track: Track): Int {
            var score = 0
            if (!seed.artistMissing && track.artistKey(mergeFeaturing) == artist) score += SAME_ARTIST
            if (track.genreKeys().any { it in genres }) score += SAME_GENRE
            if (seed.year > 0 && track.year / 10 == decade) score += SAME_DECADE
            score += ((followed[track.id] ?: 0) * FOLLOWED).coerceAtMost(MAX_FOLLOWED)
            return score
        }

        val remaining = library
            .filter { it.id != seed.id && it.id !in exclude }
            .distinctBy { it.id }
            .shuffled(random)
            .map { Triple(it, it.artistKey(mergeFeaturing), score(it)) }
            // Tri stable : le hasard départage les ex æquo.
            .sortedByDescending { it.third }
            .toMutableList()

        val result = ArrayList<Track>()
        var previous = artist
        while (result.size < size && remaining.isNotEmpty()) {
            val index = remaining.indexOfFirst { it.second != previous }.coerceAtLeast(0)
            val (track, key, _) = remaining.removeAt(index)
            result += track
            previous = key
        }
        return result
    }

    private fun Track.genreKeys(): Set<String> = genreNames(genre).map { it.lowercase() }.toSet()

    /** Nombre de fois où chaque morceau a été écouté juste avant ou juste après [seedId]. */
    private fun followed(seedId: Long, plays: List<Play>): Map<Long, Int> = plays
        .sortedBy { it.timeMs }
        .zipWithNext()
        .mapNotNull { (a, b) ->
            val other = when (seedId) {
                a.trackId -> b.trackId
                b.trackId -> a.trackId
                else -> return@mapNotNull null
            }
            other.takeIf { it != seedId && it > 0 && abs(b.timeMs - a.timeMs) <= FOLLOW_WINDOW_MS }
        }
        .groupingBy { it }
        .eachCount()
}
