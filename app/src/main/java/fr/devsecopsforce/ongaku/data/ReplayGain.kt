package fr.devsecopsforce.ongaku.data

import java.util.Locale
import kotlin.math.pow

/**
 * Normalisation du volume (ReplayGain) : les étiquettes du fichier disent de combien baisser un
 * morceau pour qu'il sonne comme les autres. Rien n'est écrit dans le fichier : le gain n'est
 * appliqué qu'à la lecture.
 *
 * Le volume d'un lecteur Android ne peut que baisser (de 0 à 1) : un gain positif est ramené à zéro
 * décibel. Un morceau n'est donc jamais amplifié, ce qui interdit toute saturation, et les crêtes
 * (REPLAYGAIN_*_PEAK) n'ont pas à être lues.
 */
enum class ReplayGainMode {
    /** Aucune normalisation. */
    OFF,

    /** Le gain de chaque morceau : tous au même niveau. */
    TRACK,

    /** Le gain de l'album : les écarts voulus à l'intérieur d'un album sont gardés. */
    ALBUM,
}

/** Gains lus dans les étiquettes, en décibels ; null quand l'étiquette manque. */
data class ReplayGainTags(val trackDb: Float? = null, val albumDb: Float? = null) {
    val isEmpty: Boolean get() = trackDb == null && albumDb == null

    companion object {
        val NONE = ReplayGainTags()
    }
}

object ReplayGain {
    /** Préamplification réglable, en décibels. */
    const val MIN_PREAMP_DB = -12
    const val MAX_PREAMP_DB = 6

    /** Au-delà, l'étiquette est jugée absurde et ignorée. */
    private const val MAX_TAG_DB = 40f

    private const val TRACK_KEY = "replaygain_track_gain"
    private const val ALBUM_KEY = "replaygain_album_gain"

    /** « -6.54 dB », « +3,2 dB », « 0 » : le nombre de décibels ; null si le texte n'en est pas un. */
    fun parseDb(text: String?): Float? {
        val cleaned = text?.trim()?.removeSuffix("dB")?.removeSuffix("db")?.removeSuffix("DB")
            ?.trim()?.replace(',', '.') ?: return null
        val value = cleaned.toFloatOrNull() ?: return null
        return value.takeIf { it.isFinite() && kotlin.math.abs(it) <= MAX_TAG_DB }
    }

    /** Les gains parmi des couples (nom, valeur) d'étiquettes ; le nom s'écrit comme on veut. */
    fun fromEntries(entries: List<Pair<String, String>>): ReplayGainTags {
        var track: Float? = null
        var album: Float? = null
        for ((name, value) in entries) {
            when (name.trim().lowercase(Locale.ROOT)) {
                TRACK_KEY -> track = track ?: parseDb(value)
                ALBUM_KEY -> album = album ?: parseDb(value)
            }
        }
        return ReplayGainTags(track, album)
    }

    /**
     * Le gain à appliquer, en décibels, ou null si rien ne s'applique (réglage coupé ou morceau sans
     * étiquette). Le mode « piste » prend à défaut le gain de l'album, et inversement.
     */
    fun gainDb(tags: ReplayGainTags, mode: ReplayGainMode): Float? = when (mode) {
        ReplayGainMode.OFF -> null
        ReplayGainMode.TRACK -> tags.trackDb ?: tags.albumDb
        ReplayGainMode.ALBUM -> tags.albumDb ?: tags.trackDb
    }

    /** Volume du lecteur, de 0 à 1 : gain plus préamplification, ramené à 0 dB au plus ; 1 sans gain. */
    fun volume(tags: ReplayGainTags, mode: ReplayGainMode, preampDb: Int): Float {
        val gain = gainDb(tags, mode) ?: return 1f
        val db = (gain + preampDb.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB)).coerceAtMost(0f)
        return 10.0.pow(db / 20.0).toFloat().coerceIn(0f, 1f)
    }

    /** « -6,5 dB (piste) » pour l'écran d'infos ; null si le morceau n'a pas d'étiquette. */
    fun describe(tags: ReplayGainTags): String? {
        fun db(value: Float) = String.format(Locale.FRANCE, "%+.1f dB", value)
        val parts = listOfNotNull(
            tags.trackDb?.let { "${db(it)} (piste)" },
            tags.albumDb?.let { "${db(it)} (album)" },
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
}
