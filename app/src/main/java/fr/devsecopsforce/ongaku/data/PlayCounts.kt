package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Écoutes par morceau : leur nombre, et l'heure de la dernière. Fichiers distincts de ongaku.json :
 * c'est le service de lecture qui écrit ici, pas l'interface.
 */
class PlayCounts(context: Context) {
    val prefs: SharedPreferences =
        context.getSharedPreferences("ongaku_play_counts", Context.MODE_PRIVATE)

    /** Heure (ms depuis 1970) de la dernière écoute comptée ; vide pour les écoutes d'avant cet historique. */
    val lastPlayedPrefs: SharedPreferences =
        context.getSharedPreferences("ongaku_last_played", Context.MODE_PRIVATE)

    fun increment(trackId: Long, nowMs: Long = System.currentTimeMillis()): Unit = synchronized(lock) {
        val key = trackId.toString()
        // L'heure d'abord : l'interface relit les deux quand le compteur change.
        lastPlayedPrefs.edit { putLong(key, nowMs) }
        prefs.edit { putInt(key, prefs.getInt(key, 0) + 1) }
    }

    fun all(): Map<Long, Int> = prefs.all.entries.mapNotNull { (key, value) ->
        val id = key.toLongOrNull()
        if (id != null && value is Int) id to value else null
    }.toMap()

    fun lastPlayed(): Map<Long, Long> = lastPlayedPrefs.all.entries.mapNotNull { (key, value) ->
        val id = key.toLongOrNull()
        if (id != null && value is Long) id to value else null
    }.toMap()

    /** [counts] après un changement de la préférence [key] : seule cette entrée est relue ; tout, sans [key]. */
    fun updated(counts: Map<Long, Int>, key: String?): Map<Long, Int> {
        val id = key?.toLongOrNull() ?: return all()
        return if (prefs.contains(key)) counts + (id to prefs.getInt(key, 0)) else counts - id
    }

    /** Comme [updated], pour l'heure de la dernière écoute. */
    fun updatedLastPlayed(times: Map<Long, Long>, key: String?): Map<Long, Long> {
        val id = key?.toLongOrNull() ?: return lastPlayed()
        return if (lastPlayedPrefs.contains(key)) times + (id to lastPlayedPrefs.getLong(key, 0)) else times - id
    }

    /** Identifiants désignés par les écoutes : voir [LibraryIdentity]. */
    fun referencedIds(): Set<Long> = all().keys + lastPlayed().keys

    /**
     * Écoutes d'une sauvegarde : pour chaque morceau, le plus grand nombre et la plus récente
     * écoute. Réimporter sur le même téléphone ne double donc rien.
     */
    fun mergeMax(imported: Map<Long, Pair<Int, Long>>): Unit = synchronized(lock) {
        val counts = all()
        val times = lastPlayed()
        // Seules les valeurs plus grandes s'écrivent : rien à écrire, aucun fichier n'est touché.
        val newTimes = imported.filter { (id, value) -> value.second > (times[id] ?: 0L) }
        val newCounts = imported.filter { (id, value) -> value.first > (counts[id] ?: 0) }
        if (newTimes.isNotEmpty()) {
            lastPlayedPrefs.edit(commit = true) { newTimes.forEach { (id, value) -> putLong(id.toString(), value.second) } }
        }
        if (newCounts.isNotEmpty()) {
            prefs.edit(commit = true) { newCounts.forEach { (id, value) -> putInt(id.toString(), value.first) } }
        }
    }

    /** Oublie les écoutes de morceaux mis à la corbeille (voir [withoutTracks]). */
    fun forget(ids: Set<Long>): Unit = synchronized(lock) {
        val keys = ids.map(Long::toString)
        if (keys.any(prefs::contains)) prefs.edit(commit = true) { keys.forEach(::remove) }
        if (keys.any(lastPlayedPrefs::contains)) lastPlayedPrefs.edit(commit = true) { keys.forEach(::remove) }
    }

    /**
     * Reporte les écoutes sur les nouveaux identifiants ; deux anciens vers un même morceau
     * additionnent leurs écoutes et gardent la plus récente.
     */
    fun remap(remap: Map<Long, Long>): Unit = synchronized(lock) {
        val counts = all()
        if (counts.keys.any { it in remap }) {
            val after = HashMap<Long, Int>()
            counts.forEach { (id, count) ->
                val target = remap[id] ?: id
                after[target] = (after[target] ?: 0) + count
            }
            prefs.edit(commit = true) {
                clear()
                after.forEach { (id, count) -> putInt(id.toString(), count) }
            }
        }
        val times = lastPlayed()
        if (times.keys.any { it in remap }) {
            val after = HashMap<Long, Long>()
            times.forEach { (id, time) ->
                val target = remap[id] ?: id
                after[target] = maxOf(after[target] ?: 0L, time)
            }
            lastPlayedPrefs.edit(commit = true) {
                clear()
                after.forEach { (id, time) -> putLong(id.toString(), time) }
            }
        }
    }

    private companion object {
        /** Commun à toutes les instances : lire puis écrire un compteur ne se croise pas. */
        val lock = Any()
    }
}
