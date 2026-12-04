package fr.devsecopsforce.ongaku.playback

/**
 * Garde la dernière valeur calculée tant que ses sources n'ont pas changé. Les sources sont
 * comparées par identité : la bibliothèque, le filtre et les données d'Ongaku sont des objets
 * remplacés à chaque changement, jamais modifiés sur place, et l'identité se compare sans tout relire.
 */
internal class LastValueCache<V : Any> {
    private var sources: List<Any?>? = null
    private var value: V? = null

    @Synchronized
    fun get(sources: List<Any?>, compute: () -> V): V {
        val previous = this.sources
        val cached = value
        if (cached != null && previous != null && previous.size == sources.size &&
            previous.indices.all { previous[it] === sources[it] }
        ) {
            return cached
        }
        return compute().also {
            this.sources = sources
            value = it
        }
    }
}

/** Résultats des dernières recherches, relus page par page par la voiture ; les plus anciens sont oubliés. */
internal class RecentSearches<V>(private val capacity: Int) {
    private val entries = object : LinkedHashMap<String, V>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?) = size > capacity
    }

    @Synchronized
    operator fun get(query: String): V? = entries[query]

    @Synchronized
    operator fun set(query: String, value: V) {
        entries[query] = value
    }

    @Synchronized
    fun size() = entries.size
}
