package com.foggerz.feature.canvas

import com.foggerz.core.common.Vec2
import com.foggerz.core.model.Cel
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.ProjectPaper
import com.foggerz.core.model.ProjectTemplates
import com.foggerz.core.model.RgbaColor
import com.foggerz.engine.gl.InputSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** InkFrame parity pass: the behaviour ported from artistso/inkframesv5. */
class InkFrameParityTest {

    // ---- Defaults + templates ------------------------------------------------

    @Test
    fun defaultDocumentIsInkFramesClassicSketch() {
        val s = StudioState()
        assertEquals(1024, s.project.canvas.widthPx)
        assertEquals(768, s.project.canvas.heightPx)
        assertEquals(1, s.scene.frameCount)
        assertEquals(12, s.project.canvas.fps)
        assertEquals(ProjectPaper.BLUSH.argb, s.paperArgb)
        assertFalse("InkFrame opens on paper, not the checker", s.showChecker)
    }

    @Test
    fun sixStartTemplatesWithinTabletSafeBounds() {
        assertEquals(6, ProjectTemplates.all.size)
        assertEquals(ProjectTemplates.all.size, ProjectTemplates.all.map { it.id }.toSet().size)
        for (t in ProjectTemplates.all) {
            assertTrue(t.id, t.widthPx in ProjectTemplates.DIMENSION_RANGE && t.heightPx in ProjectTemplates.DIMENSION_RANGE)
            assertTrue(t.id, t.frameCount in 1..ProjectTemplates.MAX_FRAMES)
            val p = ProjectTemplates.create(t)
            assertEquals(t.frameCount, p.activeScene!!.frameCount)
        }
        assertEquals(120, ProjectTemplates.MAX_FRAMES)
        assertTrue(runCatching { ProjectTemplates.createCustom("x", 5000, 100, 12, 1, ProjectPaper.WHITE) }.isFailure)
        assertTrue(runCatching { ProjectTemplates.createCustom("x", 800, 600, 12, 121, ProjectPaper.WHITE) }.isFailure)
    }

    @Test
    fun startFromTemplateReplacesTheProject() {
        val s = StudioState()
        val hd = ProjectTemplates.all.first { it.id == "hd" }
        s.startFromTemplate(hd)
        assertEquals(1280, s.project.canvas.widthPx)
        assertEquals(12, s.scene.frameCount)
        assertEquals(0, s.currentFrame)
    }

    @Test
    fun paperCyclesThroughInkFramePresets() {
        val s = StudioState()
        val seen = (0 until 4).map { s.cyclePaper(); s.paperArgb }.toSet()
        assertEquals(4, seen.size)
    }

    // ---- Frame ops (exposure model) -----------------------------------------

    /** A state whose frames 0..n-1 each hold a distinct cel (surface 100+f). */
    private fun distinct(n: Int): StudioState = longState(n).apply {
        updateLayer(activeLayerId) { l -> l.copy(cels = (0 until n).associateWith { Cel(surfaceId = 100L + it) }) }
    }
    private fun shows(s: StudioState) = (0 until s.scene.frameCount).map { s.activeLayer.celAt(it)?.surfaceId }

    @Test
    fun reverseFramesReversesTheTimeline() {
        val s = distinct(4)
        s.reverseFrames()
        assertEquals(listOf(103L, 102L, 101L, 100L), shows(s))
    }

    @Test
    fun pingPongAppendsTheReversedInterior() {
        val s = distinct(3)
        s.pingPongFrames()
        assertEquals(4, s.scene.frameCount) // A B C + B'
        assertEquals(listOf(100L, 101L, 102L), shows(s).take(3))
        assertNotNull(shows(s)[3])
    }

    @Test
    fun insertBlankKeepsTheFollowingHold() {
        val s = longState(4)
        s.updateLayer(s.activeLayerId) { it.copy(cels = mapOf(0 to Cel(surfaceId = 7L))) } // one cel held 0..3
        s.insertBlankFrames(2)
        assertEquals(6, s.scene.frameCount)
        val v = shows(s)
        assertEquals(7L, v[0])
        assertTrue(v[1] != 7L && v[2] != 7L && v[1] != v[2])
        assertEquals("frame after the run keeps showing the held drawing", 7L, v[3])
        assertEquals(1, s.currentFrame)
    }

    @Test
    fun insertIsCappedAt120Frames() {
        val s = longState(118)
        s.insertBlankFrames(10)
        assertEquals(120, s.scene.frameCount)
        s.insertBlankFrames(1)
        assertEquals(120, s.scene.frameCount)
    }

