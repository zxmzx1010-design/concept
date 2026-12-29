package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SymmetryTest {

    @Test
    fun mirrorModesMapping() {
        assertTrue(Symmetry.mirrorModes(Symmetry.Mode.NONE).isEmpty())
        assertEquals(1, Symmetry.mirrorModes(Symmetry.Mode.VERTICAL).size)
        assertEquals(1, Symmetry.mirrorModes(Symmetry.Mode.HORIZONTAL).size)
        assertEquals(3, Symmetry.mirrorModes(Symmetry.Mode.BOTH).size)
    }

    @Test
    fun mirrorPointVertical() {
        val p = StrokePoint(10f, 5f, 0.7f)
        val m = Symmetry.mirrorPoint(p, Symmetry.Mode.VERTICAL, 0f, 0f)
        assertEquals(-10f, m.x, 1e-4f)
        assertEquals(5f, m.y, 1e-4f)
        assertEquals(0.7f, m.pressure, 1e-4f)
    }

    @Test
    fun mirrorPointHorizontal() {
        val p = StrokePoint(10f, 5f)
        val m = Symmetry.mirrorPoint(p, Symmetry.Mode.HORIZONTAL, 0f, 0f)
        assertEquals(10f, m.x, 1e-4f)
        assertEquals(-5f, m.y, 1e-4f)
    }

    @Test
    fun mirrorPointBoth() {
        val p = StrokePoint(10f, 5f)
        val m = Symmetry.mirrorPoint(p, Symmetry.Mode.BOTH, 0f, 0f)
        assertEquals(-10f, m.x, 1e-4f)
        assertEquals(-5f, m.y, 1e-4f)
    }

    @Test
    fun mirrorPointWithOffsetAxis() {
        val p = StrokePoint(110f, 5f)
        val m = Symmetry.mirrorPoint(p, Symmetry.Mode.VERTICAL, 100f, 0f)
        assertEquals(90f, m.x, 1e-4f) // 2×100 − 110
    }

    @Test
    fun mirroredStrokeReturnsNullForNoneOrEmpty() {
        val s = Stroke(StrokeTool.PEN, 0, 2f).apply { add(1f, 1f) }
        assertNull(Symmetry.mirroredStroke(s, Symmetry.Mode.NONE, 0f, 0f))
        assertNull(Symmetry.mirroredStroke(Stroke(StrokeTool.PEN, 0, 2f), Symmetry.Mode.VERTICAL, 0f, 0f))
    }

    @Test
    fun mirroredStrokeKeepsProperties() {
        val s = Stroke(StrokeTool.PEN, 0xFF1E88E5.toInt(), 4f).apply {
            add(10f, 5f, 0.8f)
            add(20f, 15f, 0.4f)
        }
        val m = Symmetry.mirroredStroke(s, Symmetry.Mode.BOTH, 0f, 0f)!!
        assertEquals(s.tool, m.tool)
        assertEquals(s.color, m.color)
        assertEquals(s.baseWidth, m.baseWidth, 1e-4f)
        assertEquals(2, m.points.size)
        assertEquals(-10f, m.points[0].x, 1e-4f)
        assertEquals(-5f, m.points[0].y, 1e-4f)
        assertEquals(-20f, m.points[1].x, 1e-4f)
        assertEquals(-15f, m.points[1].y, 1e-4f)
    }
}
