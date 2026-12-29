package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraRotationTest {

    @Test
    fun normalizeAngleWrapsToMinus180ExclusiveTo180Inclusive() {
        assertEquals(0f, Camera.normalizeAngle(0f), 1e-4f)
        assertEquals(180f, Camera.normalizeAngle(180f), 1e-4f)
        assertEquals(180f, Camera.normalizeAngle(180f + 360f), 1e-4f)
        assertEquals(-175f, Camera.normalizeAngle(185f), 1e-4f)
        assertEquals(170f, Camera.normalizeAngle(530f), 1e-4f)
        assertEquals(-90f, Camera.normalizeAngle(270f), 1e-4f)
        assertEquals(45f, Camera.normalizeAngle(-315f), 1e-4f)
    }

    @Test
    fun rotationMapsWorldAxesCorrectly() {
        val c = Camera(scale = 1f, tx = 0f, ty = 0f, rotation = 90f)
        // دوران 90 درجة: المحور X الموجب يتجه لأسفل الشاشة (Y موجب)
        val sx = c.worldToScreen(10f, 0f)
        assertEquals(0f, sx.x, 1e-3f)
        assertEquals(10f, sx.y, 1e-3f)
        // المحور Y الموجب يتجه لليسار (نقطة على المحور Y فقط)
        val sy = c.worldToScreen(0f, 10f)
        assertEquals(-10f, sy.x, 1e-3f)
        assertEquals(0f, sy.y, 1e-3f)
    }

    @Test
    fun screenWorldRoundTripWithRotationScaleAndOffset() {
        val c = Camera(scale = 2.5f, tx = 123f, ty = -77f, rotation = 37f)
        val samples = listOf(Vec2(0f, 0f), Vec2(50f, -20f), Vec2(-300f, 450f), Vec2(12.5f, 88.25f))
        for (p in samples) {
            val s = c.worldToScreen(p.x, p.y)
            val w = c.screenToWorld(s.x, s.y)
            assertEquals(p.x, w.x, 1e-2f)
            assertEquals(p.y, w.y, 1e-2f)
        }
    }

    @Test
    fun rotateByKeepsPivotFixed() {
        val c = Camera(scale = 2f, tx = 40f, ty = 60f)
        val pivotX = 200f
        val pivotY = 300f
        val before = c.screenToWorld(pivotX, pivotY)
        c.rotateBy(45f, pivotX, pivotY)
        val after = c.screenToWorld(pivotX, pivotY)
        assertEquals(before.x, after.x, 1e-2f)
        assertEquals(before.y, after.y, 1e-2f)
        assertEquals(45f, c.rotation, 1e-4f)
    }

    @Test
    fun rotateByZeroIsNoopAndResetRestoresZero() {
        val c = Camera(scale = 1.5f, tx = 10f, ty = 20f)
        c.rotateBy(0f, 100f, 100f)
        assertEquals(0f, c.rotation, 0f)
        c.rotateBy(120f, 100f, 100f)
        c.rotateBy(-30f, 150f, 80f)
        assertEquals(90f, c.rotation, 1e-4f)
        val worldBefore = c.screenToWorld(50f, 75f)
        c.resetRotation(50f, 75f)
        assertEquals(0f, c.rotation, 1e-4f)
        val worldAfter = c.screenToWorld(50f, 75f)
        assertEquals(worldBefore.x, worldAfter.x, 1e-2f)
        assertEquals(worldBefore.y, worldAfter.y, 1e-2f)
    }

    @Test
    fun rotateByWrapsBeyond180() {
        val c = Camera()
        c.rotateBy(200f, 0f, 0f)
        assertEquals(-160f, c.rotation, 1e-3f)
        c.rotateBy(340f, 0f, 0f)
        assertEquals(180f, c.rotation, 1e-3f)
    }

    @Test
    fun fitToBoundsResetsRotation() {
        val c = Camera(rotation = 75f)
        c.fitToBounds(0f, 0f, 100f, 50f, 200f, 200f, 0f)
        assertEquals(0f, c.rotation, 0f)
        assertEquals(2f, c.scale, 1e-4f)
    }
}
