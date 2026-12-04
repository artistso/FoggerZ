package com.foggerz.feature.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Fan-out + brush-pick fixes: geometry stays on-stage, discs never overlap, captions are tappable. */
class FanGeometryTest {

    // Galaxy Tab S10+-ish stage in dp (landscape, sheet strip closed / open).
    private val stageW = 1100f
    private val tall = 520f
    private val short = 360f

    // The real fans: TOOLS 9 (6 brushes + LIBRARY/PICK/FILL), LINE 4, ACTIONS 10, THEMES 3.
    private val counts = listOf(3, 4, 9, 10)

    @Test
    fun pucks_never_overlap() {
        for (n in counts) {
            val pucks = GestureMath.fanPucks(n, leftSide = true, anchorX = 27f, anchorY = tall / 2, stageW = stageW, stageH = tall)
            for (i in pucks.indices) for (j in i + 1 until pucks.size) {
                val a = pucks[i]; val b = pucks[j]
                val d = hypot(a.cx - b.cx, a.cy - b.cy)
                assertTrue("n=$n $i/$j d=$d", d >= (a.diameter + b.diameter) / 2f)
            }
        }
    }

    @Test
    fun fan_stays_inside_the_stage_even_from_a_rail_slid_to_the_edge() {
        for (h in listOf(tall, short)) for (n in counts) for (anchorY in listOf(0f, 40f, h / 2, h - 30f, h)) {
            for (left in listOf(true, false)) {
                val ax = if (left) 27f else stageW - 27f
                val pucks = GestureMath.fanPucks(n, left, ax, anchorY, stageW, h)
                for (p in pucks) {
                    val r = p.diameter / 2f
                    assertTrue("top n=$n h=$h ay=$anchorY", p.cy - r >= -0.01f)
                    assertTrue("bottom n=$n h=$h ay=$anchorY", p.cy + r + GestureMath.CAPTION_DP <= h + 0.01f)
                    assertTrue("x n=$n", p.cx - r >= -0.01f && p.cx + r <= stageW + 0.01f)
                }
            }
        }
    }

    @Test
    fun fans_open_away_from_their_edge() {
        val l = GestureMath.fanPucks(9, true, 27f, tall / 2, stageW, tall)
        val r = GestureMath.fanPucks(9, false, stageW - 27f, tall / 2, stageW, tall)
        assertTrue(l.all { it.cx > 27f })
        assertTrue(r.all { it.cx < stageW - 27f })
    }

    @Test
    fun fan_anchors_on_the_measured_orb_when_it_fits() {
        val p = GestureMath.fanPucks(1, true, 27f, 200f, stageW, tall)
        assertEquals(200f, p.single().cy, 0.01f) // single puck sits level with its orb
    }

    @Test
    fun the_caption_under_a_disc_is_part_of_the_tap_target() {
        // Brush kids show their name UNDER a blank disc; tapping the name
        // must pick the brush (it used to fall through to the canvas).
        val p = GestureMath.fanPucks(9, true, 27f, tall / 2, stageW, tall)[0]
        val rect = GestureMath.kidHitRect(p)
        val captionY = p.cy + p.diameter / 2f + GestureMath.CAPTION_DP / 2f
        assertTrue(GestureMath.hits(rect, p.cx, captionY))
        assertTrue(GestureMath.hits(rect, p.cx, p.cy))
        assertTrue(!GestureMath.hits(rect, p.cx, p.cy + p.diameter))
    }
}
