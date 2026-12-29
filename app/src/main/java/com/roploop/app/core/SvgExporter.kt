package com.roploop.app.core

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import java.util.Locale

/** خيارات تصدير SVG المتقدمة. القيم الافتراضية تحافظ على مخرجات الإصدار 3 تماماً. */
data class SvgOptions(
    val scale: Float = 1f,
    val transparent: Boolean = false,
    val includeTexts: Boolean = true,
    val includeImages: Boolean = true
)

/**
 * تصدير متجهي SVG — كان ميزة مدفوعة في Concepts، هنا مجانية.
 * الخطوط تخرج كمسارات منحنى رباعي (Q) بنفس تنعيم العرض، مع تقريب متجهي
 * للفرش (تنقيط، ضبابية، تظليل...) ونصوص وصور مضمّنة.
 */
object SvgExporter {

    private const val MARGIN = 48f

    fun export(sketch: Sketch, scale: Float = 1f): String = export(sketch, SvgOptions(scale = scale))

    fun export(sketch: Sketch, options: SvgOptions): String {
        val strokes = sketch.visibleStrokes().filter { !it.isEmpty }
        val texts = if (options.includeTexts) sketch.visibleTexts() else emptyList()
        val images = if (options.includeImages) sketch.visibleImages() else emptyList()
        val bgColor = paperFill(sketch)

        // حدود إطار العمل إن وُجد، وإلا حدود المحتوى
        val bounds = sketch.artboard?.let { floatArrayOf(0f, 0f, it.width, it.height) }
            ?: unionBounds(strokes, texts, images)

        val sb = StringBuilder()
        if (bounds == null) {
            sb.append(header(100f, options.scale))
            if (!options.transparent) {
                sb.append("<rect width=\"100%\" height=\"100%\" fill=\"").append(bgColor).append("\"/>\n")
            }
            sb.append("</svg>\n")
            return sb.toString()
        }

        val hasArtboard = sketch.artboard != null
        val margin = if (hasArtboard) 0f else MARGIN
        val minX = bounds[0] - margin
        val minY = bounds[1] - margin
        val maxX = bounds[2] + margin
        val maxY = bounds[3] + margin
        val w = maxX - minX
        val h = maxY - minY
        sb.append(header2(w, h, options.scale))
        if (!options.transparent) {
            sb.append("<rect width=\"100%\" height=\"100%\" fill=\"").append(bgColor).append("\"/>\n")
        }
        val ox = -minX
        val oy = -minY

        // تعريف مرشحات الضبابية للفرش الناعمة
        val defs = StringBuilder()
        val blurKinds = HashSet<Float>()
        for (s in strokes) {
            val k = s.brush.kind
            if (k == BrushKind.AIRBRUSH || k == BrushKind.WATERCOLOR || k == BrushKind.SPRAY) {
                blurKinds.add(blurSigma(s))
            }
        }
        if (blurKinds.isNotEmpty()) {
            defs.append("<defs>\n")
            for (sig in blurKinds) {
                defs.append("<filter id=\"b").append(fmt(sig)).append("\" x=\"-50%\" y=\"-50%\" width=\"200%\" height=\"200%\">")
                defs.append("<feGaussianBlur stdDeviation=\"").append(fmt(sig)).append("\"/></filter>\n")
            }
            defs.append("</defs>\n")
        }

        val body = StringBuilder()
        for (img in images) {
            body.append("<image x=\"").append(fmt(img.x + ox)).append("\" y=\"").append(fmt(img.y + oy))
            body.append("\" width=\"").append(fmt(img.width)).append("\" height=\"").append(fmt(img.height))
            body.append("\" href=\"data:").append(esc(img.mime)).append(";base64,").append(img.data).append('"')
            if (img.opacity < 1f) body.append(" opacity=\"").append(fmt(img.opacity)).append('"')
            body.append("/>\n")
        }
        for (s in strokes) {
            appendStroke(body, s, ox, oy)
        }
        for (t in texts) {
            appendText(body, t, ox, oy)
        }
        // لا نضيف defs إلا عند الحاجة كي تبقى مخرجات الفرش الأساسية مطابقة تماماً
        if (defs.isNotEmpty()) sb.append(defs)
        sb.append(body)
        sb.append("</svg>\n")
        return sb.toString()
    }

