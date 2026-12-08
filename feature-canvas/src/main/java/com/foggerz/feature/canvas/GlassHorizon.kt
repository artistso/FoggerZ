package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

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
    /** God-ray haze tint (upper-left light source of the Glass Horizon poster). */
    val haze: Color = rose,
) {
    // Poster tokens ("The Glass Horizon", Steven 2026-12-04): the four-tone
    // ramp every surface is lit from. Aliases onto the web tokens so the
    // BLUE / GRAPHITE sets map through the same roles.
    /** Shadows — Deep Magenta #880057 on ROSE. */
    val shadow: Color get() = accentDeep
    /** Midtones — Rose Quartz #F7CAC9 on ROSE (the web --rose token; the poster's garbled value reads ~#F7C8C5). */
    val midtone: Color get() = rose
    /** Highlights — Blush White #FFF0F3 on ROSE. */
    val highlight: Color get() = blush
    /** Deep shadow — Forbidden Deep Violet #1A001A on ROSE. */
    val deepShadow: Color get() = deepBg

    val rim: Color get() = blush.copy(alpha = 0.6f)
    /** Lit rim: bright where the upper-left light hits, falling to a faint edge. */
    val rimLight: Brush
        get() = Brush.linearGradient(
            0f to highlight.copy(alpha = 0.95f),
            0.35f to highlight.copy(alpha = 0.45f),
            1f to midtone.copy(alpha = 0.18f),
        )
    val backdropBrush: Brush
        get() = Brush.linearGradient(
            0f to shadow,
            0.45f to violet,
            1f to deepShadow,
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
        )
    val glassBrush: Brush
        get() = Brush.linearGradient(listOf(blush.copy(alpha = 0.20f), blush.copy(alpha = 0.08f)))
    val accentBrush: Brush get() = Brush.linearGradient(listOf(blush, accent))
}

val GlassPalettes: Map<GlassThemeKind, GlassPalette> = mapOf(
    // The web default theme, verbatim tokens = the poster palette.
    GlassThemeKind.ROSE to GlassPalette(
        accent = Color(0xFFBB0037), accentDeep = Color(0xFF880057),
        rose = Color(0xFFF7CAC9), blush = Color(0xFFFFF0F3),
        violet = Color(0xFF2A001A), deepBg = Color(0xFF1A001A),
        haze = Color(0xFFF7CAC9),
    ),
    GlassThemeKind.BLUE to GlassPalette(
        accent = Color(0xFF2E7CD6), accentDeep = Color(0xFF1D4E89),
        rose = Color(0xFFBFD9F2), blush = Color(0xFFEDF4FF),
        violet = Color(0xFF0A1A2A), deepBg = Color(0xFF060D18),
        haze = Color(0xFFBFD9F2),
    ),
    GlassThemeKind.GRAPHITE to GlassPalette(
        accent = Color(0xFF8A8F98), accentDeep = Color(0xFF2C2E34),
        rose = Color(0xFFC9CCD4), blush = Color(0xFFF2F3F5),
        violet = Color(0xFF17181C), deepBg = Color(0xFF0B0B10),
        haze = Color(0xFFE6E8EE),
    ),
)

/**
 * The poster's light: a soft haze bloom and a few god rays falling from the
 * upper left across the backdrop. Drawn behind everything (backdrop only),
 * so it never tints the paper.
 */
fun DrawScope.drawHorizonHaze(palette: GlassPalette) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val origin = Offset(-0.06f * w, -0.10f * h)
    val reach = maxOf(w, h) * 1.05f
    drawRect(
        Brush.radialGradient(
            0f to palette.haze.copy(alpha = 0.34f),
            0.35f to palette.haze.copy(alpha = 0.12f),
            1f to Color.Transparent,
            center = origin,
            radius = reach,
        ),
    )
    // God rays: thin wedges fanning down-right, each fading along its length.
    val rays = listOf(18f to 3.2f, 29f to 2.2f, 41f to 4.0f, 55f to 2.6f, 68f to 1.8f)
    for ((deg, spread) in rays) {
        val a0 = Math.toRadians((deg - spread / 2).toDouble())
        val a1 = Math.toRadians((deg + spread / 2).toDouble())
        val path = Path().apply {
            moveTo(origin.x, origin.y)
            lineTo(origin.x + (reach * 1.4f * kotlin.math.cos(a0)).toFloat(), origin.y + (reach * 1.4f * kotlin.math.sin(a0)).toFloat())
            lineTo(origin.x + (reach * 1.4f * kotlin.math.cos(a1)).toFloat(), origin.y + (reach * 1.4f * kotlin.math.sin(a1)).toFloat())
            close()
        }
        drawPath(
            path,
            Brush.radialGradient(
                0f to palette.haze.copy(alpha = 0.16f),
                0.55f to palette.haze.copy(alpha = 0.05f),
                1f to Color.Transparent,
                center = origin,
                radius = reach * 1.2f,
            ),
        )
    }
}

