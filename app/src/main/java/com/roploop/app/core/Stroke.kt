package com.roploop.app.core

import android.graphics.Path
import kotlin.math.max

/** نقطة واحدة على الخط: إحداثيات عالمية + ضغط القلم. */
data class StrokePoint(val x: Float, val y: Float, val pressure: Float = 1f)

/**
 * خط رسم: نقاط + أداة + لون + سماكة + فرشاة + شفافية.
 * الخط ككائن لا يُعدَّل بعد الاعتماد (أي تحريك/قلب ينشئ نسخة جديدة).
 */
class Stroke(
    val tool: StrokeTool,
    val color: Int,
    val baseWidth: Float,
    val points: MutableList<StrokePoint> = mutableListOf(),
    val brushId: String = BrushLibrary.DEFAULT_ID,
    val opacity: Float = 1f
) {

    val brush: Brush get() = BrushLibrary.brush(brushId)

    val isEmpty: Boolean get() = points.isEmpty()

    /** السمك الكلي للفرشاة (مع مضاعف التظليل القديم). */
    val widthFactor: Float
        get() = if (tool == StrokeTool.HIGHLIGHTER) 3.5f
        else brush.widthFactor * (if (tool == StrokeTool.ERASER) 1f else 1f)

    /** شفافية الخط النهائية (0..1). */
    val effectiveOpacity: Float
        get() = if (tool == StrokeTool.HIGHLIGHTER) (opacity * 0.43f).coerceIn(0f, 1f)
        else (opacity * brush.opacity).coerceIn(0f, 1f)

    fun add(x: Float, y: Float, pressure: Float = 1f) {
        points.add(StrokePoint(x, y, pressure))
    }

    /** حدود الخط مع هامش بالسماكة، أو null إذا كان الخط فارغاً. */
    fun bounds(): FloatArray? {
        if (points.isEmpty()) return null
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
        val pad = if (tool == StrokeTool.HIGHLIGHTER) baseWidth * 3.5f
        else baseWidth * max(1f, brush.widthFactor)
        return floatArrayOf(minX - pad, minY - pad, maxX + pad, maxY + pad)
    }

    /** هل يمر الخط (بنصف قطر + سماكة) حول النقطة (px, py)؟ */
    fun containsPoint(px: Float, py: Float, radius: Float): Boolean {
        val r = radius + baseWidth
        val r2 = r * r
        for (p in points) {
            val dx = p.x - px
            val dy = p.y - py
            if (dx * dx + dy * dy <= r2) return true
        }
        return false
    }

    /** يبني مسار Android ناعماً عبر المنحنيات الرباعية (نقاط المنتصف). */
    fun buildPath(): Path {
        val path = Path()
        StrokePathBuilder.applyTo(points, path)
        return path
    }

    /** ضغط فعّال بعد تطبيق حساسية الفرشاة للضغط (0 = سماكة ثابتة). */
    fun effectivePressure(p: Float): Float {
        val k = brush.pressure.coerceIn(0f, 1f)
        return 1f - k * (1f - p.coerceIn(0f, 1f))
    }

    /** السماكة الموحدة (بلا ضغط). */
    fun uniformWidth(): Float = baseWidth * widthFactor

    /** السماكة الفعالة عند كل نقطة وفق ضغط القلم وحساسية الفرشاة. */
    fun widths(): List<Float> {
        val w = uniformWidth()
        if (tool == StrokeTool.HIGHLIGHTER || brush.pressure <= 0f) return List(points.size) { w }
        return points.map { PressureInk.widthFor(w, effectivePressure(it.pressure)) }
    }

    /** هل يُرسم هذا الخط بسماكة متغيرة (قطعة-قطعة)؟ */
    fun hasPressureVariation(): Boolean {
        if (tool == StrokeTool.HIGHLIGHTER || points.size < 2) return false
        if (brush.pressure <= 0f) return false
        return PressureInk.hasVariation(points.map { StrokePoint(0f, 0f, effectivePressure(it.pressure)) })
    }

    /** نسخة جديدة مع إمكانية تغيير النقاط/الخصائص. */
    fun copyWith(
        points: List<StrokePoint> = this.points,
        color: Int = this.color,
        baseWidth: Float = this.baseWidth,
        brushId: String = this.brushId,
        opacity: Float = this.opacity
    ): Stroke = Stroke(tool, color, baseWidth, ArrayList(points), brushId, opacity)

    companion object {
        fun fromPoints(
            tool: StrokeTool, color: Int, baseWidth: Float, points: List<StrokePoint>,
            brushId: String = BrushLibrary.DEFAULT_ID, opacity: Float = 1f
        ): Stroke = Stroke(tool, color, baseWidth, ArrayList(points), brushId, opacity)
    }
}
