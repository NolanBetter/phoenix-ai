package io.github.nolanbetter.phoenix.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.nolanbetter.phoenix.tasks.Due
import io.github.nolanbetter.phoenix.tasks.QuickParse
import io.github.nolanbetter.phoenix.tasks.Task
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

data class TasksUi(
    val tasks: List<Task> = emptyList(),
    /** The time "now" is drawn against (fixed in screenshots). */
    val now: Long = System.currentTimeMillis(),
    /** False when Android blocks Phoenix's notifications, so reminders can't show. */
    val notificationsOn: Boolean = true,
    val dictation: Dictation? = null,
)

class TasksActions(
    val back: () -> Unit = {},
    /** Adds a task as typed, reading a due date out of it. */
    val add: (String) -> Unit = {},
    /** Adds or changes a task from the editor. */
    val save: (Task) -> Unit = {},
    val toggle: (id: String, done: Boolean) -> Unit = { _, _ -> },
    val delete: (String) -> Unit = {},
    val restore: (Task) -> Unit = {},
    val clearDone: () -> Unit = {},
    val allowNotifications: () -> Unit = {},
    val mic: () -> Unit = {},
    val micDone: () -> Unit = {},
    val dictated: Flow<String> = emptyFlow(),
)

/** Where an unfinished task goes on the list. */
enum class TaskGroup(val title: String) { Overdue("Overdue"), Today("Today"), Tomorrow("Tomorrow"), Later("Coming up"), Someday("No date") }

object TaskSort {
    fun group(t: Task, now: Long, zone: ZoneId = ZoneId.systemDefault()): TaskGroup {
        val due = t.due ?: return TaskGroup.Someday
        if (Due.overdue(t, now)) return TaskGroup.Overdue
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
        return when (ChronoUnit.DAYS.between(today, day)) {
            0L -> TaskGroup.Today
            1L -> TaskGroup.Tomorrow
            else -> TaskGroup.Later
        }
    }

    /** Unfinished tasks in groups, soonest first; tasks without a date, newest first. */
    fun open(tasks: List<Task>, now: Long): List<Pair<TaskGroup, List<Task>>> =
        tasks.filter { !it.done }
            .groupBy { group(it, now) }
            .toSortedMap()
            .map { (g, list) ->
                g to if (g == TaskGroup.Someday) list.sortedByDescending { it.created } else list.sortedWith(compareBy({ it.due }, { it.created }))
            }

    /** Finished tasks, most recently checked first. */
    fun done(tasks: List<Task>): List<Task> = tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(ui: TasksUi, act: TasksActions, startWithDoneOpen: Boolean = false) {
    val c = Phoenix.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<Task?>(null) }
    var isNew by remember { mutableStateOf(false) }
    var showDone by rememberSaveable { mutableStateOf(startWithDoneOpen) }
    var clearing by remember { mutableStateOf(false) }
    val groups = remember(ui.tasks, ui.now) { TaskSort.open(ui.tasks, ui.now) }
    val done = remember(ui.tasks) { TaskSort.done(ui.tasks) }
    val needsAlerts = !ui.notificationsOn && ui.tasks.any { !it.done && it.due != null }

