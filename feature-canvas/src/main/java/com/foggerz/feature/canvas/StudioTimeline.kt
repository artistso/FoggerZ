package com.foggerz.feature.canvas

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.foggerz.core.model.*
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush as ComposeBrush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures

@Composable
fun FibonacciTimeline(
    state: StudioState,
    onChanged: () -> Unit
) {
    val expanded = state.timelineExpanded
    val alpha by animateFloatAsState(if (expanded) 1f else 0f, label = "alpha")
    val scale by animateFloatAsState(if (expanded) 1f else 0.4f, label = "scale")

    val driftX by animateFloatAsState(if (expanded) 0f else 4f, label = "driftX")
    val driftY by animateFloatAsState(if (expanded) 0f else 4f, label = "driftY")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (expanded) 400.dp else 60.dp)
            .padding(8.dp)
            .offset(x = driftX.dp, y = driftY.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        DonutIconButton(
            icon = Icons.Filled.MoreTime,
            contentDescription = "Timeline",
            active = expanded,
            onClick = { state.timelineExpanded = !state.timelineExpanded }
        )

        if (expanded || alpha > 0f) {
            Box(
                modifier = Modifier
                    .offset(y = (-50).dp)
                    .graphicsLayer(
                        alpha = alpha,
                        scaleX = scale,
                        scaleY = scale,
                        transformOrigin = TransformOrigin(0f, 1f)
                    )
            ) {
                FibonacciSquare(80, 0, 44) {
                    IconButton(onClick = { state.togglePlay() }) {
                        Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White)
                    }
                }

                FibonacciSquare(200, 0, 128) {
                    LayerSquareContent(state, onChanged)
                }

                FibonacciSquare(320, 128, 128, height = 200) {
                    FrameSquareContent(state, onChanged)
                }
            }
        }

        // Gemini shine sweep across the panel each time it opens — the shine
        // is a shared intro effect, not gallery-only (see GeminiShine.kt).
        if (expanded) {
            GeminiShineSweep(active = true)
        }
    }
}

@Composable
fun FibonacciSquare(
    size: Int,
    offsetX: Int,
    offsetY: Int,
    height: Int = size,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .offset(x = offsetX.dp, y = (-offsetY).dp)
            .size(width = size.dp, height = height.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(
                ComposeBrush.verticalGradient(
                    colors = listOf(Color(0xFF1A1A20).copy(alpha = 0.85f), Color(0xFF0A0A0C).copy(alpha = 0.95f))
                )
            )
            .border(1.dp, Color.Cyan.copy(alpha = 0.1f), MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun LayerSquareContent(state: StudioState, onChanged: () -> Unit) {
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 30.dp.toPx() }

    // Fluid drag session: the dragged row follows the finger (translationY)
    // and the reorder commits ONCE on drop, instead of swapping in 20 px
    // steps mid-gesture like the previous implementation.
    var dragLayerId by remember { mutableStateOf<String?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Text("Layers", color = Color.White, fontWeight = FontWeight.ExtraBold)
        state.scene.layers.asReversed().forEach { layer ->
            val active = layer.id == state.activeLayerId
            val isDragged = layer.id == dragLayerId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragged) dragDy else 0f
                        alpha = if (isDragged) 0.92f else 1f
                        scaleX = if (isDragged) 1.03f else 1f
                        scaleY = if (isDragged) 1.03f else 1f
                    }
                    .clip(MaterialTheme.shapes.small)
                    .background(if (active) Color.White.copy(alpha = 0.1f) else Color.Transparent)
                    .pointerInput(layer.id) {
                        detectDragGestures(
                            onDragStart = {
                                dragLayerId = layer.id
                                dragDy = 0f
                                state.activeLayerId = layer.id
                            },
                            onDragEnd = {
                                // Display order is layers reversed: dragging DOWN one
                                // row moves toward index-1 in state.scene.layers.
                                val steps = (dragDy / rowHeightPx).roundToInt()
                                if (steps != 0) {
                                    val layers = state.scene.layers
                                    var idx = layers.indexOfFirst { it.id == layer.id }
                                    val dir = if (steps > 0) -1 else 1
                                    repeat(abs(steps)) {
                                        val next = idx + dir
                                        if (next in layers.indices) {
                                            state.swapLayers(layer.id, layers[next].id)
                                            idx = next
                                        }
                                    }
                                    onChanged()
                                }
                                if (state.altPressed) state.duplicateLayer(layer.id)
                                dragLayerId = null
                                dragDy = 0f
                            },
                            onDragCancel = {
                                dragLayerId = null
                                dragDy = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragDy += dragAmount.y
                            }
                        )
                    }
                    .clickableNoRipple { state.activeLayerId = layer.id; onChanged() }
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.DragHandle, null, tint = if (active) Color.Cyan else Color.Gray, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
                Text(layer.name, color = if (active) Color.White else Color.Gray, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FrameSquareContent(state: StudioState, onChanged: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("Timeline", color = Color.White, modifier = Modifier.padding(4.dp))
        Box(Modifier.weight(1f)) {
            FrameStripForLayer(
                state = state,
                layer = state.activeLayer,
                active = true,
                onFrame = { state.setFrame(it, "timeline"); onChanged() },
                onMoved = onChanged
            )
        }
    }
}

// ─── Donut Icon Button ────────────────────────────────────────────────────────

@Composable
fun DonutIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (active) Color(0xFF00E5FF).copy(alpha = 0.15f)
                else Color.Black.copy(alpha = 0.55f)
            )
            .border(
                width = 1.5.dp,
                color = if (active) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.18f),
                shape = CircleShape,
            )
            .clickableNoRipple(onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(22.dp),
        )
    }
}

