package io.github.nolanbetter.phoenix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.data.Catalog
import io.github.nolanbetter.phoenix.data.DownloadStatus
import io.github.nolanbetter.phoenix.data.PhoneModel
import io.github.nolanbetter.phoenix.data.formatBytes
import io.github.nolanbetter.phoenix.ui.theme.Phoenix

/** The first screen: pick a model and download it. */
@Composable
fun Onboarding(ui: ModelsUi, act: ModelsActions, onDone: () -> Unit) {
    val c = Phoenix.colors
    var pick by rememberSaveable { mutableStateOf(Catalog.default.id) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val model = Catalog.find(pick) ?: Catalog.default
    val downloading = Catalog.models.firstNotNullOfOrNull { m -> ui.downloads[m.id]?.let { m to it } }
    val ready = Catalog.models.firstOrNull { it.id in ui.installed }

    fun start(m: PhoneModel) {
        if (needsConfirm(act.remaining(m), ui.freeBytes)) confirm = true else act.download(m)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        PhoenixMark(84.dp)
        Text("Phoenix AI", style = MaterialTheme.typography.displayMedium, color = c.text)
        Spacer(Modifier.height(8.dp))
        Text(
            "An AI that lives on your phone. Your chats stay private, and it works without internet.",
            style = MaterialTheme.typography.bodyLarge,
            color = c.muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))

        AnimatedContent(
            when {
                ready != null -> "ready"
                downloading != null -> "downloading"
                else -> "choose"
            },
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
            label = "step",
        ) { step ->
            when (step) {
                "choose" -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Pick a model to download", style = MaterialTheme.typography.titleMedium, color = c.text)
                    for (m in Catalog.models) {
                        ModelChoice(m, selected = m.id == pick, tooBig = m.id in ui.tooBig) { pick = m.id }
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Download ${model.name} (${formatBytes(model.size)})", { start(model) }, Modifier.fillMaxWidth())
                    Text(
                        "Use Wi-Fi if you can. It only downloads once.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.faint,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                }
                "downloading" -> downloading?.let { (m, d) ->
                    val fraction by animateFloatAsState(d.fraction, tween(500), label = "p")
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.displayLarge, color = c.text)
                        Text("Downloading ${m.name}", style = MaterialTheme.typography.titleMedium, color = c.muted)
                        Spacer(Modifier.height(18.dp))
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.raise2)) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction.coerceAtLeast(0.01f))
                                    .height(10.dp)
                                    .background(Brush.horizontalGradient(listOf(c.flame, c.orange, c.gold)), RoundedCornerShape(5.dp)),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            downloadLine(d),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (d.status == DownloadStatus.Failed) c.danger else c.muted,
                        )
                        Spacer(Modifier.height(18.dp))
                        when (d.status) {
                            DownloadStatus.Downloading -> QuietButton("Pause", { act.pause(m) })
                            DownloadStatus.Paused -> PrimaryButton("Resume", { act.download(m) })
                            DownloadStatus.Failed -> PrimaryButton("Try again", { act.download(m) })
                            DownloadStatus.Verifying -> {}
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "You can leave Phoenix while this downloads. It keeps going in the background.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.faint,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).background(c.ember.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(PhoenixIcons.Check, null, Modifier.size(34.dp), tint = c.ember)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("${ready?.name} is ready", style = MaterialTheme.typography.headlineMedium, color = c.text)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Type, or tap the voice button to talk with Phoenix.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.muted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))
                    PrimaryButton("Start chatting", onDone, Modifier.fillMaxWidth())
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (ready == null) {
            Text(
                "Look around first",
                style = MaterialTheme.typography.labelLarge,
                color = c.faint,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onDone).padding(12.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Download ${formatBytes(act.remaining(model))}?") },
            text = { Text("${model.name} will use more than a quarter of your phone's free space (${formatBytes(ui.freeBytes)} free). Are you sure?") },
            confirmButton = { TextButton({ confirm = false; act.download(model) }) { Text("Download") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
            containerColor = c.raise,
        )
    }
}

@Composable
private fun ModelChoice(m: PhoneModel, selected: Boolean, tooBig: Boolean, onClick: () -> Unit) {
    val c = Phoenix.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) c.raise2 else c.raise)
            .border(if (selected) 2.dp else 1.dp, if (selected) c.ember else c.line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 3.dp)
                .size(20.dp)
                .border(2.dp, if (selected) c.ember else c.faint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(10.dp).background(c.ember, CircleShape))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.name, style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
                Text(formatBytes(m.size), style = MaterialTheme.typography.bodyMedium, color = c.faint)
            }
            Spacer(Modifier.height(4.dp))
            Text(m.blurb, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            if (m.recommended) {
                Spacer(Modifier.height(8.dp))
                Tag("Recommended", strong = true)
            }
            if (tooBig) {
                Spacer(Modifier.height(6.dp))
                Text("Needs ${m.ramGb} GB of memory; it may be slow on this phone.", style = MaterialTheme.typography.bodySmall, color = c.gold)
            }
        }
    }
}
