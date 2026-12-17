package io.github.nolanbetter.phoenix.chat

import io.github.nolanbetter.phoenix.Notifier
import io.github.nolanbetter.phoenix.data.Catalog
import io.github.nolanbetter.phoenix.data.Chat
import io.github.nolanbetter.phoenix.data.ChatMessage
import io.github.nolanbetter.phoenix.data.ChatStore
import io.github.nolanbetter.phoenix.data.ModelStore
import io.github.nolanbetter.phoenix.data.PhoneModel
import io.github.nolanbetter.phoenix.data.Settings
import io.github.nolanbetter.phoenix.engine.Ask
import io.github.nolanbetter.phoenix.engine.ChatEngine
import io.github.nolanbetter.phoenix.engine.EngineState
import io.github.nolanbetter.phoenix.engine.Turn
import io.github.nolanbetter.phoenix.tasks.TaskTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** The answer being written right now. */
data class LiveAnswer(
    val chatId: String,
    val text: String,
    val started: Long,
    /** "loading" (the model is starting), "waiting" (reading the chat) or "writing". */
    val phase: String,
    val voice: Boolean,
)

/** Pieces of an answer as they arrive, for the voice chat. */
sealed interface AnswerEvent {
    data class Piece(val chatId: String, val text: String) : AnswerEvent
    data class Done(val chatId: String, val error: String?, val stopped: Boolean) : AnswerEvent
}

class NoModelException : Exception("Download a model first.")

/** A quick question from the assistant sheet: answered, but not saved as a chat. */
data class QuickAnswer(
    val asked: String = "",
    val text: String = "",
    val busy: Boolean = false,
    /** "loading", "waiting" or "writing" while busy. */
    val phase: String = "",
    val error: String? = null,
    val tasks: List<String> = emptyList(),
)

/**
 * Sends messages and writes answers into chats. It runs in the app's
 * scope, so an answer keeps going while the person looks at another
 * screen or leaves the app for a moment.
 */
