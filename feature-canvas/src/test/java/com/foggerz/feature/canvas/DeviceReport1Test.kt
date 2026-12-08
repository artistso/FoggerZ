package com.foggerz.feature.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.RgbaColor
import com.foggerz.core.common.Vec2
import com.foggerz.engine.gl.InputSample
import com.foggerz.engine.gl.PaintEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Regression tests for Steven's in-app device report #1 (2026-12-07). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
class DeviceReport1Test {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun sample(x: Float, y: Float, t: Long) = InputSample(Vec2(x, y), 1f, t)

    // ---- Item 1: a cancelled touch must not leave a dab -------------------

    @Test
    fun cancelledStrokeLeavesNoPixelsAndNoUndo() {
        val e = CpuPaintEngine(64, 64)
        var stats: PaintEngine.StrokeStats? = null
        e.onStrokeStats = { stats = it }
        e.beginStroke(1L, DefaultBrushes.round, RgbaColor(0f, 0f, 0f, 1f), sample(10f, 32f, 0))
        for (i in 1..20) e.extendStroke(sample(10f + i * 2f, 32f, i * 16L))
        assertTrue("stroke paints while wet", e.pixels(1L).any { it != 0 })
        e.cancelStroke()
        assertTrue("cancel restores the cel", e.pixels(1L).all { it == 0 })
        assertFalse("cancel pushes no undo", e.undo())
        assertEquals("cancel reports no stroke", null, stats)
        e.endStroke() // a late UP after the cancel is a no-op
        assertTrue(e.pixels(1L).all { it == 0 })
    }

    @Test
    fun legitTapStillLeavesADot() {
        val e = CpuPaintEngine(64, 64)
        var stats: PaintEngine.StrokeStats? = null
        e.onStrokeStats = { stats = it }
        e.beginStroke(1L, DefaultBrushes.round, RgbaColor(0f, 0f, 0f, 1f), sample(32f, 32f, 0))
        e.endStroke()
        assertTrue("a tap leaves a dot", e.pixels(1L).any { it != 0 })
        assertNotNull("a tap reports a stroke", stats)
        assertTrue("a tap is undoable", e.undo())
    }

    @Test
    fun onlyYoungShortCancelsAreDiscarded() {
        assertTrue("chrome claim right after down", GestureMath.discardCancelledStroke(30, 2f, 60f))
        assertFalse("long-running stroke keeps", GestureMath.discardCancelledStroke(900, 2f, 60f))
        assertFalse("travelled stroke keeps", GestureMath.discardCancelledStroke(100, 200f, 60f))
    }

    @Test
    fun fanHullCoversKidsGapsAndOrb() {
        val kids = listOf(
            GestureMath.Puck(100f, 100f, 48f, 0),
            GestureMath.Puck(200f, 160f, 48f, 1),
        )
        val hull = GestureMath.fanHull(kids, Offset(30f, 130f), pad = 8f)!!
        assertTrue("gap between kids", GestureMath.hits(hull, 150f, 130f))
        assertTrue("the orb itself", GestureMath.hits(hull, 30f, 130f))
        assertFalse("far canvas", GestureMath.hits(hull, 400f, 400f))
    }

    // ---- Item 2: frame logs carry the frame count -------------------------

    @Test
    fun frameLogShowsClampedFrameOverCount() {
        val s = StudioState()
        s.setFrame(99)
        assertEquals("frame -> ${s.scene.frameCount} / ${s.scene.frameCount} (ring tap)", s.frameLog("ring tap"))
    }

    // ---- Item 5: build info in the report ---------------------------------

    @Test
    fun reportJsonCarriesBuildInfo() {
        val old = BuildInfo.current
        try {
            BuildInfo.current = BuildInfo("0.1.0-test", 7, "abc1234d", "grok/foggerz-device-report-1", "debug")
            val json = StudioState().reportJson()
            assertTrue(json, json.contains("\"build\": {\"versionName\": \"0.1.0-test\""))
            assertTrue(json, json.contains("\"gitSha\": \"abc1234d\""))
            assertTrue(json, json.contains("\"branch\": \"grok/foggerz-device-report-1\""))
        } finally {
            BuildInfo.current = old
        }
    }

    // ---- Items 1 + 3 on the real screen: chrome taps never paint ----------

    private fun launch(seed: StudioUiSeed = StudioUiSeed()): StudioState {
        val state = StudioState()
        compose.setContent { StudioScreen(state = state, initialUi = seed.copy(overlay = seed.overlay ?: "")) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        return state
    }

    private fun strokes(state: StudioState) = state.sessionLog.count { it.startsWith("stroke:") }

    @Test
    fun fanKidPickSelectsBrushAndDoesNotPaint() {
        val state = launch(StudioUiSeed(fans = FanStack(open = listOf("TOOLS"))))
        compose.onAllNodesWithText("Pencil", ignoreCase = true)[0].performClick()
        compose.waitForIdle()
        assertEquals("pencil", state.brush.id)
        assertEquals("no stroke from a fan pick", 0, strokes(state))
    }

    @Test
    fun orbTogglesAreLoggedAndDoNotPaint() {
        val state = launch()
        repeat(3) {
            compose.onAllNodesWithText("FX")[0].performClick()
            compose.waitForIdle()
        }
        val orbLogs = state.sessionLog.filter { it.startsWith("orb: FX") }
        assertEquals(listOf("orb: FX -> opened", "orb: FX -> closed", "orb: FX -> opened"), orbLogs)
        assertEquals("no stroke from orb taps", 0, strokes(state))
    }

    private fun assertKidHittable(orb: String, kid: String) {
        val state = launch(StudioUiSeed(fans = FanStack(open = listOf(orb))))
        compose.onAllNodesWithText(kid, ignoreCase = true)[0].performClick()
        compose.waitForIdle()
        assertTrue("$orb/$kid pick logged: ${state.sessionLog}", state.sessionLog.any { it.equals("fan pick: $kid", ignoreCase = true) })
        assertEquals("no stroke from $orb/$kid", 0, strokes(state))
    }

    @Test fun toolsKidHittable() = assertKidHittable("TOOLS", "Marker")
    @Test fun lineKidHittable() = assertKidHittable("LINE", "RECT")
    @Test fun actionsKidHittable() = assertKidHittable("ACTIONS", "UNDO")
    @Test fun themesKidHittable() = assertKidHittable("THEMES", "Sapphire")

    @Test
    fun legitCanvasTapStillPaints() {
        val state = launch()
        compose.onRoot().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue("a plain tap on the paper is a dot: ${state.sessionLog}", strokes(state) >= 1)
    }
}
