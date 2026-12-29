package com.roploop.app.core

import java.util.Locale
import kotlin.math.max

/**
 * تصدير DXF (AutoCAD R12 / AC1009) — صيغة تبادل للرسم الهندسي والتخطيط.
 * يُصدِّر الخطوط الظاهرة ككيانات LINE (أو CIRCLE للنقاط المفردة)، والنصوص ككيانات TEXT،
 * مع طبقات DXF مطابقة لطبقات المستند. الإحداثي Y يُقلب لأن DXF يتجه للأعلى.
 */
object DxfExporter {

    private const val NL = "\r\n"

    fun export(sketch: Sketch): String {
        val sb = StringBuilder()
        // HEADER
        val bounds = computeBounds(sketch)
        val minX = bounds?.get(0) ?: 0f
        val maxX = bounds?.get(2) ?: 100f
        val minY = -(bounds?.get(3) ?: 100f)
        val maxY = -(bounds?.get(1) ?: 0f)
        pair(sb, 0, "SECTION")
        pair(sb, 2, "HEADER")
        pair(sb, 9, "\$ACADVER")
        pair(sb, 1, "AC1009")
        pair(sb, 9, "\$INSBASE")
        pair(sb, 10, "0.0")
        pair(sb, 20, "0.0")
        pair(sb, 30, "0.0")
        pair(sb, 9, "\$EXTMIN")
        pair(sb, 10, f(minX))
        pair(sb, 20, f(minY))
        pair(sb, 30, "0.0")
        pair(sb, 9, "\$EXTMAX")
        pair(sb, 10, f(maxX))
        pair(sb, 20, f(maxY))
        pair(sb, 30, "0.0")
        pair(sb, 0, "ENDSEC")

        // TABLES: LTYPE + LAYER
        pair(sb, 0, "SECTION")
        pair(sb, 2, "TABLES")
        pair(sb, 0, "TABLE")
        pair(sb, 2, "LTYPE")
        pair(sb, 70, "1")
        pair(sb, 0, "LTYPE")
        pair(sb, 2, "CONTINUOUS")
        pair(sb, 70, "0")
        pair(sb, 3, "Solid line")
        pair(sb, 72, "65")
        pair(sb, 73, "0")
        pair(sb, 40, "0.0")
        pair(sb, 0, "ENDTAB")

        val layerNames = ArrayList<String>()
        for (i in 0 until sketch.layerCount) {
            layerNames.add(dxfLayerName(sketch.layer(i).name, i))
        }
        pair(sb, 0, "TABLE")
        pair(sb, 2, "LAYER")
        pair(sb, 70, layerNames.size.toString())
        pair(sb, 0, "LAYER")
        pair(sb, 2, "0")
        pair(sb, 70, "0")
        pair(sb, 62, "7")
        pair(sb, 6, "CONTINUOUS")
        for (name in layerNames) {
            pair(sb, 0, "LAYER")
            pair(sb, 2, name)
            pair(sb, 70, "0")
            pair(sb, 62, "7")
            pair(sb, 6, "CONTINUOUS")
        }
        pair(sb, 0, "ENDTAB")
        pair(sb, 0, "ENDSEC")

        // TABLES: STYLE (خط النصوص)
        pair(sb, 0, "SECTION")
        pair(sb, 2, "TABLES")
        pair(sb, 0, "TABLE")
        pair(sb, 2, "STYLE")
        pair(sb, 70, "1")
        pair(sb, 0, "STYLE")
        pair(sb, 2, "STANDARD")
        pair(sb, 70, "0")
        pair(sb, 40, "0.0")
        pair(sb, 41, "1.0")
        pair(sb, 50, "0.0")
        pair(sb, 71, "0")
        pair(sb, 42, "2.5")
        pair(sb, 3, "txt")
        pair(sb, 4, "")
        pair(sb, 0, "ENDTAB")
        pair(sb, 0, "ENDSEC")

        // BLOCKS (فارغ)
        pair(sb, 0, "SECTION")
        pair(sb, 2, "BLOCKS")
        pair(sb, 0, "ENDSEC")

        // ENTITIES
        pair(sb, 0, "SECTION")
        pair(sb, 2, "ENTITIES")
        for (li in 0 until sketch.layerCount) {
            val layer = sketch.layer(li)
            if (!layer.visible) continue
            val layerName = layerNames[li]
            for (s in layer.strokes) {
                if (s.isEmpty) continue
                val aci = aciFor(s.color)
                val width = s.uniformWidth()
                if (s.points.size == 1) {
                    val p = s.points[0]
                    pair(sb, 0, "CIRCLE")
                    pair(sb, 8, layerName)
                    pair(sb, 62, aci.toString())
                    pair(sb, 10, f(p.x))
                    pair(sb, 20, f(-p.y))
                    pair(sb, 30, "0.0")
                    pair(sb, 40, f(max(0.5f, width / 2f)))
                    continue
                }
                for (i in 0 until s.points.size - 1) {
                    val a = s.points[i]
                    val b = s.points[i + 1]
                    if (a.x == b.x && a.y == b.y) continue
                    pair(sb, 0, "LINE")
                    pair(sb, 8, layerName)
                    pair(sb, 62, aci.toString())
                    pair(sb, 6, if (s.brush.kind == BrushKind.CROSSHATCH) "DASHED" else "CONTINUOUS")
                    pair(sb, 10, f(a.x))
                    pair(sb, 20, f(-a.y))
                    pair(sb, 30, "0.0")
                    pair(sb, 11, f(b.x))
                    pair(sb, 21, f(-b.y))
                    pair(sb, 31, "0.0")
                }
            }
            for (t in layer.texts) {
                pair(sb, 0, "TEXT")
                pair(sb, 8, layerName)
                pair(sb, 62, aciFor(t.color).toString())
                pair(sb, 10, f(t.x))
                pair(sb, 20, f(-t.y))
                pair(sb, 30, "0.0")
                pair(sb, 40, f(t.size))
                pair(sb, 1, dxfText(t.text))
                pair(sb, 50, f(t.rotation))
                pair(sb, 7, "STANDARD")
                pair(sb, 41, "0.85")
            }
        }
        pair(sb, 0, "ENDSEC")
        pair(sb, 0, "EOF")
        return sb.toString()
    }

