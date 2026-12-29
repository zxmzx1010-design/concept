package com.roploop.app.core

import java.io.File
import java.util.Locale

/** ترتيب قائمة كتب الرسم. */
enum class BookSort { NEWEST, OLDEST, NAME_AZ, NAME_ZA }

/**
 * إدارة كتب الرسم: كل كتاب ملف .rop مستقل في مجلد sketchbooks.
 * كتب غير محدودة — عكسًا تطبيق Concepts المجاني.
 * يشمل: سلة محذوفات (Recently Deleted) مع استعادة وتنظيف تلقائي بعد 30 يوماً،
 * بحثاً بالاسم، وترتيباً متعدد الأنماط.
 */
object SketchbookStore {

    private const val PREFIX = "book_"
    private const val EXT = ".rop"
    const val TRASH_RETENTION_MS = 30L * 24 * 60 * 60 * 1000

    fun booksDir(baseDir: File): File =
        File(baseDir, "sketchbooks").apply { mkdirs() }

    fun trashDir(baseDir: File): File =
        File(baseDir, "trash").apply { mkdirs() }

    /** قائمة الكتب النشطة الأحدث أولاً. */
    fun list(baseDir: File): List<File> =
        booksDir(baseDir).listFiles { f -> f.isFile && f.name.endsWith(EXT) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /** قائمة الكتب مع بحث اختياري وترتيب. */
    fun list(baseDir: File, query: String?, sort: BookSort): List<File> {
        val q = query?.trim().orEmpty()
        val filtered = list(baseDir).filter { q.isEmpty() || nameOf(it).contains(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true) }
        return when (sort) {
            BookSort.NEWEST -> filtered.sortedByDescending { it.lastModified() }
            BookSort.OLDEST -> filtered.sortedBy { it.lastModified() }
            BookSort.NAME_AZ -> filtered.sortedBy { nameOf(it).lowercase(Locale.ROOT) }
            BookSort.NAME_ZA -> filtered.sortedByDescending { nameOf(it).lowercase(Locale.ROOT) }
        }
    }

    fun search(baseDir: File, query: String): List<File> = list(baseDir, query, BookSort.NEWEST)

    fun nameOf(file: File): String =
        file.name.removePrefix(PREFIX).removeSuffix(EXT).replace('_', ' ')

    fun create(baseDir: File, name: String): File {
        val file = uniqueFile(baseDir, name)
        file.writeText(SketchSerializer.serializeDocument(DocumentData(BackgroundStyle.DOTS, emptyList())))
        return file
    }

    fun load(file: File): Sketch {
        val data = SketchSerializer.parse(file.readText())
        return Sketch.fromDocument(data)
    }

    fun save(file: File, sketch: Sketch): Boolean = try {
        file.writeText(SketchSerializer.serialize(sketch))
        true
    } catch (e: Exception) {
        false
    }

    fun rename(baseDir: File, file: File, newName: String): File {
        val target = uniqueFile(baseDir, newName, ignore = file)
        file.copyTo(target, overwrite = true) // يرمي استثناء عند الفشل
        file.delete()
        return target
    }

    /** حذف مباشر نهائي (يبقى للاستخدام البرمجي والاختبارات القديمة). */
    fun delete(file: File): Boolean = file.delete()

    fun duplicate(baseDir: File, file: File): File {
        val target = uniqueFile(baseDir, nameOf(file))
        file.copyTo(target, overwrite = true) // يرمي استثناء عند الفشل
        return target
    }

    // ---------------- سلة المحذوفات (Recently Deleted) ----------------

    /** ينقل كتاباً إلى سلة المحذوفات (بدل الحذف النهائي). يرجع الملف الجديد أو null. */
    fun moveToTrash(baseDir: File, file: File): File? {
        if (!file.exists()) return null
        val dir = trashDir(baseDir)
        val stamp = System.currentTimeMillis()
        var target = File(dir, "${stamp}_${file.name}")
        var n = 2
        while (target.exists()) {
            target = File(dir, "${stamp}_${n}_${file.name}")
            n++
        }
        return try {
            file.copyTo(target, overwrite = false)
            file.delete()
            target
        } catch (e: Exception) {
            null
        }
    }

    /** ملفات سلة المحذوفات الأحدث أولاً. */
    fun listTrash(baseDir: File): List<File> =
        trashDir(baseDir).listFiles { f -> f.isFile && f.name.endsWith(EXT) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /** اسم العرض لملف في السلة (بلا بادئة الوقت). */
    fun trashDisplayName(file: File): String {
        val withoutStamp = file.name.substringAfter('_', file.name)
        // قد يكون هناك بادئة تصادم "2_" بعد الوقت
        val core = if (!withoutStamp.startsWith(PREFIX)) withoutStamp.substringAfter('_', withoutStamp) else withoutStamp
        return nameOf(File(core))
    }

    /** يستعيد ملفاً من السلة إلى مجلد الكتب (مع اسم فريد عند التصادم). */
    fun restore(baseDir: File, trashFile: File): File? {
        if (!trashFile.exists()) return null
        val display = trashDisplayName(trashFile)
        val target = uniqueFile(baseDir, display)
        return try {
            trashFile.copyTo(target, overwrite = false)
            trashFile.delete()
            target
        } catch (e: Exception) {
            null
        }
    }

    /** حذف نهائي لملف في السلة. */
    fun deleteForever(trashFile: File): Boolean = trashFile.delete()

    /** يحذف من السلة ما تجاوز عمره 30 يوماً. يرجع عدد المحذوف. */
    fun purgeTrash(baseDir: File, now: Long = System.currentTimeMillis(), maxAgeMs: Long = TRASH_RETENTION_MS): Int {
        var removed = 0
        val cutoff = now - maxAgeMs
        for (f in listTrash(baseDir)) {
            if (f.lastModified() <= cutoff) {
                if (f.delete()) removed++
            }
        }
        return removed
    }

    private fun uniqueFile(baseDir: File, name: String, ignore: File? = null): File {
        val clean = name.replace('|', ' ').replace('\n', ' ').trim().ifEmpty { "Untitled" }
        val slug = clean.replace(' ', '_')
        var candidate = File(booksDir(baseDir), "$PREFIX$slug$EXT")
        var n = 2
        while (candidate.exists() && candidate != ignore) {
            candidate = File(booksDir(baseDir), "$PREFIX${slug}_$n$EXT")
            n++
        }
        return candidate
    }
}
