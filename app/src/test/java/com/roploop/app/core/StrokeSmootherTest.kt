package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeSmootherTest {

    private fun pts(vararg p: Pair<Float, Float>) =
        p.map { StrokePoint(it.first, it.second) }

    @Test
    fun zeroIterationsReturnsSamePoints() {
        val original = pts(0f to 0f, 5f to 2f, 9f to 8f)
        val result = StrokeSmoother.chaikin(original, 0)
        assertEquals(original, result)
    }

    @Test
    fun endpointsPreserved() {
        val original = pts(0f to 0f, 5f to 2f, 9f to 8f, 14f to 3f)
        val result = StrokeSmoother.chaikin(original, 2)
        assertEquals(original.first(), result.first())
        assertEquals(original.last(), result.last())
    }

    @Test
    fun pointCountGrows() {
        val original = pts(0f to 0f, 5f to 2f, 9f to 8f) // 3 نقاط
        val once = StrokeSmoother.chaikin(original, 1)
        // first + 2 لكل قطعة (قطعتان) + last = 6
        assertEquals(6, once.size)
        val twice = StrokeSmoother.chaikin(original, 2)
        assertEquals(12, twice.size)
    }

    @Test
    fun collinearStaysCollinear() {
        val original = pts(0f to 0f, 10f to 0f, 20f to 0f, 30f to 0f)
        val result = StrokeSmoother.chaikin(original, 3)
        for (p in result) {
            assertEquals(0f, p.y, 1e-4f)
        }
    }

    @Test
    fun smoothingPullsCornerInward() {
        // زاوية حادة عند (10,0): التشايكين يقص الزاوية
        val original = pts(0f to 0f, 10f to 0f, 10f to 10f)
        val result = StrokeSmoother.chaikin(original, 1)
        val cornerCopy = result.filter { it.x == 10f && it.y == 0f }
        assertTrue(cornerCopy.isEmpty()) // الزاوية نفسها لم تعد موجودة
        // كل النقاط الجديدة إما على الضلعين أو داخل الزاوية
        for (p in result) {
            assertTrue(p.x in 0f..10f && p.y in 0f..10f)
        }
    }

    @Test
    fun pressureIsInterpolated() {
        val original = listOf(
            StrokePoint(0f, 0f, 0f),
            StrokePoint(10f, 0f, 1f)
        )
        // نقطتان < 3 → بلا تغيير (التنعيم يحتاج 3 نقاط فأكثر)
        assertEquals(original, StrokeSmoother.chaikin(original, 2))

        val three = listOf(
            StrokePoint(0f, 0f, 0f),
            StrokePoint(5f, 0f, 0.5f),
            StrokePoint(10f, 0f, 1f)
        )
        val result = StrokeSmoother.chaikin(three, 1)
        // الضغط يُستوفى بين النقاط المتجاورة
        for (p in result) {
            assertTrue(p.pressure in -0.001f..1.001f)
        }
    }

    @Test
    fun iterationsAreCapped() {
        val original = pts(0f to 0f, 5f to 2f, 9f to 8f)
        val result = StrokeSmoother.chaikin(original, 1000) // يجب ألا يتوقف
        assertTrue(result.size in 4..300)
    }
}
