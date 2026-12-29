package com.roploop.app.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** أدلة الأشكال (Precision > Shape Guides في Concepts). */
enum class ShapeGuide { FREEHAND, LINE, RECTANGLE, ELLIPSE, ARC, ANGLE }

/**
 * محرك توجيه الأشكال: يحوّل خط اليد إلى شكل هندسي دقيق، ويكتشف
 * الأشكال تلقائياً عند الرسم والانتظار (Draw + Hold Shapes).
 */
object ShapeSnapper {

    fun applyGuide(points: List<StrokePoint>, guide: ShapeGuide): List<StrokePoint> {
        if (guide == ShapeGuide.FREEHAND || points.size < 2) return points
        return when (guide) {
            ShapeGuide.LINE -> line(points.first(), points.last())
            ShapeGuide.RECTANGLE -> rectangle(bounds(points))
            ShapeGuide.ELLIPSE -> ellipse(bounds(points))
            ShapeGuide.ARC -> arc(points)
            ShapeGuide.ANGLE -> angle(points)
            ShapeGuide.FREEHAND -> points
        }
    }

    fun line(a: StrokePoint, b: StrokePoint): List<StrokePoint> =
        listOf(a.copy(pressure = max(a.pressure, 0.6f)), b.copy(pressure = max(b.pressure, 0.6f)))

    fun rectangle(b: FloatArray): List<StrokePoint> {
        val p = 0.8f
        return listOf(
            StrokePoint(b[0], b[1], p), StrokePoint(b[2], b[1], p),
            StrokePoint(b[2], b[3], p), StrokePoint(b[0], b[3], p),
            StrokePoint(b[0], b[1], p)
        )
    }

    fun ellipse(b: FloatArray, segments: Int = 48): List<StrokePoint> {
        val cx = (b[0] + b[2]) / 2f
        val cy = (b[1] + b[3]) / 2f
        val rx = (b[2] - b[0]) / 2f
        val ry = (b[3] - b[1]) / 2f
        val out = ArrayList<StrokePoint>(segments + 1)
        for (i in 0..segments) {
            val a = -PI / 2.0 + 2.0 * PI * i / segments
            out.add(StrokePoint(cx + rx * cos(a).toFloat(), cy + ry * sin(a).toFloat(), 0.8f))
        }
        return out
    }

    /** قوس يمر بأبعد نقطة عن الوتر (منحنى تربيعي عبر ثلاث نقاط). */
    fun arc(points: List<StrokePoint>): List<StrokePoint> {
        val a = points.first()
        val b = points.last()
        val chord = hypot(b.x - a.x, b.y - a.y)
        if (chord < 1e-3f) return points
        var far = points[0]
        var farDist = -1f
        for (p in points) {
            val d = distanceToLine(p.x, p.y, a.x, a.y, b.x, b.y)
            if (d > farDist) {
                farDist = d
                far = p
            }
        }
        if (farDist < 1f) return line(a, b)
        // نقطة تحكم تجعل المنحنى التربيعي يمر قرب النقطة الأبعد عند t=0.5
        val cx = 2f * far.x - 0.5f * (a.x + b.x)
        val cy = 2f * far.y - 0.5f * (a.y + b.y)
        val steps = 32
        val out = ArrayList<StrokePoint>(steps + 1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val u = 1f - t
            out.add(
                StrokePoint(
                    u * u * a.x + 2f * u * t * cx + t * t * b.x,
                    u * u * a.y + 2f * u * t * cy + t * t * b.y,
                    max(0.4f, a.pressure * u * u + 2f * u * t * max(a.pressure, b.pressure) + t * t * b.pressure)
                )
            )
        }
        return out
    }

    /** زاوية: النقطة الأبعد عن الوتر تصبح رأس الزاوية. */
    fun angle(points: List<StrokePoint>): List<StrokePoint> {
        val a = points.first()
        val b = points.last()
        if (hypot(b.x - a.x, b.y - a.y) < 1e-3f) return points
        var vertex = points[0]
        var farDist = -1f
        for (p in points) {
            val d = distanceToLine(p.x, p.y, a.x, a.y, b.x, b.y)
            if (d > farDist) {
                farDist = d
                vertex = p
            }
        }
        if (farDist < 1f) return line(a, b)
        return listOf(a.copy(pressure = 0.8f), vertex.copy(pressure = 0.8f), b.copy(pressure = 0.8f))
    }

