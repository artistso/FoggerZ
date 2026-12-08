package com.foggerz.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.Layer

/**
 * The multi-track exposure sheet (Steven's drag-and-drop timeline, linear
 * form — the radial ring remains the primary instrument; this strip is the
 * multi-timeline view he asked for after surveying the reference apps).
 *
 * One row per layer (top layer first). Cel blocks span their exposure.
 * Gestures:
 * - drag a block horizontally: move the cel (leaves a gap)
 * - drag a block's right edge: stretch/shrink its exposure
 * - drag a row label vertically: reorder the layer
 * - tap any cell: jump there and make that layer active
 */
@Composable
fun SheetStrip(state: StudioState, palette: GlassPalette, onChanged: () -> Unit) {
    val cellW = 26.dp
    val density = LocalDensity.current
    val cellPx = with(density) { cellW.toPx() }
    val scroll = rememberScrollState()
    val frameCount = state.scene.frameCount

    GlassCard(palette, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
        Column(Modifier.padding(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "FRAMES · drag blocks · drag edge = hold · drag name = reorder",
                    color = palette.blush.copy(alpha = 0.82f), fontSize = 10.sp, letterSpacing = 0.4.sp,
                )
            }
            Column(Modifier.horizontalScroll(scroll)) {
                // Frame ruler
                Row(Modifier.padding(start = 68.dp, top = 2.dp)) {
                    for (f in 0 until frameCount) {
                        Box(Modifier.width(cellW).height(12.dp), contentAlignment = Alignment.Center) {
                            if (f % 4 == 0 || f == state.currentFrame) {
                                Text(
                                    "${f + 1}",
                                    color = if (f == state.currentFrame) palette.accent else palette.blush.copy(alpha = 0.55f),
                                    fontSize = 8.sp,
                                )
                            }
                        }
                    }
                }
                // key(layer.id): a row's composable (and its live drag
                // gesture) travels with its layer. Unkeyed, a reorder made
                // mid-drag handed the dragged slot to a different layer,
                // restarting the gesture — reorder died after one step.
                state.scene.layers.reversed().forEachIndexed { displayIndex, layer ->
                    key(layer.id) {
                        SheetRow(state, layer, palette, cellW, cellPx, frameCount, displayIndex, onChanged)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(
    state: StudioState,
    layer: Layer,
    palette: GlassPalette,
    cellW: androidx.compose.ui.unit.Dp,
    cellPx: Float,
    frameCount: Int,
    displayIndex: Int,
    onChanged: () -> Unit,
) {
    val active = layer.id == state.activeLayerId
    var labelDragAcc by remember(layer.id) { mutableStateOf(0f) }
    var labelDragSteps by remember(layer.id) { mutableStateOf(0) }
    val rowH = 30.dp
    Row(
        Modifier.fillMaxWidth().height(rowH).padding(top = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Row label: tap activates; vertical drag reorders.
        Box(
            Modifier.width(64.dp).height(24.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (active) palette.accent.copy(alpha = 0.35f) else palette.blush.copy(alpha = 0.08f))
                .pointerInput(layer.id) {
                    detectTapGestures(onTap = {
                        state.activeLayerId = layer.id
                        onChanged()
                    })
                }
                .pointerInput(layer.id) {
                    detectDragGestures(
                        onDrag = { change, drag ->
                            change.consume()
                            labelDragAcc += drag.y
                            // One step per row pitch (rows are 30.dp; the
                            // old 26.dp step drifted ahead of the finger).
                            val pitch = rowH.toPx()
                            val steps = GestureMath.reorderSteps(labelDragAcc, pitch)
                            if (steps != 0) {
                                repeat(kotlin.math.abs(steps)) {
                                    if (steps < 0) state.moveLayerUp(layer.id) else state.moveLayerDown(layer.id)
                                }
                                labelDragAcc -= steps * pitch
                                labelDragSteps += steps
                                onChanged()
                            }
                        },
                        // One line per reorder drag, on release.
                        onDragEnd = {
                            labelDragAcc = 0f
                            if (labelDragSteps != 0) {
                                state.logEvent("layer reorder: ${layer.name} ${if (labelDragSteps < 0) "up" else "down"} ${kotlin.math.abs(labelDragSteps)} (drag)")
                            }
                            labelDragSteps = 0
                        },
                        onDragCancel = {
                            labelDragAcc = 0f
                            if (labelDragSteps != 0) {
                                state.logEvent("layer reorder: ${layer.name} ${if (labelDragSteps < 0) "up" else "down"} ${kotlin.math.abs(labelDragSteps)} (drag cancelled)")
                            }
                            labelDragSteps = 0
                        },
                    )
                }
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                layer.name.take(9),
                color = if (layer.locked) palette.blush.copy(alpha = 0.55f) else palette.blush,
                fontSize = 9.sp,
            )
        }
        // Track
        Box(
            Modifier.width(cellW * frameCount).height(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.blush.copy(alpha = 0.05f))
                .pointerInput(layer.id, frameCount) {
                    detectTapGestures(onTap = { offset ->
                        val f = (offset.x / cellPx).toInt().coerceIn(0, frameCount - 1)
                        state.activeLayerId = layer.id
                        state.setFrame(f, "sheet tap")
                        onChanged()
                    })
                },
        ) {
            // Current-frame playhead cell
            Box(
                Modifier.offset(x = cellW * state.currentFrame).width(cellW).height(24.dp)
                    .background(palette.accent.copy(alpha = 0.30f)),
            )
            layer.cels.keys.sorted().forEach { start -> key(start) {
                val span = state.exposureSpanOnLayer(layer.id, start)
                CelBlock(
                    state, layer, start, span, palette, cellW, cellPx,
                    linked = state.isLinkedCel(layer.id, start),
                    onToggleLink = {
                        if (state.isLinkedCel(layer.id, start)) state.unlinkCel(layer.id, start)
                        else state.linkCelToPrevious(layer.id, start)
                        onChanged()
                    },
                    onTransfer = { rowsDelta, destFrame ->
                        val displayLayers = state.scene.layers.reversed()
                        val target = displayLayers.getOrNull(displayIndex + rowsDelta)
                        if (target != null && target.id != layer.id) {
                            state.transferCel(layer.id, target.id, start, destFrame)
                        }
                        onChanged()
                    },
                    targetLayerName = { rowsDelta ->
                        state.scene.layers.reversed().getOrNull(displayIndex + rowsDelta)?.name
                    },
                    onChanged = onChanged,
                )
            } }
        }
    }
}

@Composable
private fun CelBlock(
    state: StudioState,
    layer: Layer,
    start: Int,
    span: Int,
    palette: GlassPalette,
    cellW: androidx.compose.ui.unit.Dp,
    cellPx: Float,
    linked: Boolean,
    onToggleLink: () -> Unit,
    onTransfer: (rowsDelta: Int, destFrame: Int) -> Unit,
    targetLayerName: (rowsDelta: Int) -> String?,
    onChanged: () -> Unit,
) {
    var dragX by remember(layer.id, start) { mutableStateOf(0f) }
    var dragY by remember(layer.id, start) { mutableStateOf(0f) }
    var grab by remember(layer.id, start) { mutableStateOf<GestureMath.SheetGrab?>(null) }
    val density = LocalDensity.current
    val rowPx = with(density) { 30.dp.toPx() }
    val frameCount = state.scene.frameCount
    val dragging = grab != null
    val stretch = grab == GestureMath.SheetGrab.STRETCH
    val previewDelta = kotlin.math.round(dragX / cellPx).toInt()
    val shownSpan = if (stretch) (span + previewDelta).coerceAtLeast(1) else span
    val shift = if (dragging && !stretch) dragX else 0f
    val targetFrame = (start + previewDelta).coerceIn(0, frameCount - 1)
    val rows = if (dragging && !stretch) GestureMath.transferRows(dragX, dragY, rowPx) else 0
    val shiftDp = with(density) { shift.toDp() }
    // Callbacks change every recomposition; the gesture coroutine below
    // lives across them, so it must read the CURRENT ones.
    val currentSpan by rememberUpdatedState(span)
    val currentFrameCount by rememberUpdatedState(frameCount)
    val toggleLink by rememberUpdatedState(onToggleLink)
    val transfer by rememberUpdatedState(onTransfer)
    val changed by rememberUpdatedState(onChanged)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    Box(
        Modifier.offset(x = cellW * start + shiftDp)
            .width(cellW * shownSpan - 2.dp)
            .height(24.dp)
            .padding(end = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    dragging -> palette.accent
                    linked -> palette.rose
                    state.currentFrame == start -> palette.accent
                    else -> palette.accentDeep.copy(alpha = 0.85f)
                },
            )
            // ONE gesture detector per block. The old block stacked a
            // long-press detector and a drag detector: a finger that
            // rested before sliding fired the long-press (toggling the cel
            // link) and then dragged too; and move-vs-stretch was decided
            // from the position AFTER touch slop, so rightward drags on
            // short blocks became stretches. Now: the DOWN position picks
            // the grab (edge = stretch), slop before the long-press
            // timeout = drag, a still hold = link toggle, a quick tap =
            // falls through to the track (select frame + layer).
            .pointerInput(layer.id, start) {
                val edgePx = 12.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val mode = GestureMath.sheetGrab(down.position.x, size.width.toFloat(), edgePx)
                    var timedOut = false
                    val slop = try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        }
                    } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) {
                        timedOut = true
                        null
                    }
                    if (timedOut) {
                        // Still hold: toggle the link, swallow the rest of the press.
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        toggleLink()
                        do {
                            val ev = awaitPointerEvent()
                            ev.changes.forEach { it.consume() }
                        } while (ev.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    if (slop == null) return@awaitEachGesture // a tap: the track handles it
                    grab = mode
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    dragX = slop.position.x - down.position.x
                    dragY = slop.position.y - down.position.y
                    val completed = drag(slop.id) { change ->
                        val d = change.positionChange()
                        dragX += d.x
                        dragY += d.y
                        change.consume()
                    }
                    if (completed) {
                        when (val drop = GestureMath.resolveSheetDrop(
                            mode, start, currentSpan, dragX, dragY, cellPx, rowPx, currentFrameCount,
                        )) {
                            is GestureMath.SheetDrop.Move -> state.moveCelOnLayer(layer.id, start, drop.to)
                            is GestureMath.SheetDrop.Stretch -> state.setExposureOnLayer(layer.id, start, drop.span)
                            is GestureMath.SheetDrop.Transfer -> transfer(drop.rowsDelta, drop.to)
                            GestureMath.SheetDrop.None -> Unit
                        }
                    }
                    grab = null
                    dragX = 0f
                    dragY = 0f
                    changed()
                }
            }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            when {
                // Live readouts: where the cel will land, or its new hold.
                dragging && !stretch && rows != 0 ->
                    "→ ${targetLayerName(rows) ?: "—"} · ${targetFrame + 1}"
                dragging && !stretch -> "${start + 1} → ${targetFrame + 1}"
                dragging && stretch -> "$shownSpan frame${if (shownSpan == 1) "" else "s"} · hold"
                shownSpan > 1 -> "${start + 1} ×$shownSpan"
                else -> "${start + 1}"
            },
            color = if (linked && !dragging) palette.deepBg else Color.White, fontSize = 8.sp,
            maxLines = 1,
        )
    }
}
