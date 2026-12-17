package io.github.nolanbetter.phoenix.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nolanbetter.phoenix.chat.NoModelException
import io.github.nolanbetter.phoenix.data.PhoneModel
import io.github.nolanbetter.phoenix.data.SettingsValues
import io.github.nolanbetter.phoenix.graph
import io.github.nolanbetter.phoenix.tasks.QuickParse
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.voice.Listener
import io.github.nolanbetter.phoenix.voice.VoiceOption
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class Screen { Chat, Tasks, Models, Settings }

/** Dictation into the message box. */
data class Dictation(val partial: String = "", val level: Float = 0f)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val g = app.graph

    val settings = g.settings.state
    val chats = g.store.chats
    val live = g.chats.live
    val engine = g.engine.state
    val installed = g.models.installed
    val downloads = g.models.downloads
    val update = g.updater.state
    val tasks = g.tasks.tasks

    private val _screen = MutableStateFlow(Screen.Chat)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    /** The chat on screen; null is a new, empty chat. */
    private val _chatId = MutableStateFlow<String?>(null)
    val chatId: StateFlow<String?> = _chatId.asStateFlow()

    private val _notice = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Short messages for the snackbar. */
    val notice: SharedFlow<String> = _notice.asSharedFlow()

    private val listener = Listener(app)
    private val _dictation = MutableStateFlow<Dictation?>(null)
    val dictation: StateFlow<Dictation?> = _dictation.asStateFlow()
    private val _dictated = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Finished dictation text, to add to the message box. */
    val dictated: SharedFlow<String> = _dictated.asSharedFlow()

    val voice = VoiceSession(viewModelScope, Listener(app), g.speaker, g.chats) { id -> openChat(id) }

    /** Which message is being read aloud (its id), if any. */
    private val _reading = MutableStateFlow<String?>(null)
    val reading: StateFlow<String?> = _reading.asStateFlow()

    init {
        if (g.gpuCrashed) say("The graphics chip didn't work for the model on this phone, so Phoenix uses the processor now.")
        viewModelScope.launch {
            g.speaker.speaking.collect { if (!it) _reading.value = null }
        }
    }

    fun say(message: String) {
        _notice.tryEmit(message)
    }

    fun go(screen: Screen) {
        _screen.value = screen
    }

    fun openChat(id: String?) {
        _chatId.value = id
        g.chats.viewing = id
        id?.let { g.store.markRead(it) }
        _screen.value = Screen.Chat
    }

    fun newChat() = openChat(null)

    /** Sends a message; returns false (and says why) if it couldn't. */
    fun send(text: String): Boolean {
        if (text.isBlank()) return false
        return try {
            val id = g.chats.send(_chatId.value, text)
            openChat(id)
            true
        } catch (e: NoModelException) {
            say("Download a model first.")
            go(Screen.Models)
            false
        } catch (e: Exception) {
            say(e.message ?: "Couldn't send that.")
            false
        }
    }

    fun stop() = g.chats.stop()

    /** Starts the model early (when the person starts typing or talking), so the answer comes sooner. */
    fun preload() {
        val m = g.chats.currentModel() ?: return
        if (g.engine.loadedModel?.id == m.id || g.chats.busy) return
        if (g.engine.state.value is io.github.nolanbetter.phoenix.engine.EngineState.Loading) return
        g.scope.launch { g.engine.load(m, g.models.fileFor(m)) }
    }

    fun startVoice() {
        cancelDictation()
        voice.start(_chatId.value)
        preload()
    }

    fun retry() {
        _chatId.value?.let { g.chats.retry(it) }
    }

    fun deleteChat(id: String) {
        if (g.chats.live.value?.chatId == id) g.chats.stop()
        g.store.delete(id)
        if (_chatId.value == id) openChat(null)
    }

    fun renameChat(id: String, title: String) = g.store.rename(id, title)

    fun copy(text: String) {
        val cm = getApplication<Application>().getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Phoenix AI", text))
    }

    fun readAloud(id: String, text: String) {
        if (_reading.value == id) {
            g.speaker.stop()
            _reading.value = null
            return
        }
        g.speaker.stop()
        _reading.value = id
        g.speaker.say(text, interrupt = true)
    }

    // Dictation

    fun startDictation() {
        if (_dictation.value != null) return
        _dictation.value = Dictation()
        listener.start { e ->
            when (e) {
                is Listener.Event.Level -> _dictation.value = _dictation.value?.copy(level = e.level)
                is Listener.Event.Partial -> _dictation.value = _dictation.value?.copy(partial = e.text)
                is Listener.Event.Final -> {
                    _dictation.value = null
                    _dictated.tryEmit(e.text)
                }
                Listener.Event.Nothing -> _dictation.value = null
                is Listener.Event.Failed -> {
                    _dictation.value = null
                    say(e.message)
                }
                Listener.Event.Ready -> {}
            }
        }
    }

    fun finishDictation() = listener.finish()

    fun cancelDictation() {
        listener.cancel()
        _dictation.value = null
    }

    // Tasks

    /** Adds a task as typed ("Call Sam Friday at 5"). */
    fun addTask(text: String): Task? {
        if (text.isBlank()) return null
        val p = QuickParse.parse(text)
        return g.tasks.add(Task(title = p.title, due = p.due, allDay = p.allDay))
    }

    fun saveTask(t: Task) {
        if (g.tasks.get(t.id) == null) g.tasks.add(t) else g.tasks.update(t.id) { t }
    }

    fun toggleTask(id: String, done: Boolean) {
        g.tasks.setDone(id, done)
    }

    fun deleteTask(id: String) {
        g.tasks.delete(id)
    }

    fun restoreTask(t: Task) = g.tasks.restore(t)

    fun clearDone() = g.tasks.clearDone()

    // Models

    fun download(m: PhoneModel) = g.models.start(m)
    fun pause(m: PhoneModel) = g.models.pause(m)
    fun cancelDownload(m: PhoneModel) = g.models.cancel(m)

    fun deleteModel(m: PhoneModel) {
        viewModelScope.launch {
            if (g.engine.loadedModel?.id == m.id) {
                g.chats.stop()
                g.engine.unload()
            }
            g.models.delete(m)
        }
    }

    fun useModel(m: PhoneModel) {
        g.settings.update { it.copy(modelId = m.id) }
        if (g.engine.loadedModel != null && g.engine.loadedModel?.id != m.id) {
            viewModelScope.launch { g.engine.unload() }
        }
    }

    fun freeBytes() = g.models.freeBytes()
    fun usedBytes() = g.models.usedBytes()
    fun remaining(m: PhoneModel) = g.models.remaining(m)

    // Settings

    fun updateSettings(change: (SettingsValues) -> SettingsValues) {
        val before = g.settings.value
        g.settings.update(change)
        val after = g.settings.value
        if (before.useGpu != after.useGpu && g.engine.loadedModel != null && !g.chats.busy) {
            viewModelScope.launch { g.engine.unload() }
        }
    }

    fun voices(): List<VoiceOption> = g.speaker.voices()

    fun tryVoice() = g.speaker.say("Hi, I'm Phoenix. This is how I sound.", interrupt = true)

    fun checkForUpdates() = g.updater.check(now = true)

    fun installUpdate() {
        viewModelScope.launch { g.updater.install() }
    }

    fun finishOnboarding() {
        g.settings.onboarded = true
    }

    override fun onCleared() {
        listener.cancel()
        voice.end()
        super.onCleared()
    }
}
