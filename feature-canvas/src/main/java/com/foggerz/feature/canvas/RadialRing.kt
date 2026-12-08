package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.ui.geometry.CornerRadius
import com.foggerz.core.common.CanvasShape

/**
 * The radial ring timeline — InkFrame's signature control, geometry verbatim
 * from `web/radial-timeline.js`: frame slots on concentric elliptical rings
 * around the canvas, base radii = canvas half-extent + 20, ring gap 32,
 * capacity from the ellipse circumference at a 31-unit minimum arc (min 12),
 * clockwise from the top, odd rings phase-shifted. One ring is focused
 * (larger slots); ALL RINGS shows every ring. Tapping a slot selects its
 * frame; dragging across slots scrubs.
 */
data class RingSlot(val index: Int, val ring: Int, val x: Float, val y: Float, val rx: Float, val ry: Float)

private fun ellipseCircumference(a: Float, b: Float): Float {
    // Ramanujan's approximation.
    val h = 3 * (a + b) - sqrt((3 * a + b) * (a + 3 * b))
    return (PI * h).toFloat()
}

fun planRingSlots(
    frameCount: Int,
    cx: Float,
    cy: Float,
    baseRx: Float,
    baseRy: Float,
    ringGap: Float = 32f,
    minimumArc: Float = 31f,
): List<RingSlot> {
    if (frameCount <= 0) return emptyList()
    val slots = ArrayList<RingSlot>(frameCount)
    var remaining = frameCount
    var start = 0
    var ring = 0
    while (remaining > 0 && ring <= 12) {
        val rx = baseRx + ring * ringGap
        val ry = baseRy + ring * ringGap
        val capacity = maxOf(12, floor(ellipseCircumference(rx, ry) / maxOf(22f, minimumArc)).toInt())
        val size = minOf(remaining, capacity)
        val phase = (PI / 2 + if (ring % 2 == 1) PI / maxOf(1, size) else 0.0).toFloat()
        for (local in 0 until size) {
            val angle = phase - (local.toFloat() / size) * (2 * PI).toFloat()
            slots.add(
                RingSlot(
                    index = start + local,
                    ring = ring,
                    x = cx + cos(angle) * rx,
                    y = cy + sin(angle) * ry,
                    rx = rx,
                    ry = ry,
                ),
            )
        }
        remaining -= size
        start += size
        ring++
    }
    return slots
}

/** The ring plan for a stage of [sizePx] — shared by the drawing below and
 *  the stage-level touch handler in StudioScreen (the ring itself must NOT
 *  carry pointer input: a full-size pointerInput overlay starves the
 *  AndroidView canvas beneath it of touches). */
/**
 * Extra horizontal inset (dp) of the ring and the canvas view on each side:
 * the orb rails live in this lane, so ring beads never sit under an orb
 * (screenshot review, device report #1: beads 6-8 / 18-20 hid behind the
 * rail orbs and stole their near-miss taps).
 */
const val RING_SIDE_INSET_DP = 60f

fun ringPlanFor(
    sizePx: IntSize,
    frameCount: Int,
    marginPx: Float,
    hugPx: Float,
    gapPx: Float,
    shape: CanvasShape = CanvasShape.CIRCLE,
    sideInsetPx: Float = 0f,
    /** Paper width/height. When > 0 the ring hugs the fitted paper, not the view box. */
    paperAspect: Float = 0f,
): List<RingSlot> {
    if (sizePx.width == 0) return emptyList()
    val cx = sizePx.width / 2f
    val cy = sizePx.height / 2f
    var halfW = (sizePx.width / 2f - marginPx - sideInsetPx).coerceAtLeast(1f)
    var halfH = (sizePx.height / 2f - marginPx).coerceAtLeast(1f)
    if (paperAspect > 0f) {
        if (halfW / halfH > paperAspect) halfW = halfH * paperAspect else halfH = halfW / paperAspect
    }
    val baseRx = halfW + hugPx
    val baseRy = halfH + hugPx
    return if (shape == CanvasShape.SQUARE) {
        planSquareRingSlots(frameCount, cx, cy, baseRx, baseRy, ringGap = gapPx, minimumArc = gapPx)
    } else {
        planRingSlots(
            frameCount = frameCount,
            cx = cx,
            cy = cy,
            baseRx = baseRx,
            baseRy = baseRy,
            ringGap = gapPx,
            minimumArc = gapPx,
        )
    }
}

/**
 * Square counterpart of [planRingSlots]: slots walk the perimeter of a
 * rounded rect (corner radius = ring gap) starting at bottom-centre and
 * moving right/up — the same rotational direction as the ellipse plan — so
 * the ring hugs a square canvas instead of cutting across its corners.
 * RingSlot.rx/ry carry the rect half-extents (used for the guide outline).
 */
