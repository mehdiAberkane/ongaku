package fr.devsecopsforce.ongaku.data

/**
 * Réglages qu'une sauvegarde peut reprendre : pour chaque fichier de préférences, les clés connues,
 * leur type et leurs bornes. Une clé inconnue, d'un autre type ou hors bornes est ignorée : un
 * fichier trafiqué, ou écrit par une autre version, ne peut ni faire planter l'application ni lui
 * donner une valeur que l'écran des réglages ne permet pas.
 */
object SettingsRules {
    /** Nombre d'onglets de la bibliothèque (voir `LIBRARY_TABS`) : bornes de l'onglet au démarrage. */
    const val LIBRARY_TAB_COUNT = 7

    /** Temps total d'écoute : fusionné (le plus grand gardé), jamais remplacé. */
    const val LISTENED_KEY = "listened_ms"

    /** Ce qu'une valeur doit être pour être reprise. */
    sealed interface Rule {
        fun accepts(value: Any): Boolean
    }

    private object Bool : Rule {
        override fun accepts(value: Any) = value is Boolean
    }

    private class IntIn(val range: IntRange) : Rule {
        override fun accepts(value: Any) = value is Int && value in range
    }

    private class IntOf(val allowed: Collection<Int>) : Rule {
        override fun accepts(value: Any) = value is Int && value in allowed
    }

    private object AnyInt : Rule {
        override fun accepts(value: Any) = value is Int
    }

    private class LongIn(val range: LongRange) : Rule {
        override fun accepts(value: Any) = value is Long && value in range
    }

    private class FloatIn(val min: Float, val max: Float) : Rule {
        override fun accepts(value: Any) = value is Float && value >= min && value <= max
    }

    private class OneOf(val names: Set<String>) : Rule {
        override fun accepts(value: Any) = value is String && value in names
    }

    private class Matching(val pattern: Regex) : Rule {
        override fun accepts(value: Any) = value is String && pattern.matches(value)
    }

    private class StringSet(val maxItems: Int, val maxLength: Int) : Rule {
        override fun accepts(value: Any) = value is Set<*> && value.size <= maxItems &&
            value.all { it is String && it.isNotEmpty() && it.length <= maxLength }
    }

    private inline fun <reified T : Enum<T>> names() = enumValues<T>().map { it.name }.toSet()

    /** Durée en secondes du filtre de la bibliothèque : six chiffres au plus, comme le champ. */
    private val SECONDS = IntIn(0..999_999)

    private val RULES: Map<String, Map<String, Rule>> = mapOf(
        "ongaku_settings" to mapOf(
            "crossfade_seconds" to IntIn(0..PlaybackSettings.MAX_CROSSFADE_SECONDS),
            "replaygain_mode" to OneOf(names<ReplayGainMode>()),
            "replaygain_preamp_db" to IntIn(ReplayGain.MIN_PREAMP_DB..ReplayGain.MAX_PREAMP_DB),
            "pause_on_noisy" to Bool,
            "previous_always_skips" to Bool,
            "merge_featuring" to Bool,
            "sleep_fade" to Bool,
            "skip_silence" to Bool,
            "player_gestures" to Bool,
            "smart_list_size" to IntOf(SmartLists.SIZES),
            "playback_speed" to FloatIn(PlaybackRules.MIN_SPEED, PlaybackRules.MAX_SPEED),
            "keep_pitch" to Bool,
            "endless_queue" to Bool,
            "resume_threshold_minutes" to IntOf(PlaybackRules.RESUME_THRESHOLDS_MIN),
            "skip_seconds" to IntOf(PlaybackRules.SKIP_SECONDS),
            LISTENED_KEY to LongIn(0..Long.MAX_VALUE),
        ),
        "ongaku_appearance" to mapOf(
            "theme_mode" to OneOf(names<ThemeMode>()),
            "accent" to AnyInt,
            "pure_black" to Bool,
            "background_dim" to FloatIn(0f, 0.9f),
            "background_blur" to IntIn(0..24),
            "cover_shape" to OneOf(names<CoverShape>()),
            "accent_from_artwork" to Bool,
            "text_scale" to FloatIn(0.85f, 1.3f),
            "compact_list" to Bool,
            "player_dim" to FloatIn(0f, 0.9f),
            "start_tab" to IntIn(0 until LIBRARY_TAB_COUNT),
        ),
        "ongaku_library_filter" to mapOf(
            "min_seconds" to SECONDS,
            "max_seconds" to SECONDS,
            "excluded_extensions" to StringSet(maxItems = 100, maxLength = 16),
            "watch_all_folders" to Bool,
            "watched_folders" to StringSet(maxItems = 5_000, maxLength = 4_096),
        ),
        "ongaku_library_sort" to mapOf(
            "track_sort" to OneOf(names<TrackSort>()),
            "album_sort" to OneOf(names<AlbumSort>()),
            "album_grid" to Bool,
        ),
        "ongaku_equalizer" to mapOf(
            "enabled" to Bool,
            "preset" to IntIn(EqualizerSettings.CUSTOM..1_000),
            // Millibels séparés par des virgules ; relus ensuite contre les bandes du téléphone.
            "band_levels" to Matching(Regex("""(-?\d{1,5}(,-?\d{1,5}){0,63})?""")),
            "bass_strength" to IntIn(0..EqualizerLevels.MAX_BASS),
        ),
    )

    /**
     * Réglages propres à ce téléphone : lecture automatique à la connexion d'un appareil Bluetooth
     * (et ses appareils), lecteur sur l'écran de verrouillage. Ils restent dans l'archive, mais un
     * fichier ne les active jamais.
     */
    val DEVICE_KEYS: Map<String, Set<String>> = mapOf(
        "ongaku_settings" to setOf("bluetooth_autoplay", "bluetooth_devices", "lock_screen_player"),
    )

    /** Ce qui peut être repris d'une sauvegarde ; les fichiers sans aucune valeur valable disparaissent. */
    fun sanitize(settings: Map<String, Map<String, Any>>): Map<String, Map<String, Any>> = settings.mapNotNull { (file, values) ->
        val rules = RULES[file] ?: return@mapNotNull null
        values.filter { (key, value) -> rules[key]?.accepts(value) == true }
            .takeIf { it.isNotEmpty() }
            ?.let { file to it }
    }.toMap()
}
