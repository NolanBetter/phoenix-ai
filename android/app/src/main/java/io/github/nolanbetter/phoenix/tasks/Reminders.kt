package io.github.nolanbetter.phoenix.tasks

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.nolanbetter.phoenix.MainActivity
import io.github.nolanbetter.phoenix.R
import io.github.nolanbetter.phoenix.graph

/**
 * Task reminders: an alarm at each task's due time that shows a
 * notification with Done and Snooze buttons. Alarms are set again after
 * the phone restarts or Phoenix updates.
 */
class Reminders(private val context: Context) {
    companion object {
        const val CHANNEL = "reminders"
        const val EXTRA_TASK = "task"
        const val ACTION_DONE = "io.github.nolanbetter.phoenix.TASK_DONE"
        const val ACTION_SNOOZE = "io.github.nolanbetter.phoenix.TASK_SNOOZE"
        const val ACTION_FIRE = "io.github.nolanbetter.phoenix.TASK_DUE"
        const val SNOOZE_MS = 60 * 60_000L
    }

    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Task reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a task is due"
            }
        )
    }

    /** Whether reminders can come at the exact minute (Android 14+ asks the person). */
    fun exact(): Boolean = alarms.canScheduleExactAlarms()

    private fun code(id: String) = id.hashCode()

    private fun fireIntent(task: Task): PendingIntent = PendingIntent.getBroadcast(
        context, code(task.id),
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_TASK, task.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Sets (or clears) the alarm for a task to match it. */
    fun sync(task: Task, at: Long? = task.due) {
        val pi = fireIntent(task)
        alarms.cancel(pi)
        if (task.done || at == null || at <= System.currentTimeMillis()) return
        if (exact()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, pi)
    }

    fun syncAll(tasks: List<Task>) = tasks.forEach { sync(it) }

    fun show(task: Task) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        fun action(a: String) = PendingIntent.getBroadcast(
            context, code(task.id) + a.hashCode(),
            Intent(context, ReminderReceiver::class.java).setAction(a).putExtra(EXTRA_TASK, task.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, code(task.id),
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TASKS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = buildString {
            append(if (task.allDay) "Due today" else "Due now")
            if (task.notes.isNotBlank()) append(": ").append(task.notes)
        }
        nm.notify(
            code(task.id),
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFFFF6A4D.toInt())
                .setContentTitle(task.title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(0, "Done", action(ACTION_DONE))
                .addAction(0, "Snooze 1 hour", action(ACTION_SNOOZE))
                .build(),
        )
    }

    fun dismiss(id: String) = nm.cancel(code(id))
}

/** A reminder going off, or Done / Snooze tapped on one. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val g = context.graph
        val id = intent.getStringExtra(Reminders.EXTRA_TASK) ?: return
        val task = g.tasks.get(id) ?: return
        when (intent.action) {
            Reminders.ACTION_FIRE -> if (!task.done) g.reminders.show(task)
            Reminders.ACTION_DONE -> {
                g.tasks.setDone(id, true)
                g.reminders.dismiss(id)
            }
            Reminders.ACTION_SNOOZE -> {
                g.reminders.dismiss(id)
                g.reminders.sync(task, System.currentTimeMillis() + Reminders.SNOOZE_MS)
            }
        }
    }
}

/** Alarms don't survive a restart; set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
            val g = context.graph
            g.reminders.syncAll(g.tasks.tasks.value)
        }
    }
}
