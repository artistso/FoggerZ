package com.foggerz.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * InkFrame top-bar / chrome controls in the Glass Horizon language:
 * the floating pill tray (PLAY · Engine·V2 | Brush Lab · TIMING), the
 * frame's SQUARE chip, the frame-glass corner brackets and side handles,
 * the bottom scrub rail and the capacity badge. Ported from the release
 * web build (inkframesv5 web/index.html + tools/inject-*.mjs).
 */

/** Small glass pill (web `.pill`): uppercase 10 sp, accent when [on]. */
@Composable
fun InkPill(
    label: String,
    on: Boolean,
    palette: GlassPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Box(
        modifier
            .claimTouches()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .inkGlass(palette, RoundedCornerShape(14.dp), on = on, lens = false, elevation = 4.dp)
                .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 6.dp else 8.dp),
        ) {
            Text(
                label.uppercase(),
                color = palette.highlight,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** The Engine·V2 | Brush Lab segmented capsule (release build `#engineTabs`). */
@Composable
fun InkSegmented(
    left: String,
    right: String,
    rightSelected: Boolean,
    palette: GlassPalette,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    compact: Boolean = false,
) {
    Row(
        Modifier
            .claimTouches()
            .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFF14000E), spotColor = Color(0xFF14000E))
            .clip(RoundedCornerShape(18.dp))
            .background(palette.deepShadow.copy(alpha = 0.86f))
            .border(1.dp, palette.rose.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun seg(text: String, sel: Boolean, accent: Boolean, onClick: () -> Unit) {
            Box(
                Modifier
                    .heightIn(min = if (compact) 36.dp else 42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (accent) Brush.linearGradient(listOf(palette.accent, palette.accent.copy(alpha = 0.85f)))
                        else Brush.linearGradient(listOf(palette.accentDeep.copy(alpha = 0.95f), palette.violet)),
                    )
                    .border(if (sel) 1.5.dp else 1.dp, if (sel) palette.highlight.copy(alpha = 0.85f) else palette.rose.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onClick)
                    .padding(horizontal = if (compact) 12.dp else 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, color = Color.White, fontSize = if (compact) 12.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
        seg(left, !rightSelected, accent = true, onClick = onLeft)
        seg(right, rightSelected, accent = false, onClick = onRight)
    }
}

/** The tray the top pills float on (release build: a soft dark capsule). */
@Composable
fun InkTopTray(palette: GlassPalette, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(palette.deepShadow.copy(alpha = 0.32f))
            .border(1.dp, palette.rose.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** The frame's SQUARE / CIRCLE chip (top-right inside the frame glass). */
@Composable
fun InkShapeChip(circle: Boolean, palette: GlassPalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .claimTouches()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .shadow(10.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(palette.deepShadow.copy(alpha = 0.72f))
                .border(1.dp, palette.rose.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.size(9.dp)) {
                if (circle) drawCircle(palette.highlight, style = Stroke(1.2.dp.toPx()))
                else drawRect(palette.highlight, style = Stroke(1.2.dp.toPx()))
            }
            Text(if (circle) "CIRCLE" else "SQUARE", color = palette.highlight, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
        }
    }
}

/**
 * Frame-glass corner brackets and side handles (release build: thin
 * L-brackets just outside each corner, capsule handles mid-left/right).
 * Draw over the frame's bounds; [inset] is how far outside they sit.
 */
@Composable
fun InkFrameBrackets(palette: GlassPalette, modifier: Modifier = Modifier, inset: Dp = 12.dp) {
    Canvas(modifier) {
        val o = inset.toPx()
        val len = 26.dp.toPx()
        val sw = 1.4.dp.toPx()
        val col = palette.highlight.copy(alpha = 0.55f)
        val l = -o; val t = -o; val r = size.width + o; val b = size.height + o
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(col, Offset(x, y), Offset(x + dx * len, y), sw)
            drawLine(col, Offset(x, y), Offset(x, y + dy * len), sw)
        }
        corner(l, t, 1f, 1f); corner(r, t, -1f, 1f); corner(l, b, 1f, -1f); corner(r, b, -1f, -1f)
        // Side handles: small rounded capsules mid-left / mid-right.
        val hw = 8.dp.toPx(); val hh = 44.dp.toPx()
        for (x in listOf(-o * 0.15f - hw / 2f, size.width + o * 0.15f - hw / 2f)) {
            drawRoundRect(
                palette.deepShadow.copy(alpha = 0.35f), Offset(x, size.height / 2f - hh / 2f), Size(hw, hh), CornerRadius(hw / 2f),
            )
            drawRoundRect(
                palette.highlight.copy(alpha = 0.45f), Offset(x, size.height / 2f - hh / 2f), Size(hw, hh), CornerRadius(hw / 2f),
                style = Stroke(1.dp.toPx()),
            )
        }
    }
}

/** The capacity badge under the frame: "count / 120" (web `.frameCapBadge`). */
@Composable
fun InkCapacityBadge(count: Int, max: Int, palette: GlassPalette, modifier: Modifier = Modifier) {
    val warn = count >= max
    Box(
        modifier
            .widthIn(min = 92.dp)
            .shadow(8.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(if (warn) palette.accent.copy(alpha = 0.34f) else Color(0x750A000A))
            .border(1.dp, if (warn) palette.rim else palette.highlight.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("$count / $max", color = palette.highlight, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
    }
}

/**
 * The bottom scrub rail (web `#rail`): a full-width glass track with the
 * playhead bead at the current frame, loop-range handles when a loop
 * range is set, prev/next steppers and an "n / N" readout. Tap or drag
 * anywhere on the track to scrub.
 */
@Composable
fun InkScrubRail(
    current: Int,
    count: Int,
    palette: GlassPalette,
    onScrub: (Int) -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
    loopIn: Int? = null,
    loopOut: Int? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(28.dp)) {
        val n = count.coerceAtLeast(1)
        fun frameAt(x: Float, w: Float): Int = if (n <= 1 || w <= 0f) 0 else ((x / w) * (n - 1) + 0.5f).toInt().coerceIn(0, n - 1)
        Canvas(
            Modifier
                .fillMaxSize()
                .claimTouches()
                .pointerInput(n) {
                    detectTapGestures { p -> onScrub(frameAt(p.x, size.width.toFloat())); onScrubEnd() }
                }
                .pointerInput(n) {
                    detectDragGestures(
                        onDragEnd = onScrubEnd,
                        onDragCancel = onScrubEnd,
                    ) { change, _ ->
                        change.consume()
                        onScrub(frameAt(change.position.x, size.width.toFloat()))
                    }
                },
        ) {
            val h = 10.dp.toPx()
            val y = size.height / 2f
            drawRoundRect(
                Brush.verticalGradient(listOf(palette.rose.copy(alpha = 0.22f), palette.rose.copy(alpha = 0.10f))),
                Offset(0f, y - h / 2f), Size(size.width, h), CornerRadius(h / 2f),
            )
            drawRoundRect(palette.rose.copy(alpha = 0.35f), Offset(0f, y - h / 2f), Size(size.width, h), CornerRadius(h / 2f), style = Stroke(1.dp.toPx()))
            fun xOf(f: Int) = if (n <= 1) size.width / 2f else size.width * f / (n - 1)
            if (loopIn != null && loopOut != null && loopOut > loopIn) {
                val a = xOf(loopIn); val b = xOf(loopOut)
                drawRoundRect(palette.accent.copy(alpha = 0.35f), Offset(a, y - h / 2f), Size(b - a, h), CornerRadius(h / 2f))
                for (x in listOf(a, b)) drawRoundRect(palette.highlight, Offset(x - 2.dp.toPx(), y - 8.dp.toPx()), Size(4.dp.toPx(), 16.dp.toPx()), CornerRadius(2.dp.toPx()))
            }
            // Playhead bead: accent sphere with a lit cap.
            val px = xOf(current)
            val r = 8.dp.toPx()
            drawCircle(palette.accent.copy(alpha = 0.45f), r * 1.9f, Offset(px, y))
            drawCircle(Brush.radialGradient(listOf(palette.blush, palette.accent), center = Offset(px - r * 0.3f, y - r * 0.4f), radius = r * 1.3f), r, Offset(px, y))
            drawCircle(palette.highlight, r, Offset(px, y), style = Stroke(1.dp.toPx()))
        }
    }
}

/** The round stepper at the rail ends (web `#railNext`). */
@Composable
fun InkStepper(forward: Boolean, palette: GlassPalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.claimTouches().size(48.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).inkGlass(palette, elevation = 4.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(12.dp)) {
                val s = size.width
                val path = androidx.compose.ui.graphics.Path().apply {
                    if (forward) { moveTo(s * 0.3f, s * 0.1f); lineTo(s * 0.75f, s * 0.5f); lineTo(s * 0.3f, s * 0.9f) }
                    else { moveTo(s * 0.7f, s * 0.1f); lineTo(s * 0.25f, s * 0.5f); lineTo(s * 0.7f, s * 0.9f) }
                }
                drawPath(path, Color.White, style = Stroke(1.7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
        }
    }
}

/** Frame-readout pill (calm-state "n / N"). */
@Composable
fun InkReadout(text: String, palette: GlassPalette, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x750A000A))
            .border(1.dp, palette.highlight.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text, color = palette.highlight, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/** Used by the bottom bar: a disc offset so its centre sits on the rail. */
fun Modifier.railLift(dy: Dp): Modifier = this.offset(y = dy)
