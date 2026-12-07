package fr.devsecopsforce.ongaku.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Recherche dans les paroles, à la demande : elle ouvre les fichiers un à un, ce qui serait trop long
 * à chaque lettre tapée. Rien n'est gardé : ni index ni identifiants.
 */
object LyricsSearch {
    /** [done] morceaux lus sur [total], et ceux dont les paroles contiennent tous les mots. */
    data class Progress(val done: Int, val total: Int, val found: List<Track>)

    private const val REPORT_EVERY = 20

    suspend fun run(query: String, tracks: List<Track>, load: suspend (Track) -> Lyrics?, report: (Progress) -> Unit) {
        val words = query.searchKey().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val found = mutableListOf<Track>()
        tracks.forEachIndexed { index, track ->
            currentCoroutineContext().ensureActive()
            val lyrics = load(track)
            val matches = lyrics != null && matches(words, lyrics)
            if (matches) found += track
            if (matches || (index + 1) % REPORT_EVERY == 0) report(Progress(index + 1, tracks.size, found.toList()))
        }
        report(Progress(tracks.size, tracks.size, found.toList()))
    }

    fun matches(words: List<String>, lyrics: Lyrics): Boolean {
        val text = lyrics.lines.joinToString(" ") { it.text }.searchKey()
        return words.all { it in text }
    }
}
