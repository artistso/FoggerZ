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
/**
 * The eight InkFrame theme worlds (web `themes[]`, inkframesv5 index.html):
 * ROSE = "Glass Horizon" (default), BLUE = "Sapphire", GRAPHITE = "Graphite"
 * keep their FoggerZ enum names so saved prefs and tests carry over.
 */
enum class GlassThemeKind(val title: String) {
    ROSE("Glass Horizon"),
    AURORA("Aurora"),
    BLUE("Sapphire"),
    EMBER("Ember"),
    AMETHYST("Amethyst"),
    GRAPHITE("Graphite"),
    GOLD_DUSK("Gold Dusk"),
    MINT("Mint Glass"),
}

data class GlassPalette(
    val accent: Color,
    val accentDeep: Color,
    val rose: Color,
    val blush: Color,
    val violet: Color,
    val deepBg: Color,
    /** God-ray haze tint (upper-left light source of the Glass Horizon poster). */
    val haze: Color = rose,
    /** The theme's horizon: six radial stops at 0/14/38/64/86/100 % (web --bg). */
    val horizon: List<Color> = listOf(blush, rose, accent, accentDeep, violet, deepBg),
    /** The theme's eight COLOR-fan swatches (web `sw`). */
    val swatches: List<Color> = listOf(accent, accentDeep, rose, blush, violet),
) {
    // Poster tokens ("The Glass Horizon", Steven 2026-12-04): the four-tone
    // ramp every surface is lit from. Aliases onto the web tokens so every
    // theme world maps through the same roles.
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
    /** Web `.glass`: 160° gradient glass-strong (rose 20 %) -> glass (rose 12 %). */
    val glassBrush: Brush
        get() = Brush.linearGradient(listOf(rose.copy(alpha = 0.26f), rose.copy(alpha = 0.12f)))
    val accentBrush: Brush get() = Brush.linearGradient(listOf(blush, accent))
}

private fun c(hex: Long) = Color(hex or 0xFF000000)
private fun world(
    a: Long, d: Long, rose: Long, blush: Long, v: Long, deep: Long,
    horizon: List<Long>, sw: List<Long>,
) = GlassPalette(
    accent = c(a), accentDeep = c(d), rose = c(rose), blush = c(blush), violet = c(v), deepBg = c(deep),
    haze = c(rose), horizon = horizon.map(::c), swatches = sw.map(::c),
)

