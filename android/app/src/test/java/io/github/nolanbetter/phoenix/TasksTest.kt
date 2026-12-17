package io.github.nolanbetter.phoenix

import io.github.nolanbetter.phoenix.assist.AssistViewModel
import io.github.nolanbetter.phoenix.tasks.Due
import io.github.nolanbetter.phoenix.tasks.QuickParse
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.tasks.TaskStore
import io.github.nolanbetter.phoenix.tasks.TaskOps
import io.github.nolanbetter.phoenix.ui.TaskGroup
import io.github.nolanbetter.phoenix.ui.TaskSort
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

class TasksTest {
    private val zone = ZoneId.of("America/Denver")
    /** Wednesday, December 16, 2026, 2:30 PM. */
    private val now = ZonedDateTime.of(2026, 12, 16, 14, 30, 0, 0, zone)
    private lateinit var saved: TimeZone

    @Before
    fun setZone() {
        saved = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
    }

    @After
    fun restoreZone() = TimeZone.setDefault(saved)

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun check(input: String, title: String, due: Long?, allDay: Boolean = false) {
        val p = QuickParse.parse(input, now)
        assertEquals("title of \"$input\"", title, p.title)
        assertEquals("due of \"$input\"", due, p.due)
        if (due != null) assertEquals("all day for \"$input\"", allDay, p.allDay)
    }

    @Test
    fun readsDueDatesFromTypedTasks() {
        check("Call Sam friday at 5", "Call Sam", at(2026, 12, 18, 17))
        check("Return library books tomorrow", "Return library books", at(2026, 12, 17, 9), allDay = true)
        check("remind me to email coach at 9am", "Email coach", at(2026, 12, 17, 9)) // 9 AM already went by today
        check("Dentist appointment on Dec 20 at 3pm", "Dentist appointment", at(2026, 12, 20, 15))
        check("Take out the trash tonight", "Take out the trash", at(2026, 12, 16, 20))
        check("Charge my phone tonight at 9", "Charge my phone", at(2026, 12, 16, 21))
        check("Stretch in 30 minutes", "Stretch", at(2026, 12, 16, 15))
        check("Robotics practice thursday 4:30", "Robotics practice", at(2026, 12, 17, 16, 30))
        check("Pay for camp jan 5", "Pay for camp", at(2027, 1, 5, 9), allDay = true)
        check("Call grandma at 2", "Call grandma", at(2026, 12, 17, 14))
        check("add a task to clean my room by 6:15 pm", "Clean my room", at(2026, 12, 16, 18, 15))
        check("Wednesday meeting notes", "Meeting notes", at(2026, 12, 23, 9), allDay = true)
        check("Lunch with Sam at noon tomorrow", "Lunch with Sam", at(2026, 12, 17, 12))
    }

    @Test
    fun leavesOrdinaryWordsAlone() {
        check("Buy 2 eggs", "Buy 2 eggs", null)
        check("Read chapter 3", "Read chapter 3", null)
        check("Monitor the build", "Monitor the build", null)
        check("don't let me forget to feed the dog", "Feed the dog", null)
        check("  ", "", null)
    }

    @Test
    fun readsTheModelsDueDates() {
        assertEquals(at(2026, 12, 18, 16) to false, Due.parse("2026-12-18T16:00", zone))
        assertEquals(at(2026, 12, 18, 16, 5) to false, Due.parse("2026-12-18 16:05", zone))
        assertEquals(at(2026, 12, 18, 9) to true, Due.parse("2026-12-18", zone))
        assertNull(Due.parse("", zone))
        assertNull(Due.parse("none", zone))
        assertNull(Due.parse("next tuesday", zone))
        assertEquals("2026-12-18T16:00", Due.iso(at(2026, 12, 18, 16), false, zone))
        assertEquals("2026-12-18", Due.iso(at(2026, 12, 18, 9), true, zone))
    }

    @Test
    fun labelsDueDates() {
        val n = now.toInstant().toEpochMilli()
        assertEquals("Today, 4:00 PM", Due.label(at(2026, 12, 16, 16), false, n, zone))
        assertEquals("Tomorrow", Due.label(at(2026, 12, 17, 9), true, n, zone))
        assertEquals("Yesterday, 9:00 AM", Due.label(at(2026, 12, 15, 9), false, n, zone))
        assertEquals("Friday, 5:00 PM", Due.label(at(2026, 12, 18, 17), false, n, zone))
        assertEquals("Wed, Dec 30", Due.label(at(2026, 12, 30, 9), true, n, zone))
        assertEquals("Jan 5, 2027", Due.label(at(2027, 1, 5, 9), true, n, zone))
    }

