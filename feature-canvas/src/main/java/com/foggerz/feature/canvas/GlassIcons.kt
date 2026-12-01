package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.foggerz.core.model.ColorScience
import kotlin.math.cos
import kotlin.math.sin

/**
 * Iconography mined from Steven's Glass Horizon board, redrawn natively
 * (vector, theme-reactive) rather than cropped from the image:
 * the Horizon mark from Project Identity, and the Lighting Sources row —
 * Practical Sun, Pink Rim Lighting, Highlight Tone, Skin Tones — plus the
 * Concept Color Selector donut.
 */

private fun com.foggerz.core.model.RgbaColor.cc(): Color = Color(r, g, b, a)

/** The Horizon mark: a ring with the horizon curve sweeping its lower third. */
@Composable
fun HorizonMark(palette: GlassPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension / 2f * 0.92f
        drawCircle(palette.rose, radius = r, center = Offset(cx, cy), style = Stroke(width = r * 0.07f))
        drawCircle(palette.accent, radius = r * 0.80f, center = Offset(cx, cy), style = Stroke(width = r * 0.045f))
        val horizon = Path().apply {
            moveTo(cx - r * 0.98f, cy + r * 0.28f)
            cubicTo(cx - r * 0.4f, cy - r * 0.05f, cx + r * 0.4f, cy + r * 0.62f, cx + r * 0.98f, cy + r * 0.28f)
        }
        drawPath(horizon, palette.blush, style = Stroke(width = r * 0.06f, cap = StrokeCap.Round))
        val under = Path().apply {
            moveTo(cx - r * 0.8f, cy + r * 0.52f)
            cubicTo(cx - r * 0.3f, cy + r * 0.3f, cx + r * 0.3f, cy + r * 0.75f, cx + r * 0.8f, cy + r * 0.52f)
        }
        drawPath(under, palette.accent.copy(alpha = 0.7f), style = Stroke(width = r * 0.045f, cap = StrokeCap.Round))
    }
}

/** Practical Sun: disc with triangular rays and God-ray streaks trailing at 15 degrees. */
@Composable
fun PracticalSunIcon(palette: GlassPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width * 0.58f
        val cy = size.height * 0.42f
        val r = size.minDimension * 0.20f
        // Rays.
        for (i in 0 until 8) {
            val a = (i / 8.0) * Math.PI * 2 + 0.4
            val x1 = cx + cos(a).toFloat() * r * 1.25f
            val y1 = cy + sin(a).toFloat() * r * 1.25f
            val x2 = cx + cos(a).toFloat() * r * 1.85f
            val y2 = cy + sin(a).toFloat() * r * 1.85f
            drawLine(palette.rose, Offset(x1, y1), Offset(x2, y2), strokeWidth = r * 0.22f, cap = StrokeCap.Round)
        }
        drawCircle(
            Brush.radialGradient(listOf(palette.blush, palette.rose, palette.accent)),
            radius = r, center = Offset(cx, cy),
        )
        // God-ray streaks trailing down-left at the board's 15-degree angle.
        val tilt = Math.toRadians(15.0)
        for (k in 0 until 3) {
            val sx = cx - r * (1.1f + k * 0.28f)
            val sy = cy + r * (0.9f + k * 0.34f)
            val len = r * (1.5f - k * 0.3f)
            drawLine(
                palette.blush.copy(alpha = 0.75f - k * 0.18f),
                Offset(sx, sy),
                Offset(sx - (cos(tilt) * len).toFloat(), sy + (sin(tilt) * len).toFloat()),
                strokeWidth = r * 0.13f, cap = StrokeCap.Round,
            )
        }
    }
}

/** Pink Rim Lighting: a head-and-shoulders silhouette caught by a rim of light. */
@Composable
fun RimLightIcon(palette: GlassPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension / 2f * 0.94f
        drawCircle(palette.deepBg.copy(alpha = 0.85f), radius = r, center = Offset(cx, cy))
        drawCircle(palette.accent, radius = r, center = Offset(cx, cy), style = Stroke(width = r * 0.05f))
        // Silhouette.
        val headR = r * 0.30f
        val headC = Offset(cx - r * 0.05f, cy - r * 0.28f)
        drawCircle(palette.violet, radius = headR, center = headC)
        val shoulders = Path().apply {
            moveTo(cx - r * 0.62f, cy + r * 0.95f)
            cubicTo(cx - r * 0.55f, cy + r * 0.30f, cx - r * 0.2f, cy + r * 0.18f, cx, cy + r * 0.16f)
            cubicTo(cx + r * 0.35f, cy + r * 0.18f, cx + r * 0.58f, cy + r * 0.35f, cx + r * 0.62f, cy + r * 0.95f)
            close()
        }
        drawPath(shoulders, palette.violet)
        // The rim: bright arcs on the light side of head and shoulder.
        drawArc(palette.blush, startAngle = -95f, sweepAngle = 130f, useCenter = false,
            topLeft = Offset(headC.x - headR, headC.y - headR), size = Size(headR * 2, headR * 2),
            style = Stroke(width = r * 0.07f, cap = StrokeCap.Round))
        drawArc(palette.rose, startAngle = -40f, sweepAngle = 105f, useCenter = false,
            topLeft = Offset(cx - r * 0.66f, cy - r * 0.02f), size = Size(r * 1.32f, r * 1.05f),
            style = Stroke(width = r * 0.06f, cap = StrokeCap.Round))
    }
}

/** Highlight Tone: the blush-white orb at maximum intensity. */
@Composable
fun HighlightOrbIcon(palette: GlassPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f * 0.92f
        drawCircle(Brush.radialGradient(listOf(Color.White, palette.blush, palette.rose.copy(alpha = 0.25f), Color.Transparent), center = c, radius = r), radius = r, center = c)
    }
}

/** Skin Tones: the warm amber sphere, internal glow. */
@Composable
fun SkinOrbIcon(palette: GlassPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f * 0.92f
        val amber = Color(1f, 0.72f, 0.42f)
        val deep = Color(0.55f, 0.25f, 0.08f)
        drawCircle(
            Brush.radialGradient(listOf(palette.blush, amber, deep), center = Offset(c.x - r * 0.35f, c.y - r * 0.35f), radius = r * 1.5f),
            radius = r, center = c,
        )
    }
}

/** The Concept Color Selector: four value quadrants around a violet core. */
@Composable
fun ConceptDonutIcon(modifier: Modifier = Modifier) {
    val shadow = ColorScience.DEEP_MAGENTA.cc()
    val rose = ColorScience.ROSE_QUARTZ.cc()
    val blush = ColorScience.BLUSH_WHITE.cc()
    val violet = ColorScience.DEEP_VIOLET.cc()
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f * 0.95f
        val ring = r * 0.34f
        val mid = r - ring / 2f
        val stroke = Stroke(width = ring)
        drawArc(shadow, -90f, 90f, false, Offset(c.x - mid, c.y - mid), Size(mid * 2, mid * 2), style = stroke)
        drawArc(rose, 0f, 90f, false, Offset(c.x - mid, c.y - mid), Size(mid * 2, mid * 2), style = stroke)
        drawArc(blush, 90f, 90f, false, Offset(c.x - mid, c.y - mid), Size(mid * 2, mid * 2), style = stroke)
        drawArc(violet, 180f, 90f, false, Offset(c.x - mid, c.y - mid), Size(mid * 2, mid * 2), style = stroke)
        drawCircle(violet, radius = r * 0.30f, center = c)
    }
}
