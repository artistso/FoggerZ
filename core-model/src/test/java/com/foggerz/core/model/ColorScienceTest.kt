package com.foggerz.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorScienceTest {

    @Test
    fun conceptRampMatchesBoardHex() {
        assertEquals(0xFF880057.toInt(), ColorScience.DEEP_MAGENTA.toArgb())
        assertEquals(0xFFBB0037.toInt(), ColorScience.SHADOW_MAGENTA.toArgb())
        assertEquals(0xFFF7CAC9.toInt(), ColorScience.ROSE_QUARTZ.toArgb())
        assertEquals(0xFFFFF0F3.toInt(), ColorScience.BLUSH_WHITE.toArgb())
        assertEquals(0xFF1A001A.toInt(), ColorScience.DEEP_VIOLET.toArgb())
    }

    @Test
    fun rampLuminanceIsMonotonic() {
        val ramp = ValueRamp.forColor(RgbaColor(0.3f, 0.5f, 0.9f, 1f))
        val lums = ramp.stops.map { ColorScience.luminance(it) }
        for (i in 1 until lums.size) {
            assertTrue("stop $i (${lums[i]}) should be >= stop ${i - 1} (${lums[i - 1]})", lums[i] >= lums[i - 1] - 0.02f)
        }
    }

    @Test
    fun rampMidIsTheBaseColor() {
        val base = RgbaColor(0.2f, 0.7f, 0.4f, 1f)
        assertEquals(base, ValueRamp.forColor(base).mid)
    }

    @Test
    fun rampShadowIsPulledTowardMagenta() {
        // A neutral grey's shadow should gain red over blue (magenta pull).
        val ramp = ValueRamp.forColor(RgbaColor(0.5f, 0.5f, 0.5f, 1f))
        assertTrue(ramp.shadow.r > ramp.shadow.b)
        // And the deep stop leans violet: blue >= green, red present but low.
        assertTrue(ramp.deep.b >= ramp.deep.g)
    }

    @Test
    fun blackBaseStillGetsVioletDeep() {
        val ramp = ValueRamp.forColor(RgbaColor(0f, 0f, 0f, 1f))
        // Blacks sit in deep violet, never neutral zero.
        assertTrue(ColorScience.luminance(ramp.deep) > 0.005f)
        assertTrue(ramp.deep.b > ramp.deep.g)
    }

    @Test
    fun warmShiftsTowardAmber() {
        val cool = RgbaColor(0.3f, 0.4f, 0.9f, 1f)
        val warmed = LightingArchitecture.warm(cool, 1f)
        assertTrue(warmed.r > cool.r)
        assertTrue(warmed.b < cool.b)
    }

    @Test
    fun developLiftsMidtones() {
        val mid = RgbaColor(0.25f, 0.25f, 0.25f, 1f)
        val developed = LightingArchitecture.develop(mid, 0.6f)
        assertTrue(developed.r > mid.r)
    }
}
