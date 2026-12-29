package com.roploop.app.core

/**
 * تحويل المستند إلى نص وتحويله عكسياً — صيغة نصية بسيطة خفيفة بلا اعتماديات:
 *
 * ROPLOOP2
 * <BackgroundStyle>
 * <عدد الطبقات>
 * [@paper=<PaperStyle>]
 * [@paperColor=<لون>]            (فقط عندما يكون الورق CUSTOM)
 * [@artboard=<اسم base64>;<عرض>;<ارتفاع>]
 * لكل طبقة: <name>|<visible:0|1>|<strokeCount>[|<locked:0|1>|<textCount>|<imageCount>]
 * ثم أسطر الخطوط:
 * [@brush=<id>;<opacity>]        (فقط لفرشاة غير الافتراضية أو شفافية غير 1)
 * <Tool> <color long> <width> <عدد النقاط>
 * x,y,pressure x,y,pressure ...
 * ثم أسطر النصوص: @text=<size>;<color>;<x>;<y>;<rotation>;<bold>;<italic>;<opacity>;<base64text>
 * ثم أسطر الصور:  @image=<base64id>;<x>;<y>;<w>;<h>;<base64mime>;<opacity>;<base64data>
 *
 * الصيغة القديمة LOAHATI1 (إصدار التطبيق الأول) ما تزال تُقرأ للترقية.
 * المستندات القديمة تُحفظ بنفس المخرجات السابقة بايتاً ببايت (الأسطر الاختيارية لا تُكتب).
 */
object SketchSerializer {

    const val FORMAT = "ROPLOOP2"
    const val LEGACY_FORMAT = "LOAHATI1"

    private class LineReader(private val lines: List<String>) {
        private var index = 1 // تخطي سطر السحر
        fun next(): String {
            if (index >= lines.size) throw IllegalArgumentException("unexpected end of input")
            val line = lines[index].trim()
            index++
            if (line.isEmpty()) throw IllegalArgumentException("empty line")
            return line
        }

        fun hasMore(): Boolean {
            for (i in index until lines.size) {
                if (lines[i].trim().isNotEmpty()) return true
            }
            return false
        }
    }

    // ---------------- تحويل إلى نص ----------------

    fun serialize(sketch: Sketch): String = serializeDocument(
        DocumentData(
            background = sketch.background,
            layers = sketch.layersForSave(),
            paper = sketch.paper,
            paperColor = sketch.paperColor,
            artboard = sketch.artboard
        )
    )

    fun serializeDocument(data: DocumentData): String {
        val sb = StringBuilder()
        sb.append(FORMAT).append('\n')
        sb.append(data.background.name).append('\n')
        sb.append(data.layers.size).append('\n')
        if (data.paper != PaperStyle.WHITE) {
            sb.append("@paper=").append(data.paper.name).append('\n')
            if (data.paper == PaperStyle.CUSTOM) {
                sb.append("@paperColor=").append(data.paperColor.toLong()).append('\n')
            }
        }
        data.artboard?.let {
            sb.append("@artboard=").append(Base64Codec.encode(it.name))
                .append(';').append(it.width).append(';').append(it.height).append('\n')
        }
        for (layer in data.layers) {
            sb.append(sanitizeLayerName(layer.name)).append('|')
            sb.append(if (layer.visible) 1 else 0).append('|')
            sb.append(layer.strokes.size)
            val extended = layer.locked || layer.texts.isNotEmpty() || layer.images.isNotEmpty()
            if (extended) {
                sb.append('|').append(if (layer.locked) 1 else 0)
                sb.append('|').append(layer.texts.size)
                sb.append('|').append(layer.images.size)
            }
            sb.append('\n')
            for (s in layer.strokes) appendStroke(sb, s)
            for (t in layer.texts) appendText(sb, t)
            for (img in layer.images) appendImage(sb, img)
        }
        return sb.toString()
    }

