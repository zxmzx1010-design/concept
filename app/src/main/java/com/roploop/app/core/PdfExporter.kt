package com.roploop.app.core

import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * مُصدِّر PDF مستقل بلا أي اعتماديات (كاتب PDF 1.4 يدوي):
 *  - exportVector: صفحة متجهية بخطوط ونصوص لاتينية (Base14 Helvetica) وخلفية بلون الورق.
 *  - exportJpeg: صفحة PDF تضم صورة JPEG كاملة الصفحة (DCTDecode) — تُستخدم على أندرويد
 *    لتصدير الصفحة النهائية بكل الفرش والعربية والصور بدقة البكسل.
 */
object PdfExporter {

    private const val MARGIN = 48f

    // ---------------- كاتب ملفات PDF منخفض المستوى ----------------

    private class PdfBuilder {
        private val objects = ArrayList<ByteArray?>()

        fun reserve(): Int {
            objects.add(null)
            return objects.size
        }

        fun set(id: Int, body: ByteArray) {
            objects[id - 1] = body
        }

        fun add(body: ByteArray): Int {
            objects.add(body)
            return objects.size
        }

        fun addAscii(body: String): Int = add(body.toByteArray(Charsets.ISO_8859_1))

        fun addStream(dict: String, data: ByteArray): Int {
            val out = ByteArrayOutputStream()
            out.write("<< $dict /Length ${data.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
            out.write(data)
            out.write("\nendstream".toByteArray(Charsets.ISO_8859_1))
            return add(out.toByteArray())
        }

        fun build(rootId: Int): ByteArray {
            val out = ByteArrayOutputStream()
            out.write("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1))
            val offsets = IntArray(objects.size)
            for (i in objects.indices) {
                offsets[i] = out.size()
                out.write("${i + 1} 0 obj\n".toByteArray(Charsets.ISO_8859_1))
                out.write(objects[i] ?: "<< >>".toByteArray(Charsets.ISO_8859_1))
                out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))
            }
            val xrefOffset = out.size()
            out.write("xref\n".toByteArray(Charsets.ISO_8859_1))
            out.write("0 ${objects.size + 1}\n".toByteArray(Charsets.ISO_8859_1))
            out.write("0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
            for (off in offsets) {
                out.write(String.format(Locale.US, "%010d 00000 n \n", off).toByteArray(Charsets.ISO_8859_1))
            }
            out.write("trailer\n<< /Size ${objects.size + 1} /Root $rootId 0 R >>\n".toByteArray(Charsets.ISO_8859_1))
            out.write("startxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
            return out.toByteArray()
        }
    }

    // ---------------- تصدير متجهي ----------------

    fun exportVector(sketch: Sketch): ByteArray {
        val strokes = sketch.visibleStrokes().filter { !it.isEmpty }
        val texts = sketch.visibleTexts()
        val images = sketch.visibleImages().filter { it.data.isEmpty() } // الصور المضمّنة تحتاج مسار raster

        val artboard = sketch.artboard
        val rawBounds = artboard?.let { floatArrayOf(0f, 0f, it.width, it.height) }
            ?: unionBounds(strokes, texts)
        val bounds = rawBounds ?: floatArrayOf(0f, 0f, 100f, 100f)
        val margin = if (artboard != null || rawBounds == null) 0f else MARGIN
        val minX = bounds[0] - margin
        val minY = bounds[1] - margin
        val pageW = max(1f, bounds[2] - bounds[0] + margin * 2)
        val pageH = max(1f, bounds[3] - bounds[1] + margin * 2)
        if (images.isEmpty() && sketch.visibleImages().isNotEmpty()) {
            // إشارة للصور غير المدعومة في المسار المتجهي — يتجاهلها المتجه وتُصدَّر في المسار النقطي
        }

        val content = StringBuilder()

        // خلفية بلون الورق
        val bg = paperRgb(sketch)
        content.append(rgbOp(bg[0], bg[1], bg[2])).append(" rg 0 0 ")
            .append(fmt(pageW)).append(' ').append(fmt(pageH)).append(" re f\n")

        val aliases = HashMap<Float, String>()
        val gsIds = ArrayList<Int>()
        val builder = PdfBuilder()
        val catalogId = builder.reserve()
        val pagesId = builder.reserve()
        val pageId = builder.reserve()
        val fontRegular = builder.addAscii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
        val fontBold = builder.addAscii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
        val fontItalic = builder.addAscii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Oblique /Encoding /WinAnsiEncoding >>")

        fun x(wx: Float): Float = wx - minX
        fun y(wy: Float): Float = pageH - (wy - minY)

        // حالة الشفافية الحالية في دفق المحتوى (الافتراضية 1) — نغيّرها فقط عند الاختلاف
        var currentAlpha = 1f
        fun applyAlpha(alpha: Float, out: StringBuilder) {
            val a = alpha.coerceIn(0f, 1f)
            if (a == currentAlpha) return
            val name = aliases.getOrPut(a) {
                val n = "GS${aliases.size + 1}"
                gsIds.add(builder.addAscii("<< /Type /ExtGState /ca ${fmt4(a)} /CA ${fmt4(a)} >>"))
                n
            }
            out.append('/').append(name).append(" gs\n")
            currentAlpha = a
        }

        for (s in strokes) {
            applyAlpha(s.effectiveOpacity, content)
            val rgb = rgb(s.color)
            content.append(rgbOp(rgb[0], rgb[1], rgb[2])).append(" RG ")
                .append(rgbOp(rgb[0], rgb[1], rgb[2])).append(" rg\n")
            val width = s.uniformWidth()
            content.append(fmt(width)).append(" w 1 J 1 j\n")
            val kind = s.brush.kind
            if (kind == BrushKind.CROSSHATCH || kind == BrushKind.HALFTONE) {
                content.append('[').append(fmt(max(1f, width * 0.6f))).append(' ')
                    .append(fmt(max(1f, width * 0.35f))).append("] 0 d\n")
            }
            when {
                kind == BrushKind.DOTTED && s.points.size > 1 -> {
                    val spacing = max(width * 1.6f, 2f)
                    for (p in resample(s.points, spacing)) {
                        circlePath(content, x(p.x), y(p.y), max(1f, width / 2f))
                        content.append("f\n")
                    }
                }
                kind == BrushKind.FILL && s.points.size > 2 -> {
                    content.append(fmt(x(s.points[0].x))).append(' ').append(fmt(y(s.points[0].y))).append(" m\n")
                    for (i in 1 until s.points.size) {
                        content.append(fmt(x(s.points[i].x))).append(' ').append(fmt(y(s.points[i].y))).append(" l\n")
                    }
                    content.append("h f\n")
                }
                s.points.size == 1 -> {
                    val p = s.points[0]
                    circlePath(content, x(p.x), y(p.y), width / 2f)
                    content.append("f\n")
                }
                s.hasPressureVariation() -> {
                    val ws = s.widths()
                    for (i in 0 until s.points.size - 1) {
                        val a = s.points[i]
                        val b = s.points[i + 1]
                        val avg = (ws[i] + ws[i + 1]) / 2f
                        content.append(fmt(avg)).append(" w\n")
                        content.append(fmt(x(a.x))).append(' ').append(fmt(y(a.y))).append(" m ")
                            .append(fmt(x(b.x))).append(' ').append(fmt(y(b.y))).append(" l S\n")
                    }
                }
                kind == BrushKind.PATTERN || kind == BrushKind.WALL -> {
                    // تقريب: خط عريض بشفافية أخف + خطوط متقاطعة داخلية
                    val pts = s.points
                    strokeSmooth(content, pts) { p -> x(p.x) to y(p.y) }
                    content.append("S\n")
                }
                else -> {
                    strokeSmooth(content, s.points) { p -> x(p.x) to y(p.y) }
                    content.append("S\n")
                }
            }
            content.append("[] 0 d\n")
        }

        // النصوص (Base14 — الحروف اللاتينية/WinAnsi؛ غيرها يُستبدل بـ ? في المسار المتجهي)
        for (t in texts) {
            val font = when {
                t.bold -> "/F2"
                t.italic -> "/F3"
                else -> "/F1"
            }
            val rgb = rgb(t.color)
            applyAlpha(t.opacity, content)
            content.append("BT\n")
            content.append(font).append(' ').append(fmt(t.size)).append(" Tf\n")
            content.append(rgbOp(rgb[0], rgb[1], rgb[2])).append(" rg\n")
            val rad = Math.toRadians(t.rotation.toDouble())
            val c = cos(rad).toFloat()
            val sn = sin(rad).toFloat()
            val px = x(t.x)
            val py = y(t.y)
            // مصفوفة النص: [cos sin -sin cos x y] cm ثم 0 0 Td
            content.append(fmt4(c)).append(' ').append(fmt4(sn)).append(' ')
                .append(fmt4(-sn)).append(' ').append(fmt4(c)).append(' ')
                .append(fmt(px)).append(' ').append(fmt(py)).append(" cm\n")
            content.append("0 0 Td\n(").append(escapePdfText(t.text)).append(") Tj\nET\n")
        }

        val contentId = builder.addStream("", content.toString().toByteArray(Charsets.ISO_8859_1))

        val resources = StringBuilder("<< /Font << /F1 $fontRegular 0 R /F2 $fontBold 0 R /F3 $fontItalic 0 R >>")
        if (gsIds.isNotEmpty()) {
            resources.append(" /ExtGState << ")
            for ((i, id) in gsIds.withIndex()) {
                resources.append("/GS${i + 1} $id 0 R ")
            }
            resources.append(">>")
        }
        resources.append(" >>")

        builder.set(catalogId, "<< /Type /Catalog /Pages $pagesId 0 R >>".toByteArray(Charsets.ISO_8859_1))
        builder.set(pagesId, "<< /Type /Pages /Kids [$pageId 0 R] /Count 1 >>".toByteArray(Charsets.ISO_8859_1))
        builder.set(
            pageId,
            ("<< /Type /Page /Parent $pagesId 0 R /MediaBox [0 0 ${fmt(pageW)} ${fmt(pageH)}] " +
                "/Contents $contentId 0 R /Resources $resources >>").toByteArray(Charsets.ISO_8859_1)
        )
        return builder.build(catalogId)
    }

    // ---------------- تصدير نقطي (JPEG) ----------------

    /** يلفّ صورة JPEG كصفحة PDF كاملة (لتصدير بكسل دقيق لكل الفرش والنصوص). */
    fun exportJpeg(jpeg: ByteArray, width: Int, height: Int, qualityNote: String = ""): ByteArray {
        require(width > 0 && height > 0) { "bad image size" }
        val builder = PdfBuilder()
        val catalogId = builder.reserve()
        val pagesId = builder.reserve()
        val pageId = builder.reserve()
        val content = "q $width 0 0 $height 0 0 cm /Im1 Do Q\n"
        val contentId = builder.addStream("", content.toByteArray(Charsets.ISO_8859_1))
        val imgId = builder.addStream(
            "/Type /XObject /Subtype /Image /Width $width /Height $height " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode",
            jpeg
        )
        builder.set(catalogId, "<< /Type /Catalog /Pages $pagesId 0 R >>".toByteArray(Charsets.ISO_8859_1))
        builder.set(pagesId, "<< /Type /Pages /Kids [$pageId 0 R] /Count 1 >>".toByteArray(Charsets.ISO_8859_1))
        builder.set(
            pageId,
            ("<< /Type /Page /Parent $pagesId 0 R /MediaBox [0 0 $width $height] " +
                "/Contents $contentId 0 R /Resources << /XObject << /Im1 $imgId 0 R >> >> >>")
                .toByteArray(Charsets.ISO_8859_1)
        )
        return builder.build(catalogId)
    }

    // ---------------- مساعدات الرسم ----------------

    private fun strokeSmooth(
        sb: StringBuilder,
        points: List<StrokePoint>,
        map: (StrokePoint) -> Pair<Float, Float>
    ) {
        val first = map(points[0])
        sb.append(fmt(first.first)).append(' ').append(fmt(first.second)).append(" m\n")
        var curX = first.first
        var curY = first.second
        for (seg in StrokePathBuilder.segments(points)) {
            val ctrl = map(StrokePoint(seg[0], seg[1], 1f))
            val end = map(StrokePoint(seg[2], seg[3], 1f))
            // تحويل منحنى تربيعي إلى تكعيبي: c1 = cur + 2/3*(ctrl-cur)، c2 = end + 2/3*(ctrl-end)
            val c1x = curX + 2f / 3f * (ctrl.first - curX)
            val c1y = curY + 2f / 3f * (ctrl.second - curY)
            val c2x = end.first + 2f / 3f * (ctrl.first - end.first)
            val c2y = end.second + 2f / 3f * (ctrl.second - end.second)
            sb.append(fmt(c1x)).append(' ').append(fmt(c1y)).append(' ')
                .append(fmt(c2x)).append(' ').append(fmt(c2y)).append(' ')
                .append(fmt(end.first)).append(' ').append(fmt(end.second)).append(" c\n")
            curX = end.first
            curY = end.second
        }
    }

    private fun circlePath(sb: StringBuilder, cx: Float, cy: Float, r: Float) {
        val k = 0.5522848f * r
        sb.append(fmt(cx + r)).append(' ').append(fmt(cy)).append(" m\n")
        sb.append(fmt(cx + r)).append(' ').append(fmt(cy + k)).append(' ')
            .append(fmt(cx + k)).append(' ').append(fmt(cy + r)).append(' ')
            .append(fmt(cx)).append(' ').append(fmt(cy + r)).append(" c\n")
        sb.append(fmt(cx - k)).append(' ').append(fmt(cy + r)).append(' ')
            .append(fmt(cx - r)).append(' ').append(fmt(cy + k)).append(' ')
            .append(fmt(cx - r)).append(' ').append(fmt(cy)).append(" c\n")
        sb.append(fmt(cx - r)).append(' ').append(fmt(cy - k)).append(' ')
            .append(fmt(cx - k)).append(' ').append(fmt(cy - r)).append(' ')
            .append(fmt(cx)).append(' ').append(fmt(cy - r)).append(" c\n")
        sb.append(fmt(cx + k)).append(' ').append(fmt(cy - r)).append(' ')
            .append(fmt(cx + r)).append(' ').append(fmt(cy - k)).append(' ')
            .append(fmt(cx + r)).append(' ').append(fmt(cy)).append(" c\n")
    }

    private fun resample(points: List<StrokePoint>, spacing: Float): List<StrokePoint> {
        val out = ArrayList<StrokePoint>()
        out.add(points[0])
        var carry = 0f
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val d = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            if (d <= 1e-4f) continue
            var t = spacing - carry
            while (t <= d) {
                val k = t / d
                out.add(StrokePoint(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, b.pressure))
                t += spacing
            }
            carry = d - (t - spacing)
        }
        return out
    }