    private fun appendStroke(sb: StringBuilder, s: Stroke, ox: Float, oy: Float) {
        val brush = s.brush
        val opacity = s.effectiveOpacity
        val color = String.format(Locale.US, "#%06X", s.color and 0xFFFFFF)
        val width = s.uniformWidth()

        // فرش النقاط: دوائر متباعدة على طول المسار
        if (brush.kind == BrushKind.DOTTED && s.points.size > 1) {
            val spacing = max(width * 1.6f, 2f)
            for (p in resample(s.points, spacing)) {
                sb.append("<circle cx=\"").append(fmt(p.x + ox)).append("\" cy=\"").append(fmt(p.y + oy))
                sb.append("\" r=\"").append(fmt(max(1f, width / 2f))).append("\" fill=\"").append(color).append('"')
                if (opacity < 1f) sb.append(" opacity=\"").append(fmt(opacity)).append('"')
                sb.append("/>\n")
            }
            return
        }

        // فرش التعبئة: مسار مغلق بلون التعبئة
        if (brush.kind == BrushKind.FILL && s.points.size > 2) {
            sb.append("<path d=\"M").append(fmt(s.points[0].x + ox)).append(' ').append(fmt(s.points[0].y + oy))
            for (i in 1 until s.points.size) {
                sb.append(" L").append(fmt(s.points[i].x + ox)).append(' ').append(fmt(s.points[i].y + oy))
            }
            sb.append(" Z\" fill=\"").append(color).append("\" stroke=\"").append(color)
            sb.append("\" stroke-width=\"").append(fmt(max(1f, width * 0.25f))).append('"')
            if (opacity < 1f) sb.append(" opacity=\"").append(fmt(opacity)).append('"')
            sb.append("/>\n")
            return
        }

        val blur = when (brush.kind) {
            BrushKind.AIRBRUSH, BrushKind.WATERCOLOR, BrushKind.SPRAY -> blurSigma(s)
            else -> 0f
        }
        val filterAttr = if (blur > 0f) " filter=\"url(#b${fmt(blur)})\"" else ""
        val dashAttr = if (brush.kind == BrushKind.CROSSHATCH || brush.kind == BrushKind.HALFTONE) {
            " stroke-dasharray=\"${fmt(max(1f, width * 0.6f))} ${fmt(max(1f, width * 0.35f))}\""
        } else ""
        val afterWidth = "\" stroke-linecap=\"round\" stroke-linejoin=\"round\"$dashAttr$filterAttr"

        if (s.points.size == 1) {
            val p = s.points[0]
            sb.append("<circle cx=\"").append(fmt(p.x + ox))
            sb.append("\" cy=\"").append(fmt(p.y + oy))
            sb.append("\" r=\"").append(fmt(width / 2f))
            sb.append("\" fill=\"").append(color)
            sb.append("\" opacity=\"").append(fmt(opacity))
            sb.append('"').append(if (filterAttr.isNotEmpty()) filterAttr else "")
            sb.append("/>\n")
            return
        }

        if (s.hasPressureVariation()) {
            // خط بضغط متغير: قطعة لكل مقطع بسماكته الخاصة
            val ws = s.widths()
            for (i in 0 until s.points.size - 1) {
                val a = s.points[i]
                val b = s.points[i + 1]
                sb.append("<path d=\"M").append(fmt(a.x + ox)).append(' ').append(fmt(a.y + oy))
                sb.append(" L").append(fmt(b.x + ox)).append(' ').append(fmt(b.y + oy))
                sb.append("\" fill=\"none\" stroke=\"").append(color)
                sb.append("\" stroke-width=\"").append(fmt((ws[i] + ws[i + 1]) / 2f))
                sb.append("\" stroke-linecap=\"round\" stroke-linejoin=\"round\"$dashAttr$filterAttr")
                if (opacity < 1.0f) {
                    sb.append(" opacity=\"").append(fmt(opacity)).append('"')
                }
                sb.append("/>\n")
            }
            return
        }
        sb.append("<path d=\"")
        val first = s.points[0]
        sb.append("M").append(fmt(first.x + ox)).append(' ').append(fmt(first.y + oy))
        for (seg in StrokePathBuilder.segments(s.points)) {
            sb.append(" Q").append(fmt(seg[0] + ox)).append(' ').append(fmt(seg[1] + oy))
            sb.append(' ').append(fmt(seg[2] + ox)).append(' ').append(fmt(seg[3] + oy))
        }
        sb.append("\" fill=\"none\" stroke=\"").append(color)
        sb.append("\" stroke-width=\"").append(fmt(width))
        sb.append(afterWidth)
        if (opacity < 1.0f) {
            sb.append(" opacity=\"").append(fmt(opacity)).append('"')
        }
        sb.append("/>\n")
    }

