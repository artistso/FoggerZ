package com.foggerz.feature.canvas

import com.foggerz.feature.canvas.GestureMath.RingDragMode
import com.foggerz.feature.canvas.GestureMath.SheetDrop
import com.foggerz.feature.canvas.GestureMath.SheetGrab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Drag-and-drop fixes: ring cel move / exposure stretch, exposure-sheet drags, layer reorder. */
class GestureMathTest {

    // ---- Ring: mode lock --------------------------------------------------

    private val cx = 500f
    private val cy = 300f

    /** A slot on an ellipse rx×ry at angle a, plus the ring tangent there. */
    private fun ellipseSlot(rx: Float, ry: Float, a: Double): Triple<Float, Float, Pair<Float, Float>> {
        val x = cx + (cos(a) * rx).toFloat()
        val y = cy + (sin(a) * ry).toFloat()
        val tx = (-sin(a) * rx).toFloat()
        val ty = (cos(a) * ry).toFloat()
        val l = kotlin.math.hypot(tx, ty)
        return Triple(x, y, (tx / l) to (ty / l))
    }

    @Test
    fun ring_slide_along_a_wide_ellipse_is_a_move_not_a_stretch() {
        // The regression: on a wide ring (landscape canvas) a slide along the
        // ring changes distance-from-centre a lot. Old rule (|Δdist| > 30dp
        // → stretch) misread it; the normal-based lock must say MOVE.
        val rx = 460f; val ry = 220f
        for (deg in listOf(20.0, 45.0, 70.0, 135.0, 200.0, 300.0)) {
            val (x, y, t) = ellipseSlot(rx, ry, Math.toRadians(deg))
            val n = GestureMath.ringNormal(x, y, cx, cy, rx, ry, square = false)
            val dx = t.first * 60f
            val dy = t.second * 60f
            assertEquals("deg=$deg", RingDragMode.MOVE, GestureMath.lockRingMode(dx, dy, n, 20f))
        }
    }

    @Test
    fun ring_outward_and_inward_drags_are_stretches() {
        val rx = 460f; val ry = 220f
        for (deg in listOf(0.0, 45.0, 90.0, 225.0)) {
            val (x, y, _) = ellipseSlot(rx, ry, Math.toRadians(deg))
            val n = GestureMath.ringNormal(x, y, cx, cy, rx, ry, square = false)
            assertEquals(RingDragMode.STRETCH, GestureMath.lockRingMode(n.first * 50f, n.second * 50f, n, 20f))
            assertEquals(RingDragMode.STRETCH, GestureMath.lockRingMode(-n.first * 50f, -n.second * 50f, n, 20f))
        }
    }

    @Test
    fun ring_mode_waits_for_threshold() {
        val n = GestureMath.ringNormal(cx + 300f, cy, cx, cy, 300f, 300f, square = false)
        assertNull(GestureMath.lockRingMode(5f, 5f, n, 20f))
    }

    @Test
    fun square_ring_normals_point_out_of_each_side() {
        val w = 300f; val h = 200f
        val right = GestureMath.ringNormal(cx + w, cy + 10f, cx, cy, w, h, square = true)
        assertEquals(1f, right.first, 1e-4f); assertEquals(0f, right.second, 1e-4f)
        val top = GestureMath.ringNormal(cx + 40f, cy - h, cx, cy, w, h, square = true)
        assertEquals(0f, top.first, 1e-4f); assertEquals(-1f, top.second, 1e-4f)
        // Sliding along the top edge is a MOVE.
        assertEquals(RingDragMode.MOVE, GestureMath.lockRingMode(70f, 6f, top, 20f))
    }

    @Test
    fun stretch_span_steps_and_floors_at_one() {
        assertEquals(3, GestureMath.stretchSpan(1, 44f, 22f))
        assertEquals(1, GestureMath.stretchSpan(2, -200f, 22f))
        assertEquals(2, GestureMath.stretchSpan(2, 5f, 22f))
    }

