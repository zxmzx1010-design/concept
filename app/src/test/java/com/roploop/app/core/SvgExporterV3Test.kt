package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SvgExporterV3Test {

    private fun stroke(brushId: String = BrushLibrary.DEFAULT_ID, width: Float = 4f): Stroke =
        Stroke(StrokeTool.PEN, 0xFF000000.toInt(), width, brushId = brushId).apply {
            add(0f, 0f, 1f)
            add(40f, 10f, 1f)
            add(80f, 0f, 1f)
        }

    private fun sketchOf(vararg strokes: Stroke): Sketch {
        val s = Sketch()
        strokes.forEach { s.addStroke(it) }
        return s
    }

    @Test
    fun textsAreExportedAndEscaped() {
        val sketch = Sketch()
        sketch.addText(TextItem("A < B & \"C\"", 10f, 50f, 20f, 0xFF1565C0.toInt(), bold = true, italic = true))
        val svg = SvgExporter.export(sketch)
        assertTrue(svg.contains("<text "))
        assertTrue(svg.contains("A &lt; B &amp; &quot;C&quot;"))
        assertTrue(svg.contains("font-size=\"20\""))
        assertTrue(svg.contains("font-weight=\"bold\""))
        assertTrue(svg.contains("font-style=\"italic\""))
        assertTrue(svg.contains("fill=\"#1565C0\""))
        assertTrue(svg.endsWith("</svg>\n"))
    }

    @Test
    fun arabicTextSurvivesAsUtf8() {
        val sketch = Sketch()
        sketch.addText(TextItem("مرحبا يا عالم", 10f, 50f, 20f, 0xFF000000.toInt()))
        val svg = SvgExporter.export(sketch)
        assertTrue(svg.contains(">مرحبا يا عالم</text>"))
    }

    @Test
    fun includeTextsFalseHidesTextEntities() {
        val sketch = SketchedWithText()
        val svg = SvgExporter.export(sketch, SvgOptions(includeTexts = false))
        assertFalse(svg.contains("<text"))
        assertTrue(svg.contains("<path"))
    }

    private fun SketchedWithText(): Sketch {
        val sketch = sketchOf(stroke())
        sketch.addText(TextItem("Hidden?", 10f, 50f, 20f, 0xFF000000.toInt()))
        return sketch
    }

    @Test
    fun imagesAreEmbeddedAsDataUri() {
        val sketch = Sketch()
        sketch.addImage(ImageItem("img", 10f, 20f, 100f, 80f, "QUJD", "image/png", 0.8f))
        val svg = SvgExporter.export(sketch)
        assertTrue(svg.contains("<image "))
        assertTrue(svg.contains("width=\"100\" height=\"80\""))
        assertTrue(svg.contains("href=\"data:image/png;base64,QUJD\""))
        assertTrue(svg.contains("opacity=\"0.8\""))
        val noImages = SvgExporter.export(sketch, SvgOptions(includeImages = false))
        assertFalse(noImages.contains("<image"))
    }

    @Test
    fun paperColorAndTransparencyAffectBackground() {
        val sketch = sketchOf(stroke())
        sketch.paper = PaperStyle.CREAM
        val cream = SvgExporter.export(sketch)
        assertTrue(cream.contains("fill=\"#F4EDDD\""))
        sketch.paper = PaperStyle.KRAFT
        assertTrue(SvgExporter.export(sketch).contains("fill=\"#C9A77C\""))
        val transparent = SvgExporter.export(sketch, SvgOptions(transparent = true))
        assertFalse(transparent.contains("<rect"))
        assertTrue(transparent.contains("<path"))
    }

    @Test
    fun emptyTransparentDocumentHasNoRect() {
        val svg = SvgExporter.export(Sketch.empty(), SvgOptions(transparent = true))
        assertTrue(svg.startsWith("<svg"))
        assertFalse(svg.contains("<rect"))
        assertTrue(svg.contains("</svg>"))
    }

    @Test
    fun dottedBrushExportsCircles() {
        val svg = SvgExporter.export(sketchOf(stroke("basics.dotted")))
        assertTrue(svg.contains("<circle"))
        assertTrue(svg.split("<circle").size - 1 >= 4)
        assertFalse(svg.contains("<path"))
    }

    @Test
    fun airbrushUsesBlurFilter() {
        val svg = SvgExporter.export(sketchOf(stroke("basics.airbrush", 6f)))
        assertTrue(svg.contains("<filter id=\"b"))
        assertTrue(svg.contains("feGaussianBlur"))
        assertTrue(svg.contains("filter=\"url(#b"))
        // نصف قطر الضبابية مشتق من العرض
        assertTrue(svg.contains("opacity=\"0.35\""))
    }

    @Test
    fun fillBrushProducesClosedFilledPath() {
        val s = Stroke(StrokeTool.PEN, 0xFF00AA00.toInt(), 3f, brushId = "basics.fill").apply {
            add(0f, 0f); add(40f, 0f); add(40f, 40f)
        }
        val svg = SvgExporter.export(sketchOf(s))
        assertTrue(svg.contains(" Z\" fill=\"#00AA00\""))
    }

    @Test
    fun crosshatchUsesDashArray() {
        val hatch = BrushLibrary.brushes.first { it.kind == BrushKind.CROSSHATCH }
        val svg = SvgExporter.export(sketchOf(stroke(hatch.id, 2f)))
        assertTrue(svg.contains("stroke-dasharray="))
    }

    @Test
    fun strokeOpacityIsReflected() {
        val s = Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 4f, opacity = 0.5f).apply {
            add(0f, 0f); add(10f, 0f); add(20f, 5f)
        }
        val svg = SvgExporter.export(sketchOf(s))
        assertTrue(svg.contains("opacity=\"0.5\""))
    }

    @Test
    fun artboardSetsDocumentSizeAndOrigin() {
        val sketch = sketchOf(stroke())
        sketch.artboard = Artboard("A4", 400f, 300f)
        val svg = SvgExporter.export(sketch)
        assertTrue(svg.contains("width=\"400\" height=\"300\" viewBox=\"0 0 400 300\""))
        assertTrue(svg.contains("M0 0 Q"))
    }

    @Test
    fun legacyBasicPenStaysIdenticalToV3() {
        val s = Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 2f).apply { add(0f, 0f); add(10f, 0f) }
        val sketch = sketchOf(s)
        val svg1 = SvgExporter.export(sketch)
        val svg2 = SvgExporter.export(sketch, SvgOptions(scale = 1f))
        assertEquals(svg1, svg2)
        assertFalse(svg1.contains("filter"))
        assertFalse(svg1.contains("dasharray"))
        assertFalse(svg1.contains("opacity"))
    }

    private fun parseXml(xml: String) {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val builder = factory.newDocumentBuilder()
        builder.parse(org.xml.sax.InputSource(java.io.StringReader(xml)))
    }

    @Test
    fun everyStrokeVariantProducesWellFormedSvg() {
        val sketch = Sketch()
        // خط بضغط متغير (المسار الأصلي كان يُخرج علامة اقتباس مزدوجة)
        val pressure = Stroke(StrokeTool.PEN, 0xFF1E4E8C.toInt(), 6f, brushId = "basics.pen").apply {
            add(0f, 0f, 0.3f); add(20f, 10f, 1f); add(50f, 0f, 0.5f)
        }
        sketch.addStroke(pressure)
        // خط بسماكة ثابتة ومعتم
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 3f).apply {
            add(5f, 5f); add(25f, 15f); add(45f, 5f)
        })
        // خط بسماكة ثابتة وشبه شفاف
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 4f, opacity = 0.5f).apply {
            add(10f, 30f); add(30f, 40f); add(50f, 30f)
        })
        // فرش ضبابية / نقاط / تعبئة / نقطة واحدة / تحديد
        sketch.addStroke(stroke("basics.airbrush", 5f))
        sketch.addStroke(stroke("basics.dotted", 3f))
        val fill = Stroke(StrokeTool.PEN, 0xFF00AA00.toInt(), 3f, brushId = "basics.fill").apply {
            add(0f, 0f); add(30f, 0f); add(30f, 30f); add(0f, 30f)
        }
        sketch.addStroke(fill)
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFFFF0000.toInt(), 8f).apply { add(12f, 12f) })
        sketch.addText(TextItem("A < B & \"C\"", 10f, 60f, 20f, 0xFF1565C0.toInt(), bold = true, italic = true))
        sketch.addImage(ImageItem("img", 10f, 20f, 100f, 80f, "QUJD", "image/png", 0.8f))
        val svg = SvgExporter.export(sketch)
        assertFalse("must not contain doubled quotes", svg.contains("\"\""))
        parseXml(svg)
    }

    @Test
    fun artboardAndTransparentSvgAreWellFormed() {
        val sketch = sketchOf(
            Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 4f, opacity = 0.6f).apply {
                add(0f, 0f, 0.4f); add(40f, 10f, 1f); add(80f, 0f, 0.7f)
            }
        )
        sketch.artboard = Artboard("A4", 400f, 300f)
        parseXml(SvgExporter.export(sketch, SvgOptions(scale = 2f, transparent = true)))
        parseXml(SvgExporter.export(sketch, SvgOptions(includeImages = false, includeTexts = false)))
        parseXml(SvgExporter.export(Sketch.empty()))
    }
}
