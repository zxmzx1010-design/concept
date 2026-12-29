package com.roploop.app.core

/**
 * كاتب ملفات PSD (Adobe Photoshop) مستقل وبسيط:
 * 8BPS / الإصدار 1 / RGB 8 بت / ثلاث قنوات / بيانات خام planar بلا ضغط.
 * يفتح في فوتوشوب وGIMP وKrita وProcreate كطبقة خلفية جاهزة للتعديل.
 */
object PsdWriter {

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
