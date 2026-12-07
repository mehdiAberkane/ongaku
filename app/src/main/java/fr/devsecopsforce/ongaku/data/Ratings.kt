package fr.devsecopsforce.ongaku.data

/** Notes par étoiles : gardées dans Ongaku, jamais écrites dans les fichiers audio. */
object Ratings {
    const val MAX = 5

    /** Les données avec la note [stars] pour [trackId] ; 0 retire la note. */
    fun set(data: AppData, trackId: Long, stars: Int): AppData = data.copy(
        ratings = if (stars <= 0) data.ratings - trackId else data.ratings + (trackId to stars.coerceAtMost(MAX)),
    )

    /** « ★★★☆☆ ». */
    fun stars(rating: Int): String = "★".repeat(rating.coerceIn(0, MAX)) + "☆".repeat(MAX - rating.coerceIn(0, MAX))
}
