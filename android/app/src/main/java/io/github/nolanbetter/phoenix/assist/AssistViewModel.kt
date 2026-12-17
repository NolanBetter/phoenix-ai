package io.github.nolanbetter.phoenix.assist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nolanbetter.phoenix.chat.AnswerEvent
import io.github.nolanbetter.phoenix.chat.ChatController
import io.github.nolanbetter.phoenix.chat.QuickAnswer
import io.github.nolanbetter.phoenix.engine.EngineState
import io.github.nolanbetter.phoenix.engine.speakableText
import io.github.nolanbetter.phoenix.graph
import io.github.nolanbetter.phoenix.tasks.QuickParse
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.ui.Dictation
import io.github.nolanbetter.phoenix.voice.Listener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the assistant sheet shows. */
data class AssistUi(
    val listening: Dictation? = null,
    val answer: QuickAnswer = QuickAnswer(),
    /** Tasks made in this sheet (by the model or by Phoenix reading the request). */
    val made: List<Task> = emptyList(),
    val hasModel: Boolean = true,
    val modelName: String? = null,
    val speaks: Boolean = true,
    /** A short line about something that went wrong with listening. */
    val note: String? = null,
)

/**
 * The quick assistant that opens when you hold the power button: it
 * listens right away, answers in a small sheet, and adds tasks.
 */
class AssistViewModel(app: Application) : AndroidViewModel(app) {
    val g = app.graph
    private val listener = Listener(app)
    private val listening = MutableStateFlow<Dictation?>(null)
    private val note = MutableStateFlow<String?>(null)
    /** Tasks added by reading the request directly (no model, or the model didn't add it). */
    private val direct = MutableStateFlow<List<String>>(emptyList())
    private var spoken = false
    private var lastAsked = ""

    val ui: StateFlow<AssistUi> = combine(listening, g.chats.quick, g.tasks.tasks, combine(note, direct, g.settings.state) { n, d, s -> Triple(n, d, s) }) { l, q, tasks, (n, d, s) ->
        val byId = tasks.associateBy { it.id }
        val model = g.chats.currentModel()
        AssistUi(
            listening = l,
            answer = q,
            made = (q.tasks + d).distinct().mapNotNull { byId[it] },
            hasModel = model != null,
            modelName = model?.name,
            speaks = s.assistSpeaks,
            note = n,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AssistUi())

    init {
        viewModelScope.launch {
            g.chats.events.collect { e ->
                if (e is AnswerEvent.Done && e.chatId == ChatController.QUICK) finished(e.error, e.stopped)
            }
        }
    }

    /** Starts the model while the person is still talking, so the answer comes sooner. */
    fun preload() {
        val m = g.chats.currentModel() ?: return
        if (g.engine.loadedModel?.id == m.id || g.chats.busy) return
        if (g.engine.state.value is EngineState.Loading) return
        g.scope.launch { g.engine.load(m, g.models.fileFor(m)) }
    }

    fun listen() {
        if (listening.value != null) return
        g.speaker.stop()
        note.value = null
        if (!listener.available()) {
            note.value = "Speech recognition isn't available on this phone. Type instead."
            return
        }
        listening.value = Dictation()
        listener.start { e ->
            when (e) {
                is Listener.Event.Level -> listening.value = listening.value?.copy(level = e.level)
                is Listener.Event.Partial -> listening.value = listening.value?.copy(partial = e.text)
                is Listener.Event.Final -> {
                    listening.value = null
                    ask(e.text, voice = true)
                }
                Listener.Event.Nothing -> listening.value = null
                is Listener.Event.Failed -> {
                    listening.value = null
                    note.value = e.message
                }
                Listener.Event.Ready -> {}
            }
        }
    }

    fun doneListening() = listener.finish()

    fun cancelListening() {
        listener.cancel()
        listening.value = null
    }

    fun ask(text: String, voice: Boolean = false) {
        val t = text.trim()
        if (t.isEmpty()) return
        cancelListening()
        g.speaker.stop()
        spoken = voice
        lastAsked = t
        note.value = null
        if (g.chats.currentModel() == null) {
            // No model yet: Phoenix can still add the task by reading it.
            val task = addDirect(t)
            g.chats.clearQuick()
            if (voice && g.settings.value.assistSpeaks) g.speaker.say("Added ${task.title}.", interrupt = true)
            return
        }
        g.chats.ask(t, voice)
    }

    private fun finished(error: String?, stopped: Boolean) {
        val q = g.chats.quick.value
        if (error != null || stopped) return
        // A small model sometimes answers "Done!" without adding the task;
        // if the request was clearly a reminder, add it anyway.
        if (q.tasks.isEmpty() && looksLikeTask(lastAsked)) addDirect(lastAsked)
        if (spoken && g.settings.value.assistSpeaks && q.text.isNotBlank()) {
            g.speaker.say(speakableText(q.text), interrupt = true)
        }
    }

    private fun addDirect(text: String): Task {
        val p = QuickParse.parse(text)
        val task = g.tasks.add(Task(title = p.title, due = p.due, allDay = p.allDay, byAi = true))
        direct.value = direct.value + task.id
        return task
    }

    fun toggleTask(id: String, done: Boolean) {
        g.tasks.setDone(id, done)
    }

    /** Takes back a task the assistant just added. */
    fun removeTask(id: String) {
        g.tasks.delete(id)
        direct.value = direct.value - id
    }

    fun toggleSpeaking() {
        val on = !g.settings.value.assistSpeaks
        g.settings.update { it.copy(assistSpeaks = on) }
        if (!on) g.speaker.stop()
    }

    fun stop() {
        g.chats.stop()
        g.speaker.stop()
    }

    /** Keeps this conversation as a chat in Phoenix; returns its id. */
    fun keep(): String? = g.chats.keepQuick()

    /** Starts over (when the power button is held again). */
    fun reset() {
        stop()
        cancelListening()
        g.chats.clearQuick()
        direct.value = emptyList()
        note.value = null
    }

    override fun onCleared() {
        listener.cancel()
        g.speaker.stop()
        if (g.chats.quick.value.busy) g.chats.stop()
        g.chats.clearQuick()
        super.onCleared()
    }

    companion object {
        private val taskWords = Regex(
            """^\s*(?:hey phoenix,?\s*)?(?:please\s+)?(?:remind me|add (?:a |an )?(?:task|to-?do|reminder)|make (?:a |an )?(?:task|to-?do|reminder)|set (?:a |an )?reminder|i need to|i have to|don'?t let me forget|to-?do:?)\b""",
            RegexOption.IGNORE_CASE,
        )

        fun looksLikeTask(text: String) = taskWords.containsMatchIn(text)
    }
}
