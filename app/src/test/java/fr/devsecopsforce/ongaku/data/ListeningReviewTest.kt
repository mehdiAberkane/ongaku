package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ListeningReviewTest {

    private val zone = ZoneOffset.UTC

    private fun play(date: LocalDate, title: String, artist: String = "A", album: String = "X") =
        Play(date.atTime(12, 0).toInstant(zone).toEpochMilli(), 1, title, artist, album)

    private val nov = ReviewPeriod(2026, 11)

    @Test
    fun `bornes d'un mois et d'une année`() {
        assertEquals(LocalDate.of(2026, 2, 1), ReviewPeriod(2026, 2).start)
        assertEquals(LocalDate.of(2026, 2, 28), ReviewPeriod(2026, 2).end)
        assertEquals(LocalDate.of(2024, 2, 29), ReviewPeriod(2024, 2).end)
        assertEquals(LocalDate.of(2026, 1, 1), ReviewPeriod(2026).start)
        assertEquals(LocalDate.of(2026, 12, 31), ReviewPeriod(2026).end)
        assertTrue(LocalDate.of(2026, 11, 30) in nov)
        assertTrue(LocalDate.of(2026, 12, 1) !in nov)
    }

    @Test
    fun `période précédente, y compris à cheval sur deux années`() {
        assertEquals(ReviewPeriod(2026, 10), nov.previous())
        assertEquals(ReviewPeriod(2025, 12), ReviewPeriod(2026, 1).previous())
        assertEquals(ReviewPeriod(2025), ReviewPeriod(2026).previous())
    }

    @Test
    fun `périodes proposées, la plus récente d'abord`() {
        val plays = listOf(play(LocalDate.of(2026, 11, 3), "a"), play(LocalDate.of(2025, 12, 31), "b"))
        val days = mapOf(LocalDate.of(2026, 3, 1) to 5L)
        assertEquals(
            listOf(ReviewPeriod(2026, 11), ReviewPeriod(2026, 3), ReviewPeriod(2025, 12)),
            ListeningReviews.periods(plays, days, true, zone),
        )
        assertEquals(listOf(ReviewPeriod(2026), ReviewPeriod(2025)), ListeningReviews.periods(plays, days, false, zone))
    }

    @Test
    fun `bilan du mois, temps, écoutes, morceaux différents, jour le plus actif`() {
        val plays = listOf(
            play(LocalDate.of(2026, 11, 2), "Song"),
            play(LocalDate.of(2026, 11, 9), "song"),
            play(LocalDate.of(2026, 11, 9), "Other", artist = "B", album = "Y"),
            play(LocalDate.of(2026, 10, 30), "Hors période"),
        )
        val days = mapOf(
            LocalDate.of(2026, 11, 2) to 1_000L,
            LocalDate.of(2026, 11, 9) to 5_000L,
            LocalDate.of(2026, 10, 30) to 700L,
            LocalDate.of(2026, 12, 1) to 9_000L,
        )
        val review = ListeningReviews.review(plays, days, nov, zone)
        assertEquals(6_000L, review.listenedMs)
        assertEquals(700L, review.previousListenedMs)
        assertEquals(3, review.plays)
        assertEquals(2, review.distinctTracks)
        assertEquals(Ranked("song", "A", 2), review.topTracks.first())
        assertEquals("A", review.topArtists.first().title)
        assertEquals(BusiestDay(LocalDate.of(2026, 11, 9), 5_000L), review.busiestDay)
    }

    @Test
    fun `une découverte est un morceau jamais écouté avant la période`() {
        val plays = listOf(
            play(LocalDate.of(2026, 9, 1), "Ancien"),
            play(LocalDate.of(2026, 11, 5), "Ancien"),
            play(LocalDate.of(2026, 11, 6), "Nouveau"),
            play(LocalDate.of(2026, 11, 7), "NOUVEAU"),
            play(LocalDate.of(2026, 12, 2), "Plus tard"),
        )
        val review = ListeningReviews.review(plays, emptyMap(), nov, zone)
        assertEquals(1, review.discoveries)
        assertEquals(listOf(Ranked("NOUVEAU", "A", 2)), review.topDiscoveries)
        // Sur l'année, « Ancien » est lui aussi né dans la période.
        assertEquals(3, ListeningReviews.review(plays, emptyMap(), ReviewPeriod(2026), zone).discoveries)
    }

    @Test
    fun `période sans écoute`() {
        val review = ListeningReviews.review(emptyList(), emptyMap(), nov, zone)
        assertEquals(0L, review.listenedMs)
        assertEquals(0, review.plays)
        assertNull(review.busiestDay)
        assertTrue(review.topTracks.isEmpty())
        assertEquals(0, review.discoveries)
    }

    @Test
    fun `les classements du bilan s'arrêtent à cinq`() {
        val plays = (1..8).map { play(LocalDate.of(2026, 11, it), "T$it", artist = "A$it", album = "L$it") }
        val review = ListeningReviews.review(plays, emptyMap(), nov, zone)
        assertEquals(5, review.topTracks.size)
        assertEquals(5, review.topArtists.size)
        assertEquals(5, review.topAlbums.size)
        assertEquals(8, review.distinctTracks)
    }
}
