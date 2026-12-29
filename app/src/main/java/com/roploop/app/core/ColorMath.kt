package com.roploop.app.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * حسابات الألوان لعجلة الاختيار: HSV ↔ RGB، وعينة العجلة
 * (الزاوية = التدرج اللوني، نصف القطر = التشبع).
 */
object ColorMath {

    /** HSV (h: 0..360، s: 0..1، v: 0..1) → لون RGB معبأ (ألفا 255). */
    fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val c = v.coerceIn(0f, 1f) * s.coerceIn(0f, 1f)
        val x = c * (1 - abs(hh % 2f - 1f))
        val m = v.coerceIn(0f, 1f) - c
        val r1: Float
        val g1: Float
        val b1: Float
        when {
            hh < 1 -> { r1 = c; g1 = x; b1 = 0f }
            hh < 2 -> { r1 = x; g1 = c; b1 = 0f }
            hh < 3 -> { r1 = 0f; g1 = c; b1 = x }
            hh < 4 -> { r1 = 0f; g1 = x; b1 = c }
            hh < 5 -> { r1 = x; g1 = 0f; b1 = c }
            else -> { r1 = c; g1 = 0f; b1 = x }
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }

    /**
     * عجلة الألوان: الزاوية بالدرجات تحدد التدرج،
     * ونسبة نصف القطر (0..1) تحدد التشبع — المركز أبيض والحواف مشبعة.
     */
    fun wheelColor(angleDeg: Float, radiusRatio: Float, value: Float): Int =
        hsvToRgb(angleDeg, radiusRatio.coerceIn(0f, 1f), value.coerceIn(0f, 1f))

    fun toHex(color: Int): String =
        String.format(Locale.US, "#%06X", color and 0xFFFFFF)

    /** يقبل "#RRGGBB" أو "RRGGBB"، ويرجع null عند الخطأ. */
    fun parseHex(hex: String): Int? {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return null
        return try {
            0xFF000000.toInt() or clean.toInt(16).toInt()
        } catch (e: NumberFormatException) {
            null
        }
    }
}
