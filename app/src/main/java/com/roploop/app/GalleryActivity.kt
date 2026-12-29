package com.roploop.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.roploop.app.core.BookSort
import com.roploop.app.core.SketchbookStore
import com.roploop.app.core.SketchSerializer
import com.roploop.app.core.StrokeTool
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * مكتبة كتب الرسم (الشاشة الرئيسية): شبكة مصغرات حية، بحث، ترتيب،
 * إنشاء/إعادة تسمية/تكرار/تصدير/نقل إلى المحذوفة مؤخراً (سلة تُفرَّغ بعد 30 يوماً)،
 * استيراد ملفات .rop وإعدادات. كل شيء محلي بلا أي اتصال بالشبكة.
 */
class GalleryActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var grid: GridView
    private lateinit var adapter: BookAdapter
    private lateinit var searchInput: EditText
    private lateinit var emptyView: View
    private lateinit var txtEmptyTitle: TextView
    private lateinit var txtEmptyHint: TextView
    private lateinit var btnEmptyNew: Button

    private var books: List<File> = emptyList()
    private var cols = 2
    private var pendingExportFile: File? = null
    private val countCache = HashMap<String, Int>()

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val thumbCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 10).toInt().coerceAtLeast(2048)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    companion object {
        private const val REQ_IMPORT_BOOK = 301
        private const val REQ_EXPORT_BOOK = 302
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_gallery)

        grid = findViewById(R.id.grid)
        searchInput = findViewById(R.id.searchInput)
        emptyView = findViewById(R.id.emptyView)
        txtEmptyTitle = findViewById(R.id.txtEmptyTitle)
        txtEmptyHint = findViewById(R.id.txtEmptyHint)
        btnEmptyNew = findViewById(R.id.btnEmptyNew)

        cols = computeColumns()
        grid.numColumns = cols
        adapter = BookAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ ->
            books.getOrNull(position)?.let { openEditor(it) }
        }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            books.getOrNull(position)?.let { showBookOptions(it) }
            true
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = loadBooks()
        })

        findViewById<ImageButton>(R.id.btnSort).setOnClickListener { showSortDialog() }
        findViewById<ImageButton>(R.id.btnTrash).setOnClickListener { showTrashDialog() }
        findViewById<ImageButton>(R.id.btnMore).setOnClickListener { showMoreMenu() }
        findViewById<Button>(R.id.btnNew).setOnClickListener { promptNewBook() }
        btnEmptyNew.setOnClickListener { promptNewBook() }

        showPreviousCrashIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        try {
            SketchbookStore.purgeTrash(filesDir)
            migrateLegacySketch()
        } catch (_: Exception) {
        }
        loadBooks()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
        main.removeCallbacksAndMessages(null)
    }

    private fun computeColumns(): Int {
        val metrics = resources.displayMetrics
        val widthDp = metrics.widthPixels / metrics.density
        return max(2, (widthDp / 176f).toInt().coerceAtMost(6))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun thumbPx(): Int =
        (176 * resources.displayMetrics.density).toInt().coerceIn(160, 520)

    // ---------------- القائمة والمصغرات ----------------

    private fun loadBooks() {
        val q = searchInput.text?.toString() ?: ""
        books = SketchbookStore.list(filesDir, q, prefs.bookSort)
        adapter.notifyDataSetChanged()
        val empty = books.isEmpty()
        grid.visibility = if (empty) View.GONE else View.VISIBLE
        emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            if (q.isNotBlank()) {
                txtEmptyTitle.setText(R.string.gallery_empty_search)
                txtEmptyHint.setText(R.string.gallery_empty_hint)
                btnEmptyNew.visibility = View.GONE
            } else {
                txtEmptyTitle.setText(R.string.gallery_empty)
                txtEmptyHint.setText(R.string.gallery_empty_hint)
                btnEmptyNew.visibility = View.VISIBLE
            }
        }
    }

    private fun countItems(file: File): Int {
        val key = file.absolutePath + "|" + file.lastModified() + "|" + file.length()
        countCache[key]?.let { return it }
        val count = try {
            val data = SketchSerializer.parse(file.readText())
            data.layers.sumOf { it.strokes.size + it.texts.size + it.images.size }
        } catch (e: Exception) {
            0
        }
        if (countCache.size > 400) countCache.clear()
        countCache[key] = count
        return count
    }

    private class Holder(val img: ImageView, val name: TextView, val meta: TextView)

    private inner class BookAdapter : BaseAdapter() {
        override fun getCount(): Int = books.size
        override fun getItem(position: Int): Any = books[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val file = books[position]
            val root: LinearLayout
            val holder: Holder
            if (convertView is LinearLayout && convertView.tag is Holder) {
                root = convertView
                holder = root.tag as Holder
            } else {
                root = LinearLayout(this@GalleryActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(8))
                }
                val img = ImageView(this@GalleryActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    clipToOutline = true
                }
                root.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
                val name = TextView(this@GalleryActivity).apply {
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textSize = 14f
                    setTextColor(getColor(R.color.panel_text))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(2), dp(6), dp(2), 0)
                }
                root.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                val meta = TextView(this@GalleryActivity).apply {
                    textSize = 11f
                    setTextColor(getColor(R.color.panel_subtext))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(2), dp(1), dp(2), 0)
                }
                root.addView(meta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                holder = Holder(img, name, meta)
                root.tag = holder
            }

            // بطاقة المصغّر بخلفية مستديرة
            val card = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(0xFFFFFFFF.toInt())
                setStroke(max(1, dp(1) / 2), 0x33888888)
            }
            holder.img.background = card

            val width = if (grid.width > 0) grid.width else resources.displayMetrics.widthPixels
            val cell = (width / cols - dp(12)).coerceAtLeast(dp(96))
            if (holder.img.layoutParams.height != cell) {
                val lp = holder.img.layoutParams
                lp.height = cell
                holder.img.layoutParams = lp
            }

            holder.name.text = SketchbookStore.nameOf(file)
            val items = countItems(file)
            val date = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
            holder.meta.text = date + " · " + getString(R.string.items_count, items)

            val size = thumbPx()
            val key = file.absolutePath + "|" + file.lastModified() + "|" + file.length() + "|" + size
            holder.img.tag = key
            val cached = thumbCache.get(key)
            if (cached != null) {
                holder.img.setImageBitmap(cached)
            } else {
                holder.img.setImageDrawable(null)
                val target = holder.img
                executor.execute {
                    val sketch = try {
                        SketchbookStore.load(file)
                    } catch (e: Exception) {
                        null
                    }
                    val bmp = StrokePainter.renderThumbnail(sketch, size)
                    main.post {
                        thumbCache.put(key, bmp)
                        if (target.tag == key) target.setImageBitmap(bmp)
                    }
                }
            }
            return root
        }
    }

    // ---------------- الإقلاع والترحيل ----------------

    private fun migrateLegacySketch() {
        val legacy = File(filesDir, "sketch.txt")
        if (!legacy.exists()) return
        if (SketchbookStore.list(filesDir).isEmpty()) {
            val f = SketchbookStore.create(filesDir, getString(R.string.untitled))
            legacy.copyTo(f, overwrite = true)
        }
        legacy.delete()
    }

    private fun showPreviousCrashIfNeeded() {
        try {
            val log = File(filesDir, RoploopApp.CRASH_LOG)
            if (log.exists()) {
                val first = log.readLines().firstOrNull { it.isNotBlank() }
                if (first != null) toast(getString(R.string.prev_crash, first))
                log.delete()
            }
        } catch (_: Exception) {
        }
    }

    // ---------------- فتح المحرر والإنشاء ----------------

    private fun openEditor(file: File) {
        prefs.lastBook = file.name
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_BOOK, file.absolutePath)
        )
    }

    private fun promptNewBook() {
        promptName(getString(R.string.new_book), getString(R.string.untitled)) { name ->
            val f = SketchbookStore.create(filesDir, name)
            toast(getString(R.string.book_created))
            loadBooks()
            openEditor(f)
        }
    }

    private fun promptName(title: String, initial: String, onOk: (String) -> Unit) {
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val input = EditText(this).apply {
            setText(initial)
            setSelection(initial.length)
            setPadding(pad, pad, pad, pad)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) onOk(name)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------- الترتيب والقوائم ----------------

    private fun showSortDialog() {
        val sorts = BookSort.values()
        val labels = sorts.map {
            when (it) {
                BookSort.NEWEST -> getString(R.string.sort_newest)
                BookSort.OLDEST -> getString(R.string.sort_oldest)
                BookSort.NAME_AZ -> getString(R.string.sort_az)
                BookSort.NAME_ZA -> getString(R.string.sort_za)
            }
        }.toTypedArray()
        val checked = sorts.indexOf(prefs.bookSort).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.sort_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.bookSort = sorts[which]
                dialog.dismiss()
                loadBooks()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showMoreMenu() {
        val items = arrayOf(
            getString(R.string.menu_import_file),
            getString(R.string.menu_settings),
            getString(R.string.menu_about)
        )
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> importBookFile()
                    1 -> SettingsDialog.show(this)
                    2 -> AboutDialog.show(this)
                }
            }
            .show()
    }

    private fun showBookOptions(file: File) {
        val options = arrayOf(
            getString(R.string.rename),
            getString(R.string.duplicate),
            getString(R.string.menu_export_file),
            getString(R.string.delete)
        )
        AlertDialog.Builder(this)
            .setTitle(SketchbookStore.nameOf(file))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> promptName(getString(R.string.rename), SketchbookStore.nameOf(file)) { newName ->
                        try {
                            SketchbookStore.rename(filesDir, file, newName)
                            toast(getString(R.string.book_renamed))
                            loadBooks()
                        } catch (e: Exception) {
                            toast(getString(R.string.export_failed))
                        }
                    }
                    1 -> try {
                        SketchbookStore.duplicate(filesDir, file)
                        toast(getString(R.string.book_duplicated))
                        loadBooks()
                    } catch (e: Exception) {
                        toast(getString(R.string.export_failed))
                    }
                    2 -> exportBookFile(file)
                    3 -> {
                        val moved = SketchbookStore.moveToTrash(filesDir, file)
                        toast(getString(if (moved != null) R.string.book_moved_trash else R.string.export_failed))
                        loadBooks()
                    }
                }
            }
            .show()
    }

    // ---------------- المحذوفة مؤخراً ----------------

    private fun showTrashDialog() {
        if (SketchbookStore.listTrash(filesDir).isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.trash_title)
                .setMessage(R.string.trash_empty)
                .setPositiveButton(R.string.ok, null)
                .show()
            return
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), 0)
        }
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        scroll.addView(rows)
        val dm0 = resources.displayMetrics
        val scrollHeight = min((dm0.heightPixels * 0.55f).toInt(), dp(420)).coerceAtLeast(dp(160))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, scrollHeight))

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.trash_title)
            .setView(root)
            .setNegativeButton(R.string.close, null)
            .setNeutralButton(R.string.trash_empty_action, null)
            .create()

        fun populate() {
            rows.removeAllViews()
            val items = SketchbookStore.listTrash(filesDir)
            if (items.isEmpty()) {
                if (dialog.isShowing) dialog.dismiss()
                loadBooks()
                return
            }
            val now = System.currentTimeMillis()
            for (f in items) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                row.addView(TextView(this).apply {
                    text = SketchbookStore.trashDisplayName(f)
                    textSize = 16f
                    setTextColor(getColor(R.color.panel_text))
                })
                val remaining = (SketchbookStore.TRASH_RETENTION_MS - (now - f.lastModified())).coerceAtLeast(0L)
                val days = ceil(remaining / 86400000.0).toInt().coerceAtLeast(0)
                row.addView(TextView(this).apply {
                    text = getString(R.string.trash_days_left, days)
                    textSize = 12f
                    setTextColor(getColor(R.color.panel_subtext))
                })
                val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                btns.addView(Button(this).apply {
                    text = getString(R.string.trash_restore)
                    textSize = 12f
                    isAllCaps = false
                    minWidth = 0
                    setOnClickListener {
                        val restored = SketchbookStore.restore(filesDir, f)
                        toast(getString(if (restored != null) R.string.trash_restored else R.string.export_failed))
                        loadBooks()
                        populate()
                    }
                })
                btns.addView(Button(this).apply {
                    text = getString(R.string.trash_delete_forever)
                    textSize = 12f
                    isAllCaps = false
                    minWidth = 0
                    setOnClickListener {
                        SketchbookStore.deleteForever(f)
                        toast(getString(R.string.trash_deleted))
                        loadBooks()
                        populate()
                    }
                })
                row.addView(btns)
                rows.addView(row)
            }
        }

        dialog.setOnShowListener {
            populate()
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                AlertDialog.Builder(this)
                    .setMessage(R.string.confirm_empty_trash)
                    .setPositiveButton(R.string.yes) { _, _ ->
                        for (f in SketchbookStore.listTrash(filesDir)) SketchbookStore.deleteForever(f)
                        toast(getString(R.string.trash_emptied))
                        loadBooks()
                        populate()
                    }
                    .setNegativeButton(R.string.no, null)
                    .show()
            }
        }
        dialog.show()
        val metrics = resources.displayMetrics
        dialog.window?.setLayout(
            (metrics.widthPixels * 0.9f).toInt(),
            (metrics.heightPixels * 0.75f).toInt()
        )
    }

    // ---------------- الاستيراد والتصدير ----------------

    private fun exportBookFile(file: File) {
        pendingExportFile = file
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "${SketchbookStore.nameOf(file)}.rop")
        }
        startActivityForResult(intent, REQ_EXPORT_BOOK)
    }

    private fun importBookFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_IMPORT_BOOK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT_BOOK -> {
                val file = pendingExportFile ?: return
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(file.readText().toByteArray(Charsets.UTF_8))
                    }
                    toast(getString(R.string.file_exported))
                } catch (e: Exception) {
                    toast(getString(R.string.export_failed))
                }
            }
            REQ_IMPORT_BOOK -> {
                try {
                    val text = contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: throw IllegalArgumentException("empty")
                    val doc = SketchSerializer.parse(text)
                    val f = SketchbookStore.create(filesDir, getString(R.string.untitled))
                    f.writeText(SketchSerializer.serializeDocument(doc))
                    toast(getString(R.string.file_imported))
                    loadBooks()
                    openEditor(f)
                } catch (e: Exception) {
                    toast(getString(R.string.import_failed))
                }
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