    fun checked(t: Task) {
        act.toggle(t.id, true)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar("Done: ${t.title}", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) act.toggle(t.id, false)
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            ScreenHeader("Tasks", act.back)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            ) {
                if (needsAlerts) {
                    item(key = "alerts") {
                        AlertsCard(act.allowNotifications, Modifier.animateItem())
                    }
                }
                if (groups.isEmpty()) {
                    item(key = "empty") { EmptyTasks(anyDone = done.isNotEmpty(), modifier = Modifier.animateItem()) }
                }
                for ((group, list) in groups) {
                    item(key = "h-${group.name}") {
                        GroupTitle(group.title, if (group == TaskGroup.Overdue) c.danger else c.muted, Modifier.animateItem())
                    }
                    items(list, key = { it.id }) { t ->
                        TaskRow(
                            t, ui.now,
                            onCheck = { now -> if (now) checked(t) else act.toggle(t.id, false) },
                            onOpen = { isNew = false; editing = t },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                if (done.isNotEmpty()) {
                    item(key = "done-header") {
                        DoneHeader(done.size, showDone, onClick = { showDone = !showDone }, modifier = Modifier.animateItem())
                    }
                    if (showDone) {
                        items(done, key = { it.id }) { t ->
                            TaskRow(
                                t, ui.now,
                                onCheck = { now -> act.toggle(t.id, now) },
                                onOpen = { isNew = false; editing = t },
                                modifier = Modifier.animateItem(),
                            )
                        }
                        item(key = "clear") {
                            Box(Modifier.fillMaxWidth().padding(top = 6.dp).animateItem(), contentAlignment = Alignment.CenterStart) {
                                TextButton({ clearing = true }) { Text("Clear done tasks", color = c.muted) }
                            }
                        }
                    }
                }
            }
            TaskComposer(
                dictation = ui.dictation,
                now = ui.now,
                act = act,
                onDetails = { typed ->
                    val p = QuickParse.parse(typed, ZonedDateTime.ofInstant(Instant.ofEpochMilli(ui.now), ZoneId.systemDefault()))
                    isNew = true
                    editing = Task(title = if (typed.isBlank()) "" else p.title, due = p.due, allDay = p.allDay)
                },
            )
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 84.dp)) { data ->
            Snackbar(data, containerColor = c.raise2, contentColor = c.text, actionColor = c.ember, shape = RoundedCornerShape(16.dp))
        }
    }

    editing?.let { t ->
        TaskEditor(
            task = t,
            isNew = isNew,
            now = ui.now,
            onSave = { act.save(it); editing = null },
            onDelete = {
                editing = null
                act.delete(t.id)
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val r = snackbar.showSnackbar("Deleted: ${t.title}", actionLabel = "Undo", duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) act.restore(t)
                }
            },
            onClose = { editing = null },
        )
    }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear done tasks?") },
            text = { Text("This removes the ${done.size} finished ${if (done.size == 1) "task" else "tasks"} for good.") },
            confirmButton = { TextButton({ act.clearDone(); clearing = false; showDone = false }) { Text("Clear", color = c.danger) } },
            dismissButton = { TextButton({ clearing = false }) { Text("Cancel") } },
            containerColor = c.raise,
        )
    }
}

@Composable
private fun GroupTitle(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = color,
        modifier = modifier.padding(start = 10.dp, top = 18.dp, bottom = 4.dp),
    )
}

@Composable
private fun DoneHeader(count: Int, open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Phoenix.colors
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(240), label = "chevron")
    Row(
        modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = if (open) "Hide done tasks" else "Show done tasks", onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PhoenixIcons.TaskAlt, null, Modifier.size(20.dp), tint = c.muted)
        Spacer(Modifier.width(10.dp))
        Text("Done", style = MaterialTheme.typography.titleSmall, color = c.muted)
        Spacer(Modifier.width(8.dp))
        Text("$count", style = MaterialTheme.typography.labelMedium, color = c.faint)
        Spacer(Modifier.weight(1f))
        Icon(PhoenixIcons.KeyboardArrowDown, null, Modifier.size(22.dp).rotate(turn), tint = c.faint)
    }
}

/**
 * One task. Checking it plays the check for a moment before the task
 * moves to Done, so you see what happened.
 */
