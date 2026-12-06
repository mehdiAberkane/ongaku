package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Où l'on en était dans chaque morceau long (podcast, livre audio), pour le reprendre
 * ([PlaybackRules.resumeAt]). C'est le service de lecture qui écrit ici ; comme les écoutes
 * ([PlayCounts]), le fichier est distinct de ongaku.json.
 */
class TrackPositions(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("ongaku_track_positions", Context.MODE_PRIVATE)

    fun get(trackId: Long): Long? = if (prefs.contains(trackId.toString())) {
        prefs.longOr(trackId.toString(), -1L).takeIf {
            it >= 0
        }
    } else {
        null
    }

    fun remember(trackId: Long, positionMs: Long) {
        if (prefs.longOr(trackId.toString(), -1L) != positionMs) prefs.edit { putLong(trackId.toString(), positionMs) }
    }

    fun clear(trackId: Long) {
        val key = trackId.toString()
        if (prefs.contains(key)) prefs.edit { remove(key) }
    }

    /** Identifiant → position retenue. */
    fun all(): Map<Long, Long> = prefs.all.entries.mapNotNull { (key, value) ->
        val id = key.toLongOrNull()
        if (id != null && value is Long) id to value else null
    }.toMap()

    /** Identifiants désignés : voir [LibraryIdentity]. */
    fun referencedIds(): Set<Long> = all().keys

    /** Oublie les morceaux mis à la corbeille. */
    fun forget(ids: Set<Long>) {
        val keys = ids.map(Long::toString).filter(prefs::contains)
        if (keys.isNotEmpty()) prefs.edit(commit = true) { keys.forEach(::remove) }
    }

    /** Reporte les positions sur les nouveaux identifiants ; deux anciens vers un même morceau gardent la plus avancée. */
    fun remap(remap: Map<Long, Long>) {
        val before = all()
        if (before.keys.none { it in remap }) return
        val after = HashMap<Long, Long>()
        before.forEach { (id, position) ->
            val target = remap[id] ?: id
            after[target] = maxOf(after[target] ?: 0L, position)
        }
        prefs.edit(commit = true) {
            clear()
            after.forEach { (id, position) -> putLong(id.toString(), position) }
        }
    }
}
