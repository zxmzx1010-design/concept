package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SketchSerializerTest {

    private fun sampleSketch(): Sketch {
        val s1 = Stroke(StrokeTool.PEN, 0xFF212121.toInt(), 2.5f).apply {
            add(1.5f, -2.25f, 0.8f)
            add(10f, 20f, 1f)
        }
        val s2 = Stroke(StrokeTool.HIGHLIGHTER, 0xFFFBC02D.toInt(), 11f).apply {
            add(0f, 0f, 0.5f)
        }
        return Sketch.fromDocument(
            DocumentData(
                BackgroundStyle.GRID,
                listOf(
                    ParsedLayer("Layer 1", true, listOf(s1)),
                    ParsedLayer("Layer 2", false, listOf(s2))
                )
            )
        )
    }

    @Test
    fun roundTripPreservesEverything() {
        val sketch = sampleSketch()
        val text = SketchSerializer.serialize(sketch)
        val data = SketchSerializer.parse(text)

        assertEquals(BackgroundStyle.GRID, data.background)
        assertEquals(2, data.layers.size)

        assertEquals("Layer 1", data.layers[0].name)
        assertTrue(data.layers[0].visible)
        val p = data.layers[0].strokes[0]
        assertEquals(StrokeTool.PEN, p.tool)
        assertEquals(0xFF212121.toInt(), p.color)
        assertEquals(2.5f, p.baseWidth, 1e-6f)
        assertEquals(2, p.points.size)
        assertEquals(1.5f, p.points[0].x, 1e-6f)
        assertEquals(-2.25f, p.points[0].y, 1e-6f)
        assertEquals(0.8f, p.points[0].pressure, 1e-6f)
        assertEquals(20f, p.points[1].y, 1e-6f)

        assertEquals("Layer 2", data.layers[1].name)
        assertFalse(data.layers[1].visible)
        val h = data.layers[1].strokes[0]
        assertEquals(StrokeTool.HIGHLIGHTER, h.tool)
        assertEquals(0xFFFBC02D.toInt(), h.color)
        assertEquals(1, h.points.size)
    }

    @Test
    fun roundTripIsStable() {
        val text1 = SketchSerializer.serialize(sampleSketch())
        val text2 = SketchSerializer.serialize(Sketch.fromDocument(SketchSerializer.parse(text1)))
        assertEquals(text1, text2)
    }

    @Test
    fun emptySketchRoundTrip() {
        val text = SketchSerializer.serialize(Sketch.empty())
        assertTrue(text.startsWith("ROPLOOP2"))
        val data = SketchSerializer.parse(text)
        assertEquals(1, data.layers.size)
        assertEquals(0, data.layers[0].strokes.size)
    }

    @Test
    fun emptyStrokeSurvivesRoundTrip() {
        val data = DocumentData(
            BackgroundStyle.WHITE,
            listOf(ParsedLayer("L", true, listOf(Stroke(StrokeTool.ERASER, 0, 5f))))
        )
        val parsed = SketchSerializer.parse(SketchSerializer.serializeDocument(data))
        assertEquals(1, parsed.layers[0].strokes.size)
        assertEquals(0, parsed.layers[0].strokes[0].points.size)
    }

    @Test
    fun legacyV1IsReadable() {
        val legacy = "LOAHATI1\n1\nPEN 16711680 3.0 2\n1,2,1.0 3,4,0.5\n"
        val data = SketchSerializer.parse(legacy)
        assertEquals(BackgroundStyle.DOTS, data.background)
        assertEquals(1, data.layers.size)
        assertEquals("Layer 1", data.layers[0].name)
        assertTrue(data.layers[0].visible)
        val s = data.layers[0].strokes[0]
        assertEquals(StrokeTool.PEN, s.tool)
        assertEquals(16711680, s.color)
        assertEquals(3f, s.baseWidth, 1e-6f)
        assertEquals(2, s.points.size)
        assertEquals(0.5f, s.points[1].pressure, 1e-6f)
    }

    @Test
    fun badMagicThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("NOPE\n1\n")
        }
    }

    @Test
    fun truncatedInputThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nLayer 1|1|1\nPEN 0 2.0 1\n")
        }
    }

    @Test
    fun badToolThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nL|1|1\nBRUSH 0 2.0 0\n")
        }
    }

    @Test
    fun badLayerHeaderThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nL|1\n")
        }
    }

    @Test
    fun badVisibilityFlagThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nL|2|0\n")
        }
    }

    @Test
    fun badNumbersThrow() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nL|1|1\nPEN notacolor 2.0 0\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nL|1|1\nPEN 0 wide 0\n")
        }
    }

    @Test
    fun wrongPointCountThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            SketchSerializer.parse("ROPLOOP2\nDOTS\n1\nL|1|1\nPEN 0 2.0 3\n1,1,1 2,2,1\n")
        }
    }
}
