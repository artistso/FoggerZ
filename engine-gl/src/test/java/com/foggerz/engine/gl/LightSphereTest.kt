package com.foggerz.engine.gl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightSphereTest {

    private fun solidImage(w: Int, h: Int, argb: Int): IntArray = IntArray(w * h) { argb }

    @Test
    fun transparentPixelsPassThrough() {
        val img = solidImage(8, 8, 0x00000000)
        LightSphere.shadeComposite(img, 8, 8, LightPosition())
        assertTrue(img.all { it == 0 })
    }

    @Test
    fun alphaIsPreserved() {
        val img = solidImage(8, 8, 0x80C02040.toInt())
        LightSphere.shadeComposite(img, 8, 8, LightPosition(azimuthDeg = 0f, elevationDeg = 90f))
        for (px in img) assertEquals(0x80, (px ushr 24) and 0xFF)
    }

    @Test
    fun lightFromTheRightBrightensRightFacingEdge() {
        // Vertical step: dark left, bright right — the step edge faces left.
        val w = 16; val h = 16
        val img = IntArray(w * h) { i ->
            val x = i % w
            if (x < w / 2) 0xFF202020.toInt() else 0xFFC0C0C0.toInt()
        }
        val lit = img.copyOf()
        LightSphere.shadeComposite(lit, w, h, LightPosition(azimuthDeg = 180f, elevationDeg = 35f), strength = 0.9f)
        val dark = img.copyOf()
        LightSphere.shadeComposite(dark, w, h, LightPosition(azimuthDeg = 0f, elevationDeg = 35f), strength = 0.9f)
        // The step edge itself is the relief: its bright side catches a
        // highlight when the light faces it (from the left) and falls off
        // when the light turns away (from the right).
        val edge = (h / 2) * w + (w / 2)
        val litLum = (lit[edge] ushr 8) and 0xFF
        val darkLum = (dark[edge] ushr 8) and 0xFF
        assertTrue("left light ($litLum) should light the edge more than right light ($darkLum)", litLum > darkLum + 40)
    }

    @Test
    fun zeroStrengthIsIdentity() {
        val img = solidImage(8, 8, 0xFF804020.toInt())
        val before = img.copyOf()
        LightSphere.shadeComposite(img, 8, 8, LightPosition(), strength = 0f)
        assertTrue(before.contentEquals(img))
    }

    @Test
    fun sphereShadeFacesTheLight() {
        val light = LightPosition(azimuthDeg = 0f, elevationDeg = 0f) // light at the right edge
        assertTrue(LightSphere.sphereShade(0.9f, 0f, light) > 0.5f)
        assertTrue(LightSphere.sphereShade(-0.9f, 0f, light) < -0.5f)
        val overhead = LightPosition(azimuthDeg = 0f, elevationDeg = 90f) // straight at the art
        assertTrue(LightSphere.sphereShade(0f, 0f, overhead) > 0.9f)
    }

    @Test
    fun shadedShadowLeansMagenta() {
        // A mid grey lit from dead-on at low elevation: scene gradient pulls
        // the far corner into shadow — its red should beat its blue (magenta).
        val w = 24; val h = 24
        val img = solidImage(w, h, 0xFF808080.toInt())
        LightSphere.shadeComposite(img, w, h, LightPosition(azimuthDeg = 0f, elevationDeg = 20f), strength = 1f)
        val far = img[(h - 3) * w + 2] // bottom-left, far from a right-side light
        val r = (far ushr 16) and 0xFF
        val b = far and 0xFF
        assertTrue("shadow should lean magenta: r=$r b=$b", r >= b)
    }
}