    @Test
    fun groupsTasks() {
        val n = now.toInstant().toEpochMilli()
        val late = Task(title = "late", due = at(2026, 12, 16, 10))
        val today = Task(title = "today", due = at(2026, 12, 16, 18))
        val allDayToday = Task(title = "all day today", due = at(2026, 12, 16, 9), allDay = true)
        val tomorrow = Task(title = "tomorrow", due = at(2026, 12, 17, 9), allDay = true)
        val later = Task(title = "later", due = at(2026, 12, 30, 9))
        val someday = Task(title = "someday")
        val done = Task(title = "done", done = true, doneAt = n)
        assertEquals(TaskGroup.Overdue, TaskSort.group(late, n))
        // An all-day task isn't late until the day is over.
        assertEquals(TaskGroup.Today, TaskSort.group(allDayToday, n))
        val groups = TaskSort.open(listOf(someday, later, tomorrow, today, late, done, allDayToday), n)
        assertEquals(listOf(TaskGroup.Overdue, TaskGroup.Today, TaskGroup.Tomorrow, TaskGroup.Later, TaskGroup.Someday), groups.map { it.first })
        assertEquals(listOf("all day today", "today"), groups[1].second.map { it.title })
        assertEquals(listOf("done"), TaskSort.done(listOf(someday, done)).map { it.title })
    }

    @Test
    fun keepsTasksInAFile() {
        val dir = Files.createTempDirectory("tasks").toFile()
        val file = dir.resolve("tasks.json")
        val store = TaskStore(file)
        val a = store.add(Task(title = "  Email coach  ", due = at(2026, 12, 17, 16)))
        val b = store.add(Task(title = "Buy batteries"))
        assertEquals("Email coach", a.title)
        store.setDone(b.id, true)
        assertNotNull(store.get(b.id)?.doneAt)

        val again = TaskStore(file)
        assertEquals(2, again.tasks.value.size)
        assertTrue(again.get(b.id)!!.done)
        assertEquals(a.due, again.get(a.id)!!.due)

        // Unchecking puts it back.
        again.setDone(b.id, false)
        assertFalse(again.get(b.id)!!.done)
        assertNull(again.get(b.id)!!.doneAt)

        // Deleting and undoing.
        val gone = again.delete(a.id)!!
        assertNull(again.get(a.id))
        again.restore(gone)
        assertEquals("Email coach", again.get(a.id)?.title)

        assertEquals(a.id, again.findOpen("email")?.id)
        assertEquals(a.id, again.findOpen("Email coach about practice")?.id)
        assertNull(again.findOpen("homework"))

        again.setDone(b.id, true)
        again.clearDone()
        assertEquals(listOf(a.id), again.tasks.value.map { it.id })
        dir.deleteRecursively()
    }

    @Test
    fun theModelsToolsChangeTheList() {
        val dir = Files.createTempDirectory("tools").toFile()
        val store = TaskStore(dir.resolve("tasks.json"))
        val tools = TaskOps(store)
        val made = mutableListOf<String>()
        tools.made = made

        val r = tools.add("Study for the bio test", "2026-12-18T19:00", "Chapters 4 and 5")
        assertEquals("added", r["result"])
        val t = store.tasks.value.single()
        assertEquals("Study for the bio test", t.title)
        assertEquals("Chapters 4 and 5", t.notes)
        assertEquals(at(2026, 12, 18, 19), t.due)
        assertTrue(t.byAi)
        assertEquals(listOf(t.id), made)

        tools.add("Clean room", "", "")
        assertTrue(tools.list()["tasks"]!!.contains("Study for the bio test"))
        assertEquals("2", tools.list()["count"])

        assertEquals("done", tools.complete("clean room")["result"])
        assertEquals("not found", tools.complete("homework")["result"])
        assertEquals("1", tools.list()["count"])
        dir.deleteRecursively()
    }

    @Test
    fun spotsReminderRequests() {
        assertTrue(AssistViewModel.looksLikeTask("Remind me to call Sam at 5"))
        assertTrue(AssistViewModel.looksLikeTask("add a task to clean my room"))
        assertTrue(AssistViewModel.looksLikeTask("Set a reminder for practice tomorrow"))
        assertTrue(AssistViewModel.looksLikeTask("don't let me forget the charger"))
        assertFalse(AssistViewModel.looksLikeTask("What's the capital of Idaho?"))
        assertFalse(AssistViewModel.looksLikeTask("Tell me how reminders work"))
    }
}