    @Test
    fun deleteSelectedFramesButNeverTheLast() {
        val s = distinct(4)
        s.toggleFrameSelection(1); s.toggleFrameSelection(2)
        s.deleteFrames()
        assertEquals(2, s.scene.frameCount)
        assertEquals(listOf(100L, 103L), shows(s))
        val one = distinct(1)
        one.deleteFrames()
        assertEquals(1, one.scene.frameCount)
    }

    @Test
    fun onTwosDoublesEveryExposure() {
        val s = distinct(3)
        s.selectAllFrames()
        s.setOnTwos()
        assertEquals(6, s.scene.frameCount)
        assertEquals(listOf(100L, 100L, 101L, 101L, 102L, 102L), shows(s))
    }

    @Test
    fun symmetryCyclesTheWebSteps() {
        val s = StudioState()
        val seen = StudioState.SYM_STEPS.map { s.cycleSymmetry(); s.symmetry }
        assertEquals(StudioState.SYM_STEPS.drop(1) + StudioState.SYM_STEPS.first(), seen)
    }

    // ---- Themes + glyphs -------------------------------------------------------

    @Test
    fun eightInkFrameThemes() {
        assertEquals(8, GlassThemeKind.entries.size)
        for (k in GlassThemeKind.entries) assertNotNull(GlassPalettes[k])
    }

    @Test
    fun everyGlyphTheStudioUsesIsDrawn() {
        val src = java.io.File("src/main/java/com/foggerz/feature/canvas/StudioScreen.kt").readText()
        val used = Regex("glyph = \"([a-z]+)\"").findAll(src).map { it.groupValues[1] }.toSet()
        assertTrue(used.size > 20)
        val missing = used - InkGlyphs.all.keys
        assertTrue("glyphs without a drawing: $missing", missing.isEmpty())
    }

    // ---- Gesture math ------------------------------------------------------------

    @Test
    fun bottomFansOpenUpwards() {
        val pucks = GestureMath.layoutFan(List(6) { null }, leftSide = true, anchorX = 600f, anchorY = 700f,
            stageW = 1200f, stageH = 760f, opensUp = true)
        assertEquals(6, pucks.size)
        assertTrue(pucks.all { it.cy < 700f })
    }

    @Test
    fun multiFingerTapsAreQuickAndStill() {
        assertEquals(2, GestureMath.isMultiFingerTap(2, 120, false))
        assertEquals(3, GestureMath.isMultiFingerTap(3, 200, false))
        assertEquals(0, GestureMath.isMultiFingerTap(2, 600, false))
        assertEquals(0, GestureMath.isMultiFingerTap(2, 120, true))
        assertEquals(0, GestureMath.isMultiFingerTap(1, 120, false))
    }

    @Test
    fun quickShapeSnapsLinesAndEllipsesButNotScribbles() {
        val line = (0..30).map { Vec2(10f + it * 10f, 50f + (if (it % 2 == 0) 1f else -1f)) }
        assertEquals("line", GestureMath.quickShape(line)?.first)
        val circle = (0..40).map { val t = it / 40.0 * 2 * Math.PI; Vec2((200 + 80 * Math.cos(t)).toFloat(), (200 + 60 * Math.sin(t)).toFloat()) }
        assertEquals("ellipse", GestureMath.quickShape(circle)?.first)
        val zig = (0..30).map { Vec2(it * 8f, if (it % 2 == 0) 0f else 60f) }
        assertNull(GestureMath.quickShape(zig))
    }

    @Test
    fun palmRejection() {
        assertTrue(GestureMath.isPalm(40f, Long.MAX_VALUE))
        assertTrue(GestureMath.isPalm(10f, 100))
        assertFalse(GestureMath.isPalm(10f, 5_000))
    }

    // ---- Pixel FX + selection ---------------------------------------------------

    @Test
    fun underPaperFillsTransparencyOnly() {
        val px = intArrayOf(0, 0xFF112233.toInt())
        val out = PixelFx.underPaper(px, ProjectPaper.BLUSH.argb)
        assertEquals(ProjectPaper.BLUSH.argb, out[0])
        assertEquals(0xFF112233.toInt(), out[1])
    }

