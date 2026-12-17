package io.github.nolanbetter.phoenix.data

import android.content.Context
import android.content.Intent
import io.github.nolanbetter.phoenix.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class DownloadStatus { Downloading, Verifying, Paused, Failed }

data class DownloadState(
    val modelId: String,
    val status: DownloadStatus,
    val received: Long,
    val total: Long,
    val bytesPerSecond: Long = 0,
    val error: String? = null,
) {
    val fraction: Float get() = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
    val active: Boolean get() = status == DownloadStatus.Downloading || status == DownloadStatus.Verifying
}

/**
 * Downloaded models (in the app's private storage) and model downloads.
 * Downloads run in the app's scope; [DownloadService] keeps the app
 * alive and shows a notification while any are running.
 */
class ModelStore(private val context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.filesDir, "models")
    private val downloader = FileDownloader("PhoenixAI-Android/${BuildConfig.VERSION_NAME}")

    private val _installed = MutableStateFlow(scan())
    val installed: StateFlow<Set<String>> = _installed.asStateFlow()

    private val _downloads = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadState>> = _downloads.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()
    private val stopFlags = mutableMapOf<String, String>() // id -> "pause" | "cancel"

    init {
        // Downloads that were interrupted (the app closed) show as paused.
        for (m in Catalog.models) {
            val part = File(fileFor(m).path + ".part")
            if (m.id !in _installed.value && part.exists()) {
                _downloads.update { it + (m.id to DownloadState(m.id, DownloadStatus.Paused, part.length(), m.size)) }
            }
        }
    }

    fun fileFor(m: PhoneModel) = File(dir, "${m.id}/${m.file}")

    fun isInstalled(m: PhoneModel) = m.id in _installed.value

    /** Bytes Phoenix's models use, finished or not. */
    fun usedBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun freeBytes(): Long = Device.freeBytes(context.filesDir)

    /** Bytes still to download for a model. */
    fun remaining(m: PhoneModel): Long = m.size - (File(fileFor(m).path + ".part").length())

    private fun scan(): Set<String> = Catalog.models.filter { m ->
        val f = fileFor(m)
        f.isFile && f.length() == m.size
    }.map { it.id }.toSet()

    fun start(m: PhoneModel) {
        synchronized(jobs) {
            if (jobs[m.id]?.isActive == true) return
            stopFlags.remove(m.id)
            val part = File(fileFor(m).path + ".part")
            _downloads.update { it + (m.id to DownloadState(m.id, DownloadStatus.Downloading, part.length(), m.size)) }
            context.startForegroundService(Intent(context, DownloadService::class.java))
            jobs[m.id] = scope.launch(Dispatchers.IO) { run(m) }
        }
    }

    fun pause(m: PhoneModel) = stop(m, "pause")

    fun cancel(m: PhoneModel) {
        if (jobs[m.id]?.isActive == true) {
            stop(m, "cancel")
        } else {
            File(fileFor(m).path + ".part").delete()
            _downloads.update { it - m.id }
        }
    }

    private fun stop(m: PhoneModel, how: String) {
        synchronized(jobs) { stopFlags[m.id] = how }
    }

    fun delete(m: PhoneModel) {
        cancel(m)
        fileFor(m).parentFile?.deleteRecursively()
        _installed.value = scan()
    }

    private fun run(m: PhoneModel) {
        var lastBytes = -1L
        var lastTime = System.nanoTime()
        var speed = 0L
        try {
            downloader.download(
                url = m.url,
                dest = fileFor(m),
                size = m.size,
                sha256 = m.sha256,
                stopped = { synchronized(jobs) { stopFlags[m.id] != null } },
                onProgress = { got ->
                    val now = System.nanoTime()
                    if (lastBytes >= 0 && now > lastTime) {
                        val instant = ((got - lastBytes) * 1_000_000_000L / (now - lastTime)).coerceAtLeast(0)
                        speed = if (speed == 0L) instant else (speed * 7 + instant * 3) / 10
                    }
                    lastBytes = got
                    lastTime = now
                    _downloads.update { it + (m.id to DownloadState(m.id, DownloadStatus.Downloading, got, m.size, speed)) }
                },
                onVerifying = {
                    _downloads.update { it + (m.id to DownloadState(m.id, DownloadStatus.Verifying, m.size, m.size)) }
                },
            )
            _installed.value = scan()
            _downloads.update { it - m.id }
        } catch (e: DownloadStoppedException) {
            val how = synchronized(jobs) { stopFlags.remove(m.id) }
            if (how == "cancel") {
                File(fileFor(m).path + ".part").delete()
                _downloads.update { it - m.id }
            } else {
                val part = File(fileFor(m).path + ".part")
                _downloads.update { it + (m.id to DownloadState(m.id, DownloadStatus.Paused, part.length(), m.size)) }
            }
        } catch (e: Exception) {
            val part = File(fileFor(m).path + ".part")
            val message = when {
                Device.freeBytes(context.filesDir) < 50_000_000 -> "Your phone ran out of space."
                e is java.net.UnknownHostException -> "No internet connection."
                else -> e.message ?: "The download failed."
            }
            _downloads.update { it + (m.id to DownloadState(m.id, DownloadStatus.Failed, part.length(), m.size, error = message)) }
        } finally {
            synchronized(jobs) { jobs.remove(m.id) }
        }
    }
}
