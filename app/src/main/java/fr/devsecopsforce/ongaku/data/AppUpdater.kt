package fr.devsecopsforce.ongaku.data

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import fr.devsecopsforce.ongaku.BuildConfig
import fr.devsecopsforce.ongaku.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/**
 * Mises à jour depuis les releases GitHub : seul endroit d'Ongaku qui se sert d'Internet.
 *
 * - Les adresses contactées sont fixes ([UpdateRules.GITHUB_HOSTS]), en HTTPS ; chaque redirection est vérifiée.
 * - L'APK téléchargé n'est installé que si son empreinte SHA-256 est celle publiée dans la release,
 *   si c'est bien Ongaku, en version plus récente, signé avec la même clé que l'application installée.
 * - L'installation passe par l'installeur d'Android : l'utilisateur la confirme à chaque fois.
 */
class AppUpdater private constructor(private val context: Context) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: AppRelease, val automatic: Boolean) : State
        data class Downloading(val release: AppRelease, val percent: Int) : State
        data class Installing(val release: AppRelease) : State
        data class Failed(@StringRes val message: Int, val release: AppRelease? = null) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    private val _confirmation = MutableStateFlow<Intent?>(null)

    /** Écran de confirmation d'Android à ouvrir, dès qu'Ongaku est à l'écran ([confirmationShown] ensuite). */
    val confirmation: StateFlow<Intent?> = _confirmation.asStateFlow()

    val installedVersion: String = BuildConfig.VERSION_NAME

    var autoCheck: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_CHECK, value) }

    /** Adresses autorisées : celles de GitHub, plus le faux serveur d'essai de la version de débogage. */
    private val hosts: Set<String> = UpdateRules.GITHUB_HOSTS +
        listOfNotNull(runCatching { URI(BuildConfig.UPDATE_API).host }.getOrNull())
    private val allowHttp = BuildConfig.DEBUG

    /** Au lancement : vérification si elle est activée et que la dernière date d'au moins un jour. */
    fun checkIfDue() {
        // APK d'une mise à jour précédente, installée ou abandonnée.
        if (job?.isActive != true) File(context.cacheDir, "updates").deleteRecursively()
        if (!UpdateRules.autoCheckDue(autoCheck, prefs.getLong(KEY_LAST_CHECK, 0), System.currentTimeMillis())) return
        check(automatic = true)
    }

    /** Bouton « Rechercher une mise à jour », ou vérification automatique ([automatic] : rien n'est dit si tout est à jour). */
    fun check(automatic: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            if (!automatic) _state.value = State.Checking
            val result = runCatching { fetchLatest() }
            prefs.edit { putLong(KEY_LAST_CHECK, System.currentTimeMillis()) }
            val release = result.getOrElse { error ->
                Log.w(TAG, "vérification impossible", error)
                _state.value = if (automatic) State.Idle else State.Failed(R.string.update_check_failed)
                return@launch
            }
            _state.value = when {
                release != null && UpdateRules.isNewer(release.version, installedVersion) -> State.Available(release, automatic)
                automatic -> State.Idle
                else -> State.UpToDate
            }
        }
    }

    /** L'utilisateur a refermé la proposition ou le message. */
    fun dismiss() {
        if (job?.isActive != true) _state.value = State.Idle
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Télécharge l'APK, le vérifie, puis demande à Android de l'installer. */
    fun downloadAndInstall(release: AppRelease) {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = State.Downloading(release, 0)
            val apk = File(File(context.cacheDir, "updates").apply { mkdirs() }, "update.apk")
            try {
                val expected = UpdateRules.parseSha256(
                    String(get(release.sha256Url, 4096), Charsets.UTF_8),
                    release.apkName,
                ) ?: return@launch fail(R.string.update_failed_checksum, release)
                download(release, apk)
                if (sha256(apk) != expected) return@launch fail(R.string.update_failed_checksum, release)
                verifyPackage(apk)?.let { return@launch fail(it, release) }
                _state.value = State.Installing(release)
                install(apk)
            } catch (e: IOException) {
                Log.w(TAG, "téléchargement impossible", e)
                fail(R.string.update_failed_download, release)
            } catch (e: SecurityException) {
                Log.w(TAG, "installation refusée", e)
                fail(R.string.update_failed_install, release)
            }
        }
    }

    /** Résultat de l'installeur, reçu par [InstallStatusReceiver]. Un résultat d'une autre session est ignoré. */
    fun onInstallStatus(intent: Intent) {
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, UpdateRules.NO_SESSION)
        if (!UpdateRules.isCurrentSession(session, prefs.getInt(KEY_SESSION, UpdateRules.NO_SESSION))) return
        val release = (state.value as? State.Installing)?.release
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Pas ouvert d'ici : Android le refuse si Ongaku n'est plus à l'écran.
            @Suppress("DEPRECATION")
            _confirmation.value = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            return
        }
        prefs.edit { remove(KEY_SESSION) }
        _confirmation.value = null
        // « Annuler » sur l'écran d'Android : pas une erreur.
        if (status == PackageInstaller.STATUS_SUCCESS || status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            _state.value = State.Idle
        } else {
            Log.w(TAG, "installation échouée : " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            _state.value = State.Failed(R.string.update_failed_install, release)
        }
    }

    fun confirmationShown() {
        _confirmation.value = null
    }

    private fun fail(@StringRes message: Int, release: AppRelease) {
        _state.value = State.Failed(message, release)
    }

    @Throws(IOException::class, JSONException::class)
    private fun fetchLatest(): AppRelease? {
        val body = get(BuildConfig.UPDATE_API, UpdateRules.MAX_API_BYTES, accept = "application/vnd.github+json")
        return UpdateRules.parseRelease(String(body, Charsets.UTF_8))
    }

    @Throws(IOException::class)
    private fun download(release: AppRelease, target: File) {
        target.delete()
        open(release.apkUrl, "application/octet-stream").use { (connection, input) ->
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            if (total > UpdateRules.MAX_APK_BYTES) throw IOException("APK trop gros : $total")
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    done += read
                    if (done > UpdateRules.MAX_APK_BYTES) throw IOException("APK trop gros")
                    output.write(buffer, 0, read)
                    if (total > 0) _state.value = State.Downloading(release, (done * 100 / total).toInt().coerceIn(0, 100))
                }
            }
        }
    }

    @Throws(IOException::class)
    private fun get(url: String, maxBytes: Long, accept: String = "*/*"): ByteArray = open(url, accept).use { (_, input) ->
        val bytes = input.readNBytesCompat(maxBytes + 1)
        if (bytes.size > maxBytes) throw IOException("réponse trop longue")
        bytes
    }

    /** Connexion vers [url], redirections suivies à la main pour vérifier chaque adresse. */
    @Throws(IOException::class)
    private fun open(url: String, accept: String): Opened {
        var current = url
        repeat(MAX_REDIRECTS) {
            if (!UpdateRules.isAllowedUrl(current, hosts, allowHttp)) throw IOException("adresse refusée : $current")
            // Le même analyseur que la vérification ci-dessus.
            val connection = URI(current).toURL().openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("User-Agent", "Ongaku/$installedVersion")
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location") ?: throw IOException("redirection sans adresse")
                connection.disconnect()
                current = try {
                    URI(current).resolve(location).toString()
                } catch (e: IllegalArgumentException) {
                    throw IOException("redirection illisible", e)
                }
                return@repeat
            }
            if (code != HttpURLConnection.HTTP_OK) {
                connection.disconnect()
                throw IOException("réponse $code")
            }
            return Opened(connection, connection.inputStream)
        }
        throw IOException("trop de redirections")
    }

    private class Opened(val connection: HttpURLConnection, val input: InputStream) : AutoCloseable {
        operator fun component1() = connection
        operator fun component2() = input
        override fun close() {
            runCatching { input.close() }
            connection.disconnect()
        }
    }

    /** Null si l'APK peut être installé, sinon le message à afficher. */
    @StringRes
    private fun verifyPackage(apk: File): Int? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else signaturesFlag()
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return R.string.update_failed_package
        if (archive.packageName != context.packageName) return R.string.update_failed_package
        val installed = pm.getPackageInfo(context.packageName, flags)
        if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) {
            return R.string.update_failed_package
        }
        if (signers(archive).isEmpty() || signers(archive) != signers(installed)) return R.string.update_failed_signature
        return null
    }

    @Suppress("DEPRECATION")
    private fun signaturesFlag() = PackageManager.GET_SIGNATURES

    /** Empreintes SHA-256 des certificats qui signent le paquet. */
    private fun signers(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures.orEmpty().filterNotNull().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    @Throws(IOException::class)
    private fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
        }
        val sessionId = installer.createSession(params)
        // Gardé sur le disque : le résultat peut arriver après l'arrêt du processus.
        prefs.edit { putInt(KEY_SESSION, sessionId) }
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("ongaku.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val intent = Intent(context, InstallStatusReceiver::class.java)
            // Modifiable : l'installeur y ajoute son résultat.
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private fun InputStream.readNBytesCompat(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (total < limit) {
            val read = read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    companion object {
        private const val TAG = "OngakuUpdate"
        private const val PREFS = "updates"
        private const val KEY_AUTO_CHECK = "auto_check"
        private const val KEY_LAST_CHECK = "last_check_ms"
        private const val KEY_SESSION = "install_session"
        private const val MAX_REDIRECTS = 5

        // Contexte de l'application, qui vit autant que le processus : pas de fuite.
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: AppUpdater? = null

        fun get(context: Context): AppUpdater = instance ?: synchronized(this) {
            instance ?: AppUpdater(context.applicationContext).also { instance = it }
        }
    }
}
