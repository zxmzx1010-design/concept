package com.roploop.app.core

import android.graphics.Matrix
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * كاميرا اللوحة اللانهائية: تحوّل بين إحداثيات الشاشة والإحداثيات العالمية.
 *
 * screen = R(rotation) × (world × scale) + (tx, ty)
 */
class Camera(
    var scale: Float = 1f,
    var tx: Float = 0f,
    var ty: Float = 0f,
    var rotation: Float = 0f
) {

    fun screenToWorld(sx: Float, sy: Float): Vec2 {
        val dx = sx - tx
        val dy = sy - ty
        val rad = Math.toRadians(-rotation.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        return Vec2((dx * cs - dy * sn) / scale, (dx * sn + dy * cs) / scale)
    }

    fun worldToScreen(wx: Float, wy: Float): Vec2 {
        val x = wx * scale
        val y = wy * scale
        val rad = Math.toRadians(rotation.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        return Vec2(x * cs - y * sn + tx, x * sn + y * cs + ty)
    }

    /** يسحب اللوحة بإزاحة شاشة. */
    fun panBy(dx: Float, dy: Float) {
        tx += dx
        ty += dy
    }

    /** تكبير/تصغير مع تثبيت النقطة (pivotX, pivotY) على الشاشة. */
    fun zoomAt(factor: Float, pivotX: Float, pivotY: Float) {
        val newScale = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val applied = newScale / scale
        tx = pivotX - (pivotX - tx) * applied
        ty = pivotY - (pivotY - ty) * applied
        scale = newScale
    }

    /** تدوير اللوحة حول نقطة على الشاشة (إيماءة الإصبعين أو أداة التدوير). */
    fun rotateBy(deltaDeg: Float, pivotX: Float, pivotY: Float) {
        if (deltaDeg == 0f) return
        val rad = Math.toRadians(deltaDeg.toDouble())
        val cs = cos(rad).toFloat()
        val sn = sin(rad).toFloat()
        val vx = tx - pivotX
        val vy = ty - pivotY
        tx = pivotX + vx * cs - vy * sn
        ty = pivotY + vx * sn + vy * cs
        rotation = normalizeAngle(rotation + deltaDeg)
    }

    /** يعيد دوران اللوحة إلى الصفر مع تثبيت المحور. */
    fun resetRotation(pivotX: Float, pivotY: Float) {
        rotateBy(-rotation, pivotX, pivotY)
    }

    fun toMatrix(): Matrix = Matrix().apply {
        postRotate(rotation)
        postScale(scale, scale)
        postTranslate(tx, ty)
    }

    /**
     * يحسب تكبيراً وإزاحة يجعل المحتوى (minX..maxX, minY..maxY)
     * ظاهراً كاملاً ومنتصفاً داخل نافذة بعرض viewW وارتفاع viewH.
     * يُصفّر الدوران لأن الملاءمة تُحسب على المحاور.
     */
    fun fitToBounds(
        minX: Float, minY: Float, maxX: Float, maxY: Float,
        viewW: Float, viewH: Float,
        padding: Float = 32f
    ) {
        rotation = 0f
        val bw = (maxX - minX).coerceAtLeast(1f)
        val bh = (maxY - minY).coerceAtLeast(1f)
        scale = min((viewW - 2f * padding) / bw, (viewH - 2f * padding) / bh)
            .coerceIn(MIN_SCALE, MAX_SCALE)
        tx = viewW / 2f - (minX + maxX) / 2f * scale
        ty = viewH / 2f - (minY + maxY) / 2f * scale
    }

    companion object {
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 16f

        /** يطبّع الزاوية إلى المدى (-180, 180]. */
        fun normalizeAngle(angle: Float): Float {
            var a = angle % 360f
            if (a > 180f) a -= 360f
            if (a <= -180f) a += 360f
            return a
        }
    }
}
