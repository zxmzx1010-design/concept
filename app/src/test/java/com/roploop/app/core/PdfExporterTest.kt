package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfExporterTest {

    private fun ascii(bytes: ByteArray): String = String(bytes, Charsets.ISO_8859_1)

    /** يتحقق من بنية xref: كل إدخال يشير إلى بداية الكائن الصحيح. */
    private fun assertValidPdf(pdf: ByteArray) {
        val s = ascii(pdf)
        assertTrue("missing header", s.startsWith("%PDF-1.4\n"))
        assertTrue("missing EOF", s.trimEnd().endsWith("%%EOF"))
        val sx = s.lastIndexOf("startxref\n")
        assertTrue(sx > 0)
        val offset = s.substring(sx + "startxref\n".length).substringBefore('\n').trim().toInt()
        assertTrue("xref offset out of range", offset in 0 until pdf.size)
        assertEquals("xref", s.substring(offset, offset + 4))
        val lines = s.substring(offset).split('\n')
        val size = lines[1].trim().split(' ')[1].toInt()
        assertEquals("0000000000 65535 f ", lines[2])
        for (i in 1 until size) {
            val entry = lines[2 + i]
            assertEquals("bad xref entry width: $entry", 19, entry.length)
            val off = entry.substring(0, 10).toInt()
            val expected = "$i 0 obj\n"
            assertTrue("object $i not at $off (found: ${s.substring(off, minOf(off + 12, s.length))})", s.startsWith(expected, off))
            assertTrue("object $i missing endobj", s.indexOf("endobj", off) > off)
        }
        val objCount = Regex("(?m)^(\\d+) 0 obj$").findAll(s).count()
        assertEquals(size - 1, objCount)
    }

    private fun sampleSketch(): Sketch {
        val sketch = Sketch()
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 4f).apply {
            add(0f, 0f, 1f)
            add(30f, 10f, 1f)
            add(60f, 0f, 1f)
        })
        sketch.addStroke(Stroke(StrokeTool.HIGHLIGHTER, 0xFFFFEB3B.toInt(), 6f).apply {
            add(0f, 20f, 1f)
            add(60f, 20f, 1f)
        })
        sketch.addText(TextItem("Hello (PDF)", 10f, 60f, 24f, 0xFF1565C0.toInt(), bold = true))
        return sketch
    }

    @Test
    fun vectorExportHasValidStructure() {
        val pdf = PdfExporter.exportVector(sampleSketch())
        assertValidPdf(pdf)
        val s = ascii(pdf)
        assertTrue(s.contains("/Type /Catalog"))
        assertTrue(s.contains("/Type /Pages"))
        assertTrue(s.contains("/Type /Page"))
        assertTrue(s.contains("/MediaBox ["))
        assertTrue(s.contains("/BaseFont /Helvetica"))
        assertTrue(s.contains("/BaseFont /Helvetica-Bold"))
        assertTrue(s.contains(" re f"))          // خلفية
        assertTrue(s.contains(" c\n"))            // منحنيات تكعيبية
        assertTrue(s.contains("\nS\n"))           // خطوط مرسومة
        assertTrue(s.contains("(Hello \\(PDF\\)) Tj"))
        assertTrue(s.contains("/GS1 gs"))         // شفافية الهايلايتر
        assertTrue(s.contains("/ca 0.43"))
        assertTrue(s.contains("/F2 24 Tf"))       // عريض
    }

    @Test
    fun emptySketchStillProducesValidPdf() {
        val pdf = PdfExporter.exportVector(Sketch.empty())
        assertValidPdf(pdf)
        val s = ascii(pdf)
        assertTrue(s.contains("/MediaBox [0 0 100 100]"))
        assertFalse(s.contains("\nS\n"))
    }

    @Test
    fun artboardDefinesPageSize() {
        val sketch = sampleSketch()
        sketch.artboard = Artboard("Card", 400f, 300f)
        val s = ascii(PdfExporter.exportVector(sketch))
        assertTrue(s.contains("/MediaBox [0 0 400 300]"))
    }

    @Test
    fun nonLatinTextIsSubstitutedInVectorPath() {
        val sketch = Sketch()
        sketch.addText(TextItem("مرحبا", 10f, 50f, 20f, 0xFF000000.toInt()))
        val s = ascii(PdfExporter.exportVector(sketch))
        assertTrue(s.contains("(?????) Tj"))
    }

    @Test
    fun rotatedTextUsesTextMatrix() {
        val sketch = Sketch()
        sketch.addText(TextItem("R", 10f, 50f, 20f, 0xFF000000.toInt(), rotation = 90f))
        val s = ascii(PdfExporter.exportVector(sketch))
        assertTrue(s.contains("0 1 -1 0 "))
        assertTrue(s.contains(" cm\n0 0 Td\n(R) Tj"))
    }

    @Test
    fun dottedBrushProducesCircleFills() {
        val sketch = Sketch()
        sketch.addStroke(
            Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 3f, brushId = "basics.dotted").apply {
                add(0f, 0f, 1f)
                add(80f, 0f, 1f)
            }
        )
        val pdf = PdfExporter.exportVector(sketch)
        assertValidPdf(pdf)
        val s = ascii(pdf)
        assertTrue(s.contains(" m\n"))
        assertTrue(s.contains(" c\n"))
        assertTrue(s.contains("f\n"))
    }

    @Test
    fun pressureVariedStrokeExportsSegments() {
        val sketch = Sketch()
        sketch.addStroke(Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 6f).apply {
            add(0f, 0f, 0.1f)
            add(20f, 0f, 1f)
            add(40f, 10f, 0.1f)
        })
        val s = ascii(PdfExporter.exportVector(sketch))
        assertTrue(s.contains(" l S\n"))
        assertFalse(s.contains(" c\n"))
    }

    @Test
    fun jpegExportWrapsImageInFullPagePdf() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4, 0xFF.toByte(), 0xD9.toByte())
        val pdf = PdfExporter.exportJpeg(jpeg, 4, 3)
        assertValidPdf(pdf)
        val s = ascii(pdf)
        assertTrue(s.contains("/Filter /DCTDecode"))
        assertTrue(s.contains("/Width 4 /Height 3"))
        assertTrue(s.contains("/MediaBox [0 0 4 3]"))
        assertTrue(s.contains("q 4 0 0 3 0 0 cm /Im1 Do Q"))
        // بايتات JPEG الأصلية موجودة داخل الدفق
        val streamStart = s.indexOf("stream\n", s.indexOf("/DCTDecode")) + "stream\n".length
        assertEquals(jpeg.toList(), pdf.copyOfRange(streamStart, streamStart + jpeg.size).toList())
    }

    @Test
    fun jpegExportRejectsBadSize() {
        assertThrows(IllegalArgumentException::class.java) { PdfExporter.exportJpeg(byteArrayOf(1), 0, 10) }
        assertThrows(IllegalArgumentException::class.java) { PdfExporter.exportJpeg(byteArrayOf(1), 10, -1) }
    }
}
