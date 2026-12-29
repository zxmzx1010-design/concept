package com.roploop.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import com.roploop.app.core.BackgroundStyle
import com.roploop.app.core.Base64Codec
import com.roploop.app.core.BrushKind
import com.roploop.app.core.BrushLibrary
import com.roploop.app.core.ImageItem
import com.roploop.app.core.Layer
import com.roploop.app.core.PaperStyle
import com.roploop.app.core.Sketch
import com.roploop.app.core.Stroke
import com.roploop.app.core.StrokePathBuilder
import com.roploop.app.core.StrokePoint
import com.roploop.app.core.StrokeTool
import com.roploop.app.core.TextItem
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * محرك رسم الفرش والعناصر على Canvas — مشترك بين اللوحة الحية والمعاينات
 * والمصغرات وكل مسارات التصدير. كل رسم الفرش إجرائي بالكامل (بلا أصول خارجية)
 * ومستقل عن تسريع العتاد (لا يستخدم MaskFilter) ليعمل بالشكل نفسه على كل الأجهزة.
 */
object StrokePainter {

    const val EXPORT_MARGIN = 48f

    private val tfNormal: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    private val tfBold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val tfItalic: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
    private val tfBoldItalic: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)

    private class Paints {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isDither = true
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            isDither = true
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val path = Path()
        val rect = RectF()
    }

    private val paintLocal = ThreadLocal<Paints>()

    private fun paints(): Paints {
        var p = paintLocal.get()
        if (p == null) {
            p = Paints()
            paintLocal.set(p)
        }
        return p
    }

    // ---------------- ذاكرة الصور ----------------

    private val imageCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(1024)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun clearImageCache() {
        imageCache.evictAll()
    }

    private fun imageKey(item: ImageItem): String =
        item.id + "|" + item.data.length + "|" + item.data.take(40)

    fun decodeImage(item: ImageItem): Bitmap? {
        val key = imageKey(item)
        imageCache.get(key)?.let { return it }
        return try {
            val bytes = try {
                Base64Codec.decode(item.data)
            } catch (e: Exception) {
                android.util.Base64.decode(item.data, android.util.Base64.DEFAULT)
            }
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            imageCache.put(key, bmp)
            bmp
        } catch (t: Throwable) {
            null
        }
    }

    // ---------------- أدوات مساعدة ----------------

    private fun acolor(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0xFFFFFF)
    }

    private class Rng(var state: Int) {
        fun next(): Float {
            state = state * 1664525 + 1013904223
            return ((state ushr 8) and 0xFFFFFF) / 16777216f
        }
        fun signed(): Float = next() * 2f - 1f
        fun range(a: Float, b: Float): Float = a + (b - a) * next()
    }

    private fun seedOf(pts: List<StrokePoint>, color: Int, variant: Int = 0): Int {
        var seed = 0x9E3779B9.toInt()
        seed = seed * 31 + pts.size
        val n = min(pts.size, 6)
        for (i in 0 until n) {
            seed = seed * 31 + pts[i].x.toBits()
            seed = seed * 31 + pts[i].y.toBits()
        }
        seed = seed * 31 + color
        seed = seed * 31 + variant
        return if (seed == 0) 1 else seed
    }

    private class Sample(val x: Float, val y: Float, val angle: Float, val pressure: Float)

    private fun sampleAlong(points: List<StrokePoint>, step: Float, maxSamples: Int): List<Sample> {
        val out = ArrayList<Sample>()
        val first = points[0]
        if (points.size == 1) {
            out.add(Sample(first.x, first.y, 0f, first.pressure))
            return out
        }
        val stepS = step.coerceAtLeast(0.25f)
        var acc = 0f
        var firstDir = true
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (d < 1e-6f) continue
            val ang = atan2(dy.toDouble(), dx.toDouble()).toFloat()
            if (firstDir) {
                out.add(Sample(a.x, a.y, ang, a.pressure))
                firstDir = false
            }
            var local = stepS - acc
            while (local <= d) {
                if (out.size >= maxSamples) return out
                val k = local / d
                out.add(Sample(a.x + dx * k, a.y + dy * k, ang, a.pressure + (b.pressure - a.pressure) * k))
                local += stepS
            }
            acc = d - (local - stepS)
        }
        if (out.isEmpty()) out.add(Sample(first.x, first.y, 0f, first.pressure))
        return out
    }

    // ---------------- عناصر المستند ----------------

    fun renderImage(canvas: Canvas, item: ImageItem) {
        val bmp = decodeImage(item)
        val p = paints()
        p.rect.set(item.x, item.y, item.x + item.width, item.y + item.height)
        if (bmp != null) {
            p.image.alpha = (item.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawBitmap(bmp, null, p.rect, p.image)
        } else {
            p.fill.color = 0x22888888
            canvas.drawRect(p.rect, p.fill)
            p.line.color = 0x66888888
            p.line.strokeWidth = max(1f, min(item.width, item.height) * 0.01f)
            canvas.drawRect(p.rect, p.line)
        }
    }

    fun renderText(canvas: Canvas, t: TextItem) {
        if (t.text.isEmpty()) return
        val p = paints()
        val tp = p.text
        tp.typeface = when {
            t.bold && t.italic -> tfBoldItalic
            t.bold -> tfBold
            t.italic -> tfItalic
            else -> tfNormal
        }
        tp.textSize = t.size
        tp.color = acolor(t.color, t.opacity)
        tp.textAlign = Paint.Align.LEFT
        canvas.save()
        canvas.translate(t.x, t.y)
        if (t.rotation != 0f) canvas.rotate(t.rotation)
        val lines = t.text.split('\n')
        val lineHeight = t.size * 1.25f
        for ((i, line) in lines.withIndex()) {
            if (line.isNotEmpty()) canvas.drawText(line, 0f, i * lineHeight, tp)
        }
        canvas.restore()
    }

    fun renderLayerContent(canvas: Canvas, layer: Layer) {
        for (img in layer.images) renderImage(canvas, img)
        for (s in layer.strokes) renderStroke(canvas, s)
        for (t in layer.texts) renderText(canvas, t)
    }

    /** يرسم محتوى الطبقات المرئية فقط (الصور ثم الخطوط ثم النصوص داخل كل طبقة). */
    fun renderSketchContent(canvas: Canvas, sketch: Sketch) {
        for (i in 0 until sketch.layerCount) {
            val l = sketch.layer(i)
            if (l.visible) renderLayerContent(canvas, l)
        }
    }

    // ---------------- الفرش ----------------

    fun renderStroke(canvas: Canvas, s: Stroke) {
        if (s.isEmpty || s.tool == StrokeTool.ERASER) return
        val pts = s.points
        if (pts.isEmpty()) return
        val baseW = s.uniformWidth().coerceAtLeast(0.3f)
        val alpha = s.effectiveOpacity
        if (alpha <= 0.001f) return
        val color = s.color
        if (s.tool == StrokeTool.HIGHLIGHTER) {
            drawMarker(canvas, pts, baseW, color, alpha)
            return
        }
        val brush = s.brush
        when (brush.kind) {
            BrushKind.PEN -> drawPen(canvas, s, baseW, color, alpha)
            BrushKind.CALLIGRAPHY -> drawCalligraphy(canvas, s, baseW, color, alpha)
            BrushKind.PENCIL -> drawDry(canvas, s, baseW, color, alpha, 2, 0.38f, 0.20f, 2)
            BrushKind.MARKER -> drawMarker(canvas, pts, baseW, color, alpha)
            BrushKind.AIRBRUSH -> drawAirbrush(canvas, pts, baseW, color, alpha)
            BrushKind.WATERCOLOR -> drawWatercolor(canvas, s, baseW, color, alpha)
            BrushKind.SPRAY -> drawSpray(canvas, s, baseW, color, alpha)
            BrushKind.SPATTER -> drawSpatter(canvas, s, baseW, color, alpha)
            BrushKind.CHARCOAL -> drawDry(canvas, s, baseW, color, alpha, 2, 0.30f, 0.24f, 3)
            BrushKind.PASTEL -> drawDry(canvas, s, baseW, color, alpha, 2, 0.32f, 0.22f, 3)
            BrushKind.GRAIN -> drawDry(canvas, s, baseW, color, alpha, 1, 0.28f, 0.32f, 3)
            BrushKind.DOTTED -> drawDotted(canvas, pts, baseW, color, alpha)
            BrushKind.WIRE -> drawPathStroke(canvas, pts, max(baseW, 0.5f), color, alpha.coerceAtLeast(0.85f))
            BrushKind.FILL -> drawFill(canvas, pts, baseW, color, alpha)
            BrushKind.CROSSHATCH -> drawCrosshatch(canvas, s, baseW, color, alpha)
            BrushKind.HALFTONE -> drawHalftone(canvas, s, baseW, color, alpha)
            BrushKind.PATTERN -> drawPattern(canvas, s, baseW, color, alpha)
            BrushKind.WALL -> drawWall(canvas, s, baseW, color, alpha)
        }
    }

    private fun buildSmoothPath(p: Paints, pts: List<StrokePoint>): Path {
        val path = p.path
        path.reset()
        StrokePathBuilder.applyTo(pts, path)
        return path
    }

    private fun drawPathStroke(
        canvas: Canvas,
        pts: List<StrokePoint>,
        width: Float,
        color: Int,
        alpha: Float
    ) {
        if (pts.isEmpty() || alpha <= 0.001f) return
        val p = paints()
        if (pts.size == 1) {
            p.fill.color = acolor(color, alpha)
            canvas.drawCircle(pts[0].x, pts[0].y, width * 0.5f, p.fill)
            return
        }
        val path = buildSmoothPath(p, pts)
        val sp = p.stroke
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        sp.pathEffect = null
        sp.strokeWidth = width.coerceAtLeast(0.3f)
        sp.color = acolor(color, alpha)
        canvas.drawPath(path, sp)
    }

    private fun drawVariable(
        canvas: Canvas,
        pts: List<StrokePoint>,
        widths: FloatArray,
        color: Int,
        alpha: Float
    ) {
        if (pts.isEmpty() || alpha <= 0.001f) return
        val p = paints()
        if (pts.size == 1) {
            p.fill.color = acolor(color, alpha)
            canvas.drawCircle(pts[0].x, pts[0].y, widths[0].coerceAtLeast(0.3f) * 0.5f, p.fill)
            return
        }
        val sp = p.stroke
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        sp.pathEffect = null
        sp.color = acolor(color, alpha)
        val layered = alpha < 0.98f
        val layer = if (layered) canvas.saveLayer(null, null) else -1
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            sp.strokeWidth = ((widths[i] + widths[i + 1]) * 0.5f).coerceAtLeast(0.3f)
            canvas.drawLine(a.x, a.y, b.x, b.y, sp)
        }
        if (layered) canvas.restoreToCount(layer)
    }

    private fun drawPen(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        if (s.hasPressureVariation()) {
            drawVariable(canvas, s.points, s.widths().toFloatArray(), color, alpha)
        } else {
            drawPathStroke(canvas, s.points, baseW, color, alpha)
        }
    }

    private fun drawCalligraphy(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        if (pts.size == 1) {
            drawPathStroke(canvas, pts, baseW, color, alpha)
            return
        }
        val n = pts.size
        val ws = FloatArray(n)
        val pressureW = s.widths()
        val nib = Math.toRadians(-35.0)
        for (i in 0 until n) {
            val prev = pts[if (i > 0) i - 1 else 0]
            val next = pts[if (i < n - 1) i + 1 else n - 1]
            val ang = atan2((next.y - prev.y).toDouble(), (next.x - prev.x).toDouble())
            val factor = 0.32f + 0.68f * abs(sin(ang - nib)).toFloat()
            ws[i] = pressureW[i] * factor
        }
        drawVariable(canvas, pts, ws, color, alpha)
    }

    private fun drawMarker(canvas: Canvas, pts: List<StrokePoint>, baseW: Float, color: Int, alpha: Float) {
        drawPathStroke(canvas, pts, baseW, color, alpha)
    }

    private fun drawAirbrush(canvas: Canvas, pts: List<StrokePoint>, baseW: Float, color: Int, alpha: Float) {
        val passes = arrayOf(
            floatArrayOf(1.30f, 0.22f),
            floatArrayOf(0.98f, 0.30f),
            floatArrayOf(0.66f, 0.34f),
            floatArrayOf(0.36f, 0.30f)
        )
        for (pass in passes) drawPathStroke(canvas, pts, baseW * pass[0], color, alpha * pass[1])
    }

    private fun drawWatercolor(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        drawPathStroke(canvas, pts, baseW * 1.18f, color, alpha * 0.30f)
        drawPathStroke(canvas, pts, baseW * 0.90f, color, alpha * 0.38f)
        drawPathStroke(canvas, pts, baseW * 0.62f, color, alpha * 0.40f)
        val p = paints()
        val rng = Rng(seedOf(pts, color, s.brush.variant + 7))
        val samples = sampleAlong(pts, max(baseW * 1.1f, 2.5f), 160)
        val fb = p.fill
        for (sm in samples) {
            fb.color = acolor(color, alpha * 0.22f)
            val r = baseW * rng.range(0.18f, 0.42f)
            canvas.drawCircle(
                sm.x + rng.signed() * baseW * 0.35f,
                sm.y + rng.signed() * baseW * 0.35f,
                r,
                fb
            )
        }
    }

    private fun drawDry(
        canvas: Canvas,
        s: Stroke,
        baseW: Float,
        color: Int,
        alpha: Float,
        softPasses: Int,
        stepFactor: Float,
        radiusFactor: Float,
        perSample: Int
    ) {
        val pts = s.points
        for (i in 0 until softPasses) {
            val wf = 1f - i * 0.24f
            val af = if (softPasses == 1) 0.50f else (0.30f + 0.12f * i)
            drawPathStroke(canvas, pts, baseW * wf, color, alpha * af)
        }
        val p = paints()
        val rng = Rng(seedOf(pts, color, s.brush.variant + 3))
        val samples = sampleAlong(pts, max(stepFactor * baseW, 0.9f), 520)
        val fb = p.fill
        for (sm in samples) {
            val nx = -sin(sm.angle)
            val ny = cos(sm.angle)
            repeat(perSample) {
                val off = rng.signed() * baseW * 0.48f
                val jx = rng.signed() * baseW * 0.12f
                val jy = rng.signed() * baseW * 0.12f
                val r = (baseW * rng.range(radiusFactor * 0.5f, radiusFactor)).coerceAtLeast(0.25f)
                fb.color = acolor(color, alpha * rng.range(0.25f, 0.7f))
                canvas.drawCircle(sm.x + nx * off + jx, sm.y + ny * off + jy, r, fb)
            }
        }
    }

    private fun drawSpray(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        drawPathStroke(canvas, pts, baseW * 0.95f, color, alpha * 0.22f)
        val p = paints()
        val rng = Rng(seedOf(pts, color, 11 + s.brush.variant))
        val samples = sampleAlong(pts, max(baseW * 0.22f, 1.2f), 480)
        val fb = p.fill
        for (sm in samples) {
            repeat(2) {
                val ang = rng.next() * 6.2831855f
                val rad = baseW * 0.78f * sqrt(rng.next())
                fb.color = acolor(color, alpha * rng.range(0.25f, 0.75f))
                canvas.drawCircle(
                    sm.x + cos(ang) * rad,
                    sm.y + sin(ang) * rad,
                    (baseW * rng.range(0.035f, 0.10f)).coerceAtLeast(0.25f),
                    fb
                )
            }
        }
    }

    private fun drawSpatter(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        drawPathStroke(canvas, pts, baseW * 0.55f, color, alpha * 0.30f)
        val p = paints()
        val rng = Rng(seedOf(pts, color, 29 + s.brush.variant))
        val samples = sampleAlong(pts, max(baseW * 0.8f, 2.2f), 420)
        val fb = p.fill
        for (sm in samples) {
            repeat(2) {
                val ang = rng.next() * 6.2831855f
                val rad = baseW * 0.95f * sqrt(rng.next())
                fb.color = acolor(color, alpha * rng.range(0.45f, 0.9f))
                canvas.drawCircle(
                    sm.x + cos(ang) * rad,
                    sm.y + sin(ang) * rad,
                    (baseW * rng.range(0.06f, 0.26f)).coerceAtLeast(0.3f),
                    fb
                )
            }
        }
    }

    private fun drawDotted(canvas: Canvas, pts: List<StrokePoint>, baseW: Float, color: Int, alpha: Float) {
        val spacing = max(baseW * 1.6f, 2f)
        val samples = sampleAlong(pts, spacing, 3500)
        val p = paints()
        p.fill.color = acolor(color, alpha)
        val r = baseW * 0.5f
        for (sm in samples) canvas.drawCircle(sm.x, sm.y, r, p.fill)
    }

    private fun drawFill(canvas: Canvas, pts: List<StrokePoint>, baseW: Float, color: Int, alpha: Float) {
        if (pts.size < 3) {
            drawPathStroke(canvas, pts, baseW, color, alpha)
            return
        }
        val p = paints()
        val path = p.path
        path.reset()
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
        path.close()
        p.fill.color = acolor(color, alpha * 0.9f)
        canvas.drawPath(path, p.fill)
        val sp = p.stroke
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        sp.pathEffect = null
        sp.strokeWidth = max(baseW * 0.25f, 0.5f)
        sp.color = acolor(color, alpha)
        canvas.drawPath(path, sp)
    }

    private fun drawCrosshatch(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        drawPathStroke(canvas, pts, baseW * 0.9f, color, alpha * 0.20f)
        val p = paints()
        val sp = p.stroke
        val samples = sampleAlong(pts, max(baseW * 0.42f, 1.6f), 420)
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        sp.pathEffect = null
        sp.strokeWidth = max(baseW * 0.085f, 0.35f)
        val len = max(baseW * 0.62f, 0.8f)
        val rng = Rng(seedOf(pts, color, 5))
        for ((i, sm) in samples.withIndex()) {
            val ang = sm.angle + (if (i % 2 == 0) 0.7853982f else -0.7853982f) + rng.signed() * 0.08f
            val c = cos(ang) * len
            val sn = sin(ang) * len
            sp.color = acolor(color, alpha * rng.range(0.5f, 0.9f))
            canvas.drawLine(sm.x - c, sm.y - sn, sm.x + c, sm.y + sn, sp)
        }
        if (pts.size == 1) {
            val sm = samples[0]
            sp.color = acolor(color, alpha * 0.8f)
            for (ang in floatArrayOf(0.7853982f, -0.7853982f)) {
                val c = cos(ang) * len
                val sn = sin(ang) * len
                canvas.drawLine(sm.x - c, sm.y - sn, sm.x + c, sm.y + sn, sp)
            }
        }
    }

    private fun drawHalftone(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        val name = s.brush.name.lowercase()
        val dots = name.contains("dot")
        val cross = name.contains("cross")
        drawPathStroke(canvas, pts, baseW * 0.85f, color, alpha * 0.18f)
        val p = paints()
        val samples = sampleAlong(pts, max(baseW * 0.30f, 1.5f), 460)
        val fb = p.fill
        val sp = p.stroke
        sp.strokeCap = Paint.Cap.ROUND
        sp.pathEffect = null
        sp.strokeWidth = max(baseW * 0.075f, 0.32f)
        val rows = floatArrayOf(-0.34f, 0f, 0.34f)
        val tick = baseW * 0.24f
        for ((i, sm) in samples.withIndex()) {
            val nx = -sin(sm.angle)
            val ny = cos(sm.angle)
            val ratio = 0.55f + 0.45f * (((i * 5 + 2) % 7) / 6f)
            for ((ri, rf) in rows.withIndex()) {
                val off = baseW * rf
                val x = sm.x + nx * off
                val y = sm.y + ny * off
                if (dots) {
                    fb.color = acolor(color, alpha * 0.85f)
                    canvas.drawCircle(x, y, (baseW * 0.14f * ratio).coerceAtLeast(0.2f), fb)
                } else {
                    sp.color = acolor(color, alpha * 0.8f)
                    val dir = sm.angle + (if (ri % 2 == 0) 0.7853982f else -0.7853982f)
                    val dx = cos(dir) * tick * ratio
                    val dy = sin(dir) * tick * ratio
                    canvas.drawLine(x - dx, y - dy, x + dx, y + dy, sp)
                    if (cross) {
                        val dir2 = dir + 1.5707964f
                        val ex = cos(dir2) * tick * ratio
                        val ey = sin(dir2) * tick * ratio
                        canvas.drawLine(x - ex, y - ey, x + ex, y + ey, sp)
                    }
                }
            }
        }
    }

    private fun drawPattern(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        val variant = s.brush.variant
        val isTiling = variant >= 100
        drawPathStroke(canvas, pts, baseW * 0.92f, color, alpha * 0.16f)
        val p = paints()
        val samples = sampleAlong(pts, max(baseW * 0.55f, 2.2f), 240)
        val sp = p.stroke
        val fb = p.fill
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        sp.pathEffect = null
        sp.strokeWidth = max(baseW * 0.09f, 0.4f)
        val size = baseW * 0.24f
        for ((i, sm) in samples.withIndex()) {
            val v = if (isTiling) (variant - 100 + i / 2).mod(6) else (variant + i).mod(8)
            val col = acolor(color, alpha * 0.85f)
            sp.color = col
            fb.color = col
            canvas.save()
            canvas.translate(sm.x, sm.y)
            canvas.rotate(Math.toDegrees(sm.angle.toDouble()).toFloat())
            when (v) {
                0 -> { // مربع
                    canvas.drawLine(-size, -size, size, -size, sp)
                    canvas.drawLine(size, -size, size, size, sp)
                    canvas.drawLine(size, size, -size, size, sp)
                    canvas.drawLine(-size, size, -size, -size, sp)
                }
                1 -> canvas.drawCircle(0f, 0f, size * 0.75f, fb)
                2 -> { // زائد
                    canvas.drawLine(-size, 0f, size, 0f, sp)
                    canvas.drawLine(0f, -size, 0f, size, sp)
                }
                3 -> { // مثلث
                    canvas.drawLine(-size, size * 0.8f, 0f, -size, sp)
                    canvas.drawLine(0f, -size, size, size * 0.8f, sp)
                    canvas.drawLine(size, size * 0.8f, -size, size * 0.8f, sp)
                }
                4 -> { // معين
                    canvas.drawLine(0f, -size, size, 0f, sp)
                    canvas.drawLine(size, 0f, 0f, size, sp)
                    canvas.drawLine(0f, size, -size, 0f, sp)
                    canvas.drawLine(-size, 0f, 0f, -size, sp)
                }
                5 -> { // خطان متوازيان
                    canvas.drawLine(-size, -size * 0.5f, size, -size * 0.5f, sp)
                    canvas.drawLine(-size, size * 0.5f, size, size * 0.5f, sp)
                }
                6 -> { // متعرج
                    canvas.drawLine(-size, size * 0.5f, -size * 0.4f, -size * 0.5f, sp)
                    canvas.drawLine(-size * 0.4f, -size * 0.5f, size * 0.2f, size * 0.5f, sp)
                    canvas.drawLine(size * 0.2f, size * 0.5f, size, -size * 0.5f, sp)
                }
                else -> { // X
                    canvas.drawLine(-size, -size, size, size, sp)
                    canvas.drawLine(-size, size, size, -size, sp)
                }
            }
            canvas.restore()
        }
    }

    private fun drawWall(canvas: Canvas, s: Stroke, baseW: Float, color: Int, alpha: Float) {
        val pts = s.points
        val name = s.brush.name.lowercase()
        drawPathStroke(canvas, pts, baseW * 0.98f, color, alpha * 0.30f)
        val p = paints()
        val samples = sampleAlong(pts, max(baseW * 0.5f, 2f), 320)
        val sp = p.stroke
        val fb = p.fill
        sp.pathEffect = null
        sp.strokeJoin = Paint.Join.ROUND

        fun drawOffsetsLines(offsets: FloatArray, width: Float, a: Float) {
            sp.strokeCap = Paint.Cap.ROUND
            sp.strokeWidth = width
            sp.color = acolor(color, alpha * a)
            for (rf in offsets) {
                var px = 0f
                var py = 0f
                var has = false
                for (sm in samples) {
                    val nx = -sin(sm.angle)
                    val ny = cos(sm.angle)
                    val x = sm.x + nx * baseW * rf
                    val y = sm.y + ny * baseW * rf
                    if (has) canvas.drawLine(px, py, x, y, sp)
                    px = x
                    py = y
                    has = true
                }
            }
        }

        val brick = name.contains("board") || name.contains("panel") || name.contains("ledge") || name.contains("brick")
        when {
            name.contains("slat") -> {
                drawOffsetsLines(floatArrayOf(-0.33f, 0f, 0.33f), max(baseW * 0.075f, 0.4f), 0.55f)
            }
            name.contains("steel") -> {
                drawOffsetsLines(floatArrayOf(-0.30f, 0f, 0.30f), max(baseW * 0.045f, 0.3f), 0.5f)
                fb.color = acolor(color, alpha * 0.6f)
                for ((i, sm) in samples.withIndex()) {
                    if (i % 3 != 0) continue
                    val nx = -sin(sm.angle)
                    val ny = cos(sm.angle)
                    canvas.drawCircle(sm.x + nx * baseW * 0.42f, sm.y + ny * baseW * 0.42f, baseW * 0.055f + 0.2f, fb)
                }
            }
            brick -> {
                drawOffsetsLines(floatArrayOf(-0.5f, -0.17f, 0.17f, 0.5f), max(baseW * 0.05f, 0.35f), 0.5f)
                sp.strokeCap = Paint.Cap.BUTT
                sp.strokeWidth = max(baseW * 0.06f, 0.4f)
                sp.color = acolor(color, alpha * 0.5f)
                for ((i, sm) in samples.withIndex()) {
                    val nx = -sin(sm.angle)
                    val ny = cos(sm.angle)
                    val shift = if (i % 2 == 0) 0f else 0.1665f
                    for (row in -1..1) {
                        val off = baseW * (row * 0.333f + shift)
                        if (abs(off) > baseW * 0.52f) continue
                        val x = sm.x + nx * off
                        val y = sm.y + ny * off
                        val half = baseW * 0.165f
                        canvas.drawLine(x - nx * half, y - ny * half, x + nx * half, y + ny * half, sp)
                    }
                }
            }
            else -> {
                val soft = name.contains("plaster") || name.contains("concrete")
                val dark = name.contains("lava") || name.contains("natural") || name.contains("stone")
                val rng = Rng(seedOf(pts, color, 23))
                for (sm in samples) {
                    val nx = -sin(sm.angle)
                    val ny = cos(sm.angle)
                    val tx = cos(sm.angle)
                    val ty = sin(sm.angle)
                    repeat(2) {
                        val off = rng.signed() * baseW * 0.42f
                        val along = rng.signed() * baseW * 0.22f
                        val x = sm.x + nx * off + tx * along
                        val y = sm.y + ny * off + ty * along
                        val r = baseW * rng.range(0.08f, 0.26f)
                        fb.color = acolor(color, alpha * rng.range(0.12f, if (soft) 0.30f else 0.55f))
                        canvas.drawCircle(x, y, r, fb)
                        if (dark && r > baseW * 0.18f) {
                            sp.color = acolor(color, alpha * 0.35f)
                            sp.strokeWidth = max(baseW * 0.04f, 0.3f)
                            canvas.drawCircle(x, y, r, sp)
                        }
                    }
                }
            }
        }
    }

    // ---------------- الشبكات والخلفيات ----------------

    /** ألوان الشبكة المناسبة للورق الفاتح أو الداكن. */
    fun gridColors(dark: Boolean): Triple<Int, Int, Int> =
        if (dark) Triple(0x40FFFFFF, 0x38FFFFFF, 0x55FFFFFF)
        else Triple(0xFFD5DCE2.toInt(), 0xFFC2CCD4.toInt(), 0xFFD2D9DF.toInt())

    /**
     * يرسم الخلفية (الشبكة) داخل فضاء العالم. يجب أن يكون Canvas محوَّلاً
     * إلى إحداثيات العالم. [spacing] بالوحدات العالمية، و[unit] = عدد الوحدات
     * العالمية لكل بكسل شاشة (يضبط سماكة الخطوط والنقاط).
     */
    fun drawGrid(
        canvas: Canvas,
        background: BackgroundStyle,
        dark: Boolean,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        spacing: Float,
        unit: Float
    ) {
        if (background == BackgroundStyle.WHITE) return
        val p = paints()
        val (lineCol, accentCol, dotCol) = gridColors(dark)
        val step = spacing.coerceAtLeast(4f)
        val lw = (1.15f * unit).coerceAtLeast(0.15f)
        val line = p.line
        line.pathEffect = null
        line.strokeWidth = lw

        fun verticals(sx: Float, col: Int, maxLines: Int = 160) {
            line.color = col
            var x = floor(minX / sx) * sx
            var n = 0
            while (x <= maxX && n < maxLines) {
                canvas.drawLine(x, minY, x, maxY, line)
                x += sx
                n++
            }
        }

        fun horizontals(sy: Float, col: Int, maxLines: Int = 160) {
            line.color = col
            var y = floor(minY / sy) * sy
            var n = 0
            while (y <= maxY && n < maxLines) {
                canvas.drawLine(minX, y, maxX, y, line)
                y += sy
                n++
            }
        }

        fun diagonals(m: Float, stepC: Float, col: Int, maxLines: Int = 220) {
            line.color = col
            val cMin = minY - m * maxX
            val cMax = maxY - m * minX
            var c = floor(cMin / stepC) * stepC
            var n = 0
            while (c <= cMax && n < maxLines) {
                canvas.drawLine(minX, m * minX + c, maxX, m * maxX + c, line)
                c += stepC
                n++
            }
        }

        when (background) {
            BackgroundStyle.WHITE -> {}
            BackgroundStyle.DOTS -> {
                val fill = p.fill
                fill.color = dotCol
                val r = 1.7f * unit
                val nx0 = floor(minX / step).toInt()
                val nx1 = ceil(maxX / step).toInt()
                val ny0 = floor(minY / step).toInt()
                val ny1 = ceil(maxY / step).toInt()
                if ((nx1 - nx0 + 1).toLong() * (ny1 - ny0 + 1) <= 9000) {
                    for (ix in nx0..nx1) {
                        for (iy in ny0..ny1) {
                            canvas.drawCircle(ix * step, iy * step, r, fill)
                        }
                    }
                }
            }
            BackgroundStyle.GRID -> {
                verticals(step, lineCol)
                horizontals(step, lineCol)
            }
            BackgroundStyle.LINES -> horizontals(step, lineCol)
            BackgroundStyle.ISO_GRID -> {
                verticals(step * 0.8660254f, accentCol)
                diagonals(0.57735026f, step, lineCol)
                diagonals(-0.57735026f, step, lineCol)
            }
            BackgroundStyle.TRIANGLE_GRID -> {
                horizontals(step * 0.8660254f, accentCol)
                diagonals(1.7320508f, step * 1.7320508f, lineCol)
                diagonals(-1.7320508f, step * 1.7320508f, lineCol)
            }
            BackgroundStyle.HEX_GRID -> {
                val r = step * 0.95f
                val w = 1.7320508f * r
                val hStep = 1.5f * r
                val rows = (ceil(maxY / hStep) - floor(minY / hStep)).toInt() + 1
                val cols = (ceil(maxX / w) - floor(minX / w)).toInt() + 2
                if (rows in 1..40 && cols in 1..40) {
                    line.color = accentCol
                    val path = p.path
                    val r0 = floor(minY / hStep).toInt() - 1
                    val r1 = r0 + rows + 1
                    val c0 = floor(minX / w).toInt() - 1
                    val c1 = c0 + cols + 1
                    if ((r1 - r0 + 1) * (c1 - c0 + 1) <= 1600) {
                        for (row in r0..r1) {
                            val cy = row * hStep
                            val shift = if ((row and 1) != 0) w * 0.5f else 0f
                            for (col in c0..c1) {
                                val cx = col * w + shift
                                path.reset()
                                path.moveTo(cx, cy - r)
                                path.lineTo(cx + w * 0.5f, cy - r * 0.5f)
                                path.lineTo(cx + w * 0.5f, cy + r * 0.5f)
                                path.lineTo(cx, cy + r)
                                path.lineTo(cx - w * 0.5f, cy + r * 0.5f)
                                path.lineTo(cx - w * 0.5f, cy - r * 0.5f)
                                path.close()
                                canvas.drawPath(path, line)
                            }
                        }
                    }
                }
            }
            BackgroundStyle.PERSPECTIVE_1,
            BackgroundStyle.PERSPECTIVE_2,
            BackgroundStyle.PERSPECTIVE_3 -> {
                drawPerspective(canvas, background, lineCol, accentCol, minX, minY, maxX, maxY, step)
            }
        }
    }

    private fun drawPerspective(
        canvas: Canvas,
        style: BackgroundStyle,
        lineCol: Int,
        accentCol: Int,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        step: Float
    ) {
        val p = paints()
        val line = p.line
        val w = maxX - minX
        val h = maxY - minY
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val horizonY = cy - h * 0.06f
        line.strokeWidth = (line.strokeWidth * 1.05f).coerceAtLeast(0.15f)

        // خط الأفق
        line.color = accentCol
        canvas.drawLine(minX, horizonY, maxX, horizonY, line)

        line.color = lineCol
        if (style == BackgroundStyle.PERSPECTIVE_1) {
            val vpx = cx
            val targets = 18
            val baseY = maxY + h * 0.45f
            for (i in -targets / 2..targets / 2) {
                val tx = cx + i * step * 2.2f
                canvas.drawLine(vpx, horizonY, tx, baseY, line)
            }
            // خطوط أفقية مساعدة تتناقص نحو الأفق
            var k = 1f
            var n = 0
            while (n < 10) {
                val y = horizonY + (baseY - horizonY) * (k - 1f) / 4f
                if (y in minY..maxY) canvas.drawLine(minX, y, maxX, y, line)
                k *= 1.35f
                n++
            }
        } else {
            val vp1x = cx - w * 0.82f
            val vp2x = cx + w * 0.82f
            val lower = maxY + h * 0.35f
            // أشعة من نقطتي التلاشي مارّة بخط قياس عند المنتصف
            val ticks = 9
            for (i in 1..ticks) {
                val ty = horizonY + (lower - horizonY) * i / ticks
                // straight line from VP1 through (cx, ty) continued to the right
                val dx1 = cx - vp1x
                val dy1 = ty - horizonY
                val k1 = (vp2x + w * 0.4f - vp1x) / dx1
                canvas.drawLine(vp1x, horizonY, vp1x + dx1 * k1, horizonY + dy1 * k1, line)
                val dx2 = cx - vp2x
                val k2 = (vp1x - w * 0.4f - vp2x) / dx2
                canvas.drawLine(vp2x, horizonY, vp2x + dx2 * k2, horizonY + dy1 * k2, line)
            }
            if (style == BackgroundStyle.PERSPECTIVE_3) {
                val vp3y = maxY + h * 1.15f
                val top = minY - h * 0.25f
                for (i in -8..8) {
                    val tx = cx + i * step * 1.9f
                    val dx = tx - cx
                    val dy = top - vp3y
                    canvas.drawLine(cx, vp3y, cx + dx * 1.0f, vp3y + dy * 1.0f, line)
                }
            }
        }
    }

    // ---------------- التصدير والمصغرات ----------------

    /**
     * يرسم المستند كاملاً إلى Bitmap. يرجع null إذا لم يكن هناك محتوى ظاهر.
     * - [onlyLayer]: عند تحديده يُرسم محتوى تلك الطبقة فقط (حتى لو كانت مخفية) على خلفية شفافة — لتصدير PSD متعدد الطبقات.
     * - [includeHiddenBounds]: يحسب حدود الإطار من الطبقات المخفية أيضاً حتى تبقى كل الطبقات متطابقة الأبعاد.
     */
    fun renderSketch(
        sketch: Sketch,
        scale: Float,
        transparent: Boolean,
        maxDimension: Int = 8192,
        grid: Boolean = false,
        onlyLayer: Int? = null,
        includeHiddenBounds: Boolean = false
    ): Bitmap? {
        val artboard = sketch.artboard
        var minX = 0f
        var minY = 0f
        var worldW: Float
        var worldH: Float
        if (artboard != null) {
            worldW = artboard.width.coerceAtLeast(1f)
            worldH = artboard.height.coerceAtLeast(1f)
        } else {
            val cb = sketch.contentBounds(
                useArtboard = false, margin = EXPORT_MARGIN, visibleOnly = !includeHiddenBounds
            ) ?: return null
            minX = cb[0]
            minY = cb[1]
            worldW = (cb[2] - cb[0]).coerceAtLeast(1f)
            worldH = (cb[3] - cb[1]).coerceAtLeast(1f)
        }
        var sc = scale.coerceAtLeast(0.05f)
        val maxDim = maxDimension.coerceIn(64, 8192)
        var outW = ceil(worldW * sc).toInt().coerceAtLeast(1)
        var outH = ceil(worldH * sc).toInt().coerceAtLeast(1)
        if (max(outW, outH) > maxDim) {
            sc *= maxDim.toFloat() / max(outW, outH)
            outW = ceil(worldW * sc).toInt().coerceAtLeast(1)
            outH = ceil(worldH * sc).toInt().coerceAtLeast(1)
        }
        while (outW.toLong() * outH.toLong() * 4L > 224L * 1024 * 1024 && sc > 0.05f) {
            sc *= 0.8f
            outW = ceil(worldW * sc).toInt().coerceAtLeast(1)
            outH = ceil(worldH * sc).toInt().coerceAtLeast(1)
        }
        val bmp = try {
            Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        } catch (e: Throwable) {
            return null
        }
        val canvas = Canvas(bmp)
        if (!transparent) {
            var bg = sketch.paper.color(sketch.paperColor)
            if (sketch.paper == PaperStyle.TRANSPARENT) bg = Color.WHITE
            canvas.drawColor(bg)
        }
        canvas.save()
        canvas.scale(sc, sc)
        canvas.translate(-minX, -minY)
        if (grid) {
            drawGrid(
                canvas, sketch.background, sketch.paper.isDark(sketch.paperColor),
                minX, minY, minX + worldW, minY + worldH, 64f, 1f
            )
        }
        if (onlyLayer != null) {
            if (onlyLayer in 0 until sketch.layerCount) renderLayerContent(canvas, sketch.layer(onlyLayer))
        } else {
            renderSketchContent(canvas, sketch)
        }
        canvas.restore()
        return bmp
    }

    /** مصغّر مربّع للكتاب (يعمل على أي خيط). */
    fun renderThumbnail(sketch: Sketch?, sizePx: Int): Bitmap {
        val size = sizePx.coerceIn(32, 1024)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        var bg = if (sketch == null) Color.WHITE else sketch.paper.color(sketch.paperColor)
        if (sketch != null && sketch.paper == PaperStyle.TRANSPARENT) bg = Color.WHITE
        c.drawColor(bg)
        if (sketch != null) {
            val b = sketch.contentBounds(useArtboard = false) ?: return bmp
            val bw = (b[2] - b[0]).coerceAtLeast(1f)
            val bh = (b[3] - b[1]).coerceAtLeast(1f)
            val pad = size * 0.09f
            val s = min((size - pad * 2) / bw, (size - pad * 2) / bh)
            c.save()
            c.translate(size / 2f, size / 2f)
            c.scale(s, s)
            c.translate(-(b[0] + b[2]) / 2f, -(b[1] + b[3]) / 2f)
            renderSketchContent(c, sketch)
            c.restore()
        }
        return bmp
    }

    fun encodePng(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    fun encodeJpeg(bmp: Bitmap, quality: Int = 95): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), out)
        return out.toByteArray()
    }

    /** يُنشئ خطاً تجريبياً لمعاينة فرشاة (بإحداثيات عالم 100×26). */
    fun sampleStroke(brushId: String, color: Int, x0: Float, y0: Float, x1: Float, y1: Float, baseWidth: Float = 2.6f, wave: Float = 4.5f): Stroke {
        val s = Stroke(StrokeTool.PEN, color, baseWidth, brushId = brushId, opacity = 1f)
        val n = 30
        for (i in 0..n) {
            val t = i.toFloat() / n
            val x = x0 + (x1 - x0) * t
            val y = y0 + (y1 - y0) * t + sin(t * Math.PI * 2.0).toFloat() * wave
            s.add(x, y, 0.45f + 0.55f * sin(t * Math.PI).toFloat())
        }
        return s
    }

    /** يعيد الفرشاة الافتراضية إن كان المعرف غير معروف. */
    fun safeBrush(id: String?): String = if (BrushLibrary.exists(id)) id!! else BrushLibrary.DEFAULT_ID
}
