package com.roploop.app.core

/**
 * التماثل/المرآة — أداة التماثل في Concepts:
 * كل خط ترسمه ينسخه منحنياً حول محور رأسي أو أفقي أو كليهما.
 */
object Symmetry {

    enum class Mode { NONE, VERTICAL, HORIZONTAL, BOTH }

    /** أوضاع النسخ التي يولدها كل وضع (لوضع BOTH نحتاج النسخ الثلاثة). */
    fun mirrorModes(mode: Mode): List<Mode> = when (mode) {
        Mode.NONE -> emptyList()
        Mode.VERTICAL -> listOf(Mode.VERTICAL)
        Mode.HORIZONTAL -> listOf(Mode.HORIZONTAL)
        Mode.BOTH -> listOf(Mode.VERTICAL, Mode.HORIZONTAL, Mode.BOTH)
    }

    fun mirrorPoint(p: StrokePoint, mode: Mode, axisX: Float, axisY: Float): StrokePoint =
        when (mode) {
            Mode.NONE -> p
            Mode.VERTICAL -> StrokePoint(2 * axisX - p.x, p.y, p.pressure)
            Mode.HORIZONTAL -> StrokePoint(p.x, 2 * axisY - p.y, p.pressure)
            Mode.BOTH -> StrokePoint(2 * axisX - p.x, 2 * axisY - p.y, p.pressure)
        }

    /** نسخة معكوسة كاملة من خط، أو null إذا كان الوضع NONE أو الخط فارغاً. */
    fun mirroredStroke(stroke: Stroke, mode: Mode, axisX: Float, axisY: Float): Stroke? {
        if (mode == Mode.NONE || stroke.isEmpty) return null
        val copy = Stroke(stroke.tool, stroke.color, stroke.baseWidth, brushId = stroke.brushId, opacity = stroke.opacity)
        for (p in stroke.points) {
            copy.points.add(mirrorPoint(p, mode, axisX, axisY))
        }
        return copy
    }
}