// ─── Frame Strip ──────────────────────────────────────────────────────────────

/**
 * Frame strip with fluid drag-and-drop.
 *
 * Dragging a frame that holds a cel starts a reorder session: the cell
 * follows the finger exactly (graphicsLayer translation), the cells between
 * the source and the live target slot glide one cell over with
 * [animateFloatAsState], and the move commits ONCE on drop via
 * [StudioState.moveCel]. Cancelling snaps everything back — no data changed.
 * (The previous implementation called moveCel repeatedly mid-gesture, which
 * re-keyed the cells under the finger and juddered.)
 *
 * Dragging from an empty frame scrubs the playhead instead.
 *
 * Dragging from the right edge (last 8.dp) of the LAST cell of a cel's span
 * edge-stretches the hold instead of moving the cel: the span preview
 * highlights live with an "N frames · hold" label, and the resize commits
 * ONCE on drop via [StudioState.setExposure]; cancelling changes nothing.
 */
@Composable
private fun FrameStripForLayer(
    state: StudioState,
    layer: Layer,
    active: Boolean,
    onFrame: (Int) -> Unit,
    onMoved: () -> Unit,
) {
    val frameCount = state.scene.frameCount
    val currentFrame = state.currentFrame
    // Playback (loop) range: cells outside it render dimmed, its first/last
    // cells carry an accent edge — the same treatment the old StudioScreen
    // FrameStrip gave them, kept when the strip moved here.
    val range = state.scene.playbackRange
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val cellWidthPx = with(density) { 24.dp.toPx() }

    var dragFrame by remember { mutableStateOf<Int?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    // Scrub session (drag started on an empty frame): start frame + travel.
    var scrubStart by remember { mutableStateOf<Int?>(null) }
    var scrubOffsetX by remember { mutableFloatStateOf(0f) }

    // Edge-stretch session (drag from the right edge of a span's last cell):
    // the cel being stretched, its span at drag start, and the finger travel.
    var stretchCelStart by remember { mutableStateOf<Int?>(null) }
    var stretchBaseSpan by remember { mutableStateOf(0) }
    var stretchOffsetX by remember { mutableFloatStateOf(0f) }
    val edgeZonePx = with(density) { 8.dp.toPx() }

    val stretchTargetSpan = stretchCelStart?.let {
        (stretchBaseSpan + (stretchOffsetX / cellWidthPx).roundToInt()).coerceAtLeast(1)
    }

    val dragTarget = dragFrame?.let { f ->
        (f + (dragOffsetX / cellWidthPx).roundToInt()).coerceIn(0, frameCount - 1)
    }

    // Span (in frames) of the cel starting at [celFrame] on this layer.
    fun spanOf(celFrame: Int): Int {
        val next = layer.cels.keys.filter { it > celFrame }.minOrNull()
        return (next ?: frameCount) - celFrame
    }

    // Start frame of the cel whose span covers [cell], or null if blank there.
    fun celStartCovering(cell: Int): Int? = layer.cels.keys.filter { it <= cell }.maxOrNull()

    Box(Modifier.fillMaxSize()) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(scrollState)
    ) {
        for (i in 0 until frameCount) {
            val hasCel = layer.cels.containsKey(i)
            val isCurrent = i == currentFrame
            val inRange = i in range
            val isRangeEdge = i == range.first || i == range.last
            val isDragged = i == dragFrame
            val isTarget = dragTarget != null && i == dragTarget && dragFrame != i
            // Cells covered by the live edge-stretch preview span.
            val stretchFrom = stretchCelStart
            val stretchTo = if (stretchFrom != null) {
                stretchFrom + (stretchTargetSpan ?: stretchBaseSpan) - 1
            } else null
            val isStretchCell = stretchFrom != null && stretchTo != null && i in stretchFrom..stretchTo

            // Cells between source and target glide one cell toward the source.
            // Snapshot the delegated drag state into locals: smart casts do not
            // apply to `by remember` properties inside this when.
            val dragFrom = dragFrame
            val dragTo = dragTarget
            val shiftCells = when {
                dragFrom == null || dragTo == null || isDragged -> 0f
                dragFrom < dragTo && i in (dragFrom + 1)..dragTo -> -1f
                dragFrom > dragTo && i in dragTo until dragFrom -> 1f
                else -> 0f
            }
            val shiftPx by animateFloatAsState(shiftCells * cellWidthPx, label = "cellShift$i")

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 24.dp, height = 40.dp)
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationX = if (isDragged) dragOffsetX else shiftPx
                        alpha = if (isDragged) 0.94f else 1f
                        scaleX = if (isDragged) 1.12f else 1f
                        scaleY = if (isDragged) 1.12f else 1f
                        shadowElevation = if (isDragged) 12f else 0f
                    }
                    .background(
                        when {
                            isDragged     -> Color(0xFF00E5FF).copy(alpha = 0.38f)
                            isStretchCell -> Color(0xFFFFD740).copy(alpha = 0.35f)
                            isTarget  -> Color(0xFF00E5FF).copy(alpha = 0.30f)
                            isCurrent -> Color(0xFF00E5FF).copy(alpha = 0.22f)
                            hasCel    -> Color(0xFF3A3A44)
                            else      -> Color(0xFF1A1A20)
                        }.let { base -> if (inRange) base else base.copy(alpha = base.alpha * 0.4f) }
                    )
                    .border(
                        width = when {
                            isDragged || isTarget || isStretchCell -> 1.dp
                            isRangeEdge -> 2.dp
                            else -> 0.5.dp
                        },
                        color = when {
                            isDragged || isTarget || isCurrent || isStretchCell -> Color(0xFF00E5FF)
                            isRangeEdge -> MaterialTheme.colorScheme.secondary
                            else -> Color.White.copy(alpha = 0.07f)
                        },
                    )
                    .pointerInput(i, layer.id) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val celStart = celStartCovering(i)
                                val isSpanEnd = celStart != null && i == celStart + spanOf(celStart) - 1
                                if (celStart != null && isSpanEnd && offset.x >= cellWidthPx - edgeZonePx) {
                                    // Edge-stretch: a drag from the right edge (last
                                    // 8.dp) of the LAST cell of a cel's span resizes
                                    // that cel's hold instead of moving the cel.
                                    stretchCelStart = celStart
                                    stretchBaseSpan = spanOf(celStart)
                                    stretchOffsetX = 0f
                                } else if (layer.cels.containsKey(i)) {
                                    dragFrame = i
                                    dragOffsetX = 0f
                                } else {
                                    scrubStart = i
                                    scrubOffsetX = 0f
                                    state.beginFrameGesture("timeline", "timeline scrub")
                                    onFrame(i)
                                }
                            },
                            onDrag = { change, delta ->
                                change.consume()
                                when {
                                    stretchCelStart != null -> stretchOffsetX += delta.x
                                    dragFrame == i -> dragOffsetX += delta.x
                                    scrubStart != null -> {
                                        scrubOffsetX += delta.x
                                        val steps = (scrubOffsetX / cellWidthPx).toInt()
                                        if (steps != 0) {
                                            onFrame((scrubStart!! + steps).coerceIn(0, frameCount - 1))
                                        }
                                    }
                                }
                            },
                            onDragEnd = {
                                val stretchStart = stretchCelStart
                                val targetSpan = stretchTargetSpan
                                if (stretchStart != null && targetSpan != null) {
                                    // Commit the edge-stretch ONCE on drop.
                                    if (targetSpan != stretchBaseSpan &&
                                        state.setExposure(stretchStart, targetSpan)
                                    ) {
                                        onMoved()
                                    }
                                } else {
                                    val from = dragFrame
                                    val target = dragTarget
                                    if (from != null && target != null && target != from) {
                                        state.moveCel(from, target)
                                        onMoved()
                                    }
                                }
                                if (scrubStart != null) state.endFrameGesture("timeline")
                                dragFrame = null
                                dragOffsetX = 0f
                                scrubStart = null
                                scrubOffsetX = 0f
                                stretchCelStart = null
                                stretchOffsetX = 0f
                            },
                            onDragCancel = {
                                if (scrubStart != null) state.endFrameGesture("timeline")
                                dragFrame = null
                                dragOffsetX = 0f
                                scrubStart = null
                                scrubOffsetX = 0f
                                stretchCelStart = null
                                stretchOffsetX = 0f
                            }
                        )
                    }
                    .clickableNoRipple { onFrame(i) }
            ) {
                if (hasCel) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (isCurrent) Color(0xFF00E5FF)
                                else Color(0xFF00E5FF).copy(alpha = 0.55f)
                            )
                    )
                }
            }
        }

        // Add-frame button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 24.dp, height = 40.dp)
                .background(Color(0xFF111114))
                .clickableNoRipple { state.insertFrame(); onMoved() }
        ) {
            Icon(
                Icons.Filled.Add, "Add Frame",
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.size(14.dp),
            )
        }
    }

        // Live span label while edge-stretching (top of the strip area).
        if (stretchCelStart != null) {
            Text(
                "${stretchTargetSpan ?: stretchBaseSpan} frames · hold",
                color = Color(0xFFFFD740),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
