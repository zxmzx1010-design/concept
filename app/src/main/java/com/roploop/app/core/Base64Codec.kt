package com.roploop.app.core

/**
 * ترميز Base64 مستقل (لا يعتمد على java.util.Base64 المتاح على أندرويد 8+ فقط
 * أو android.util.Base64 غير المتاح في اختبارات JVM).
 */
object Base64Codec {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE = IntArray(128) { -1 }.also { table ->
        for (i in ALPHABET.indices) table[ALPHABET[i].code] = i
    }

    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(ALPHABET[(triple ushr 18) and 63])
            sb.append(ALPHABET[(triple ushr 12) and 63])
            sb.append(if (i + 1 < bytes.size) ALPHABET[(triple ushr 6) and 63] else '=')
            sb.append(if (i + 2 < bytes.size) ALPHABET[triple and 63] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun encode(text: String): String = encode(text.toByteArray(Charsets.UTF_8))

    fun decode(text: String): ByteArray {
        val clean = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                ' ', '\n', '\r', '\t' -> {}
                else -> clean.append(ch)
            }
        }
        if (clean.length % 4 != 0) throw IllegalArgumentException("bad base64 length")
        if (clean.isEmpty()) return ByteArray(0)
        val out = java.io.ByteArrayOutputStream(clean.length / 4 * 3)
        var i = 0
        while (i < clean.length) {
            val c0 = clean[i]
            val c1 = clean[i + 1]
            val c2 = clean[i + 2]
            val c3 = clean[i + 3]
            val lastGroup = i + 4 == clean.length
            if (c0 == '=' || c1 == '=') throw IllegalArgumentException("bad base64 padding")
            val v0 = value(c0)
            val v1 = value(c1)
            val pad2 = c2 == '='
            val pad3 = c3 == '='
            if (pad2 && !pad3) throw IllegalArgumentException("bad base64 padding")
            if ((pad2 || pad3) && !lastGroup) throw IllegalArgumentException("bad base64 padding")
            if (pad2 && c3 != '=') throw IllegalArgumentException("bad base64 padding")
            val v2 = if (pad2) 0 else value(c2)
            val v3 = if (pad3) 0 else value(c3)
            val triple = (v0 shl 18) or (v1 shl 12) or (v2 shl 6) or v3
            out.write((triple ushr 16) and 0xFF)
            if (!pad2) out.write((triple ushr 8) and 0xFF)
            if (!pad3) out.write(triple and 0xFF)
            i += 4
        }
        return out.toByteArray()
    }

    fun decodeToString(text: String): String = decode(text).toString(Charsets.UTF_8)

    private fun value(ch: Char): Int {
        val code = ch.code
        if (code >= 128 || DECODE[code] < 0) throw IllegalArgumentException("bad base64 char")
        return DECODE[code]
    }
}