    private fun appendStroke(sb: StringBuilder, s: Stroke) {
        if (s.brushId != BrushLibrary.DEFAULT_ID || s.opacity != 1f) {
            sb.append("@brush=").append(s.brushId).append(';').append(s.opacity).append('\n')
        }
        sb.append(s.tool.name).append(' ')
        sb.append(s.color.toLong()).append(' ')
        sb.append(s.baseWidth).append(' ')
        sb.append(s.points.size).append('\n')
        if (s.points.isNotEmpty()) {
            sb.append(s.points.joinToString(" ") { "${it.x},${it.y},${it.pressure}" })
            sb.append('\n')
        }
    }

    private fun appendText(sb: StringBuilder, t: TextItem) {
        sb.append("@text=")
            .append(t.size).append(';')
            .append(t.color.toLong()).append(';')
            .append(t.x).append(';')
            .append(t.y).append(';')
            .append(t.rotation).append(';')
            .append(if (t.bold) 1 else 0).append(';')
            .append(if (t.italic) 1 else 0).append(';')
            .append(t.opacity).append(';')
            .append(Base64Codec.encode(t.text)).append('\n')
    }

    private fun appendImage(sb: StringBuilder, img: ImageItem) {
        sb.append("@image=")
            .append(Base64Codec.encode(img.id)).append(';')
            .append(img.x).append(';')
            .append(img.y).append(';')
            .append(img.width).append(';')
            .append(img.height).append(';')
            .append(Base64Codec.encode(img.mime)).append(';')
            .append(img.opacity).append(';')
            .append(img.data).append('\n')
    }

    // ---------------- تحويل من نص ----------------

    /** يحلل النص (الصيغة الحالية أو القديمة). يرمي IllegalArgumentException عند أي خلل. */
    fun parse(text: String): DocumentData {
        val lines = text.split('\n')
        return when (lines.firstOrNull()?.trim()) {
            FORMAT -> parseV2(lines)
            LEGACY_FORMAT -> parseV1(lines)
            else -> throw IllegalArgumentException("bad magic/version")
        }
    }

    private fun parseV1(lines: List<String>): DocumentData {
        val r = LineReader(lines)
        val count = r.next().toIntOrNull() ?: throw IllegalArgumentException("bad stroke count")
        val strokes = readStrokes(r, count)
        return DocumentData(
            BackgroundStyle.DOTS,
            listOf(ParsedLayer("Layer 1", true, strokes))
        )
    }

