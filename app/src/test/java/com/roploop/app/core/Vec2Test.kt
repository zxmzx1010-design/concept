package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class Vec2Test {

    @Test
    fun distance() {
        assertEquals(5f, Vec2(0f, 0f).distanceTo(Vec2(3f, 4f)), 1e-5f)
        assertEquals(0f, Vec2(2f, 2f).distanceTo(Vec2(2f, 2f)), 1e-5f)
    }

    @Test
    fun arithmetic() {
        val a = Vec2(1f, 2f)
        val b = Vec2(3f, -1f)
        assertEquals(Vec2(4f, 1f), a + b)
        assertEquals(Vec2(-2f, 3f), a - b)
    }

    @Test
    fun lerp() {
        val r = Vec2(0f, 0f).lerp(Vec2(10f, 20f), 0.25f)
        assertEquals(2.5f, r.x, 1e-5f)
        assertEquals(5f, r.y, 1e-5f)
        val full = Vec2(0f, 0f).lerp(Vec2(10f, 20f), 1f)
        assertEquals(Vec2(10f, 20f), full)
    }
}
