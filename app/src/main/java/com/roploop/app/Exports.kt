package com.roploop.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.roploop.app.core.DxfExporter
import com.roploop.app.core.PaperStyle
import com.roploop.app.core.PdfExporter
import com.roploop.app.core.PsdWriter
import com.roploop.app.core.Sketch
import com.roploop.app.core.SvgExporter
import com.roploop.app.core.SvgOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * محرك التصدير الخلفي: يعمل على نسخة مستقلة (Snapshot) من المستند في خيط
 * واحد متسلسل، ثم يحفظ الملف في مجلد التنزيلات/Roploop ويعيد النتيجة للواجهة.
 */
object Exports {

    const val NOTE_RASTER_FALLBACK = "raster_fallback"

    enum class Kind(val ext: String, val mime: String) {
        PNG1("png", "image/png"),
        PNG2("png", "image/png"),
        PNG4("png", "image/png"),
        PNG_TRANSPARENT("png", "image/png"),
        JPG("jpg", "image/jpeg"),
        PDF_VECTOR("pdf", "application/pdf"),
        PDF_RASTER("pdf", "application/pdf"),
        SVG("svg", "image/svg+xml"),
        SVG_TRANSPARENT("svg", "image/svg+xml"),
        DXF("dxf", "application/dxf"),
        PSD("psd", "image/vnd.adobe.photoshop")
    }

    val ALL: List<Kind> = listOf(
        Kind.PNG1, Kind.PNG2, Kind.PNG4, Kind.PNG_TRANSPARENT, Kind.JPG,
        Kind.PDF_VECTOR, Kind.PDF_RASTER, Kind.SVG, Kind.SVG_TRANSPARENT,
        Kind.DXF, Kind.PSD
    )

    data class Result(val ok: Boolean, val fileName: String, val note: String? = null)

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)

    fun isBusy(): Boolean = busy.get()

    fun export(
        context: Context,
        sketch: Sketch,
        kind: Kind,
        baseName: String,
        onDone: (Result) -> Unit
    ) {
        if (!busy.compareAndSet(false, true)) {
            onDone(Result(false, ""))
            return
        }
        val app = context.applicationContext
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${safeName(baseName)}_$stamp.${kind.ext}"
        executor.execute {
            var res = Result(false, fileName)
            try {
                val (bytes, note) = build(sketch, kind)
                val ok = bytes != null && ImageSaver.saveBytes(app, fileName, kind.mime, bytes)
                res = Result(ok, fileName, note)
            } catch (t: Throwable) {
                res = Result(false, fileName)
            } finally {
                busy.set(false)
            }
            main.post { onDone(res) }
        }
    }

    private fun build(sketch: Sketch, kind: Kind): Pair<ByteArray?, String?> {
        if (!sketch.hasVisibleContent()) return Pair(null, null)
        return when (kind) {
            Kind.PNG1 -> Pair(renderPng(sketch, 1f, false, 8192), null)
            Kind.PNG2 -> Pair(renderPng(sketch, 2f, false, 8192), null)
            Kind.PNG4 -> Pair(renderPng(sketch, 4f, false, 6000), null)
            Kind.PNG_TRANSPARENT -> Pair(renderPng(sketch, 2f, true, 8192), null)
            Kind.JPG -> Pair(renderJpeg(sketch, 2f, 95), null)
            Kind.PDF_VECTOR -> {
                val hasEmbedded = sketch.allImages().any { it.data.isNotEmpty() }
                if (hasEmbedded) Pair(rasterPdf(sketch), NOTE_RASTER_FALLBACK)
                else Pair(PdfExporter.exportVector(sketch), null)
            }
            Kind.PDF_RASTER -> Pair(rasterPdf(sketch), null)
            Kind.SVG -> Pair(
                SvgExporter.export(sketch, SvgOptions(scale = 1f, transparent = false)).toByteArray(Charsets.UTF_8),
                null
            )
            Kind.SVG_TRANSPARENT -> Pair(
                SvgExporter.export(sketch, SvgOptions(scale = 1f, transparent = true)).toByteArray(Charsets.UTF_8),
                null
            )
            Kind.DXF -> Pair(DxfExporter.export(sketch).toByteArray(Charsets.UTF_8), null)
            Kind.PSD -> Pair(psd(sketch), null)
        }
    }

    private fun renderPng(sketch: Sketch, scale: Float, transparent: Boolean, maxDim: Int): ByteArray? {
        val bmp = StrokePainter.renderSketch(sketch, scale, transparent, maxDim) ?: return null
        return try {
            StrokePainter.encodePng(bmp)
        } finally {
            bmp.recycle()
        }
    }

    private fun renderJpeg(sketch: Sketch, scale: Float, quality: Int): ByteArray? {
        val bmp = StrokePainter.renderSketch(sketch, scale, false, 6000) ?: return null
        return try {
            StrokePainter.encodeJpeg(bmp, quality)
        } finally {
            bmp.recycle()
        }
    }

    /** PDF نقطي كامل الدقة يطابق اللوحة تماماً (عربي، فرش، صور). */
    private fun rasterPdf(sketch: Sketch): ByteArray? {
        val bmp = StrokePainter.renderSketch(sketch, 2f, false, 4096) ?: return null
        return try {
            val jpeg = StrokePainter.encodeJpeg(bmp, 95)
            PdfExporter.exportJpeg(jpeg, bmp.width, bmp.height, "roploop-raster")
        } finally {
            bmp.recycle()
        }
    }

    /**
     * PSD متعدد الطبقات: الصورة المسطحة (RGB) + طبقة خلفية بلون الورق (إلا للورق الشفاف)
     * + طبقة لكل طبقة رسم باسمها وظهورها. تُحسب الحدود من جميع الطبقات (حتى المخفية)
     * حتى تتطابق أبعاد الطبقات مع بعضها ومع الصورة المسطحة.
     */
    private fun psd(sketch: Sketch): ByteArray? {
        val bmp = StrokePainter.renderSketch(sketch, 1f, false, 2048, includeHiddenBounds = true) ?: return null
        try {
            val w = bmp.width
            val h = bmp.height
            val composite = IntArray(w * h)
            bmp.getPixels(composite, 0, w, 0, 0, w, h)
            val layers = ArrayList<PsdWriter.Layer>()
            if (sketch.paper != PaperStyle.TRANSPARENT) {
                val bg = sketch.paper.color(sketch.paperColor) or 0xFF000000.toInt()
                layers.add(PsdWriter.Layer("Background", IntArray(w * h) { bg }, true))
            }
            for (i in 0 until sketch.layerCount) {
                val l = sketch.layer(i)
                if (l.isEmpty) continue
                val lb = StrokePainter.renderSketch(
                    sketch, 1f, true, 2048, onlyLayer = i, includeHiddenBounds = true
                ) ?: continue
                try {
                    if (lb.width != w || lb.height != h) continue
                    val pixels = IntArray(w * h)
                    lb.getPixels(pixels, 0, w, 0, 0, w, h)
                    layers.add(PsdWriter.Layer(l.name, pixels, l.visible))
                } finally {
                    lb.recycle()
                }
            }
            return PsdWriter.writeLayers(w, h, composite, layers)
        } finally {
            bmp.recycle()
        }
    }

    private fun safeName(name: String): String {
        val cleaned = name.trim().replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_')
        val cut = if (cleaned.length > 40) cleaned.substring(0, 40) else cleaned
        return cut.ifEmpty { "sketch" }
    }
}
