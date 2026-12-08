package com.foggerz.feature.canvas

import com.foggerz.core.model.RadialPatterns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Device report #1 follow-up: light-sphere log flooding and unlogged frame changes. */
class ReportLoggingTest {

    private fun frameLines(s: StudioState) = s.sessionLog.filter { it.startsWith("frame -> ") }

    @Test
    fun lightGestureLogsOneLineOnRelease() {
        val s = StudioState()
        // The control sets the light per sample but logs only on release.
        repeat(200) { i -> s.lightAzimuth = 100f + i; s.lightElevation = 60f - i / 10f }
        s.logEvent(s.lightLog("drag"))
        val light = s.sessionLog.filter { it.startsWith("light sphere:") }
        assertEquals(1, light.size)
        assertEquals("light sphere: az 299 el 40 (drag)", light[0])
    }

    @Test
    fun lightSourceIsInStudioFansReleaseOnly() {
        val src = java.io.File("src/main/java/com/foggerz/feature/canvas/StudioFans.kt").readText()
        val lightBlock = src.substring(src.indexOf("fun LightSphereControl"), src.indexOf("// ---- FX"))
        assertTrue("light samples must not log", !lightBlock.contains("state.logEvent(\"light sphere"))
        assertTrue(lightBlock.contains("onDragEnd = { state.logEvent(state.lightLog("))
    }

    @Test
    fun eventBufferKeepsLongSessions() {
        val s = StudioState()
        s.logEvent("first event")
        repeat(1500) { s.logEvent("e$it") }
        assertTrue(s.sessionLog.contains("first event"))
        assertTrue(StudioState.SESSION_LOG_CAP >= 1000)
    }

    @Test
    fun setFrameLogsSourceAndCount() {
        val s = StudioState()
        s.setFrame(2, "sheet tap")
        assertEquals(listOf("frame -> 3 / ${s.scene.frameCount} (sheet tap)"), frameLines(s))
        s.setFrame(2, "sheet tap") // no change, no line
        assertEquals(1, frameLines(s).size)
    }

    @Test
    fun scrubGestureLogsOnceOnRelease() {
        val s = StudioState()
        s.beginFrameGesture("ring", "ring tap")
        s.setFrame(5, "ring")
        s.relabelFrameGesture("ring", "ring scrub")
        s.setFrame(9, "ring")
        s.setFrame(12, "ring")
        assertEquals(0, frameLines(s).size)
        s.endFrameGesture("ring")
        s.endFrameGesture("ring") // idempotent
        assertEquals(listOf("frame -> 13 / ${s.scene.frameCount} (ring scrub)"), frameLines(s))
    }

    @Test
    fun playbackLogsOnceOnStop() {
        val s = StudioState()
        s.togglePlay()
        repeat(4) { s.advancePlayback() }
        assertEquals(0, frameLines(s).size)
        s.togglePlay()
        assertEquals(listOf("frame -> ${s.currentFrame + 1} / ${s.scene.frameCount} (playback pause)"), frameLines(s))
    }

    @Test
    fun playbackThatDidNotMoveLogsNothing() {
        val s = StudioState()
        s.togglePlay()
        s.togglePlay()
        assertEquals(0, frameLines(s).size)
    }

    /**
     * Steven's session: JSON said frame 3 / 5 after the MD export said Frame 1/5,
     * with no frame event between. Re-applying a timing pattern shrinks the
     * scene and clamps the current frame; that clamp used to be silent.
     */
    @Test
    fun timingPatternClampIsLogged() {
        val s = StudioState()
        s.ensureActiveCel()
        s.setFrame(1, "test")
        s.ensureActiveCel()
        s.setExposure(0, 12)
        s.setExposure(1, 12)
        s.setFrame(s.scene.frameCount - 1, "test")
        val lastBefore = s.currentFrame
        val before = s.scene.frameCount
        val celsBefore = s.activeLayer.cels.keys.sorted()
        s.sessionLog.clear()
        s.applyHoldPattern(RadialPatterns.PATTERNS.first { it.id == "ones" })
        val n = s.scene.frameCount
        assertTrue("pattern shrank the timeline: $before -> $n, cels $celsBefore, log ${s.sessionLog}", n < before)
        assertTrue("current frame clamped: ${s.currentFrame} from $lastBefore, n=$n", s.currentFrame < lastBefore)
        assertTrue(s.sessionLog.toString(), s.sessionLog.contains("frame -> ${s.currentFrame + 1} / $n (timing pattern)"))
    }
}
