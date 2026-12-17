package io.github.nolanbetter.phoenix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.data.SettingsValues
import io.github.nolanbetter.phoenix.data.formatBytes
import io.github.nolanbetter.phoenix.update.UpdateState
import io.github.nolanbetter.phoenix.voice.VoiceOption
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import java.util.Locale

data class SettingsUi(
    val settings: SettingsValues = SettingsValues(),
    val voices: List<VoiceOption> = emptyList(),
    val update: UpdateState = UpdateState.Idle,
    val version: String = "",
    val canInstall: Boolean = true,
    val gpuDefault: Boolean = true,
    val onGpu: Boolean? = null,
    val installError: String? = null,
    /** Whether Phoenix is the phone's digital assistant (hold the power button). */
    val isAssistant: Boolean = false,
)

class SettingsActions(
    val back: () -> Unit = {},
    val change: ((SettingsValues) -> SettingsValues) -> Unit = {},
    val tryVoice: () -> Unit = {},
    val checkUpdates: () -> Unit = {},
    val installUpdate: () -> Unit = {},
    val allowInstalls: () -> Unit = {},
    val setAssistant: () -> Unit = {},
)

@Suppress("DEPRECATION") // the simple Slider overload
@Composable
fun SettingsScreen(ui: SettingsUi, act: SettingsActions) {
    val c = Phoenix.colors
    val s = ui.settings
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        ScreenHeader("Settings", act.back)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Section("Look") {
                Choice(
                    options = listOf("dark" to "Dark", "light" to "Light", "system" to "Match phone"),
                    selected = s.theme,
                    onSelect = { v -> act.change { it.copy(theme = v) } },
                )
            }

            Section("Assistant") {
                MenuRow(
                    icon = PhoenixIcons.AutoAwesome,
                    title = if (ui.isAssistant) "Phoenix is your assistant" else "Make Phoenix your assistant",
                    subtitle = if (ui.isAssistant) "Hold the power button to add a task or ask something from any app."
                    else "Then hold the power button to add a task or ask something from any app.",
                    onClick = act.setAssistant,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.panel),
                ) {
                    if (ui.isAssistant) Icon(PhoenixIcons.Check, null, tint = c.ember)
                    else Icon(PhoenixIcons.OpenInNew, null, Modifier.size(20.dp), tint = c.faint)
                }
                Hint(
                    if (ui.isAssistant) "If holding the power button shows the power menu instead, go to Settings, System, Gestures, Press and hold power button, and pick Digital assistant."
                    else "In the screen that opens, pick Digital assistant app, then Phoenix AI. On Pixel, also check Settings, System, Gestures, Press and hold power button is set to Digital assistant."
                )
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    title = "Speak answers",
                    subtitle = "When you talk to the assistant, it answers out loud too.",
                    checked = s.assistSpeaks,
                    onChange = { v -> act.change { it.copy(assistSpeaks = v) } },
                )
            }

            Section("Voice") {
                VoicePicker(ui.voices, s.voiceName) { name -> act.change { it.copy(voiceName = name) } }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Speed", style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.width(64.dp))
                    Slider(
                        value = s.voiceSpeed,
                        onValueChange = { v -> act.change { it.copy(voiceSpeed = (Math.round(v * 20) / 20f)) } },
                        valueRange = 0.7f..1.5f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = c.ember, activeTrackColor = c.ember, inactiveTrackColor = c.raise2),
                    )
                    Text(String.format(Locale.US, "%.2g×", s.voiceSpeed), style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.width(48.dp).padding(start = 8.dp))
                }
                Spacer(Modifier.height(6.dp))
                QuietButton("Try it", act.tryVoice)
                Hint("Phoenix listens and speaks with your phone's own speech services, so voice chat works offline too.")
            }

            Section("Model") {
                ToggleRow(
                    title = "Use the graphics chip",
                    subtitle = when (ui.onGpu) {
                        true -> "On: the model is running on the graphics chip."
                        false -> if (s.useGpu ?: ui.gpuDefault) "The graphics chip didn't start on this phone, so the processor is used."
                        else "Off: the model runs on the processor."
                        null -> "Faster and easier on the battery on most phones. Turn it off if answers come out garbled."
                    },
                    checked = s.useGpu ?: ui.gpuDefault,
                    onChange = { v -> act.change { it.copy(useGpu = v) } },
                )
            }

            Section("Updates") {
                UpdateBox(ui, act)
                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    title = "Update automatically",
                    subtitle = "Downloads new versions from GitHub and installs them when you're not using Phoenix.",
                    checked = s.autoUpdate,
                    onChange = { v -> act.change { it.copy(autoUpdate = v) } },
                )
            }

            Section("About") {
                val uri = LocalUriHandler.current
                MenuRow(
                    PhoenixIcons.OpenInNew, "Phoenix AI on GitHub",
                    subtitle = "Source code, the Windows app, and every release",
                    onClick = { uri.openUri("https://github.com/NolanBetter/phoenix-ai") },
                )
                Hint(
                    "Version ${ui.version}. Models run with Google's LiteRT-LM (Apache 2.0). " +
                        "Gemma 4 is from Google (Apache 2.0). Bricolage Grotesque font (SIL Open Font License).",
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = Phoenix.colors
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.ember, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(c.panel)
                .padding(14.dp),
            content = content,
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Phoenix.colors.faint, modifier = Modifier.padding(top = 10.dp, start = 2.dp))
}

