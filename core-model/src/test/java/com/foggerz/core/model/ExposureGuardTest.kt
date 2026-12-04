package com.foggerz.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared exposure-shrink guard used by every drag surface (ring + sheet). */
class ExposureGuardTest {

    private fun layer(id: String, vararg frames: Int) =
        Layer(id = id, name = id, cels = frames.associateWith { Cel(surfaceId = it.toLong() + 1) })

    private fun scene(vararg layers: Layer, frameCount: Int = 24) =
        Scene(id = "s", name = "S", frameCount = frameCount, layers = layers.toList(), playbackRange = 0 until frameCount)

    @Test
    fun shrink_blocked_when_other_layer_has_cel_in_removed_range() {
        // a: cel at 0 holds 0..5 (next cel at 6). b: cel at 4.
        val sc = scene(layer("a", 0, 6), layer("b", 4))
        // Shrinking a@0 to 2 removes frames 2..5 scene-wide -> b@4 would die.
        assertTrue(TimelineOps.exposureShrinkBlocked(sc, "a", 0, 2))
        // Shrinking only to 5 removes frame 5 -> b@4 survives.
        assertFalse(TimelineOps.exposureShrinkBlocked(sc, "a", 0, 5))
    }

    @Test
    fun stretch_and_noop_are_never_blocked() {
        val sc = scene(layer("a", 0, 6), layer("b", 1, 2, 3))
        assertFalse(TimelineOps.exposureShrinkBlocked(sc, "a", 0, 6))
        assertFalse(TimelineOps.exposureShrinkBlocked(sc, "a", 0, 9))
    }

    @Test
    fun own_layer_cels_do_not_block() {
        val sc = scene(layer("a", 0, 6), layer("b"))
        assertFalse(TimelineOps.exposureShrinkBlocked(sc, "a", 0, 1))
    }

    @Test
    fun no_cel_at_frame_is_not_blocked() {
        val sc = scene(layer("a", 0), layer("b", 3))
        assertFalse(TimelineOps.exposureShrinkBlocked(sc, "a", 2, 1))
        assertFalse(TimelineOps.exposureShrinkBlocked(sc, "missing", 0, 1))
    }
}
