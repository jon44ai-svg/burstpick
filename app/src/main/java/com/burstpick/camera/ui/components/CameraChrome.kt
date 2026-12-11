package com.burstpick.camera.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.burstpick.camera.ui.theme.BurstColors

/**
 * Reusable camera-chrome pieces, modelled on the reference screenshots.
 *
 * These exist because the reference UI repeats the same three shapes — the dark
 * pill, the amber-selected segment, and the white shutter — across the camera,
 * review and viewer screens. One definition keeps them from drifting apart.
 */

/** The dark rounded bar that holds zoom levels, ratios or timers. */
@Composable
fun ChromePill(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(BurstColors.Surface.copy(alpha = 0.92f))
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        content()
    }
}

/**
 * One segment inside a [ChromePill].
 *
 * Selection is amber, matching the reference where `1x` and `Full` are filled.
 */
@Composable
fun PillSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val bg by animateColorAsState(
        targetValue = when {
            selected -> BurstColors.Accent
            else -> Color.Transparent
        },
        label = "segmentBg",
    )
    val fg = when {
        !enabled -> BurstColors.TextDisabled
        selected -> BurstColors.Ink
        else -> BurstColors.TextPrimary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
        )
    }
}

/**
 * A text mode tab (`STREET  VIDEO  PHOTO  PORTRAIT`).
 *
 * Uppercase with tracking, amber when active — the reference makes the active
 * mode unmistakable without a background fill.
 */
@Composable
fun ModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val color = when {
        !enabled -> BurstColors.TextDisabled
        selected -> BurstColors.Accent
        else -> BurstColors.TextPrimary
    }
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.titleMedium,
        color = color,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/**
 * Rule-of-thirds overlay.
 *
 * Drawn as hairlines at 25% opacity: visible enough to compose against, faint
 * enough not to contaminate the photo the user is judging.
 */
@Composable
fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.dp.toPx()
        val c = Color.White.copy(alpha = 0.25f)
        drawLine(c, Offset(w / 3f, 0f), Offset(w / 3f, h), sw)
        drawLine(c, Offset(2 * w / 3f, 0f), Offset(2 * w / 3f, h), sw)
        drawLine(c, Offset(0f, h / 3f), Offset(w, h / 3f), sw)
        drawLine(c, Offset(0f, 2 * h / 3f), Offset(w, 2 * h / 3f), sw)
    }
}

/**
 * The shutter: a white disc with a surrounding ring, as in the reference.
 *
 * The ring sits outside the disc so the tap target is larger than the visible
 * button, which is what makes one-handed capture comfortable.
 */
@Composable
fun ShutterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    progress: Float? = null,
    /** Incremented by the caller on each accepted press; drives the pulse. */
    pressCount: Int = 0,
) {
    // The disc dips and recovers on press. Without this a burst of ten frames gave
    // no visual acknowledgement at all, which reads as a dead button.
    val press = remember { Animatable(1f) }
    LaunchedEffect(pressCount) {
        if (pressCount == 0) return@LaunchedEffect
        press.snapTo(0.86f)
        press.animateTo(1f, tween(durationMillis = 120))
    }

    Box(
        modifier = modifier
            .size(74.dp)
            .clip(CircleShape)
            .border(
                width = 3.dp,
                color = if (enabled) BurstColors.ShutterRing else BurstColors.Divider,
                shape = CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .graphicsLayer {
                    scaleX = press.value
                    scaleY = press.value
                }
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> BurstColors.TextDisabled.copy(alpha = 0.5f)
                        // A burst in progress shows amber so the press is
                        // acknowledged even before the first frame lands.
                        progress != null -> BurstColors.Accent
                        else -> BurstColors.Shutter
                    },
                ),
        )
        if (progress != null) {
            BurstProgressRing(progress = progress, modifier = Modifier.size(74.dp))
        }
    }
}

/** Amber arc around the shutter showing burst progress. */
@Composable
private fun BurstProgressRing(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2f
        drawArc(
            color = BurstColors.TextPrimary.copy(alpha = 0.35f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(
                size.width - stroke,
                size.height - stroke,
            ),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = stroke,
                cap = StrokeCap.Round,
            ),
        )
        drawArc(
            color = BurstColors.Accent,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(
                size.width - stroke,
                size.height - stroke,
            ),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = stroke,
                cap = StrokeCap.Round,
            ),
        )
    }
}

/** Circular icon button used for flip-camera and the corner actions. */
@Composable
fun CircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = BurstColors.Surface.copy(alpha = 0.85f),
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (enabled) background else background.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Horizontal row of mode labels. */
@Composable
fun ModeBar(
    modes: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabledModes: Set<String> = modes.toSet(),
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        modes.forEach { mode ->
            ModeTab(
                label = mode,
                selected = mode == selected,
                onClick = { onSelect(mode) },
                enabled = mode in enabledModes,
            )
        }
    }
}
