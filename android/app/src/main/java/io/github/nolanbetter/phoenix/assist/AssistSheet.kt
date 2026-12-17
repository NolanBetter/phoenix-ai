package io.github.nolanbetter.phoenix.assist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.ui.MadeTasks
import io.github.nolanbetter.phoenix.ui.MarkdownText
import io.github.nolanbetter.phoenix.ui.PhoenixIcons
import io.github.nolanbetter.phoenix.ui.PhoenixMark
import io.github.nolanbetter.phoenix.ui.SoftIconButton
import io.github.nolanbetter.phoenix.ui.ThinkingDots
import io.github.nolanbetter.phoenix.ui.EmberCursor
import io.github.nolanbetter.phoenix.ui.theme.Phoenix

class AssistActions(
    val close: () -> Unit = {},
    val listen: () -> Unit = {},
    val doneListening: () -> Unit = {},
    val cancelListening: () -> Unit = {},
    val ask: (String) -> Unit = {},
    val stop: () -> Unit = {},
    val toggleTask: (String, Boolean) -> Unit = { _, _ -> },
    val removeTask: (String) -> Unit = {},
    val toggleSpeaking: () -> Unit = {},
    /** Continues in the Phoenix app (as a chat, if something was asked). */
    val openApp: () -> Unit = {},
    val openTasks: () -> Unit = {},
)

private val starters = listOf(
    "Remind me to ",
    "What do I have to do today?",
    "Add a task: ",
)

/**
 * The sheet that rises over whatever app you're in when you hold the
 * power button. It listens right away; you can also type.
 */
@Composable
fun AssistSheet(ui: AssistUi, now: Long, act: AssistActions) {
    val c = Phoenix.colors
    val still = LocalInspectionMode.current
    val shown = remember { MutableTransitionState(still) }
    LaunchedEffect(Unit) { shown.targetState = true }
    val scrim by animateFloatAsState(if (shown.targetState) 0.42f else 0f, tween(if (still) 0 else 260), label = "scrim")
    val field = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // A starter like "Remind me to" goes in the box for you to finish; a question is just asked.
    val starter: (String) -> Unit = { s ->
        if (s.endsWith(" ")) {
            act.cancelListening()
            field.setTextAndPlaceCursorAtEnd(s)
            runCatching { focus.requestFocus() }
            keyboard?.show()
        } else {
            act.ask(s)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrim))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = act.close),
        )
        AnimatedVisibility(
            shown,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(c.panel)
                    // Taps on the sheet shouldn't reach the scrim behind it.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(36.dp, 4.dp).clip(CircleShape).background(c.line))
                Header(ui, act)
                Body(ui, now, act, starter)
                Composer(ui, act, field, focus)
            }
        }
    }
}

@Composable
private fun Header(ui: AssistUi, act: AssistActions) {
    val c = Phoenix.colors
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        PhoenixMark(20.dp, glow = ui.answer.busy || ui.listening != null)
        Text("Phoenix", style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.weight(1f))
        SoftIconButton(
            if (ui.speaks) PhoenixIcons.VolumeUp else PhoenixIcons.VolumeOff,
            if (ui.speaks) "Don't speak answers" else "Speak answers",
            act.toggleSpeaking,
            tint = if (ui.speaks) c.muted else c.faint,
            size = 40.dp, iconSize = 20.dp,
        )
        SoftIconButton(PhoenixIcons.TaskAlt, "Open tasks", act.openTasks, size = 40.dp, iconSize = 20.dp)
        SoftIconButton(PhoenixIcons.OpenInNew, "Continue in Phoenix", act.openApp, size = 40.dp, iconSize = 20.dp)
    }
}

