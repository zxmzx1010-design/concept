package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeTest {

    @Test
    fun boundsIncludeWidthPadding() {
        val s = Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 2f)
        s.add(0f, 0f)
        s.add(10f, 5f)
        val b = s.bounds()!!
        assertEquals(-2f, b[0], 1e-5f)
        assertEquals(-2f, b[1], 1e-5f)
        assertEquals(12f, b[2], 1e-5f)
        assertEquals(7f, b[3], 1e-5f)
    }

    @Test
    fun emptyStrokeHasNullBounds() {
        assertNull(Stroke(StrokeTool.PEN, 0, 2f).bounds())
    }

    @Test
    fun emptyFlagMatchesPoints() {
        val s = Stroke(StrokeTool.PEN, 0, 2f)
        assertTrue(s.isEmpty)
        s.add(1f, 1f)
        assertFalse(s.isEmpty)
    }

    @Test
    fun containsPointRespectsRadiusAndWidth() {
        val s = Stroke(StrokeTool.PEN, 0, 4f)
        s.add(10f, 10f)
        assertTrue(s.containsPoint(10f, 10f, 5f))   // على النقطة
        assertTrue(s.containsPoint(14f, 10f, 1f))   // مسافة 4 <= 1 + 4
        assertFalse(s.containsPoint(17f, 10f, 1f))  // مسافة 7 > 5
        assertFalse(s.containsPoint(30f, 30f, 1f))  // مسافة ~28 > 5
    }

    @Test
    fun containsPointChecksAllPoints() {
        val s = Stroke(StrokeTool.PEN, 0, 0f)
        s.add(0f, 0f)
        s.add(50f, 50f)
        assertTrue(s.containsPoint(50f, 50f, 2f))
        assertTrue(s.containsPoint(0f, 0f, 2f))
        assertFalse(s.containsPoint(25f, 25f, 2f))
    }
}