    private fun appendText(sb: StringBuilder, t: TextItem, ox: Float, oy: Float) {
        val color = String.format(Locale.US, "#%06X", t.color and 0xFFFFFF)
        val weight = if (t.bold) " font-weight=\"bold\"" else ""
        val style = if (t.italic) " font-style=\"italic\"" else ""
        val opacity = if (t.opacity < 1f) " opacity=\"" + fmt(t.opacity) + "\"" else ""
        val rotate = if (t.rotation != 0f) {
            " transform=\"rotate(" + fmt(t.rotation) + " " + fmt(t.x + ox) + " " + fmt(t.y + oy) + ")\""
        } else ""
        sb.append("<text x=\"").append(fmt(t.x + ox)).append("\" y=\"").append(fmt(t.y + oy))
        sb.append("\" font-family=\"sans-serif\" font-size=\"").append(fmt(t.size))
        sb.append("\" fill=\"").append(color).append('"').append(weight).append(style).append(opacity).append(rotate)
        sb.append(" xml:space=\"preserve\">").append(esc(t.text)).append("</text>\n")
    }

    private fun blurSigma(s: Stroke): Float =
        (s.uniformWidth() * 0.35f).coerceIn(0.5f, 12f)

    /** إعادة أخذ عينات متساوية المسافة على طول polyline. */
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

    private fun paperFill(sketch: Sketch): String {
        val c = when (sketch.paper) {
            PaperStyle.WHITE -> 0xFFFFFFFF.toInt()
            PaperStyle.TRANSPARENT -> 0xFFFFFFFF.toInt()
            else -> sketch.paper.color(sketch.paperColor)
        }
        return String.format(Locale.US, "#%06X", c and 0xFFFFFF)
    }

    private fun header(size: Float, scale: Float): String =
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + fmt(size * scale) +
            "\" height=\"" + fmt(size * scale) +
            "\" viewBox=\"0 0 " + fmt(size) + " " + fmt(size) + "\">\n"

    private fun header2(w: Float, h: Float, scale: Float): String =
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + fmt(w * scale) +
            "\" height=\"" + fmt(h * scale) +
            "\" viewBox=\"0 0 " + fmt(w) + " " + fmt(h) + "\">\n"

    private fun unionBounds(
        strokes: List<Stroke>,
        texts: List<TextItem>,
        images: List<ImageItem>
    ): FloatArray? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        fun include(it: FloatArray) {
            minX = min(minX, it[0])
            minY = min(minY, it[1])
            maxX = max(maxX, it[2])
            maxY = max(maxY, it[3])
        }
        for (s in strokes) s.bounds()?.let { include(it) }
        for (t in texts) include(t.bounds())
        for (i in images) include(i.bounds())
        if (minX > maxX) return null
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    private fun esc(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** دقة كافية بمنزلتين عشريتين، مع حذف الأصفار الزائدة. */
    private fun fmt(v: Float): String {
        val s = String.format(Locale.US, "%.2f", v)
        return s.trimEnd('0').trimEnd('.')
    }
}
