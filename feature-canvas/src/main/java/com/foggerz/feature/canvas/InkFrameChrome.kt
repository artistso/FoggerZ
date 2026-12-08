package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * InkFrame chrome, native: the theme-world atmosphere (horizon, rays, grain,
 * vignette — the web `#bg/#rays/#grain/#vignette` stack in its binding order)
 * and the InkFrame line glyphs. Ported from artistso/inkframesv5 (web
 * index.html + the native GlassHorizonThemeWorld) for the parity pass.
 */
object InkAtmosphere {
    /** Web horizon stop positions: 0 / 14 / 38 / 64 / 86 / 100 %. */
    val horizonStops = floatArrayOf(0f, 0.14f, 0.38f, 0.64f, 0.86f, 1f)

    /** Web `#rays`: conic from 200° at 50% 0%: (start, peak, end) offsets in degrees + peak alpha. */
    data class Ray(val start: Float, val peak: Float, val end: Float, val alpha: Float)
    val rays = listOf(
        Ray(0f, 12f, 16f, 0.35f),
        Ray(28f, 32f, 36f, 0.22f),
        Ray(52f, 56f, 60f, 0.30f),
    )
    const val RAY_FROM_DEG = 200f
    const val RAY_LAYER_ALPHA = 0.42f
}

/** The full InkFrame atmosphere behind everything (never over the paper). */
fun DrawScope.drawInkAtmosphere(palette: GlassPalette) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    // 1. Horizon: radial-gradient(120% 82% at 50% -12%, stops...) — an
    //    ellipse, drawn as a circle of radius 1.2w squashed to 0.82h.
    val cx = w * 0.5f
    val cy = -h * 0.12f
    val rx = w * 1.2f
    val ry = h * 0.82f
    val stops = palette.horizon
    val colorStops = Array(stops.size) { i -> InkAtmosphere.horizonStops[i.coerceAtMost(5)] to stops[i] }
    drawRect(stops.last())
    scale(1f, ry / rx, pivot = Offset(cx, cy)) {
        drawCircle(
            Brush.radialGradient(*colorStops, center = Offset(cx, cy), radius = rx),
            radius = rx * 1.6f,
            center = Offset(cx, cy),
        )
    }
    // 2. Rays: thin conic wedges from the top centre, screen-blended at 42 %.
    val origin = Offset(cx, 0f)
    val reach = maxOf(w, h) * 2f
    for (ray in InkAtmosphere.rays) {
        var a = ray.start
        while (a < ray.end) {
            val mid = a + 0.5f
            val t = if (mid <= ray.peak) (mid - ray.start) / (ray.peak - ray.start) else 1f - (mid - ray.peak) / (ray.end - ray.peak)
            val alpha = ray.alpha * t.coerceIn(0f, 1f) * InkAtmosphere.RAY_LAYER_ALPHA
            // CSS conic: 0° = up, clockwise. Screen y grows downward.
            fun dir(deg: Float): Offset {
                val r = (InkAtmosphere.RAY_FROM_DEG + deg) / 180f * PI.toFloat()
                return Offset(sin(r), -cos(r))
            }
            val d0 = dir(a)
            val d1 = dir(a + 1f)
            val path = Path().apply {
                moveTo(origin.x, origin.y)
                lineTo(origin.x + d0.x * reach, origin.y + d0.y * reach)
                lineTo(origin.x + d1.x * reach, origin.y + d1.y * reach)
                close()
            }
            drawPath(path, Color.White, alpha = alpha, blendMode = BlendMode.Screen)
            a += 1f
        }
    }
    // 3. Grain: deterministic low-discrepancy specks, overlay ~5 %.
    repeat(720) { i ->
        val x = ((i * 0.61803398875f) % 1f) * w
        val y = ((i * 0.754877666f + 0.173f) % 1f) * h
        val r = when (i % 7) { 0 -> 0.72f; 1, 2 -> 0.48f; else -> 0.30f } * density
        drawCircle(Color.White, r, Offset(x, y), alpha = if (i % 5 == 0) 0.05f else 0.032f, blendMode = BlendMode.Overlay)
    }
    // 4. Vignette: radial-gradient(120% 92% at 50% 42%, transparent 55%, rgba(20,0,14,.55)).
    val vcx = w * 0.5f
    val vcy = h * 0.42f
    val vrx = w * 1.2f * 0.6f
    val vry = h * 0.92f * 0.6f
    scale(1f, vry / vrx, pivot = Offset(vcx, vcy)) {
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                0.55f to Color.Transparent,
                1f to palette.deepShadow.copy(alpha = 0.55f),
                center = Offset(vcx, vcy),
                radius = vrx,
            ),
            radius = vrx * 3f,
            center = Offset(vcx, vcy),
        )
    }
}

private val glyphPathCache = HashMap<String, Path>()

private fun glyphPath(d: String): Path = glyphPathCache.getOrPut(d) {
    PathParser().parsePathString(d).toPath()
}

/**
 * Draws InkFrame glyph [name] centred at [center], [sizePx] across (the
 * 24-unit viewBox scaled), white line work with a soft drop shadow.
 * Returns false when the glyph is unknown.
 */
fun DrawScope.drawInkGlyph(
    name: String,
    center: Offset,
    sizePx: Float,
    tint: Color = Color.White,
    alpha: Float = 1f,
): Boolean {
    val parts = InkGlyphs.all[name] ?: return false
    val s = sizePx / 24f
    val left = center.x - sizePx / 2f
    val top = center.y - sizePx / 2f
    for (shadow in listOf(true, false)) {
        translate(left, top + if (shadow) 1.dp.toPx() else 0f) {
            scale(s, s, pivot = Offset.Zero) {
                for (p in parts) {
                    val path = glyphPath(p.d)
                    val base = if (p.color != 0L) Color(p.color.toInt()) else tint
                    val a = alpha * (if (p.soft) 0.5f else 1f) * (if (shadow) 0.45f else 1f)
                    val col = if (shadow) Color.Black else base
                    translate(0f, p.dy) {
                        if (p.fill) {
                            drawPath(path, col, alpha = a, style = Fill)
                        } else {
                            drawPath(
                                path, col, alpha = a,
                                style = Stroke(
                                    width = p.strokeWidth * density * (if (shadow) 1.6f else 1f) / s.coerceAtLeast(0.01f),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                    pathEffect = if (p.dash > 0f) PathEffect.dashPathEffect(floatArrayOf(p.dash, p.dash * 0.67f)) else null,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
    return true
}

/** A standalone glyph (24-unit viewBox) at [size]. */
@Composable
fun InkGlyph(name: String, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = Color.White, alpha: Float = 1f) {
    Canvas(modifier.size(size)) { drawInkGlyph(name, center, this.size.minDimension, tint, alpha) }
}
