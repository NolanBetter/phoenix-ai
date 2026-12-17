package io.github.nolanbetter.phoenix.engine

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ToolProvider
import io.github.nolanbetter.phoenix.data.Device
import io.github.nolanbetter.phoenix.data.PhoneModel
import io.github.nolanbetter.phoenix.data.Settings
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException

sealed interface EngineState {
    data object Idle : EngineState
    data class Loading(val model: PhoneModel) : EngineState
    data class Ready(val model: PhoneModel, val onGpu: Boolean) : EngineState
    data class Failed(val model: PhoneModel, val message: String) : EngineState
}

class EngineException(message: String) : Exception(message)

/** What to answer: the chat so far and the new message. */
data class Ask(val chatId: String, val history: List<Turn>, val message: String, val voice: Boolean)

/**
 * Runs a model with Google's LiteRT-LM. One model is loaded at a time.
 * A conversation is kept for the chat being answered, so a follow-up
 * doesn't re-read the whole chat; switching chats (or stopping an answer)
 * starts a fresh conversation that's given the earlier messages.
 */
class ChatEngine(
    private val settings: Settings,
    /** Tools the model may call (the task list). */
    private val tools: List<ToolProvider> = emptyList(),
) {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "phoenix-engine") }
    private val dispatcher = thread.asCoroutineDispatcher()
    // Native calls on a conversation (cancel, close, create) are serialized:
    // a cancel racing a close crashes. close() waits for a running answer while
    // holding this lock, so the answer's callbacks must never take it; they
    // use stateLock, which only guards the bookkeeping below.
    private val lock = Any()
    private val stateLock = Any()

    private var engine: Engine? = null
    private var model: PhoneModel? = null
    @Volatile private var conversation: Conversation? = null
    /** Which chat the conversation holds, and how many messages are in it. */
    private var convChat: String? = null
    private var convMessages = -1
    private var convVoice = false
    private var convCreated = 0L
    @Volatile private var toolsBroken = false

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    val loadedModel: PhoneModel? get() = (state.value as? EngineState.Ready)?.model

    /** Loads [m] from [file] (or does nothing if it's already loaded). */
    suspend fun load(m: PhoneModel, file: File) = withContext(dispatcher) {
        val current = _state.value
        if (current is EngineState.Ready && current.model.id == m.id) return@withContext
        closeAll()
        _state.value = EngineState.Loading(m)
        if (!file.isFile) {
            _state.value = EngineState.Failed(m, "${m.name} isn't downloaded.")
            return@withContext
        }
        val wantGpu = settings.value.useGpu ?: Device.gpuByDefault()
        var onGpu = false
        var error: Throwable? = null
        if (wantGpu) {
            // If the graphics chip crashes the app, gpuTrial is still set on the
            // next start and Phoenix switches to the processor (see PhoenixApp).
            settings.gpuTrial = true
            try {
                engine = start(file, Backend.GPU(), m)
                onGpu = true
            } catch (e: Throwable) {
                Log.w("Phoenix", "Graphics chip didn't start, using the processor", e)
                error = e
                settings.update { it.copy(useGpu = false) }
            } finally {
                settings.gpuTrial = false
            }
        }
        if (engine == null) {
            try {
                engine = start(file, Backend.CPU(), m)
            } catch (e: Throwable) {
                Log.e("Phoenix", "Model didn't start", e)
                error = e
            }
        }
        if (engine == null) {
            _state.value = EngineState.Failed(m, friendly(error))
        } else {
            model = m
            _state.value = EngineState.Ready(m, onGpu)
        }
    }

    private fun start(file: File, backend: Backend, m: PhoneModel): Engine {
        val e = Engine(EngineConfig(modelPath = file.absolutePath, backend = backend, maxNumTokens = m.contextTokens))
        try {
            e.initialize()
        } catch (t: Throwable) {
            runCatching { e.close() }
            throw t
        }
        return e
    }

    suspend fun unload() = withContext(dispatcher) {
        closeAll()
        _state.value = EngineState.Idle
    }

    private fun closeAll() {
        synchronized(lock) {
            runCatching { conversation?.cancelProcess() }
            runCatching { conversation?.close() }
            synchronized(stateLock) {
                conversation = null
                convChat = null
            }
            runCatching { engine?.close() }
            engine = null
            model = null
        }
    }

    /** Stops the answer being written, if any. */
    fun stop() {
        synchronized(lock) { runCatching { conversation?.cancelProcess() } }
        synchronized(stateLock) { convMessages = -1 } // a stopped conversation isn't reused
    }

    /**
     * Streams the answer to [ask] as pieces of text. Cancelling the flow
     * stops the model.
     */
    fun answer(ask: Ask): Flow<String> = callbackFlow {
        val m = model ?: throw EngineException("No model is loaded.")
        val e = engine ?: throw EngineException("No model is loaded.")
        val conv = conversationFor(e, m, ask)
        var finished = false
        val callback = object : MessageCallback {
            override fun onMessage(message: Message) {
                // Only the words: tool calls come through here too.
                val text = message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                if (text.isNotEmpty()) trySend(text)
            }

            override fun onDone() {
                finished = true
                synchronized(stateLock) {
                    if (conversation === conv) {
                        convChat = ask.chatId
                        convMessages = ask.history.size + 2
                        convVoice = ask.voice
                    }
                }
                close()
            }

            override fun onError(throwable: Throwable) {
                finished = true
                synchronized(stateLock) { if (conversation === conv) convMessages = -1 }
                if (throwable is CancellationException) close() else close(EngineException(friendly(throwable)))
            }
        }
        try {
            conv.sendMessageAsync(ask.message, callback)
        } catch (t: Throwable) {
            synchronized(stateLock) { convMessages = -1 }
            throw EngineException(friendly(t))
        }
        awaitClose {
            if (!finished) {
                synchronized(lock) { runCatching { conv.cancelProcess() } }
                synchronized(stateLock) { if (conversation === conv) convMessages = -1 }
            }
        }
    }.flowOn(dispatcher)

    /** The conversation to send [ask] to: the current one if it holds this chat, or a new one. */
    private fun conversationFor(e: Engine, m: PhoneModel, ask: Ask): Conversation {
        synchronized(lock) {
            val current = conversation
            val matches = synchronized(stateLock) {
                convChat == ask.chatId && convMessages == ask.history.size && convVoice == ask.voice
            }
            // The system prompt holds the time (for due dates), so start fresh after a while.
            val fresh = System.currentTimeMillis() - convCreated < FRESH_MS
            val reuse = current != null && matches && fresh && current.isAlive &&
                runCatching { current.getTokenCount() }.getOrDefault(Int.MAX_VALUE) +
                Prompt.estimateTokens(ask.message) + REPLY_ROOM < m.contextTokens
            if (reuse) return current!!

            // Cancel first: close() waits for anything still running.
            runCatching { current?.cancelProcess() }
            runCatching { current?.close() }
            conversation = null

            // Give the new conversation as much of the chat as fits, leaving room to answer.
            val withTools = tools.isNotEmpty() && !toolsBroken
            val system = Prompt.system(ask.voice, tasks = withTools)
            val budget = m.contextTokens - Prompt.estimateTokens(system) - Prompt.estimateTokens(ask.message) - REPLY_ROOM
            val history = Prompt.fit(ask.history, budget.coerceAtLeast(0)).map {
                if (it.user) Message.user(it.text) else Message.model(it.text)
            }
            fun create(useTools: Boolean, prompt: String) = e.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(prompt),
                    initialMessages = history,
                    tools = if (useTools) tools else emptyList(),
                    // Google's recommended settings for Gemma.
                    samplerConfig = SamplerConfig(topK = 64, topP = 0.95, temperature = 1.0),
                )
            )
            val conv = if (!withTools) create(false, system) else try {
                create(true, system)
            } catch (t: Exception) {
                // If the task tools can't be set up, keep chatting without them.
                Log.w(TAG, "Couldn't give the model its task tools", t)
                toolsBroken = true
                create(false, Prompt.system(ask.voice, tasks = false))
            }
            convCreated = System.currentTimeMillis()
            synchronized(stateLock) {
                conversation = conv
                convChat = ask.chatId
                convMessages = -1
                convVoice = ask.voice
            }
            return conv
        }
    }

    private fun friendly(t: Throwable?): String {
        val msg = t?.message.orEmpty()
        return when {
            msg.contains("memory", ignoreCase = true) || t is OutOfMemoryError ->
                "Your phone ran out of memory for this model. Close some apps, or try a smaller model."
            msg.contains("context", ignoreCase = true) || msg.contains("max_num_tokens", ignoreCase = true) ->
                "This chat is too long for the model to keep in mind. Start a new chat."
            msg.isBlank() -> "The model stopped unexpectedly."
            else -> "The model stopped: ${msg.lineSequence().first().take(200)}"
        }
    }

    companion object {
        /** Tokens kept free for the answer. */
        const val REPLY_ROOM = 1024

        private const val TAG = "PhoenixEngine"

        /** How long a conversation is reused before it's started again with the current time. */
        const val FRESH_MS = 20 * 60_000L
    }
}
