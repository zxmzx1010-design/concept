package com.roploop.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

/** حفظ الصور والملفات في مخزن الجهاز العام. */
object ImageSaver {

    private const val FOLDER = "Roploop"

    fun savePng(context: Context, bmp: Bitmap): Boolean =
        saveBytes(context, "roploop_${System.currentTimeMillis()}.png", "image/png",
            bytesOf { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) })

    fun saveSvg(context: Context, svg: String): Boolean =
        saveBytes(context, "roploop_${System.currentTimeMillis()}.svg", "image/svg+xml",
            bytesOf { it.write(svg.toByteArray(Charsets.UTF_8)) })

    /** يحفظ نصاً خاماً كملف (تصدير/استيراد كتب). */
    fun saveText(context: Context, name: String, text: String): Boolean =
        saveBytes(context, name, "application/octet-stream",
            bytesOf { it.write(text.toByteArray(Charsets.UTF_8)) })

    private inline fun bytesOf(block: (java.io.OutputStream) -> Unit): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        block(baos)
        return baos.toByteArray()
    }

    /** يحفظ أي بيانات خام في التنزيلات/Roploop باسم ونوع محددين. */
    fun saveBytes(
        context: Context,
        name: String,
        mime: String,
        data: ByteArray
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        put(MediaStore.Downloads.RELATIVE_PATH, "Downloads/$FOLDER")
                    }
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: return false
                context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    ?: return false
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
                dir.mkdirs()
                val file = File(dir, FOLDER)
                file.mkdirs()
                val target = File(file, name)
                FileOutputStream(target).use { it.write(data) }
                context.sendBroadcast(
                    Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(target))
                )
                true
            }
        } catch (e: Exception) {
            false
        }
    }
}
