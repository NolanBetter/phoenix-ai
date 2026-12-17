package io.github.nolanbetter.phoenix.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.util.Locale

/**
 * Turns speech into text with the phone's own speech recognizer. On Pixels
 * this runs on the phone (the same one the keyboard's voice typing uses),
 * so nothing is sent anywhere. Must be used from the main thread.
 */
class Listener(private val context: Context) {
    sealed interface Event {
        data object Ready : Event
        data class Level(val level: Float) : Event
        data class Partial(val text: String) : Event
        data class Final(val text: String) : Event
        /** Nothing was heard (silence or no words recognized). */
        data object Nothing : Event
        data class Failed(val message: String) : Event
    }

    private var recognizer: SpeechRecognizer? = null
    private var onDevice = true
    private var onEvent: ((Event) -> Unit)? = null
    var listening = false
        private set

    fun available(): Boolean =
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context) || SpeechRecognizer.isRecognitionAvailable(context)

    fun start(onEvent: (Event) -> Unit) {
        stopQuietly()
        this.onEvent = onEvent
        if (!available()) {
            onEvent(Event.Failed("This phone has no speech recognition. Install or turn on Speech Services by Google."))
            return
        }
        val useOnDevice = onDevice && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val r = if (useOnDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { emit(Event.Ready) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { emit(Event.Level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { emit(Event.Level(0f)) }
            override fun onPartialResults(partialResults: Bundle?) {
                best(partialResults)?.let { emit(Event.Partial(it)) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onResults(results: Bundle?) {
                listening = false
                val text = best(results)
                emit(if (text.isNullOrBlank()) Event.Nothing else Event.Final(text))
            }
            override fun onError(error: Int) {
                listening = false
                Log.i("Phoenix", "Speech recognizer error $error (on device: $useOnDevice)")
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> emit(Event.Nothing)
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                        if (useOnDevice) {
                            // The phone's offline speech pack for this language isn't
                            // there yet: ask for it, and use the regular recognizer now.
                            if (Build.VERSION.SDK_INT >= 33) runCatching { r.triggerModelDownload(intent()) }
                            onDevice = false
                            val cb = this@Listener.onEvent
                            stopQuietly()
                            if (cb != null) start(cb)
                        } else {
                            emit(Event.Failed("Speech recognition isn't available for your language yet."))
                        }
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        emit(Event.Failed("Phoenix needs the microphone permission to hear you."))
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        emit(Event.Failed("Speech recognition needs its offline language pack. Connect to the internet once so your phone can download it."))
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> emit(Event.Failed("The microphone is busy. Try again in a moment."))
                    SpeechRecognizer.ERROR_CLIENT -> emit(Event.Nothing)
                    else -> emit(Event.Failed("Speech recognition stopped (error $error)."))
                }
            }
        })
        listening = true
        r.startListening(intent())
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
    }

    private fun best(b: Bundle?): String? =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun emit(e: Event) { onEvent?.invoke(e) }

    /** Stops listening; whatever was heard so far comes back as a final result. */
    fun finish() {
        recognizer?.stopListening()
    }

    /** Stops without a result. */
    fun cancel() {
        onEvent = null
        stopQuietly()
    }

    private fun stopQuietly() {
        listening = false
        recognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        recognizer = null
    }
}
