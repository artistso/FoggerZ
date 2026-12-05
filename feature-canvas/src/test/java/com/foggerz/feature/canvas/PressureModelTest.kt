package com.foggerz.feature.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pressure fix: a flat pressure channel (passive stylus / finger reporting
 * one constant, e.g. 0.300 on Steven's capture) must not draw uniform lines.
 */
class PressureModelTest {
    private val STYLUS = 2
    private val FINGER = 1

    /** Feeds a straight stroke at [speed] px/ms with constant raw pressure; returns outputs. */
    private fun stroke(m: PressureModel, tool: Int, raw: (Int) -> Float, speed: Float, n: Int = 40): List<Float> {
        val out = ArrayList<Float>()
        out += m.begin(tool, 0f, 0f, raw(0), 0L)
        for (i in 1 until n) out += m.next(i * speed * 8f, 0f, raw(i), i * 8L)
        return out
    }

    @Test
    fun flat_channel_synthesises_pressure_from_speed() {
        val m = PressureModel()
        val slow = stroke(m, FINGER, { 0.3f }, speed = 0.1f)
        assertFalse(m.live)
        val fast = stroke(m, FINGER, { 0.3f }, speed = 4f)
        assertTrue("slow ${slow.last()} vs fast ${fast.last()}", slow.last() > fast.last() + 0.3f)
        // Not stuck at the raw constant.
        assertTrue(slow.last() > 0.8f)
    }

    @Test
    fun flat_stroke_tapers_in() {
        val out = stroke(PressureModel(), FINGER, { 0.3f }, speed = 0.1f)
        assertTrue(out.first() < out[10])
    }

    @Test
    fun live_channel_follows_measured_pressure() {
        val m = PressureModel()
        val out = stroke(m, STYLUS, { i -> 0.1f + 0.02f * i }, speed = 1f)
        assertTrue(m.live)
        assertEquals(0.1f + 0.02f * 39, out.last(), 0.06f)
    }

    @Test
    fun a_tool_proven_live_starts_its_next_stroke_on_measured_pressure() {
        val m = PressureModel()
        stroke(m, STYLUS, { i -> 0.2f + 0.01f * i }, speed = 1f)
        val first = m.begin(STYLUS, 0f, 0f, 0.9f, 0L)
        assertTrue(m.live)
        assertEquals(0.9f, first, 1e-4f)
        // Another tool type is judged on its own.
        m.begin(FINGER, 0f, 0f, 0.3f, 0L)
        assertFalse(m.live)
    }

    @Test
    fun zero_or_nan_raw_pressure_is_handled() {
        val m = PressureModel()
        val out = stroke(m, FINGER, { if (it % 2 == 0) 0f else Float.NaN }, speed = 0.5f)
        assertTrue(out.all { it in 0f..1f && !it.isNaN() })
    }
}
