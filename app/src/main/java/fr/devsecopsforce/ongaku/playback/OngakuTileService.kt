package fr.devsecopsforce.ongaku.playback

import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import fr.devsecopsforce.ongaku.R

/**
 * Tuile des réglages rapides : lecture et pause. Tant que le volet est ouvert, elle suit la session
 * de lecture si le service tourne ; elle ne le démarre qu'au clic. Sans file en cours, elle reprend la dernière
 * lecture, comme la demande vocale « Joue sur Ongaku » sans titre.
 */
class OngakuTileService : TileService() {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    override fun onStartListening() {
        super.onStartListening()
        refresh()
        // Se lier créerait le service et son lecteur : seulement s'il tourne déjà, sinon au clic.
        if (PlaybackService.isRunning) connect { }
    }

    override fun onStopListening() {
        release()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        connect { player ->
            when {
                player.isPlaying -> player.pause()
                player.mediaItemCount > 0 -> player.play()
                else -> {
                    // File vide : la dernière lecture, ou la bibliothèque (voir ResumeQueue).
                    player.setMediaItem(
                        MediaItem.Builder()
                            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("").build())
                            .build(),
                    )
                    player.prepare()
                    player.play()
                }
            }
        }
    }

    /** Se lie à la session si ce n'est pas fait, puis exécute [then] sur le contrôleur. */
    private fun connect(then: (MediaController) -> Unit) {
        controller?.let {
            then(it)
            return
        }
        val pending = future ?: MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, PlaybackService::class.java)),
        ).buildAsync().also { future = it }
        pending.addListener(
            {
                val connected = runCatching { pending.get() }.getOrNull() ?: return@addListener
                if (future !== pending) {
                    // Le volet s'est refermé entre-temps.
                    connected.release()
                    return@addListener
                }
                controller = connected
                connected.addListener(listener)
                refresh()
                then(connected)
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun release() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val playing = controller?.isPlaying == true
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_music)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = controller?.currentMediaItem?.mediaMetadata?.title
                ?: getString(if (playing) R.string.tile_playing else R.string.tile_paused)
        }
        tile.updateTile()
    }
}