/** Verbatim InkFrame theme tokens (a, d, rose, blush, v, bg stops, sw). */
val GlassPalettes: Map<GlassThemeKind, GlassPalette> = mapOf(
    GlassThemeKind.ROSE to world(
        0xBB0037, 0x880057, 0xF7CAC9, 0xFFF0F3, 0x2A001A, 0x1A001A,
        listOf(0xFFD9E2, 0xF7CAC9, 0xD77FA0, 0xA52766, 0x4D0A33, 0x1A001A),
        listOf(0xBB0037, 0x880057, 0xF7CAC9, 0xFFF0F3, 0x2A001A, 0xD77FA0, 0xA52766, 0x7A1746),
    ),
    GlassThemeKind.AURORA to world(
        0x1F9C6B, 0x0F5C45, 0xBFE9D6, 0xEAFFF6, 0x04211A, 0x04211A,
        listOf(0xD8FFF0, 0xBFE9D6, 0x5FC79B, 0x1F9C6B, 0x0C4A37, 0x04211A),
        listOf(0x1F9C6B, 0x0F5C45, 0xBFE9D6, 0xEAFFF6, 0x04211A, 0x57C79B, 0x127A55, 0x0A3A2B),
    ),
    GlassThemeKind.BLUE to world(
        0x2F6DF2, 0x14367A, 0xBCD2FF, 0xEEF4FF, 0x050A24, 0x050A24,
        listOf(0xDBE7FF, 0xBCD2FF, 0x6F9BF5, 0x2F6DF2, 0x15306E, 0x050A24),
        listOf(0x2F6DF2, 0x14367A, 0xBCD2FF, 0xEEF4FF, 0x050A24, 0x5B8AF5, 0x1D4AA8, 0x0C1C4A),
    ),
    GlassThemeKind.EMBER to world(
        0xE3552B, 0x8A2410, 0xFFCDAB, 0xFFF0E6, 0x2A0A04, 0x2A0A04,
        listOf(0xFFE2CF, 0xFFCDAB, 0xF2864F, 0xE3552B, 0x6E1C0A, 0x2A0A04),
        listOf(0xE3552B, 0x8A2410, 0xFFCDAB, 0xFFF0E6, 0x2A0A04, 0xF2864F, 0xB53A17, 0x5C1606),
    ),
    GlassThemeKind.AMETHYST to world(
        0x8E44C0, 0x4D1F70, 0xE3C9F7, 0xF7EEFF, 0x1A0428, 0x1A0428,
        listOf(0xF0DDFF, 0xE3C9F7, 0xB06FE0, 0x8E44C0, 0x3C1758, 0x1A0428),
        listOf(0x8E44C0, 0x4D1F70, 0xE3C9F7, 0xF7EEFF, 0x1A0428, 0xB06FE0, 0x6A2E96, 0x34114E),
    ),
    GlassThemeKind.GRAPHITE to world(
        0x8A8F99, 0x4A4F57, 0xCFD4DC, 0xF2F4F7, 0x15171C, 0x15171C,
        listOf(0xE7EAEF, 0xCFD4DC, 0x9AA0AA, 0x6F757E, 0x2C2E34, 0x15171C),
        listOf(0x8A8F99, 0x4A4F57, 0xCFD4DC, 0xF2F4F7, 0x15171C, 0xA8ADB6, 0x5E636B, 0x2A2D33),
    ),
    GlassThemeKind.GOLD_DUSK to world(
        0xD9A328, 0x8A6310, 0xF3DCA0, 0xFFF7E3, 0x261A04, 0x261A04,
        listOf(0xFFF1C9, 0xF3DCA0, 0xE0B94E, 0xD9A328, 0x6E4F0C, 0x261A04),
        listOf(0xD9A328, 0x8A6310, 0xF3DCA0, 0xFFF7E3, 0x261A04, 0xE0B94E, 0xA87C18, 0x4E3908),
    ),
    GlassThemeKind.MINT to world(
        0x1FB6A6, 0x0F6B62, 0xB8EFE7, 0xE8FFFB, 0x042320, 0x042320,
        listOf(0xD6FFF8, 0xB8EFE7, 0x5FD6C7, 0x1FB6A6, 0x0C544C, 0x042320),
        listOf(0x1FB6A6, 0x0F6B62, 0xB8EFE7, 0xE8FFFB, 0x042320, 0x5FD6C7, 0x138C80, 0x0A423C),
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
 * InkFrame `.glass` disc surface: 160° glass gradient (or the accent when
 * [on]), the dark optical lens behind the glyph (`.orb::after`), a lit top
 * rim and the 1 px stroke. Shared by orbs, kids and pills.
 */
fun Modifier.inkGlass(
    palette: GlassPalette,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
    on: Boolean = false,
    lens: Boolean = true,
    elevation: androidx.compose.ui.unit.Dp = 10.dp,
): Modifier = this
    .shadow(elevation, shape, ambientColor = Color(0xFF14000E), spotColor = Color(0xFF14000E))
    .clip(shape)
    // backdrop-filter: saturate(150%) over the theme world reads as an
    // accent-tinted pane; a light accent wash stands in for it natively.
    .background(if (on) Color.Transparent else palette.accent.copy(alpha = 0.16f))
    .background(
        if (on) Brush.linearGradient(listOf(palette.accent, palette.accentDeep))
        else Brush.linearGradient(listOf(palette.rose.copy(alpha = 0.34f), palette.rose.copy(alpha = 0.16f))),
    )
    .drawBehind {
        if (lens) {
            drawRect(
                Brush.radialGradient(
                    0f to Color(0x5714000E),
                    0.72f to Color(0x0014000E),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.minDimension * 0.5f,
                ),
            )
        }
        // inset 0 1px 0 var(--rim): the lit upper edge.
        drawRect(
            Brush.verticalGradient(
                0f to palette.highlight.copy(alpha = 0.42f),
                0.10f to Color.Transparent,
            ),
        )
    }
    .border(1.dp, if (on) palette.rim else palette.rose.copy(alpha = 0.40f), shape)

/** Web `--dim`: the label tint (blush pulled toward the rose midtone). */
val GlassPalette.dim: Color
    get() = Color(
        red = blush.red * 0.55f + rose.red * 0.45f,
        green = blush.green * 0.55f + rose.green * 0.45f,
        blue = blush.blue * 0.55f + rose.blue * 0.45f,
    )

/** InkFrame label text: 10 sp, uppercase, .12em tracking, heavy, shadowed. */
@Composable
fun InkLabel(
    text: String,
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    readable: Boolean = false,
    size: androidx.compose.ui.unit.TextUnit = 10.sp,
) {
    Text(
        text = text.uppercase(),
        color = if (selected || readable) palette.highlight else palette.dim,
        fontSize = size,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.2.sp,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        style = androidx.compose.ui.text.TextStyle(
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1.5f), 4f),
        ),
        modifier = modifier.then(
            if (readable) Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x750A000A))
                .border(1.dp, palette.highlight.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
                .padding(horizontal = 7.dp, vertical = 2.dp)
            else Modifier,
        ),
    )
}

