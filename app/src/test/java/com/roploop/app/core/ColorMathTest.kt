package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorMathTest {

    @Test
    fun hsvPrimaryColors() {
        assertEquals(0xFFFF0000.toInt(), ColorMath.hsvToRgb(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), ColorMath.hsvToRgb(120f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), ColorMath.hsvToRgb(240f, 1f, 1f))
    }

    @Test
    fun hsvWhiteAndBlack() {
        assertEquals(0xFFFFFFFF.toInt(), ColorMath.hsvToRgb(0f, 0f, 1f))
        assertEquals(0xFF000000.toInt(), ColorMath.hsvToRgb(200f, 1f, 0f))
        assertEquals(0xFF808080.toInt(), ColorMath.hsvToRgb(0f, 0f, 0.502f))
    }

    @Test
    fun hsvAngleWraps() {
        assertEquals(ColorMath.hsvToRgb(0f, 1f, 1f), ColorMath.hsvToRgb(360f, 1f, 1f))
        assertEquals(ColorMath.hsvToRgb(0f, 1f, 1f), ColorMath.hsvToRgb(-360f, 1f, 1f))
    }

    @Test
    fun wheelCenterIsWhite() {
        for (angle in floatArrayOf(0f, 90f, 217.5f, 359f)) {
            assertEquals(
                0xFFFFFFFF.toInt(),
                ColorMath.wheelColor(angle, 0f, 1f)
            )
        }
    }

    @Test
    fun wheelEdgeIsFullHue() {
        assertEquals(0xFFFF0000.toInt(), ColorMath.wheelColor(0f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), ColorMath.wheelColor(240f, 1f, 1f))
    }

    @Test
    fun toHexFormat() {
        assertEquals("#FF0000", ColorMath.toHex(0xFFFF0000.toInt()))
        assertEquals("#1E88E5", ColorMath.toHex(0xFF1E88E5.toInt()))
        assertEquals("#000000", ColorMath.toHex(0))
    }

    @Test
    fun parseHexFormats() {
        assertEquals(0xFFFF0000.toInt(), ColorMath.parseHex("#FF0000"))
        assertEquals(0xFFFF0000.toInt(), ColorMath.parseHex("FF0000"))
        assertEquals(0xFF1E88E5.toInt(), ColorMath.parseHex("  #1e88e5  "))
    }

    @Test
    fun parseHexInvalidReturnsNull() {
        assertNull(ColorMath.parseHex("XYZ"))
        assertNull(ColorMath.parseHex("123"))
        assertNull(ColorMath.parseHex(""))
        assertNull(ColorMath.parseHex("#12345"))
    }

    @Test
    fun hexRoundTrip() {
        val colors = intArrayOf(
            0xFF212121.toInt(), 0xFFFBC02D.toInt(), 0xFF00BFA5.toInt(),
            0xFF000000.toInt(), 0xFFFFFFFF.toInt()
        )
        for (c in colors) {
            assertEquals(c, ColorMath.parseHex(ColorMath.toHex(c)))
        }
    }
}
