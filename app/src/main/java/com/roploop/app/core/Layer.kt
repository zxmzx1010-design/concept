package com.roploop.app.core

/**
 * طبقة رسم: اسم + حالة ظهور + قفل + خطوط + نصوص + صور.
 * ترتيب الرسم داخل الطبقة: الصور ثم الخطوط ثم النصوص.
 */
class Layer(var name: String) {
    val strokes: MutableList<Stroke> = mutableListOf()
    var visible: Boolean = true
    var locked: Boolean = false
    val texts: MutableList<TextItem> = mutableListOf()
    val images: MutableList<ImageItem> = mutableListOf()

    val isEmpty: Boolean get() = strokes.isEmpty() && texts.isEmpty() && images.isEmpty()
}

/** أنماط الخلفية/الشبكات (تشمل شبكات المنظور كما في Concepts). */
enum class BackgroundStyle {
    WHITE,
    DOTS,
    GRID,
    LINES,
    ISO_GRID,
    TRIANGLE_GRID,
    HEX_GRID,
    PERSPECTIVE_1,
    PERSPECTIVE_2,
    PERSPECTIVE_3;

    companion object {
        fun fromName(name: String): BackgroundStyle =
            values().firstOrNull { it.name == name } ?: DOTS
    }
}

/** بدلات الورق (Paper Styles). */
enum class PaperStyle {
    WHITE, CREAM, KRAFT, BLUEPRINT, DARKPRINT, TRANSPARENT, GRAPHITE, CUSTOM;

    fun color(customColor: Int): Int = when (this) {
        WHITE -> 0xFFFFFFFF.toInt()
        CREAM -> 0xFFF4EDDD.toInt()
        KRAFT -> 0xFFC9A77C.toInt()
        BLUEPRINT -> 0xFF16324F.toInt()
        DARKPRINT -> 0xFF141619.toInt()
        TRANSPARENT -> 0x00FFFFFF
        GRAPHITE -> 0xFF383B40.toInt()
        CUSTOM -> customColor
    }

    fun isDark(customColor: Int): Boolean {
        if (this == TRANSPARENT) return false
        val c = color(customColor)
        val lum = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        return lum < 128
    }

    companion object {
        fun fromName(name: String): PaperStyle =
            values().firstOrNull { it.name == name } ?: WHITE
    }
}

/** عنصر نصي على اللوحة (أداة Text). y هو خط الأساس. */
data class TextItem(
    val text: String,
    val x: Float,
    val y: Float,
    val size: Float,
    val color: Int,
    val rotation: Float = 0f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val opacity: Float = 1f
) {
    fun approxWidth(): Float = text.length.coerceAtLeast(1) * size * 0.56f

    fun bounds(): FloatArray = floatArrayOf(
        x - size * 0.1f, y - size * 0.9f, x + approxWidth(), y + size * 0.3f
    )

    fun contains(px: Float, py: Float, padding: Float = 0f): Boolean {
        val b = bounds()
        return px >= b[0] - padding && px <= b[2] + padding &&
            py >= b[1] - padding && py <= b[3] + padding
    }
}

/** صورة مستوردة على اللوحة (JPEG مضمّن Base64 داخل المستند). */
data class ImageItem(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val data: String,
    val mime: String = "image/jpeg",
    val opacity: Float = 1f
) {
    fun bounds(): FloatArray = floatArrayOf(x, y, x + width, y + height)

    fun contains(px: Float, py: Float, padding: Float = 0f): Boolean =
        px >= x - padding && px <= x + width + padding &&
            py >= y - padding && py <= y + height + padding
}

/** إطار عمل (Artboard) اختياري: اللوحة خلفه لانهائية، والإطار يحدد منطقة التصدير. */
data class Artboard(val name: String, val width: Float, val height: Float)

object Artboards {
    val PRESETS: List<Artboard> = listOf(
        Artboard("A4", 1240f, 1754f),
        Artboard("A4 Landscape", 1754f, 1240f),
        Artboard("A3", 1754f, 2480f),
        Artboard("Letter", 1275f, 1650f),
        Artboard("Square 1:1", 1600f, 1600f),
        Artboard("Widescreen 16:9", 1920f, 1080f),
        Artboard("Classic 4:3", 1600f, 1200f),
        Artboard("Business Card", 1050f, 600f),
        Artboard("Instagram Post", 1080f, 1080f),
        Artboard("Dribbble Shot", 1600f, 1200f)
    )
}
