package fr.devsecopsforce.ongaku.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class CoverShape { ROUNDED, CIRCLE, SQUARE }

data class Appearance(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Couleur ARGB choisie ; null utilise les couleurs du système. */
    val accent: Int? = null,
    val pureBlack: Boolean = false,
    val backgroundDim: Float = 0.72f,
    val backgroundBlur: Int = 0,
    val coverShape: CoverShape = CoverShape.ROUNDED,
    val accentFromArtwork: Boolean = false,
    val textScale: Float = 1f,
    val compactList: Boolean = false,
    val playerDim: Float = 0.08f,
    val startTab: Int = 0,
)

/** Instance unique : l'application et l'écran de verrouillage suivent les mêmes réglages. */
class AppearanceStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("ongaku_appearance", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Appearance> = _state.asStateFlow()

    /** Couleur tirée de la pochette en cours ; jamais enregistrée, elle change avec le morceau. */
    val artworkAccent = MutableStateFlow<Int?>(null)

    /** Relit les préférences, après la restauration d'une sauvegarde. */
    fun reload() {
        _state.value = load()
    }

    fun update(transform: (Appearance) -> Appearance) {
        val updated = transform(_state.value)
        _state.value = updated
        prefs.edit {
            putString("theme_mode", updated.themeMode.name)
            if (updated.accent == null) remove("accent") else putInt("accent", updated.accent)
            putBoolean("pure_black", updated.pureBlack)
            putFloat("background_dim", updated.backgroundDim)
            putInt("background_blur", updated.backgroundBlur)
            putString("cover_shape", updated.coverShape.name)
            putBoolean("accent_from_artwork", updated.accentFromArtwork)
            putFloat("text_scale", updated.textScale)
            putBoolean("compact_list", updated.compactList)
            putFloat("player_dim", updated.playerDim)
            putInt("start_tab", updated.startTab)
        }
    }

    private fun load(): Appearance {
        val defaults = Appearance()
        return Appearance(
            themeMode = enumValue(prefs.stringOrNull("theme_mode"), defaults.themeMode),
            accent = if (prefs.contains("accent")) prefs.intOr("accent", 0) else null,
            pureBlack = prefs.booleanOr("pure_black", defaults.pureBlack),
            backgroundDim = prefs.floatOr("background_dim", defaults.backgroundDim),
            backgroundBlur = prefs.intOr("background_blur", defaults.backgroundBlur),
            coverShape = enumValue(prefs.stringOrNull("cover_shape"), defaults.coverShape),
            accentFromArtwork = prefs.booleanOr("accent_from_artwork", defaults.accentFromArtwork),
            textScale = prefs.floatOr("text_scale", defaults.textScale),
            compactList = prefs.booleanOr("compact_list", defaults.compactList),
            playerDim = prefs.floatOr("player_dim", defaults.playerDim),
            startTab = prefs.intOr("start_tab", defaults.startTab)
                .takeIf { it in 0 until SettingsRules.LIBRARY_TAB_COUNT } ?: defaults.startTab,
        )
    }

    private inline fun <reified T : Enum<T>> enumValue(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    companion object {
        @Volatile
        private var instance: AppearanceStore? = null

        fun get(context: Context): AppearanceStore = instance ?: synchronized(this) {
            instance ?: AppearanceStore(context.applicationContext).also { instance = it }
        }
    }
}
