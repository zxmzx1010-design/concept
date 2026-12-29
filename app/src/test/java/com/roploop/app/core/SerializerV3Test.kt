package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SerializerV3Test {

    private fun richSketch(): Sketch {
        val pen = Stroke(StrokeTool.PEN, 0xFF212121.toInt(), 3f, brushId = "inkblot.charcoal_block", opacity = 0.8f).apply {
            add(1.5f, -2.25f, 0.6f)
            add(10f, 20f, 0.9f)
        }
        val hl = Stroke(StrokeTool.HIGHLIGHTER, 0xFFFBC02D.toInt(), 8f).apply {
            add(0f, 0f, 0.5f)
        }
        val empty = Stroke(StrokeTool.ERASER, 0, 5f, brushId = "pens.gel_pen", opacity = 0.5f)
        return Sketch.fromDocument(
            DocumentData(
                background = BackgroundStyle.ISO_GRID,
                layers = listOf(
                    ParsedLayer(
                        "خلفية | رئيسية", true, listOf(pen, empty),
                        locked = true,
                        texts = listOf(
                            TextItem("مرحباً بالعالم! (اختبار) 100%", 12.5f, 40f, 32f, 0xFF336699.toInt(), rotation = 15f, bold = true, italic = false, opacity = 0.9f),
                            TextItem("line1\nline2", 5f, 90f, 18f, 0xFF000000.toInt(), italic = true)
                        ),
                        images = listOf(
                            ImageItem("img_1", 10f, 20f, 300f, 200f, "aGVsbG8gd29ybGQ=", "image/jpeg", 0.95f),
                            ImageItem("صورة", 1f, 2f, 3f, 4f, "AAECAw==", "image/png")
                        )
                    ),
                    ParsedLayer("Layer 2", false, listOf(hl), locked = false)
                ),
                paper = PaperStyle.CREAM,
                paperColor = 0xFFF4EDDD.toInt(),
                artboard = Artboard("A4 | 300dpi", 1240f, 1754f)
            )
        )
    }

    @Test
    fun richDocumentRoundTripsEveryField() {
        val sketch = richSketch()
        val text = SketchSerializer.serialize(sketch)
        assertTrue(text.startsWith("ROPLOOP2\nISO_GRID\n2\n@paper=CREAM\n@artboard="))
        val data = SketchSerializer.parse(text)

        assertEquals(BackgroundStyle.ISO_GRID, data.background)
        assertEquals(PaperStyle.CREAM, data.paper)
        assertEquals(Artboard("A4 | 300dpi", 1240f, 1754f), data.artboard)
        assertEquals(2, data.layers.size)

        val l0 = data.layers[0]
        assertEquals("خلفية   رئيسية", l0.name) // الأنبوب يُستبدل بمسافة عند الحفظ
        assertTrue(l0.visible)
        assertTrue(l0.locked)
        assertEquals(2, l0.strokes.size)
        val p = l0.strokes[0]
        assertEquals("inkblot.charcoal_block", p.brushId)
        assertEquals(0.8f, p.opacity, 1e-6f)
        assertEquals(StrokeTool.PEN, p.tool)
        assertEquals(0xFF212121.toInt(), p.color)
        assertEquals(3f, p.baseWidth, 1e-6f)
        assertEquals(0.6f, p.points[0].pressure, 1e-6f)
        assertEquals(-2.25f, p.points[0].y, 1e-6f)
        assertEquals(10f, p.points[1].x, 1e-6f)
        val e = l0.strokes[1]
        assertEquals("pens.gel_pen", e.brushId)
        assertEquals(0.5f, e.opacity, 1e-6f)
        assertEquals(0, e.points.size)

        assertEquals(2, l0.texts.size)
        assertEquals("مرحباً بالعالم! (اختبار) 100%", l0.texts[0].text)
        assertEquals(12.5f, l0.texts[0].x, 1e-5f)
        assertEquals(40f, l0.texts[0].y, 1e-5f)
        assertEquals(32f, l0.texts[0].size, 1e-5f)
        assertEquals(0xFF336699.toInt(), l0.texts[0].color)
        assertEquals(15f, l0.texts[0].rotation, 1e-5f)
        assertTrue(l0.texts[0].bold)
        assertFalse(l0.texts[0].italic)
        assertEquals(0.9f, l0.texts[0].opacity, 1e-5f)
        assertEquals("line1\nline2", l0.texts[1].text)
        assertFalse(l0.texts[1].bold)
        assertTrue(l0.texts[1].italic)

        assertEquals(2, l0.images.size)
        assertEquals("img_1", l0.images[0].id)
        assertEquals("aGVsbG8gd29ybGQ=", l0.images[0].data)
        assertEquals("image/jpeg", l0.images[0].mime)
        assertEquals(0.95f, l0.images[0].opacity, 1e-5f)
        assertEquals(300f, l0.images[0].width, 1e-5f)
        assertEquals("صورة", l0.images[1].id)
        assertEquals("image/png", l0.images[1].mime)

        val l1 = data.layers[1]
        assertEquals("Layer 2", l1.name)
        assertFalse(l1.visible)
        assertFalse(l1.locked)
        assertEquals(1, l1.strokes.size)
        assertEquals(BrushLibrary.DEFAULT_ID, l1.strokes[0].brushId)
        assertEquals(1f, l1.strokes[0].opacity, 1e-6f)
    }

    @Test
    fun richDocumentRoundTripIsStable() {
        val t1 = SketchSerializer.serialize(richSketch())
        val t2 = SketchSerializer.serialize(Sketch.fromDocument(SketchSerializer.parse(t1)))
        assertEquals(t1, t2)
    }

    @Test
    fun customPaperAndColorSurvive() {
        val sketch = Sketch()
        sketch.paper = PaperStyle.CUSTOM
        sketch.paperColor = 0xFF102030.toInt()
        sketch.background = BackgroundStyle.PERSPECTIVE_3
        sketch.artboard = null
        val text = SketchSerializer.serialize(sketch)
        assertTrue(text.contains("@paper=CUSTOM\n@paperColor="))
        val data = SketchSerializer.parse(text)
        assertEquals(PaperStyle.CUSTOM, data.paper)
        assertEquals(0xFF102030.toInt(), data.paperColor)
        assertEquals(BackgroundStyle.PERSPECTIVE_3, data.background)
        assertEquals(null, data.artboard)
        assertEquals(text, SketchSerializer.serialize(Sketch.fromDocument(data)))
    }

    @Test
    fun legacyDocumentsSerializeByteIdentically() {
        val s1 = Stroke(StrokeTool.PEN, 0xFF212121.toInt(), 2.5f).apply {
            add(1.5f, -2.25f, 0.8f)
            add(10f, 20f, 1f)
        }
        val s2 = Stroke(StrokeTool.HIGHLIGHTER, 0xFFFBC02D.toInt(), 11f).apply { add(0f, 0f, 0.5f) }
        val data = DocumentData(
            BackgroundStyle.GRID,
            listOf(
                ParsedLayer("Layer 1", true, listOf(s1)),
                ParsedLayer("Layer 2", false, listOf(s2))
            )
        )
        val c1 = 0xFF212121.toInt().toLong()
        val c2 = 0xFFFBC02D.toInt().toLong()
        val expected = "ROPLOOP2\nGRID\n2\n" +
            "Layer 1|1|1\n" +
            "PEN $c1 2.5 2\n" +
            "1.5,-2.25,0.8 10.0,20.0,1.0\n" +
            "Layer 2|0|1\n" +
            "HIGHLIGHTER $c2 11.0 1\n" +
            "0.0,0.0,0.5\n"
        assertEquals(expected, SketchSerializer.serializeDocument(data))
        val parsed = SketchSerializer.parse(expected)
        assertEquals(PaperStyle.WHITE, parsed.paper)
        assertEquals(0, parsed.paperColor)
        assertEquals(null, parsed.artboard)
        assertFalse(parsed.layers[0].locked)
        assertEquals(expected, SketchSerializer.serializeDocument(parsed))
    }

    @Test
    fun emptyLayerListDocumentStillParses() {
        val text = SketchSerializer.serializeDocument(DocumentData(BackgroundStyle.DOTS, emptyList()))
        assertTrue(text.startsWith("ROPLOOP2"))
        val data = SketchSerializer.parse(text)
        assertEquals(0, data.layers.size)
        assertEquals(1, Sketch.fromDocument(data).layerCount)
    }

    @Test
    fun malformedExtendedLinesThrow() {
        val base = "ROPLOOP2\nDOTS\n1\n"
        // علم قفل خاطئ
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|0|2|0|0\n")
        }
        // عدّاد نصوص خاطئ
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|0|1|x|0\n")
        }
        // سطر نص تالف
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|0|0|1|0\n@text=bad\n")
        }
        val goodText = "@text=24.0;0;1.0;2.0;0.0;0;0;1.0;" + Base64Codec.encode("hi")
        // حمولة Base64 خاطئة
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|0|0|1|0\n@text=24.0;0;1.0;2.0;0.0;0;0;1.0;!!!\n")
        }
        // سطر صورة تالف
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|0|0|0|1\n@text=" + goodText.removePrefix("@text=") + "\n")
        }
        // سطر فرشاة تالف
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|1\n@brush=broken\nPEN 0 2.0 0\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|1\n@brush=x;abc\nPEN 0 2.0 0\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|1\n@brush=x;1.5\nPEN 0 2.0 0\n")
        }
        // إطار عمل تالف
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\n@artboard=abc\nL|1|0\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\n@artboard=" + Base64Codec.encode("X") + ";0;10\nL|1|0\n")
        }
        // لون ورق تالف
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\n@paperColor=oops\nL|1|0\n")
        }
        // عدّاد طبقات سالب
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n-1\n")
        }
        // عدد نقاط سالب
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse(base + "L|1|1\nPEN 0 2.0 -2\n")
        }
    }

    @Test
    fun validTextAndImageLinesParse() {
        val text = "ROPLOOP2\nDOTS\n1\nL|1|0|0|1|1\n" +
            "@text=20.0;255;5.0;6.0;0.0;1;0;1.0;" + Base64Codec.encode("مرحبا") + "\n" +
            "@image=" + Base64Codec.encode("id") + ";1.0;2.0;30.0;40.0;" +
            Base64Codec.encode("image/png") + ";1.0;AAAA\n"
        val parsed = SketchSerializer.parse(text)
        val layer = parsed.layers[0]
        assertFalse(layer.locked)
        assertEquals("مرحبا", layer.texts[0].text)
        assertTrue(layer.texts[0].bold)
        assertEquals("id", layer.images[0].id)
        assertEquals("image/png", layer.images[0].mime)
        assertEquals("AAAA", layer.images[0].data)
    }

    @Test
    fun base64CodecRoundTripsAndRejectsBadInput() {
        val bytes = ByteArray(256) { it.toByte() }
        assertEquals(bytes.toList(), Base64Codec.decode(Base64Codec.encode(bytes)).toList())
        assertEquals("", Base64Codec.encode(ByteArray(0)))
        assertEquals("", Base64Codec.encode(""))
        assertEquals("aGVsbG8=", Base64Codec.encode("hello"))
        assertEquals("hello", Base64Codec.decodeToString("aGVs bG8=\n"))
        for (bad in listOf("a", "ab", "abc", "a===", "=abc", "a=bc", "!!!!")) {
            var threw = false
            try {
                Base64Codec.decode(bad)
            } catch (e: IllegalArgumentException) {
                threw = true
            }
            assertTrue("should reject: $bad", threw)
        }
    }
}
