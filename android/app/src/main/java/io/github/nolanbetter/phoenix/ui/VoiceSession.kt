package io.github.nolanbetter.phoenix.ui

import io.github.nolanbetter.phoenix.chat.AnswerEvent
import io.github.nolanbetter.phoenix.chat.ChatController
import io.github.nolanbetter.phoenix.engine.SentenceChunker
import io.github.nolanbetter.phoenix.voice.Listener
import io.github.nolanbetter.phoenix.voice.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VoicePhase { Off, Listening, Thinking, Speaking, Paused }

data class VoiceUi(
    val phase: VoicePhase = VoicePhase.Off,
    /** What Phoenix heard (live while listening). */
    val heard: String = "",
    /** The answer so far. */
    val reply: String = "",
    /** Microphone loudness, 0–1. */
    val level: Float = 0f,
    val muted: Boolean = false,
    val error: String? = null,
)

/**
 * A spoken conversation: listen, answer, speak the answer, listen again.
 * The answer is spoken a sentence at a time while it's still being
 * written, so Phoenix starts talking quickly. Tapping the circle while it
 * talks interrupts it. Everything here runs on the main thread.
 */
class VoiceSession(
    private val scope: CoroutineScope,
    private val listener: Listener,
    private val speaker: Speaker,
    private val chats: ChatController,
    private val onChat: (String) -> Unit,
) {
    private val _ui = MutableStateFlow(VoiceUi())
    val ui: StateFlow<VoiceUi> = _ui.asStateFlow()

    private var chatId: String? = null
    private var misses = 0
    private var chunker = SentenceChunker()
    private var answering = false
    private var events: Job? = null

    val active: Boolean get() = _ui.value.phase != VoicePhase.Off

    fun start(chat: String?) {
        if (active) return
        chatId = chat
        misses = 0
        _ui.value = VoiceUi(phase = VoicePhase.Listening)
        events = scope.launch { chats.events.collect { onAnswer(it) } }
        listen()
    }

    private fun listen() {
        if (!active) return
        _ui.update { it.copy(phase = VoicePhase.Listening, heard = "", level = 0f, error = null) }
        listener.start { e ->
            when (e) {
                is Listener.Event.Level -> _ui.update { it.copy(level = e.level) }
                is Listener.Event.Partial -> _ui.update { it.copy(heard = e.text) }
                is Listener.Event.Final -> heard(e.text)
                Listener.Event.Nothing -> {
                    // Silence: keep listening once, then wait for a tap.
                    if (++misses >= 2) _ui.update { it.copy(phase = VoicePhase.Paused, level = 0f) } else listen()
                }
                is Listener.Event.Failed -> _ui.update { it.copy(phase = VoicePhase.Paused, error = e.message, level = 0f) }
                Listener.Event.Ready -> {}
            }
        }
    }

    private fun heard(text: String) {
        if (!active) return
        misses = 0
        _ui.update { it.copy(phase = VoicePhase.Thinking, heard = text, reply = "", level = 0f) }
        chunker = SentenceChunker()
        answering = true
        try {
            val id = chats.send(chatId, text, voice = true)
            chatId = id
            onChat(id)
        } catch (e: Exception) {
            answering = false
            _ui.update { it.copy(phase = VoicePhase.Paused, error = e.message) }
        }
    }

    private fun onAnswer(e: AnswerEvent) {
        when (e) {
            is AnswerEvent.Piece -> if (answering && e.chatId == chatId) {
                _ui.update { it.copy(reply = it.reply + e.text) }
                if (!_ui.value.muted) {
                    for (sentence in chunker.feed(e.text)) {
                        speaker.say(sentence)
                        _ui.update { it.copy(phase = VoicePhase.Speaking) }
                    }
                }
            }
            is AnswerEvent.Done -> if (answering && e.chatId == chatId) {
                answering = false
                if (e.error != null) {
                    _ui.update { it.copy(phase = VoicePhase.Paused, error = e.error) }
                    return
                }
                if (!_ui.value.muted) {
                    chunker.flush()?.let {
                        speaker.say(it)
                        _ui.update { s -> s.copy(phase = VoicePhase.Speaking) }
                    }
                }
                speaker.whenIdle {
                    scope.launch {
                        delay(250)
                        if (active && !answering) listen()
                    }
                }
            }
        }
    }

    /** The big circle: stop listening and answer, interrupt, or start again. */
    fun tap() {
        when (_ui.value.phase) {
            VoicePhase.Listening -> listener.finish()
            VoicePhase.Thinking, VoicePhase.Speaking -> {
                answering = false
                chats.stop()
                speaker.stop()
                listen()
            }
            VoicePhase.Paused -> {
                misses = 0
                listen()
            }
            VoicePhase.Off -> {}
        }
    }

    fun toggleMute() {
        val muted = !_ui.value.muted
        _ui.update { it.copy(muted = muted) }
        if (muted) speaker.stop()
    }

    fun end() {
        if (!active) return
        listener.cancel()
        speaker.stop()
        if (answering) chats.stop()
        answering = false
        events?.cancel()
        _ui.value = VoiceUi()
    }
}