fun planSquareRingSlots(
    frameCount: Int,
    cx: Float,
    cy: Float,
    halfW: Float,
    halfH: Float,
    ringGap: Float = 32f,
    minimumArc: Float = 31f,
): List<RingSlot> {
    if (frameCount <= 0) return emptyList()
    val slots = ArrayList<RingSlot>(frameCount)
    var remaining = frameCount
    var start = 0
    var ring = 0
    while (remaining > 0 && ring <= 12) {
        val w = halfW + ring * ringGap
        val h = halfH + ring * ringGap
        val r = minOf(ringGap, w, h)
        // Perimeter segments as (length, pointAt(t in 0..1)).
        val segs = ArrayList<Pair<Float, (Float) -> Offset>>()
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) {
            val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
            if (len > 0f) segs += len to { t: Float -> Offset(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t) }
        }
        fun arc(ccx: Float, ccy: Float, a0: Double, a1: Double) {
            val len = (kotlin.math.abs(a1 - a0) * r).toFloat()
            if (len > 0f) segs += len to { t: Float ->
                val a = a0 + (a1 - a0) * t
                Offset(ccx + (cos(a) * r).toFloat(), ccy + (sin(a) * r).toFloat())
            }
        }
        line(cx, cy + h, cx + (w - r), cy + h)                       // bottom, right half
        arc(cx + (w - r), cy + (h - r), PI / 2, 0.0)                 // bottom-right corner
        line(cx + w, cy + (h - r), cx + w, cy - (h - r))             // right edge, up
        arc(cx + (w - r), cy - (h - r), 0.0, -PI / 2)                // top-right corner
        line(cx + (w - r), cy - h, cx - (w - r), cy - h)             // top edge, left
        arc(cx - (w - r), cy - (h - r), -PI / 2, -PI)                // top-left corner
        line(cx - w, cy - (h - r), cx - w, cy + (h - r))             // left edge, down
        arc(cx - (w - r), cy + (h - r), PI, PI / 2)                  // bottom-left corner
        line(cx - (w - r), cy + h, cx, cy + h)                       // bottom, left half
        val perimeter = segs.sumOf { it.first.toDouble() }.toFloat()
        val capacity = maxOf(12, floor(perimeter / maxOf(22f, minimumArc)).toInt())
        val size = minOf(remaining, capacity)
        for (local in 0 until size) {
            var d = (local.toFloat() / size) * perimeter
            var point = segs.last().second(1f)
            for ((len, at) in segs) {
                if (d <= len) { point = at(if (len == 0f) 0f else d / len); break }
                d -= len
            }
            slots.add(RingSlot(index = start + local, ring = ring, x = point.x, y = point.y, rx = w, ry = h))
        }
        remaining -= size
        start += size
        ring++
    }
    return slots
}

fun focusRingOf(plan: List<RingSlot>, current: Int): Int =
    plan.firstOrNull { it.index == current }?.ring ?: 0

fun visibleSlots(plan: List<RingSlot>, allRings: Boolean, focusRing: Int): List<RingSlot> =
    if (allRings) plan else plan.filter { it.ring == focusRing }

