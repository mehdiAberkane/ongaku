package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Sauvegarde automatique : une archive complète ([BackupArchive]) datée, écrite dans un dossier
 * choisi une fois par l'utilisateur (éventuellement synchronisé par une autre application), à
 * l'ouverture d'Ongaku ou au démarrage de la lecture quand elle est due. Les données ne changent
 * que quand Ongaku est utilisé : il n'y a rien à sauvegarder entre deux utilisations.
 */
object AutoBackupRules {
    val INTERVALS_DAYS = listOf(1, 7, 30)
    val KEEP_COUNTS = listOf(3, 5, 10)
    const val DEFAULT_INTERVAL_DAYS = 7
    const val DEFAULT_KEEP = 5

    /** Seuls les fichiers à ce nom sont ceux d'Ongaku : les autres ne sont jamais supprimés. */
    const val PREFIX = "ongaku-auto-"
    const val SUFFIX = ".zip"

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Marge : une sauvegarde quotidienne faite à 18 h reste due le lendemain à 17 h 30. */
    private const val SLACK_MS = 60L * 60 * 1000

    private val NAME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")

    fun isDue(enabled: Boolean, hasFolder: Boolean, lastRunMs: Long, nowMs: Long, intervalDays: Int): Boolean =
        // Une dernière sauvegarde dans le futur (date du téléphone corrigée) ne bloque pas les suivantes.
        enabled && hasFolder && (lastRunMs <= 0 || nowMs < lastRunMs || nowMs - lastRunMs >= intervalDays * DAY_MS - SLACK_MS)

    /** « ongaku-auto-2026-11-22-183000.zip » : l'ordre alphabétique est l'ordre chronologique. */
    fun fileName(at: LocalDateTime): String = PREFIX + at.format(NAME_FORMAT) + SUFFIX

    fun isOurs(name: String): Boolean = name.startsWith(PREFIX) && name.endsWith(SUFFIX)

    /** Sauvegardes d'Ongaku à supprimer pour n'en garder que les [keep] plus récentes. */
    fun toDelete(names: List<String>, keep: Int): List<String> = names.filter(::isOurs).sortedDescending().drop(keep.coerceAtLeast(1))

    /** À partir de combien d'échecs de suite l'ouverture d'Ongaku le signale. */
    const val WARN_AFTER_FAILURES = 2

    /**
     * Il y a quelque chose à sauvegarder : une liste, un favori, une écoute, une correction ou une
     * image. Sans cela (application réinstallée, puis même dossier choisi), une sauvegarde vide
     * chasserait les bonnes par la rotation. Une perte partielle est traitée par [sharpDrop].
     */
    fun hasContent(data: AppData, plays: Int): Boolean =
        plays > 0 || data.favorites.isNotEmpty() || data.playlists.isNotEmpty() || data.ruleLists.isNotEmpty() ||
            data.tagEdits.isNotEmpty() || data.trackBackgrounds.isNotEmpty() || data.albumBackgrounds.isNotEmpty() ||
            data.appBackground != null || data.playerBackground != null || data.widgetBackground != null

    /**
     * Les listes, les favoris ou les écoutes sont tombés à moins de la moitié (et d'au moins
     * [MIN_DROP]) depuis la dernière sauvegarde de référence : perte probable, la rotation attend.
     */
    fun sharpDrop(previous: BackupContent?, current: BackupContent): Boolean {
        if (previous == null) return false
        fun dropped(before: Int, now: Int) = before - now >= MIN_DROP && now * 2 < before
        return dropped(previous.lists, current.lists) || dropped(previous.favorites, current.favorites) ||
            dropped(previous.plays, current.plays)
    }

    private const val MIN_DROP = 3

    /** Prévenir à l'ouverture : la sauvegarde est active et a échoué plusieurs fois de suite. */
    fun shouldWarn(enabled: Boolean, failures: Int): Boolean = enabled && failures >= WARN_AFTER_FAILURES

    fun interval(stored: Int): Int = if (stored in INTERVALS_DAYS) stored else DEFAULT_INTERVAL_DAYS

    fun keep(stored: Int): Int = if (stored in KEEP_COUNTS) stored else DEFAULT_KEEP

