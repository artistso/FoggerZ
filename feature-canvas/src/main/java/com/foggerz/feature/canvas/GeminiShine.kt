package com.foggerz.feature.canvas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * The "Gemini shine": an iridescent blue → violet → rose light sweep, in the
 * style of Google's Gemini gradient, played as a short intro flourish.
 *
 * Requested by Steven (2026-11-28) after seeing it in another app's gallery —
 * there it plays when tapping a project to open it. Here it is a reusable
 * overlay, not a gallery-only effect:
 *
 * - [GeminiShineIntro] plays on first composition and again whenever
 *   [GeminiShineIntro]'s `trigger` changes. `StudioScreen` passes the current
 *   project's stable id, so it plays at app entry and on every project open —
 *   and NOT on edits, which replace the project object via copy().
 * - [GeminiShineSweep] plays whenever its `active` flag turns true; the
 *   timeline panel uses it when it expands.
 *
 * The overlay never intercepts touches and removes itself (draws nothing)
 * once the sweep finishes.
 */
object GeminiPalette {
    val Blue = Color(0xFF4796E3)
    val Violet = Color(0xFF9177C7)
    val Rose = Color(0xFFD96570)
    val Sparkle = Color(0xFFF2F7FF)

    /** Transparent → palette → white-hot core → palette → transparent. */
    val bandColors: List<Color> = listOf(
        Color.Transparent,
        Blue.copy(alpha = 0.35f),
        Violet.copy(alpha = 0.45f),
        Sparkle.copy(alpha = 0.85f),
        Rose.copy(alpha = 0.45f),
        Blue.copy(alpha = 0.35f),
        Color.Transparent,
    )
}

@Composable
fun GeminiShineIntro(
    trigger: Any?,
    modifier: Modifier = Modifier,
    sweepMillis: Int = 950,
    fadeMillis: Int = 350,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = sweepMillis + fadeMillis,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    GeminiShineLayer(progress = progress.value, sweepPortion = sweepMillis.toFloat() / (sweepMillis + fadeMillis), modifier = modifier)
}

@Composable
fun GeminiShineSweep(
    active: Boolean,
    modifier: Modifier = Modifier,
    sweepMillis: Int = 700,
    fadeMillis: Int = 250,
) {
    val progress = remember { Animatable(1f) } // start finished: no shine until activated
    LaunchedEffect(active) {
        if (active) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = sweepMillis + fadeMillis,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }
    GeminiShineLayer(progress = progress.value, sweepPortion = sweepMillis.toFloat() / (sweepMillis + fadeMillis), modifier = modifier)
}

/**
 * Draws the diagonal shine band for [progress] in 0..1. The band travels
 * during the first [sweepPortion] of the progress range; the remainder is a
 * plain fade-out. At progress 1 nothing is drawn.
 */
@Composable
private fun GeminiShineLayer(progress: Float, sweepPortion: Float, modifier: Modifier = Modifier) {
    if (progress >= 1f) return
    val sweep = (progress / sweepPortion).coerceIn(0f, 1f)
    val fade = if (progress <= sweepPortion) 1f else 1f - (progress - sweepPortion) / (1f - sweepPortion)
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // Band centre travels from just off the top-left corner to
                // just past the bottom-right, along the diagonal.
                val travel = size.width + size.height
                val centre = -size.height * 0.4f + sweep * travel * 1.15f
                val halfBand = size.width * 0.28f
                val start = Offset(centre - halfBand, 0f)
                val end = Offset(centre + halfBand, size.height)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = GeminiPalette.bandColors.map { it.copy(alpha = it.alpha * fade) },
                        start = start,
                        end = end,
                    ),
                )
                // Soft overall glow that dies with the sweep.
                drawRect(Color.White.copy(alpha = 0.05f * fade * (1f - sweep)))
            },
    )
}
