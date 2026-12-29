package com.roploop.app.core

import java.io.ByteArrayOutputStream

/**
 * كاتب ملفات PSD (Adobe Photoshop) مستقل وبسيط:
 * 8BPS / الإصدار 1 / RGB 8 بت / ثلاث قنوات / بيانات خام planar بلا ضغط.
 * يفتح في فوتوشوب وGIMP وKrita وProcreate كطبقة خلفية جاهزة للتعديل.
 *
 * يدعم أيضاً ملفات متعددة الطبقات عبر [writeLayers]: لكل طبقة اسمها وظهورها
 * وقنوات Alpha/R/G/B مقصوصة على مستطيل محتواها غير الشفاف.
 */
object PsdWriter {

    /** طبقة في ملف PSD متعدد الطبقات: الاسم + بكسل ARGB بأبعاد الصورة كاملة + حالة الظهور. */
    class Layer(val name: String, val argb: IntArray, val visible: Boolean = true)

    fun writeRgb(interleaved: ByteArray, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0) { "bad image size" }
        require(interleaved.size >= width * height * 3) { "pixel buffer too small" }
        val pixels = width * height
        val out = ByteArray(26 + 4 + 4 + 4 + 2 + pixels * 3)
        var o = 0
        // Header: 26 بايت
        out[o++] = '8'.code.toByte(); out[o++] = 'B'.code.toByte()
        out[o++] = 'P'.code.toByte(); out[o++] = 'S'.code.toByte()
        o = putShort(out, o, 1)          // version
        o += 6                            // reserved (أصفار)
        o = putShort(out, o, 3)          // channels (RGB)
        o = putInt(out, o, height)
        o = putInt(out, o, width)
        o = putShort(out, o, 8)          // depth
        o = putShort(out, o, 3)          // color mode = RGB
        o = putInt(out, o, 0)            // color mode data length
        o = putInt(out, o, 0)            // image resources length
        o = putInt(out, o, 0)            // layer and mask info length
        o = putShort(out, o, 0)          // compression = raw
        // البيانات المستوية: R ثم G ثم B
        for (c in 0..2) {
            var i = c
            val end = pixels * 3
            while (i < end) {
                out[o++] = interleaved[i]
                i += 3
            }
        }
        return out
    }

    /** من مصفوفة ARGB (كما تُنتجها Bitmap.getPixels) إلى ملف PSD. */
    fun writeArgb(argb: IntArray, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0) { "bad image size" }
        require(argb.size >= width * height) { "pixel buffer too small" }
        val rgb = ByteArray(width * height * 3)
        var j = 0
        for (p in argb) {
            rgb[j++] = ((p shr 16) and 0xFF).toByte()
            rgb[j++] = ((p shr 8) and 0xFF).toByte()
            rgb[j++] = (p and 0xFF).toByte()
        }
        return writeRgb(rgb, width, height)
    }

    /**
     * ملف PSD متعدد الطبقات:
     * - [layers] مرتبة من الأسفل إلى الأعلى (الطبقة 0 أسفل الجميع).
     * - [compositeArgb] الصورة المسطحة النهائية (RGB بلا شفافية) التي تعرضها العارضات البسيطة.
     * - قنوات كل طبقة بالترتيب: Alpha(-1) ثم R(0) ثم G(1) ثم B(2)، بضغط خام (0)،
     *   ومقصوصة على مستطيل المحتوى غير الشفاف لكل طبقة (أو مستطيل صفري لطبقة فارغة).
     */
    fun writeLayers(width: Int, height: Int, compositeArgb: IntArray, layers: List<Layer>): ByteArray {
        require(width > 0 && height > 0) { "bad image size" }
        val pixels = width * height
        require(compositeArgb.size >= pixels) { "pixel buffer too small" }
        for (l in layers) require(l.argb.size >= pixels) { "layer buffer too small" }

        // مستطيل المحتوى غير الشفاف لكل طبقة
        val lefts = IntArray(layers.size)
        val tops = IntArray(layers.size)
        val rights = IntArray(layers.size)
        val bottoms = IntArray(layers.size)
        for ((i, layer) in layers.withIndex()) {
            var lx = width
            var ty = height
            var rx = -1
            var by = -1
            for (y in 0 until height) {
                val row = y * width
                for (x in 0 until width) {
                    if ((layer.argb[row + x] ushr 24) != 0) {
                        if (x < lx) lx = x
                        if (x > rx) rx = x
                        if (y < ty) ty = y
                        if (y > by) by = y
                    }
                }
            }
            if (rx < 0) {
                lefts[i] = 0; tops[i] = 0; rights[i] = 0; bottoms[i] = 0
            } else {
                lefts[i] = lx; tops[i] = ty; rights[i] = rx + 1; bottoms[i] = by + 1
            }
        }

        val records = ByteArrayOutputStream()
        val channelData = ByteArrayOutputStream()
        val channelIds = intArrayOf(-1, 0, 1, 2) // Alpha ثم R ثم G ثم B
        for ((i, layer) in layers.withIndex()) {
            val l = lefts[i]
            val t = tops[i]
            val r = rights[i]
            val b = bottoms[i]
            val lw = r - l
            val lh = b - t
            val raw = lw * lh
            val rawPadded = raw + (raw and 1)          // القنوات تُحشى لعدد زوجي من البايتات
            val channelLen = 2 + rawPadded             // بايتا الضغط + البيانات
            // سجل الطبقة: المستطيل (top, left, bottom, right)
            putInt(records, t); putInt(records, l); putInt(records, b); putInt(records, r)
            putShort(records, 4)                       // عدد القنوات
            for (id in channelIds) {
                putShort(records, id and 0xFFFF)       // ‎-1 → 0xFFFF
                putInt(records, channelLen)
            }
            putAscii(records, "8BIM")
            putAscii(records, "norm")
            records.write(255)                         // opacity
            records.write(0)                           // clipping
            records.write(if (layer.visible) 0 else 0x02) // flags: 0x02 = مخفية
            records.write(0)                           // filler
            val pascal = pascalName(layer.name)
            val luni = luniBlock(layer.name)
            putInt(records, 4 + 4 + pascal.size + luni.size) // extra data length
            putInt(records, 0)                         // mask data length
            putInt(records, 0)                         // blending ranges length
            records.write(pascal)
            records.write(luni)
            // بيانات القنوات: Alpha ثم R ثم G ثم B
            for (id in channelIds) {
                putShort(channelData, 0)               // compression = raw
                for (y in t until b) {
                    val row = y * width
                    for (x in l until r) {
                        val p = layer.argb[row + x]
                        val v = when (id) {
                            -1 -> (p ushr 24) and 0xFF
                            0 -> (p ushr 16) and 0xFF
                            1 -> (p ushr 8) and 0xFF
                            else -> p and 0xFF
                        }
                        channelData.write(v)
                    }
                }
                if ((raw and 1) != 0) channelData.write(0) // حشو فردي
            }
        }

        val layerInfo = ByteArrayOutputStream()
        putShort(layerInfo, layers.size)               // layer count (موجب)
        records.writeTo(layerInfo)
        channelData.writeTo(layerInfo)
        if ((layerInfo.size() and 1) != 0) layerInfo.write(0)

        val out = ByteArrayOutputStream()
        // الترويسة (26 بايت)
        putAscii(out, "8BPS")
        putShort(out, 1)                               // version
        for (i in 0 until 6) out.write(0)              // reserved
        putShort(out, 3)                               // channels: RGB للصورة المسطحة
        putInt(out, height)
        putInt(out, width)
        putShort(out, 8)                               // depth
        putShort(out, 3)                               // color mode = RGB
        putInt(out, 0)                                 // color mode data length
        putInt(out, 0)                                 // image resources length
        // قسم الطبقات والقناع
        putInt(out, 4 + layerInfo.size() + 4)          // layer and mask info length
        putInt(out, layerInfo.size())                  // layer info length
        layerInfo.writeTo(out)
        putInt(out, 0)                                 // global layer mask info length
        // الصورة المسطحة (RGB planar خام)
        putShort(out, 0)                               // compression = raw
        for (c in 0..2) {
            val shift = 16 - c * 8
            for (i in 0 until pixels) out.write((compositeArgb[i] ushr shift) and 0xFF)
        }
        return out.toByteArray()
    }

    // اسم الطبقة بصيغة Pascal (ASCII فقط) محشو لمضاعفات 4 بايت
    private fun pascalName(name: String): ByteArray {
        val chars = name.map { ch -> if (ch.code in 32..126) ch else '?' }.joinToString("").take(255)
        val data = chars.toByteArray(Charsets.US_ASCII)
        val padded = (1 + data.size + 3) and 3.inv()
        val out = ByteArray(padded)
        out[0] = data.size.toByte()
        System.arraycopy(data, 0, out, 1, data.size)
        return out
    }

    // كتلة الاسم الموحّد 'luni' (UTF-16BE) لدعم الأسماء العربية وغير اللاتينية في فوتوشوب
    private fun luniBlock(name: String): ByteArray {
        val utf16 = name.toByteArray(Charsets.UTF_16BE)
        val dataLen = 4 + utf16.size
        val out = ByteArray(12 + dataLen) // 4 توقيع + 4 مفتاح + 4 طول + البيانات
        var o = 0
        for (ch in "8BIMluni") out[o++] = ch.code.toByte()
        o = putInt(out, o, dataLen)
        o = putInt(out, o, name.length)
        System.arraycopy(utf16, 0, out, o, utf16.size)
        return out
    }

    private fun putShort(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun putInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun putAscii(out: ByteArrayOutputStream, s: String) {
        for (ch in s) out.write(ch.code and 0xFF)
    }

    private fun putShort(out: ByteArray, offset: Int, v: Int): Int {
        out[offset] = ((v ushr 8) and 0xFF).toByte()
        out[offset + 1] = (v and 0xFF).toByte()
        return offset + 2
    }

    private fun putInt(out: ByteArray, offset: Int, v: Int): Int {
        out[offset] = ((v ushr 24) and 0xFF).toByte()
        out[offset + 1] = ((v ushr 16) and 0xFF).toByte()
        out[offset + 2] = ((v ushr 8) and 0xFF).toByte()
        out[offset + 3] = (v and 0xFF).toByte()
        return offset + 4
    }
}
