package io.github.nolanbetter.phoenix

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.nolanbetter.phoenix.chat.ChatController
import io.github.nolanbetter.phoenix.data.ChatStore
import io.github.nolanbetter.phoenix.data.ModelStore
import io.github.nolanbetter.phoenix.data.Settings
import io.github.nolanbetter.phoenix.engine.ChatEngine
import io.github.nolanbetter.phoenix.tasks.Reminders
import io.github.nolanbetter.phoenix.tasks.TaskStore
import io.github.nolanbetter.phoenix.tasks.TaskTools
import com.google.ai.edge.litertlm.tool
import io.github.nolanbetter.phoenix.update.UpdateState
import io.github.nolanbetter.phoenix.update.Updater
import io.github.nolanbetter.phoenix.voice.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class PhoenixApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

val Context.graph: AppGraph get() = (applicationContext as PhoenixApp).graph

/** The app's long-lived parts, made once. */
class AppGraph(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = Settings(app)
    val notifier = Notifier(app)
    val store = ChatStore(File(app.filesDir, "chats"))
    val models = ModelStore(app, scope)
    val tasks = TaskStore(File(app.filesDir, "tasks.json"))
    val reminders = Reminders(app)
    val taskTools = TaskTools(tasks)
    val engine = ChatEngine(settings, listOf(tool(taskTools)))
    val speaker by lazy { Speaker(app, settings) }
    val updater = Updater(app, settings, scope)

    @Volatile var foreground = false
        private set

    /** Set when the graphics chip crashed Phoenix last time, to tell the person. */
    var gpuCrashed = false
        private set

    val chats = ChatController(scope, store, models, engine, settings, notifier, { foreground }, taskTools)

    private var releaseJob: Job? = null

    init {
        // If the app died while starting the model on the graphics chip,
        // use the processor from now on.
        if (settings.gpuTrial) {
            settings.gpuTrial = false
            settings.update { it.copy(useGpu = false) }
            gpuCrashed = true
        }

        // Keep each task's reminder in step with it, and set them all again
        // when Phoenix starts (after a restart or an update).
        scope.launch(Dispatchers.Default) {
            reminders.syncAll(tasks.tasks.value)
            tasks.changes.collect { t ->
                reminders.sync(t)
                if (t.done) reminders.dismiss(t.id)
            }
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground = true
                releaseJob?.cancel()
                updater.check()
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground = false
                // Install a downloaded update while nobody's looking.
                if (settings.value.autoUpdate && updater.state.value is UpdateState.Ready && updater.lastInstallError == null &&
                    !chats.busy && models.downloads.value.values.none { it.active }
                ) {
                    scope.launch { updater.install() }
                }
                // Free the model's memory after a few minutes in the background.
                releaseJob = scope.launch {
                    delay(3 * 60_000L)
                    if (!foreground && !chats.busy) engine.unload()
                }
            }
        })
    }
}
