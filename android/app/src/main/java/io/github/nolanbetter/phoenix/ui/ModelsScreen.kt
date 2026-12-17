package io.github.nolanbetter.phoenix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.data.Catalog
import io.github.nolanbetter.phoenix.data.DownloadState
import io.github.nolanbetter.phoenix.data.DownloadStatus
import io.github.nolanbetter.phoenix.data.PhoneModel
import io.github.nolanbetter.phoenix.data.formatBytes
import io.github.nolanbetter.phoenix.ui.theme.Phoenix

data class ModelsUi(
    val installed: Set<String> = emptySet(),
    val downloads: Map<String, DownloadState> = emptyMap(),
    val selected: String? = null,
    val loaded: String? = null,
    val usedBytes: Long = 0,
    val freeBytes: Long = 0,
    /** Model ids that need more memory than this phone has. */
    val tooBig: Set<String> = emptySet(),
)

class ModelsActions(
    val back: () -> Unit = {},
    val download: (PhoneModel) -> Unit = {},
    val pause: (PhoneModel) -> Unit = {},
    val cancel: (PhoneModel) -> Unit = {},
    val delete: (PhoneModel) -> Unit = {},
    val use: (PhoneModel) -> Unit = {},
    /** Bytes still to download for a model. */
    val remaining: (PhoneModel) -> Long = { it.size },
)

/** Download size check: more than a quarter of the free space asks first. */
fun needsConfirm(bytes: Long, free: Long) = bytes > free / 4

@Composable
fun ModelsScreen(ui: ModelsUi, act: ModelsActions) {
    val c = Phoenix.colors
    var confirm by remember { mutableStateOf<PhoneModel?>(null) }
    var remove by remember { mutableStateOf<PhoneModel?>(null) }
    var noRoom by remember { mutableStateOf<PhoneModel?>(null) }

    fun startDownload(m: PhoneModel) {
        val need = act.remaining(m)
        when {
            need > ui.freeBytes - 300_000_000 -> noRoom = m
            needsConfirm(need, ui.freeBytes) -> confirm = m
            else -> act.download(m)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        ScreenHeader("Models", act.back)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "These run on your phone. Once one is downloaded, Phoenix works without internet and your chats never leave the phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
            )
            StorageBar(ui.usedBytes, ui.freeBytes)
            for (m in Catalog.models) {
                ModelCard(
                    m = m,
                    installed = m.id in ui.installed,
                    selected = m.id == ui.selected,
                    download = ui.downloads[m.id],
                    tooBig = m.id in ui.tooBig,
                    onDownload = { startDownload(m) },
                    onPause = { act.pause(m) },
                    onCancel = { act.cancel(m) },
                    onDelete = { remove = m },
                    onUse = { act.use(m) },
                )
            }
            Text(
                "Models are Google's Gemma 4, under the Apache 2.0 license. They come from Hugging Face and are checked after downloading.",
                style = MaterialTheme.typography.bodySmall,
                color = c.faint,
                modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            )
        }
    }

    confirm?.let { m ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Download ${formatBytes(act.remaining(m))}?") },
            text = {
                Text(
                    "${m.name} will use more than a quarter of your phone's free space " +
                        "(${formatBytes(ui.freeBytes)} free). Are you sure?",
                )
            },
            confirmButton = { TextButton({ confirm = null; act.download(m) }) { Text("Download") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } },
            containerColor = c.raise,
        )
    }
    noRoom?.let { m ->
        AlertDialog(
            onDismissRequest = { noRoom = null },
            title = { Text("Not enough space") },
            text = {
                Text("${m.name} needs ${formatBytes(act.remaining(m))}, and your phone has ${formatBytes(ui.freeBytes)} free. Free up some space first.")
            },
            confirmButton = { TextButton({ noRoom = null }) { Text("OK") } },
            containerColor = c.raise,
        )
    }
    remove?.let { m ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("Delete ${m.name}?") },
            text = { Text("This frees ${formatBytes(m.size)}. Your chats stay. You can download it again later.") },
            confirmButton = { TextButton({ remove = null; act.delete(m) }) { Text("Delete", color = c.danger) } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel") } },
            containerColor = c.raise,
        )
    }
}

@Composable
fun ScreenHeader(title: String, back: () -> Unit) {
    val c = Phoenix.colors
    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        SoftIconButton(PhoenixIcons.ArrowBack, "Back", back, tint = c.text, size = 44.dp)
        Spacer(Modifier.width(6.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.text)
    }
}

