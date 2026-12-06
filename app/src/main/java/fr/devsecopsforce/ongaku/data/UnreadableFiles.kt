package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.media3.common.PlaybackException

/**
 * Morceaux que le lecteur n'a pas pu lire, et l'heure de l'erreur. C'est le service de lecture qui
 * écrit ici, au moment de l'erreur ; un morceau qui se lit ensuite en est retiré. Comme les écoutes
 * ([PlayCounts]), le fichier est distinct de ongaku.json.
 */
class UnreadableFiles(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("ongaku_unreadable", Context.MODE_PRIVATE)

    companion object {
        /**
         * L'erreur vient-elle du fichier ? Lecture impossible, conteneur ou codec que le lecteur ne
         * comprend pas : oui. Autorisation retirée, sortie audio, réseau : non, le fichier n'y est pour rien.
         */
        fun isFileFault(errorCode: Int): Boolean = errorCode in FILE_FAULT_CODES &&
            errorCode != PlaybackException.ERROR_CODE_IO_NO_PERMISSION &&
            errorCode != PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED

        /** Entrées-sorties (2xxx), analyse du conteneur (3xxx) et décodage (4xxx) de Media3. */
        private val FILE_FAULT_CODES = 2000..4999
    }

    fun record(trackId: Long, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit { putLong(trackId.toString(), nowMs) }
    }

    /** Le morceau s'est lu : il n'est plus à signaler. */
    fun clear(trackId: Long) {
        val key = trackId.toString()
        if (prefs.contains(key)) prefs.edit { remove(key) }
    }

    /** Identifiant → heure de la dernière erreur de lecture. */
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

    /** Reporte les erreurs sur les nouveaux identifiants ; deux anciens vers un même morceau gardent la plus récente. */
    fun remap(remap: Map<Long, Long>) {
        val before = all()
        if (before.keys.none { it in remap }) return
        val after = HashMap<Long, Long>()
        before.forEach { (id, time) ->
            val target = remap[id] ?: id
            after[target] = maxOf(after[target] ?: 0L, time)
        }
        prefs.edit(commit = true) {
            clear()
            after.forEach { (id, time) -> putLong(id.toString(), time) }
        }
    }
}
