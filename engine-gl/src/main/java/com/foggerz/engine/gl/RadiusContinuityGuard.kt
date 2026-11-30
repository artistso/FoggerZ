package com.foggerz.engine.gl

import kotlin.math.hypot

/**
 * Deterministic radius continuity guard — native port of Brush Engine V2's
 * `radius.js`. Limits how fast a dab's radius may change: the per-dab
 * allowance grows with distance travelled and elapsed time, rises are
 * tighter than falls ([riseScale] < [fallScale] by default), and a pause
 * longer than [resetGapMs] (or a stroke start) resets the guard so a fresh
 * press is never throttled by the previous stroke's tail.
 */
class RadiusContinuityGuard(
    val enabled: Boolean = true,
    size: Float = 14f,
    minimumDeltaPx: Float? = null,
    distanceFactor: Float = 0.42f,
    timeFactorPxPerMs: Float? = null,
    val riseScale: Float = 1f,
    val fallScale: Float = 1.35f,
    val resetGapMs: Long = 80L,
) {
    private val sizePx: Float = maxOf(0.1f, size)
    private val minDelta: Float = maxOf(0.05f, minimumDeltaPx ?: (sizePx * 0.025f))
    private val distFactor: Float = distanceFactor.coerceIn(0.05f, 2f)
    private val timeFactor: Float = (timeFactorPxPerMs ?: (sizePx * 0.0035f)).coerceIn(0.001f, 2f)

    private var previous: Dab? = null

    var processedCount: Int = 0
        private set
    var clampedCount: Int = 0
        private set

    fun reset() {
        previous = null
    }

    private fun allowance(previousDab: Dab, nextDab: Dab, rising: Boolean): Float {
        val distance = hypot(
            (nextDab.center.x - previousDab.center.x).toDouble(),
            (nextDab.center.y - previousDab.center.y).toDouble(),
        ).toFloat()
        val dt = maxOf(0L, nextDab.timeMs - previousDab.timeMs).toFloat()
        val base = minDelta + distance * distFactor + dt * timeFactor
        return base * (if (rising) riseScale else fallScale)
    }

    /** Returns the dab with its size (diameter) continuity-guarded. */
    fun apply(dab: Dab, strokeStart: Boolean = false): Dab {
        processedCount++
        val radius = maxOf(0.05f, dab.size / 2f)
        val prev = previous
        val timeGap = if (prev != null) maxOf(0L, dab.timeMs - prev.timeMs) else 0L
        if (!enabled || strokeStart || prev == null || timeGap > resetGapMs) {
            val first = dab.copy(size = radius * 2f)
            previous = first
            return first
        }
        val priorRadius = maxOf(0.05f, prev.size / 2f)
        val rising = radius >= priorRadius
        val limit = allowance(prev, dab, rising)
        val resolved = radius.coerceIn(priorRadius - limit, priorRadius + limit)
        if (kotlin.math.abs(resolved - radius) > 1e-9f) clampedCount++
        val output = dab.copy(size = maxOf(0.05f, resolved) * 2f)
        previous = output
        return output
    }
}
