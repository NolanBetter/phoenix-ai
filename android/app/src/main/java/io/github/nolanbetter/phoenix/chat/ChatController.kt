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

    private suspend fun answer(chat: Chat, model: PhoneModel, voice: Boolean) {
        val history = chat.messages.dropLast(1)
            .filter { it.error == null && it.text.isNotBlank() }
            .map { Turn(it.isUser, it.text) }
        val message = chat.messages.last().text
        val started = System.currentTimeMillis()
        val token = ++answers
        _live.value = LiveAnswer(chat.id, "", started, "loading", voice)
        val text = StringBuilder()
        var error: String? = null
        var stopped = false
        try {
            engine.load(model, models.fileFor(model))
            (engine.state.value as? EngineState.Failed)?.let { throw IllegalStateException(it.message) }
            _live.value = _live.value?.copy(phase = "waiting")
            var lastEmit = 0L
            engine.answer(Ask(chat.id, history, message, voice)).collect { piece ->
                text.append(piece)
                _events.tryEmit(AnswerEvent.Piece(chat.id, piece))
                // Update the screen at most ~30 times a second.
                val now = System.nanoTime()
                if (now - lastEmit > 33_000_000L) {
                    lastEmit = now
                    _live.value = LiveAnswer(chat.id, text.toString(), started, "writing", voice)
                }
            }
        } catch (e: CancellationException) {
            stopped = true
        } catch (e: Exception) {
            error = e.message ?: "Something went wrong."
        } finally {
            val seconds = (System.currentTimeMillis() - started) / 1000.0
            val reply = text.toString().trim()
            if (reply.isNotEmpty() || error != null) {
                val unread = viewing != chat.id || !isForeground()
                store.update(chat.id) { c ->
                    c.copy(
                        messages = c.messages + ChatMessage(
                            role = "assistant",
                            text = reply,
                            model = model.name,
                            stopped = stopped,
                            error = error,
                            seconds = seconds,
                            spoken = voice,
                        ),
                        unread = c.unread || unread,
                    )
                }
                if (!isForeground() && error == null && !stopped && !voice) {
                    notifier.answer(chat.id, store.get(chat.id)?.title ?: "Phoenix AI", reply.take(300))
                }
            }
            _events.tryEmit(AnswerEvent.Done(chat.id, error, stopped))
            if (answers == token) _live.value = null
        }
    }
}
