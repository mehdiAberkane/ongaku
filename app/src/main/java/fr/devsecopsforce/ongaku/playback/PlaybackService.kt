// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import fr.devsecopsforce.ongaku.LockScreenActivity
import fr.devsecopsforce.ongaku.data.ListeningHistory
import fr.devsecopsforce.ongaku.data.PlayCounts
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.UnreadableFiles
import fr.devsecopsforce.ongaku.ui.AppDataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private var crossfade: CrossfadeController? = null
    private var sleepTimer: SleepTimer? = null
    private val abRepeat = AbRepeat { crossfade }
    private var effects: AudioEffects? = null
    private var endlessQueue: EndlessQueue? = null

    /**
     * Session audio partagée par le lecteur actif et le lecteur de relève : l'égaliseur, attaché à
     * cette session, s'applique aux deux et survit à leur échange.
     */
    private var audioSessionId = C.AUDIO_SESSION_ID_UNSET
    private val autoplay by lazy { AutoplayGuard(this, scope) { session?.player } }
    private var stateKeeper: PlaybackStateKeeper? = null
    private val debug by lazy { PlaybackDebug(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var settings: PlaybackSettings

    // Android ne garde qu'une référence faible vers cet écouteur : il doit rester un champ.
    private val settingsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PlaybackSettings.KEY_PAUSE_ON_NOISY) {
                session?.player?.exoPlayer
                    ?.setHandleAudioBecomingNoisy(settings.pauseOnNoisy)
            }
            if (key == PlaybackSettings.KEY_SKIP_SILENCE) {
                session?.player?.exoPlayer?.skipSilenceEnabled = settings.skipSilence
            }
            if (key == PlaybackSettings.KEY_ENDLESS_QUEUE) endlessQueue?.check()
            if (key == PlaybackSettings.KEY_SPEED || key == PlaybackSettings.KEY_KEEP_PITCH) {
                crossfade?.applyPlaybackParameters()
            }
            if (key == PlaybackSettings.KEY_CROSSFADE ||
                key == PlaybackSettings.KEY_SKIP_SILENCE ||
                key == PlaybackSettings.KEY_REPLAY_GAIN_MODE ||
                key == PlaybackSettings.KEY_REPLAY_GAIN_PREAMP
            ) {
                crossfade?.onSettingsChanged()
            }
        }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (settings.lockScreenPlayer && Settings.canDrawOverlays(context) &&
                session?.player?.isPlaying == true
            ) {
                startActivity(
                    Intent(context, LockScreenActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        setListener(
            object : MediaSessionService.Listener {
                override fun onForegroundServiceStartNotAllowedException() = autoplay.onForegroundRefused()
            },
        )
        settings = PlaybackSettings(this)
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Jamais la session 0 : elle désigne la sortie de tout le téléphone, pas Ongaku seul.
        audioSessionId = getSystemService(AudioManager::class.java).generateAudioSessionId()
            .takeIf { it > 0 } ?: C.AUDIO_SESSION_ID_UNSET
        val player = buildPlayer(isActive = true)

        val launchIntent: Intent? = packageManager.getLaunchIntentForPackage(packageName)
        val appData = AppDataRepository.get(this)
        val builder = MediaLibrarySession.Builder(
            this,
            sessionPlayer(player),
            ResumptionCallback(this, scope, autoplay, {
                sleepTimer
            }, abRepeat, ::onFirstController, ::isCarSystemApp, appData::toggleFavorite),
        )
        if (launchIntent != null) {
            builder.setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        session = builder.build()
        // Les boutons suivent le morceau en cours, la lecture aléatoire et les favoris.
        player.addListener(buttonsListener)
        scope.launch { appData.state.map { it.favorites }.distinctUntilChanged().collect { refreshButtons() } }
        refreshButtons()
        stateKeeper = PlaybackStateKeeper(this, player, scope, settings)
        debug.attach(player)
        crossfade = CrossfadeController(
            player,
            settings,
            PlayCounts(this),
            ListeningHistory.get(this),
            UnreadableFiles(this),
            createPlayer = { buildPlayer(isActive = false) },
            log = debug::log,
            onPlayerSwapped = { next ->
                session?.player = sessionPlayer(next)
                debug.attach(next)
                next.addListener(buttonsListener)
                refreshButtons()
                stateKeeper?.switchTo(next)
                sleepTimer?.onPlayerSwapped(next)
                abRepeat.clear()
                endlessQueue?.switchTo(next)
            },
        )
        crossfade?.applyPlaybackParameters()
        sleepTimer = SleepTimer(this, settings) { crossfade }.also { it.restore() }
        endlessQueue = EndlessQueue(this, scope, settings, player)
        // Un minuteur « fin du morceau » annulé : la file peut de nouveau se compléter.
        scope.launch { SleepTimer.state.collect { endlessQueue?.check() } }
        settings.prefs.registerOnSharedPreferenceChangeListener(settingsListener)
    }

    private var accepted = false

    /**
     * Ce qui coûte attend un premier contrôleur accepté : une application refusée qui se lie au
     * service ne le déclenche pas.
     */
    private fun onFirstController() {
        if (accepted) return
        accepted = true
        if (audioSessionId != C.AUDIO_SESSION_ID_UNSET) effects = AudioEffects(this, audioSessionId)
        // Lecture lancée sans ouvrir Ongaku (Bluetooth, voiture) : la sauvegarde due part aussi.
        AppDataRepository.get(this).autoBackupIfDue()
    }

    private val notificationActions by lazy { NotificationActions(this) }

    private val buttonsListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) refreshButtons()
        }
    }

    /** Boutons « favori » et « lecture aléatoire » de la notification, d'après l'état du moment. */
    private fun refreshButtons() {
        val current = session ?: return
        current.setMediaButtonPreferences(
            notificationActions.buttons(current.player, AppDataRepository.get(this).state.value.favorites),
        )
    }

    private fun sessionPlayer(exo: ExoPlayer) = SessionPlayer(exo) { settings.previousAlwaysSkips }

    /**
     * Le lecteur actif gère le focus audio et le débranchement des écouteurs ; un lecteur de relève
     * pour le fondu enchaîné ne les prend qu'en devenant actif.
     */
    private fun buildPlayer(isActive: Boolean): ExoPlayer = ExoPlayer.Builder(this)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */
            isActive,
        )
        .setHandleAudioBecomingNoisy(isActive && settings.pauseOnNoisy)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()
        .also { it.skipSilenceEnabled = settings.skipSilence }
        .also { if (audioSessionId != C.AUDIO_SESSION_ID_UNSET) it.audioSessionId = audioSessionId }

    /** Voir [SessionAccess] : les autres applications reçoivent null et ne peuvent pas se connecter. */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        val pkg = controllerInfo.packageName
        return session.takeIf { SessionAccess.bindingAllowed(pkg, packageName, controllerInfo.isTrusted, isCarSystemApp(pkg)) }
    }

    /** Installée avec le système (éventuellement mise à jour depuis) : voir [SessionAccess.CAR_PACKAGES]. */
    private fun isCarSystemApp(pkg: String): Boolean = pkg in SessionAccess.CAR_PACKAGES && isSystemApp(pkg)

    private fun isSystemApp(pkg: String): Boolean = try {
        val flags = packageManager.getApplicationInfo(pkg, 0).flags
        flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        isRunning = false
        unregisterReceiver(screenOffReceiver)
        settings.prefs.unregisterOnSharedPreferenceChangeListener(settingsListener)
        stateKeeper?.release()
        stateKeeper = null
        debug.release()
        autoplay.stop()
        endlessQueue?.release()
        endlessQueue = null
        abRepeat.clear()
        sleepTimer?.release()
        sleepTimer = null
        effects?.release()
        effects = null
        scope.cancel()
        crossfade?.release()
        crossfade = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        /** Le service existe (même processus que la tuile). */
        @Volatile
        var isRunning = false
            private set
    }
}
