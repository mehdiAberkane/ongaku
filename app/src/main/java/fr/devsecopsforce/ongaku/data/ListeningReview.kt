package fr.devsecopsforce.ongaku.data

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Période d'un bilan : une année entière, ou un mois de cette année si [month] est donné (1 à 12). */
data class ReviewPeriod(val year: Int, val month: Int? = null) {
    val start: LocalDate get() = LocalDate.of(year, month ?: 1, 1)

    /** Dernier jour de la période, inclus. */
    val end: LocalDate get() = if (month == null) LocalDate.of(year, 12, 31) else YearMonth.of(year, month).atEndOfMonth()

    operator fun contains(day: LocalDate): Boolean = day in start..end

    /** Le mois d'avant (décembre pour janvier), ou l'année d'avant. */
    fun previous(): ReviewPeriod = when {
        month == null -> ReviewPeriod(year - 1)
        month == 1 -> ReviewPeriod(year - 1, 12)
        else -> ReviewPeriod(year, month - 1)
    }
}

/** Le jour où l'on a le plus écouté, et combien. */
data class BusiestDay(val day: LocalDate, val listenedMs: Long)

/** Bilan d'écoute d'une période. */
data class ListeningReview(
    val period: ReviewPeriod,
    val listenedMs: Long,
    /** Temps écouté sur la période précédente : 0 si l'historique n'y remonte pas. */
    val previousListenedMs: Long,
    val plays: Int,
    val distinctTracks: Int,
    val topTracks: List<Ranked>,
    val topArtists: List<Ranked>,
    val topAlbums: List<Ranked>,
    val busiestDay: BusiestDay?,
    /** Morceaux écoutés pour la première fois (dans tout l'historique) pendant la période. */
    val discoveries: Int,
    val topDiscoveries: List<Ranked>,
)

/** Calculs du bilan, sans Android : testables avec des dates fixes. */
object ListeningReviews {
    /** Longueur des classements du bilan. */
    const val TOP = 5

    /** Années ou mois qui ont des écoutes ou du temps écouté, le plus récent d'abord. */
    fun periods(
        plays: List<Play>,
        days: Map<LocalDate, Long>,
        monthly: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ReviewPeriod> {
        val all = plays.map { ListeningHistory.dayOf(it.timeMs, zone) } + days.keys
        val periods = all.map { if (monthly) ReviewPeriod(it.year, it.monthValue) else ReviewPeriod(it.year) }
        return periods.distinct().sortedWith(compareByDescending<ReviewPeriod> { it.year }.thenByDescending { it.month ?: 0 })
    }

    private fun trackKey(play: Play) = play.title.searchKey() to play.artist.searchKey()

    fun review(
        plays: List<Play>,
        days: Map<LocalDate, Long>,
        period: ReviewPeriod,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ListeningReview {
        val dayOf = { play: Play -> ListeningHistory.dayOf(play.timeMs, zone) }
        val inPeriod = plays.filter { dayOf(it) in period }
        val periodDays = days.filterKeys { it in period }
        // Première écoute de chaque morceau, sur tout l'historique : une découverte est née dans la période.
        val firstSeen = plays.groupBy(::trackKey).mapValues { (_, group) -> dayOf(group.minBy { it.timeMs }) }
        val discovered = firstSeen.filterValues { it in period }.keys
        val busiest = periodDays.filterValues { it > 0 }.maxWithOrNull(compareBy({ it.value }, { it.key }))
        return ListeningReview(
            period = period,
            listenedMs = periodDays.values.sum(),
            previousListenedMs = days.filterKeys { it in period.previous() }.values.sum(),
            plays = inPeriod.size,
            distinctTracks = inPeriod.distinctBy(::trackKey).size,
            topTracks = ListeningStats.topTracks(inPeriod, TOP),
            topArtists = ListeningStats.topArtists(inPeriod, TOP),
            topAlbums = ListeningStats.topAlbums(inPeriod, TOP),
            busiestDay = busiest?.let { BusiestDay(it.key, it.value) },
            discoveries = discovered.size,
            topDiscoveries = ListeningStats.topTracks(inPeriod.filter { trackKey(it) in discovered }, TOP),
        )
    }
}
