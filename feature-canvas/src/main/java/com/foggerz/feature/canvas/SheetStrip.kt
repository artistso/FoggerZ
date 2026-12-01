package com.foggerz.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foggerz.core.model.Layer
import kotlin.math.roundToInt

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
                    color = palette.blush.copy(alpha = 0.55f), fontSize = 9.sp,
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
                state.scene.layers.reversed().forEachIndexed { displayIndex, layer ->
                    SheetRow(state, layer, palette, cellW, cellPx, frameCount, displayIndex, onChanged)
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
                .pointerInput(layer.id, state.scene.layers.size) {
                    detectDragGestures(
                        onDrag = { change, drag ->
                            change.consume()
                            labelDragAcc += drag.y
                            val step = 26.dp.toPx()
                            while (labelDragAcc <= -step) {
                                state.moveLayerUp(layer.id)
                                labelDragAcc += step
                                onChanged()
                            }
                            while (labelDragAcc >= step) {
                                state.moveLayerDown(layer.id)
                                labelDragAcc -= step
                                onChanged()
                            }
                        },
                        onDragEnd = { labelDragAcc = 0f },
                        onDragCancel = { labelDragAcc = 0f },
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
                        state.setFrame(f)
                        onChanged()
                    })
                },
        ) {
            // Current-frame playhead cell
            Box(
                Modifier.offset(x = cellW * state.currentFrame).width(cellW).height(24.dp)
                    .background(palette.accent.copy(alpha = 0.30f)),
            )
            layer.cels.keys.sorted().forEach { start ->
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
                    onChanged = onChanged,
                )
            }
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
    onChanged: () -> Unit,
) {
    var dragAcc by remember(layer.id, start) { mutableStateOf(0f) }
    var dragAccY by remember(layer.id, start) { mutableStateOf(0f) }
    var stretch by remember(layer.id, start) { mutableStateOf(false) }
    var dragging by remember(layer.id, start) { mutableStateOf(false) }
    val previewDelta = (dragAcc / cellPx).roundToInt()
    val shownSpan = if (dragging && stretch) (span + previewDelta).coerceAtLeast(1) else span
    val shift = if (dragging && !stretch) dragAcc else 0f
    val targetFrame = (start + previewDelta).coerceIn(0, state.scene.frameCount - 1)
    val density = LocalDensity.current
    val shiftDp = with(density) { shift.toDp() }

    Box(
        Modifier.offset(x = cellW * start + shiftDp)
            .width(cellW * shownSpan - 2.dp)
            .height(24.dp)
            .padding(end = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    linked -> palette.rose
                    state.currentFrame == start -> palette.accent
                    else -> palette.accentDeep.copy(alpha = 0.85f)
                },
            )
            .pointerInput(layer.id, start) {
                detectTapGestures(onLongPress = { onToggleLink() })
            }
            .pointerInput(layer.id, start, span) {
                detectDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragAcc = 0f
                        dragAccY = 0f
                        stretch = offset.x > size.width - 14.dp.toPx()
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        dragAcc += drag.x
                        dragAccY += drag.y
                    },
                    onDragEnd = {
                        val delta = (dragAcc / cellPx).roundToInt()
                        val rowsDelta = (dragAccY / 30.dp.toPx()).roundToInt()
                        if (!stretch && rowsDelta != 0) {
                            onTransfer(rowsDelta, start + delta)
                        } else if (stretch) {
                            state.setExposureOnLayer(layer.id, start, (span + delta).coerceAtLeast(1))
                        } else if (delta != 0) {
                            state.moveCelOnLayer(layer.id, start, start + delta)
                        }
                        dragging = false
                        dragAcc = 0f
                        dragAccY = 0f
                        onChanged()
                    },
                    onDragCancel = {
                        dragging = false
                        dragAcc = 0f
                        dragAccY = 0f
                    },
                )
            }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            when {
                dragging && !stretch -> "${start + 1} → ${targetFrame + 1}"
                shownSpan > 1 -> "${start + 1} ×$shownSpan"
                else -> "${start + 1}"
            },
            color = if (linked) palette.deepBg else Color.White, fontSize = 8.sp,
        )
    }
}