@Composable
private fun Choice(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val c = Phoenix.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.raise)
            .padding(4.dp),
    ) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) c.raise2 else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) c.text else c.muted)
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Phoenix.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChange(!checked) }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.faint)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onFlame,
                checkedTrackColor = c.flame,
                uncheckedThumbColor = c.muted,
                uncheckedTrackColor = c.raise2,
                uncheckedBorderColor = c.line,
            ),
        )
    }
}

@Composable
private fun VoicePicker(voices: List<VoiceOption>, selected: String?, onSelect: (String?) -> Unit) {
    val c = Phoenix.colors
    var open by remember { mutableStateOf(false) }
    val label = voices.firstOrNull { it.name == selected }?.label ?: "Phone's default voice"
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(c.raise)
                .clickable { open = true }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PhoenixIcons.VolumeUp, null, Modifier.size(20.dp), tint = c.muted)
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
            Icon(PhoenixIcons.KeyboardArrowDown, null, tint = c.faint)
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = c.raise) {
            DropdownMenuItem(text = { Text("Phone's default voice") }, onClick = { open = false; onSelect(null) })
            for (v in voices) {
                DropdownMenuItem(text = { Text(v.label) }, onClick = { open = false; onSelect(v.name) })
            }
        }
    }
}

@Composable
private fun UpdateBox(ui: SettingsUi, act: SettingsActions) {
    val c = Phoenix.colors
    val u = ui.update
    Column {
        Text(
            when (u) {
                is UpdateState.Ready -> "Version ${u.release.version} is ready to install."
                is UpdateState.Downloading -> "Downloading version ${u.release.version} (${formatBytes(u.received)} of ${formatBytes(u.total)})…"
                is UpdateState.Installing -> "Installing version ${u.release.version}…"
                UpdateState.Checking -> "Checking GitHub…"
                is UpdateState.UpToDate -> "You're on the latest version, ${ui.version}."
                is UpdateState.Failed -> u.message
                UpdateState.Idle -> "You're on version ${ui.version}."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (u is UpdateState.Failed) c.danger else c.text,
        )
        if (ui.installError != null && u is UpdateState.Ready) {
            Text(ui.installError, style = MaterialTheme.typography.bodySmall, color = c.danger, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (u is UpdateState.Ready) {
                PrimaryButton("Update now", act.installUpdate)
            } else {
                QuietButton("Check for updates", act.checkUpdates)
            }
        }
        if (!ui.canInstall) {
            Spacer(Modifier.height(12.dp))
            MenuRow(
                PhoenixIcons.SystemUpdate,
                "Let Phoenix install its updates",
                subtitle = "Android asks once. Turn on \"Allow from this source\" for Phoenix AI.",
                onClick = act.allowInstalls,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(c.raise),
            )
        }
    }
}