/**
 * The `#frameGlass` panel: rounded glass frame the canvas sits inside.
 * Glass depth: a deep-shadow underlay so the frame reads as a slab, the
 * glass gradient on top, an upper-left sheen, and a lit rim (bright where
 * the poster's light hits, faint on the far edge).
 */
@Composable
fun GlassPanel(palette: GlassPalette, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.deepShadow.copy(alpha = 0.22f))
            .background(palette.glassBrush)
            .drawBehind {
                // Upper-left sheen: the light source's reflection on the glass.
                drawRect(
                    Brush.radialGradient(
                        0f to palette.highlight.copy(alpha = 0.16f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.12f, 0f),
                        radius = maxOf(size.width, size.height) * 0.55f,
                    ),
                )
                // Inner bottom shade: depth on the side away from the light.
                drawRect(
                    Brush.verticalGradient(
                        0.7f to Color.Transparent,
                        1f to palette.deepShadow.copy(alpha = 0.18f),
                    ),
                )
            }
            .border(1.2.dp, palette.rimLight, shape)
            .padding(10.dp),
    ) {
        content()
    }
}

/**
 * Claims every touch that lands on this element so nothing BENEATH it acts
 * on it. Place it before `clickable`/gesture modifiers: those (inner) see
 * the down first in the Main pass, then this consumes it, so the stage's
 * ring handler (an ancestor, also Main pass) skips the touch and the canvas
 * (a sibling below, Final pass via interop) is never hit. This replaces the
 * hand-maintained geometric "exclusion zones" StudioScreen used to keep in
 * sync with the orb/fan/panel layout — when those drifted (font scale, rail
 * slides, panel sizes), the ring stole taps and its tracking loop consumed
 * the UP, cancelling the orb's or puck's click.
 */
fun Modifier.claimTouches(): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
    }
}

/** A smaller glass card used for orb fan panels (COLOR / FX / Brush Lab…). */
@Composable
fun GlassCard(palette: GlassPalette, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .claimTouches()
            // Depth: a soft drop shadow lifts the card off the stage glass.
            .shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = palette.deepBg, spotColor = palette.deepBg)
            .clip(RoundedCornerShape(18.dp))
            // Deep backing first: at glass-only alpha the panel text washes
            // out over the bright canvas (Steven, run #13: FX panel unreadable).
            // 0.94 (was 0.88): the paper's checker no longer greys half the card.
            .background(palette.deepBg.copy(alpha = 0.94f))
            .background(Brush.verticalGradient(listOf(palette.blush.copy(alpha = 0.24f), palette.blush.copy(alpha = 0.08f))))
            // Top-lit rim: brighter along the top edge, like the orbs.
            .border(1.dp, palette.rimLight, RoundedCornerShape(18.dp))
            .padding(12.dp),
    ) {
        content()
    }
}

