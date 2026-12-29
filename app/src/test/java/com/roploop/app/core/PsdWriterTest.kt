package com.roploop.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    // ---------- PSD متعدد الطبقات (writeLayers) ----------

    private class Reader(val b: ByteArray, var p: Int) {
        fun u8(): Int = b[p++].toInt() and 0xFF
        fun u16(): Int = (u8() shl 8) or u8()
        fun i32(): Int = (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
        fun ascii(n: Int): String { val s = String(b, p, n, Charsets.US_ASCII); p += n; return s }
        fun bytes(n: Int): ByteArray { val o = b.copyOfRange(p, p + n); p += n; return o }
    }

    private class ParsedLayer(
        val top: Int, val left: Int, val bottom: Int, val right: Int,
        val flags: Int, val pascalName: String
    ) {
        val width get() = right - left
        val height get() = bottom - top
        val channels: MutableMap<Int, ByteArray> = LinkedHashMap()
        fun channelPixels(id: Int): ByteArray = channels.getValue(id)
    }

    private fun parseLayered(psd: ByteArray): Pair<Reader, List<ParsedLayer>> {
        val r = Reader(psd, 0)
        assertEquals("8BPS", r.ascii(4))
        assertEquals(1, r.u16())
        r.bytes(6)
        assertEquals(3, r.u16()) // قنوات الصورة المسطحة
        val h = r.i32()
        val w = r.i32()
        assertEquals(8, r.u16())
        assertEquals(3, r.u16())
        assertEquals(0, r.i32()) // color mode data
        assertEquals(0, r.i32()) // image resources
        val maskLen = r.i32()
        val maskStart = r.p
        val layerInfoLen = r.i32()
        val count = r.u16()
        val chanInfo = ArrayList<List<Pair<Int, Int>>>()
        val layers = ArrayList<ParsedLayer>()
        for (i in 0 until count) {
            val top = r.i32(); val left = r.i32(); val bottom = r.i32(); val right = r.i32()
            val ch = r.u16()
            val infos = (0 until ch).map { Pair(r.u16().toShort().toInt(), r.i32()) }
            assertEquals("8BIM", r.ascii(4))
            assertEquals("norm", r.ascii(4))
            assertEquals(255, r.u8()) // opacity
            assertEquals(0, r.u8())   // clipping
            val flags = r.u8()
            r.u8() // filler
            val extraLen = r.i32()
            val extraEnd = r.p + extraLen
            assertEquals(0, r.i32()) // mask
            assertEquals(0, r.i32()) // blending ranges
            val nameLen = r.u8()
            val name = String(r.bytes(nameLen), Charsets.US_ASCII)
            val pad = (4 - ((1 + nameLen) % 4)) % 4
            r.bytes(pad)
            while (r.p + 12 <= extraEnd) {
                assertEquals("8BIM", r.ascii(4))
                val key = r.ascii(4)
                val len = r.i32()
                r.bytes(len)
                if ((len and 1) != 0) r.bytes(1)
                assertTrue(key == "luni")
            }
            assertEquals(extraEnd, r.p)
            chanInfo.add(infos)
            layers.add(ParsedLayer(top, left, bottom, right, flags, name))
        }
        // بيانات القنوات لكل طبقة
        for (i in 0 until count) {
            val l = layers[i]
            for ((id, len) in chanInfo[i]) {
                val start = r.p
                assertEquals(0, r.u16()) // compression raw
                val data = l.width * l.height
                val raw = r.bytes(data)
                val padLen = len - 2 - data
                if (padLen > 0) r.bytes(padLen)
                assertEquals(start + len, r.p)
                l.channels[id] = raw
            }
        }
        assertEquals(layerInfoLen, r.p - (maskStart + 4))
        assertEquals(0, r.i32()) // global layer mask length
        assertEquals(maskStart + maskLen, r.p)
        assertEquals(w * h * 3, psd.size - r.p - 2) // الصورة المسطحة بعد ذلك
        return Pair(r, layers)
    }

    @Test
    fun layeredPsdStructureRoundTrips() {
        // 2×2: طبقة سفلية كاملة + طبقة علوية بنقطة واحدة
        val base = IntArray(4) { 0xFF112233.toInt() }
        val top = intArrayOf(0, 0xFFFF0000.toInt(), 0, 0)
        val composite = intArrayOf(
            0xFF112233.toInt(), 0xFFFF0000.toInt(), 0xFF112233.toInt(), 0xFF112233.toInt()
        )
        val psd = PsdWriter.writeLayers(
            2, 2, composite,
            listOf(PsdWriter.Layer("Base", base, true), PsdWriter.Layer("Top", top, false))
        )
        val (r, layers) = parseLayered(psd)
        assertEquals(2, layers.size)
        val baseL = layers[0]
        assertEquals(listOf(0, 0, 2, 2), listOf(baseL.top, baseL.left, baseL.bottom, baseL.right))
        assertEquals(0, baseL.flags)
        assertEquals("Base", baseL.pascalName)
        assertEquals(setOf(-1, 0, 1, 2), baseL.channels.keys)
        assertArrayEquals(byteArrayOf(-1, -1, -1, -1), baseL.channelPixels(-1))
        assertArrayEquals(byteArrayOf(0x11, 0x11, 0x11, 0x11), baseL.channelPixels(0))
        assertArrayEquals(byteArrayOf(0x22, 0x22, 0x22, 0x22), baseL.channelPixels(1))
        assertArrayEquals(byteArrayOf(0x33, 0x33, 0x33, 0x33), baseL.channelPixels(2))
        // الطبقة العلوية: مقصوصة على البكسل الوحيد (x=1,y=0) ومخفية
        val topL = layers[1]
        assertEquals(listOf(0, 1, 1, 2), listOf(topL.top, topL.left, topL.bottom, topL.right))
        assertEquals(0x02, topL.flags)
        assertEquals("Top", topL.pascalName)
        assertArrayEquals(byteArrayOf(-1), topL.channelPixels(-1))
        assertArrayEquals(byteArrayOf(-1), topL.channelPixels(0))
        assertArrayEquals(byteArrayOf(0), topL.channelPixels(1))
        assertArrayEquals(byteArrayOf(0), topL.channelPixels(2))
        // الصورة المسطحة في نهاية الملف: 2 بايت ضغط + 3 قنوات × 4 بكسل
        assertEquals(psd.size, r.p + 2 + 3 * 4)
        assertEquals(0, r.u16())
        val red = r.bytes(4).map { it.toInt() and 0xFF }
        assertEquals(listOf(0x11, 0xFF, 0x11, 0x11), red)
    }

    @Test
    fun arabicLayerNameRoundTripsThroughLuniBlock() {
        val argb = intArrayOf(0xFF000000.toInt())
        val name = "خلفية ١"
        val psd = PsdWriter.writeLayers(1, 1, argb, listOf(PsdWriter.Layer(name, argb, true)))
        val text = String(psd, Charsets.ISO_8859_1)
        val idx = text.indexOf("8BIMluni")
        assertTrue("luni block missing", idx >= 0)
        val dataLen = ((psd[idx + 8].toInt() and 0xFF) shl 24) or ((psd[idx + 9].toInt() and 0xFF) shl 16) or
            ((psd[idx + 10].toInt() and 0xFF) shl 8) or (psd[idx + 11].toInt() and 0xFF)
        val chars = ((psd[idx + 12].toInt() and 0xFF) shl 24) or ((psd[idx + 13].toInt() and 0xFF) shl 16) or
            ((psd[idx + 14].toInt() and 0xFF) shl 8) or (psd[idx + 15].toInt() and 0xFF)
        assertEquals(name.length, chars)
        assertEquals(4 + chars * 2, dataLen)
        assertEquals(name, String(psd, idx + 16, chars * 2, Charsets.UTF_16BE))
        val (_, layers) = parseLayered(psd)
        assertEquals("????? ?", layers[0].pascalName)
        assertArrayEquals(byteArrayOf(-1), layers[0].channelPixels(-1))
    }

    @Test
    fun layeredWriterRejectsBadBuffers() {
        assertThrows(IllegalArgumentException::class.java) {
            PsdWriter.writeLayers(2, 2, IntArray(3), emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            PsdWriter.writeLayers(2, 2, IntArray(4), listOf(PsdWriter.Layer("x", IntArray(3))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PsdWriter.writeLayers(0, 2, IntArray(0), emptyList())
        }
    }
}
