package com.foggerz.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

class BrushMathTest {

    @Test
    fun grainSize_is256() {
        assertEquals(256, BrushMath.GRAIN_SIZE)
    }

    @Test
    fun buildGrain_hasSizeSquaredLength() {
        val grain = BrushMath.buildGrain(size = 8) { 0.5f }
        assertEquals(64, grain.size)
        val default = BrushMath.buildGrain(rand = { 0.5f })
        assertEquals(BrushMath.GRAIN_SIZE * BrushMath.GRAIN_SIZE, default.size)
    }

    @Test
    fun buildGrain_nonPositiveSizeFallsBackToDefault() {
        // JS: size || GRAIN_SIZE.
        val grain = BrushMath.buildGrain(size = 0) { 0.5f }
        assertEquals(BrushMath.GRAIN_SIZE * BrushMath.GRAIN_SIZE, grain.size)
    }

    @Test
    fun buildGrain_isDeterministicForSeededRand() {
        val rngA = Random(42)
        val rngB = Random(42)
        val first = BrushMath.buildGrain(size = 16) { rngA.nextFloat() }
        val second = BrushMath.buildGrain(size = 16) { rngB.nextFloat() }
        assertTrue(first.contentEquals(second))
    }

    @Test
    fun buildGrain_constantFieldStaysConstant() {
        // Blur of a constant field is the constant; 0.6c + 0.4c = c.
        val grain = BrushMath.buildGrain(size = 8) { 0.5f }
        assertTrue(grain.all { it == 0.5f })
    }

    @Test
    fun buildGrain_valuesStayInRange() {
        val rng = Random(7)
        val grain = BrushMath.buildGrain(size = 32) { rng.nextFloat() }
        assertTrue(grain.all { it in 0f..1f })
    }

    @Test
    fun buildGrain_blurMixIs60Blur40Raw() {
        // A single hot cell: its own output is (1/9)*0.6 + 1*0.4, a wrapped
        // neighbour's is (1/9)*0.6 + 0*0.4, a far cell's is 0.
        val size = 4
        var i = 0
        val grain = BrushMath.buildGrain(size = size) { if (i++ == 0) 1f else 0f }
        assertEquals((1f / 9f) * 0.6f + 0.4f, grain[0], EPS)
        assertEquals((1f / 9f) * 0.6f, grain[1], EPS) // neighbour in x
        assertEquals((1f / 9f) * 0.6f, grain[size], EPS) // neighbour in y
        assertEquals((1f / 9f) * 0.6f, grain[size * size - 1], EPS) // wrapped corner neighbour
        assertEquals(0f, grain[2 * size + 2], EPS) // not a neighbour (size 4: index 10, distance 2)
    }

    @Test
    fun sampleGrain_readsAndWraps() {
        val size = 4
        val grain = FloatArray(size * size) { it.toFloat() }
        assertEquals(0f, BrushMath.sampleGrain(grain, 0, 0, size), EPS)
        assertEquals(5f, BrushMath.sampleGrain(grain, 1, 1, size), EPS)
        // Wraps on both axes, including negatives.
        assertEquals(5f, BrushMath.sampleGrain(grain, 5, 5, size), EPS)
        assertEquals(5f, BrushMath.sampleGrain(grain, -3, -3, size), EPS)
        assertEquals(15f, BrushMath.sampleGrain(grain, -1, -1, size), EPS)
    }

    @Test
    fun sampleGrainAt_truncatesTowardZeroLikeJs() {
        val size = 4
        val grain = FloatArray(size * size) { it.toFloat() }
        assertEquals(5f, BrushMath.sampleGrainAt(grain, 1.9f, 1.2f, size), EPS)
        // JS -1.5|0 == -1 (toward zero), which wraps to index 3, not 2.
        assertEquals(15f, BrushMath.sampleGrainAt(grain, -1.5f, -1.5f, size), EPS)
    }

    @Test
    fun easeAngle_takesShortestPathAcrossWrap() {
        // From just above -pi to just below +pi the JS formula steps -0.2
        // (the short way), landing on the angle equivalent to the target.
        // The port copies the JS remainder formula exactly, including its
        // asymmetry: the reverse direction is not special-cased either.
        val cur = -PI + 0.1
        val tgt = PI - 0.1
        assertEquals(-PI, BrushMath.easeAngle(cur, tgt, 0.5), 1e-9)
        assertEquals(cur - 0.2, BrushMath.easeAngle(cur, tgt, 1.0), 1e-9)
    }

    @Test
    fun easeAngle_plainLerpWithoutWrap() {
        assertEquals(0.0, BrushMath.easeAngle(0.0, 1.0, 0.0), 1e-12)
        assertEquals(0.5, BrushMath.easeAngle(0.0, 1.0, 0.5), 1e-12)
        assertEquals(1.0, BrushMath.easeAngle(0.0, 1.0, 1.0), 1e-12)
        assertEquals(2.0, BrushMath.easeAngle(2.0, 2.0, 0.3), 1e-12)
    }

    @Test
    fun hexWithAlpha_formatsRgbaString() {
        assertEquals("rgba(136,0,87,0.5)", BrushMath.hexWithAlpha("#880057", 0.5))
        assertEquals("rgba(247,202,201,1)", BrushMath.hexWithAlpha("#f7cac9", 1.0))
        assertEquals("rgba(0,0,0,0)", BrushMath.hexWithAlpha("#000000", 0.0))
        assertEquals("rgba(255,255,255,0.25)", BrushMath.hexWithAlpha("#ffffff", 0.25))
    }

    @Test
    fun catmullRom_existingPortPassesThroughEndpoints() {
        // catmullRom was already present in MathUtil.kt (not re-ported in
        // BrushMath); this pins the JS endpoint property against it:
        // t=0 -> p1, t=1 -> p2.
        val p0 = Vec2(0f, 0f)
        val p1 = Vec2(1f, 2f)
        val p2 = Vec2(3f, 2f)
        val p3 = Vec2(4f, 0f)
        assertEquals(p1, catmullRom(p0, p1, p2, p3, 0f))
        assertEquals(p2, catmullRom(p0, p1, p2, p3, 1f))
        // JS basis at t=0.5 for collinear evenly spaced points gives the midpoint.
        val mid = catmullRom(Vec2(0f, 0f), Vec2(1f, 0f), Vec2(2f, 0f), Vec2(3f, 0f), 0.5f)
        assertEquals(1.5f, mid.x, EPS)
        assertEquals(0f, mid.y, EPS)
    }

    private companion object {
        const val EPS = 1e-4f
    }
}
