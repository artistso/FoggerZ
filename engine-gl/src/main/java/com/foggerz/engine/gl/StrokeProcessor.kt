package com.foggerz.engine.gl

import com.foggerz.core.common.Vec2
import com.foggerz.core.common.catmullRom
import com.foggerz.core.common.lerp
import com.foggerz.core.model.Brush

/**
 * One stamped brush dab along a resampled stroke path.
 */
data class Dab(
    val center: Vec2,
    val size: Float,
    val rotationRad: Float = 0f,
    val flow: Float = 1f,
)

/**
 * Pure stroke processor: takes raw stylus/touch positions + pressure, applies exponential
 * smoothing, interpolates with Catmull-Rom splines, and resamples by arc length into
 * evenly spaced [Dab] instances.
 */
class StrokeProcessor {
    private var activeBrush: Brush? = null
    private var smoothedPos: Vec2? = null
    private var smoothedPressure: Float = 1f
    private val controlPoints = ArrayList<Pair<Vec2, Float>>()
    private var lastSampledPos: Vec2? = null
    private var distanceCarry: Float = 0f

    fun beginStroke(brush: Brush, pos: Vec2, pressure: Float): List<Dab> {
        activeBrush = brush
        val p = pressure.coerceIn(0f, 1f)
        smoothedPos = pos
        smoothedPressure = p
        controlPoints.clear()
        controlPoints.add(pos to p)
        lastSampledPos = pos
        distanceCarry = 0f
        return listOf(makeDab(brush, pos, p))
    }

    fun extendStroke(pos: Vec2, pressure: Float): List<Dab> {
        val brush = activeBrush ?: return emptyList()
        val prevSmoothed = smoothedPos ?: return beginStroke(brush, pos, pressure)
        val alpha = (1f - brush.smoothing.coerceIn(0f, 0.95f)).coerceIn(0.05f, 1f)
        val nextPos = lerp(prevSmoothed, pos, alpha)
        val nextPressure = lerp(smoothedPressure, pressure.coerceIn(0f, 1f), alpha)

        smoothedPos = nextPos
        smoothedPressure = nextPressure
        controlPoints.add(nextPos to nextPressure)

        val n = controlPoints.size
        if (n < 2) return emptyList()

        val p0 = controlPoints[(n - 4).coerceAtLeast(0)]
        val p1 = controlPoints[(n - 3).coerceAtLeast(0)]
        val p2 = controlPoints[n - 2]
        val p3 = controlPoints[n - 1]

        return resampleSegment(brush, p0, p1, p2, p3)
    }

    fun endStroke(): List<Dab> {
        activeBrush = null
        smoothedPos = null
        controlPoints.clear()
        lastSampledPos = null
        distanceCarry = 0f
        return emptyList()
    }

    private fun resampleSegment(
        brush: Brush,
        p0: Pair<Vec2, Float>,
        p1: Pair<Vec2, Float>,
        p2: Pair<Vec2, Float>,
        p3: Pair<Vec2, Float>,
    ): List<Dab> {
        val dabs = ArrayList<Dab>()
        val segLen = p1.first.distanceTo(p2.first)
        // Wait until at least 3 points or interpolate directly between last two
        val start = lastSampledPos ?: p1.first
        val targetEnd = p3.first
        val directLen = start.distanceTo(targetEnd)
        if (directLen < 0.25f) return emptyList()

        val steps = (directLen / 2f).toInt().coerceIn(4, 64)
        var prevPt = start
        var prevPr = p2.second

        for (i in 1..steps) {
            val t = i.toFloat() / steps.toFloat()
            val pt = if (controlPoints.size >= 4 && segLen > 0.1f) {
                catmullRom(p0.first, p1.first, p2.first, p3.first, t)
            } else {
                lerp(p2.first, p3.first, t)
            }
            val pr = lerp(p2.second, p3.second, t)
            val stepDist = prevPt.distanceTo(pt)
            if (stepDist <= 1e-4f) continue

            val diameter = brush.diameterForPressure(pr).coerceAtLeast(1f)
            val spacingPx = (brush.spacing.coerceAtLeast(0.01f) * diameter).coerceAtLeast(0.5f)

            var traveled = 0f
            var remain = stepDist
            while (distanceCarry + remain >= spacingPx) {
                val need = spacingPx - distanceCarry
                traveled += need
                val frac = (traveled / stepDist).coerceIn(0f, 1f)
                val dabPos = lerp(prevPt, pt, frac)
                val dabPr = lerp(prevPr, pr, frac)
                dabs.add(makeDab(brush, dabPos, dabPr))
                remain -= need
                distanceCarry = 0f
            }
            distanceCarry += remain
            prevPt = pt
            prevPr = pr
        }
        lastSampledPos = prevPt
        return dabs
    }

    private fun makeDab(brush: Brush, center: Vec2, pressure: Float): Dab = Dab(
        center = center,
        size = brush.diameterForPressure(pressure).coerceAtLeast(1f),
        rotationRad = 0f,
        flow = brush.flowForPressure(pressure).coerceIn(0f, 1f),
    )
}
