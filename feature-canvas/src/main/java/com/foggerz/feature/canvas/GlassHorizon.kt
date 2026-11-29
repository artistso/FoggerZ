package com.foggerz.feature.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Glass Horizon — the InkFrame interface, native. Theme tokens and primitives
 * extracted from Steven's inkframesv5 sources (see
 * ~/workspace/foggerz/GLASS-HORIZON-SPEC-2026-11-29.md): the pink/magenta
 * default theme, glass panels with a rim highlight, and orb buttons that fan
 * out into kid controls. Every control built from these primitives binds to a
 * real state/engine function — no placeholder chrome.
 */
object GlassTheme {
    val Accent = Color(0xFFBB0037)
    val AccentDeep = Color(0xFF880057)
    val Rose = Color(0xFFF7CAC9)
    val Blush = Color(0xFFFFF0F3)
    val Violet = Color(0xFF2A001A)
    val DeepBackdrop = Color(0xFF1A001A)
    val Rim = Color(0x99FFF0F3)

    /** Full-screen backdrop wash: violet → accent-deep → near-black plum. */
    val BackdropBrush: Brush = Brush.verticalGradient(
        listOf(Violet, AccentDeep, DeepBackdrop),
    )

    /** Glass surface gradient (light from top-left, per the web .glass rule). */
    val GlassBrush: Brush = Brush.linearGradient(
        listOf(Blush.copy(alpha = 0.20f), Blush.copy(alpha = 0.08f)),
    )
}

/** The `#frameGlass` panel: rounded glass frame the canvas sits inside. */
@Composable
fun GlassPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(30.dp))
            .background(GlassTheme.GlassBrush)
            .border(1.dp, GlassTheme.Rim, RoundedCornerShape(30.dp))
            .padding(14.dp),
    ) {
        content()
    }
}

/**
 * An edge orb: a glass circle with a label beneath, as on the InkFrame rails.
 * Tapping fires [onClick]; fans of kid buttons are layered over the canvas by
 * the caller when an orb is expanded.
 */
@Composable
fun OrbButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(
                    if (selected) {
                        Brush.linearGradient(listOf(GlassTheme.Blush, GlassTheme.Accent))
                    } else {
                        GlassTheme.GlassBrush
                    },
                )
                .border(1.dp, GlassTheme.Rim, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else GlassTheme.Rim),
            )
        }
        Text(
            text = label,
            color = GlassTheme.Blush,
            fontSize = 9.sp,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}
