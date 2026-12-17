package io.github.nolanbetter.phoenix.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import io.github.nolanbetter.phoenix.BuildConfig
import io.github.nolanbetter.phoenix.graph

/** Hears back from Android's package installer about an update. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val g = context.graph
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android wants a tap to confirm (the first update, or when the
                // rules for updating without asking aren't met).
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (g.foreground) {
                    context.startActivity(confirm)
                } else {
                    val tap = PendingIntent.getActivity(context, 7, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    g.notifier.update("Phoenix AI update ready", "Tap to finish installing the new version.", tap)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                g.updater.installFailed(
                    when (status) {
                        PackageInstaller.STATUS_FAILURE_ABORTED -> "The update was canceled."
                        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the update. Allow Phoenix to install apps in Settings."
                        PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                            "The update isn't compatible with the installed app (${msg ?: "signature mismatch"})."
                        PackageInstaller.STATUS_FAILURE_STORAGE -> "Your phone doesn't have room for the update."
                        else -> "The update didn't install${msg?.let { ": $it" } ?: "."}"
                    }
                )
            }
        }
    }
}

/** After an update, says so (Android doesn't reopen the app by itself). */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val g = context.graph // starting Phoenix sets task reminders again
        val to = g.settings.updatingTo ?: return
        g.settings.updatingTo = null
        if (to == BuildConfig.VERSION_NAME) {
            g.notifier.update("Phoenix AI updated", "You're on version $to. Tap to open.")
        }
    }
}
