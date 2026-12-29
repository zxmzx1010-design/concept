package com.roploop.app.core

/**
 * حبر متفاعل مع ضغط القلم: تنعيم الضغط (EMA) وتحويله إلى سماكة متغيرة،
 * تماماً كأقلام Concepts: يزداد سُمك الخط عندما تضغط أقوى.
 */
object PressureInk {

    /** أقل نسبة من السماكة عند ضغط صفري (حتى لا يختفي الخط). */
    const val MIN_WIDTH_FACTOR = 0.35f

    /** تنعيم أسي للضغط — يلغي قفزات المستشعر. */
    fun smoothPressure(raw: Float, previous: Float, alpha: Float = 0.5f): Float =
        previous + (raw - previous) * alpha.coerceIn(0f, 1f)

    /** السماكة الفعالة عند ضغط معيّن. */
    fun widthFor(baseWidth: Float, pressure: Float): Float {
        val p = pressure.coerceIn(0f, 1f)
        return baseWidth * (MIN_WIDTH_FACTOR + (1f - MIN_WIDTH_FACTOR) * p)
    }

    /** هل تتباعد الضغوطات بما يستحق الرسم قطعة-قطعة بسماكة متغيرة؟ */
    fun hasVariation(points: List<StrokePoint>, epsilon: Float = 0.06f): Boolean {
        if (points.size < 2) return false
        var min = points[0].pressure
        var max = points[0].pressure
        for (p in points) {
            if (p.pressure < min) min = p.pressure
            if (p.pressure > max) max = p.pressure
        }
        return (max - min) > epsilon
    }
}
