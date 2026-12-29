package com.roploop.app.core

import kotlin.math.sqrt

/** نقطة في فضاء ثنائي الأبعاد (إحداثيات عالمية أو شاشة). */
data class Vec2(val x: Float, val y: Float) {

    operator fun plus(o: Vec2): Vec2 = Vec2(x + o.x, y + o.y)

    operator fun minus(o: Vec2): Vec2 = Vec2(x - o.x, y - o.y)

    fun distanceTo(o: Vec2): Float {
        val dx = x - o.x
        val dy = y - o.y
        return sqrt(dx * dx + dy * dy)
    }

    fun lerp(o: Vec2, t: Float): Vec2 = Vec2(x + (o.x - x) * t, y + (o.y - y) * t)
}
