package com.foggerz.feature.canvas

import androidx.compose.ui.geometry.Offset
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

    /**
     * One fan puck, all values in dp, measured from the stage's top-left.
     * [width] is the kid's footprint width (disc or caption, whichever is
     * wider); [caption] says whether a caption line sits under the disc.
     */
    data class Puck(
        val cx: Float,
        val cy: Float,
        val diameter: Float,
        val index: Int,
        val width: Float = maxOf(diameter, 60f),
        val caption: Boolean = true,
        val ring: Int = 0,
    ) {
        val left: Float get() = cx - width / 2f
        val right: Float get() = cx + width / 2f
        val top: Float get() = cy - diameter / 2f
        val bottom: Float get() = cy + diameter / 2f + if (caption) CAPTION_DP else 0f
    }

    /** First ring radius from the orb centre (orb disc 54 dp + clearance). */
    const val INNER_RADIUS = 100f
    // 48 dp: Android minimum touch target (was 46).
    const val INNER_PUCK = 48f
    const val OUTER_PUCK = 50f
    /** Minimum caption size: device verdicts flagged the old 8 sp captions as unreadable. */
    const val CAPTION_SP = 10f
    /** Room under each puck for its caption (10 sp label + 2 dp lead). */
    const val CAPTION_DP = 16f
    /** Clear air between two kid footprints, and between a kid and the stage edge. */
    const val KID_GAP = 6f
    const val EDGE_MARGIN = 8f
    private const val MAX_RINGS = 5
    private const val MAX_SPREAD_DEG = 168
    /** Labels this short fit inside a disc; longer ones become captions. */
    const val INLINE_LABEL_MAX = 4

    /** Caption width estimate in dp for a 10 sp uppercase-ish label (null = drawn inside the disc). */
    fun captionWidth(label: String, forceCaption: Boolean = false, fontScale: Float = 1f): Float? =
        if (!forceCaption && label.length <= INLINE_LABEL_MAX) null
        else label.length * CAPTION_SP * 0.72f * fontScale.coerceAtLeast(1f) + 12f

    /** Axis-aligned rect overlap with [gap] of clear air required. */
    fun overlaps(a: FloatArray, b: FloatArray, gap: Float = 0f): Boolean =
        a[0] < b[2] + gap && b[0] < a[2] + gap && a[1] < b[3] + gap && b[1] < a[3] + gap

    fun rectOf(p: Puck): FloatArray = floatArrayOf(p.left, p.top, p.right, p.bottom)

    /**
     * Collision-aware fan layout. Each kid is a footprint (disc + optional
     * caption). Kids fill concentric rings around the orb, opening away
     * from the orb's edge ([leftSide] = opens rightward); a ring takes as
     * many kids as fit without any two footprints touching, growing out
     * from level with the orb (0°, then ±1°, ±2°…) so the arc stays centred
     * on the orb, and the rest spill onto the next ring (two rings when
     * crowded, more only if needed). A position is rejected when the
     * footprint would touch another kid, any [obstacles] (the other orbs,
     * rail grips — rects in dp), or the stage margin. Kids are then dealt
     * out in reading order: inner ring top→bottom, then the next ring.
     *
     * Replaces the fixed 124° two-arc fan whose 8 sp captions overlapped
     * and whose outer pucks sat on top of the neighbouring orbs.
     */
    fun layoutFan(
        captionWidths: List<Float?>,
        leftSide: Boolean,
        anchorX: Float,
        anchorY: Float,
        stageW: Float,
        stageH: Float,
        obstacles: List<FloatArray> = emptyList(),
        opensUp: Boolean = false,
    ): List<Puck> {
        val count = captionWidths.size
        if (count <= 0) return emptyList()
        val dir = if (leftSide) 1.0 else -1.0
        val half = MAX_SPREAD_DEG / 2.0
        val placed = ArrayList<Puck>()

        fun puckAt(k: Int, deg: Double, radius: Float, diameter: Float, ring: Int): Puck {
            val cw = captionWidths[k]
            val rad = Math.toRadians(deg)
            // opensUp (bottom-bar orbs): 0° points straight up, the arc
            // sweeps left → right; otherwise 0° is level, opening sideways.
            val px = if (opensUp) anchorX + radius * sin(rad) else anchorX + radius * cos(rad) * dir
            val py = if (opensUp) anchorY - radius * cos(rad) else anchorY + radius * sin(rad)
            return Puck(
                cx = px.toFloat(),
                cy = py.toFloat(),
                diameter = diameter, index = k, width = maxOf(diameter, cw ?: 0f), caption = cw != null, ring = ring,
            )
        }
        fun clearOfWorld(p: Puck): Boolean {
            val r = rectOf(p)
            if (r[0] < EDGE_MARGIN || r[2] > stageW - EDGE_MARGIN) return false
            if (r[1] < EDGE_MARGIN || r[3] > stageH - EDGE_MARGIN) return false
            if (placed.any { overlaps(rectOf(it), r, KID_GAP) }) return false
            return obstacles.none { overlaps(it, r, KID_GAP) }
        }

        var next = 0
        var ring = 0
        var radius = INNER_RADIUS
        while (next < count && ring < MAX_RINGS) {
            val diameter = if (ring == 0) INNER_PUCK else OUTER_PUCK
            // 1. Pack the ring: walking the arc top → bottom from a start
            //    angle, each kid (in order) takes the first angle (1° steps)
            //    where its footprint clears its ring neighbours, earlier
            //    rings, the orbs and the margin.
            fun pack(startDeg: Double, limit: Int): List<Pair<Puck, Double>> {
                val out = ArrayList<Pair<Puck, Double>>()
                var deg = startDeg
                while (out.size < limit && next + out.size < count && deg <= half) {
                    val p = puckAt(next + out.size, deg, radius, diameter, ring)
                    val r = rectOf(p)
                    if (clearOfWorld(p) && out.none { overlaps(rectOf(it.first), r, KID_GAP) }) out += p to deg
                    deg += 1.0
                }
                return out
            }
            val full = pack(-half, Int.MAX_VALUE)
            if (full.isEmpty()) { ring++; radius += OUTER_PUCK + CAPTION_DP + KID_GAP + 8f; continue }
            // 2. Centre the arc on the orb: among start angles that still fit
            //    the same number of kids, take the one whose first and last
            //    kid sit most symmetrically about level.
            var chosenPairs: List<Pair<Puck, Double>> = full
            var bestBalance = kotlin.math.abs(full.first().second + full.last().second)
            var start = -half + 2.0
            while (start <= 0.0 && bestBalance > 1.0) {
                val trial = pack(start, full.size)
                if (trial.size < full.size) break
                val bal = kotlin.math.abs(trial.first().second + trial.last().second)
                if (bal < bestBalance) { bestBalance = bal; chosenPairs = trial }
                start += 2.0
            }
            val chosen = chosenPairs.map { it.first }
            placed += chosen
            next += chosen.size
            // 3. Next ring clears this one radially for both a stacked
            //    footprint (height) and a side-by-side one (caption width).
            val widest = chosen.maxOf { it.width }
            radius += maxOf(OUTER_PUCK + CAPTION_DP + KID_GAP + 8f, widest + KID_GAP)
            ring++
        }
        // Anything that still did not fit (absurdly small stage) is stacked
        // on the last ring level with the orb rather than dropped: a control
        // that exists must stay reachable.
        while (next < count) {
            val p = puckAt(next, 0.0, radius, OUTER_PUCK, ring)
            placed += p.copy(
                cx = p.cx.coerceIn(OUTER_PUCK / 2f, maxOf(OUTER_PUCK / 2f, stageW - OUTER_PUCK / 2f)),
                cy = p.cy.coerceIn(OUTER_PUCK / 2f, maxOf(OUTER_PUCK / 2f, stageH - OUTER_PUCK / 2f - CAPTION_DP)),
            )
            next++
        }
        return placed.sortedBy { it.index }
    }

    /**
     * Legacy count-only entry point (captions assumed under every disc).
     * Kept for callers that only know how many kids a fan has.
     */
    fun fanPucks(
        count: Int,
        leftSide: Boolean,
        anchorX: Float,
        anchorY: Float,
        stageW: Float,
        stageH: Float,
    ): List<Puck> = layoutFan(List(count) { 60f }, leftSide, anchorX, anchorY, stageW, stageH)

    /** Footprint rect of an orb on a rail (disc + caption), dp, for fan obstacle checks. */
    fun orbRect(cx: Float, cy: Float): FloatArray = floatArrayOf(cx - 30f, cy - 27f, cx + 30f, cy + 27f + 16f)

    /** Bounding rect of a laid-out fan, or null for an empty fan. */
    fun fanBounds(pucks: List<Puck>): FloatArray? {
        if (pucks.isEmpty()) return null
        return floatArrayOf(
            pucks.minOf { it.left }, pucks.minOf { it.top },
            pucks.maxOf { it.right }, pucks.maxOf { it.bottom },
        )
    }

    /**
     * Hull of one open fan: the bounding rect of its kids plus its orb
     * anchor, padded by [pad] dp. Touches inside belong to the fan's chrome
     * (kids or the gaps between them), never to the canvas or the ring.
     */
    /**
     * ACTION_CANCEL on a DRAW touch: true = throw the stroke away. A cancel
     * that arrives while the touch is still young and short is chrome
     * claiming a tap (device report #1's 1-dab dots); an older or longer
     * stroke is real drawing and is committed.
     */
    fun discardCancelledStroke(durationMs: Long, travelPx: Float, slopPx: Float): Boolean =
        durationMs < 250L && travelPx < slopPx

    fun fanHull(pucks: List<Puck>, anchor: Offset, pad: Float = 8f): FloatArray? {
        val b = fanBounds(pucks) ?: return null
        return floatArrayOf(
            minOf(b[0], anchor.x - 27f) - pad,
            minOf(b[1], anchor.y - 27f) - pad,
            maxOf(b[2], anchor.x + 27f) + pad,
            maxOf(b[3], anchor.y + 27f + 16f) + pad,
        )
    }

    /** True when a ring bead at ([x],[y]) sits under any kid footprint (padded by [pad]). */
    fun underFan(x: Float, y: Float, pucks: List<Puck>, pad: Float = 10f): Boolean =
        pucks.any { x >= it.left - pad && x <= it.right + pad && y >= it.top - pad && y <= it.bottom + pad }

    /**
     * The tappable area of one fan kid: the disc AND its caption. The old
     * fan made only the disc clickable, so tapping a brush's visible name
     * (drawn under its blank disc) fell through to the ring or the canvas —
     * a stray dot or a frame jump instead of a brush pick.
     */
    fun kidHitRect(p: Puck): FloatArray = rectOf(p)

    fun hits(rect: FloatArray, x: Float, y: Float): Boolean =
        x >= rect[0] && x <= rect[2] && y >= rect[1] && y <= rect[3]

    // ---- InkFrame gestures --------------------------------------------------

    /**
     * Multi-finger tap recogniser: 2 = undo, 3 = redo (InkFrame/Procreate).
     * Returns the finger count when the gesture was a quick, still tap,
     * otherwise 0 (pinches, pans and long holds never fire).
     */
    fun isMultiFingerTap(maxPointers: Int, durationMs: Long, moved: Boolean): Int =
        if (!moved && durationMs in 0L..MULTI_TAP_MS && maxPointers in 2..3) maxPointers else 0

    const val MULTI_TAP_MS = 320L

    /**
     * QuickShape: classify a freehand stroke (canvas points) as a straight
     * "line" or a closed "ellipse" and return the clean replacement path,
     * or null when the stroke is neither (a scribble stays a scribble).
     */
    fun quickShape(pts: List<com.foggerz.core.common.Vec2>): Pair<String, List<com.foggerz.core.common.Vec2>>? {
        if (pts.size < 3) return null
        val a = pts.first(); val b = pts.last()
        var len = 0f
        for (i in 1 until pts.size) len += pts[i - 1].distanceTo(pts[i])
        if (len < 12f) return null
        val chord = a.distanceTo(b)
        // Line: path length within 8% of the chord and every point near it.
        if (chord > 0f && len / chord < 1.08f) {
            val dx = b.x - a.x; val dy = b.y - a.y
            val maxDev = pts.maxOf { kotlin.math.abs((it.x - a.x) * dy - (it.y - a.y) * dx) / chord }
            if (maxDev < maxOf(6f, chord * 0.06f)) return "line" to listOf(a, b)
        }
        // Ellipse: the stroke returns near its start and fits its bbox ellipse.
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val rx = (maxX - minX) / 2f; val ry = (maxY - minY) / 2f
        if (rx < 6f || ry < 6f) return null
        val diag = kotlin.math.hypot(maxX - minX, maxY - minY)
        if (chord > diag * 0.22f) return null
        val cx = (minX + maxX) / 2f; val cy = (minY + maxY) / 2f
        var err = 0f
        for (p in pts) {
            val nx = (p.x - cx) / rx; val ny = (p.y - cy) / ry
            err += kotlin.math.abs(kotlin.math.sqrt(nx * nx + ny * ny) - 1f)
        }
        if (err / pts.size > 0.16f) return null
        val steps = maxOf(24, ((rx + ry) * 1.6f).toInt())
        val out = (0..steps).map {
            val t = it.toFloat() / steps * (2 * Math.PI).toFloat()
            com.foggerz.core.common.Vec2(cx + rx * kotlin.math.cos(t), cy + ry * kotlin.math.sin(t))
        }
        return "ellipse" to out
    }

    /**
     * Palm rejection (Actions ▸ Palm): a contact wider than [PALM_MAJOR_DP]
     * is a hand, and a finger landing within [PEN_GRACE_MS] of the pen being
     * seen (hovering or drawing) is the drawing hand resting on the glass.
     */
    fun isPalm(touchMajorDp: Float, msSincePen: Long): Boolean =
        touchMajorDp > PALM_MAJOR_DP || msSincePen in 0L until PEN_GRACE_MS

    const val PALM_MAJOR_DP = 30f
    const val PEN_GRACE_MS = 600L
}