class ChatController(
    private val scope: CoroutineScope,
    private val store: ChatStore,
    private val models: ModelStore,
    private val engine: ChatEngine,
    private val settings: Settings,
    private val notifier: Notifier,
    private val isForeground: () -> Boolean,
    private val taskTools: TaskTools? = null,
) {
    private val _live = MutableStateFlow<LiveAnswer?>(null)
    val live: StateFlow<LiveAnswer?> = _live.asStateFlow()

    private val _events = MutableSharedFlow<AnswerEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<AnswerEvent> = _events.asSharedFlow()

    private var job: Job? = null
    private var answers = 0L

    /** The chat on screen, so answers to other chats get marked unread. */
    @Volatile var viewing: String? = null

    val busy: Boolean get() = job?.isActive == true

    /** The model chats use: the chosen one if it's downloaded, else any downloaded one. */
    fun currentModel(): PhoneModel? {
        val chosen = Catalog.find(settings.value.modelId)
        if (chosen != null && models.isInstalled(chosen)) return chosen
        return Catalog.models.firstOrNull { models.isInstalled(it) }
    }

    /**
     * Adds [text] to a chat (a new one if [chatId] is null) and starts the
     * answer. Returns the chat's id. Throws if there's no model or no room
     * for a new chat.
     */
    fun send(chatId: String?, text: String, voice: Boolean = false): String {
        val message = text.trim()
        require(message.isNotEmpty()) { "Type a message first." }
        val model = currentModel() ?: throw NoModelException()
        val chat = store.get(chatId) ?: store.create()
        // If an answer is still being written, stop it and let it save first,
        // so the messages stay in order.
        val previous = job
        stop()
        job = scope.launch {
            previous?.join()
            val updated = store.update(chat.id) { c ->
                val first = c.messages.isEmpty()
                c.copy(
                    messages = c.messages + ChatMessage(role = "user", text = message, spoken = voice),
                    title = if (first && !c.named) ChatStore.titleFrom(message) else c.title,
                )
            } ?: return@launch
            answer(updated, model, voice)
        }
        return chat.id
    }

    /** Writes a new answer to the last message (replacing the last answer). */
    fun retry(chatId: String) {
        val model = currentModel() ?: return
        val previous = job
        stop()
        job = scope.launch {
            previous?.join()
            val chat = store.update(chatId) { c ->
                val lastUser = c.messages.indexOfLast { it.isUser }
                if (lastUser < 0) c else c.copy(messages = c.messages.take(lastUser + 1))
            } ?: return@launch
            if (chat.messages.lastOrNull()?.isUser == true) answer(chat, model, voice = false)
        }
    }

    fun stop() {
        val j = job ?: return
        if (!j.isActive) return
        engine.stop()
        j.cancel()
    }

    /** The result of one answer. */
    private class Outcome(val text: String, val error: String?, val stopped: Boolean, val tasks: List<String>, val seconds: Double)

    /** Loads the model and streams one answer, calling [onText] with the text so far. */
    private suspend fun run(ask: Ask, model: PhoneModel, onPhase: (String) -> Unit, onText: (String) -> Unit): Outcome {
        val started = System.currentTimeMillis()
        val text = StringBuilder()
        val made = java.util.Collections.synchronizedList(mutableListOf<String>())
        var error: String? = null
        var stopped = false
        taskTools?.made = made
        try {
            onPhase("loading")
            engine.load(model, models.fileFor(model))
            (engine.state.value as? EngineState.Failed)?.let { throw IllegalStateException(it.message) }
            onPhase("waiting")
            var lastEmit = 0L
            engine.answer(ask).collect { piece ->
                text.append(piece)
                _events.tryEmit(AnswerEvent.Piece(ask.chatId, piece))
                // Update the screen at most ~30 times a second.
                val now = System.nanoTime()
                if (now - lastEmit > 33_000_000L) {
                    lastEmit = now
                    onText(text.toString())
                }
            }
        } catch (e: CancellationException) {
            stopped = true
        } catch (e: Exception) {
            error = e.message ?: "Something went wrong."
        } finally {
            taskTools?.made = null
        }
        return Outcome(text.toString().trim(), error, stopped, made.toList(), (System.currentTimeMillis() - started) / 1000.0)
    }

    private suspend fun answer(chat: Chat, model: PhoneModel, voice: Boolean) {
        val history = chat.messages.dropLast(1)
            .filter { it.error == null && it.text.isNotBlank() }
            .map { Turn(it.isUser, it.text) }
        val message = chat.messages.last().text
        val started = System.currentTimeMillis()
        val token = ++answers
        _live.value = LiveAnswer(chat.id, "", started, "loading", voice)
        var out: Outcome? = null
        try {
            out = run(
                Ask(chat.id, history, message, voice), model,
                onPhase = { p -> _live.value = _live.value?.copy(phase = p) },
                onText = { t -> _live.value = LiveAnswer(chat.id, t, started, "writing", voice) },
            )
        } finally {
            val o = out ?: Outcome("", null, true, emptyList(), 0.0)
            if (o.text.isNotEmpty() || o.error != null || o.tasks.isNotEmpty()) {
                val unread = viewing != chat.id || !isForeground()
                store.update(chat.id) { c ->
                    c.copy(
                        messages = c.messages + ChatMessage(
                            role = "assistant",
                            text = o.text,
                            model = model.name,
                            stopped = o.stopped,
                            error = o.error,
                            seconds = o.seconds,
                            spoken = voice,
                            tasks = o.tasks,
                        ),
                        unread = c.unread || unread,
                    )
                }
                if (!isForeground() && o.error == null && !o.stopped && !voice) {
                    notifier.answer(chat.id, store.get(chat.id)?.title ?: "Phoenix AI", o.text.take(300))
                }
            }
            _events.tryEmit(AnswerEvent.Done(chat.id, o.error, o.stopped))
            if (answers == token) _live.value = null
        }
    }

    // Quick questions from the assistant sheet (hold the power button).

    private val _quick = MutableStateFlow(QuickAnswer())
    val quick: StateFlow<QuickAnswer> = _quick.asStateFlow()
    private val quickTurns = mutableListOf<Turn>()

    /** Answers [text] in the assistant sheet's own short conversation. */
    fun ask(text: String, voice: Boolean = false) {
        val message = text.trim()
        if (message.isEmpty()) return
        val model = currentModel()
        if (model == null) {
            _quick.value = QuickAnswer(asked = message, error = "Download a model in Phoenix first.")
            return
        }
        val previous = job
        stop()
        _quick.value = QuickAnswer(asked = message, busy = true, phase = "loading")
        job = scope.launch {
            previous?.join()
            val history = quickTurns.toList()
            val o = run(
                Ask(QUICK, history, message, voice), model,
                onPhase = { p -> _quick.value = _quick.value.copy(phase = p) },
                onText = { t -> _quick.value = _quick.value.copy(text = t, phase = "writing") },
            )
            if (!o.stopped && o.error == null) {
                quickTurns += Turn(true, message)
                quickTurns += Turn(false, o.text)
            }
            _quick.value = QuickAnswer(asked = message, text = o.text, error = o.error, tasks = o.tasks)
            _events.tryEmit(AnswerEvent.Done(QUICK, o.error, o.stopped))
        }
    }

    /** Starts the assistant sheet's conversation over. */
    fun clearQuick() {
        if (job?.isActive == true && _quick.value.busy) stop()
        quickTurns.clear()
        _quick.value = QuickAnswer()
    }

    /** Saves the assistant sheet's conversation as a chat, to keep going in Phoenix. */
    fun keepQuick(): String? {
        if (quickTurns.isEmpty()) return null
        // No room for another chat: just open Phoenix.
        val chat = runCatching { store.create() }.getOrNull() ?: return null
        store.update(chat.id) { c ->
            c.copy(
                title = ChatStore.titleFrom(quickTurns.first().text),
                messages = quickTurns.map { ChatMessage(role = if (it.user) "user" else "assistant", text = it.text) },
            )
        }
        quickTurns.clear()
        _quick.value = QuickAnswer()
        return chat.id
    }

    companion object {
        const val QUICK = "quick"
    }
}
