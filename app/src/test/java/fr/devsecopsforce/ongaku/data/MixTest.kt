package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class MixTest {
    private val seed = track(1, artist = "Aube", genre = "Rock", year = 1995)

    private fun mix(library: List<Track>, plays: List<Play> = emptyList(), size: Int = Mix.SIZE, exclude: Set<Long> = emptySet()) =
        Mix.build(seed, library, plays, size = size, exclude = exclude, random = Random(1)).map { it.id }

    private fun play(trackId: Long, minute: Long) = Play(minute * 60_000, trackId, "", "", "")

    @Test
    fun `les plus proches d'abord, les autres complètent la file`() {
        val library = listOf(
            seed,
            track(2, artist = "Loin", genre = "Jazz", year = 1960),
            track(3, artist = "Brume", genre = "Pop", year = 1998),
            track(4, artist = "Cime", genre = "rock; Blues", year = 1975),
            track(5, artist = "Dune", genre = "Rock", year = 1991),
        )

        assertEquals(listOf(5L, 4L, 3L, 2L), mix(library))
    }

    @Test
    fun `jamais deux fois de suite le même artiste tant qu'un autre reste`() {
        val same = (2L..4L).map { track(it, artist = "Aube", genre = "Rock", year = 1995) }
        val others = (5L..6L).map { track(it, artist = "Loin $it") }

        val artists = Mix.build(seed, same + others, emptyList(), random = Random(1)).map { it.artist }

        // Le premier ne reprend pas l'artiste de départ ; il ne se répète qu'une fois les autres épuisés.
        assertTrue(artists[0] != "Aube")
        assertEquals(listOf("Aube", "Aube"), artists.takeLast(2))
        assertEquals(5, artists.size)
        assertEquals(1, artists.zipWithNext().count { (a, b) -> a == b })
    }

    @Test
    fun `les morceaux souvent écoutés à la suite remontent`() {
        val library = listOf(track(2, artist = "Brume"), track(3, artist = "Cime"), track(4, artist = "Dune"))
        val plays = listOf(
            play(1, 0),
            play(3, 4),
            play(3, 100),
            play(1, 104),
            // Trop loin du précédent pour le suivre.
            play(1, 500),
            play(4, 900),
        )

        assertEquals(3L, mix(library, plays).first())
        assertEquals(3L, mix(library, plays.shuffled(Random(2))).first())
    }

    @Test
    fun `la taille est respectée, sans le morceau de départ, les exclus ni les doublons`() {
        val library = (1L..80L).map { track(it, artist = "Artiste $it") }

        assertEquals(Mix.SIZE, mix(library + library).size)
        assertEquals(Mix.SIZE, mix(library + library).toSet().size)
        assertTrue(1L !in mix(library, size = 80))
        assertEquals(listOf(3L), mix(library.take(3), exclude = setOf(2L)))
        assertEquals(emptyList<Long>(), mix(listOf(seed)))
    }

    @Test
    fun `sans artiste ni année connus, ceux-ci ne rapprochent rien`() {
        val unknown = track(1, artist = "Artiste inconnu", genre = "Rock").copy(artistMissing = true)
        val library = listOf(
            track(2, artist = "Artiste inconnu").copy(artistMissing = true),
            track(3, artist = "Brume", genre = "Rock"),
        )

        assertEquals(3L, Mix.build(unknown, library, emptyList(), random = Random(1)).first().id)
    }
}