@Composable
private fun Body(ui: AssistUi, now: Long, act: AssistActions, onStarter: (String) -> Unit) {
    val c = Phoenix.colors
    val q = ui.answer
    val asked = q.asked.isNotEmpty() || ui.made.isNotEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 440.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        when {
            ui.listening != null -> Listening(ui.listening.partial, ui.listening.level)
            !asked -> {
                Text(
                    if (ui.hasModel) "Ask anything, or tell me what to remember."
                    else "Tell me what to remember. Download a model in Phoenix to ask questions too.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in starters) {
                        Text(
                            s.trim().removeSuffix(":"),
                            style = MaterialTheme.typography.labelLarge,
                            color = c.text,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.raise)
                                .border(1.dp, c.line, RoundedCornerShape(18.dp))
                                .clickable { onStarter(s) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (ui.listening == null && asked) {
            if (q.asked.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.CenterEnd) {
                    Text(
                        q.asked,
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.text,
                        modifier = Modifier
                            .widthIn(max = 300.dp)
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                            .background(c.raise2)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                q.busy && q.text.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                    ThinkingDots()
                    if (q.phase == "loading") {
                        Spacer(Modifier.width(12.dp))
                        Text("Starting ${ui.modelName ?: "the model"}…", style = MaterialTheme.typography.bodyMedium, color = c.faint)
                    }
                }
                q.text.isNotEmpty() -> {
                    MarkdownText(q.text)
                    if (q.busy) {
                        Spacer(Modifier.height(6.dp))
                        EmberCursor()
                    }
                }
            }
            q.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.danger, modifier = Modifier.padding(top = 6.dp)) }
            AnimatedVisibility(ui.made.isNotEmpty(), enter = fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.96f)) {
                Column {
                    MadeTasks(ui.made, now, onToggle = act.toggleTask, onOpen = act.openTasks)
                    if (!q.busy) {
                        Text(
                            if (ui.made.size == 1) "Undo" else "Undo all",
                            style = MaterialTheme.typography.labelLarge,
                            color = c.muted,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { ui.made.forEach { act.removeTask(it.id) } }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
        ui.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(10.dp))
    }
}

/** A glowing ember that swells with your voice, and what it heard so far. */
@Composable
private fun Listening(partial: String, level: Float) {
    val c = Phoenix.colors
    val swell by animateFloatAsState(level, spring(stiffness = Spring.StiffnessMedium), label = "swell")
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(56.dp).drawBehind {
                val r = size.minDimension / 2
                drawCircle(Brush.radialGradient(listOf(c.ember.copy(alpha = 0.35f), Color.Transparent)), radius = r * (0.8f + 0.5f * swell))
                drawCircle(
                    Brush.linearGradient(listOf(c.gold, c.orange, c.flame), start = Offset(0f, 0f), end = Offset(size.width, size.height)),
                    radius = r * (0.42f + 0.12f * swell),
                )
            },
        )
        Spacer(Modifier.width(14.dp))
        Text(
            partial.ifEmpty { "Listening…" },
            style = MaterialTheme.typography.headlineSmall.copy(fontStyle = if (partial.isEmpty()) FontStyle.Italic else FontStyle.Normal),
            color = if (partial.isEmpty()) c.muted else c.text,
            modifier = Modifier.weight(1f),
        )
    }
}

private enum class Mode { Send, Stop, Listen, Done }

@Composable
private fun Composer(ui: AssistUi, act: AssistActions, field: TextFieldState, focus: FocusRequester) {
    val c = Phoenix.colors
    val text = field.text.toString()
    val mode = when {
        ui.listening != null -> Mode.Done
        ui.answer.busy -> Mode.Stop
        text.isNotBlank() -> Mode.Send
        else -> Mode.Listen
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 2.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(c.raise)
            .border(1.dp, c.line, RoundedCornerShape(28.dp))
            .padding(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(Modifier.weight(1f).heightIn(min = 44.dp).padding(start = 12.dp, end = 6.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                state = field,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                cursorBrush = SolidColor(c.ember),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                onKeyboardAction = { if (text.isNotBlank()) { act.ask(text); field.clearText() } },
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).focusRequester(focus)
                    .onFocusChanged { if (it.isFocused) act.cancelListening() },
                decorator = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(
                                if (ui.hasModel) "Ask Phoenix or add a task" else "Add a task",
                                style = MaterialTheme.typography.bodyLarge,
                                color = c.faint,
                                maxLines = 1,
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
            label = "assist-send",
        ) { m ->
            when (m) {
                Mode.Send -> SoftIconButton(PhoenixIcons.ArrowUpward, "Send", { act.ask(text); field.clearText() }, tint = c.onFlame, background = c.flame, size = 44.dp)
                Mode.Stop -> SoftIconButton(PhoenixIcons.Stop, "Stop", act.stop, tint = c.text, background = c.raise2, size = 44.dp)
                Mode.Done -> SoftIconButton(PhoenixIcons.Check, "Done speaking", act.doneListening, tint = c.onFlame, background = c.flame, size = 44.dp)
                Mode.Listen -> SoftIconButton(PhoenixIcons.Mic, "Speak", act.listen, tint = c.onFlame, background = c.flame, size = 44.dp)
            }
        }
    }
}
