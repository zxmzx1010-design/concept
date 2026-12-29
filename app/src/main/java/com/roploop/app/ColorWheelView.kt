package com.roploop.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.roploop.app.core.ColorMath
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * عجلة ألوان دائرية بأسلوب Concepts:
 * الزاوية = التدرج اللوني، نصف القطر = التشبع (المركز أبيض)،
 * وشريط إضاءة منفصل يتحكم بالقيمة.
 */
class ColorWheelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** القيمة (الإضاءة) 0.05..1 */
    var value: Float = 1f
        set(v) {
            field = v.coerceIn(0.05f, 1f)
            invalidate()
        }

    var onColorChanged: ((Int) -> Unit)? = null

    var currentColor: Int = 0xFF000000.toInt()
        private set

    /** يحدّث الإضاءة ويعيد حساب اللون من موضع المؤشر الحالي. */
    fun recolor(valueFraction: Float): Int {
        value = valueFraction
        currentColor = ColorMath.wheelColor(pointerAngle, pointerRatio, value)
        invalidate()
        return currentColor
    }

    /** يزامن مؤشر العجلة وقيمة الإضاءة مع لون جاهز (بلا إطلاق نداء). */
    fun syncColor(color: Int) {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        pointerAngle = hsv[0]
        pointerRatio = hsv[1].coerceIn(0f, 1f)
        value = hsv[2].coerceIn(0.05f, 1f)
        currentColor = color
        invalidate()
    }

    private val huePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pointerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.WHITE
    }
    private val pointerFill = Paint(Paint.ANTI_ALIAS_FLAG)

    private var wheelCx = 0f
    private var wheelCy = 0f
    private var wheelRadius = 0f

    private var pointerAngle = 90f
    private var pointerRatio = 1f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        wheelCx = w / 2f
        wheelCy = h / 2f
        wheelRadius = min(w, h) / 2f
        val hues = IntArray(361) { i -> ColorMath.hsvToRgb(i.toFloat(), 1f, 1f) }
        huePaint.shader = SweepGradient(wheelCx, wheelCy, hues, null)
        satPaint.shader = RadialGradient(
            wheelCx, wheelCy, wheelRadius,
            0xFFFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (wheelRadius <= 0f) return
        canvas.drawCircle(wheelCx, wheelCy, wheelRadius, huePaint)
        canvas.drawCircle(wheelCx, wheelCy, wheelRadius, satPaint)
        val darkness = ((1f - value) * 255f).toInt().coerceIn(0, 255)
        if (darkness > 0) {
            valuePaint.color = Color.BLACK
            valuePaint.alpha = darkness
            canvas.drawCircle(wheelCx, wheelCy, wheelRadius, valuePaint)
        }
        val rad = Math.toRadians(pointerAngle.toDouble())
        val px = wheelCx + (cos(rad) * pointerRatio * wheelRadius).toFloat()
        val py = wheelCy + (sin(rad) * pointerRatio * wheelRadius).toFloat()
        pointerFill.color = currentColor
        canvas.drawCircle(px, py, 11f, pointerFill)
        canvas.drawCircle(px, py, 11f, pointerStroke)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (wheelRadius <= 0f) return true
                val dx = event.x - wheelCx
                val dy = event.y - wheelCy
                var angle = Math.toDegrees(
                    kotlin.math.atan2(dy.toDouble(), dx.toDouble())
                ).toFloat()
                if (angle < 0f) angle += 360f
                val ratio = (sqrt(dx * dx + dy * dy) / wheelRadius).coerceIn(0f, 1f)
                pointerAngle = angle
                pointerRatio = ratio
                currentColor = ColorMath.wheelColor(angle, ratio, value)
                onColorChanged?.invoke(currentColor)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
