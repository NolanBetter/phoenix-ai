package io.github.nolanbetter.phoenix.tasks

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

@Serializable
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val notes: String = "",
    /** When it's due (epoch milliseconds), or null. */
    val due: Long? = null,
    /** True when only a day was given (the reminder comes at 9 AM). */
    val allDay: Boolean = false,
    val done: Boolean = false,
    /** When it was checked off, for the Done list. */
    val doneAt: Long? = null,
    val created: Long = System.currentTimeMillis(),
    /** True if Phoenix made it from a chat or the assistant. */
    val byAi: Boolean = false,
)

/** Tasks, saved as one JSON file. Safe to use from any thread (the AI adds tasks from its own). */
class TaskStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Any()
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()

    private val _changes = MutableSharedFlow<Task>(extraBufferCapacity = 64)
    /** Every task that's added or changed (reminders follow this). */
    val changes: SharedFlow<Task> = _changes.asSharedFlow()

    init {
        _tasks.value = runCatching { json.decodeFromString(ListSerializer(Task.serializer()), file.readText()) }.getOrDefault(emptyList())
    }

    fun get(id: String): Task? = _tasks.value.firstOrNull { it.id == id }

    fun add(task: Task): Task = synchronized(lock) {
        val t = task.copy(title = task.title.trim().take(200).ifEmpty { "Untitled task" }, notes = task.notes.trim().take(2000))
        save(_tasks.value + t)
        _changes.tryEmit(t)
        t
    }

    fun update(id: String, change: (Task) -> Task): Task? = synchronized(lock) {
        val old = get(id) ?: return null
        val t = change(old)
        save(_tasks.value.map { if (it.id == id) t else it })
        _changes.tryEmit(t)
        t
    }

    fun setDone(id: String, done: Boolean): Task? =
        update(id) { it.copy(done = done, doneAt = if (done) System.currentTimeMillis() else null) }

    fun delete(id: String): Task? = synchronized(lock) {
        val old = get(id) ?: return null
        save(_tasks.value.filter { it.id != id })
        _changes.tryEmit(old.copy(done = true)) // so its reminder is cancelled
        old
    }

    /** Puts back a task that was just deleted. */
    fun restore(task: Task) = synchronized(lock) {
        if (get(task.id) == null) {
            save(_tasks.value + task)
            _changes.tryEmit(task)
        }
    }

    /** Clears finished tasks older than [days] from the Done list. */
    fun clearDone(olderThanDays: Int = 0) = synchronized(lock) {
        val cutoff = System.currentTimeMillis() - olderThanDays * 86_400_000L
        save(_tasks.value.filterNot { it.done && (it.doneAt ?: 0) <= cutoff })
    }

    /** Finds an open task by (part of) its title, for the AI. */
    fun findOpen(title: String): Task? {
        val q = title.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return null
        val open = _tasks.value.filter { !it.done }
        return open.firstOrNull { it.title.lowercase(Locale.ROOT) == q }
            ?: open.firstOrNull { it.title.lowercase(Locale.ROOT).contains(q) }
            ?: open.firstOrNull { q.contains(it.title.lowercase(Locale.ROOT)) }
    }

    private fun save(list: List<Task>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(ListSerializer(Task.serializer()), list))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        _tasks.value = list
    }
}

/** Reading and showing due dates. */
object Due {
    /** All-day tasks are reminded at 9 AM. */
    val ALL_DAY_TIME: LocalTime = LocalTime.of(9, 0)

    /**
     * Parses what the AI sends: "2026-12-18T16:00", "2026-12-18 16:00",
     * "2026-12-18" (all day), or "" (no due date). Returns (millis, allDay).
     */
    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Boolean>? {
        val t = text.trim().removeSuffix("Z").replace(' ', 'T')
        if (t.isEmpty() || t.equals("none", true) || t.equals("null", true)) return null
        return try {
            if (t.contains('T')) {
                val dt = LocalDateTime.parse(if (t.count { it == ':' } == 1) "$t:00" else t.take(19))
                dt.atZone(zone).toInstant().toEpochMilli() to false
            } else {
                LocalDate.parse(t).atTime(ALL_DAY_TIME).atZone(zone).toInstant().toEpochMilli() to true
            }
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** "Today, 4:00 PM", "Tomorrow", "Fri, Dec 18", "Dec 18, 2027, 9:30 AM". */
    fun label(due: Long, allDay: Boolean, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(due).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(today, d.toLocalDate())
        val day = when (days) {
            0L -> "Today"
            1L -> "Tomorrow"
            -1L -> "Yesterday"
            in 2..6 -> d.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
            else -> d.format(
                DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE, MMM d" else "MMM d, yyyy", Locale.getDefault())
            )
        }
        return if (allDay) day else "$day, " + d.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
    }

    fun overdue(task: Task, now: Long = System.currentTimeMillis()): Boolean {
        val due = task.due ?: return false
        if (task.done) return false
        return if (task.allDay) {
            val zone = ZoneId.systemDefault()
            Instant.ofEpochMilli(due).atZone(zone).toLocalDate().isBefore(Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
        } else due < now
    }

    /** For the AI: "2026-12-18T16:00" or "2026-12-18". */
    fun iso(due: Long, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(due).atZone(zone)
        return if (allDay) d.toLocalDate().toString() else d.toLocalDateTime().truncatedTo(ChronoUnit.MINUTES).toString()
    }
}
