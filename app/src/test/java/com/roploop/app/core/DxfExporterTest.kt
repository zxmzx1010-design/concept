package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DxfExporterTest {

    private fun sample(): Sketch {
        val sketch = Sketch()
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFFFF0000.toInt(), 2f).apply {
            add(0f, 0f)
            add(100f, 50f)
            add(150f, 80f)
        })
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 4f).apply {
            add(10f, 10f)
        })
        sketch.addText(TextItem("Hello", 20f, 30f, 12f, 0xFF0000FF.toInt(), rotation = 45f))
        sketch.addText(TextItem("س", 5f, 5f, 10f, 0xFF00FF00.toInt()))
        sketch.renameLayer(0, "Walls <A>")
        return sketch
    }

    @Test
    fun exportHasHeaderTablesEntitiesAndEof() {
        val dxf = DxfExporter.export(sample())
        assertTrue(dxf.startsWith("0\r\nSECTION\r\n2\r\nHEADER\r\n"))
        assertTrue(dxf.endsWith("0\r\nEOF\r\n"))
        assertTrue(dxf.contains("9\r\n\$ACADVER\r\n1\r\nAC1009\r\n"))
        assertTrue(dxf.contains("2\r\nLTYPE\r\n"))
        assertTrue(dxf.contains("2\r\nLAYER\r\n"))
        assertTrue(dxf.contains("2\r\nSTYLE\r\n"))
        assertTrue(dxf.contains("2\r\nBLOCKS\r\n"))
        assertTrue(dxf.contains("2\r\nENTITIES\r\n"))
        assertTrue(dxf.contains("\$EXTMIN\r\n10\r\n-2.0000\r\n20\r\n-82.0000\r\n"))
    }

    @Test
    fun strokesBecomeLineAndCircleEntitiesWithFlippedY() {
        val dxf = DxfExporter.export(sample())
        assertEquals(2, Regex("0\r\nLINE\r\n").findAll(dxf).count())
        assertEquals(1, Regex("0\r\nCIRCLE\r\n").findAll(dxf).count())
        // أول خط: (0,0) → (100,50) يصبح (0,0) → (100,-50)
        assertTrue(dxf.contains("8\r\nWalls  A\r\n62\r\n1\r\n6\r\nCONTINUOUS\r\n10\r\n0.0000\r\n20\r\n0.0000\r\n30\r\n0.0\r\n11\r\n100.0000\r\n21\r\n-50.0000\r\n31\r\n0.0\r\n"))
        // الدائرة للنقطة المفردة (10,10) نصف قطر 2
        assertTrue(dxf.contains("0\r\nCIRCLE\r\n8\r\nWalls  A\r\n62\r\n7\r\n10\r\n10.0000\r\n20\r\n-10.0000\r\n30\r\n0.0\r\n40\r\n2.0000\r\n"))
    }

    @Test
    fun textsUseTextEntitiesAndEscapeNonAscii() {
        val dxf = DxfExporter.export(sample())
        assertEquals(2, Regex("0\r\nTEXT\r\n").findAll(dxf).count())
        assertTrue(dxf.contains("1\r\nHello\r\n"))
        assertTrue(dxf.contains("50\r\n45.0000\r\n"))
        assertTrue(dxf.contains("1\r\n\\U+0633\r\n"))
        assertTrue(dxf.contains("62\r\n5\r\n")) // أزرق
        assertTrue(dxf.contains("62\r\n3\r\n")) // أخضر
    }

    @Test
    fun hiddenLayersAreExcluded() {
        val sketch = sample()
        sketch.addLayer()
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 2f).apply {
            add(9999f, 9999f)
            add(9998f, 9998f)
        })
        sketch.setLayerVisible(1, false)
        val dxf = DxfExporter.export(sketch)
        assertFalse(dxf.contains("9999"))
        assertEquals(2, Regex("0\r\nLINE\r\n").findAll(dxf).count())
        // اسم الطبقة المخفية ما يزال في جدول الطبقات
        assertTrue(dxf.contains("Layer 2"))
    }

    @Test
    fun emptySketchProducesValidEmptyDxf() {
        val dxf = DxfExporter.export(Sketch.empty())
        assertTrue(dxf.contains("ENTITIES\r\n0\r\nENDSEC\r\n0\r\nEOF\r\n"))
        assertTrue(dxf.contains("Layer 1"))
        assertFalse(dxf.contains("0\r\nLINE\r\n"))
    }

    @Test
    fun dashPatternUsedForCrosshatchBrush() {
        val hatchBrush = BrushLibrary.brushes.first { it.kind == BrushKind.CROSSHATCH }
        val sketch = Sketch()
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 2f, brushId = hatchBrush.id).apply {
            add(0f, 0f)
            add(10f, 0f)
        })
        val dxf = DxfExporter.export(sketch)
        assertTrue(dxf.contains("6\r\nDASHED\r\n"))
        assertFalse(dxf.contains("6\r\nCONTINUOUS\r\n10\r\n0.0000\r\n20\r\n0.0000"))
    }
}