    /**
     * اكتشاف تلقائي للشكل من خط يدوي: خط مستقيم، مستطيل مغلق، أو بيضاوي مغلق.
     * يرجع null إن لم يتعرف على شكل واثق.
     */
    fun autoDetect(points: List<StrokePoint>, minLength: Float = 24f): List<StrokePoint>? {
        if (points.size < 4) return null
        val len = pathLength(points)
        if (len < minLength) return null
        val b = bounds(points)
        val w = b[2] - b[0]
        val h = b[3] - b[1]
        if (w < 8f && h < 8f) return null
        val a = points.first()
        val z = points.last()
        val chord = hypot(z.x - a.x, z.y - a.y)
        val closed = chord <= max(len * 0.25f, 24f)
        if (closed) {
            val area = abs(polygonArea(points))
            val fill = area / (w * h).coerceAtLeast(1f)
            val minDim = min(w, h)

            // مستطيل: الزوايا الأربع قريبة من زوايا الصندوق المحيط، ومعظم النقاط ملاصقة للأضلاع.
            val cornerTol = max(6f, minDim * 0.14f)
            val corners = arrayOf(
                floatArrayOf(b[0], b[1]), floatArrayOf(b[2], b[1]),
                floatArrayOf(b[2], b[3]), floatArrayOf(b[0], b[3])
            )
            var cornerHits = 0
            for (c in corners) {
                if (points.any { hypot(it.x - c[0], it.y - c[1]) <= cornerTol }) cornerHits++
            }
            val nearTol = max(5f, minDim * 0.07f)
            var nearSide = 0
            for (p in points) {
                val dEdge = min(min(p.x - b[0], b[2] - p.x), min(p.y - b[1], b[3] - p.y))
                if (dEdge <= nearTol) nearSide++
            }
            val nearSideFrac = nearSide / points.size.toFloat()
            if (fill >= 0.78f && cornerHits == 4 && nearSideFrac >= 0.80f) return rectangle(b)

            // بيضاوي: انحراف نصف القطر المُطبَّع (نسبةً للصندوق المحيط) عن 1 صغير.
            val cx = (b[0] + b[2]) / 2f
            val cy = (b[1] + b[3]) / 2f
            val rx = (w / 2f).coerceAtLeast(1e-3f)
            val ry = (h / 2f).coerceAtLeast(1e-3f)
            var devSum = 0f
            var farCount = 0
            for (p in points) {
                val d = hypot(((p.x - cx) / rx).toDouble(), ((p.y - cy) / ry).toDouble()).toFloat()
                val e = abs(d - 1f)
                devSum += e
                if (e > 0.28f) farCount++
            }
            val meanDev = devSum / points.size
            if (fill in 0.55f..0.92f && meanDev <= 0.12f && farCount <= points.size / 12) return ellipse(b)
            return null
        }
        val maxDev = maxDeviation(points, a, z)
        if (chord >= len * 0.82f && maxDev <= max(6f, chord * 0.07f)) {
            return line(a, z)
        }
        return null
    }

    /** يثبّت اتجاه القطعة على أقرب مضاعف للزاوية stepDeg. */
    fun snapEndpointToAngle(start: StrokePoint, end: StrokePoint, stepDeg: Float = 15f): StrokePoint {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = hypot(dx, dy)
        if (len < 1e-3f) return end
        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val snapped = (deg / stepDeg).roundToInt() * stepDeg
        val rad = Math.toRadians(snapped.toDouble())
        return StrokePoint(
            start.x + len * cos(rad).toFloat(),
            start.y + len * sin(rad).toFloat(),
            end.pressure
        )
    }

    fun bounds(points: List<StrokePoint>): FloatArray {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    fun pathLength(points: List<StrokePoint>): Float {
        var len = 0f
        for (i in 0 until points.size - 1) {
            len += hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
        }
        return len
    }

    private fun polygonArea(points: List<StrokePoint>): Float {
        var sum = 0f
        for (i in 0 until points.size - 1) {
            sum += points[i].x * points[i + 1].y - points[i + 1].x * points[i].y
        }
        val a = points.first()
        val z = points.last()
        sum += z.x * a.y - a.x * z.y
        return sum / 2f
    }

    private fun maxDeviation(points: List<StrokePoint>, a: StrokePoint, b: StrokePoint): Float {
        var m = 0f
        for (p in points) {
            val d = distanceToLine(p.x, p.y, a.x, a.y, b.x, b.y)
            if (d > m) m = d
        }
        return m
    }

    private fun distanceToLine(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return hypot(px - cx, py - cy)
    }

    /** أبعد مسافة بين نقطة والوتر — تُستخدم في الاختبارات والتحليل. */
    fun deviation(points: List<StrokePoint>): Float =
        if (points.size < 2) 0f else maxDeviation(points, points.first(), points.last())

    fun min2(a: Float, b: Float): Float = min(a, b)
}
