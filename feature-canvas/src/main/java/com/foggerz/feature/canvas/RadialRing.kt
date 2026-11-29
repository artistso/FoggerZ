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
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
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

@Composable
fun RadialRing(
    state: StudioState,
    palette: GlassPalette,
    allRings: Boolean,
    onFrame: (Int) -> Unit,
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
    val plan = remember(sizePx, frameCount, marginPx) {
        if (sizePx.width == 0) {
            emptyList()
        } else {
            planRingSlots(
                frameCount = frameCount,
                cx = sizePx.width / 2f,
                cy = sizePx.height / 2f,
                baseRx = sizePx.width / 2f - marginPx + hugPx,
                baseRy = sizePx.height / 2f - marginPx + hugPx,
                ringGap = gapPx,
                minimumArc = gapPx,
            )
        }
    }
    val focusRing = plan.firstOrNull { it.index == current }?.ring ?: 0
    val visible = remember(plan, allRings, focusRing) {
        if (allRings) plan else plan.filter { it.ring == focusRing }
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { sizePx = it }
            .pointerInput(visible) {
                val hitRadius = 34.dp.toPx()
                fun nearest(pos: Offset): RingSlot? {
                    var best: RingSlot? = null
                    var bestD = Float.MAX_VALUE
                    for (s in visible) {
                        val dx = s.x - pos.x
                        val dy = s.y - pos.y
                        val d = dx * dx + dy * dy
                        if (d < bestD) {
                            bestD = d
                            best = s
                        }
                    }
                    return if (best != null && bestD <= hitRadius * hitRadius) best else null
                }
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        if (!change.changedToDownIgnoreConsumed()) continue
                        val slot = nearest(change.position) ?: continue // not ours: let the canvas have it
                        change.consume()
                        onFrame(slot.index)
                        // Scrub: follow the drag across slots until release.
                        var up = false
                        while (!up) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (!ch.pressed) {
                                ch.consume()
                                up = true
                            } else if (ch.positionChanged()) {
                                ch.consume()
                                nearest(ch.position)?.let { onFrame(it.index) }
                            }
                        }
                    }
                }
            },
    ) {
        if (visible.isEmpty()) return@Canvas
        // Ring guides.
        val rings = visible.distinctBy { it.ring }
        for (slot in rings) {
            drawOval(
                color = palette.blush.copy(alpha = 0.12f),
                topLeft = Offset(size.width / 2f - slot.rx, size.height / 2f - slot.ry),
                size = Size(slot.rx * 2, slot.ry * 2),
                style = Stroke(width = 1f),
            )
        }
        for (slot in visible) {
            val isCurrent = slot.index == current
            val hasCel = celFrames.contains(slot.index)
            val radius = when {
                isCurrent -> 15.dp.toPx()
                slot.ring == focusRing -> 11.dp.toPx()
                else -> 8.5.dp.toPx()
            }
            val fill = when {
                isCurrent -> palette.accent
                hasCel -> palette.rose.copy(alpha = 0.95f)
                else -> palette.blush.copy(alpha = 0.38f)
            }
            drawCircle(color = fill, radius = radius, center = Offset(slot.x, slot.y))
            if (!isCurrent && !hasCel) {
                drawCircle(
                    color = palette.deepBg.copy(alpha = 0.45f),
                    radius = radius,
                    center = Offset(slot.x, slot.y),
                    style = Stroke(width = 1.2f),
                )
            }
            if (isCurrent) {
                drawCircle(
                    color = palette.blush,
                    radius = radius + 2.5f,
                    center = Offset(slot.x, slot.y),
                    style = Stroke(width = 2f),
                )
            }
            val label = (slot.index + 1).toString()
            val style = TextStyle(
                color = if (isCurrent) androidx.compose.ui.graphics.Color.White else if (hasCel) palette.deepBg else palette.blush,
                fontSize = if (slot.ring == focusRing) 10.sp else 8.sp,
            )
            val layout = textMeasurer.measure(label, style)
            drawText(
                layout,
                topLeft = Offset(slot.x - layout.size.width / 2f, slot.y - layout.size.height / 2f),
            )
        }
    }
}