/**
 * An edge orb: a glass circle with a label beneath, as on the InkFrame rails.
 * Tapping fires [onClick]; long-press fires [onLongClick] (pin its fan).
 * A pinned orb wears a second white ring. The caller layers the orb's fan
 * over the stage.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OrbButton(
    label: String,
    selected: Boolean,
    palette: GlassPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onDiscPositioned: (LayoutCoordinates) -> Unit = {},
    /** Smaller disc for short stages; the touch target stays >= 48 dp. */
    compact: Boolean = false,
) {
    Column(
        modifier = modifier
            .claimTouches()
            .widthIn(min = 56.dp)
            .heightIn(min = 48.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 42.dp else 54.dp)
                // The fan anchors on this MEASURED disc centre (not on a
                // constant that assumed a label height and rail spacing).
                .onGloballyPositioned(onDiscPositioned)
                .clip(CircleShape)
                .background(palette.deepShadow.copy(alpha = 0.30f))
                .background(if (selected) palette.accentBrush else palette.glassBrush)
                .drawBehind {
                    // Specular highlight from the upper-left light.
                    drawCircle(
                        Brush.radialGradient(
                            0f to palette.highlight.copy(alpha = if (selected) 0.55f else 0.35f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.32f, size.height * 0.26f),
                            radius = size.minDimension * 0.5f,
                        ),
                    )
                }
                .border(if (pinned) 2.5.dp else 1.2.dp, if (pinned) Color.White else Color.Transparent, CircleShape)
                .border(1.2.dp, palette.rimLight, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(if (selected) 12.dp else 9.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else palette.rim),
            )
        }
        Text(
            text = label,
            color = if (selected) Color.White else palette.highlight,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = if (compact) 1.dp else 4.dp),
        )
    }
}

/**
 * One kid in an orb fan. [swatch], when set, draws the disc as a quartered
 * colour disc (THEMES) and moves the label to a caption.
 */
data class FanKid(
    val label: String,
    val selected: Boolean = false,
    val swatch: List<Color>? = null,
    val onClick: () -> Unit,
)

/** Caption width for layout: null when the label fits inside the disc. */
fun FanKid.captionWidth(fontScale: Float = 1f): Float? =
    GestureMath.captionWidth(label, forceCaption = swatch != null, fontScale = fontScale)

enum class FanSide { LEFT, RIGHT }

/**
 * A radial fan of kid pucks arcing away from an edge orb. Geometry comes
 * from [GestureMath.layoutFan] (computed by the caller so the ring can dim
 * the beads under it): collision-aware rings, 10 sp captions, clear of
 * the other orbs and the stage edges. Each kid's disc AND caption are one
 * tap target and claim their touches, so a pick can never fall through.
 *
 * Open/close is a spring: kids fly out from the orb with a short stagger
 * and fold back into it. [visible] drives it; while closing the kids are
 * drawn but no longer take touches.
 */