@Composable
fun TaskRow(
    t: Task,
    now: Long,
    onCheck: (Boolean) -> Unit,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val c = Phoenix.colors
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    // Shown as checked right away; the list catches up after the animation.
    var shown by remember(t.id, t.done) { mutableStateOf(t.done) }
    val overdue = Due.overdue(t, now)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(if (onOpen != null) Modifier.clickable(onClickLabel = "Edit task", onClick = onOpen) else Modifier)
            .padding(start = 4.dp, end = 10.dp, top = if (compact) 4.dp else 6.dp, bottom = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TaskCheck(
            done = shown,
            onToggle = {
                val to = !shown
                shown = to
                if (to) {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    // Not cancelled if the row leaves the screen meanwhile, so the check always counts.
                    scope.launch(NonCancellable) { delay(520); onCheck(true) }
                } else {
                    onCheck(false)
                }
            },
            ring = if (overdue) c.danger else c.muted,
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(
                t.title,
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (shown) TextDecoration.LineThrough else null),
                color = if (shown) c.faint else c.text,
                maxLines = if (compact) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            val dueText = t.due?.let { Due.label(it, t.allDay, now) }
            val doneText = if (t.done) t.doneAt?.let { "Done " + Due.label(it, false, now).replaceFirstChar { ch -> ch.lowercase() } } else null
            if (dueText != null || doneText != null || t.byAi || (t.notes.isNotBlank() && !compact)) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        doneText != null -> Text(doneText, style = MaterialTheme.typography.labelMedium, color = c.faint)
                        dueText != null -> {
                            val tint = when {
                                overdue -> c.danger
                                TaskSort.group(t, now) == TaskGroup.Today -> c.ember
                                else -> c.muted
                            }
                            Icon(PhoenixIcons.Alarm, null, Modifier.size(14.dp), tint = tint)
                            Spacer(Modifier.width(4.dp))
                            Text(dueText, style = MaterialTheme.typography.labelMedium, color = tint)
                        }
                    }
                    if (t.byAi && !compact) {
                        if (dueText != null || doneText != null) Spacer(Modifier.width(12.dp))
                        Icon(PhoenixIcons.AutoAwesome, null, Modifier.size(13.dp), tint = c.faint)
                        Spacer(Modifier.width(4.dp))
                        Text("From Phoenix", style = MaterialTheme.typography.labelMedium, color = c.faint)
                    }
                }
            }
            if (t.notes.isNotBlank() && !compact) {
                Text(t.notes, style = MaterialTheme.typography.bodyMedium, color = c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * The round check box. When checked it fills with the ember gradient,
 * the tick draws itself and a few sparks fly off.
 */
@Composable
fun TaskCheck(done: Boolean, onToggle: () -> Unit, ring: androidx.compose.ui.graphics.Color = Phoenix.colors.muted, size: Dp = 44.dp) {
    val c = Phoenix.colors
    val still = LocalInspectionMode.current
    val fill by animateFloatAsState(
        if (done) 1f else 0f,
        if (still) tween(0) else spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
        label = "fill",
    )
    val tick by animateFloatAsState(if (done) 1f else 0f, tween(if (still) 0 else 260, delayMillis = if (done && !still) 90 else 0, easing = FastOutSlowInEasing), label = "tick")
    val burst = remember { Animatable(1f) }
    var wasDone by remember { mutableStateOf(done) }
    LaunchedEffect(done) {
        if (done && !wasDone && !still) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        }
        wasDone = done
    }
    val tickPath = remember { Path() }
    val partial = remember { Path() }
    val measure = remember { PathMeasure() }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClickLabel = if (done) "Mark as not done" else "Mark as done", onClick = onToggle)
            .drawBehind {
                val r = 11.dp.toPx()
                val center = Offset(this.size.width / 2, this.size.height / 2)
                // Sparks.
                val b = burst.value
                if (b < 1f) {
                    drawCircle(c.ember.copy(alpha = 0.35f * (1f - b)), radius = r * (1f + 0.9f * b), center = center, style = Stroke(1.5.dp.toPx()))
                    for (i in 0 until 6) {
                        val a = Math.toRadians(i * 60.0 - 90.0)
                        val dist = r * (1.15f + 0.75f * b)
                        val p = Offset(center.x + (cos(a) * dist).toFloat(), center.y + (sin(a) * dist).toFloat())
                        drawCircle(if (i % 2 == 0) c.gold else c.ember, radius = 1.8.dp.toPx() * (1f - b), center = p, alpha = 1f - b)
                    }
                }
                // Ring, fading out as the fill comes in.
                drawCircle(ring.copy(alpha = (1f - fill).coerceIn(0f, 1f)), radius = r - 1.dp.toPx(), center = center, style = Stroke(2.dp.toPx()))
                if (fill > 0.01f) {
                    drawCircle(
                        Brush.linearGradient(listOf(c.gold, c.orange, c.flame), start = Offset(center.x - r, center.y - r), end = Offset(center.x + r, center.y + r)),
                        radius = r * fill.coerceAtMost(1.08f),
                        center = center,
                    )
                }
                if (tick > 0.01f) {
                    tickPath.reset()
                    tickPath.moveTo(center.x - r * 0.42f, center.y + r * 0.02f)
                    tickPath.lineTo(center.x - r * 0.10f, center.y + r * 0.34f)
                    tickPath.lineTo(center.x + r * 0.46f, center.y - r * 0.30f)
                    measure.setPath(tickPath, false)
                    partial.reset()
                    measure.getSegment(0f, measure.length * tick, partial, true)
                    drawPath(partial, androidx.compose.ui.graphics.Color.White, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            },
    )
}

@Composable
private fun AlertsCard(onAllow: () -> Unit, modifier: Modifier = Modifier) {
    val c = Phoenix.colors
    Row(
        modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.ember.copy(alpha = 0.10f))
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PhoenixIcons.NotificationsActive, null, Modifier.size(22.dp), tint = c.ember)
        Spacer(Modifier.width(12.dp))
        Text(
            "Notifications are off, so reminders can't reach you.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.text,
            modifier = Modifier.weight(1f),
        )
        TextButton(onAllow) { Text("Turn on", color = c.ember) }
    }
}