    private fun unionBounds(strokes: List<Stroke>, texts: List<TextItem>): FloatArray? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        fun include(b: FloatArray) {
            if (b[0] < minX) minX = b[0]
            if (b[1] < minY) minY = b[1]
            if (b[2] > maxX) maxX = b[2]
            if (b[3] > maxY) maxY = b[3]
        }
        for (s in strokes) s.bounds()?.let { include(it) }
        for (t in texts) include(t.bounds())
        if (minX > maxX) return null
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    private fun rgb(color: Int): FloatArray = floatArrayOf(
        ((color shr 16) and 0xFF) / 255f,
        ((color shr 8) and 0xFF) / 255f,
        (color and 0xFF) / 255f
    )

    private fun paperRgb(sketch: Sketch): FloatArray {
        if (sketch.paper == PaperStyle.TRANSPARENT) return floatArrayOf(1f, 1f, 1f)
        return rgb(sketch.paper.color(sketch.paperColor))
    }

    private fun rgbOp(r: Float, g: Float, b: Float): String = "${fmt4(r)} ${fmt4(g)} ${fmt4(b)}"

    private fun escapePdfText(text: String): String {
        val sb = StringBuilder(text.length + 8)
        for (ch in text) {
            val code = if (ch.code in 32..255) ch.code else 63 // '?'
            when (code) {
                '('.code -> sb.append("\\(")
                ')'.code -> sb.append("\\)")
                '\\'.code -> sb.append("\\\\")
                else -> sb.append(code.toChar())
            }
        }
        return sb.toString()
    }

    private fun fmt(v: Float): String {
        val s = String.format(Locale.US, "%.2f", v)
        return s.trimEnd('0').trimEnd('.')
    }

    private fun fmt4(v: Float): String {
        val s = String.format(Locale.US, "%.4f", v)
        return s.trimEnd('0').trimEnd('.')
    }
}
