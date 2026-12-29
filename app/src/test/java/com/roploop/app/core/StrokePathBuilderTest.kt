package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokePathBuilderTest {

    private fun pts(vararg p: Pair<Float, Float>): List<StrokePoint> =
        p.map { StrokePoint(it.first, it.second) }

    @Test
    fun singlePointHasNoSegments() {
        assertTrue(StrokePathBuilder.segments(pts(1f to 2f)).isEmpty())
    }

    @Test
    fun emptyHasNoSegments() {
        assertTrue(StrokePathBuilder.segments(emptyList()).isEmpty())
    }

    @Test
    fun twoPointsMakeStraightSegment() {
        val segs = StrokePathBuilder.segments(pts(0f to 0f, 4f to 3f))
        assertEquals(1, segs.size)
        assertEquals(0f, segs[0][0], 1e-5f) // التحكم = نقطة البداية => خط مستقيم
        assertEquals(0f, segs[0][1], 1e-5f)
        assertEquals(4f, segs[0][2], 1e-5f)
        assertEquals(3f, segs[0][3], 1e-5f)
    }

    @Test
    fun threePointsEndAtMidpointThenLastPoint() {
        val segs = StrokePathBuilder.segments(pts(0f to 0f, 10f to 0f, 20f to 0f))
        assertEquals(2, segs.size)
        // المقطع الأول: تحكم (10,0) ونهاية منتصف (15,0)
        assertEquals(10f, segs[0][0], 1e-5f)
        assertEquals(0f, segs[0][1], 1e-5f)
        assertEquals(15f, segs[0][2], 1e-5f)
        assertEquals(0f, segs[0][3], 1e-5f)
        // المقطع الأخير ينتهي عند آخر نقطة
        assertEquals(20f, segs[1][2], 1e-5f)
        assertEquals(0f, segs[1][3], 1e-5f)
    }

    @Test
    fun lastSegmentAlwaysEndsAtLastPoint() {
        val points = pts(0f to 0f, 5f to 2f, -3f to 8f, 7f to 7f, 12f to 1f)
        val segs = StrokePathBuilder.segments(points)
        val last = segs.last()
        assertEquals(12f, last[2], 1e-5f)
        assertEquals(1f, last[3], 1e-5f)
    }

    @Test
    fun segmentCountGrowsWithPoints() {
        val two = StrokePathBuilder.segments(pts(0f to 0f, 1f to 1f)).size
        val three = StrokePathBuilder.segments(pts(0f to 0f, 1f to 1f, 2f to 2f)).size
        val five = StrokePathBuilder.segments(
            pts(0f to 0f, 1f to 1f, 2f to 2f, 3f to 3f, 4f to 4f)
        ).size
        assertEquals(1, two)
        assertEquals(2, three)
        assertEquals(4, five)
    }
}
