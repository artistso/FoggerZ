package com.foggerz.feature.canvas

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Per-stroke pressure shaping for the canvas. Pure (no Android), unit-tested
 * on the JVM (PressureModelTest).
 *
 * Why it exists: CanvasView used to pass MotionEvent pressure straight to
 * the brush, with 0 replaced by 0.5. On hardware whose pressure channel is
 * FLAT — a passive capacitive stylus or a finger on a phone like the Moto G
 * Stylus 2025 reports one near-constant value for the whole stroke — every
 * pressure-sized brush drew a uniform line (Steven's device capture: strokes
 * of one width, pressure readout pinned at 0.300).
 *
 * Model:
 *  - LIVE channel (raw pressure has varied by more than [LIVE_SPREAD] in
 *    this stroke, or in any earlier stroke from the same tool type): raw
 *    pressure passes through, lightly smoothed.
 *  - FLAT channel: pressure is synthesised from stroke speed (slow = full,
 *    fast = thin, like a real nib) with a short taper-in, so pressure-sized
 *    brushes still breathe. It switches to LIVE the moment the raw channel
 *    moves; the blend is smoothed so the stroke never jumps.
 */
class PressureModel {
    companion object {
        /** Raw spread that proves the channel is live. */
        const val LIVE_SPREAD = 0.04f
        /** Speeds (px/ms, view space) mapped to full / minimum synthetic pressure. */
        const val SLOW_SPEED = 0.15f
        const val FAST_SPEED = 3.0f
        const val MIN_SYNTH = 0.30f
        const val MAX_SYNTH = 1.0f
        /** Samples over which a synthetic stroke tapers in from [MIN_SYNTH]. */
        const val TAPER_IN_SAMPLES = 6
        private const val SMOOTH = 0.35f
    }

    /** Tool types (MotionEvent.TOOL_TYPE_*) whose pressure has ever been seen live. */
    private val liveTools = HashSet<Int>()

    private var tool = 0
    private var rawMin = 1f
    private var rawMax = 0f
    private var count = 0
    private var lastX = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var speedEma = 0f
    private var out = 0.5f

    /** True when this stroke is using measured pressure (diagnostics / tests). */
    var live: Boolean = false
        private set

    fun begin(toolType: Int, x: Float, y: Float, rawPressure: Float, timeMs: Long): Float {
        tool = toolType
        rawMin = 1f; rawMax = 0f; count = 0
        lastX = x; lastY = y; lastT = timeMs
        speedEma = 0f
        live = toolType in liveTools
        val raw = normalise(rawPressure)
        track(raw)
        out = if (live) raw else MIN_SYNTH
        count = 1
        return out
    }

    fun next(x: Float, y: Float, rawPressure: Float, timeMs: Long): Float {
        val raw = normalise(rawPressure)
        track(raw)
        val dt = (timeMs - lastT).coerceAtLeast(1L).toFloat()
        val v = hypot(x - lastX, y - lastY) / dt
        speedEma = if (count <= 1) v else speedEma + (v - speedEma) * 0.3f
        lastX = x; lastY = y; lastT = timeMs
        count++
        if (!live && rawMax - rawMin > LIVE_SPREAD) {
            live = true
            liveTools += tool
        }
        val target = if (live) raw else synthetic()
        out += (target - out) * (1f - SMOOTH)
        return out.coerceIn(0.01f, 1f)
    }

    private fun synthetic(): Float {
        val t = ((speedEma - SLOW_SPEED) / (FAST_SPEED - SLOW_SPEED)).coerceIn(0f, 1f)
        val bySpeed = MAX_SYNTH - (MAX_SYNTH - MIN_SYNTH) * t
        val taper = (count.toFloat() / TAPER_IN_SAMPLES).coerceIn(0f, 1f)
        return MIN_SYNTH + (bySpeed - MIN_SYNTH) * taper
    }

    private fun track(raw: Float) {
        if (raw < rawMin) rawMin = raw
        if (raw > rawMax) rawMax = raw
    }

    private fun normalise(p: Float): Float = if (p.isNaN() || p <= 0f) 0.5f else abs(p).coerceAtMost(1f)
}
