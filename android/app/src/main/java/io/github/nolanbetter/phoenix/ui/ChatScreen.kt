package io.github.nolanbetter.phoenix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.chat.LiveAnswer
import io.github.nolanbetter.phoenix.data.Chat
import io.github.nolanbetter.phoenix.data.ChatMessage
import io.github.nolanbetter.phoenix.data.DownloadState
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** Everything the chat screen shows. */
data class ChatUi(
    val chat: Chat? = null,
    val live: LiveAnswer? = null,
    val modelName: String? = null,
    val hasModel: Boolean = true,
    val download: DownloadState? = null,
    val dictation: Dictation? = null,
    val reading: String? = null,
    val loadingNote: String? = null,
    /** Tasks by id, for the ones Phoenix made in its answers. */
    val tasks: Map<String, Task> = emptyMap(),
    val now: Long = System.currentTimeMillis(),
)

/** What the chat screen can do. */
class ChatActions(
    val menu: () -> Unit = {},
    val newChat: () -> Unit = {},
    val pickModel: () -> Unit = {},
    val send: (String) -> Boolean = { true },
    val stop: () -> Unit = {},
    val retry: () -> Unit = {},
    val copy: (String) -> Unit = {},
    val read: (id: String, text: String) -> Unit = { _, _ -> },
    val mic: () -> Unit = {},
    val micDone: () -> Unit = {},
    val voice: () -> Unit = {},
    val openModels: () -> Unit = {},
    val typing: () -> Unit = {},
    val dictated: Flow<String> = emptyFlow(),
    val toggleTask: (String, Boolean) -> Unit = { _, _ -> },
    val openTasks: () -> Unit = {},
)

private val suggestions = listOf(
    "Explain how rockets get to space",
    "Write a short story about a dragon",
    "Help me study for a science test",
    "Remind me to charge my phone tonight at 9",
)

@Composable
fun ChatScreen(ui: ChatUi, act: ChatActions) {
    val c = Phoenix.colors
    val messages = ui.chat?.messages.orEmpty()
    val live = ui.live?.takeIf { it.chatId == ui.chat?.id }
    val busy = ui.live != null
    var draftSeed by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        TopBar(ui, act)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && live == null) {
                EmptyChat(ui, onSuggestion = { draftSeed = it }, openModels = act.openModels)
            } else {
                Messages(messages, live, ui, act)
            }
        }
        Composer(
            busy = busy,
            dictation = ui.dictation,
            enabled = ui.hasModel,
            seed = draftSeed,
            onSeedUsed = { draftSeed = null },
            act = act,
        )
    }
}

