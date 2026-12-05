// Informations d'un fichier audio pour le menu d'un morceau : format, débit, fréquence, taille, date.
// Lecture seule : le fichier est ouvert pour lire son en-tête, jamais modifié.
package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Ce que l'en-tête du fichier indique ; null quand Android ne le donne pas. */
data class AudioDetails(
    val mimeType: String? = null,
    /** Bits par seconde. */
    val bitrate: Int? = null,
    /** Hertz ; lu seulement à partir d'Android 12. */
    val sampleRate: Int? = null,
)

object TrackDetails {
    private val FRENCH: Locale = Locale.FRANCE

    /** Lit l'en-tête du fichier (à appeler hors du fil principal). Rien de connu si la lecture échoue. */
    fun read(context: Context, uri: Uri): AudioDetails = runCatching {
        // Pas de use { } : MediaMetadataRetriever n'est AutoCloseable qu'à partir d'Android 10.
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            AudioDetails(
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull(),
                sampleRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
                } else {
                    null
                },
            )
        } finally {
            retriever.release()
        }
    }.getOrDefault(AudioDetails())

    /** « FLAC », ou « MP3 (audio/mpeg) » quand le type annoncé est connu. */
    fun format(extension: String, mimeType: String?): String {
        val name = extension.trim().uppercase(Locale.ROOT).ifEmpty { "?" }
        return if (mimeType.isNullOrBlank()) name else "$name ($mimeType)"
    }

    /** « 320 kb/s » ; null pour un débit inconnu ou nul. */
    fun bitrate(bitsPerSecond: Int?): String? =
        bitsPerSecond?.takeIf { it > 0 }?.let { "${(it + 500) / 1000} kb/s" }

    /** « 44,1 kHz », « 48 kHz » ; null pour une fréquence inconnue ou nulle. */
    fun sampleRate(hertz: Int?): String? = hertz?.takeIf { it > 0 }?.let {
        if (it % 1000 == 0) "${it / 1000} kHz" else String.format(FRENCH, "%.1f kHz", it / 1000.0)
    }

    /** « 850 o », « 12 Ko », « 4,2 Mo », « 1,1 Go » (unités de 1 000, comme les fichiers d'Android). */
    fun size(bytes: Long): String = when {
        bytes < 1_000 -> "$bytes o"
        bytes < 1_000_000 -> "${bytes / 1_000} Ko"
        bytes < 1_000_000_000 -> String.format(FRENCH, "%.1f Mo", bytes / 1_000_000.0)
        else -> String.format(FRENCH, "%.1f Go", bytes / 1_000_000_000.0)
    }

    /** « 5 décembre 2026 » ; null si la date est inconnue. */
    fun dateAdded(seconds: Long, zone: ZoneId = ZoneId.systemDefault()): String? =
        seconds.takeIf { it > 0 }?.let {
            DateTimeFormatter.ofPattern("d MMMM yyyy", FRENCH).format(Instant.ofEpochSecond(it).atZone(zone))
        }
}
