package fr.devsecopsforce.ongaku.data

import android.content.Context
import androidx.core.content.edit

/** Dernières recherches, la plus récente d'abord. Elles ne font pas partie des sauvegardes. */
class RecentQueries(context: Context) {
    private val prefs = context.getSharedPreferences("ongaku_searches", Context.MODE_PRIVATE)

    fun all(): List<String> = prefs.getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    fun add(query: String): List<String> = added(all(), query).also { prefs.edit { putString(KEY, it.joinToString("\n")) } }

    fun clear() = prefs.edit { remove(KEY) }

    companion object {
        private const val KEY = "recent"
        const val MAX = 8
        private const val MAX_LENGTH = 100

        /** [recent] avec [query] en tête, sans doublon (accents et casse ignorés) ni recherche vide. */
        fun added(recent: List<String>, query: String): List<String> {
            val clean = query.replace('\n', ' ').trim().take(MAX_LENGTH)
            if (clean.isEmpty()) return recent
            return (listOf(clean) + recent.filterNot { it.searchKey() == clean.searchKey() }).take(MAX)
        }
    }
}
