package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraTest {

    @Test
    fun identityMapsWorldToScreen() {
        val c = Camera()
        val s = c.worldToScreen(3f, 4f)
        assertEquals(3f, s.x, 1e-4f)
        assertEquals(4f, s.y, 1e-4f)
        val w = c.screenToWorld(3f, 4f)
        assertEquals(3f, w.x, 1e-4f)
        assertEquals(4f, w.y, 1e-4f)
    }

    @Test
    fun panShiftsTranslation() {
        val c = Camera(scale = 2f)
        c.panBy(10f, 20f)
        val s = c.worldToScreen(0f, 0f)
        assertEquals(10f, s.x, 1e-4f)
        assertEquals(20f, s.y, 1e-4f)
    }

    @Test
    fun zoomKeepsPivotFixed() {
        val c = Camera(scale = 2f, tx = 100f, ty = 50f)
        val pivotX = 300f
        val pivotY = 400f
        val before = c.screenToWorld(pivotX, pivotY)
        c.zoomAt(1.5f, pivotX, pivotY)
        val after = c.screenToWorld(pivotX, pivotY)
        assertEquals(before.x, after.x, 1e-3f)
        assertEquals(before.y, after.y, 1e-3f)
        assertEquals(3f, c.scale, 1e-4f)
    }

    @Test
    fun zoomIsClamped() {
        val c = Camera()
        c.zoomAt(1000f, 0f, 0f)
        assertTrue(c.scale <= Camera.MAX_SCALE + 1e-6f)
        c.zoomAt(0.00001f, 0f, 0f)
        assertTrue(c.scale >= Camera.MIN_SCALE - 1e-6f)
    }

    @Test
    fun roundTripAcrossScalesAndOffsets() {
        val c = Camera(scale = 3.7f, tx = -120f, ty = 55f)
        val points = listOf(Vec2(0f, 0f), Vec2(100f, -50f), Vec2(-999f, 1234f))
        for (p in points) {
            val s = c.worldToScreen(p.x, p.y)
            val w = c.screenToWorld(s.x, s.y)
            assertEquals(p.x, w.x, 1e-2f)
            assertEquals(p.y, w.y, 1e-2f)
        }
    }

    @Test
    fun fitBoundsCentersContent() {
        val c = Camera()
        c.fitToBounds(0f, 0f, 100f, 50f, viewW = 200f, viewH = 200f, padding = 0f)
        // scale = min(200/100, 200/50) = 2
        assertEquals(2f, c.scale, 1e-4f)
        val center = c.worldToScreen(50f, 25f)
        assertEquals(100f, center.x, 1e-3f)
        assertEquals(100f, center.y, 1e-3f)
    }

    @Test
    fun fitBoundsRespectsPadding() {
        val c = Camera()
        c.fitToBounds(-50f, -50f, 50f, 50f, viewW = 300f, viewH = 300f, padding = 50f)
        assertEquals(2f, c.scale, 1e-4f)
        val topLeft = c.worldToScreen(-50f, -50f)
        assertTrue(topLeft.x >= 50f - 1e-3f)
        assertTrue(topLeft.y >= 50f - 1e-3f)
        val bottomRight = c.worldToScreen(50f, 50f)
        assertTrue(bottomRight.x <= 250f + 1e-3f)
        assertTrue(bottomRight.y <= 250f + 1e-3f)
    }

    @Test
    fun fitBoundsClampsScale() {
        val c = Camera()
        c.fitToBounds(0f, 0f, 1f, 1f, viewW = 100f, viewH = 100f)
        assertTrue(c.scale <= Camera.MAX_SCALE + 1e-6f)
    }
}