    /** Dossier lisible à partir de l'identifiant Android : « primary:Download/Ongaku » → « Download/Ongaku ». */
    fun folderLabel(treeDocumentId: String): String = treeDocumentId.substringAfter(':').ifEmpty { treeDocumentId }
}

/** Ce que contient une sauvegarde, pour repérer une perte d'une fois sur l'autre. */
data class BackupContent(val lists: Int, val favorites: Int, val plays: Int)

/** Réglages de la sauvegarde automatique ; propres à ce téléphone, ils ne sont pas eux-mêmes sauvegardés. */
class AutoBackupSettings(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("ongaku_auto_backup", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_ENABLED, value) }

    var intervalDays: Int
        get() = AutoBackupRules.interval(prefs.getInt(KEY_INTERVAL, AutoBackupRules.DEFAULT_INTERVAL_DAYS))
        set(value) = prefs.edit { putInt(KEY_INTERVAL, AutoBackupRules.interval(value)) }

    var keep: Int
        get() = AutoBackupRules.keep(prefs.getInt(KEY_KEEP, AutoBackupRules.DEFAULT_KEEP))
        set(value) = prefs.edit { putInt(KEY_KEEP, AutoBackupRules.keep(value)) }

    /** Dossier choisi (adresse donnée par le sélecteur d'Android, avec un accès permanent). */
    var folderUri: String?
        get() = prefs.getString(KEY_FOLDER, null)
        set(value) = prefs.edit { putString(KEY_FOLDER, value) }

    var lastRunMs: Long
        get() = prefs.getLong(KEY_LAST_RUN, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_RUN, value) }

    /** Tentatives échouées de suite (dossier supprimé, accès retiré, stockage plein…) ; 0 après une réussite. */
    var failures: Int
        // Avant le compteur, seul « la dernière a échoué » était gardé.
        get() = prefs.getInt(KEY_FAILURES, if (prefs.getBoolean(KEY_FAILED, false)) 1 else 0)
        set(value) = prefs.edit {
            putInt(KEY_FAILURES, value.coerceAtLeast(0))
            remove(KEY_FAILED)
        }

    val lastFailed: Boolean get() = failures > 0

    /** Contenu de la dernière sauvegarde après laquelle les anciennes ont pu être supprimées. */
    var reference: BackupContent?
        get() = if (!prefs.contains(KEY_LISTS)) {
            null
        } else {
            BackupContent(prefs.getInt(KEY_LISTS, 0), prefs.getInt(KEY_FAVORITES, 0), prefs.getInt(KEY_PLAYS, 0))
        }
        set(value) = prefs.edit {
            if (value == null) {
                remove(KEY_LISTS)
                remove(KEY_FAVORITES)
                remove(KEY_PLAYS)
            } else {
                putInt(KEY_LISTS, value.lists)
                putInt(KEY_FAVORITES, value.favorites)
                putInt(KEY_PLAYS, value.plays)
            }
        }

    /** Les anciennes sauvegardes sont toutes gardées ([AutoBackupRules.sharpDrop]). */
    var held: Boolean
        get() = prefs.getBoolean(KEY_HELD, false)
        set(value) = prefs.edit { putBoolean(KEY_HELD, value) }

    /** La baisse est voulue : la prochaine sauvegarde sert de référence et la rotation reprend. */
    fun acceptDrop() {
        reference = null
        held = false
    }

    /**
     * Document en cours d'écriture : s'il est encore là au passage suivant, l'écriture a été
     * interrompue (application arrêtée) et le fichier incomplet est supprimé.
     */
    var pendingDocument: String?
        get() = prefs.getString(KEY_PENDING, null)
        set(value) = prefs.edit(commit = true) { if (value == null) remove(KEY_PENDING) else putString(KEY_PENDING, value) }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_INTERVAL = "interval_days"
        const val KEY_KEEP = "keep"
        const val KEY_FOLDER = "folder_uri"
        const val KEY_LAST_RUN = "last_run_ms"
        const val KEY_FAILED = "last_failed"
        const val KEY_FAILURES = "failures"
        const val KEY_PENDING = "pending_document"
        const val KEY_LISTS = "reference_lists"
        const val KEY_FAVORITES = "reference_favorites"
        const val KEY_PLAYS = "reference_plays"
        const val KEY_HELD = "rotation_held"
    }
}
