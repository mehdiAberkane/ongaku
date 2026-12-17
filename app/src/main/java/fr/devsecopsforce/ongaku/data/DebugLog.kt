package fr.devsecopsforce.ongaku.data

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import fr.devsecopsforce.ongaku.BuildConfig
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Journal de débogage de la lecture (ONG-98) : quand l'utilisateur le déclenche dans les réglages,
 * les événements du lecteur (changements de morceau, sauts de position, pauses et leur cause…) sont
 * notés dans un fichier du stockage privé de l'application. Rien ne part sur le réseau : le fichier
 * s'enregistre ailleurs seulement quand l'utilisateur le demande. Éteint par défaut ; il garde les
 * [MAX_LINES] dernières lignes.
 */
object DebugLog {
    private const val PREFS = "ongaku_debug"
    private const val KEY_ENABLED = "enabled"
    private const val FILE = "debug.log"
    const val MAX_LINES = 3000
    private const val FLUSH_DELAY_MS = 1000L

    private val lock = Any()
    private var lines: ArrayDeque<String>? = null

    @Volatile
    private var enabled: Boolean? = null
    private var pendingFlush: ScheduledFuture<*>? = null
    private val executor by lazy {
        Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "ongaku-debug-log").apply { isDaemon = true } }
    }

    fun isEnabled(context: Context): Boolean = enabled ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLED, false)
        .also { enabled = it }

    /** Allume ou éteint le journal ; allumé, il commence par l'état des réglages qui touchent la lecture. */
    fun setEnabled(context: Context, on: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_ENABLED, on) }
        enabled = on
        if (on) {
            val settings = PlaybackSettings(app)
            add(
                app,
                "journal allumé : Ongaku ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
                    "${Build.MANUFACTURER} ${Build.MODEL}",
            )
            add(
                app,
                "réglages : fondu=${settings.crossfadeSeconds}s, normalisation=${settings.replayGainMode}, " +
                    "vitesse=${settings.playbackSpeed}, silences sautés=${settings.skipSilence}, " +
                    "reprise des longs morceaux=${settings.resumeThresholdMinutes} min, file sans fin=${settings.endlessQueue}",
            )
        } else {
            flushNow(app)
        }
    }

    /** Note une ligne datée ; sans effet tant que le journal est éteint. */
    fun add(context: Context, text: String, nowMs: Long = System.currentTimeMillis()) {
        if (!isEnabled(context)) return
        val app = context.applicationContext
        synchronized(lock) {
            val all = loaded(app)
            all.addLast(format(nowMs, text))
            while (all.size > MAX_LINES) all.removeFirst()
            if (pendingFlush == null) {
                pendingFlush = executor.schedule({ flushNow(app) }, FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
            }
        }
    }

    /** Lignes du journal, de la plus ancienne à la plus récente. */
    fun lines(context: Context): List<String> = synchronized(lock) { loaded(context.applicationContext).toList() }

    fun clear(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            loaded(app).clear()
            file(app).delete()
        }
    }

    /** Copie le journal vers le document choisi par l'utilisateur ; false si l'écriture échoue. */
    fun exportTo(context: Context, uri: Uri): Boolean {
        val app = context.applicationContext
        flushNow(app)
        val text = lines(app).joinToString("\n", postfix = "\n")
        return try {
            app.contentResolver.openOutputStream(uri, "w")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    internal fun format(nowMs: Long, text: String): String =
        "${SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date(nowMs))}  ${text.replace('\n', ' ').replace('\r', ' ')}"

    /** Remet l'état en mémoire à zéro, comme après un redémarrage du processus (pour les tests). */
    internal fun reset() {
        synchronized(lock) {
            pendingFlush?.cancel(false)
            pendingFlush = null
            lines = null
            enabled = null
        }
    }

    private fun file(context: Context) = File(context.filesDir, FILE)

    private fun loaded(context: Context): ArrayDeque<String> = lines ?: ArrayDeque<String>().also { all ->
        val saved = file(context)
        if (saved.exists()) {
            try {
                saved.readLines(Charsets.UTF_8).takeLast(MAX_LINES).forEach(all::addLast)
            } catch (e: IOException) {
                // Un journal illisible repart de zéro : il ne sert qu'au débogage.
            }
        }
        lines = all
    }

    internal fun flushNow(context: Context) {
        val text = synchronized(lock) {
            pendingFlush = null
            lines?.joinToString("\n", postfix = "\n") ?: return
        }
        try {
            SafeFile.write(file(context), text.toByteArray(Charsets.UTF_8))
        } catch (e: IOException) {
            // Le journal ne doit jamais faire échouer la lecture.
        }
    }
}
