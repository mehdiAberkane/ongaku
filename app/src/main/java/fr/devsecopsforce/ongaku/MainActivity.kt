package fr.devsecopsforce.ongaku

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import fr.devsecopsforce.ongaku.data.AppShortcut
import fr.devsecopsforce.ongaku.data.AppUpdater
import fr.devsecopsforce.ongaku.ui.AppDataRepository
import fr.devsecopsforce.ongaku.ui.LibraryViewModel
import fr.devsecopsforce.ongaku.ui.OngakuApp
import fr.devsecopsforce.ongaku.ui.OngakuTheme
import fr.devsecopsforce.ongaku.ui.PlayerViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val libraryViewModel: LibraryViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()
    private val appData by lazy { AppDataRepository.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Recréée après une rotation : la demande a déjà été lancée.
        if (savedInstanceState == null) {
            // Rouverte depuis les applications récentes : l'ancienne demande (raccourci, voix) ne se rejoue pas.
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
                handleVoiceSearch(intent)
                handleShortcut(intent)
            }
            // Sauvegarde automatique, si elle est due (rien sinon).
            appData.autoBackupIfDue()
            // Mise à jour sur GitHub, au plus une fois par jour, si la vérification est activée.
            AppUpdater.get(this).checkIfDue()
        }
        showInstallConfirmation()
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
    }

    /** Raccourci de l'icône : reprendre, tout en aléatoire, favoris. */
    private fun handleShortcut(intent: Intent?) {
        AppShortcut.fromAction(intent?.action)?.let(playerViewModel::playShortcut)
    }

    /** Confirmation d'installation demandée par Android ([AppUpdater.confirmation]) : ouverte quand Ongaku est à l'écran. */
    private fun showInstallConfirmation() {
        val updater = AppUpdater.get(this)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                updater.confirmation.filterNotNull().collect { confirm ->
                    updater.confirmationShown()
                    runCatching { startActivity(confirm) }
                }
            }
        }
    }

    /** « Joue … sur Ongaku », demandé à l'Assistant le téléphone en main. */
    private fun handleVoiceSearch(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        playerViewModel.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty())
    }
}
