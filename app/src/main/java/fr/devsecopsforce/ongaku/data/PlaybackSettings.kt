package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class PlaybackSettings(context: Context) {
    val prefs: SharedPreferences =
        context.getSharedPreferences("ongaku_settings", Context.MODE_PRIVATE)

    var crossfadeSeconds: Int
        get() = prefs.intOr(KEY_CROSSFADE, 0).coerceIn(0, MAX_CROSSFADE_SECONDS)
        set(value) = prefs.edit { putInt(KEY_CROSSFADE, value) }

    /** Normalisation du volume d'après les étiquettes ReplayGain du fichier (voir [ReplayGain]). */
    var replayGainMode: ReplayGainMode
        get() = enumValues<ReplayGainMode>().firstOrNull { it.name == prefs.stringOrNull(KEY_REPLAY_GAIN_MODE) }
            ?: ReplayGainMode.OFF
        set(value) = prefs.edit { putString(KEY_REPLAY_GAIN_MODE, value.name) }

    /** Préamplification ajoutée au gain, en décibels. */
    var replayGainPreampDb: Int
        get() = prefs.intOr(KEY_REPLAY_GAIN_PREAMP, 0).coerceIn(ReplayGain.MIN_PREAMP_DB, ReplayGain.MAX_PREAMP_DB)
        set(value) = prefs.edit {
            putInt(KEY_REPLAY_GAIN_PREAMP, value.coerceIn(ReplayGain.MIN_PREAMP_DB, ReplayGain.MAX_PREAMP_DB))
        }

    var pauseOnNoisy: Boolean
        get() = prefs.booleanOr(KEY_PAUSE_ON_NOISY, true)
        set(value) = prefs.edit { putBoolean(KEY_PAUSE_ON_NOISY, value) }

    /** « Précédent » passe toujours au morceau précédent, au lieu de revenir d'abord au début. */
    var previousAlwaysSkips: Boolean
        get() = prefs.booleanOr(KEY_PREVIOUS_ALWAYS_SKIPS, false)
        set(value) = prefs.edit { putBoolean(KEY_PREVIOUS_ALWAYS_SKIPS, value) }

    /** Chercher les pochettes manquantes sur MusicBrainz et Cover Art Archive. Désactivé par défaut. */
    var onlineCovers: Boolean
        get() = prefs.booleanOr("online_covers", false)
        set(value) = prefs.edit { putBoolean("online_covers", value) }

    /** Sauter les passages silencieux (podcasts, livres audio). */
    var skipSilence: Boolean
        get() = prefs.booleanOr(KEY_SKIP_SILENCE, false)
        set(value) = prefs.edit { putBoolean(KEY_SKIP_SILENCE, value) }

    var lockScreenPlayer: Boolean
        get() = prefs.booleanOr(KEY_LOCK_SCREEN_PLAYER, false)
        set(value) = prefs.edit { putBoolean(KEY_LOCK_SCREEN_PLAYER, value) }

    var bluetoothAutoplay: Boolean
        get() = prefs.booleanOr(KEY_BLUETOOTH_AUTOPLAY, false)
        set(value) = prefs.edit { putBoolean(KEY_BLUETOOTH_AUTOPLAY, value) }

    /** Adresses des appareils choisis : contrairement au nom, elles ne changent jamais. */
    var bluetoothDevices: Set<String>
        get() = prefs.stringSetOrEmpty(KEY_BLUETOOTH_DEVICES)
        set(value) = prefs.edit { putStringSet(KEY_BLUETOOTH_DEVICES, value) }

    /** Range « A feat. B » sous l'artiste A dans la liste des artistes. */
    var mergeFeaturing: Boolean
        get() = prefs.booleanOr(KEY_MERGE_FEATURING, true)
        set(value) = prefs.edit { putBoolean(KEY_MERGE_FEATURING, value) }

    /** Minuteur de sommeil : le volume baisse sur la dernière minute avant l'arrêt. */
    var sleepFade: Boolean
        get() = prefs.booleanOr(KEY_SLEEP_FADE, true)
        set(value) = prefs.edit { putBoolean(KEY_SLEEP_FADE, value) }

    /** Gestes de l'écran de lecture et du mini-lecteur (voir [PlayerGestures]). */
    var playerGestures: Boolean
        get() = prefs.booleanOr(KEY_PLAYER_GESTURES, true)
        set(value) = prefs.edit { putBoolean(KEY_PLAYER_GESTURES, value) }

    /** Taille des listes automatiques (ajouts récents, plus écoutés…) : voir [SmartLists.SIZES]. */
    var smartListSize: Int
        get() = SmartLists.size(prefs.intOr(KEY_SMART_SIZE, SmartLists.DEFAULT_SIZE))
        set(value) = prefs.edit { putInt(KEY_SMART_SIZE, SmartLists.size(value)) }

    /** Vitesse de lecture, de 0,5 à 2 (voir [PlaybackRules]) : le service l'applique au lecteur. */
    var playbackSpeed: Float
        get() = PlaybackRules.speed(prefs.floatOr(KEY_SPEED, PlaybackRules.DEFAULT_SPEED))
        set(value) = prefs.edit { putFloat(KEY_SPEED, PlaybackRules.speed(value)) }

    /** Vrai : la vitesse change sans changer la hauteur du son ; faux : la hauteur suit la vitesse. */
    var keepPitch: Boolean
        get() = prefs.booleanOr(KEY_KEEP_PITCH, true)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_PITCH, value) }

    /** Durée en minutes à partir de laquelle un morceau se reprend où on l'a laissé ; 0 : jamais. */
    var resumeThresholdMinutes: Int
        get() = prefs.intOr(KEY_RESUME_MIN, PlaybackRules.DEFAULT_RESUME_MIN).takeIf { it in PlaybackRules.RESUME_THRESHOLDS_MIN }
            ?: PlaybackRules.DEFAULT_RESUME_MIN
        set(value) = prefs.edit { putInt(KEY_RESUME_MIN, value) }

    /** Durée en secondes des boutons d'avance et de recul. */
    var skipSeconds: Int
        get() = prefs.intOr(KEY_SKIP_SECONDS, PlaybackRules.DEFAULT_SKIP_SECONDS).takeIf { it in PlaybackRules.SKIP_SECONDS }
            ?: PlaybackRules.DEFAULT_SKIP_SECONDS
        set(value) = prefs.edit { putInt(KEY_SKIP_SECONDS, value) }

    /** « File sans fin » : à la fin de la file, des morceaux proches s'ajoutent. */
    var endlessQueue: Boolean
        get() = prefs.booleanOr(KEY_ENDLESS_QUEUE, false)
        set(value) = prefs.edit { putBoolean(KEY_ENDLESS_QUEUE, value) }

    var listenedMs: Long
        get() = prefs.longOr(KEY_LISTENED, 0)
        set(value) = prefs.edit { putLong(KEY_LISTENED, value) }

    companion object {
        const val MAX_CROSSFADE_SECONDS = 12
        const val KEY_PAUSE_ON_NOISY = "pause_on_noisy"
        const val KEY_PREVIOUS_ALWAYS_SKIPS = "previous_always_skips"
        const val KEY_CROSSFADE = "crossfade_seconds"
        const val KEY_REPLAY_GAIN_MODE = "replaygain_mode"
        const val KEY_REPLAY_GAIN_PREAMP = "replaygain_preamp_db"
        const val KEY_SPEED = "playback_speed"
        const val KEY_KEEP_PITCH = "keep_pitch"
        private const val KEY_RESUME_MIN = "resume_threshold_minutes"
        private const val KEY_SKIP_SECONDS = "skip_seconds"
        private const val KEY_LISTENED = "listened_ms"
        private const val KEY_LOCK_SCREEN_PLAYER = "lock_screen_player"
        private const val KEY_BLUETOOTH_AUTOPLAY = "bluetooth_autoplay"
        private const val KEY_BLUETOOTH_DEVICES = "bluetooth_devices"
        private const val KEY_MERGE_FEATURING = "merge_featuring"
        private const val KEY_SLEEP_FADE = "sleep_fade"
        const val KEY_SKIP_SILENCE = "skip_silence"
        private const val KEY_SMART_SIZE = "smart_list_size"
        const val KEY_PLAYER_GESTURES = "player_gestures"
        const val KEY_ENDLESS_QUEUE = "endless_queue"
    }
}