    @Test
    fun move_destination_keeps_grab_offset_and_clamps() {
        // Grabbed held frame 4 of the cel at 2; finger now over 9 -> cel lands at 7.
        assertEquals(7, GestureMath.moveDestination(celStart = 2, grabbedFrame = 4, hoverFrame = 9, frameCount = 24))
        assertEquals(0, GestureMath.moveDestination(2, 4, 0, 24))
        assertEquals(23, GestureMath.moveDestination(20, 20, 40, 24))
    }

    // ---- Exposure sheet ---------------------------------------------------

    @Test
    fun sheet_grab_is_decided_from_the_down_position() {
        // One-frame block, 24px wide: grabbing the middle is a MOVE (the old
        // post-slop rule turned this into a stretch after an 8px move).
        assertEquals(SheetGrab.MOVE, GestureMath.sheetGrab(downX = 12f, blockWidthPx = 24f, edgeZonePx = 14f))
        // Only the last third is the stretch edge on a short block.
        assertEquals(SheetGrab.STRETCH, GestureMath.sheetGrab(20f, 24f, 14f))
        // Long block: the 14px edge zone applies.
        assertEquals(SheetGrab.MOVE, GestureMath.sheetGrab(100f, 130f, 14f))
        assertEquals(SheetGrab.STRETCH, GestureMath.sheetGrab(120f, 130f, 14f))
    }

    @Test
    fun sheet_horizontal_slide_with_wobble_moves_on_the_same_row() {
        val drop = GestureMath.resolveSheetDrop(SheetGrab.MOVE, start = 3, span = 1, dxPx = 78f, dyPx = 14f,
            cellPx = 26f, rowPx = 30f, frameCount = 24)
        assertEquals(SheetDrop.Move(6), drop)
    }

    @Test
    fun sheet_clear_vertical_drag_transfers_rows() {
        assertEquals(SheetDrop.Transfer(1, 3),
            GestureMath.resolveSheetDrop(SheetGrab.MOVE, 3, 1, 4f, 31f, 26f, 30f, 24))
        assertEquals(SheetDrop.Transfer(-2, 4),
            GestureMath.resolveSheetDrop(SheetGrab.MOVE, 3, 1, 26f, -62f, 26f, 30f, 24))
    }

    @Test
    fun sheet_stretch_and_noop() {
        assertEquals(SheetDrop.Stretch(4), GestureMath.resolveSheetDrop(SheetGrab.STRETCH, 3, 2, 52f, 0f, 26f, 30f, 24))
        assertEquals(SheetDrop.Stretch(1), GestureMath.resolveSheetDrop(SheetGrab.STRETCH, 3, 2, -200f, 0f, 26f, 30f, 24))
        assertEquals(SheetDrop.None, GestureMath.resolveSheetDrop(SheetGrab.STRETCH, 3, 2, 5f, 0f, 26f, 30f, 24))
        assertEquals(SheetDrop.None, GestureMath.resolveSheetDrop(SheetGrab.MOVE, 3, 1, 6f, 3f, 26f, 30f, 24))
        assertEquals(SheetDrop.Move(23), GestureMath.resolveSheetDrop(SheetGrab.MOVE, 20, 1, 400f, 0f, 26f, 30f, 24))
    }

    @Test
    fun layer_reorder_steps_one_per_row_pitch() {
        assertEquals(0, GestureMath.reorderSteps(29f, 30f))
        assertEquals(1, GestureMath.reorderSteps(31f, 30f))
        assertEquals(-2, GestureMath.reorderSteps(-61f, 30f))
    }

    // ---- sanity: unit normals ---------------------------------------------

    @Test
    fun normals_are_unit_length() {
        val n = GestureMath.ringNormal(cx + 10f, cy + 200f, cx, cy, 400f, 200f, square = false)
        assertTrue(abs(kotlin.math.hypot(n.first, n.second) - 1f) < 1e-4f)
    }
}
