package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SvgExporterTest {

    private fun strokeWith(
        vararg xy: Pair<Float, Float>,
        tool: StrokeTool = StrokeTool.PEN,
        color: Int = 0xFF000000.toInt(),
        width: Float = 2f
    ): Stroke = Stroke(tool, color, width).apply {
        xy.forEach { add(it.first, it.second) }
    }

    private fun docOf(vararg strokes: Stroke, bg: BackgroundStyle = BackgroundStyle.WHITE) =
        Sketch.fromDocument(
            DocumentData(bg, listOf(ParsedLayer("L", true, strokes.toList())))
        )

    @Test
    fun emptyDocumentProducesValidSvg() {
        val svg = SvgExporter.export(Sketch.empty())
        assertTrue(svg.startsWith("<svg"))
        assertTrue(svg.contains("</svg>"))
        assertTrue(svg.contains("fill=\"#FFFFFF\""))
        assertFalse(svg.contains("<path"))
    }

    @Test
    fun strokeBecomesSmoothedPath() {
        val svg = SvgExporter.export(docOf(strokeWith(0f to 0f, 10f to 0f, 20f to 5f)))
        assertTrue(svg.contains("<path"))
        assertTrue(svg.contains("M"))
        assertTrue(svg.contains(" Q")) // تنعيم رباعي مثل العرض
        assertTrue(svg.contains("stroke=\"#000000\""))
        assertTrue(svg.contains("stroke-linecap=\"round\""))
        assertFalse(svg.contains("opacity")) // قلم معتم بلا شفافية
    }

    @Test
    fun singlePointBecomesCircle() {
        val svg = SvgExporter.export(docOf(strokeWith(5f to 5f)))
        assertTrue(svg.contains("<circle"))
    }

    @Test
    fun highlighterHasOpacityAndWiderStroke() {
        val svg = SvgExporter.export(
            docOf(strokeWith(0f to 0f, 10f to 0f, tool = StrokeTool.HIGHLIGHTER, width = 4f))
        )
        assertTrue(svg.contains("opacity=\"0.43\""))
        assertTrue(svg.contains("stroke-width=\"14\"")) // 4 × 3.5
    }

    @Test
    fun colorIsRenderedAsHex() {
        val svg = SvgExporter.export(
            docOf(strokeWith(0f to 0f, 5f to 5f, color = 0xFF1E88E5.toInt()))
        )
        assertTrue(svg.contains("stroke=\"#1E88E5\""))
    }

    @Test
    fun hiddenLayersAreExcluded() {
        val visible = strokeWith(0f to 0f, 10f to 10f)
        val hidden = strokeWith(500f to 500f, 600f to 600f)
        val sketch = Sketch.fromDocument(
            DocumentData(
                BackgroundStyle.WHITE,
                listOf(
                    ParsedLayer("A", true, listOf(visible)),
                    ParsedLayer("B", false, listOf(hidden))
                )
            )
        )
        val svg = SvgExporter.export(sketch)
        assertEquals(1, svg.split("<path").size - 1)
        assertFalse(svg.contains("500"))
    }

    @Test
    fun scaleDoublesDimensions() {
        val sketch = docOf(strokeWith(0f to 0f, 100f to 0f, 100f to 10f))
        val svg1 = SvgExporter.export(sketch, scale = 1f)
        val svg2 = SvgExporter.export(sketch, scale = 2f)
        val w1 = svg1.substringAfter("width=\"").substringBefore('"').toFloat()
        val w2 = svg2.substringAfter("width=\"").substringBefore('"').toFloat()
        assertEquals(w1 * 2f, w2, 0.01f)
    }

    @Test
    fun pressureVariedStrokeUsesLineSegments() {
        val s = Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 6f).apply {
            add(0f, 0f, 0.2f)
            add(10f, 0f, 1f)
            add(20f, 5f, 0.3f)
        }
        val svg = SvgExporter.export(docOf(s))
        assertTrue(svg.contains(" L"))  // مقاطع خطوط
        assertFalse(svg.contains(" Q")) // بلا منحنيات ناعمة
    }

    @Test
    fun uniformPressureStrokeStaysSmooth() {
        val s = Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 6f).apply {
            add(0f, 0f, 1f)
            add(10f, 0f, 1f)
            add(20f, 5f, 1f)
        }
        val svg = SvgExporter.export(docOf(s))
        assertTrue(svg.contains(" Q"))
        assertFalse(svg.contains(" L"))
    }

    @Test
    fun coordinatesAreShiftedByMargin() {
        // خط عند (0,0) بسماكة 2: الحدود تبدأ من -2، فيظهر عند 48+2 = 50 وليس صفر
        val svg = SvgExporter.export(docOf(strokeWith(0f to 0f, 10f to 0f)))
        assertTrue(svg.contains("M50 "))
    }
}
