package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Glass Horizon — the InkFrame interface, native. Theme tokens and primitives
 * extracted from Steven's inkframesv5 sources (see
 * ~/workspace/foggerz/GLASS-HORIZON-SPEC-2026-11-29.md): themed backdrop wash,
 * glass panels with a rim highlight, edge orbs that fan out into kid controls,
 * and the radial ring timeline. Every control built from these primitives
 * binds to a real state/engine function — no placeholder chrome.
 *
 * Provenance (Steven, 2026-11-30): Glass Horizon is his original theme — the
 * name came to him directly; the colour pulls and camera effects are built on
 * Christopher Nolan's and Steven Spielberg's cinematic themes; the puck UI is
 * his own creation. It was built first as HTML/TypeScript, then converted —
 * this native Kotlin implementation is the correction of that sequencing.
 */
enum class GlassThemeKind { ROSE, BLUE, GRAPHITE }

data class GlassPalette(
    val accent: Color,
    val accentDeep: Color,
    val rose: Color,
    val blush: Color,
    val violet: Color,
    val deepBg: Color,
) {
    val rim: Color get() = blush.copy(alpha = 0.6f)
    val backdropBrush: Brush get() = Brush.verticalGradient(listOf(violet, accentDeep, deepBg))
    val glassBrush: Brush
        get() = Brush.linearGradient(listOf(blush.copy(alpha = 0.20f), blush.copy(alpha = 0.08f)))
    val accentBrush: Brush get() = Brush.linearGradient(listOf(blush, accent))
}

val GlassPalettes: Map<GlassThemeKind, GlassPalette> = mapOf(
    // The web default theme, verbatim tokens.
    GlassThemeKind.ROSE to GlassPalette(
        accent = Color(0xFFBB0037), accentDeep = Color(0xFF880057),
        rose = Color(0xFFF7CAC9), blush = Color(0xFFFFF0F3),
        violet = Color(0xFF2A001A), deepBg = Color(0xFF1A001A),
    ),
    GlassThemeKind.BLUE to GlassPalette(
        accent = Color(0xFF2E7CD6), accentDeep = Color(0xFF1D4E89),
        rose = Color(0xFFBFD9F2), blush = Color(0xFFEDF4FF),
        violet = Color(0xFF0A1A2A), deepBg = Color(0xFF060D18),
    ),
    GlassThemeKind.GRAPHITE to GlassPalette(
        accent = Color(0xFF8A8F98), accentDeep = Color(0xFF2C2E34),
        rose = Color(0xFFC9CCD4), blush = Color(0xFFF2F3F5),
        violet = Color(0xFF17181C), deepBg = Color(0xFF0B0B10),
    ),
)

/** The `#frameGlass` panel: rounded glass frame the canvas sits inside. */
@Composable
fun GlassPanel(palette: GlassPalette, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(30.dp))
            .background(palette.glassBrush)
            .border(1.dp, palette.rim, RoundedCornerShape(30.dp))
            .padding(10.dp),
    ) {
        content()
    }
}

/** A smaller glass card used for orb fan panels (COLOR / FX / Brush Lab…). */
@Composable
fun GlassCard(palette: GlassPalette, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            // Deep backing first: at glass-only alpha the panel text washes
            // out over the bright canvas (Steven, run #13: FX panel unreadable).
            .background(palette.deepBg.copy(alpha = 0.88f))
            .background(Brush.linearGradient(listOf(palette.blush.copy(alpha = 0.28f), palette.blush.copy(alpha = 0.14f))))
            .border(1.dp, palette.rim, RoundedCornerShape(18.dp))
            .padding(12.dp),
    ) {
        content()
    }
}

/**
 * An edge orb: a glass circle with a label beneath, as on the InkFrame rails.
 * Tapping fires [onClick]; the caller layers the orb's fan over the stage.
 */
