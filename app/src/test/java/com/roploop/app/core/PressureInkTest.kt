package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PressureInkTest {

    @Test
    fun smoothPressureMovesTowardRaw() {
        assertEquals(0.5f, PressureInk.smoothPressure(1f, 0f, 0.5f), 1e-5f)
        assertEquals(0.25f, PressureInk.smoothPressure(1f, 0f, 0.25f), 1e-5f)
    }

    @Test
    fun smoothPressureAlphaBounds() {
        assertEquals(0.8f, PressureInk.smoothPressure(1f, 0.8f, 0f), 1e-5f)  // بلا تغيير
        assertEquals(0.3f, PressureInk.smoothPressure(0.3f, 0.9f, 1f), 1e-5f) // قفزة كاملة
    }

    @Test
    fun widthForFullAndZeroPressure() {
        assertEquals(10f, PressureInk.widthFor(10f, 1f), 1e-4f)
        assertEquals(3.5f, PressureInk.widthFor(10f, 0f), 1e-4f) // 10 × 0.35
        assertEquals(6.75f, PressureInk.widthFor(10f, 0.5f), 1e-4f)
    }

    @Test
    fun widthForClampsPressure() {
        assertEquals(PressureInk.widthFor(10f, 1f), PressureInk.widthFor(10f, 5f), 1e-4f)
        assertEquals(PressureInk.widthFor(10f, 0f), PressureInk.widthFor(10f, -2f), 1e-4f)
    }

    @Test
    fun hasVariationDetectsSpread() {
        val uniform = listOf(StrokePoint(0f, 0f, 1f), StrokePoint(1f, 1f, 1f))
        assertFalse(PressureInk.hasVariation(uniform))

        val varied = listOf(StrokePoint(0f, 0f, 0.2f), StrokePoint(1f, 1f, 0.9f))
        assertTrue(PressureInk.hasVariation(varied))

        val tiny = listOf(StrokePoint(0f, 0f, 0.5f), StrokePoint(1f, 1f, 0.52f))
        assertFalse(PressureInk.hasVariation(tiny)) // فرق 0.02 < epsilon
    }

    @Test
    fun hasVariationNeedsTwoPoints() {
        assertFalse(PressureInk.hasVariation(emptyList()))
        assertFalse(PressureInk.hasVariation(listOf(StrokePoint(0f, 0f, 0.1f))))
    }
}
