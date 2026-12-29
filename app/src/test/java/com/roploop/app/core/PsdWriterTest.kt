package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PsdWriterTest {

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun i32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    @Test
    fun headerMatchesPsdSpec() {
        val psd = PsdWriter.writeRgb(ByteArray(3 * 2 * 3), 3, 2)
        assertEquals("8BPS", String(psd, 0, 4, Charsets.US_ASCII))
        assertEquals(1, u16(psd, 4))          // version
        for (i in 6..11) assertEquals(0, psd[i].toInt()) // reserved
        assertEquals(3, u16(psd, 12))         // channels
        assertEquals(2, i32(psd, 14))         // height
        assertEquals(3, i32(psd, 18))         // width
        assertEquals(8, u16(psd, 22))         // depth
        assertEquals(3, u16(psd, 24))         // RGB color mode
        assertEquals(0, i32(psd, 26))         // color mode data length
        assertEquals(0, i32(psd, 30))         // image resources length
        assertEquals(0, i32(psd, 34))         // layer and mask length
        assertEquals(0, u16(psd, 38))         // raw compression
        assertEquals(26 + 4 + 4 + 4 + 2 + 3 * 2 * 3, psd.size)
    }

    @Test
    fun planarChannelOrderIsCorrect() {
        // 2×2: أحمر، أخضر / أزرق، أبيض
        val rgba = intArrayOf(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(),
            0xFF0000FF.toInt(), 0xFFFFFFFF.toInt()
        )
        val psd = PsdWriter.writeArgb(rgba, 2, 2)
        assertEquals(26 + 4 + 4 + 4 + 2 + 12, psd.size)
        val start = 40
        val r = (0 until 4).map { psd[start + it].toInt() and 0xFF }
        val g = (0 until 4).map { psd[start + 4 + it].toInt() and 0xFF }
        val b = (0 until 4).map { psd[start + 8 + it].toInt() and 0xFF }
        assertEquals(listOf(255, 0, 0, 255), r)
        assertEquals(listOf(0, 255, 0, 255), g)
        assertEquals(listOf(0, 0, 255, 255), b)
    }

    @Test
    fun writeRgbInterleavedMatchesWriteArgb() {
        val rgb = byteArrayOf(
            10, 20, 30, 40, 50, 60,
            70, 80, 90, 100, 110, 120
        )
        val fromRgb = PsdWriter.writeRgb(rgb, 2, 2)
        val argb = intArrayOf(
            (0xFF shl 24) or (10 shl 16) or (20 shl 8) or 30,
            (0xFF shl 24) or (40 shl 16) or (50 shl 8) or 60,
            (0xFF shl 24) or (70 shl 16) or (80 shl 8) or 90,
            (0xFF shl 24) or (100 shl 16) or (110 shl 8) or 120
        )
        val fromArgb = PsdWriter.writeArgb(argb, 2, 2)
        assertEquals(fromRgb.toList(), fromArgb.toList())
        // R plane = 10,40,70,100
        assertEquals(10, fromRgb[40].toInt())
        assertEquals(40, fromRgb[41].toInt())
        assertEquals(70, fromRgb[42].toInt())
        assertEquals(100, fromRgb[43].toInt())
    }

    @Test
    fun invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { PsdWriter.writeRgb(ByteArray(12), 0, 2) }
        assertThrows(IllegalArgumentException::class.java) { PsdWriter.writeRgb(ByteArray(4), 2, 2) }
        assertThrows(IllegalArgumentException::class.java) { PsdWriter.writeArgb(IntArray(2), 2, 2) }
        assertThrows(IllegalArgumentException::class.java) { PsdWriter.writeArgb(IntArray(0), 0, 0) }
    }
}