@Composable
fun OrbButton(
    label: String,
    selected: Boolean,
    palette: GlassPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(if (selected) palette.accentBrush else palette.glassBrush)
                .border(1.dp, palette.rim, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else palette.rim),
            )
        }
        Text(
            text = label,
            color = palette.blush,
            fontSize = 9.sp,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/** One kid in an orb fan. */
data class FanKid(val label: String, val selected: Boolean = false, val onClick: () -> Unit)

enum class FanSide { LEFT, RIGHT }

/** One placed fan puck: centre (dp, from the stage's top-left) + puck diameter. */
data class FanPuckSpot(val cx: androidx.compose.ui.unit.Dp, val cy: androidx.compose.ui.unit.Dp, val puck: androidx.compose.ui.unit.Dp, val index: Int)

/**
 * The fan's geometry, shared by [OrbFan] (which draws it) and by
 * StudioScreen's ring gesture handler (which must never eat a tap that
 * lands on a puck or an orb). Two concentric arcs — 5 inner (98.dp radius,
 * 46.dp pucks), the rest outer (156.dp, 50.dp) — Fibonacci counts, spread
 * over 124°, anchored at the orb's centre: x = 27.dp from the stage edge
 * (the orb column is 54.dp wide), y = stage centre + [anchorNudgeY].
 */
fun fanPuckSpots(
    count: Int,
    side: FanSide,
    anchorNudgeY: androidx.compose.ui.unit.Dp,
    stageW: androidx.compose.ui.unit.Dp,
    stageH: androidx.compose.ui.unit.Dp,
): List<FanPuckSpot> {
    if (count <= 0) return emptyList()
    val anchorX = if (side == FanSide.LEFT) 27.dp else stageW - 27.dp
    val anchorY = stageH / 2 + anchorNudgeY
    val dir = if (side == FanSide.LEFT) 1.0 else -1.0
    return List(count) { i ->
        val inner = i < 5
        val radius = if (inner) 98.dp else 156.dp
        val puck = if (inner) 46.dp else 50.dp
        val j = if (inner) i else i - 5
        val arcCount = if (inner) minOf(count, 5) else count - 5
        val frac = if (arcCount == 1) 0.5f else j.toFloat() / (arcCount - 1)
        val rad = Math.toRadians(-62.0 + frac * 124.0)
        FanPuckSpot(
            cx = anchorX + radius * (cos(rad) * dir).toFloat(),
            cy = anchorY + radius * sin(rad).toFloat(),
            puck = puck,
            index = i,
        )
    }
}

/**
 * A radial fan of kid chips arcing away from an edge orb. LEFT fans open
 * rightward, RIGHT fans open leftward; kids spread over a 124° arc.
 */
@Composable
fun OrbFan(
    kids: List<FanKid>,
    palette: GlassPalette,
    side: FanSide,
    anchorNudgeY: androidx.compose.ui.unit.Dp = 0.dp,
    onKidTap: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (kids.isEmpty()) return
    // Puck fans in Steven's Glass Horizon form: colour discs on two
    // concentric arcs (5 inner, 8 outer — Fibonacci counts), fills cycling
    // the concept colour selector: deep magenta, rose quartz, shadow
    // magenta, blush white, forbidden deep violet (palette tokens, so the
    // blue/graphite themes recolour too). Geometry lives in fanPuckSpots
    // so the gesture layer can agree with the drawing, exactly.
    val puckColors = listOf(
        palette.accentDeep, palette.rose, palette.accent, palette.blush, palette.violet,
    )
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val spots = fanPuckSpots(kids.size, side, anchorNudgeY, maxWidth, maxHeight)
        for (spot in spots) {
            val kid = kids[spot.index]
            val colorIndex = if (spot.index < 5) spot.index else 2 + (spot.index - 5)
            val fill = puckColors[colorIndex % puckColors.size]
            val lightPuck = fill == palette.rose || fill == palette.blush
            Column(
                modifier = Modifier.offset(x = spot.cx - spot.puck / 2, y = spot.cy - spot.puck / 2),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(spot.puck)
                        .clip(CircleShape)
                        .background(
                            if (kid.selected) palette.accentBrush
                            else Brush.linearGradient(listOf(fill, fill.copy(alpha = 0.72f))),
                        )
                        .border(1.5.dp, palette.rim, CircleShape)
                        .clickable { onKidTap(kid.label); kid.onClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (kid.label.length <= 4) {
                        Text(
                            text = kid.label,
                            color = if (lightPuck && !kid.selected) palette.deepBg else Color.White,
                            fontSize = 9.sp,
                        )
                    }
                }
                if (kid.label.length > 4) {
                    Text(text = kid.label, color = palette.blush, fontSize = 8.sp)
                }
            }
        }
    }
}

