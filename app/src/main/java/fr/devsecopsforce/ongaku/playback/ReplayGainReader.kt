// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import fr.devsecopsforce.ongaku.data.ReplayGain
import fr.devsecopsforce.ongaku.data.ReplayGainTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Lit les étiquettes ReplayGain que le lecteur a trouvées dans le fichier : commentaires Vorbis
 * (FLAC, Ogg), cadres TXXX d'ID3 (MP3) et atomes « ---- » d'iTunes (M4A). Le calcul est dans
 * [ReplayGain], qui se teste sans lecteur.
 */
object ReplayGainReader {

    fun read(tracks: Tracks): ReplayGainTags {
        val entries = mutableListOf<Pair<String, String>>()
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) entries += entries(group.getTrackFormat(i).metadata)
        }
        return ReplayGain.fromEntries(entries)
    }

    /**
     * Les étiquettes d'un fichier qu'on ne joue pas (écran d'infos) : un lecteur temporaire l'ouvre,
     * sans le jouer, puis est libéré. Rien de connu si le fichier ne s'ouvre pas à temps.
     */
    suspend fun readFile(context: Context, uri: Uri): ReplayGainTags = withTimeoutOrNull(READ_TIMEOUT_MS) {
        // Un lecteur se crée et s'écoute sur le fil principal.
        withContext(Dispatchers.Main) {
            val player = ExoPlayer.Builder(context.applicationContext).build()
            try {
                suspendCancellableCoroutine { found ->
                    player.addListener(object : Player.Listener {
                        override fun onTracksChanged(tracks: Tracks) {
                            if (!tracks.isEmpty && found.isActive) found.resume(read(tracks))
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            if (found.isActive) found.resume(ReplayGainTags.NONE)
                        }
                    })
                    player.setMediaItem(MediaItem.fromUri(uri))
                    player.prepare()
                }
            } finally {
                player.release()
            }
        }
    } ?: ReplayGainTags.NONE

    private const val READ_TIMEOUT_MS = 5_000L

    fun entries(metadata: Metadata?): List<Pair<String, String>> {
        metadata ?: return emptyList()
        return (0 until metadata.length()).mapNotNull { index ->
            when (val entry = metadata.get(index)) {
                is VorbisComment -> entry.key to entry.value
                is TextInformationFrame ->
                    if (entry.id == "TXXX") entry.values.firstOrNull()?.let { entry.description.orEmpty() to it } else null
                is InternalFrame -> entry.description to entry.text
                else -> null
            }
        }
    }
}
