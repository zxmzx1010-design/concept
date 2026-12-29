package com.roploop.app.core

/**
 * تنعيم الخط (المستقرِز) بأسلوب تشايكين — الميزة المميزة في Concepts:
 * كل تكرار يستبدل القطعة AB بنقطتين A' = 0.75A+0.25B و B' = 0.25A+0.75B،
 * فينحني المسار وتُمحى اهتزازات اليد مع الحفاظ على الطرفين.
 */
object StrokeSmoother {

    fun chaikin(points: List<StrokePoint>, iterations: Int): List<StrokePoint> {
        var current = points
        val times = iterations.coerceAtMost(6)
        repeat(times) {
            if (current.size < 3) return@repeat
            val next = ArrayList<StrokePoint>(current.size * 2 + 2)
            next.add(current.first())
            for (i in 0 until current.size - 1) {
                val a = current[i]
                val b = current[i + 1]
                next.add(
                    StrokePoint(
                        a.x * 0.75f + b.x * 0.25f,
                        a.y * 0.75f + b.y * 0.25f,
                        a.pressure * 0.75f + b.pressure * 0.25f
                    )
                )
                next.add(
                    StrokePoint(
                        a.x * 0.25f + b.x * 0.75f,
                        a.y * 0.25f + b.y * 0.75f,
                        a.pressure * 0.25f + b.pressure * 0.75f
                    )
                )
            }
            next.add(current.last())
            current = next
        }
        return current
    }
}