@Composable
fun OrbFan(
    kids: List<FanKid>,
    pucks: List<GestureMath.Puck>,
    palette: GlassPalette,
    visible: Boolean,
    anchorDp: Offset,
    onKidTap: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        progress.animateTo(
            if (visible) 1f else 0f,
            if (visible) spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
            else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        )
    }
    if (kids.isEmpty() || (!visible && progress.value <= 0.001f)) return
    // Puck fans in Steven's Glass Horizon form: colour discs whose fills
    // cycle the concept colour selector: deep magenta, rose quartz, shadow
    // magenta, blush white, forbidden deep violet (palette tokens, so the
    // blue/graphite themes recolour too).
    val puckColors = listOf(
        palette.accentDeep, palette.rose, palette.accent, palette.blush, palette.violet,
    )
    Box(modifier = modifier.fillMaxSize()) {
        // Faint guide arcs from the orb through each ring (the web build's
        // dotted radiating arcs, as one quiet line per ring).
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val rings = pucks.groupBy { it.ring }
            for ((_, rp) in rings) {
                val r = rp.first().let { kotlin.math.hypot(it.cx - anchorDp.x, it.cy - anchorDp.y) }.dp.toPx() * progress.value
                if (r <= 0f) continue
                drawCircle(
                    palette.highlight.copy(alpha = 0.10f * progress.value),
                    radius = r,
                    center = Offset(anchorDp.x.dp.toPx(), anchorDp.y.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx())),
                    ),
                )
            }
        }
        val n = pucks.size.coerceAtLeast(1)
        for (p in pucks) {
            val kid = kids.getOrNull(p.index) ?: continue
            val fill = puckColors[p.index % puckColors.size]
            val lightPuck = fill == palette.rose || fill == palette.blush
            // Stagger: later kids trail slightly behind the spring.
            val lag = 0.35f * p.index / n
            val t = ((progress.value - lag) / (1f - lag)).coerceIn(0f, 1.2f)
            val dx = (p.cx - anchorDp.x) * (t - 1f)
            val dy = (p.cy - anchorDp.y) * (t - 1f)
            val hit = GestureMath.kidHitRect(p)
            Column(
                modifier = Modifier
                    .offset(x = hit[0].dp, y = hit[1].dp)
                    .width((hit[2] - hit[0]).dp)
                    .graphicsLayer {
                        translationX = dx.dp.toPx()
                        translationY = dy.dp.toPx()
                        val sc = (0.4f + 0.6f * t).coerceAtMost(1.05f)
                        scaleX = sc; scaleY = sc
                        alpha = t.coerceIn(0f, 1f)
                    }
                    .then(
                        if (visible) Modifier.claimTouches().clickable { onKidTap(kid.label); kid.onClick() }
                        // Closing (fold-back) kids still own their touches so a
                        // tap on a fading kid never paints on the canvas.
                        else Modifier.claimTouches(),
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val sw = kid.swatch
                Box(
                    modifier = Modifier
                        .size(p.diameter.dp)
                        .clip(CircleShape)
                        .then(
                            if (sw != null) Modifier.drawBehind {
                                // Quartered theme disc.
                                for (q in 0 until 4) {
                                    drawArc(sw[q % sw.size], startAngle = -90f + q * 90f, sweepAngle = 90f, useCenter = true)
                                }
                            } else Modifier.background(
                                if (kid.selected) palette.accentBrush
                                else Brush.linearGradient(listOf(fill, fill.copy(alpha = 0.78f))),
                            ),
                        )
                        .drawBehind {
                            drawCircle(
                                Brush.radialGradient(
                                    0f to Color.White.copy(alpha = 0.28f),
                                    1f to Color.Transparent,
                                    center = Offset(size.width * 0.32f, size.height * 0.26f),
                                    radius = size.minDimension * 0.45f,
                                ),
                            )
                        }
                        .border(
                            if (kid.selected) 2.5.dp else 1.2.dp,
                            if (kid.selected) Color.White else palette.rim,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!p.caption) {
                        Text(
                            text = kid.label,
                            color = if (lightPuck && !kid.selected) palette.deepShadow else Color.White,
                            fontSize = GestureMath.CAPTION_SP.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (p.caption) {
                    Text(
                        text = kid.label,
                        color = if (kid.selected) Color.White else palette.highlight,
                        fontSize = GestureMath.CAPTION_SP.sp,
                        fontWeight = if (kid.selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            // Legible over bright paper: a deep-shadow pill behind the caption.
                            .background(palette.deepShadow.copy(alpha = 0.55f))
                            .padding(horizontal = 4.dp),
                    )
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.accentBrush else palette.glassBrush)
            .border(1.dp, palette.rim, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.blush,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
        )
      }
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
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(fill, fill.copy(alpha = 0.72f))))
                .drawBehind {
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color.White.copy(alpha = 0.30f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.32f, size.height * 0.26f),
                            radius = size.minDimension * 0.45f,
                        ),
                    )
                }
                .border(
                    if (selected) 2.5.dp else 1.5.dp,
                    if (selected) Color.White else palette.rim,
                    CircleShape,
                ),
        )
        Text(
            text = label,
            color = if (selected) Color.White else palette.highlight,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = 3.dp),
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
    // A centred 120x48 dp handle. It used to be fillMaxWidth(), which
    // stretched the panel's Column across the whole stage: every panel
    // snapped to the left edge (ignoring its TopEnd/BottomEnd anchor) and an
    // invisible full-width strip ate canvas and ring taps.
    Box(
        Modifier
            .size(width = 120.dp, height = 48.dp)
            .claimTouches()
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
                .size(56.dp, 6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(palette.accent.copy(alpha = 0.70f)),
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
    // 48 dp touch target around a 30 dp visual puck.
    Box(
        modifier
            .size(48.dp)
            .claimTouches()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.y)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(palette.deepBg.copy(alpha = 0.85f))
                .border(1.5.dp, palette.accent.copy(alpha = 0.8f), CircleShape),
        ) {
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
