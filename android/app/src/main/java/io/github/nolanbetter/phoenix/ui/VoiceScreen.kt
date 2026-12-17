package io.github.nolanbetter.phoenix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.ui.theme.Phoenix
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The voice chat: a living ember in the middle that swells with your
 * voice while Phoenix listens, turns while it thinks, and flares with
 * each word while it speaks.
 */
@Composable
fun VoiceScreen(
    ui: VoiceUi,
    modelName: String?,
    beats: Flow<Long> = emptyFlow(),
    onTap: () -> Unit = {},
    onMute: () -> Unit = {},
    onEnd: () -> Unit = {},
    animate: Boolean = true,
) {
    val c = Phoenix.colors
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler(onBack = onEnd)

    // How lively the ember is, 0–1.
    val speakingPulse = remember { Animatable(0.3f) }
    LaunchedEffect(beats) {
        beats.collect {
            speakingPulse.snapTo(1f)
            speakingPulse.animateTo(0.3f, tween(340))
        }
    }
    val target = when (ui.phase) {
        VoicePhase.Listening -> 0.18f + ui.level * 0.82f
        VoicePhase.Thinking -> 0.35f
        VoicePhase.Speaking -> speakingPulse.value
        VoicePhase.Paused, VoicePhase.Off -> 0.08f
    }
    val energy by animateFloatAsState(target, spring(dampingRatio = 0.7f, stiffness = 300f), label = "energy")
    val time = if (animate) {
        val t = rememberInfiniteTransition(label = "orb")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "t").value
    } else 0.2f

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(c.flame.copy(alpha = 0.22f + 0.18f * energy), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.40f),
                        radius = size.maxDimension * 0.75f,
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                modelName ?: "Phoenix",
                style = MaterialTheme.typography.labelLarge,
                color = c.faint,
                modifier = Modifier.padding(top = 18.dp),
            )
            Spacer(Modifier.weight(0.6f))
            Orb(
                energy = energy,
                time = time,
                thinking = ui.phase == VoicePhase.Thinking,
                dim = ui.phase == VoicePhase.Paused,
                modifier = Modifier
                    .size(260.dp)
                    .semantics { contentDescription = "Tap to " + tapHint(ui.phase) }
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
            )
            Spacer(Modifier.height(28.dp))
            // A fixed-height area for the words, so the ember doesn't move as they change.
            Column(Modifier.fillMaxWidth().height(300.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(ui.phase to ui.error, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "phase") { (phase, error) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (phase) {
                            VoicePhase.Listening -> "Listening"
                            VoicePhase.Thinking -> "Thinking"
                            VoicePhase.Speaking -> "Speaking"
                            VoicePhase.Paused -> if (error != null) "Something's off" else "Tap to talk"
                            VoicePhase.Off -> ""
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.text,
                    )
                    Text(
                        error ?: when (phase) {
                            VoicePhase.Listening -> "Tap the ember when you're done"
                            VoicePhase.Thinking, VoicePhase.Speaking -> "Tap the ember to interrupt"
                            else -> "Phoenix is waiting for you"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (error != null) c.danger else c.faint,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            // What was said, and the answer as it comes.
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 190.dp)
                    .padding(horizontal = 28.dp)
                    .verticalScroll(rememberScrollState(), reverseScrolling = true),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (ui.heard.isNotBlank()) {
                    Text("“${ui.heard}”", style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center)
                }
                if (ui.reply.isNotBlank()) {
                    Text(io.github.nolanbetter.phoenix.engine.speakableText(ui.reply), style = MaterialTheme.typography.bodyLarge, color = c.text, textAlign = TextAlign.Center)
                }
            }
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SoftIconButton(
                    if (ui.muted) PhoenixIcons.VolumeOff else PhoenixIcons.VolumeUp,
                    if (ui.muted) "Turn Phoenix's voice on" else "Mute Phoenix's voice",
                    onMute,
                    tint = if (ui.muted) c.ember else c.text,
                    background = c.raise,
                    size = 60.dp,
                    iconSize = 26.dp,
                )
                SoftIconButton(
                    PhoenixIcons.Close, "End voice chat", onEnd,
                    tint = c.onFlame, background = c.flame, size = 60.dp, iconSize = 28.dp,
                )
            }
        }
    }
}

private fun tapHint(p: VoicePhase) = when (p) {
    VoicePhase.Listening -> "finish speaking"
    VoicePhase.Thinking, VoicePhase.Speaking -> "interrupt"
    else -> "talk"
}

@Composable
private fun Orb(energy: Float, time: Float, thinking: Boolean, dim: Boolean, modifier: Modifier) {
    val c = Phoenix.colors
    Canvas(modifier) {
        val center = Offset(size.width / 2, size.height / 2)
        val base = size.minDimension * 0.26f
        val e = energy.coerceIn(0f, 1f)
        val a = if (dim) 0.55f else 1f
        val tau = (2 * PI).toFloat()

        // Halo.
        drawCircle(
            Brush.radialGradient(
                listOf(c.ember.copy(alpha = (0.32f + 0.3f * e) * a), c.flame.copy(alpha = 0.10f * a), Color.Transparent),
                center = center,
                radius = base * (1.9f + 0.5f * e),
            ),
            radius = base * (1.9f + 0.5f * e),
            center = center,
        )

        // The flame: a circle whose edge ripples, more when there's more energy.
        val path = Path()
        val points = 90
        for (i in 0..points) {
            val th = i * tau / points
            val r = base * (
                1f + 0.10f * e +
                    0.035f * sin(2 * th + time * tau) +
                    (0.02f + 0.05f * e) * sin(3 * th - time * tau * 2f) +
                    (0.01f + 0.04f * e) * sin(5 * th + time * tau * 3f) +
                    0.025f * e * sin(7 * th - time * tau * 4f)
                )
            val x = center.x + r * cos(th)
            val y = center.y + r * sin(th)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(
            path,
            Brush.radialGradient(
                listOf(c.gold.copy(alpha = a), c.orange.copy(alpha = a), c.flame.copy(alpha = a)),
                center = Offset(center.x, center.y - base * 0.25f),
                radius = base * 1.35f,
            ),
        )

        // A bright core.
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFFFF1D6).copy(alpha = (0.55f + 0.35f * e) * a), Color.Transparent),
                center = Offset(center.x, center.y - base * 0.15f),
                radius = base * (0.55f + 0.25f * e),
            ),
            radius = base * (0.55f + 0.25f * e),
            center = Offset(center.x, center.y - base * 0.15f),
        )

        // While thinking, a spark circles the ember.
        if (thinking) {
            rotate(time * 360f * 3f, center) {
                drawArc(
                    color = c.gold.copy(alpha = 0.85f),
                    startAngle = 0f,
                    sweepAngle = 70f,
                    useCenter = false,
                    topLeft = Offset(center.x - base * 1.45f, center.y - base * 1.45f),
                    size = Size(base * 2.9f, base * 2.9f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}
