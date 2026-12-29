package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class ShapeSnapperTest {

    private fun pts(vararg xy: Pair<Float, Float>) = xy.map { StrokePoint(it.first, it.second, 1f) }

    @Test
    fun freehandGuideLeavesPointsUntouched() {
        val p = pts(0f to 0f, 5f to 9f, 20f to 3f)
        assertEquals(p, ShapeSnapper.applyGuide(p, ShapeGuide.FREEHAND))
    }

    @Test
    fun lineGuideProducesStraightSegment() {
        val p = pts(0f to 0f, 5f to 8f, 10f to 1f, 20f to 4f)
        val out = ShapeSnapper.applyGuide(p, ShapeGuide.LINE)
        assertEquals(2, out.size)
        assertEquals(0f, out[0].x, 0f)
        assertEquals(20f, out[1].x, 0f)
        assertEquals(4f, out[1].y, 0f)
        assertEquals(1, ShapeSnapper.applyGuide(pts(3f to 3f), ShapeGuide.LINE).size)
    }

    @Test
    fun rectangleGuideIsClosedAxisAlignedLoop() {
        val p = pts(10f to 20f, 100f to 30f, 50f to 80f)
        val out = ShapeSnapper.applyGuide(p, ShapeGuide.RECTANGLE)
        assertEquals(5, out.size)
        assertEquals(out.first().x, out.last().x, 1e-4f)
        assertEquals(out.first().y, out.last().y, 1e-4f)
        assertEquals(10f, out[0].x, 1e-4f)
        assertEquals(20f, out[0].y, 1e-4f)
        assertEquals(100f, out[1].x, 1e-4f)
        assertEquals(20f, out[1].y, 1e-4f)
        assertEquals(100f, out[2].x, 1e-4f)
        assertEquals(80f, out[2].y, 1e-4f)
        assertEquals(10f, out[3].x, 1e-4f)
        assertEquals(80f, out[3].y, 1e-4f)
        assertEquals(4, out.map { it.x to it.y }.distinct().size)
    }

    @Test
    fun ellipseGuideIsClosedAndCoversBounds() {
        val p = pts(0f to 0f, 50f to 10f, 100f to 100f, 20f to 90f)
        val out = ShapeSnapper.applyGuide(p, ShapeGuide.ELLIPSE)
        assertEquals(49, out.size)
        assertEquals(out.first().x, out.last().x, 1e-3f)
        assertEquals(out.first().y, out.last().y, 1e-3f)
        val b = ShapeSnapper.bounds(out)
        assertEquals(0f, b[0], 1e-2f)
        assertEquals(0f, b[1], 1e-2f)
        assertEquals(100f, b[2], 1e-2f)
        assertEquals(100f, b[3], 1e-2f)
        // نقطة البداية أعلى المركز: (50, 0)
        assertEquals(50f, out[0].x, 1e-2f)
        assertEquals(0f, out[0].y, 1e-2f)
    }

    @Test
    fun arcGuidePassesNearFarthestPoint() {
        val p = pts(0f to 0f, 25f to 10f, 50f to 30f, 75f to 10f, 100f to 0f)
        val out = ShapeSnapper.applyGuide(p, ShapeGuide.ARC)
        assertEquals(0f, out.first().x, 1e-4f)
        assertEquals(100f, out.last().x, 1e-4f)
        assertTrue(out.size > 16)
        // القمة عند t=0.5 يجب أن تكون قريبة من (50, 30)
        val mid = out.first { abs(it.x - 50f) < 2f && it.y > 20f }
        assertEquals(30f, mid.y, 0.5f)
        // جميع النقاط تحت الوتر أو عليه (قوس مفتوح)
        assertTrue(out.all { it.y >= -0.01f })
    }

    @Test
    fun arcGuideDegenerateFallsBackToInput() {
        val p = pts(0f to 0f, 5f to 5f)
        assertEquals(p, ShapeSnapper.applyGuide(p, ShapeGuide.ARC))
    }

    @Test
    fun angleGuideKeepsFarthestPointAsVertex() {
        val a = StrokePoint(0f, 0f, 1f)
        val v = StrokePoint(30f, 40f, 1f)
        val b = StrokePoint(100f, 0f, 1f)
        val out = ShapeSnapper.applyGuide(listOf(a, StrokePoint(10f, 5f, 1f), v, StrokePoint(70f, 12f, 1f), b), ShapeGuide.ANGLE)
        assertEquals(3, out.size)
        assertEquals(0f, out[0].x, 1e-4f)
        assertEquals(30f, out[1].x, 1e-4f)
        assertEquals(40f, out[1].y, 1e-4f)
        assertEquals(100f, out[2].x, 1e-4f)
    }

    @Test
    fun angleGuideWithStraightInputBecomesLine() {
        val out = ShapeSnapper.applyGuide(pts(0f to 0f, 25f to 0f, 50f to 0.2f, 100f to 0f), ShapeGuide.ANGLE)
        assertEquals(2, out.size)
    }

    @Test
    fun autoDetectStraightLine() {
        val p = ArrayList<StrokePoint>()
        for (i in 0..20) p.add(StrokePoint(i * 10f, (1.5f * sin(i * 0.3) * 0.4f + i * 0.5f).toFloat(), 1f))
        val out = ShapeSnapper.autoDetect(p)
        assertNotNull(out)
        assertEquals(2, out!!.size)
        assertEquals(0f, out[0].x, 1e-4f)
        assertEquals(200f, out[1].x, 1e-4f)
    }

    @Test
    fun autoDetectRectangleFromClosedLoop() {
        val corners = listOf(0f to 0f, 100f to 0f, 100f to 60f, 0f to 60f, 0f to 0f)
        val p = ArrayList<StrokePoint>()
        for (i in 0 until corners.size - 1) {
            val a = corners[i]
            val b = corners[i + 1]
            for (k in 0 until 8) {
                val t = k / 8f
                p.add(StrokePoint(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t, 1f))
            }
        }
        p.add(StrokePoint(0f, 0f, 1f))
        val out = ShapeSnapper.autoDetect(p)
        assertNotNull(out)
        assertEquals(5, out!!.size)
        assertEquals(100f, ShapeSnapper.bounds(out)[2], 1e-2f)
        assertEquals(60f, ShapeSnapper.bounds(out)[3], 1e-2f)
    }

    @Test
    fun autoDetectEllipseFromClosedLoop() {
        val p = ArrayList<StrokePoint>()
        for (i in 0..40) {
            val a = 2.0 * Math.PI * i / 40
            p.add(StrokePoint(100f + 80f * cos(a).toFloat(), 100f + 50f * sin(a).toFloat(), 1f))
        }
        val out = ShapeSnapper.autoDetect(p)
        assertNotNull(out)
        assertTrue(out!!.size > 16)
        val b = ShapeSnapper.bounds(out)
        assertEquals(20f, b[0], 1.5f)
        assertEquals(50f, b[1], 1.5f)
        assertEquals(180f, b[2], 1.5f)
        assertEquals(150f, b[3], 1.5f)
    }

    @Test
    fun autoDetectIgnoresFreehandCurveAndTinyStrokes() {
        val zigzag = pts(0f to 0f, 20f to 30f, 40f to 0f, 60f to 30f, 80f to 0f)
        assertNull(ShapeSnapper.autoDetect(zigzag))
        assertNull(ShapeSnapper.autoDetect(pts(0f to 0f, 5f to 0f, 10f to 0f, 15f to 0f)))
        // مفتوح لكن ليس مستقيماً
        val curve = ArrayList<StrokePoint>()
        for (i in 0..20) curve.add(StrokePoint(i * 8f, i * i * 0.9f, 1f))
        assertNull(ShapeSnapper.autoDetect(curve))
    }

    /** مستطيل مرسوم باليد بأضلاع منحنية قليلاً (كما في اختبار المعاينة البصرية). */
    private fun wobblyRectLoop(seed: Long, x: Float, y: Float, w: Float, h: Float): List<StrokePoint> {
        val rnd = java.util.Random(seed)
        val cs = arrayOf(
            floatArrayOf(x, y), floatArrayOf(x + w, y),
            floatArrayOf(x + w, y + h), floatArrayOf(x, y + h), floatArrayOf(x, y)
        )
        val out = ArrayList<StrokePoint>()
        for (e in 0 until 4) {
            val ax = cs[e][0]; val ay = cs[e][1]
            val bx = cs[e + 1][0]; val by = cs[e + 1][1]
            val nx = -(by - ay); val ny = bx - ax
            val len = kotlin.math.hypot(nx.toDouble(), ny.toDouble()).toFloat()
            val sign = if (rnd.nextBoolean()) 1f else -1f
            for (k in 0 until 12) {
                val t = k / 12f
                val bow = kotlin.math.sin(t * Math.PI).toFloat() * 5f * sign
                val j = (rnd.nextFloat() - 0.5f) * 4f + bow
                out.add(StrokePoint(ax + (bx - ax) * t + nx / len * j, ay + (by - ay) * t + ny / len * j, 0.8f))
            }
        }
        out.add(StrokePoint(x, y, 0.8f))
        return out
    }

    @Test
    fun autoDetectWobblyRectangleIsRectangleNotEllipse() {
        val out = ShapeSnapper.autoDetect(wobblyRectLoop(11L, 760f, 120f, 250f, 170f))
        assertNotNull(out)
        assertEquals("wobbly rectangle should snap to 5 rectangle vertices", 5, out!!.size)
        val b = ShapeSnapper.bounds(out)
        assertEquals(760f, b[0], 12f)
        assertEquals(120f, b[1], 12f)
        assertEquals(1010f, b[2], 12f)
        assertEquals(290f, b[3], 12f)
    }

    @Test
    fun autoDetectNoisyEllipseStaysEllipse() {
        val rnd = java.util.Random(5L)
        val p = ArrayList<StrokePoint>()
        for (i in 0..44) {
            val a = 2.0 * Math.PI * i / 44
            val k = 1f + (rnd.nextFloat() - 0.5f) * 0.10f
            p.add(StrokePoint(200f + 110f * k * cos(a).toFloat() + (rnd.nextFloat() - 0.5f) * 3f,
                160f + 82f * k * sin(a).toFloat() + (rnd.nextFloat() - 0.5f) * 3f, 0.8f))
        }
        val out = ShapeSnapper.autoDetect(p)
        assertNotNull(out)
        assertTrue("noisy ellipse must not be classified as a 5-point rectangle", out!!.size > 16)
        val b = ShapeSnapper.bounds(out)
        assertEquals(220f, b[2] - b[0], 30f)
        assertEquals(164f, b[3] - b[1], 30f)
    }

    @Test
    fun autoDetectRoundedRectangleSnapsToRectangle() {
        // مستطيل بزوايا مستديرة نصف قطرها 18
        val x = 0f; val y = 0f; val w = 220f; val h = 140f; val r = 18f
        val out = ArrayList<StrokePoint>()
        fun add(px: Float, py: Float) { out.add(StrokePoint(px, py, 1f)) }
        for (i in 0..10) add(x + r + (w - 2 * r) * i / 10f, y)
        for (i in 1..6) { val a = (-Math.PI / 2 + Math.PI / 2 * i / 6.0); add(x + w - r + r * cos(a).toFloat(), y + r + r * sin(a).toFloat()) }
        for (i in 1..8) add(x + w, y + r + (h - 2 * r) * i / 8f)
        for (i in 1..6) { val a = (Math.PI / 2 * i / 6.0); add(x + w - r + r * cos(a).toFloat(), y + h - r + r * sin(a).toFloat()) }
        for (i in 1..10) add(x + w - r - (w - 2 * r) * i / 10f, y + h)
        for (i in 1..6) { val a = (Math.PI / 2 + Math.PI / 2 * i / 6.0); add(x + r + r * cos(a).toFloat(), y + h - r + r * sin(a).toFloat()) }
        for (i in 1..8) add(x, y + h - r - (h - 2 * r) * i / 8f)
        for (i in 1..6) { val a = (Math.PI + Math.PI / 2 * i / 6.0); add(x + r + r * cos(a).toFloat(), y + r + r * sin(a).toFloat()) }
        add(x + r, y)
        val res = ShapeSnapper.autoDetect(out)
        assertNotNull(res)
        assertEquals(5, res!!.size)
    }

    @Test
    fun snapEndpointToAngleSnapsTo15DegreeSteps() {
        val start = StrokePoint(0f, 0f, 1f)
        val end = StrokePoint(90f, 87f, 1f) // ~44 degrees
        val snapped = ShapeSnapper.snapEndpointToAngle(start, end)
        assertTrue(abs(snapped.x - snapped.y) < 0.5f)
        assertEquals(45f, Math.toDegrees(kotlin.math.atan2((snapped.y - start.y).toDouble(), (snapped.x - start.x).toDouble())).toFloat(), 0.01f)
        assertEquals(start.x, ShapeSnapper.snapEndpointToAngle(start, start).x, 0f)
    }

    @Test
    fun pathLengthAndDeviationHelpers() {
        val p = pts(0f to 0f, 30f to 40f, 30f to 40f)
        assertEquals(50f, ShapeSnapper.pathLength(p), 1e-3f)
        assertEquals(0f, ShapeSnapper.deviation(p), 1e-4f)
        assertFalse(ShapeSnapper.pathLength(pts(1f to 1f)) > 0f)
    }
}
