// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList
import fr.devsecopsforce.ongaku.R

/** Décisions des boutons de la notification, sans Android : testables tels quels. */
object NotificationRules {
    /** Identifiant du morceau d'un élément de la file ; null s'il n'en a pas (élément inconnu). */
    fun trackId(mediaId: String?): Long? = mediaId?.toLongOrNull()?.takeIf { it > 0 }

    fun isFavorite(favorites: Set<Long>, mediaId: String?): Boolean = trackId(mediaId)?.let { it in favorites } ?: false
}

/**
 * Boutons « favori » et « lecture aléatoire » de la notification et des commandes multimédias du
 * système, par des commandes personnalisées de la session. Seul Ongaku (la notification est tenue par
 * un contrôleur de l'application) peut les envoyer : voir [ResumptionCallback.onConnect].
 */
class NotificationActions(private val context: Context) {

    /** Les deux boutons, selon le morceau en cours et la lecture aléatoire. */
    fun buttons(player: Player, favorites: Set<Long>): ImmutableList<CommandButton> {
        val hasTrack = NotificationRules.trackId(player.currentMediaItem?.mediaId) != null
        val favorite = NotificationRules.isFavorite(favorites, player.currentMediaItem?.mediaId)
        val shuffle = player.shuffleModeEnabled
        return ImmutableList.of(
            CommandButton.Builder(if (favorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(context.getString(if (favorite) R.string.menu_favorite_remove else R.string.menu_favorite_add))
                .setSessionCommand(FAVORITE)
                .setEnabled(hasTrack)
                .build(),
            CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(context.getString(R.string.player_shuffle))
                .setSessionCommand(SHUFFLE)
                .build(),
        )
    }

    companion object {
        private const val PREFIX = "fr.devsecopsforce.ongaku.notification."

        /** Ajoute ou retire le morceau en cours des favoris. */
        val FAVORITE = SessionCommand("${PREFIX}FAVORITE", Bundle.EMPTY)

        /** Active ou coupe la lecture aléatoire. */
        val SHUFFLE = SessionCommand("${PREFIX}SHUFFLE", Bundle.EMPTY)
    }
}