@Composable
private fun EmptyTasks(anyDone: Boolean, modifier: Modifier = Modifier) {
    val c = Phoenix.colors
    Column(modifier.fillMaxWidth().padding(top = 72.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).drawBehind {
                drawCircle(Brush.radialGradient(listOf(c.ember.copy(alpha = 0.22f), androidx.compose.ui.graphics.Color.Transparent)))
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(PhoenixIcons.TaskAlt, null, Modifier.size(44.dp), tint = c.ember)
        }
        Spacer(Modifier.height(14.dp))
        Text(if (anyDone) "All done" else "Nothing to do yet", style = MaterialTheme.typography.headlineSmall, color = c.text)
        Spacer(Modifier.height(8.dp))
        Text(
            if (anyDone) "Everything on your list is checked off."
            else "Type a task below, like “Call Sam Friday at 5”. Or ask Phoenix in a chat: “Remind me to study for the test tomorrow.”",
            style = MaterialTheme.typography.bodyMedium,
            color = c.muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp),
        )
    }
}

@Composable
private fun TaskComposer(dictation: Dictation?, now: Long, act: TasksActions, onDetails: (String) -> Unit) {
    val c = Phoenix.colors
    val haptic = LocalHapticFeedback.current
    val field = rememberTextFieldState()
    LaunchedEffect(act.dictated) {
        act.dictated.collect { heard ->
            val was = field.text.toString()
            field.setTextAndPlaceCursorAtEnd(if (was.isBlank()) heard else was.trimEnd() + " " + heard)
        }
    }
    val text = field.text.toString()
    val parsed = remember(text, now) {
        if (text.isBlank()) null
        else QuickParse.parse(text, ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()))
    }
    fun add() {
        if (text.isBlank()) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        act.add(text)
        field.clearText()
    }

    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            parsed?.due != null,
            enter = fadeIn(tween(160)) + expandVertically(tween(200)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
        ) {
            val p = parsed
            Row(Modifier.padding(start = 22.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PhoenixIcons.Alarm, null, Modifier.size(15.dp), tint = c.ember)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (p?.due != null) "Due " + Due.label(p.due, p.allDay, now).replaceFirstChar { it.lowercase() } else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.ember,
                )
            }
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
            MicButton(dictation, enabled = true, onStart = act.mic, onDone = act.micDone)
            Box(Modifier.weight(1f).heightIn(min = 44.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    state = field,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                    cursorBrush = SolidColor(c.ember),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    onKeyboardAction = { add() },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    decorator = { inner ->
                        Box {
                            if (text.isEmpty()) {
                                Text(
                                    dictation?.partial?.ifEmpty { "Listening…" } ?: "Add a task",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontStyle = if (dictation != null) FontStyle.Italic else FontStyle.Normal),
                                    color = if (dictation != null) c.muted else c.faint,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            SoftIconButton(PhoenixIcons.Event, "Add with a date and notes", { onDetails(text); field.clearText() }, tint = c.muted, size = 44.dp)
            SoftIconButton(
                PhoenixIcons.Add, "Add task", ::add,
                tint = if (text.isNotBlank()) c.onFlame else c.faint,
                background = if (text.isNotBlank()) c.flame else c.raise2,
                size = 44.dp,
                enabled = text.isNotBlank(),
            )
        }
    }
}

/** Adding a task with details, or changing one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditor(
    task: Task,
    isNew: Boolean,
    now: Long,
    onSave: (Task) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    /** False draws the card in place (for screenshots). */
    inDialog: Boolean = true,
) {
    val c = Phoenix.colors
    val zone = ZoneId.systemDefault()
    var title by remember(task.id) { mutableStateOf(task.title) }
    var notes by remember(task.id) { mutableStateOf(task.notes) }
    val start = task.due?.let { Instant.ofEpochMilli(it).atZone(zone) }
    var date by remember(task.id) { mutableStateOf(start?.toLocalDate()) }
    var time by remember(task.id) { mutableStateOf(if (task.allDay) null else start?.toLocalTime()?.truncatedTo(ChronoUnit.MINUTES)) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    fun result(): Task {
        val d = date ?: time?.let { t -> if (t.isAfter(Instant.ofEpochMilli(now).atZone(zone).toLocalTime())) today else today.plusDays(1) }
        val due = d?.atTime(time ?: Due.ALL_DAY_TIME)?.atZone(zone)?.toInstant()?.toEpochMilli()
        return task.copy(title = title.trim(), notes = notes.trim(), due = due, allDay = due != null && time == null)
    }

    val card: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(c.panel)
                .padding(20.dp),
        ) {
            Text(if (isNew) "New task" else "Edit task", style = MaterialTheme.typography.headlineSmall, color = c.text)
            Spacer(Modifier.height(14.dp))
            val colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = c.ember, unfocusedBorderColor = c.line, cursorColor = c.ember,
                focusedLabelColor = c.ember, unfocusedLabelColor = c.faint, focusedTextColor = c.text, unfocusedTextColor = c.text,
            )
            OutlinedTextField(
                title, { title = it },
                label = { Text("Task") },
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                notes, { notes = it },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Text("Reminder", style = MaterialTheme.typography.titleSmall, color = c.muted)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    PhoenixIcons.Event,
                    date?.let { d -> Due.label(d.atTime(Due.ALL_DAY_TIME).atZone(zone).toInstant().toEpochMilli(), true, now) } ?: "Add date",
                    active = date != null,
                    onClick = { pickDate = true },
                )
                Pill(
                    PhoenixIcons.Schedule,
                    time?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())) ?: "Add time",
                    active = time != null,
                    onClick = { pickTime = true },
                )
                if (date != null || time != null) {
                    SoftIconButton(PhoenixIcons.Close, "Remove the reminder", { date = null; time = null }, size = 36.dp, iconSize = 18.dp)
                }
            }
            Text(
                when {
                    date == null && time == null -> "No reminder."
                    time == null -> "You'll get a reminder at 9 AM that day."
                    else -> "You'll get a notification then."
                },
                style = MaterialTheme.typography.bodySmall,
                color = c.faint,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) {
                    SoftIconButton(PhoenixIcons.DeleteOutline, "Delete task", onDelete, tint = c.danger, size = 44.dp)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClose) { Text("Cancel", color = c.muted) }
                Spacer(Modifier.width(6.dp))
                PrimaryButton(if (isNew) "Add" else "Save", { onSave(result()) }, enabled = title.isNotBlank())
            }
        }
    }
    if (inDialog) Dialog(onDismissRequest = onClose) { card() } else card()

    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("OK", color = c.ember) }
            },
            dismissButton = { TextButton({ pickDate = false }) { Text("Cancel", color = c.muted) } },
            colors = DatePickerDefaults.colors(containerColor = c.panel),
        ) {
            DatePicker(
                state,
                colors = DatePickerDefaults.colors(
                    containerColor = c.panel,
                    selectedDayContainerColor = c.flame,
                    selectedDayContentColor = c.onFlame,
                    todayDateBorderColor = c.ember,
                    todayContentColor = c.ember,
                ),
            )
        }
    }
    if (pickTime) {
        val start2 = time ?: LocalTime.of(LocalTime.now().hour, 0).plusHours(1)
        val state = rememberTimePickerState(start2.hour, start2.minute, is24Hour = false)
        Dialog(onDismissRequest = { pickTime = false }) {
            Column(
                Modifier.clip(RoundedCornerShape(28.dp)).background(c.panel).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Time", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.align(Alignment.Start).padding(bottom = 16.dp))
                TimePicker(
                    state,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = c.raise2,
                        selectorColor = c.flame,
                        timeSelectorSelectedContainerColor = c.flame.copy(alpha = 0.25f),
                        timeSelectorSelectedContentColor = c.text,
                        timeSelectorContainerColor = c.raise2,
                        timeSelectorContentColor = c.text,
                        clockDialContentColor = c.text,
                        periodSelectorSelectedContainerColor = c.flame.copy(alpha = 0.25f),
                        periodSelectorBorderColor = c.line,
                    ),
                )
                Row(Modifier.align(Alignment.End)) {
                    TextButton({ pickTime = false }) { Text("Cancel", color = c.muted) }
                    TextButton({
                        time = LocalTime.of(state.hour, state.minute)
                        if (date == null) date = if (time!!.isAfter(LocalTime.now())) LocalDate.now() else LocalDate.now().plusDays(1)
                        pickTime = false
                    }) { Text("OK", color = c.ember) }
                }
            }
        }
    }
}

