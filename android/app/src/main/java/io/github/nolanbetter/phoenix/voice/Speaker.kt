package io.github.nolanbetter.phoenix.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import io.github.nolanbetter.phoenix.data.Settings
import io.github.nolanbetter.phoenix.engine.speakableText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class VoiceOption(val name: String, val label: String)

/**
 * Speaks with the phone's text-to-speech voices (Google's on Pixels). It
 * only offers voices that are installed on the phone, so speaking works
 * offline.
 */
class Speaker(context: Context, private val settings: Settings) {
    private val pending = AtomicInteger(0)
    private var ready = false
    private val waiting = mutableListOf<() -> Unit>()
    private var onIdle: (() -> Unit)? = null

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    /** Pulses to 1 at the start of each word, for the voice chat animation. */
    private val _beat = MutableStateFlow(0L)
    val beat: StateFlow<Long> = _beat.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    /** Whether the phone's text-to-speech has started (voices are known). */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        synchronized(waiting) {
            ready = status == TextToSpeech.SUCCESS
            if (ready) waiting.forEach { it() }
            waiting.clear()
        }
        _isReady.value = ready
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { _speaking.value = true }
            override fun onDone(utteranceId: String?) { finished() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { finished() }
            override fun onError(utteranceId: String?, errorCode: Int) { finished() }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { finished() }
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                _beat.value = System.nanoTime()
            }
        })
    }

    private fun finished() {
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            _speaking.value = false
            onIdle?.let { cb -> onIdle = null; cb() }
        }
    }

    private fun whenReady(action: () -> Unit) {
        synchronized(waiting) { if (ready) action() else waiting += action }
    }

    /** Installed voices for the phone's language, best first. */
    fun voices(): List<VoiceOption> {
        if (!ready) return emptyList()
        val lang = Locale.getDefault().language
        val list = runCatching { tts.voices }.getOrNull().orEmpty()
            .filter { v ->
                v.locale.language == lang && !v.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features
            }
            .sortedWith(compareBy<Voice>({ it.locale.country != Locale.getDefault().country }, { it.locale.country }, { -it.quality }, { it.name }))
        val counts = mutableMapOf<String, Int>()
        return list.map { v ->
            val region = v.locale.getDisplayCountry(Locale.getDefault()).ifEmpty { v.locale.displayLanguage }
            val n = counts.merge(region, 1, Int::plus)!!
            VoiceOption(v.name, "$region, voice ${('A' + n - 1)}")
        }
    }

    private fun applySettings() {
        val s = settings.value
        tts.setSpeechRate(s.voiceSpeed)
        val wanted = s.voiceName?.let { name -> runCatching { tts.voices }.getOrNull()?.firstOrNull { it.name == name } }
        if (wanted != null) tts.voice = wanted else tts.language = Locale.getDefault()
    }

    /**
     * Speaks [text] after anything already queued (or instead of it, with
     * [interrupt]). Markdown and code are tidied up first.
     */
    fun say(text: String, interrupt: Boolean = false) {
        val clean = speakableText(text)
        if (clean.isBlank()) return
        pending.incrementAndGet()
        whenReady {
            applySettings()
            // Long texts are split; TTS engines have a length limit.
            val parts = clean.chunked(TextToSpeech.getMaxSpeechInputLength() - 100)
            pending.addAndGet(parts.size - 1)
            parts.forEachIndexed { i, part ->
                val mode = if (interrupt && i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                tts.speak(part, mode, null, "phoenix-${System.nanoTime()}")
            }
        }
    }

    /** Runs [action] once everything queued has been spoken (now, if nothing is). */
    fun whenIdle(action: () -> Unit) {
        if (pending.get() <= 0) action() else onIdle = action
    }

    fun stop() {
        onIdle = null
        pending.set(0)
        if (ready) tts.stop()
        _speaking.value = false
    }

    fun shutdown() = tts.shutdown()
}
