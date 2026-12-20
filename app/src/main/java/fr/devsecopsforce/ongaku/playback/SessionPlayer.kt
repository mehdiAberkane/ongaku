// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Le lecteur que voit la session (ONG-99). Toutes les commandes « précédent » passent par lui :
 * application, notification, écran de verrouillage, widget, Android Auto, casque et Bluetooth.
 * Avec [alwaysPrevious], lu à chaque appui, « précédent » change de morceau quelle que soit la
 * position ; sans morceau précédent, il revient au début, comme d'habitude.
 */
class SessionPlayer(val exo: ExoPlayer, private val alwaysPrevious: () -> Boolean) : ForwardingPlayer(exo) {
    override fun seekToPrevious() {
        if (alwaysPrevious() && hasPreviousMediaItem()) seekToPreviousMediaItem() else super.seekToPrevious()
    }
}

/** L'ExoPlayer derrière le lecteur d'une session. */
val Player.exoPlayer: ExoPlayer? get() = (this as? SessionPlayer)?.exo ?: this as? ExoPlayer
