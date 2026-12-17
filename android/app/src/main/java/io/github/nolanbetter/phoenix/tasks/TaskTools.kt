package io.github.nolanbetter.phoenix.tasks

import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet

/**
 * What the model can do with the task list. LiteRT-LM reads the @Tool
 * descriptions, lets Gemma call these as add_task, list_tasks and
 * complete_task, and gives it the result to answer with.
 */
class TaskTools(store: TaskStore) : ToolSet {
    /** The work itself, kept apart from LiteRT-LM so it can be tested on its own. */
    val ops = TaskOps(store)

    /** Tasks made during the answer being written (so the chat can show them). */
    var made: MutableList<String>?
        get() = ops.made
        set(v) { ops.made = v }

    @Tool(
        description = "Adds a task to the user's task list, with an optional due date that sends a reminder. " +
            "Use it whenever the user asks you to remind them, remember something to do, or add a task or to-do. " +
            "Add one task per thing to do.",
    )
    fun addTask(
        @ToolParam(description = "A short title for the task, like 'Email coach about practice'.") title: String,
        @ToolParam(
            description = "When it's due, in the user's local time: 'YYYY-MM-DDTHH:MM' for a date and time, " +
                "or 'YYYY-MM-DD' for just a day. Leave it out if they didn't say when. " +
                "Work out words like 'tomorrow' or 'Friday at 4' from today's date.",
        ) due: String = "",
        @ToolParam(description = "Any extra details. Leave it out if there are none.") notes: String = "",
    ): Map<String, String> = ops.add(title, due, notes)

    @Tool(description = "Lists the user's unfinished tasks and when each is due.")
    fun listTasks(): Map<String, String> = ops.list()

    @Tool(description = "Marks one of the user's tasks as done when they say they finished it.")
    fun completeTask(
        @ToolParam(description = "The task's title, as listed by list_tasks.") title: String,
    ): Map<String, String> = ops.complete(title)
}

/** What the model's task tools do. */
class TaskOps(private val store: TaskStore) {
    @Volatile var made: MutableList<String>? = null

    fun add(title: String, due: String, notes: String): Map<String, String> {
        val parsed = Due.parse(due)
        val task = store.add(Task(title = title, notes = notes, due = parsed?.first, allDay = parsed?.second ?: false, byAi = true))
        made?.add(task.id)
        return buildMap {
            put("result", "added")
            put("title", task.title)
            put("due", task.due?.let { Due.label(it, task.allDay) } ?: "no due date")
            if (task.due != null) put("reminder", "a notification when it's due")
        }
    }

    fun list(): Map<String, String> {
        val open = store.tasks.value.filter { !it.done }.sortedBy { it.due ?: Long.MAX_VALUE }
        return mapOf(
            "count" to open.size.toString(),
            "tasks" to if (open.isEmpty()) "none" else open.joinToString("; ") { t ->
                t.title + (t.due?.let { " (due ${Due.label(it, t.allDay)})" } ?: "")
            },
        )
    }

    fun complete(title: String): Map<String, String> {
        val t = store.findOpen(title) ?: return mapOf("result" to "not found", "title" to title)
        store.setDone(t.id, true)
        return mapOf("result" to "done", "title" to t.title)
    }
}
