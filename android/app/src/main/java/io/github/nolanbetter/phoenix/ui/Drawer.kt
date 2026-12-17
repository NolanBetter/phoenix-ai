package io.github.nolanbetter.phoenix.ui

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.data.Chat
import io.github.nolanbetter.phoenix.data.ChatStore
import io.github.nolanbetter.phoenix.ui.theme.Phoenix

class DrawerActions(
    val open: (String) -> Unit = {},
    val newChat: () -> Unit = {},
    val delete: (String) -> Unit = {},
    val rename: (String, String) -> Unit = { _, _ -> },
    val models: () -> Unit = {},
    val settings: () -> Unit = {},
    val tasks: () -> Unit = {},
)

/** The side panel: chats, plus Models and Settings. */
@Composable
fun ChatDrawer(chats: List<Chat>, current: String?, answering: String?, act: DrawerActions, openTasks: Int = 0) {
    val c = Phoenix.colors
    var renaming by remember { mutableStateOf<Chat?>(null) }
    var deleting by remember { mutableStateOf<Chat?>(null) }

    Column(
        Modifier
            .fillMaxHeight()
            .width(312.dp)
            .background(c.panel)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp),
    ) {
        Row(Modifier.padding(start = 2.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PhoenixMark(26.dp, glow = false)
            Text("Phoenix AI", style = MaterialTheme.typography.titleLarge, color = c.text)
        }
        MenuRow(
            PhoenixIcons.EditNote, "New chat",
            onClick = act.newChat,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.raise),
        )
        Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Chats", style = MaterialTheme.typography.titleSmall, color = c.muted, modifier = Modifier.weight(1f))
            Text("${chats.size} of ${ChatStore.MAX_CHATS}", style = MaterialTheme.typography.labelMedium, color = c.faint)
        }
        if (chats.isEmpty()) {
            Text(
                "Your chats show up here.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.faint,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(chats, key = { it.id }) { chat ->
                ChatRow(
                    chat = chat,
                    selected = chat.id == current,
                    answering = chat.id == answering,
                    onOpen = { act.open(chat.id) },
                    onRename = { renaming = chat },
                    onDelete = { deleting = chat },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Spacer(Modifier.height(6.dp))
        MenuRow(PhoenixIcons.TaskAlt, "Tasks", onClick = act.tasks, modifier = Modifier.fillMaxWidth()) {
            if (openTasks > 0) Tag("$openTasks", strong = true)
        }
        MenuRow(PhoenixIcons.Memory, "Models", onClick = act.models, modifier = Modifier.fillMaxWidth())
        MenuRow(PhoenixIcons.Settings, "Settings", onClick = act.settings, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
    }

    renaming?.let { chat ->
        var title by remember(chat.id) { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    title, { title = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.ember, cursorColor = c.ember),
                )
            },
            confirmButton = { TextButton({ act.rename(chat.id, title); renaming = null }) { Text("Rename") } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
            containerColor = c.raise,
        )
    }
    deleting?.let { chat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this chat?") },
            text = { Text("\"${chat.title}\" will be gone for good.") },
            confirmButton = { TextButton({ act.delete(chat.id); deleting = null }) { Text("Delete", color = c.danger) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
            containerColor = c.raise,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(
    chat: Chat,
    selected: Boolean,
    answering: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Phoenix.colors
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) c.raise2 else androidx.compose.ui.graphics.Color.Transparent)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "More")
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    chat.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (answering) "Writing…" else DateUtils.getRelativeTimeSpanString(
                        chat.updated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE,
                    ).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (answering) c.ember else c.faint,
                )
            }
            if (chat.unread && !selected) {
                Box(Modifier.padding(horizontal = 8.dp).size(8.dp).background(c.ember, CircleShape))
            }
            SoftIconButton(PhoenixIcons.DriveFileRenameOutline, "Rename or delete", { menu = true }, tint = c.faint, size = 36.dp, iconSize = 18.dp)
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = c.raise) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(PhoenixIcons.DriveFileRenameOutline, null) },
                onClick = { menu = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text("Delete", color = c.danger) },
                leadingIcon = { Icon(PhoenixIcons.DeleteOutline, null, tint = c.danger) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}
