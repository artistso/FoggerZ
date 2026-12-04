package com.foggerz.feature.canvas

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure gesture math for the Glass Horizon timeline surfaces (radial ring +
 * exposure sheet) and the orb fans. No Compose, no Android: everything here
 * is unit-tested on the JVM (GestureMathTest, FanGeometryTest). The
 * composables only feed it positions and apply its verdicts, so the drawn UI
 * and the touch handling can never disagree about where things are.
 */
object GestureMath {

    // ---- Radial ring drags --------------------------------------------------

    enum class RingDragMode { MOVE, STRETCH }

    /**
     * Unit outward normal of the ring at a slot. Elliptical rings use the
     * ellipse gradient ((x-cx)/rx², (y-cy)/ry²); square rings (rounded
     * rects, rx/ry = half extents) use the dominant side's axis. The old
     * handler used "distance from the centre", which on any non-circular
     * ring changes as the finger slides ALONG the ring — so tangential cel
     * moves were misread as exposure stretches.
     */
    fun ringNormal(
        slotX: Float, slotY: Float, cx: Float, cy: Float, rx: Float, ry: Float, square: Boolean,
    ): Pair<Float, Float> {
        val dx = slotX - cx
        val dy = slotY - cy
        var nx: Float
        var ny: Float
        if (square) {
            val ux = if (rx > 0f) abs(dx) / rx else 0f
            val uy = if (ry > 0f) abs(dy) / ry else 0f
            // Near a corner both are ~1: blend so the corner normal points out diagonally.
            nx = if (ux >= uy - 0.08f) Math.signum(dx) else 0f
            ny = if (uy >= ux - 0.08f) Math.signum(dy) else 0f
        } else {
            nx = if (rx > 0f) dx / (rx * rx) else 0f
            ny = if (ry > 0f) dy / (ry * ry) else 0f
        }
        val len = hypot(nx, ny)
        if (len < 1e-6f) return 0f to -1f
        return (nx / len) to (ny / len)
    }

    /** Signed outward (radial) component of a drag delta along [normal]. */
    fun radialComponent(dx: Float, dy: Float, normal: Pair<Float, Float>): Float =
        dx * normal.first + dy * normal.second

    /**
     * Locks a ring drag's mode ONCE, the moment the finger has travelled
     * [thresholdPx]: mostly outward/inward = STRETCH (exposure), mostly
     * along the ring = MOVE (cel slide). Returns null while still under
     * the threshold. The mode never flips mid-drag (the old handler
     * re-decided on every move event).
     */
    fun lockRingMode(dx: Float, dy: Float, normal: Pair<Float, Float>, thresholdPx: Float): RingDragMode? {
        val dist = hypot(dx, dy)
        if (dist < thresholdPx) return null
        val radial = abs(radialComponent(dx, dy, normal))
        val tangential = kotlin.math.sqrt((dist * dist - radial * radial).coerceAtLeast(0f))
        return if (radial > tangential * 1.2f) RingDragMode.STRETCH else RingDragMode.MOVE
    }

    /** Exposure span for a STRETCH drag: one frame per [stepPx] of radial travel, min 1. */
    fun stretchSpan(startSpan: Int, radialPx: Float, stepPx: Float): Int =
        (startSpan + (radialPx / stepPx).roundToInt()).coerceAtLeast(1)

    /**
     * Where the cel lands for a MOVE drag that grabbed [grabbedFrame] (which
     * may be a held frame of the cel starting at [celStart]) and is now over
     * [hoverFrame]: the cel keeps its offset under the finger.
     */
    fun moveDestination(celStart: Int, grabbedFrame: Int, hoverFrame: Int, frameCount: Int): Int =
        (celStart + (hoverFrame - grabbedFrame)).coerceIn(0, (frameCount - 1).coerceAtLeast(0))

    // ---- Exposure sheet (linear multi-track) --------------------------------

    enum class SheetGrab { MOVE, STRETCH }

    /**
     * Which part of a cel block was grabbed, decided from the DOWN position.
     * The old code decided from the position after touch slop (≈8 dp later),
     * so on a one-frame block (24 dp) almost every rightward drag landed in
     * the 14 dp edge zone and became a stretch instead of a move. The edge
     * zone is also capped at a third of the block so short blocks keep a
     * real move area.
     */
    fun sheetGrab(downX: Float, blockWidthPx: Float, edgeZonePx: Float): SheetGrab {
        val zone = minOf(edgeZonePx, blockWidthPx / 3f)
        return if (downX >= blockWidthPx - zone) SheetGrab.STRETCH else SheetGrab.MOVE
    }

    sealed interface SheetDrop {
        data object None : SheetDrop
        data class Move(val to: Int) : SheetDrop
        data class Stretch(val span: Int) : SheetDrop
        data class Transfer(val rowsDelta: Int, val to: Int) : SheetDrop
    }

