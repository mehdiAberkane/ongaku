package fr.devsecopsforce.ongaku.data

import fr.devsecopsforce.ongaku.data.PlaylistBackup.Imported

/**
 * Ce qu'on reprend d'une sauvegarde : l'utilisateur voit d'abord un aperçu ([summarize]), coche les
 * parties voulues, et seulement alors [select] ne laisse passer que celles-ci.
 */
object BackupSelection {
    enum class Part {
        /** Listes de lecture, favoris et notes. */
        PLAYLISTS,
        RULE_LISTS,

        /** Historique d'écoute, compteurs par morceau et temps total écouté. */
        HISTORY,

        /** Corrections de tags et pochettes corrigées. */
        TAG_EDITS,

        /** Images de fond : application, lecteur, widget, morceaux, albums. */
        IMAGES,

        /** Réglages : ils remplacent ceux du téléphone, donc décochés au départ. */
        SETTINGS,
    }

    val DEFAULT_PARTS: Set<Part> = Part.entries.toSet() - Part.SETTINGS

    private const val MAIN_SETTINGS = "ongaku_settings"

    data class Summary(
        val createdAtMs: Long?,
        val appVersion: String?,
        val playlists: Int,
        val favorites: Int,
        val ruleLists: Int,
        val plays: Int,
        val playCounts: Int,
        val tagEdits: Int,
        val images: Int,
        val settingsFiles: Int,
        val missing: Int,
        val ratings: Int = 0,
    ) {
        /** Nombre d'éléments d'une partie : 0 quand la sauvegarde n'a rien à reprendre. */
        fun countOf(part: Part): Int = when (part) {
            Part.PLAYLISTS -> playlists + favorites + ratings
            Part.RULE_LISTS -> ruleLists
            Part.HISTORY -> plays + playCounts
            Part.TAG_EDITS -> tagEdits
            Part.IMAGES -> images
            Part.SETTINGS -> settingsFiles
        }
    }

    fun summarize(imported: Imported) = Summary(
        createdAtMs = imported.createdAtMs,
        appVersion = imported.appVersion,
        playlists = imported.playlists.size,
        favorites = imported.favorites.size,
        ruleLists = imported.ruleLists.size,
        plays = imported.history.size,
        playCounts = imported.playCounts.size,
        tagEdits = imported.tagEdits.size,
        images = listOfNotNull(imported.appImage, imported.playerImage, imported.widgetImage).size +
            imported.trackImages.size + imported.albumImages.size,
        settingsFiles = imported.settings.count { it.value.isNotEmpty() },
        missing = imported.missingList.size,
        ratings = imported.ratings.size,
    )

    /**
     * La sauvegarde réduite aux [parts] : le reste est vidé, donc ni écrit ni copié par l'import.
     * Le temps total écouté suit l'historique : il se fusionne (on garde le plus grand) même quand
     * les réglages ne sont pas repris.
     */
    fun select(imported: Imported, parts: Set<Part>): Imported {
        val listened = imported.settings[MAIN_SETTINGS]?.get(SettingsRules.LISTENED_KEY)
        val settings = when {
            Part.SETTINGS in parts -> imported.settings
            Part.HISTORY in parts && listened != null -> mapOf(MAIN_SETTINGS to mapOf(SettingsRules.LISTENED_KEY to listened))
            else -> emptyMap()
        }
        val images = Part.IMAGES in parts
        val history = Part.HISTORY in parts
        return imported.copy(
            favorites = if (Part.PLAYLISTS in parts) imported.favorites else emptySet(),
            playlists = if (Part.PLAYLISTS in parts) imported.playlists else emptyList(),
            ratings = if (Part.PLAYLISTS in parts) imported.ratings else emptyMap(),
            ruleLists = if (Part.RULE_LISTS in parts) imported.ruleLists else emptyList(),
            history = if (history) imported.history else emptyList(),
            listeningDays = if (history) imported.listeningDays else emptyMap(),
            playCounts = if (history) imported.playCounts else emptyMap(),
            tagEdits = if (Part.TAG_EDITS in parts) imported.tagEdits else emptyMap(),
            settings = settings,
            appImage = imported.appImage.takeIf { images },
            playerImage = imported.playerImage.takeIf { images },
            widgetImage = imported.widgetImage.takeIf { images },
            trackImages = if (images) imported.trackImages else emptyMap(),
            albumImages = if (images) imported.albumImages else emptyMap(),
        )
    }
}