/** A pill chip for the top bar / bottom bar. */
@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    palette: GlassPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.accentBrush else palette.glassBrush)
            .border(1.dp, palette.rim, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.blush,
            fontSize = 11.sp,
        )
    }
}

/**
 * A control in Steven's puck form (from his Glass Horizon concept sheet):
 * a colourised disc — fills cycle the concept colour selector — with its
 * label as a caption underneath. Used for the top/bottom bar controls and
 * fan-style option pickers; [index] picks the puck's colour so a row of
 * controls reads as a colour sequence.
 */
@Composable
fun PuckChip(
    label: String,
    selected: Boolean,
    palette: GlassPalette,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fills = listOf(
        palette.accentDeep, palette.rose, palette.accent, palette.blush, palette.violet,
    )
    val fill = fills[((index % fills.size) + fills.size) % fills.size]
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(fill, fill.copy(alpha = 0.72f))))
                .border(
                    if (selected) 2.5.dp else 1.5.dp,
                    if (selected) Color.White else palette.rim,
                    CircleShape,
                ),
        )
        Text(
            text = label,
            color = if (selected) Color.White else palette.blush,
            fontSize = 8.sp,
            maxLines = 1,
        )
    }
}

/** A labeled slider row in glass style. */
@Composable
fun GlassSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: GlassPalette,
    onChange: (Float) -> Unit,
    format: (Float) -> String = { "%.0f".format(it) },
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = palette.blush, fontSize = 11.sp, modifier = Modifier.size(width = 86.dp, height = 16.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.rose,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.blush.copy(alpha = 0.25f),
            ),
            modifier = Modifier.weight(1f),
        )
        Text(format(value), color = palette.rose, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * Drag handle for a floating panel: a slim strip with a centre pill.
 * Dragging it moves the whole panel — the caller applies the offset and
 * persists it. (Movable UI, Steven 2026-12-03.)
 */
@Composable
fun PanelGrip(
    palette: GlassPalette,
    onDrag: (IntOffset) -> Unit,
    onDragEnd: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(20.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, dragAmount ->
                    change.consume()
                    onDrag(IntOffset(dragAmount.x.roundToInt(), dragAmount.y.roundToInt()))
                }
            },
    ) {
        Box(
            Modifier
                .align(Alignment.Center)
                .size(48.dp, 6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(palette.accent.copy(alpha = 0.55f)),
        )
    }
}

/**
 * Drag grip for an orb rail: a small dotted puck that sits above the orb
 * column. Dragging it slides the whole rail vertically; the fans and the
 * stage hit zones follow because they all read the same rail offset.
 */
@Composable
fun RailGrip(
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Box(
        modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(palette.deepBg.copy(alpha = 0.85f))
            .border(1.5.dp, palette.accent.copy(alpha = 0.8f), CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.y)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = 1.6.dp.toPx()
            val gap = 5.dp.toPx()
            for (dy in listOf(-gap, 0f, gap)) {
                drawCircle(palette.rose, r, Offset(cx, cy + dy))
            }
        }
    }
}
