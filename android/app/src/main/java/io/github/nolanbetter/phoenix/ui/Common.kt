package io.github.nolanbetter.phoenix.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nolanbetter.phoenix.ui.theme.Phoenix

/** The Phoenix bird with a soft ember glow that slowly breathes. */
@Composable
fun PhoenixMark(size: Dp, modifier: Modifier = Modifier, glow: Boolean = true) {
    val c = Phoenix.colors
    val t = rememberInfiniteTransition(label = "mark")
    val breathe by t.animateFloat(
        0.75f, 1f,
        infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    Box(
        modifier
            .size(size * 1.9f)
            .drawBehind {
                if (glow) {
                    drawCircle(
                        Brush.radialGradient(
                            listOf(c.ember.copy(alpha = 0.30f * breathe), c.flame.copy(alpha = 0.10f * breathe), Color.Transparent),
                            center = Offset(this.size.width / 2, this.size.height * 0.56f),
                            radius = this.size.minDimension / 2,
                        )
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(PhoenixIcons.Bird, contentDescription = null, modifier = Modifier.size(size * 0.92f, size))
    }
}

/** Three ember dots rising in turn, while the model reads the chat. */
@Composable
fun ThinkingDots(modifier: Modifier = Modifier) {
    val c = Phoenix.colors
    val t = rememberInfiniteTransition(label = "dots")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "phase")
    Row(modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val local = ((phase - i * 0.18f) % 1f + 1f) % 1f
            val lift = if (local < 0.5f) kotlin.math.sin(local * 2 * Math.PI).toFloat() else 0f
            Box(
                Modifier
                    .size(8.dp)
                    .graphicsLayer { translationY = -lift * 7.dp.toPx(); alpha = 0.45f + 0.55f * lift }
                    .background(if (i == 1) c.orange else c.ember, CircleShape),
            )
        }
    }
}

/** A small pulsing ember at the end of an answer that's still being written. */
@Composable
fun EmberCursor() {
    val c = Phoenix.colors
    val t = rememberInfiniteTransition(label = "cursor")
    val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "a")
    Box(Modifier.padding(top = 2.dp).size(10.dp).scale(0.7f + 0.3f * a).background(c.ember.copy(alpha = a), CircleShape))
}

/** A round, quiet icon button. */
@Composable
fun SoftIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Phoenix.colors.muted,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    background: Color = Color.Transparent,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(iconSize), tint = if (enabled) tint else tint.copy(alpha = 0.4f))
    }
}

/** A small rounded label, like "Recommended". */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    val c = Phoenix.colors
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (strong) c.ember else c.muted,
        modifier = modifier
            .background(if (strong) c.ember.copy(alpha = 0.14f) else c.raise2, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** A full-width row for settings and menus. */
@Composable
fun MenuRow(
    icon: ImageVector?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Phoenix.colors
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = c.muted)
            Spacer(Modifier.width(14.dp))
        }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.faint)
        }
        trailing()
    }
}

@Composable
fun FullScreenCenter(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}
