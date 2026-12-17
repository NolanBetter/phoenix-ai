package io.github.nolanbetter.phoenix.data

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import io.github.nolanbetter.phoenix.Notifier
import io.github.nolanbetter.phoenix.graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps Phoenix running while models download (so leaving the app or
 * turning the screen off doesn't stop them), with a progress notification.
 * It stops itself when nothing is downloading.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notifier = graph.notifier
        startForeground(
            Notifier.ID_DOWNLOAD,
            notifier.download("Downloading", "Starting…", null),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        if (!started) {
            started = true
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phoenix:download")
                .apply { acquire(6 * 60 * 60 * 1000L) }
            scope.launch {
                graph.models.downloads.collectLatest { all ->
                    val active = all.values.filter { it.active }
                    if (active.isEmpty()) {
                        val failed = all.values.firstOrNull { it.status == DownloadStatus.Failed }
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        when {
                            failed != null -> notifier.downloadFinished(
                                "Download stopped",
                                "${Catalog.find(failed.modelId)?.name}: ${failed.error}",
                            )
                            all.isEmpty() && graph.models.installed.value.isNotEmpty() -> notifier.downloadFinished(
                                "Ready to chat",
                                "The model finished downloading. Phoenix works offline now.",
                            )
                        }
                        stopSelf()
                        return@collectLatest
                    }
                    val d = active.first()
                    val name = Catalog.find(d.modelId)?.name ?: "Model"
                    val text = if (d.status == DownloadStatus.Verifying) "Checking the download…"
                    else "${formatBytes(d.received)} of ${formatBytes(d.total)}"
                    notifier.showDownload(
                        notifier.download("Downloading $name", text, if (d.status == DownloadStatus.Verifying) null else (d.fraction * 100).toInt())
                    )
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android limits how long a download service may run per day.
        Catalog.models.forEach { graph.models.pause(it) }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
