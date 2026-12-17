package io.github.nolanbetter.phoenix.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings as AndroidSettings
import io.github.nolanbetter.phoenix.BuildConfig
import io.github.nolanbetter.phoenix.data.FileDownloader
import io.github.nolanbetter.phoenix.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Downloading(val release: AppRelease, val received: Long, val total: Long) : UpdateState
    /** Downloaded and checked; installs when Phoenix goes to the background, or now on request. */
    data class Ready(val release: AppRelease) : UpdateState
    data class Installing(val release: AppRelease) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Keeps Phoenix up to date from the same GitHub releases as the Windows
 * app. It downloads `PhoenixAI-<version>.apk`, checks its SHA-256, and
 * installs it with Android's package installer.
 *
 * Android asks the person to allow "Install unknown apps" for Phoenix once.
 * After that, an app that updates itself (and targets a recent Android)
 * can install without a prompt, so updates just happen.
 */
class Updater(
    private val context: Context,
    private val settings: Settings,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.filesDir, "updates")
    private val downloader = FileDownloader("PhoenixAI-Android/${BuildConfig.VERSION_NAME}")
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val currentVersion: String = BuildConfig.VERSION_NAME.removeSuffix("-debug")

    /** Whether Android lets Phoenix install updates ("Install unknown apps" is on). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the person allows Phoenix to install updates. */
    fun allowInstallsIntent(): Intent =
        Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Checks GitHub (at most every six hours unless [now] is set) and downloads any update. */
    fun check(now: Boolean = false) {
        if (job?.isActive == true) return
        val s = _state.value
        if (s is UpdateState.Ready || s is UpdateState.Installing) return
        if (!now && System.currentTimeMillis() - settings.lastUpdateCheck < 6 * 3600_000L) return
        if (!now && !settings.value.autoUpdate) return
        job = scope.launch(Dispatchers.IO) { runCheck() }
    }

    private suspend fun runCheck() {
        _state.value = UpdateState.Checking
        try {
            val release = latest()
            settings.lastUpdateCheck = System.currentTimeMillis()
            if (release == null || !Versions.newer(release.version, currentVersion)) {
                _state.value = UpdateState.UpToDate(System.currentTimeMillis())
                cleanup(keep = null)
                return
            }
            val file = File(dir, release.apk.name)
            if (!file.exists()) {
                val checksumText = release.checksum?.let { httpGet(it.url) }
                val sha = Releases.expectedSha256(release.apk, checksumText)
                    ?: throw IllegalStateException("The update has no checksum, so Phoenix won't install it.")
                _state.value = UpdateState.Downloading(release, 0, release.apk.size)
                downloader.download(
                    url = release.apk.url,
                    dest = file,
                    size = release.apk.size,
                    sha256 = sha,
                    stopped = { false },
                    onProgress = { got -> _state.value = UpdateState.Downloading(release, got, release.apk.size) },
                )
            }
            cleanup(keep = file)
            _state.value = UpdateState.Ready(release)
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(
                when (e) {
                    is java.net.UnknownHostException -> "No internet connection."
                    else -> e.message ?: "Couldn't check for updates."
                }
            )
        }
    }

    private fun latest(): AppRelease? {
        val body = httpGet("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
        return Releases.androidApp(json.decodeFromString(GhRelease.serializer(), body))
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "PhoenixAI-Android/$currentVersion")
        try {
            if (c.responseCode != 200) throw IllegalStateException("GitHub answered HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun cleanup(keep: File?) {
        dir.listFiles()?.forEach { f ->
            if (keep == null || (f != keep && f.path != keep.path + ".part")) f.delete()
        }
    }

    /** Installs a downloaded update. Phoenix closes while Android replaces it. */
    suspend fun install() = withContext(Dispatchers.IO) {
        val s = _state.value as? UpdateState.Ready ?: return@withContext
        val file = File(dir, s.release.apk.name)
        if (!file.isFile) {
            _state.value = UpdateState.Idle
            return@withContext
        }
        _state.value = UpdateState.Installing(s.release)
        try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                setSize(file.length())
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 1 shl 16) }
                    session.fsync(out)
                }
                settings.updatingTo = s.release.version
                val intent = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
                val pending = PendingIntent.getBroadcast(
                    context, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            settings.updatingTo = null
            _state.value = UpdateState.Failed("Couldn't install the update: ${e.message}")
        }
    }

    /** Called by [InstallReceiver] when Android couldn't install the update. */
    fun installFailed(message: String) {
        settings.updatingTo = null
        val ready = (_state.value as? UpdateState.Installing)?.release
        _state.value = if (ready != null && File(dir, ready.apk.name).isFile) UpdateState.Ready(ready) else UpdateState.Failed(message)
        if (ready != null) lastInstallError = message
    }

    /** Why the last install didn't happen (shown next to "Update now"). */
    var lastInstallError: String? = null
        private set
}