    private fun parseV2(lines: List<String>): DocumentData {
        val r = LineReader(lines)
        val background = BackgroundStyle.fromName(r.next())
        val layerCount = r.next().toIntOrNull() ?: throw IllegalArgumentException("bad layer count")
        if (layerCount < 0) throw IllegalArgumentException("bad layer count")

        // أسطر ميتا اختيارية بعد عدد الطبقات
        var paper = PaperStyle.WHITE
        var paperColor = 0
        var artboard: Artboard? = null
        fun applyMeta(line: String) {
            when {
                line.startsWith("@paper=") -> {
                    paper = PaperStyle.fromName(line.removePrefix("@paper="))
                }
                line.startsWith("@paperColor=") -> {
                    paperColor = line.removePrefix("@paperColor=").toLongOrNull()?.toInt()
                        ?: throw IllegalArgumentException("bad paper color")
                }
                line.startsWith("@artboard=") -> {
                    val p = line.removePrefix("@artboard=").split(';')
                    if (p.size != 3) throw IllegalArgumentException("bad artboard")
                    val name = try {
                        Base64Codec.decodeToString(p[0])
                    } catch (e: IllegalArgumentException) {
                        throw IllegalArgumentException("bad artboard")
                    }
                    val w = p[1].toFloatOrNull() ?: throw IllegalArgumentException("bad artboard width")
                    val h = p[2].toFloatOrNull() ?: throw IllegalArgumentException("bad artboard height")
                    if (w <= 0f || h <= 0f) throw IllegalArgumentException("bad artboard size")
                    artboard = Artboard(name, w, h)
                }
                else -> throw IllegalArgumentException("bad layer header")
            }
        }

        if (layerCount == 0) {
            while (r.hasMore()) applyMeta(r.next())
            return DocumentData(background, emptyList(), paper, paperColor, artboard)
        }

        var layerFirst = r.next()
        while (layerFirst.startsWith("@paper=") || layerFirst.startsWith("@paperColor=") ||
            layerFirst.startsWith("@artboard=")
        ) {
            applyMeta(layerFirst)
            layerFirst = r.next()
        }

        val layers = ArrayList<ParsedLayer>(layerCount)
        var header: String? = layerFirst
        repeat(layerCount) {
            val h = header ?: r.next()
            header = null
            val parts = h.split('|')
            if (parts.size != 3 && parts.size != 6) throw IllegalArgumentException("bad layer header")
            val name = sanitizeLayerName(parts[0])
            val visible = when (parts[1]) {
                "1" -> true
                "0" -> false
                else -> throw IllegalArgumentException("bad visibility flag")
            }
            val strokeCount = parts[2].toIntOrNull() ?: throw IllegalArgumentException("bad stroke count")
            if (strokeCount < 0) throw IllegalArgumentException("bad stroke count")
            var locked = false
            var textCount = 0
            var imageCount = 0
            if (parts.size == 6) {
                locked = when (parts[3]) {
                    "1" -> true
                    "0" -> false
                    else -> throw IllegalArgumentException("bad lock flag")
                }
                textCount = parts[4].toIntOrNull() ?: throw IllegalArgumentException("bad text count")
                imageCount = parts[5].toIntOrNull() ?: throw IllegalArgumentException("bad image count")
                if (textCount < 0 || imageCount < 0) throw IllegalArgumentException("bad item count")
            }
            val strokes = readStrokes(r, strokeCount)
            val texts = readTexts(r, textCount)
            val images = readImages(r, imageCount)
            layers.add(ParsedLayer(name, visible, strokes, locked, texts, images))
        }
        return DocumentData(background, layers, paper, paperColor, artboard)
    }

    private fun readStrokes(r: LineReader, count: Int): List<Stroke> {
        val strokes = ArrayList<Stroke>(count)
        repeat(count) {
            var brushId = BrushLibrary.DEFAULT_ID
            var opacity = 1f
            var headerLine = r.next()
            if (headerLine.startsWith("@brush=")) {
                val bp = headerLine.removePrefix("@brush=").split(';')
                if (bp.size != 2 || bp[0].isEmpty()) throw IllegalArgumentException("bad brush line")
                brushId = bp[0]
                opacity = bp[1].toFloatOrNull() ?: throw IllegalArgumentException("bad brush opacity")
                if (opacity.isNaN() || opacity < 0f || opacity > 1f) {
                    throw IllegalArgumentException("bad brush opacity")
                }
                headerLine = r.next()
            }
            val sh = headerLine.split(' ')
            if (sh.size != 4) throw IllegalArgumentException("bad stroke header")
            val tool = try {
                StrokeTool.valueOf(sh[0])
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("bad tool: ${sh[0]}")
            }
            val color = sh[1].toLongOrNull()?.toInt()
                ?: throw IllegalArgumentException("bad color")
            val width = sh[2].toFloatOrNull()
                ?: throw IllegalArgumentException("bad width")
            val pointCount = sh[3].toIntOrNull()
                ?: throw IllegalArgumentException("bad point count")
            if (pointCount < 0) throw IllegalArgumentException("bad point count")

            val stroke = Stroke(tool, color, width, brushId = brushId, opacity = opacity)
            if (pointCount > 0) {
                val pts = r.next().split(' ')
                if (pts.size != pointCount) throw IllegalArgumentException("bad point count in line")
                for (part in pts) {
                    val xyz = part.split(',')
                    if (xyz.size != 3) throw IllegalArgumentException("bad point")
                    val x = xyz[0].toFloatOrNull() ?: throw IllegalArgumentException("bad x")
                    val y = xyz[1].toFloatOrNull() ?: throw IllegalArgumentException("bad y")
                    val pressure = xyz[2].toFloatOrNull() ?: throw IllegalArgumentException("bad pressure")
                    stroke.points.add(StrokePoint(x, y, pressure))
                }
            }
            strokes.add(stroke)
        }
        return strokes
    }