    @Test
    fun rectMaskAndMoveMasked() {
        val w = 8; val h = 8
        val px = IntArray(w * h)
        px[1 * w + 1] = 0xFFFF0000.toInt()
        val mask = PixelFx.rectMask(w, h, 0f, 0f, 3f, 3f)
        assertEquals(9, mask.count { it })
        PixelFx.moveMasked(px, w, h, mask, 4, 4, copy = false)
        assertEquals(0, px[1 * w + 1])
        assertEquals(0xFFFF0000.toInt(), px[5 * w + 5])
        assertEquals(1, PixelFx.deleteMasked(px, PixelFx.rectMask(w, h, 4f, 4f, 7f, 7f)))
        assertTrue(px.all { it == 0 })
    }

    @Test
    fun chromaAndBloomChangeLitPixels() {
        val w = 16; val h = 16
        val px = IntArray(w * h)
        for (y in 6..9) for (x in 6..9) px[y * w + x] = 0xFFFFFFFF.toInt()
        val before = px.copyOf()
        assertTrue(PixelFx.chroma(px, w, h, 2))
        assertFalse(before.contentEquals(px))
        val b = before.copyOf()
        assertTrue(PixelFx.bloom(b, w, h))
        assertTrue(b.count { it != 0 } > before.count { it != 0 })
    }

    // ---- Brushes on the CPU engine ------------------------------------------------

    @Test
    fun everyInkFrameBrushLeavesPaint() {
        val red = RgbaColor.fromArgb(0xFFE0446B.toInt())
        // Smudge only pulls existing paint (web smudge), so it is tested below.
        for (b in DefaultBrushes.inkFrame.filter { it.id != "eraser" && it.id != "smudge" }) {
            val e = CpuPaintEngine(96, 96)
            e.beginStroke(1L, b.copy(sizePx = minOf(b.sizePx, 24f)), red, InputSample(Vec2(20f, 48f), 0.8f, 0))
            for (i in 1..12) e.extendStroke(InputSample(Vec2(20f + i * 5f, 48f), 0.8f, i * 8L))
            e.endStroke()
            assertTrue("${b.id} painted nothing", e.pixels(1L).any { (it ushr 24) != 0 })
        }
        assertEquals(10, DefaultBrushes.inkFrame.size)
    }

    @Test
    fun smudgePullsExistingPaint() {
        val e = CpuPaintEngine(96, 96)
        val px = e.pixels(1L)
        for (y in 0 until 96) for (x in 40..48) px[y * 96 + x] = 0xFF2040E0.toInt()
        val before = px.copyOf()
        val red = RgbaColor.fromArgb(0xFFE0446B.toInt())
        e.beginStroke(1L, DefaultBrushes.smudge.copy(sizePx = 20f), red, InputSample(Vec2(30f, 48f), 0.8f, 0))
        for (i in 1..12) e.extendStroke(InputSample(Vec2(30f + i * 4f, 48f), 0.8f, i * 8L))
        e.endStroke()
        assertFalse("smudge moved nothing", before.contentEquals(e.pixels(1L)))
        assertTrue("smudge never adds its own colour", e.pixels(1L).none { it == 0xFFE0446B.toInt() })
    }

    @Test
    fun applyOpIsOneUndoStep() {
        val e = CpuPaintEngine(16, 16)
        e.pixels(1L)[0] = 0xFF000000.toInt()
        assertTrue(e.applyOp(1L) { it.fill(0xFF00FF00.toInt()) })
        assertEquals(0xFF00FF00.toInt(), e.pixels(1L)[5])
        assertTrue(e.undo())
        assertEquals(0xFF000000.toInt(), e.pixels(1L)[0])
        assertEquals(0, e.pixels(1L)[5])
        assertFalse("a no-op is not an undo step", e.applyOp(1L) { })
    }

    // ---- Gallery ----------------------------------------------------------------

    @Test
    fun galleryKeepsFourCanvasesInCreationOrder() {
        val dir = kotlin.io.path.createTempDirectory("gallery").toFile()
        try {
            val g = GalleryStore(dir)
            for (i in 1..4) g.write("p$i", "Canvas $i", "1024×768 · 1f", modified = 1000L * i)
            assertTrue(g.isFull)
            g.write("p1", "Canvas 1 renamed", "x", modified = 9000L) // update keeps its slot
            assertEquals(listOf("p1", "p2", "p3", "p4"), g.list().map { it.id })
            assertEquals("Canvas 1 renamed", g.list().first().name)
            g.delete("p2")
            assertFalse(g.isFull)
            assertFalse(g.has("p2"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