/**
 * An edge orb, InkFrame form: a 58 dp glass disc (44 dp compact) with its
 * line glyph and an uppercase label beneath. Tapping fires [onClick];
 * long-press fires [onLongClick] (pin its fan). An open orb glows accent
 * and hides its label (the fan's kids carry the captions); a pinned orb
 * wears a white ring.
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
    glyph: String? = null,
    readable: Boolean = false,
    caption: String = label,
) {
    val disc = if (compact) 44.dp else 58.dp
    Column(
        modifier = modifier
            .claimTouches()
            .widthIn(min = 58.dp)
            .heightIn(min = 48.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(disc)
                // The fan anchors on this MEASURED disc centre.
                .onGloballyPositioned(onDiscPositioned)
                .drawBehind {
                    if (selected) {
                        // .node.open > .orb: 0 0 22px rgba(187,0,55,.5)
                        drawCircle(
                            Brush.radialGradient(
                                0.55f to palette.accent.copy(alpha = 0.5f),
                                1f to Color.Transparent,
                                center = center, radius = size.minDimension * 0.5f + 22.dp.toPx(),
                            ),
                            radius = size.minDimension * 0.5f + 22.dp.toPx(),
                        )
                    }
                }
                .inkGlass(palette, elevation = 12.dp)
                .then(if (pinned) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (glyph != null && InkGlyphs.all.containsKey(glyph)) {
                InkGlyph(glyph, size = if (compact) 21.dp else 26.dp)
            } else {
                Text(label.take(2), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        InkLabel(
            caption, palette, readable = readable,
            modifier = Modifier.padding(top = if (compact) 1.dp else 4.dp)
                .graphicsLayer { alpha = if (selected) 0f else 1f },
        )
    }
}

/** A dial kid's value: dragging the kid up/down (or sideways) steps it. */
data class KidDial(
    val value: Int,
    val min: Int,
    val max: Int,
    val onChange: (Int) -> Unit,
) {
    val fraction: Float get() = if (max <= min) 0f else ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f)
}

/**
 * One kid in an orb fan (InkFrame `.kid`): a 48 dp glass disc with a line
 * [glyph] and a caption. Variants: [dial] (value + gauge ring, drag to
 * change), [solid] (a colour swatch), [swatch] (quartered theme disc),
 * [thumb] (frame thumbnail with a number [badge]). [selected] = `.on`
 * (accent fill). Long-press fires [onLongClick] when set.
 */
