package com.foggerz.engine.gl

import com.foggerz.core.common.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins Brush Engine V2 semantics: radius.js continuity guard + filters.js
 *  time-aware smoothing (web/brush-engine-v2). */
class BrushV2Test {

    private fun dab(size: Float, timeMs: Long, x: Float = 0f) =
        Dab(Vec2(x, 0f), size, 0f, 1f, timeMs)

    @Test fun guardPassesFirstDabThrough() {
        val guard = RadiusContinuityGuard(size = 14f)
        val out = guard.apply(dab(20f, 0L), strokeStart = true)
        assertEquals(20f, out.size, 1e-6f)
        assertEquals(0, guard.clampedCount)
    }

    @Test fun guardClampsSuddenRadiusJump() {
        val guard = RadiusContinuityGuard(size = 14f)
        guard.apply(dab(4f, 0L), strokeStart = true) // radius 2
        val out = guard.apply(dab(32f, 16L)) // radius 16 in one step
        // allowance = 0.35 + 0 dist + 16ms * 0.049 = 1.134 -> radius <= 3.134
        assertTrue("guarded size ${out.size} should be far below 32", out.size < 7f)
        assertTrue(out.size > 4f)
        assertEquals(1, guard.clampedCount)
    }

    @Test fun guardResetsAfterGap() {
        val guard = RadiusContinuityGuard(size = 14f)
        guard.apply(dab(4f, 0L), strokeStart = true)
        val out = guard.apply(dab(32f, 500L)) // 500ms > 80ms reset gap
        assertEquals(32f, out.size, 1e-6f)
        assertEquals(0, guard.clampedCount)
    }

    @Test fun guardDisabledPassesThrough() {
        val guard = RadiusContinuityGuard(enabled = false, size = 14f)
        guard.apply(dab(4f, 0L), strokeStart = true)
        val out = guard.apply(dab(32f, 16L))
        assertEquals(32f, out.size, 1e-6f)
    }

    @Test fun fallsAreLooserThanRises() {
        val rise = RadiusContinuityGuard(size = 14f)
        rise.apply(dab(4f, 0L), strokeStart = true)
        val risen = rise.apply(dab(32f, 16L))
        val fall = RadiusContinuityGuard(size = 14f)
        fall.apply(dab(32f, 0L), strokeStart = true)
        val fallen = fall.apply(dab(4f, 16L))
        val riseDelta = risen.size - 4f
        val fallDelta = 32f - fallen.size
        assertTrue("fall allowance ($fallDelta) should exceed rise ($riseDelta)", fallDelta > riseDelta)
    }

    @Test fun alphaMatchesLegacyAtSixtyHertz() {
        // retention 0.5 per frame -> alpha 0.5 at one frame, 0.75 at two.
        assertEquals(0.5f, StrokeFilterV2.alphaForDt(0.5f, 17L), 0.02f)
        assertEquals(0.75f, StrokeFilterV2.alphaForDt(0.5f, 33L), 0.02f)
        assertEquals(0f, StrokeFilterV2.alphaForDt(0.5f, 0L), 1e-6f)
    }

    @Test fun timeConstantAlphaFollowsJsFormula() {
        // 1 - exp(-dt/tau): dt=tau -> ~0.632
        assertEquals(0.632f, StrokeFilterV2.alphaForTimeConstant(50L, 50f), 0.01f)
        assertEquals(0f, StrokeFilterV2.alphaForTimeConstant(0L, 50f), 1e-6f)
    }

    @Test fun smoothTowardMovesByAlpha() {
        val out = StrokeFilterV2.smoothToward(Vec2(0f, 0f), Vec2(10f, 0f), 0.5f, 17L)
        assertEquals(5f, out.x, 0.3f)
        assertEquals(0f, out.y, 1e-6f)
    }
}
