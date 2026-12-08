package com.burstpick.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Icons drawn with Canvas instead of a vector library.
 *
 * The reference UI needs about eight glyphs. `material-icons-extended` is a
 * ~10 MB dependency and R8 cannot strip most of it, which is a poor trade for
 * this handful — each of these is more precise than a stock icon anyway, since
 * they match the reference stroke weights.
 */
private const val STROKE = 2.0f

@Composable
fun FlashOffIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bolt = Path().apply {
            moveTo(w * 0.58f, h * 0.10f)
            lineTo(w * 0.34f, h * 0.55f)
            lineTo(w * 0.50f, h * 0.55f)
            lineTo(w * 0.42f, h * 0.90f)
            lineTo(w * 0.68f, h * 0.44f)
            lineTo(w * 0.52f, h * 0.44f)
            close()
        }
        drawPath(bolt, color, style = Stroke(width = w * 0.07f))
        // The slash is what distinguishes "off" from "on"; the bolt alone would
        // be ambiguous at 24dp.
        drawLine(
            color = color,
            start = Offset(w * 0.18f, h * 0.82f),
            end = Offset(w * 0.82f, h * 0.18f),
            strokeWidth = w * 0.07f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun GridIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.055f
        // Two verticals, two horizontals: the rule-of-thirds toggle.
        drawLine(color, Offset(w * 0.33f, 0f), Offset(w * 0.33f, h), sw)
        drawLine(color, Offset(w * 0.67f, 0f), Offset(w * 0.67f, h), sw)
        drawLine(color, Offset(0f, h * 0.33f), Offset(w, h * 0.33f), sw)
        drawLine(color, Offset(0f, h * 0.67f), Offset(w, h * 0.67f), sw)
    }
}

@Composable
fun SettingsGearIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        // Gear approximated by a ring plus eight radial teeth: cheaper and crisper
        // than a path with 40 bezier segments at this size.
        drawCircle(color, radius = r * 0.52f, center = c, style = Stroke(width = r * 0.16f))
        repeat(8) { i ->
            val a = Math.toRadians(i * 45.0)
            val inner = r * 0.62f
            val outer = r * 0.92f
            drawLine(
                color = color,
                start = Offset(c.x + (inner * kotlin.math.cos(a)).toFloat(), c.y + (inner * kotlin.math.sin(a)).toFloat()),
                end = Offset(c.x + (outer * kotlin.math.cos(a)).toFloat(), c.y + (outer * kotlin.math.sin(a)).toFloat()),
                strokeWidth = r * 0.16f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun CloseIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.09f
        drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw, StrokeCap.Round)
    }
}

@Composable
fun FlipCameraIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val sw = r * 0.16f
        // Two opposing arcs with arrowheads: the universal "switch lens" glyph.
        drawArc(
            color = color,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(c.x - r * 0.62f, c.y - r * 0.62f),
            size = Size(r * 1.24f, r * 1.24f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawArc(
            color = color,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(c.x - r * 0.62f, c.y - r * 0.62f),
            size = Size(r * 1.24f, r * 1.24f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        // Arrowheads at the arc ends.
        val head = r * 0.26f
        drawPath(
            Path().apply {
                moveTo(c.x + r * 0.52f, c.y - r * 0.46f)
                lineTo(c.x + r * 0.74f, c.y - r * 0.30f)
                lineTo(c.x + r * 0.46f, c.y - r * 0.20f)
                close()
            },
            color,
        )
        drawPath(
            Path().apply {
                moveTo(c.x - r * 0.52f, c.y + r * 0.46f)
                lineTo(c.x - r * 0.74f, c.y + r * 0.30f)
                lineTo(c.x - r * 0.46f, c.y + r * 0.20f)
                close()
            },
            color,
        )
    }
}

@Composable
fun ChevronRightIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawLine(
            color,
            Offset(w * 0.38f, h * 0.25f),
            Offset(w * 0.65f, h * 0.5f),
            w * 0.09f,
            StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(w * 0.65f, h * 0.5f),
            Offset(w * 0.38f, h * 0.75f),
            w * 0.09f,
            StrokeCap.Round,
        )
    }
}

/** Default icon box: 24dp, the Material glyph size. */
fun Modifier.fillIcon(): Modifier = this.size(24.dp)

@Composable
fun CheckIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.13f
        drawLine(
            color,
            Offset(w * 0.20f, h * 0.52f),
            Offset(w * 0.42f, h * 0.74f),
            sw,
            StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(w * 0.42f, h * 0.74f),
            Offset(w * 0.80f, h * 0.28f),
            sw,
            StrokeCap.Round,
        )
    }
}
