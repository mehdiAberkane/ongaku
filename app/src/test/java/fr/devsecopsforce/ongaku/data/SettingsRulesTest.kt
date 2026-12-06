package fr.devsecopsforce.ongaku.data

import android.content.Context
import androidx.core.content.edit
import fr.devsecopsforce.ongaku.ui.LIBRARY_TABS
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SettingsRulesTest {

    private val context = RuntimeEnvironment.getApplication()

    /** Réglages tels que l'application actuelle les enregistre. */
    private val current: Map<String, Map<String, Any>> = mapOf(
        "ongaku_settings" to mapOf(
            "crossfade_seconds" to 6,
            "pause_on_noisy" to false,
            "merge_featuring" to true,
            "sleep_fade" to false,
            "player_gestures" to true,
            "smart_list_size" to 100,
            "playback_speed" to 1.25f,
            "keep_pitch" to false,
            "resume_threshold_minutes" to 20,
            "skip_seconds" to 30,
            "listened_ms" to 1_795_000_000_000L,
        ),
        "ongaku_appearance" to mapOf(
            "theme_mode" to "DARK",
            "accent" to -16_744_193,
            "pure_black" to true,
            "background_dim" to 0.72f,
            "background_blur" to 12,
            "cover_shape" to "CIRCLE",
            "accent_from_artwork" to false,
            "text_scale" to 1.15f,
            "compact_list" to true,
            "player_dim" to 0.08f,
            "start_tab" to 6,
        ),
        "ongaku_library_filter" to mapOf(
            "min_seconds" to 30,
            "max_seconds" to 0,
            "excluded_extensions" to setOf("ogg", "wav"),
            "watch_all_folders" to false,
            "watched_folders" to setOf("Music/Albums", "Download"),
        ),
        "ongaku_library_sort" to mapOf("track_sort" to "ARTIST", "album_sort" to "NAME", "album_grid" to true),
        "ongaku_equalizer" to mapOf("enabled" to true, "preset" to -1, "band_levels" to "300,-150,0,0,1200", "bass_strength" to 500),
    )

    private fun roundTrip(settings: Map<String, Map<String, *>>): Map<String, Map<String, Any>> {
        val text = PlaylistBackup.serialize(AppData(), emptyList(), extras = PlaylistBackup.Extras(settings = settings))
        return PlaylistBackup.parse(text, emptyList()).settings
    }

    @Test
    fun `une sauvegarde de version 2 actuelle est relue telle quelle`() {
        assertEquals(current, roundTrip(current))
    }

    @Test
    fun `les clés connues existent bien dans l'application`() {
        assertEquals(LIBRARY_TABS.size, SettingsRules.LIBRARY_TAB_COUNT)
        assertTrue(enumValues<TrackSort>().any { it.name == "ARTIST" })
    }

    @Test
    fun `un type faux est ignoré`() {
        val settings = mapOf(
            "ongaku_settings" to mapOf("crossfade_seconds" to "x", "pause_on_noisy" to 1, "listened_ms" to 5),
            "ongaku_appearance" to mapOf("text_scale" to 1, "theme_mode" to true, "accent" to 3L),
            "ongaku_library_filter" to mapOf("excluded_extensions" to "mp3", "watched_folders" to setOf(""), "min_seconds" to 1.5f),
            "ongaku_equalizer" to mapOf("band_levels" to setOf("1"), "enabled" to "true"),
        )
        assertEquals(emptyMap<String, Map<String, Any>>(), SettingsRules.sanitize(settings))
    }

    @Test
    fun `un type faux écrit à la main dans le fichier est ignoré`() {
        // ["s", "x"] annonce une chaîne : la relecture la lit comme telle, puis la règle la refuse.
        val json = JSONObject(PlaylistBackup.serialize(AppData(), emptyList()))
            .put("settings", JSONObject("""{"ongaku_settings":{"crossfade_seconds":["s","x"],"sleep_fade":["b",false]}}"""))
        val parsed = PlaylistBackup.parse(json.toString(), emptyList()).settings
        assertEquals(mapOf("ongaku_settings" to mapOf<String, Any>("sleep_fade" to false)), parsed)
    }

    @Test
    fun `une clé inconnue, d'un autre fichier ou propre au téléphone est ignorée`() {
        val settings = mapOf(
            "ongaku_settings" to mapOf(
                "inconnue" to true,
                "bluetooth_autoplay" to true,
                "bluetooth_devices" to setOf("00:11:22:33:44:55"),
                "lock_screen_player" to true,
                "sleep_fade" to true,
            ),
            "ongaku_auto_backup" to mapOf("enabled" to true),
            "ongaku_appearance" to mapOf("crossfade_seconds" to 4),
        )
        assertEquals(mapOf("ongaku_settings" to mapOf<String, Any>("sleep_fade" to true)), SettingsRules.sanitize(settings))
        SettingsRules.DEVICE_KEYS.forEach { (file, keys) ->
            keys.forEach { key -> assertEquals(null, roundTrip(mapOf(file to mapOf(key to true)))[file]?.get(key)) }
        }
    }

    @Test
    fun `une valeur extrême est ignorée`() {
        val settings = mapOf(
            "ongaku_settings" to mapOf(
                "crossfade_seconds" to 13,
                "smart_list_size" to 1_000_000,
                "listened_ms" to -1L,
            ),
            "ongaku_appearance" to mapOf(
                "text_scale" to 40f,
                "background_blur" to Int.MAX_VALUE,
                "background_dim" to -0.1f,
                "player_dim" to 1f,
                "start_tab" to 7,
                "theme_mode" to "NEON",
            ),
            "ongaku_library_filter" to mapOf(
                "min_seconds" to -5,
                "excluded_extensions" to (1..101).map { "e$it" }.toSet(),
            ),
            "ongaku_library_sort" to mapOf("track_sort" to "RANDOM"),
            "ongaku_equalizer" to mapOf(
                "bass_strength" to 1001,
                "preset" to -2,
                "band_levels" to "1,2;rm -rf",
            ),
        )
        assertEquals(emptyMap<String, Map<String, Any>>(), SettingsRules.sanitize(settings))
        // Les bornes elles-mêmes restent permises.
        val limits = mapOf(
            "ongaku_settings" to mapOf<String, Any>(
                "crossfade_seconds" to 12,
                "smart_list_size" to 25,
                "replaygain_mode" to "ALBUM",
                "replaygain_preamp_db" to -12,
            ),
            "ongaku_appearance" to mapOf<String, Any>("text_scale" to 0.85f, "background_blur" to 24, "start_tab" to 0),
            "ongaku_equalizer" to mapOf<String, Any>("band_levels" to ""),
        )
        assertEquals(limits, SettingsRules.sanitize(limits))
    }

    @Test
    fun `un réglage enregistré avec un mauvais type ne fait pas planter la lecture`() {
        context.getSharedPreferences("ongaku_settings", Context.MODE_PRIVATE).edit(commit = true) {
            putString("crossfade_seconds", "x")
            putInt("pause_on_noisy", 3)
            putString("listened_ms", "beaucoup")
            putInt("bluetooth_devices", 1)
            putInt("replaygain_mode", 2)
            putString("replaygain_preamp_db", "fort")
        }
        val playback = PlaybackSettings(context)
        assertEquals(ReplayGainMode.OFF, playback.replayGainMode)
        assertEquals(0, playback.replayGainPreampDb)
        assertEquals(0, playback.crossfadeSeconds)
        assertEquals(true, playback.pauseOnNoisy)
        assertEquals(0L, playback.listenedMs)
        assertEquals(emptySet<String>(), playback.bluetoothDevices)

        context.getSharedPreferences("ongaku_appearance", Context.MODE_PRIVATE).edit(commit = true) {
            putInt("theme_mode", 2)
            putString("text_scale", "grand")
            putInt("start_tab", 99)
        }
        val store = AppearanceStore.get(context)
        store.reload()
        assertEquals(Appearance(), store.state.value)

        context.getSharedPreferences("ongaku_library_filter", Context.MODE_PRIVATE).edit(commit = true) {
            putString("excluded_extensions", "mp3")
            putLong("min_seconds", 4L)
        }
        val filter = LibraryFilterStore.get(context)
        filter.reload()
        assertEquals(LibraryFilter(), filter.state.value)

        context.getSharedPreferences(EqualizerSettings.PREFS, Context.MODE_PRIVATE).edit(commit = true) {
            putBoolean("band_levels", true)
            putString("bass_strength", "fort")
        }
        val equalizer = EqualizerSettings(context)
        assertEquals("", equalizer.bandLevels)
        assertEquals(0, equalizer.bassStrength)

        context.getSharedPreferences("ongaku_library_sort", Context.MODE_PRIVATE).edit(commit = true) {
            putInt("track_sort", 1)
        }
        assertEquals(TrackSort.TITLE, LibrarySortStore(context).trackSort)
    }
}