    private fun pair(sb: StringBuilder, code: Int, value: String) {
        sb.append(code).append(NL).append(value).append(NL)
    }

    private fun f(v: Float): String = String.format(Locale.US, "%.4f", if (v == 0f) 0f else v)

    private fun computeBounds(sketch: Sketch): FloatArray? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        fun include(b: FloatArray?) {
            if (b == null) return
            if (b[0] < minX) minX = b[0]
            if (b[1] < minY) minY = b[1]
            if (b[2] > maxX) maxX = b[2]
            if (b[3] > maxY) maxY = b[3]
        }
        for (l in 0 until sketch.layerCount) {
            val layer = sketch.layer(l)
            if (!layer.visible) continue
            for (s in layer.strokes) include(s.bounds())
            for (t in layer.texts) include(t.bounds())
            for (img in layer.images) include(img.bounds())
        }
        if (minX > maxX) return null
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    private fun dxfLayerName(name: String, index: Int): String {
        val clean = name.replace(Regex("[<>/\\\\\":;?*|=`]"), " ").trim()
        return clean.ifEmpty { "Layer_${index + 1}" }
    }

    /** يحوّل النص إلى صيغة DXF: أحرف غير ASCII تصبح \\U+XXXX ودعم الأسطر المتعددة. */
    private fun dxfText(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            when {
                ch == '\n' -> sb.append("\\P")
                ch == '\r' -> {}
                ch.code in 32..126 -> sb.append(ch)
                else -> sb.append("\\U+").append(String.format(Locale.US, "%04X", ch.code))
            }
        }
        return sb.toString()
    }

    /** أقرب لون AutoCAD قياسي (ACI). */
    private fun aciFor(color: Int): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        val maxC = max(r, max(g, b))
        val minC = minOf(r, g, b)
        if (maxC < 60) return 7
        if (minC > 200) return 7
        if (maxC - minC < 40) return 8
        return when {
            r >= g && g >= b && (r - b) > 60 -> if (r > 200 && g > 140) 2 else 1
            g >= r && r >= b -> if (g > 150 && r > 120) 2 else 3
            g >= b && b >= r -> 4
            b >= g && g >= r -> if (b > 150 && r > 100) 6 else 5
            b >= r && r >= g -> 6
            r >= b && b >= g -> 6
            else -> 7
        }
    }
}
