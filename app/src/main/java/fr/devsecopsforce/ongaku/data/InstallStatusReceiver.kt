package fr.devsecopsforce.ongaku.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Résultat de l'installeur d'Android. Non exporté : seul le PendingIntent remis à l'installeur peut
 * l'atteindre, jamais une autre application. Elle pourrait sinon faire ouvrir par Ongaku l'écran de
 * son choix, glissé à la place de la demande de confirmation.
 */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppUpdater.get(context).onInstallStatus(intent)
    }
}
