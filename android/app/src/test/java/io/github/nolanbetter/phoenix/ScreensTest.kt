package io.github.nolanbetter.phoenix

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.nolanbetter.phoenix.chat.LiveAnswer
import io.github.nolanbetter.phoenix.data.Chat
import io.github.nolanbetter.phoenix.data.ChatMessage
import io.github.nolanbetter.phoenix.data.DownloadState
import io.github.nolanbetter.phoenix.data.DownloadStatus
import io.github.nolanbetter.phoenix.data.SettingsValues
import io.github.nolanbetter.phoenix.assist.AssistSheet
import io.github.nolanbetter.phoenix.assist.AssistActions
import io.github.nolanbetter.phoenix.assist.AssistUi
import io.github.nolanbetter.phoenix.chat.QuickAnswer
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.ui.TaskEditor
import io.github.nolanbetter.phoenix.ui.TasksActions
import io.github.nolanbetter.phoenix.ui.TasksScreen
import io.github.nolanbetter.phoenix.ui.TasksUi
import io.github.nolanbetter.phoenix.ui.ChatActions
import io.github.nolanbetter.phoenix.ui.ChatDrawer
import io.github.nolanbetter.phoenix.ui.ChatScreen
import io.github.nolanbetter.phoenix.ui.ChatUi
import io.github.nolanbetter.phoenix.ui.Dictation
import io.github.nolanbetter.phoenix.ui.DrawerActions
import io.github.nolanbetter.phoenix.ui.ModelsActions
import io.github.nolanbetter.phoenix.ui.ModelsScreen
import io.github.nolanbetter.phoenix.ui.ModelsUi
import io.github.nolanbetter.phoenix.ui.Onboarding
import io.github.nolanbetter.phoenix.ui.SettingsActions
import io.github.nolanbetter.phoenix.ui.SettingsScreen
import io.github.nolanbetter.phoenix.ui.SettingsUi
import io.github.nolanbetter.phoenix.ui.VoicePhase
import io.github.nolanbetter.phoenix.ui.VoiceScreen
import io.github.nolanbetter.phoenix.ui.VoiceUi
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import io.github.nolanbetter.phoenix.ui.theme.PhoenixTheme
import io.github.nolanbetter.phoenix.update.UpdateState
import io.github.nolanbetter.phoenix.voice.VoiceOption
import org.junit.Rule
import org.junit.Test

/**
 * Pictures of every screen (in app/src/test/snapshots), rendered without
 * a phone. `./gradlew recordPaparazziDebug` redraws them;
 * `./gradlew verifyPaparazziDebug` checks nothing changed by accident.
 */
class ScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6_PRO, theme = "android:Theme.Material.NoActionBar")

    private val gb = 1_000_000_000L

    private fun shot(theme: String = "dark", content: @Composable () -> Unit) = paparazzi.snapshot {
        // Like Android Studio's previews: entrance animations show their end state.
        CompositionLocalProvider(LocalInspectionMode provides true) { PhoenixTheme(theme) {
            Box(
                Modifier.fillMaxSize().background(Phoenix.colors.bg),
            ) { content() }
        } }
    }

    private val answer = """
        Here's a simple way to make your first website.

        ## What you need
        1. A text editor (any one works)
        2. A web browser
        3. About **10 minutes**

        Save this as `index.html`, then open it in your browser:

        ```html
        <!doctype html>
        <h1>Hello, world!</h1>
        <p>My first page.</p>
        ```

        | Tag | What it does |
        |-----|--------------|
        | `h1` | A big heading |
        | `p` | A paragraph |

        > Tip: change the text and refresh to see it update.
    """.trimIndent()

    private val chat = Chat(
        id = "c1",
        title = "Making a website",
        messages = listOf(
            ChatMessage(id = "m1", role = "user", text = "How do I make a website?"),
            ChatMessage(id = "m2", role = "assistant", text = answer, model = "Gemma 4 E2B"),
            ChatMessage(id = "m3", role = "user", text = "Can I put it online for free?"),
        ),
    )

    private val live = LiveAnswer("c1", "Yes! A few good free options:\n\n- **GitHub Pages**: free hosting straight from a repository\n- **Netlify**: drag and drop your folder", 0, "writing", false)

    @Test
    fun chatEmpty() = shot { ChatScreen(ChatUi(modelName = "Gemma 4 E2B"), ChatActions()) }

    @Test
    fun chatConversation() = shot { ChatScreen(ChatUi(chat = chat, live = live, modelName = "Gemma 4 E2B"), ChatActions()) }

    @Test
    fun chatLight() = shot("light") {
        ChatScreen(ChatUi(chat = chat.copy(messages = chat.messages.take(2)), modelName = "Gemma 4 E2B", reading = "m2"), ChatActions())
    }

    @Test
    fun chatThinkingAndDictating() = shot {
        ChatScreen(
            ChatUi(
                chat = chat.copy(messages = chat.messages.take(1)),
                live = LiveAnswer("c1", "", 0, "loading", false),
                modelName = "Gemma 4 E2B",
                loadingNote = "Starting Gemma 4 E2B…",
                dictation = Dictation("and what about a phone app", 0.6f),
            ),
            ChatActions(),
        )
    }

    @Test
    fun chatError() = shot {
        ChatScreen(
            ChatUi(
                chat = chat.copy(
                    messages = chat.messages.take(1) + ChatMessage(
                        id = "e", role = "assistant", text = "",
                        error = "Your phone ran out of memory for this model. Close some apps, or try a smaller model.",
                    ),
                ),
                modelName = "Gemma 4 E2B",
            ),
            ChatActions(),
        )
    }

    @Test
    fun noModelYet() = shot { ChatScreen(ChatUi(hasModel = false, modelName = null), ChatActions()) }

    @Test
    fun drawer() = shot {
        val now = System.currentTimeMillis()
        ChatDrawer(
            chats = listOf(
                chat.copy(updated = now - 60_000),
                Chat(id = "c2", title = "Science test study plan", updated = now - 3_600_000, unread = true),
                Chat(id = "c3", title = "Dragon story", updated = now - 86_400_000),
                Chat(id = "c4", title = "Quick dinner ideas with what's in the fridge", updated = now - 3 * 86_400_000),
            ),
            current = "c1",
            answering = "c3",
            act = DrawerActions(),
            openTasks = 4,
        )
    }

    private val models = ModelsUi(
        installed = setOf("gemma-4-e2b"),
        downloads = mapOf("gemma-4-e4b" to DownloadState("gemma-4-e4b", DownloadStatus.Downloading, 1_400_000_000, 3_659_530_240, 12_000_000)),
        selected = "gemma-4-e2b",
        usedBytes = 4_000_000_000,
        freeBytes = 41 * gb,
    )

    @Test
    fun modelsScreen() = shot { ModelsScreen(models, ModelsActions()) }

    @Test
    fun modelsFailedAndTooBig() = shot {
        ModelsScreen(
            ModelsUi(
                downloads = mapOf("gemma-4-e2b" to DownloadState("gemma-4-e2b", DownloadStatus.Failed, 900_000_000, 2_588_147_712, error = "No internet connection.")),
                freeBytes = 9 * gb,
                tooBig = setOf("gemma-4-e4b"),
            ),
            ModelsActions(),
        )
    }

    @Test
    fun onboarding() = shot { Onboarding(ModelsUi(freeBytes = 41 * gb), ModelsActions(), onDone = {}) }

    @Test
    fun onboardingDownloading() = shot {
        Onboarding(
            ModelsUi(
                downloads = mapOf("gemma-4-e2b" to DownloadState("gemma-4-e2b", DownloadStatus.Downloading, 1_100_000_000, 2_588_147_712, 20_000_000)),
                freeBytes = 41 * gb,
            ),
            ModelsActions(),
            onDone = {},
        )
    }

    @Test
    fun onboardingReady() = shot { Onboarding(ModelsUi(installed = setOf("gemma-4-e2b"), freeBytes = 38 * gb), ModelsActions(), onDone = {}) }

    @Test
    fun settings() = shot {
        SettingsScreen(
            SettingsUi(
                settings = SettingsValues(voiceName = "en-us-x-iol-local", voiceSpeed = 1.1f),
                voices = listOf(VoiceOption("en-us-x-iol-local", "United States, voice A")),
                update = UpdateState.UpToDate(0),
                version = "0.5.0",
                canInstall = false,
                onGpu = true,
            ),
            SettingsActions(),
        )
    }

    @Test
    fun voiceListening() = shot {
        VoiceScreen(VoiceUi(VoicePhase.Listening, heard = "What should I name my pet dragon", level = 0.5f), "Gemma 4 E2B", animate = false)
    }

    @Test
    fun voiceSpeaking() = shot {
        VoiceScreen(
            VoiceUi(
                VoicePhase.Speaking,
                heard = "What should I name my pet dragon?",
                reply = "How about **Ember**? It suits a dragon that loves warm places, and it's easy to call across the house.",
            ),
            "Gemma 4 E2B",
            animate = false,
        )
    }

    @Test
    fun voiceThinkingLight() = shot("light") {
        VoiceScreen(VoiceUi(VoicePhase.Thinking, heard = "Tell me a fun fact about space"), "Gemma 4 E2B", animate = false)
    }

    @Test
    fun voiceError() = shot {
        VoiceScreen(VoiceUi(VoicePhase.Paused, error = "Phoenix needs the microphone permission to hear you."), "Gemma 4 E2B", animate = false)
    }

    /** The launcher icon as a Pixel shows it: full color, and themed (Material You). */
    // Tasks. "Now" is fixed so the due dates read the same every run:
    // Wednesday, December 16, 2026, 2:30 PM where the test runs.
    private val zone = java.time.ZoneId.systemDefault()
    private val now = java.time.LocalDateTime.of(2026, 12, 16, 14, 30).atZone(zone).toInstant().toEpochMilli()
    private fun at(d: Int, h: Int, m: Int = 0) = java.time.LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private val tasks = listOf(
        Task(id = "t1", title = "Turn in the bio lab report", due = at(16, 11), created = 1),
        Task(id = "t2", title = "Charge my phone", due = at(16, 21), byAi = true, created = 2),
        Task(id = "t3", title = "Robotics club practice", notes = "Bring the spare battery", due = at(17, 16, 30), created = 3),
        Task(id = "t4", title = "Call Grandma", due = at(17, 9), allDay = true, byAi = true, created = 4),
        Task(id = "t5", title = "Order the new fan for the PC", due = at(19, 10), created = 5),
        Task(id = "t6", title = "Back up the Minecraft world", created = 6),
        Task(id = "t7", title = "Pick up batteries", done = true, doneAt = at(16, 13, 5), created = 7),
        Task(id = "t8", title = "Email coach about Saturday", done = true, doneAt = at(15, 19, 40), byAi = true, created = 8),
    )

    @Test
    fun tasksScreen() = shot { TasksScreen(TasksUi(tasks = tasks, now = now), TasksActions()) }

    @Test
    fun tasksWithDoneOpenLight() = shot("light") {
        TasksScreen(TasksUi(tasks = tasks.drop(2), now = now, notificationsOn = false), TasksActions(), startWithDoneOpen = true)
    }

    @Test
    fun tasksEmpty() = shot { TasksScreen(TasksUi(now = now), TasksActions()) }

    @Test
    fun taskEditor() = shot {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)).padding(24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            TaskEditor(tasks[2], isNew = false, now = now, onSave = {}, onDelete = {}, onClose = {}, inDialog = false)
        }
    }

    @Test
    fun chatMadeATask() = shot {
        val reply = ChatMessage(role = "assistant", text = "Done! I'll remind you tomorrow at 4:30 PM.", tasks = listOf("t3"))
        val c = Chat(id = "c2", title = "Practice reminder", messages = listOf(ChatMessage(role = "user", text = "Remind me about robotics practice tomorrow at 4:30"), reply))
        ChatScreen(ChatUi(chat = c, modelName = "Gemma 4 E2B", tasks = tasks.associateBy { it.id }, now = now), ChatActions())
    }

    private fun assist(ui: AssistUi) = shot {
        // Something to sit on top of, like the app you were in.
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF2A3440)))
        AssistSheet(ui, now, AssistActions())
    }

    @Test
    fun assistListening() = assist(AssistUi(listening = Dictation(partial = "Remind me to call Grandma tomorrow", level = 0.6f), modelName = "Gemma 4 E2B"))

    @Test
    fun assistIdle() = assist(AssistUi(modelName = "Gemma 4 E2B"))

    @Test
    fun assistAddedATask() = assist(
        AssistUi(
            answer = QuickAnswer(asked = "Remind me to call Grandma tomorrow", text = "Got it! I added **Call Grandma** for tomorrow."),
            made = listOf(tasks[3]),
            modelName = "Gemma 4 E2B",
        )
    )

    @Test
    fun launcherIcon() = paparazzi.snapshot {
        androidx.compose.foundation.layout.Row(
            Modifier.background(androidx.compose.ui.graphics.Color(0xFFE8EEF4)).padding(24.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp),
        ) {
            for (shape in listOf(CircleShape, RoundedCornerShape(30))) {
                Box(Modifier.size(108.dp).clip(shape)) {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                }
            }
            // Themed icons: Android draws the one-color layer on a wallpaper-matched color.
            Box(Modifier.size(108.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFFD7E3FF))) {
                Image(
                    painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.fillMaxSize(),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(androidx.compose.ui.graphics.Color(0xFF1B3A6B)),
                )
            }
            Box(Modifier.size(48.dp).background(androidx.compose.ui.graphics.Color(0xFF333333)), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Image(painterResource(R.drawable.ic_notification), null, Modifier.size(24.dp))
            }
        }
    }
}
