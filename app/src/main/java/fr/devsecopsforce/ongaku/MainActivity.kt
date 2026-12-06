package fr.devsecopsforce.ongaku

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import fr.devsecopsforce.ongaku.data.AppShortcut
import fr.devsecopsforce.ongaku.data.AppUpdater
import fr.devsecopsforce.ongaku.ui.AppDataRepository
import fr.devsecopsforce.ongaku.ui.LibraryViewModel
import fr.devsecopsforce.ongaku.ui.OngakuApp
import fr.devsecopsforce.ongaku.ui.OngakuTheme
import fr.devsecopsforce.ongaku.ui.PlayerViewModel

class MainActivity : ComponentActivity() {
    private val libraryViewModel: LibraryViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()
    private val appData by lazy { AppDataRepository.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Recréée après une rotation : la demande a déjà été lancée.
        if (savedInstanceState == null) {
            handleVoiceSearch(intent)
            handleShortcut(intent)
            handleInstallStatus(intent)
            // Sauvegarde automatique, si elle est due (rien sinon).
            appData.autoBackupIfDue()
            // Mise à jour sur GitHub, au plus une fois par jour, si la vérification est activée.
            AppUpdater.get(this).checkIfDue()
        }
        setContent {
            OngakuTheme {
                OngakuApp(libraryViewModel, playerViewModel, appData)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleVoiceSearch(intent)
        handleShortcut(intent)
        handleInstallStatus(intent)
    }

    /** Raccourci de l'icône : reprendre, tout en aléatoire, favoris. */
    private fun handleShortcut(intent: Intent?) {
        AppShortcut.fromAction(intent?.action)?.let(playerViewModel::playShortcut)
    }

    /** Résultat de l'installeur d'Android : écran de confirmation à afficher, ou fin de l'installation. */
    private fun handleInstallStatus(intent: Intent) {
        if (intent.action != AppUpdater.ACTION_INSTALL_STATUS) return
        AppUpdater.get(this).onInstallStatus(intent)?.let { confirm ->
            runCatching { startActivity(confirm) }
        }
    }

    /** « Joue … sur Ongaku », demandé à l'Assistant le téléphone en main. */
    private fun handleVoiceSearch(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        playerViewModel.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty())
    }
}
