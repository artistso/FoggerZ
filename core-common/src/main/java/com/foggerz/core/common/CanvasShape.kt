package com.foggerz.core.common

import kotlin.math.hypot

/**
 * Port of the pure geometry from the web Circular Canvas foundation
 * (`web/canvas-shape.js` in inkframesv5). Ported: the square/circle modes and
 * [CanvasShape.normalizeShape], plus [CanvasShapeGeometry.circleGeometry],
 * [CanvasShapeGeometry.containsPoint], [CanvasShapeGeometry.clampPoint] and
 * [CanvasShapeGeometry.displayCircleRadius]. Not ported (DOM / Canvas2D / install
 * code): `eventPoint`, `mapEventPoint`, `acceptsPointerDown`,
 * `boundaryEvent`, `circlePath`, `maskComposite`, `paintExportPaper`,
 * `install` / `sync` / `toggle`.
 *
 * Coordinates are [Double] here, not the [Vec2] [Float]s used elsewhere in
 * core-common: the JS is double-precision and its circle containment uses a
 * `1e-7` epsilon that [Float] cannot express reliably.
 */
enum class CanvasShape {
    SQUARE,
    CIRCLE;

    companion object {
        /** JS `SHAPES`, in order. */
        val SHAPE_NAMES: List<String> = listOf("square", "circle")

        /** JS `normalizeShape`: only the exact string `"circle"` is a circle. */
        fun normalizeShape(value: String?): CanvasShape =
            if (value == "circle") CIRCLE else SQUARE
    }
}

/** JS `circleGeometry` result: centre and radius of the inscribed circle. */
data class CircleGeometry(val cx: Double, val cy: Double, val r: Double)

/** JS `clampPoint` result: the (possibly clamped) point and whether it was inside. */
data class ClampedPoint(val x: Double, val y: Double, val inside: Boolean)

/** Pure canvas-shape geometry. See the file header for provenance. */
object CanvasShapeGeometry {

    /** JS `finite(value, fallback)`: the value if finite, otherwise [fallback]. */
    private fun finite(value: Double, fallback: Double = 0.0): Double =
        if (value.isFinite()) value else fallback

    private fun finite(value: Float, fallback: Float = 0f): Float =
        if (value.isFinite()) value else fallback

    /** JS `clamp`: finite-checked value clamped to [min, max]. */
    private fun clamp(value: Double, min: Double, max: Double): Double =
        maxOf(min, minOf(max, finite(value, min)))

    /** JS width/height sanitising: finite, at least 1. */
    private fun dim(value: Double): Double = maxOf(1.0, finite(value, 1.0))

    /**
     * JS `circleGeometry(width, height)`: centre of the canvas and
     * `r = max(0.5, min(w, h) / 2)` over the sanitised dimensions.
     */
    fun circleGeometry(width: Double, height: Double): CircleGeometry {
        val w = dim(width)
        val h = dim(height)
        return CircleGeometry(cx = w / 2, cy = h / 2, r = maxOf(0.5, minOf(w, h) / 2))
    }

    /**
     * JS `containsPoint`. Square: inside the `0..w` × `0..h` rect (inclusive).
     * Circle: `dx² + dy² <= r² + 1e-7` from the inscribed circle's centre.
     */
    fun containsPoint(x: Double, y: Double, width: Double, height: Double, shape: CanvasShape): Boolean {
        val w = dim(width)
        val h = dim(height)
        if (shape != CanvasShape.CIRCLE) {
            return finite(x) >= 0 && finite(y) >= 0 && finite(x) <= w && finite(y) <= h
        }
        val c = circleGeometry(w, h)
        val dx = finite(x) - c.cx
        val dy = finite(y) - c.cy
        return dx * dx + dy * dy <= c.r * c.r + 1e-7
    }

    /**
     * JS `clampPoint`. Square: each axis clamped to the rect, `inside`
     * reporting whether the original point was in bounds. Circle: a point
     * inside (or within `1e-9` of the centre, which maps to the centre) is
     * returned unchanged with `inside = true`; a point outside is projected
     * onto the rim (`k = r / d`) with `inside = false`.
     */
    fun clampPoint(x: Double, y: Double, width: Double, height: Double, shape: CanvasShape): ClampedPoint {
        val w = dim(width)
        val h = dim(height)
        val px = finite(x)
        val py = finite(y)
        if (shape != CanvasShape.CIRCLE) {
            return ClampedPoint(
                x = clamp(px, 0.0, w),
                y = clamp(py, 0.0, h),
                inside = px >= 0 && py >= 0 && px <= w && py <= h,
            )
        }
        val c = circleGeometry(w, h)
        val dx = px - c.cx
        val dy = py - c.cy
        val d = hypot(dx, dy)
        val inside = d <= c.r
        if (inside || d < 1e-9) {
            return ClampedPoint(x = if (d < 1e-9) c.cx else px, y = if (d < 1e-9) c.cy else py, inside = true)
        }
        val k = c.r / d
        return ClampedPoint(x = c.cx + dx * k, y = c.cy + dy * k, inside = false)
    }

    /**
     * JS `displayCircleRadius(canvas)`, with the canvas's client size passed
     * in: `max(0, min(clientWidth, clientHeight) / 2)`.
     */
    fun displayCircleRadius(clientWidth: Float, clientHeight: Float): Double =
        maxOf(0.0, minOf(finite(clientWidth), finite(clientHeight)) / 2.0)
}