@Composable
private fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, active: Boolean, onClick: () -> Unit) {
    val c = Phoenix.colors
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (active) c.ember.copy(alpha = 0.14f) else c.raise)
            .border(1.dp, if (active) c.ember.copy(alpha = 0.5f) else c.line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (active) c.ember else c.muted)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (active) c.text else c.muted)
    }
}

/** Tasks Phoenix made in an answer, shown under it in the chat. */
@Composable
fun MadeTasks(tasks: List<Task>, now: Long, onToggle: (String, Boolean) -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    if (tasks.isEmpty()) return
    val c = Phoenix.colors
    Column(
        modifier
            .padding(top = 10.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(c.panel)
            .border(1.dp, c.line, RoundedCornerShape(20.dp))
            .padding(vertical = 4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Open tasks", onClick = onOpen)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PhoenixIcons.TaskAlt, null, Modifier.size(16.dp), tint = c.ember)
            Spacer(Modifier.width(8.dp))
            Text(
                if (tasks.size == 1) "Added to your tasks" else "Added ${tasks.size} tasks",
                style = MaterialTheme.typography.labelLarge,
                color = c.muted,
                modifier = Modifier.weight(1f),
            )
            Text("See all", style = MaterialTheme.typography.labelLarge, color = c.ember, modifier = Modifier.padding(end = 8.dp))
        }
        for (t in tasks) {
            TaskRow(t, now, onCheck = { onToggle(t.id, it) }, onOpen = null, compact = true, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}
