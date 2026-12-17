package io.github.nolanbetter.phoenix.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nolanbetter.phoenix.assist.AssistantRole
import io.github.nolanbetter.phoenix.data.Catalog
import kotlinx.coroutines.delay
import io.github.nolanbetter.phoenix.data.Device
import io.github.nolanbetter.phoenix.engine.EngineState
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import io.github.nolanbetter.phoenix.ui.theme.PhoenixTheme
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION") // rememberModalBottomSheetState: its replacement is still settling
@Composable
fun PhoenixRoot(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    PhoenixTheme(settings.theme) {
        val c = Phoenix.colors
        val context = LocalContext.current
        val activity = context as? ComponentActivity
        LaunchedEffect(c.dark) {
            val style = if (c.dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }

        val chats by vm.chats.collectAsStateWithLifecycle()
        val chatId by vm.chatId.collectAsStateWithLifecycle()
        val live by vm.live.collectAsStateWithLifecycle()
        val engine by vm.engine.collectAsStateWithLifecycle()
        val installed by vm.installed.collectAsStateWithLifecycle()
        val downloads by vm.downloads.collectAsStateWithLifecycle()
        val update by vm.update.collectAsStateWithLifecycle()
        val screen by vm.screen.collectAsStateWithLifecycle()
        val dictation by vm.dictation.collectAsStateWithLifecycle()
        val reading by vm.reading.collectAsStateWithLifecycle()
        val voice by vm.voice.ui.collectAsStateWithLifecycle()
        val ttsReady by vm.g.speaker.isReady.collectAsStateWithLifecycle()
        val tasks by vm.tasks.collectAsStateWithLifecycle()
        val taskMap = remember(tasks) { tasks.associateBy { it.id } }
        // The clock the task list is drawn against, so "overdue" stays right.
        val now by produceState(System.currentTimeMillis()) {
            while (true) {
                delay(30_000)
                value = System.currentTimeMillis()
            }
        }
        // Rechecked whenever Phoenix comes back, since both are changed in Settings.
        val resumed = LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle().value
        val notificationsOn = remember(resumed, screen) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
        val isAssistant = remember(resumed, screen) { AssistantRole.held(context) }
        LaunchedEffect(chatId, chats) {
            // An answer that finished while Phoenix was in the background marked this chat unread.
            chats.firstOrNull { it.id == chatId && it.unread }?.let { vm.g.store.markRead(it.id) }
        }
        var onboarded by remember { mutableStateOf(vm.g.settings.onboarded || installed.isNotEmpty()) }

        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { vm.notice.collect { snackbar.showSnackbar(it) } }

        // Permissions, asked when they're first needed.
        var afterMic by remember { mutableStateOf<(() -> Unit)?>(null) }
        val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) afterMic?.invoke() else vm.say("Phoenix needs the microphone to hear you.")
            afterMic = null
        }
        fun withMic(action: () -> Unit) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
            else {
                afterMic = action
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        fun askNotifications() {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        // Reminders need notifications; ask once there's something to remind about.
        val hasReminders = tasks.any { !it.done && it.due != null }
        LaunchedEffect(hasReminders) { if (hasReminders) askNotifications() }

        val modelsUi = ModelsUi(
            installed = installed,
            downloads = downloads,
            selected = vm.g.chats.currentModel()?.id,
            loaded = (engine as? EngineState.Ready)?.model?.id,
            usedBytes = remember(installed, downloads.keys) { vm.usedBytes() },
            freeBytes = remember(installed, downloads.keys, downloads.values.map { it.status }) { vm.freeBytes() },
            tooBig = remember { Catalog.models.filter { !Device.fits(context, it) }.map { it.id }.toSet() },
        )
        val modelsAct = remember { ModelsActions(
            back = { vm.go(Screen.Chat) },
            download = { m -> askNotifications(); vm.download(m) },
            pause = vm::pause,
            cancel = vm::cancelDownload,
            delete = vm::deleteModel,
            use = vm::useModel,
            remaining = vm::remaining,
        ) }

        Box(Modifier.fillMaxSize().background(c.bg)) {
            if (!onboarded) {
                Onboarding(modelsUi, modelsAct) {
                    vm.finishOnboarding()
                    onboarded = true
                }
            } else {
                val drawer = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                var pickingModel by remember { mutableStateOf(false) }
                val chatActions = remember {
                    ChatActions(
                        menu = { scope.launch { drawer.open() } },
                        newChat = vm::newChat,
                        pickModel = { pickingModel = true },
                        send = vm::send,
                        stop = vm::stop,
                        retry = vm::retry,
                        copy = vm::copy,
                        read = vm::readAloud,
                        mic = { withMic { vm.startDictation() } },
                        micDone = vm::finishDictation,
                        voice = {
                            if (vm.g.chats.currentModel() == null) {
                                vm.say("Download a model first.")
                                vm.go(Screen.Models)
                            } else {
                                withMic { vm.startVoice() }
                            }
                        },
                        openModels = { vm.go(Screen.Models) },
                        typing = vm::preload,
                        dictated = vm.dictated,
                        toggleTask = vm::toggleTask,
                        openTasks = { vm.go(Screen.Tasks) },
                    )
                }
                val tasksAct = remember {
                    TasksActions(
                        back = { vm.go(Screen.Chat) },
                        add = { text -> if (vm.addTask(text)?.due != null) askNotifications() },
                        save = { t -> vm.saveTask(t); if (t.due != null) askNotifications() },
                        toggle = vm::toggleTask,
                        delete = vm::deleteTask,
                        restore = vm::restoreTask,
                        clearDone = vm::clearDone,
                        allowNotifications = {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        },
                        mic = { withMic { vm.startDictation() } },
                        micDone = vm::finishDictation,
                        dictated = vm.dictated,
                    )
                }
                BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
                BackHandler(enabled = !drawer.isOpen && screen != Screen.Chat) { vm.go(Screen.Chat) }

                ModalNavigationDrawer(
                    drawerState = drawer,
                    gesturesEnabled = screen == Screen.Chat,
                    scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f),
                    drawerContent = {
                        ChatDrawer(
                            chats = chats,
                            current = chatId,
                            answering = live?.chatId,
                            act = DrawerActions(
                                open = { vm.openChat(it); scope.launch { drawer.close() } },
                                newChat = { vm.newChat(); scope.launch { drawer.close() } },
                                delete = vm::deleteChat,
                                rename = vm::renameChat,
                                models = { vm.go(Screen.Models); scope.launch { drawer.close() } },
                                settings = { vm.go(Screen.Settings); scope.launch { drawer.close() } },
                                tasks = { vm.go(Screen.Tasks); scope.launch { drawer.close() } },
                            ),
                            openTasks = tasks.count { !it.done },
                        )
                    },
                ) {
                    AnimatedContent(
                        screen,
                        transitionSpec = {
                            if (targetState == Screen.Chat) {
                                (slideInHorizontally(tween(260)) { -it / 5 } + fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(260)) { it / 4 } + fadeOut(tween(180)))
                            } else {
                                (slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(260)) { -it / 5 } + fadeOut(tween(180)))
                            }
                        },
                        label = "screen",
                    ) { s ->
                        when (s) {
                            Screen.Chat -> {
                                val model = vm.g.chats.currentModel()
                                ChatScreen(
                                    ChatUi(
                                        chat = chats.firstOrNull { it.id == chatId },
                                        live = live,
                                        modelName = model?.name,
                                        hasModel = model != null,
                                        download = downloads.values.firstOrNull(),
                                        dictation = dictation,
                                        reading = reading,
                                        loadingNote = model?.let { "Starting ${it.name}…" },
                                        tasks = taskMap,
                                        now = now,
                                    ),
                                    chatActions,
                                )
                            }
                            Screen.Tasks -> TasksScreen(
                                TasksUi(tasks = tasks, now = now, notificationsOn = notificationsOn, dictation = dictation),
                                tasksAct,
                            )
                            Screen.Models -> ModelsScreen(modelsUi, modelsAct)
                            Screen.Settings -> SettingsScreen(
                                SettingsUi(
                                    settings = settings,
                                    voices = remember(screen, ttsReady) { vm.voices() },
                                    update = update,
                                    version = vm.g.updater.currentVersion,
                                    canInstall = remember(screen, update) { vm.g.updater.canInstall() },
                                    gpuDefault = Device.gpuByDefault(),
                                    onGpu = (engine as? EngineState.Ready)?.onGpu,
                                    installError = vm.g.updater.lastInstallError,
                                    isAssistant = isAssistant,
                                ),
                                SettingsActions(
                                    back = { vm.go(Screen.Chat) },
                                    change = vm::updateSettings,
                                    tryVoice = vm::tryVoice,
                                    checkUpdates = vm::checkForUpdates,
                                    installUpdate = {
                                        if (vm.g.updater.canInstall()) vm.installUpdate()
                                        else context.startActivity(vm.g.updater.allowInstallsIntent())
                                    },
                                    allowInstalls = { context.startActivity(vm.g.updater.allowInstallsIntent()) },
                                    setAssistant = { context.startActivity(AssistantRole.settingsIntent(context)) },
                                ),
                            )
                        }
                    }
                }

                if (pickingModel) {
                    ModalBottomSheet(
                        onDismissRequest = { pickingModel = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = c.panel,
                    ) {
                        ModelSheet(
                            installed = installed,
                            selected = vm.g.chats.currentModel()?.id,
                            onUse = { vm.useModel(it); pickingModel = false },
                            onManage = { pickingModel = false; vm.go(Screen.Models) },
                        )
                    }
                }

            }

            AnimatedVisibility(
                voice.phase != VoicePhase.Off,
                enter = fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.94f),
                exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.97f),
            ) {
                VoiceScreen(
                    ui = voice,
                    modelName = vm.g.chats.currentModel()?.name,
                    beats = remember { vm.g.speaker.beat.drop(1) },
                    onTap = vm.voice::tap,
                    onMute = vm.voice::toggleMute,
                    onEnd = vm.voice::end,
                )
            }

            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 76.dp),
            ) { data ->
                Snackbar(data, containerColor = c.raise2, contentColor = c.text, shape = RoundedCornerShape(16.dp))
            }
        }
    }
}

@Composable
private fun ModelSheet(installed: Set<String>, selected: String?, onUse: (io.github.nolanbetter.phoenix.data.PhoneModel) -> Unit, onManage: () -> Unit) {
    val c = Phoenix.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("Model", style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
        for (m in Catalog.models) {
            val has = m.id in installed
            MenuRow(
                icon = null,
                title = m.name,
                subtitle = if (has) m.blurb else "Not downloaded",
                onClick = if (has) ({ onUse(m) }) else onManage,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (m.id == selected) c.raise2 else c.panel),
            ) {
                if (m.id == selected) Icon(PhoenixIcons.Check, null, tint = c.ember)
                else if (!has) Icon(PhoenixIcons.Download, null, tint = c.faint)
            }
            Spacer(Modifier.height(6.dp))
        }
        MenuRow(PhoenixIcons.Memory, "Manage models", onClick = onManage, modifier = Modifier.fillMaxWidth())
    }
}