@Composable
private fun StorageBar(used: Long, free: Long) {
    val c = Phoenix.colors
    val total = (used + free).coerceAtLeast(1)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.panel)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatBytes(used), style = MaterialTheme.typography.titleLarge, color = c.text)
            Spacer(Modifier.width(8.dp))
            Text("used by Phoenix", style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.padding(bottom = 3.dp))
            Spacer(Modifier.weight(1f))
            Text("${formatBytes(free)} free", style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.padding(bottom = 3.dp))
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.raise2)) {
            Box(
                Modifier
                    .fillMaxWidth((used.toFloat() / total).coerceIn(0.01f, 1f))
                    .height(6.dp)
                    .background(c.ember, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun ModelCard(
    m: PhoneModel,
    installed: Boolean,
    selected: Boolean,
    download: DownloadState?,
    tooBig: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onUse: () -> Unit,
) {
    val c = Phoenix.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.raise)
            .border(1.dp, if (selected && installed) c.ember.copy(alpha = 0.6f) else c.line, RoundedCornerShape(22.dp))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.headlineSmall, color = c.text)
                Text("${m.maker}, ${formatBytes(m.size)}", style = MaterialTheme.typography.bodyMedium, color = c.faint)
            }
            if (m.recommended) Tag("Recommended", strong = true)
        }
        Spacer(Modifier.height(10.dp))
        Text(m.blurb, style = MaterialTheme.typography.bodyMedium, color = c.muted)
        if (tooBig) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Needs a phone with ${m.ramGb} GB of memory. It may be slow or close on this one.",
                style = MaterialTheme.typography.bodySmall,
                color = c.gold,
            )
        }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            when {
                installed -> "installed"
                download != null -> "download"
                else -> "none"
            },
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "state",
        ) { state ->
            when (state) {
                "installed" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selected) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            androidx.compose.material3.Icon(PhoenixIcons.Check, null, tint = c.ember)
                            Spacer(Modifier.width(8.dp))
                            Text("Chats use this model", style = MaterialTheme.typography.labelLarge, color = c.text)
                        }
                    } else {
                        PrimaryButton("Use this model", onUse)
                        Spacer(Modifier.weight(1f))
                    }
                    SoftIconButton(PhoenixIcons.DeleteOutline, "Delete ${m.name}", onDelete, tint = c.faint)
                }
                "download" -> if (download != null) DownloadProgress(download, onPause, onDownload, onCancel)
                else -> PrimaryButton("Download", onDownload)
            }
        }
    }
}

@Composable
private fun DownloadProgress(d: DownloadState, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit) {
    val c = Phoenix.colors
    val fraction by animateFloatAsState(d.fraction, tween(400), label = "progress")
    Column {
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.raise2)) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceAtLeast(0.01f))
                    .height(8.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(c.flame, c.orange, c.gold)),
                        RoundedCornerShape(4.dp),
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                downloadLine(d),
                style = MaterialTheme.typography.bodySmall,
                color = if (d.status == DownloadStatus.Failed) c.danger else c.muted,
                modifier = Modifier.weight(1f),
            )
            when (d.status) {
                DownloadStatus.Downloading -> SoftIconButton(PhoenixIcons.Pause, "Pause", onPause, tint = c.text, size = 36.dp, iconSize = 20.dp)
                DownloadStatus.Paused, DownloadStatus.Failed ->
                    SoftIconButton(PhoenixIcons.PlayArrow, if (d.status == DownloadStatus.Failed) "Try again" else "Resume", onResume, tint = c.ember, size = 36.dp, iconSize = 22.dp)
                DownloadStatus.Verifying -> {}
            }
            if (d.status != DownloadStatus.Verifying) {
                SoftIconButton(PhoenixIcons.Close, "Cancel download", onCancel, tint = c.faint, size = 36.dp, iconSize = 20.dp)
            }
        }
    }
}

/** "1.1 GB of 2.6 GB, about 3 min left", or the paused or failed state. */
fun downloadLine(d: DownloadState): String = when (d.status) {
    DownloadStatus.Verifying -> "Checking the download…"
    DownloadStatus.Paused -> "Paused at ${formatBytes(d.received)} of ${formatBytes(d.total)}"
    DownloadStatus.Failed -> d.error ?: "The download stopped."
    DownloadStatus.Downloading -> buildString {
        append("${formatBytes(d.received)} of ${formatBytes(d.total)}")
        if (d.bytesPerSecond > 0) {
            val secs = (d.total - d.received) / d.bytesPerSecond
            append(", ")
            append(if (secs >= 90) "about ${(secs + 30) / 60} min left" else "less than 2 min left")
        }
    }
}
