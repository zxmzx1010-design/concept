package com.roploop.app.core

import android.graphics.Path

/**
 * بناء المسارات الناعمة للخطوط.
 *
 * الخوارزمية: نبدأ من أول نقطة، ولكل نقطة وسيطة n[n] نرسم منحنى رباعياً
 * تحكمه n[n] وينتهي عند منتصف المسافة بين n[n] و n[n+1]،
 * ثم منحنى أخير ينتهي عند آخر نقطة. النتيجة خط متصل وناعم (C1 تقريباً).
 */
object StrokePathBuilder {

    /**
     * مقاطع منحنى رباعي: كل عنصر [controlX, controlY, endX, endY].
     * المسار يبدأ ضمنياً من أول نقطة في قائمة النقاط.
     */
    fun segments(points: List<StrokePoint>): List<FloatArray> {
        val n = points.size
        if (n < 2) return emptyList()
        val out = ArrayList<FloatArray>(n)
        if (n == 2) {
            // نقطتان: خط مستقيم (التحكم = البداية)
            out.add(floatArrayOf(points[0].x, points[0].y, points[1].x, points[1].y))
            return out
        }
        for (i in 1 until n - 1) {
            val c = points[i]
            val next = points[i + 1]
            out.add(floatArrayOf(c.x, c.y, (c.x + next.x) / 2f, (c.y + next.y) / 2f))
        }
        val last = points[n - 1]
        out.add(floatArrayOf(last.x, last.y, last.x, last.y))
        return out
    }

    /** يطبّق المقاطع على مسار Android. */
    fun applyTo(points: List<StrokePoint>, path: Path) {
        if (points.isEmpty()) return
        path.moveTo(points[0].x, points[0].y)
        for (seg in segments(points)) {
            path.quadTo(seg[0], seg[1], seg[2], seg[3])
        }
    }
}