data class FanKid(
    val label: String,
    val selected: Boolean = false,
    val swatch: List<Color>? = null,
    val glyph: String? = null,
    val dial: KidDial? = null,
    val solid: Color? = null,
    val thumb: androidx.compose.ui.graphics.ImageBitmap? = null,
    val badge: String? = null,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/** Caption width for layout: every InkFrame kid carries a caption. */
fun FanKid.captionWidth(fontScale: Float = 1f): Float? =
    GestureMath.captionWidth(label, forceCaption = true, fontScale = fontScale)

enum class FanSide { LEFT, RIGHT }

/**
 * A radial fan of InkFrame kids around an orb. Geometry comes from
 * [GestureMath.layoutFan] (computed by the caller so the ring can dim the
 * beads under it). Each kid's disc AND caption are one tap target and
 * claim their touches, so a pick can never fall through.
 *
 * Open/close follows the web `.kid` transition: kids fly out from the orb
 * centre scaling .35 → 1 with a slight overshoot and a short stagger, and
 * fold back into it. Faint dotted spokes join the orb to each kid.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OrbFan(
    kids: List<FanKid>,
    pucks: List<GestureMath.Puck>,
    palette: GlassPalette,
    visible: Boolean,
    anchorDp: Offset,
    onKidTap: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    readable: Boolean = false,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        progress.animateTo(
            if (visible) 1f else 0f,
            if (visible) spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
            else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        )
    }
    if (kids.isEmpty() || (!visible && progress.value <= 0.001f)) return
    Box(modifier = modifier.fillMaxSize()) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val o = Offset(anchorDp.x.dp.toPx(), anchorDp.y.dp.toPx())
            for (p in pucks) {
                val k = Offset(p.cx.dp.toPx(), p.cy.dp.toPx())
                val end = o + (k - o) * progress.value.coerceIn(0f, 1f)
                drawLine(
                    palette.highlight.copy(alpha = 0.34f * progress.value.coerceIn(0f, 1f)),
                    o, end,
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())),
                )
            }
        }
        val n = pucks.size.coerceAtLeast(1)
        for (p in pucks) {
            val kid = kids.getOrNull(p.index) ?: continue
            val lag = 0.30f * p.index / n
            val t = ((progress.value - lag) / (1f - lag)).coerceIn(0f, 1.15f)
            val dx = (p.cx - anchorDp.x) * (t - 1f)
            val dy = (p.cy - anchorDp.y) * (t - 1f)
            val hit = GestureMath.kidHitRect(p)
            val dial = kid.dial
            Column(
                modifier = Modifier
                    .offset(x = hit[0].dp, y = hit[1].dp)
                    .width((hit[2] - hit[0]).dp)
                    .graphicsLayer {
                        translationX = dx.dp.toPx()
                        translationY = dy.dp.toPx()
                        val sc = (0.35f + 0.65f * t).coerceAtMost(1.06f)
                        scaleX = sc; scaleY = sc
                        alpha = t.coerceIn(0f, 1f)
                    }
                    .then(
                        if (!visible) Modifier.claimTouches()
                        else if (dial != null) Modifier.claimTouches().dialDrag(dial)
                        else Modifier.claimTouches().combinedClickable(
                            onClick = { onKidTap(kid.label); kid.onClick() },
                            onLongClick = kid.onLongClick?.let { lc -> { onKidTap(kid.label + " (hold)"); lc() } },
                        ),
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                InkKidDisc(kid, p.diameter.dp, palette)
                InkLabel(
                    kid.label, palette, selected = kid.selected, readable = readable, size = 10.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Vertical/horizontal drag on a dial kid steps its value (one step per 6 dp). */
fun Modifier.dialDrag(dial: KidDial): Modifier = this.pointerInput(dial.min, dial.max) {
    var acc = 0f
    var current = dial.value
    detectDragGestures(
        onDragStart = { acc = 0f; current = dial.value },
        onDrag = { change, drag ->
            change.consume()
            acc += -drag.y + drag.x
            val step = 6.dp.toPx()
            while (acc >= step) { acc -= step; current = (current + 1).coerceAtMost(dial.max); dial.onChange(current) }
            while (acc <= -step) { acc += step; current = (current - 1).coerceAtLeast(dial.min); dial.onChange(current) }
        },
    )
}

/** The kid disc itself (shared by fans and previews). */
@Composable
fun InkKidDisc(kid: FanKid, diameter: androidx.compose.ui.unit.Dp, palette: GlassPalette) {
    val sw = kid.swatch
    val solid = kid.solid
    val thumb = kid.thumb
    val dial = kid.dial
    Box(
        modifier = Modifier
            .size(diameter)
            .then(
                when {
                    sw != null -> Modifier
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(palette.deepShadow.copy(alpha = 0.5f))
                        .drawBehind {
                            // .kid.theme .ring: the theme's colours as a ring.
                            val inset = 4.dp.toPx()
                            for (q in 0 until 4) {
                                drawArc(
                                    sw[q % sw.size], startAngle = -90f + q * 90f, sweepAngle = 90f, useCenter = true,
                                    topLeft = Offset(inset, inset),
                                    size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
                                )
                            }
                        }
                        .border(if (kid.selected) 2.dp else 1.dp, if (kid.selected) palette.blush else palette.rose.copy(alpha = 0.4f), CircleShape)
                    solid != null -> Modifier
                        .shadow(if (kid.selected) 14.dp else 8.dp, CircleShape, spotColor = Color.White)
                        .clip(CircleShape)
                        .background(solid)
                        .border(2.dp, if (kid.selected) palette.blush else Color(0x40FFF0F3), CircleShape)
                    else -> Modifier.inkGlass(palette, on = kid.selected, elevation = 8.dp)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (thumb != null) {
            androidx.compose.foundation.Image(
                thumb, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.padding(3.dp).fillMaxSize().clip(CircleShape),
            )
        }
        if (dial != null) {
            // .kid.dial .ring: conic gauge, accent to p %, faint rose after.
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val sw2 = 4.dp.toPx()
                val inset = sw2 / 2f
                val arcSize = androidx.compose.ui.geometry.Size(size.width - sw2, size.height - sw2)
                drawArc(palette.rose.copy(alpha = 0.16f), -90f, 360f, false, Offset(inset, inset), arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw2))
                drawArc(palette.accent, -90f, 360f * dial.fraction, false, Offset(inset, inset), arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw2))
            }
            Text(dial.value.toString(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        } else if (kid.badge != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (kid.selected) palette.accentDeep else Color(0x7A0A000A))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 4.dp),
            ) { Text(kid.badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold) }
        } else if (sw == null && solid == null && thumb == null) {
            val g = kid.glyph
            if (g != null && InkGlyphs.all.containsKey(g)) {
                InkGlyph(g, size = 21.dp)
            } else {
                Text(kid.label.take(3).uppercase(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
