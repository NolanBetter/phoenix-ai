package io.github.nolanbetter.phoenix

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** Phoenix's notifications: downloads, answers and updates. */
class Notifier(private val context: Context) {
    companion object {
        const val DOWNLOADS = "downloads"
        const val ANSWERS = "answers"
        const val UPDATES = "updates"
        const val ID_DOWNLOAD = 1
        const val ID_ANSWER = 2
        const val ID_UPDATE = 3
    }

    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Model downloads in progress"
                },
                NotificationChannel(ANSWERS, "Answers", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When Phoenix finishes an answer while you're in another app"
                },
                NotificationChannel(UPDATES, "Updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "New versions of Phoenix AI"
                },
            )
        )
    }

    fun allowed(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED && nm.areNotificationsEnabled()

    fun openApp(chatId: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (chatId != null) intent.putExtra(MainActivity.EXTRA_CHAT, chatId)
        return PendingIntent.getActivity(context, chatId?.hashCode() ?: 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun download(title: String, text: String, percent: Int?): Notification =
        NotificationCompat.Builder(context, DOWNLOADS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFFF6A4D.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openApp())
            .setProgress(100, percent ?: 0, percent == null)
            .build()

    fun showDownload(n: Notification) {
        if (allowed()) nm.notify(ID_DOWNLOAD, n)
    }

    fun downloadFinished(title: String, text: String) {
        if (!allowed()) return
        nm.notify(
            ID_DOWNLOAD,
            NotificationCompat.Builder(context, DOWNLOADS)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFFFF6A4D.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(openApp())
                .build()
        )
    }

    fun answer(chatId: String, chatTitle: String, text: String) {
        if (!allowed()) return
        nm.notify(
            ID_ANSWER,
            NotificationCompat.Builder(context, ANSWERS)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFFFF6A4D.toInt())
                .setContentTitle(chatTitle)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openApp(chatId))
                .build()
        )
    }

    fun update(title: String, text: String, tap: PendingIntent = openApp()) {
        if (!allowed()) return
        nm.notify(
            ID_UPDATE,
            NotificationCompat.Builder(context, UPDATES)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFFFF6A4D.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build()
        )
    }

    fun cancel(id: Int) = nm.cancel(id)
}