@Composable
fun RadialRing(
    state: StudioState,
    palette: GlassPalette,
    allRings: Boolean,
    shape: CanvasShape = CanvasShape.CIRCLE,
    dragSource: Int = -1,
    dragHover: Int = -1,
    dragSpan: Int = 0,
    /** Footprints (dp) of open fan kids: beads under them dim so the fan reads cleanly. */
    shield: List<GestureMath.Puck> = emptyList(),
    modifier: Modifier = Modifier,
) {
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    val frameCount = state.scene.frameCount
    val current = state.currentFrame
    val celFrames = remember(state.activeLayerId, state.scene) { state.activeLayer.cels.keys }
    val textMeasurer = rememberTextMeasurer()

    // The canvas view sits inside this box with a 40.dp ring-zone margin; the
    // ring hugs the canvas rect: base radii = canvas half-extent + 16.dp.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val marginPx = with(density) { 40.dp.toPx() }
    val hugPx = with(density) { 16.dp.toPx() }
    val gapPx = with(density) { 30.dp.toPx() }
    val sidePx = with(density) { RING_SIDE_INSET_DP.dp.toPx() }
    val aspect = state.project.canvas.widthPx.toFloat() / state.project.canvas.heightPx.coerceAtLeast(1)
    val plan = remember(sizePx, frameCount, marginPx, shape, sidePx, aspect) {
        ringPlanFor(sizePx, frameCount, marginPx, hugPx, gapPx, shape, sidePx, aspect)
    }
    val focusRing = focusRingOf(plan, current)
    val visible = remember(plan, allRings, focusRing) {
        visibleSlots(plan, allRings, focusRing)
    }

    // Pure drawing — NO pointerInput here on purpose (see ringPlanFor).
    Canvas(
        modifier = modifier
            .onSizeChanged { sizePx = it },
    ) {
        if (visible.isEmpty()) return@Canvas
        // Ring guides.
        val rings = visible.distinctBy { it.ring }
        for (slot in rings) {
            if (shape == CanvasShape.SQUARE) {
                drawRoundRect(
                    color = palette.blush.copy(alpha = 0.12f),
                    topLeft = Offset(size.width / 2f - slot.rx, size.height / 2f - slot.ry),
                    size = Size(slot.rx * 2, slot.ry * 2),
                    cornerRadius = CornerRadius(gapPx, gapPx),
                    style = Stroke(width = 1f),
                )
            } else {
                drawOval(
                    color = palette.blush.copy(alpha = 0.12f),
                    topLeft = Offset(size.width / 2f - slot.rx, size.height / 2f - slot.ry),
                    size = Size(slot.rx * 2, slot.ry * 2),
                    style = Stroke(width = 1f),
                )
            }
        }
        val dpPerPx = 1f / 1.dp.toPx()
        for (slot in visible) {
            val dim = shield.isNotEmpty() && GestureMath.underFan(slot.x * dpPerPx, slot.y * dpPerPx, shield)
            val beadAlpha = if (dim) 0.18f else 1f
            val isCurrent = slot.index == current
            val hasCel = celFrames.contains(slot.index)
            val radius = when {
                isCurrent -> 19.dp.toPx()
                slot.ring == focusRing -> 15.dp.toPx()
                else -> 12.dp.toPx()
            }
            val fill = when {
                isCurrent -> palette.accent
                hasCel -> palette.rose.copy(alpha = 0.95f)
                else -> palette.blush.copy(alpha = 0.38f)
            }
            // Glass bead: a soft drop shade away from the light, the fill,
            // then a specular glint from the upper left (poster light).
            drawCircle(
                color = palette.deepShadow.copy(alpha = 0.35f),
                radius = radius + 1.5f,
                center = Offset(slot.x + 1.2f, slot.y + 2f),
                alpha = beadAlpha,
            )
            drawCircle(color = fill, radius = radius, center = Offset(slot.x, slot.y), alpha = beadAlpha)
            drawCircle(
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    0f to androidx.compose.ui.graphics.Color.White.copy(alpha = if (isCurrent) 0.45f else 0.32f),
                    1f to androidx.compose.ui.graphics.Color.Transparent,
                    center = Offset(slot.x - radius * 0.35f, slot.y - radius * 0.4f),
                    radius = radius * 0.8f,
                ),
                radius = radius,
                center = Offset(slot.x, slot.y),
                alpha = beadAlpha,
            )
            if (!isCurrent && !hasCel) {
                drawCircle(
                    color = palette.deepBg.copy(alpha = 0.45f),
                    radius = radius,
                    center = Offset(slot.x, slot.y),
                    alpha = beadAlpha,
                    style = Stroke(width = 1.2f),
                )
            }
            if (isCurrent) {
                drawCircle(
                    color = palette.blush,
                    radius = radius + 2.5f,
                    center = Offset(slot.x, slot.y),
                    alpha = beadAlpha,
                    style = Stroke(width = 2f),
                )
            }
            // Cel-drag previews: source hollowed, hover target ringed white.
            if (dragSource >= 0 && slot.index == dragSource) {
                drawCircle(
                    color = palette.deepBg.copy(alpha = 0.55f),
                    radius = radius,
                    center = Offset(slot.x, slot.y),
                    alpha = beadAlpha,
                )
                drawCircle(
                    color = palette.blush,
                    radius = radius + 4f,
                    center = Offset(slot.x, slot.y),
                    alpha = beadAlpha,
                    style = Stroke(width = 1.5f),
                )
            }
            if (dragSource >= 0 && dragSpan == 0 && slot.index == dragHover && dragHover != dragSource) {
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.White,
                    radius = radius + 5f,
                    center = Offset(slot.x, slot.y),
                    alpha = beadAlpha,
                    style = Stroke(width = 2.5f),
                )
            }
            val label = if (dragSpan >= 1 && slot.index == dragSource) "×$dragSpan" else (slot.index + 1).toString()
            val style = TextStyle(
                color = if (isCurrent) androidx.compose.ui.graphics.Color.White else if (hasCel) palette.deepBg else palette.blush,
                fontSize = if (isCurrent) 13.sp else if (slot.ring == focusRing) 12.sp else 10.sp,
            )
            val layout = textMeasurer.measure(label, style)
            drawText(
                layout,
                topLeft = Offset(slot.x - layout.size.width / 2f, slot.y - layout.size.height / 2f),
                alpha = beadAlpha,
            )
        }
    }
}