    /**
     * Resolves a finished sheet drag. Cross-row transfer needs a clear
     * vertical intent — at least [transferFraction] of a row AND more
     * vertical than horizontal travel per frame — so the natural wobble of
     * a horizontal slide never throws the cel onto another layer.
     */
    fun resolveSheetDrop(
        grab: SheetGrab,
        start: Int,
        span: Int,
        dxPx: Float,
        dyPx: Float,
        cellPx: Float,
        rowPx: Float,
        frameCount: Int,
        transferFraction: Float = 0.6f,
    ): SheetDrop {
        val delta = (dxPx / cellPx).roundToInt()
        if (grab == SheetGrab.STRETCH) {
            val newSpan = (span + delta).coerceAtLeast(1)
            return if (newSpan != span) SheetDrop.Stretch(newSpan) else SheetDrop.None
        }
        val last = (frameCount - 1).coerceAtLeast(0)
        val to = (start + delta).coerceIn(0, last)
        val rows = transferRows(dxPx, dyPx, rowPx, transferFraction)
        if (rows != 0) return SheetDrop.Transfer(rows, to)
        return if (to != start) SheetDrop.Move(to) else SheetDrop.None
    }

    /** Rows a sheet drag currently points at (0 = same row); used for the live readout too. */
    fun transferRows(dxPx: Float, dyPx: Float, rowPx: Float, transferFraction: Float = 0.6f): Int {
        if (abs(dyPx) < rowPx * transferFraction) return 0
        if (abs(dyPx) < abs(dxPx) * 0.5f) return 0
        val sign = if (dyPx > 0) 1 else -1
        return sign * ((abs(dyPx) + rowPx * (1f - transferFraction)) / rowPx).toInt().coerceAtLeast(1)
    }

    /**
     * Layer-row reorder: whole steps to take for an accumulated vertical
     * drag of [accPx], one step per row pitch [rowPx] (negative = up).
     */
    fun reorderSteps(accPx: Float, rowPx: Float): Int =
        if (abs(accPx) < rowPx) 0 else (accPx / rowPx).toInt()

    // ---- Orb fans -----------------------------------------------------------

    /** One fan puck, all values in dp, measured from the stage's top-left. */
    data class Puck(val cx: Float, val cy: Float, val diameter: Float, val index: Int)

    const val INNER_RADIUS = 98f
    const val OUTER_RADIUS = 156f
    const val INNER_PUCK = 46f
    const val OUTER_PUCK = 50f
    const val INNER_COUNT = 5
    private const val SPREAD_DEG = 124.0
    /** Room under each puck for its caption (8 sp label). */
    const val CAPTION_DP = 14f

    /**
     * Fan geometry: [count] pucks on two concentric arcs (5 inner, the rest
     * outer — Fibonacci counts), spread over 124°, opening away from the
     * orb's edge ([leftSide] = opens rightward). [anchorX]/[anchorY] is the
     * orb disc's MEASURED centre. The anchor is clamped vertically so the
     * whole fan (pucks + captions) stays inside the stage: a fan opened from
     * a rail slid near the top/bottom, or on a short stage (sheet strip
     * open, portrait), used to spill past the glass panel's rounded clip —
     * pucks drawn off-stage are invisible AND untappable.
     */
    fun fanPucks(
        count: Int,
        leftSide: Boolean,
        anchorX: Float,
        anchorY: Float,
        stageW: Float,
        stageH: Float,
    ): List<Puck> {
        if (count <= 0) return emptyList()
        val outerUsed = count > INNER_COUNT
        val reach = if (outerUsed) OUTER_RADIUS else INNER_RADIUS
        val puckR = (if (outerUsed) OUTER_PUCK else INNER_PUCK) / 2f
        val halfSpan = (reach * sin(Math.toRadians(SPREAD_DEG / 2))).toFloat()
        val topNeed = halfSpan + puckR
        val bottomNeed = halfSpan + puckR + CAPTION_DP
        val ay = if (stageH >= topNeed + bottomNeed) anchorY.coerceIn(topNeed, stageH - bottomNeed) else stageH / 2f
        val dir = if (leftSide) 1.0 else -1.0
        return List(count) { i ->
            val inner = i < INNER_COUNT
            val radius = if (inner) INNER_RADIUS else OUTER_RADIUS
            val puck = if (inner) INNER_PUCK else OUTER_PUCK
            val j = if (inner) i else i - INNER_COUNT
            val arcCount = if (inner) minOf(count, INNER_COUNT) else count - INNER_COUNT
            val frac = if (arcCount == 1) 0.5 else j.toDouble() / (arcCount - 1)
            val rad = Math.toRadians(-SPREAD_DEG / 2 + frac * SPREAD_DEG)
            Puck(
                cx = (anchorX + radius * cos(rad) * dir).toFloat().coerceIn(puck / 2f, (stageW - puck / 2f).coerceAtLeast(puck / 2f)),
                cy = (ay + radius * sin(rad)).toFloat(),
                diameter = puck,
                index = i,
            )
        }
    }

    /**
     * The tappable area of one fan kid: the disc AND its caption. The old
     * fan made only the disc clickable, so tapping a brush's visible name
     * (drawn under its blank disc) fell through to the ring or the canvas —
     * a stray dot or a frame jump instead of a brush pick.
     */
    fun kidHitRect(p: Puck): FloatArray {
        val r = p.diameter / 2f
        val half = maxOf(r, 30f) // captions can be wider than the disc
        return floatArrayOf(p.cx - half, p.cy - r, p.cx + half, p.cy + r + CAPTION_DP)
    }

    fun hits(rect: FloatArray, x: Float, y: Float): Boolean =
        x >= rect[0] && x <= rect[2] && y >= rect[1] && y <= rect[3]
}
