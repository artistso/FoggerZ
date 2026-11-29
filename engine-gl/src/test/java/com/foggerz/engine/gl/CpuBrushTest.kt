package com.foggerz.engine.gl

import com.foggerz.core.common.Vec2
import com.foggerz.core.model.BrushKind
import com.foggerz.core.model.DefaultBrushes
import com.foggerz.core.model.RgbaColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuBrushTest {

    private fun blank(w: Int = 32, h: Int = 32) = IntArray(w * h)

    @Test fun `a dab paints its center pixel`() {
        val px = blank()
        val dab = Dab(Vec2(16f, 16f), size = 10f, rotationRad = 0f, flow = 1f)
        CpuBrush.stamp(px, 32, 32, DefaultBrushes.ink, RgbaColor.BLACK, listOf(dab))
        val center = px[16 * 32 + 16]
        assertEquals(0xFF, center ushr 24)          // fully opaque
        assertEquals(0x00, (center shr 16) and 0xFF) // black
    }

    @Test fun `pixels outside the dab stay untouched`() {
        val px = blank()
        val dab = Dab(Vec2(16f, 16f), size = 10f, rotationRad = 0f, flow = 1f)
        CpuBrush.stamp(px, 32, 32, DefaultBrushes.ink, RgbaColor.BLACK, listOf(dab))
        assertEquals(0, px[0])
        assertEquals(0, px[31 * 32 + 31])
    }

    @Test fun `red over transparency stays red`() {
        val px = blank()
        val dab = Dab(Vec2(8f, 8f), size = 8f, rotationRad = 0f, flow = 1f)
        CpuBrush.stamp(px, 32, 32, DefaultBrushes.ink, RgbaColor(1f, 0f, 0f), listOf(dab))
        val c = px[8 * 32 + 8]
        assertTrue((c ushr 24) > 200)
        assertTrue(((c shr 16) and 0xFF) > 200)
        assertEquals(0, c and 0xFF)
    }

    @Test fun `eraser removes alpha`() {
        val px = blank()
        val dab = Dab(Vec2(16f, 16f), size = 10f, rotationRad = 0f, flow = 1f)
        CpuBrush.stamp(px, 32, 32, DefaultBrushes.ink, RgbaColor.BLACK, listOf(dab))
        val eraser = DefaultBrushes.ink.copy(kind = BrushKind.ERASER)
        CpuBrush.stamp(px, 32, 32, eraser, RgbaColor.BLACK, listOf(dab))
        assertEquals(0, px[16 * 32 + 16] ushr 24)
    }
}