@Composable
private fun TopBar(ui: ChatUi, act: ChatActions) {
    val c = Phoenix.colors
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoftIconButton(PhoenixIcons.Menu, "Chats", act.menu, tint = c.text, size = 44.dp)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClickLabel = "Choose a model", onClick = act.pickModel)
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                ui.modelName ?: "No model yet",
                style = MaterialTheme.typography.titleMedium,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(PhoenixIcons.KeyboardArrowDown, null, Modifier.size(20.dp), tint = c.faint)
        }
        Spacer(Modifier.weight(1f))
        SoftIconButton(PhoenixIcons.EditNote, "New chat", act.newChat, tint = c.text, size = 44.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChat(ui: ChatUi, onSuggestion: (String) -> Unit, openModels: () -> Unit) {
    val c = Phoenix.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PhoenixMark(60.dp)
        Spacer(Modifier.height(8.dp))
        Text("What's on your mind?", style = MaterialTheme.typography.headlineMedium, color = c.text)
        Spacer(Modifier.height(6.dp))
        if (!ui.hasModel) {
            val d = ui.download
            Text(
                if (d != null) "Your model is downloading (${(d.fraction * 100).toInt()}%). You can chat when it's done."
                else "Download a model to start. It runs right here on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton(if (d != null) "See download" else "Choose a model", openModels)
        } else {
            Text(
                "Private, offline, on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.faint,
            )
            Spacer(Modifier.height(28.dp))
            // The suggestions arrive one after another, once.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val still = LocalInspectionMode.current
                suggestions.forEachIndexed { i, s ->
                    val appear = remember { Animatable(if (still) 1f else 0f) }
                    LaunchedEffect(Unit) {
                        delay(120L + i * 70L)
                        appear.animateTo(1f, tween(380))
                    }
                    Text(
                        s,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text,
                        modifier = Modifier
                            .graphicsLayer { alpha = appear.value; translationY = (1 - appear.value) * 14.dp.toPx() }
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.raise)
                            .border(1.dp, c.line, RoundedCornerShape(16.dp))
                            .clickable { onSuggestion(s) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Messages(messages: List<ChatMessage>, live: LiveAnswer?, ui: ChatUi, act: ChatActions) {
    val c = Phoenix.colors
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val lastAssistant = messages.lastOrNull()?.takeIf { !it.isUser }?.id
    // Newest at the bottom: the list is drawn upside down, so new text stays in view.
    val reversed = remember(messages) { messages.asReversed() }
    val atBottom by remember { derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 40 } }
    LaunchedEffect(messages.size) {
        if (messages.lastOrNull()?.isUser == true) state.animateScrollToItem(0)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (live != null) {
                item(key = "live") {
                    LiveMessage(live, ui.loadingNote, Modifier.animateItem())
                }
            }
            items(reversed, key = { it.id }) { m ->
                if (m.isUser) {
                    UserMessage(m, Modifier.animateItem(fadeInSpec = tween(220), placementSpec = spring(stiffness = 500f)))
                } else {
                    AssistantMessage(
                        m,
                        isLast = m.id == lastAssistant && live == null,
                        reading = ui.reading == m.id,
                        tasks = m.tasks.mapNotNull { ui.tasks[it] },
                        now = ui.now,
                        act = act,
                        modifier = Modifier.animateItem(fadeInSpec = tween(220)),
                    )
                }
            }
        }
        AnimatedVisibility(
            !atBottom,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
        ) {
            SoftIconButton(
                PhoenixIcons.KeyboardArrowDown, "Scroll to the newest message",
                onClick = { scope.launch { state.animateScrollToItem(0) } },
                tint = c.text,
                background = c.raise2,
                size = 38.dp,
            )
        }
    }
}

@Composable
private fun UserMessage(m: ChatMessage, modifier: Modifier = Modifier) {
    val c = Phoenix.colors
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(
            m.text,
            style = MaterialTheme.typography.bodyLarge,
            color = c.text,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                .background(c.raise2)
                .padding(horizontal = 16.dp, vertical = 11.dp),
        )
    }
}

@Composable
private fun AssistantMessage(
    m: ChatMessage,
    isLast: Boolean,
    reading: Boolean,
    tasks: List<Task>,
    now: Long,
    act: ChatActions,
    modifier: Modifier = Modifier,
) {
    val c = Phoenix.colors
    Column(modifier.fillMaxWidth()) {
        if (m.text.isNotBlank()) MarkdownText(m.text, onCopy = act.copy)
        MadeTasks(tasks, now, onToggle = act.toggleTask, onOpen = act.openTasks)
        if (m.error != null) {
            Row(
                Modifier
                    .padding(top = if (m.text.isBlank()) 0.dp else 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.danger.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(PhoenixIcons.ErrorOutline, null, Modifier.size(18.dp).padding(top = 1.dp), tint = c.danger)
                Spacer(Modifier.width(8.dp))
                Text(m.error, style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
        }
        if (m.stopped) {
            Text("Stopped", style = MaterialTheme.typography.labelMedium, color = c.faint, modifier = Modifier.padding(top = 6.dp))
        }
        Row(Modifier.padding(top = 4.dp).offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically) {
            if (m.text.isNotBlank()) {
                SoftIconButton(PhoenixIcons.ContentCopy, "Copy", { act.copy(m.text) }, tint = c.faint, size = 36.dp, iconSize = 18.dp)
                SoftIconButton(
                    if (reading) PhoenixIcons.Stop else PhoenixIcons.VolumeUp,
                    if (reading) "Stop reading" else "Read aloud",
                    { act.read(m.id, m.text) },
                    tint = if (reading) c.ember else c.faint, size = 36.dp, iconSize = 19.dp,
                )
            }
            if (isLast) SoftIconButton(PhoenixIcons.Refresh, "Write another answer", act.retry, tint = c.faint, size = 36.dp, iconSize = 19.dp)
        }
    }
}

@Composable
private fun LiveMessage(live: LiveAnswer, loadingNote: String?, modifier: Modifier = Modifier) {
    val c = Phoenix.colors
    Column(modifier.fillMaxWidth()) {
        when {
            live.text.isNotEmpty() -> {
                MarkdownText(live.text)
                Spacer(Modifier.height(6.dp))
                EmberCursor()
            }
            live.phase == "loading" -> Row(verticalAlignment = Alignment.CenterVertically) {
                ThinkingDots()
                Spacer(Modifier.width(12.dp))
                Text(loadingNote ?: "Starting the model…", style = MaterialTheme.typography.bodyMedium, color = c.faint)
            }
            else -> ThinkingDots()
        }
    }
}

private enum class SendMode { Send, Stop, Talk }

@Composable
private fun Composer(
    busy: Boolean,
    dictation: Dictation?,
    enabled: Boolean,
    seed: String?,
    onSeedUsed: () -> Unit,
    act: ChatActions,
) {
    val c = Phoenix.colors
    val haptic = LocalHapticFeedback.current
    val field = rememberTextFieldState()
    LaunchedEffect(seed) {
        if (seed != null) {
            field.setTextAndPlaceCursorAtEnd(seed)
            onSeedUsed()
        }
    }
    LaunchedEffect(act.dictated) {
        act.dictated.collect { heard ->
            val now = field.text.toString()
            field.setTextAndPlaceCursorAtEnd(if (now.isBlank()) heard else now.trimEnd() + " " + heard)
        }
    }
    val text = field.text.toString()
    val hasText = text.isNotEmpty()
    LaunchedEffect(hasText) { if (hasText) act.typing() }
    val mode = when {
        busy -> SendMode.Stop
        text.isNotBlank() -> SendMode.Send
        else -> SendMode.Talk
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp, top = 4.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(c.raise)
            .border(1.dp, c.line, RoundedCornerShape(28.dp))
            .padding(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        MicButton(dictation, enabled, onStart = act.mic, onDone = act.micDone)
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 44.dp)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                state = field,
                enabled = enabled,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                cursorBrush = SolidColor(c.ember),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                decorator = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            val hint = when {
                                dictation != null -> dictation.partial.ifEmpty { "Listening…" }
                                !enabled -> "Download a model to start"
                                else -> "Message Phoenix"
                            }
                            Text(
                                hint,
                                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = if (dictation != null) FontStyle.Italic else FontStyle.Normal),
                                color = if (dictation != null) c.muted else c.faint,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
        }
        AnimatedContent(
            mode,
            transitionSpec = { (fadeIn(tween(160)) + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut(tween(120)) + scaleOut(targetScale = 0.6f)) },
            label = "send",
        ) { m ->
            when (m) {
                SendMode.Send -> SoftIconButton(
                    PhoenixIcons.ArrowUpward, "Send",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (act.send(text)) field.clearText()
                    },
                    tint = c.onFlame, background = c.flame, size = 44.dp,
                )
                SendMode.Stop -> SoftIconButton(PhoenixIcons.Stop, "Stop", act.stop, tint = c.text, background = c.raise2, size = 44.dp)
                SendMode.Talk -> SoftIconButton(
                    PhoenixIcons.GraphicEq, "Talk with Phoenix",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        act.voice()
                    },
                    tint = c.onFlame, background = if (enabled) c.flame else c.raise2, size = 44.dp, enabled = enabled,
                )
            }
        }
    }
}

@Composable
fun MicButton(dictation: Dictation?, enabled: Boolean, onStart: () -> Unit, onDone: () -> Unit) {
    val c = Phoenix.colors
    val listening = dictation != null
    val level = dictation?.level ?: 0f
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        if (listening) {
            // A ring that swells with your voice.
            Box(
                Modifier
                    .size(44.dp)
                    .scale(1f + level * 0.35f)
                    .drawBehind { drawCircle(c.ember.copy(alpha = 0.22f)) },
            )
        }
        SoftIconButton(
            if (listening) PhoenixIcons.Check else PhoenixIcons.Mic,
            if (listening) "Done speaking" else "Speak instead of typing",
            onClick = { if (listening) onDone() else onStart() },
            tint = if (listening) c.ember else c.muted,
            size = 44.dp,
            enabled = enabled || listening,
        )
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Phoenix.colors
    Box(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (enabled) c.flame else c.raise2)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = if (enabled) c.onFlame else c.faint)
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Phoenix.colors.text) {
    val c = Phoenix.colors
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, c.line, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}