    private fun readTexts(r: LineReader, count: Int): List<TextItem> {
        if (count == 0) return emptyList()
        val out = ArrayList<TextItem>(count)
        repeat(count) {
            val line = r.next()
            if (!line.startsWith("@text=")) throw IllegalArgumentException("bad text line")
            val p = line.removePrefix("@text=").split(';')
            if (p.size != 9) throw IllegalArgumentException("bad text line")
            val size = p[0].toFloatOrNull() ?: throw IllegalArgumentException("bad text size")
            val color = p[1].toLongOrNull()?.toInt() ?: throw IllegalArgumentException("bad text color")
            val x = p[2].toFloatOrNull() ?: throw IllegalArgumentException("bad text x")
            val y = p[3].toFloatOrNull() ?: throw IllegalArgumentException("bad text y")
            val rotation = p[4].toFloatOrNull() ?: throw IllegalArgumentException("bad text rotation")
            val bold = when (p[5]) {
                "1" -> true
                "0" -> false
                else -> throw IllegalArgumentException("bad text bold")
            }
            val italic = when (p[6]) {
                "1" -> true
                "0" -> false
                else -> throw IllegalArgumentException("bad text italic")
            }
            val opacity = p[7].toFloatOrNull() ?: throw IllegalArgumentException("bad text opacity")
            val text = try {
                Base64Codec.decodeToString(p[8])
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("bad text payload")
            }
            out.add(TextItem(text, x, y, size, color, rotation, bold, italic, opacity))
        }
        return out
    }

    private fun readImages(r: LineReader, count: Int): List<ImageItem> {
        if (count == 0) return emptyList()
        val out = ArrayList<ImageItem>(count)
        repeat(count) {
            val line = r.next()
            if (!line.startsWith("@image=")) throw IllegalArgumentException("bad image line")
            val p = line.removePrefix("@image=").split(';')
            if (p.size != 8) throw IllegalArgumentException("bad image line")
            val id = try {
                Base64Codec.decodeToString(p[0])
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("bad image id")
            }
            val x = p[1].toFloatOrNull() ?: throw IllegalArgumentException("bad image x")
            val y = p[2].toFloatOrNull() ?: throw IllegalArgumentException("bad image y")
            val w = p[3].toFloatOrNull() ?: throw IllegalArgumentException("bad image width")
            val h = p[4].toFloatOrNull() ?: throw IllegalArgumentException("bad image height")
            val mime = try {
                Base64Codec.decodeToString(p[5])
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("bad image mime")
            }
            val opacity = p[6].toFloatOrNull() ?: throw IllegalArgumentException("bad image opacity")
            if (w <= 0f || h <= 0f) throw IllegalArgumentException("bad image size")
            out.add(ImageItem(id, x, y, w, h, p[7], mime.ifEmpty { "image/jpeg" }, opacity))
        }
        return out
    }

    /** أسماء الطبقات آمنة: بلا فواصل أسطر أو أنابيب. */
    private fun sanitizeLayerName(name: String): String {
        val clean = name.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim()
        return if (clean.isEmpty()) "Layer" else clean
    }
}

/** واجهة مساعدة داخل Sketch لتوليد بيانات الحفظ. */
internal fun Sketch.layersForSave(): List<ParsedLayer> {
    val out = ArrayList<ParsedLayer>(layerCount)
    for (i in 0 until layerCount) {
        val l = layer(i)
        out.add(
            ParsedLayer(
                l.name, l.visible, l.strokes.toList(), l.locked,
                l.texts.toList(), l.images.toList()
            )
        )
    }
    return out
}
