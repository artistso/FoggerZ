package com.foggerz.feature.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Collision-aware fan layout (glass polish): no two kid footprints (disc +
 * caption) touch, nothing lands on another orb or past the stage margin,
 * crowded fans spill onto a second ring, captions are ≥ 10 sp.
 */
class FanLayoutTest {

    private val tools = listOf("Pencil", "Ink Pen", "Round", "Airbrush", "Marker", "Eraser", "LIBRARY", "PICK", "FILL")
    private val line = listOf("PEN", "LINE", "RECT", "OVAL")
    private val actions = listOf("UNDO", "REDO", "REPORT .JSON", "REPORT .MD", "OPEN", "SAVE", "EXPORT", "NEW", "FIT", "100%")
    private val themes = listOf("ROSE", "BLUE", "GRAPHITE")
    // The web build's crowded TOOLS fan (screenshot 3): proves the layout scales.
    private val crowded = listOf(
        "PALM", "STYLUS", "VIDEO", "GIF", "COMPARE", "FUTURE", "PAST", "O-LAY", "TINT 50", "GHOST 34",
        "O-DEPTH 2", "SHOW", "CLEAR", "UNDO", "TEXT", "PICK", "PEN", "FULL", "EXPAND", "OPACITY 100", "SIZE 14", "CUSTOM",
    )

    private data class Stage(val name: String, val w: Float, val h: Float)
    private val stages = listOf(
        Stage("tablet landscape", 1100f, 520f),
        Stage("tablet, sheet open", 1100f, 380f),
        Stage("Moto G Stylus landscape", 880f, 300f),
        Stage("Moto G Stylus portrait", 390f, 640f),
    )

    /** Orbs as StudioScreen lays them out: left rail 2 orbs, right rail 4, centred. */
    private fun orbs(s: Stage): Map<String, Pair<Float, Float>> {
        val lx = 27f; val rx = s.w - 27f; val cy = s.h / 2f
        return mapOf(
            "TOOLS" to (lx to cy - 50f), "LINE" to (lx to cy + 50f),
            "COLOR" to (rx to cy - 132f), "FX" to (rx to cy - 44f),
            "ACTIONS" to (rx to cy + 44f), "THEMES" to (rx to cy + 132f),
        )
    }

    private fun layout(s: Stage, orb: String, labels: List<String>, swatch: Boolean = false): List<GestureMath.Puck> {
        val o = orbs(s)
        val (ax, ay) = o.getValue(orb)
        val left = orb == "TOOLS" || orb == "LINE"
        val obstacles = o.values.map { (x, y) -> GestureMath.orbRect(x, y) }
        return GestureMath.layoutFan(labels.map { GestureMath.captionWidth(it, swatch) }, left, ax, ay, s.w, s.h, obstacles)
    }

    private val fans = listOf(
        Triple("TOOLS", tools, false), Triple("LINE", line, false),
        Triple("ACTIONS", actions, false), Triple("THEMES", themes, true),
    )

    @Test
    fun no_two_kid_footprints_touch_including_captions() {
        for (s in stages) for ((orb, labels, sw) in fans) {
            val p = layout(s, orb, labels, sw)
            assertEquals(labels.size, p.size)
            for (i in p.indices) for (j in i + 1 until p.size) {
                assertFalse(
                    "${s.name} $orb ${labels[i]} vs ${labels[j]}",
                    GestureMath.overlaps(GestureMath.rectOf(p[i]), GestureMath.rectOf(p[j])),
                )
            }
        }
    }

    @Test
    fun kids_stay_inside_the_stage_margin() {
        for (s in stages) for ((orb, labels, sw) in fans) {
            for (p in layout(s, orb, labels, sw)) {
                val m = GestureMath.EDGE_MARGIN - 0.01f
                assertTrue("${s.name} $orb left", p.left >= m)
                assertTrue("${s.name} $orb right", p.right <= s.w - m)
                assertTrue("${s.name} $orb top", p.top >= m)
                assertTrue("${s.name} $orb bottom", p.bottom <= s.h - m)
            }
        }
    }

    @Test
    fun kids_never_sit_on_an_orb() {
        for (s in stages) for ((orb, labels, sw) in fans) {
            val obstacles = orbs(s).values.map { (x, y) -> GestureMath.orbRect(x, y) }
            for (p in layout(s, orb, labels, sw)) for (o in obstacles) {
                assertFalse("${s.name} $orb", GestureMath.overlaps(GestureMath.rectOf(p), o))
            }
        }
    }

    @Test
    fun crowded_fans_use_a_second_ring_and_still_fit_on_a_tablet() {
        val s = stages[0]
        val p = layout(s, "TOOLS", crowded)
        assertEquals(crowded.size, p.size)
        assertTrue(p.map { it.ring }.distinct().size >= 2)
        for (i in p.indices) for (j in i + 1 until p.size) {
            assertFalse(GestureMath.overlaps(GestureMath.rectOf(p[i]), GestureMath.rectOf(p[j])))
        }
        assertTrue(p.all { it.bottom <= s.h && it.top >= 0f })
    }

    @Test
    fun small_fans_stay_on_one_ring_level_with_the_orb() {
        val s = stages[0]
        val p = layout(s, "LINE", line)
        assertTrue(p.all { it.ring == 0 })
        val ay = orbs(s).getValue("LINE").second
        val mean = p.map { it.cy }.average().toFloat()
        assertEquals(ay, mean, 40f) // centred on its orb, not drifted to a corner
    }

    @Test
    fun kids_read_top_to_bottom_within_a_ring() {
        val p = layout(stages[0], "ACTIONS", actions)
        for (ring in p.map { it.ring }.distinct()) {
            val ys = p.filter { it.ring == ring }.map { it.cy }
            assertEquals(ys.sorted(), ys)
        }
    }

    @Test
    fun captions_are_at_least_ten_sp_and_short_labels_sit_inside_the_disc() {
        assertTrue(GestureMath.CAPTION_SP >= 10f)
        assertEquals(null, GestureMath.captionWidth("PICK"))
        assertTrue((GestureMath.captionWidth("REPORT .JSON") ?: 0f) > GestureMath.INNER_PUCK)
        // Theme swatches always caption (the disc is the colour).
        assertTrue(GestureMath.captionWidth("ROSE", forceCaption = true) != null)
    }

    @Test
    fun fans_open_away_from_their_rail() {
        val s = stages[0]
        assertTrue(layout(s, "TOOLS", tools).all { it.cx > 27f })
        assertTrue(layout(s, "ACTIONS", actions).all { it.cx < s.w - 27f })
    }

    @Test
    fun beads_under_a_fan_are_shielded_and_others_are_not() {
        val p = layout(stages[0], "TOOLS", tools)
        val k = p.first()
        assertTrue(GestureMath.underFan(k.cx, k.cy, p))
        assertFalse(GestureMath.underFan(stages[0].w - 5f, 5f, p))
    }
}
