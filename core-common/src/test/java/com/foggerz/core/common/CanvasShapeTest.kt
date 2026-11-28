package com.foggerz.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class CanvasShapeTest {

    @Test
    fun normalizeShape_onlyExactCircleIsCircle() {
        assertEquals(CanvasShape.CIRCLE, CanvasShape.normalizeShape("circle"))
        assertEquals(CanvasShape.SQUARE, CanvasShape.normalizeShape("square"))
        assertEquals(CanvasShape.SQUARE, CanvasShape.normalizeShape("Circle"))
        assertEquals(CanvasShape.SQUARE, CanvasShape.normalizeShape(""))
        assertEquals(CanvasShape.SQUARE, CanvasShape.normalizeShape(null))
        assertEquals(listOf("square", "circle"), CanvasShape.SHAPE_NAMES)
    }

    @Test
    fun circleGeometry_usesSmallerDimension() {
        val c = CanvasShapeGeometry.circleGeometry(200.0, 100.0)
        assertEquals(100.0, c.cx, EPS)
        assertEquals(50.0, c.cy, EPS)
        assertEquals(50.0, c.r, EPS) // max(.5, min(w, h) / 2)

        val tall = CanvasShapeGeometry.circleGeometry(80.0, 300.0)
        assertEquals(40.0, tall.cx, EPS)
        assertEquals(150.0, tall.cy, EPS)
        assertEquals(40.0, tall.r, EPS)
    }

    @Test
    fun circleGeometry_radiusHasHalfPixelFloor() {
        // min dimension is sanitised to at least 1, and r to at least .5.
        val c = CanvasShapeGeometry.circleGeometry(0.0, 0.0)
        assertEquals(0.5, c.cx, EPS)
        assertEquals(0.5, c.cy, EPS)
        assertEquals(0.5, c.r, EPS)
    }

    @Test
    fun circleGeometry_nonFiniteDimensionsFallBackTo1() {
        val c = CanvasShapeGeometry.circleGeometry(Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(0.5, c.cx, EPS)
        assertEquals(0.5, c.cy, EPS)
        assertEquals(0.5, c.r, EPS)
    }

    @Test
    fun containsPoint_squareIsInclusiveRect() {
        assertTrue(CanvasShapeGeometry.containsPoint(0.0, 0.0, 100.0, 50.0, CanvasShape.SQUARE))
        assertTrue(CanvasShapeGeometry.containsPoint(100.0, 50.0, 100.0, 50.0, CanvasShape.SQUARE))
        assertFalse(CanvasShapeGeometry.containsPoint(100.1, 25.0, 100.0, 50.0, CanvasShape.SQUARE))
        assertFalse(CanvasShapeGeometry.containsPoint(50.0, -0.1, 100.0, 50.0, CanvasShape.SQUARE))
    }

    @Test
    fun containsPoint_circleUsesInscribedCircle() {
        // Canvas 100x100: centre (50,50), r=50. Corners are outside, rim inside.
        assertTrue(CanvasShapeGeometry.containsPoint(50.0, 50.0, 100.0, 100.0, CanvasShape.CIRCLE))
        assertTrue(CanvasShapeGeometry.containsPoint(100.0, 50.0, 100.0, 100.0, CanvasShape.CIRCLE))
        assertTrue(CanvasShapeGeometry.containsPoint(50.0, 0.0, 100.0, 100.0, CanvasShape.CIRCLE))
        assertFalse(CanvasShapeGeometry.containsPoint(0.0, 0.0, 100.0, 100.0, CanvasShape.CIRCLE))
        assertFalse(CanvasShapeGeometry.containsPoint(99.0, 99.0, 100.0, 100.0, CanvasShape.CIRCLE))
    }

    @Test
    fun containsPoint_circleEpsilonIs1eMinus7() {
        // A point a hair past the rim: dx²+dy² = r² + 5e-8 is inside (<= r² + 1e-7),
        // r² + 2e-7 is outside.
        val justIn = 50.0 + Math.sqrt(50.0 * 50.0 + 5e-8)
        val justOut = 50.0 + Math.sqrt(50.0 * 50.0 + 2e-7)
        assertTrue(CanvasShapeGeometry.containsPoint(justIn, 50.0, 100.0, 100.0, CanvasShape.CIRCLE))
        assertFalse(CanvasShapeGeometry.containsPoint(justOut, 50.0, 100.0, 100.0, CanvasShape.CIRCLE))
    }

    @Test
    fun clampPoint_squareClampsAndReportsInside() {
        val inside = CanvasShapeGeometry.clampPoint(10.0, 20.0, 100.0, 50.0, CanvasShape.SQUARE)
        assertEquals(ClampedPoint(10.0, 20.0, true), inside)

        val outside = CanvasShapeGeometry.clampPoint(-5.0, 80.0, 100.0, 50.0, CanvasShape.SQUARE)
        assertEquals(0.0, outside.x, EPS)
        assertEquals(50.0, outside.y, EPS)
        assertFalse(outside.inside)
    }

    @Test
    fun clampPoint_circleProjectsOutsidePointOntoRim() {
        val p = CanvasShapeGeometry.clampPoint(150.0, 50.0, 100.0, 100.0, CanvasShape.CIRCLE)
        assertFalse(p.inside)
        assertEquals(100.0, p.x, EPS)
        assertEquals(50.0, p.y, EPS)
        // Projected point lies on the circle.
        assertEquals(50.0, hypot(p.x - 50.0, p.y - 50.0), EPS)
    }

    @Test
    fun clampPoint_circleLeavesInsidePointUnchanged() {
        val p = CanvasShapeGeometry.clampPoint(60.0, 60.0, 100.0, 100.0, CanvasShape.CIRCLE)
        assertTrue(p.inside)
        assertEquals(60.0, p.x, EPS)
        assertEquals(60.0, p.y, EPS)
    }

    @Test
    fun clampPoint_circleCentreMapsToCentre() {
        val p = CanvasShapeGeometry.clampPoint(50.0, 50.0, 100.0, 100.0, CanvasShape.CIRCLE)
        assertTrue(p.inside)
        assertEquals(50.0, p.x, EPS)
        assertEquals(50.0, p.y, EPS)
    }

    @Test
    fun displayCircleRadius_usesSmallerClientDimension() {
        assertEquals(40.0, CanvasShapeGeometry.displayCircleRadius(80f, 120f), EPS)
        assertEquals(60.0, CanvasShapeGeometry.displayCircleRadius(200f, 120f), EPS)
        assertEquals(0.0, CanvasShapeGeometry.displayCircleRadius(0f, 120f), EPS)
        assertEquals(0.0, CanvasShapeGeometry.displayCircleRadius(-10f, 120f), EPS)
    }

    private companion object {
        const val EPS = 1e-9
    }
}
