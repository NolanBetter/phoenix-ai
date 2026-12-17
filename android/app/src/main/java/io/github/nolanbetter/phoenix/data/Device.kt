package io.github.nolanbetter.phoenix.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File
import java.util.Locale

object Device {
    fun freeBytes(dir: File): Long = runCatching { StatFs(dir.path).availableBytes }.getOrDefault(0L)

    /** Total memory in GB as Android reports it (a bit under the box number). */
    fun ramGb(context: Context): Double {
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return info.totalMem / 1_000_000_000.0
    }

    /** Whether a phone has enough memory for a model (allowing for the reported total being low). */
    fun fits(context: Context, model: PhoneModel): Boolean = ramGb(context) >= model.ramGb * 0.85

    /**
     * Whether to try the graphics chip first. It's faster and easier on the
     * battery than the processor. Like Google's AI Edge Gallery app, Phoenix
     * skips it on the Pixel 10, whose graphics chip doesn't run these models.
     * If it fails to start on any other phone, Phoenix falls back to the
     * processor and remembers that.
     */
    fun gpuByDefault(model: String = Build.MODEL): Boolean {
        val m = model.lowercase(Locale.ROOT)
        return !("pixel 10" in m && "pixel 10a" !in m)
    }
}

/** "2.6 GB", "540 MB". */
fun formatBytes(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    return when {
        gb >= 10 -> String.format(Locale.US, "%.0f GB", gb)
        gb >= 1 -> String.format(Locale.US, "%.1f GB", gb)
        else -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    }
}
