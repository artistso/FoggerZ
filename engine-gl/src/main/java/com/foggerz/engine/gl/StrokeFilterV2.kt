package com.foggerz.engine.gl

import com.foggerz.core.common.Vec2
import com.foggerz.core.common.lerp
import kotlin.math.exp
import kotlin.math.pow

/**
 * Time-aware stroke smoothing — native port of Brush Engine V2's
 * `filters.js` scalar-filter idea. The legacy smoothing in [StrokeProcessor]
 * applies a fixed EMA factor per sample, which makes the effective smoothing
 * depend on the device's sampling rate. V2 instead derives the EMA alpha
 * from the elapsed time: retention per millisecond is constant, so a stroke
 * feels the same at 60 Hz and 240 Hz.
 *
 * Equivalence: with retention factor `s` per reference frame
 * ([REFERENCE_FRAME_MS]), alpha(dt) = 1 − s^(dt / REFERENCE_FRAME_MS) —
 * identical to the legacy factor when samples arrive exactly one reference
 * frame apart.
 */
object StrokeFilterV2 {
    const val REFERENCE_FRAME_MS: Float = 16.6667f

    /** EMA alpha for a gap of [dtMs] given per-frame retention [retention]. */
    fun alphaForDt(retention: Float, dtMs: Long): Float {
        if (dtMs <= 0L) return 0f
        val s = retention.coerceIn(0f, 0.999f)
        return (1f - s.pow(dtMs.toFloat() / REFERENCE_FRAME_MS)).coerceIn(0f, 1f)
    }

    /** JS `alphaForDt(dtMs, timeConstantMs)` = clamp(1 − exp(−dt/τ), 0, 1). */
    fun alphaForTimeConstant(dtMs: Long, timeConstantMs: Float): Float {
        val dt = maxOf(0L, dtMs).toFloat()
        val tau = maxOf(0.01f, timeConstantMs)
        return (1f - exp(-dt / tau)).coerceIn(0f, 1f)
    }

    fun smoothToward(previous: Vec2, target: Vec2, retention: Float, dtMs: Long): Vec2 =
        lerp(previous, target, alphaForDt(retention, dtMs))

    fun smoothScalar(previous: Float, target: Float, retention: Float, dtMs: Long): Float {
        val a = alphaForDt(retention, dtMs)
        return previous + (target - previous) * a
    }
}
