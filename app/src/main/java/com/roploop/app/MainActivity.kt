package com.roploop.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.roploop.app.core.Artboard
import com.roploop.app.core.Artboards
import com.roploop.app.core.Base64Codec
import com.roploop.app.core.BackgroundStyle
import com.roploop.app.core.BrushLibrary
import com.roploop.app.core.ColorMath
import com.roploop.app.core.DocumentData
import com.roploop.app.core.ImageItem
import com.roploop.app.core.PaperStyle
import com.roploop.app.core.RoploopClipboard
import com.roploop.app.core.ShapeGuide
import com.roploop.app.core.SketchbookStore
import com.roploop.app.core.SketchSerializer
import com.roploop.app.core.StrokeTool
import com.roploop.app.core.Symmetry
import com.roploop.app.core.TextItem
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * محرر الرسم (v4): لوحة لانهائية بفرش متعددة (14 حزمة / 182 فرشاة)، أدلة أشكال،
 * شبكات وورق وإطار عمل، طبقات كاملة، تحديد مستطيل/حر مع حافظة، نصوص عربية،
 * استيراد صور، وتصدير إلى 11 صيغة (PNG/JPG/PDF/SVG/DXF/PSD).
 */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var canvasView: DrawingView
    private lateinit var drawerPanel: View
    private lateinit var drawerScrim: View
    private var drawerHiddenX = 0f
    private lateinit var optionsPanel: LinearLayout
    private lateinit var colorPanel: LinearLayout
    private lateinit var colorWheel: ColorWheelView
    private lateinit var btnUndo: ImageButton
    private lateinit var btnRedo: ImageButton
    private lateinit var imgToolChip: ImageView
    private lateinit var txtToolChip: TextView
    private lateinit var colorChip: View
    private lateinit var hexLabel: TextView
    private lateinit var txtZoom: TextView
    private lateinit var txtTitle: TextView
    private lateinit var txtDrawerSub: TextView
    private lateinit var sizeRow: LinearLayout
    private lateinit var opacityRow: LinearLayout
    private lateinit var smoothingRow: LinearLayout
    private lateinit var symmetryRow: LinearLayout
    private lateinit var shapeRow: LinearLayout
    private lateinit var selectRow: LinearLayout
    private lateinit var sizeBar: SeekBar
    private lateinit var opacityBar: SeekBar
    private lateinit var smoothingBar: SeekBar
    private lateinit var brightnessBar: SeekBar
    private lateinit var wheelPresetsRow: LinearLayout
    private lateinit var chkAuto: CheckBox
    private lateinit var btnSelPaste: Button
    private lateinit var btnSelEdit: Button
    private lateinit var btnSelLasso: Button
    private lateinit var btnEyedropper: Button

    private val toolButtons = LinkedHashMap<StrokeTool, ImageButton>()
    private val symButtons = LinkedHashMap<Symmetry.Mode, Button>()
    private val shapeButtons = LinkedHashMap<ShapeGuide, Button>()
    private val presetSwatches = ArrayList<View>()
    private val selButtons = ArrayList<Button>()

    private var currentBook: File? = null
    private var pendingExportFile: File? = null
    private var pendingStorageExport: Exports.Kind? = null
    private var currentTool: StrokeTool = StrokeTool.PEN
    private var optionsOpen = false
    private var colorPanelOpen = false

    private val versionName: String by lazy {
        try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "4.0"
        } catch (e: Exception) {
            "4.0"
        }
    }

    companion object {
        const val EXTRA_BOOK = "book_path"
        private val PALETTE = intArrayOf(
            0xFF212121.toInt(), // أسود
            0xFF757575.toInt(), // رمادي
            0xFFB71C1C.toInt(), // أحمر
            0xFFE64A19.toInt(), // برتقالي محروق
            0xFFF57C00.toInt(), // برتقالي
            0xFFFBC02D.toInt(), // أصفر
            0xFF689F38.toInt(), // أخضر فاتح
            0xFF388E3C.toInt(), // أخضر
            0xFF00897B.toInt(), // تركوازي
            0xFF0288D1.toInt(), // أزرق
            0xFF303F9F.toInt(), // نيلي
            0xFF7B1FA2.toInt(), // بنفسجي
            0xFFC2185B.toInt(), // وردي
            0xFF5D4037.toInt(), // بني
            0xFF00BFA5.toInt(), // فيروزي
            0xFF9E9E9E.toInt()  // رمادي فاتح
        )
        private const val SELECTED = 0xFF1E88E5.toInt()
        private const val REQ_EXPORT_BOOK = 101
        private const val REQ_IMPORT_BOOK = 102
        private const val REQ_IMPORT_IMAGE = 103
        private const val REQ_PERM_STORAGE = 104
    }

    private val dpDensity: Float get() = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * dpDensity).toInt()

    private val selectableBorderlessRes: Int by lazy {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
        tv.resourceId
    }

    private fun roundedBg(color: Int, radiusDp: Float = 8f, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = radiusDp * dpDensity
            setColor(color)
            if (strokeColor != null) setStroke(max(1, dp(1)), strokeColor)
        }

    // ---------------- دورة الحياة ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_main)
        bindViews()
        buildWheelPresets()
        setupListeners()
        setupToolButtons()
        restoreToolState()
        applySettings()
        startup()
        updateHistoryButtons()
        updateSelectionButtons()
    }

    override fun onPause() {
        super.onPause()
        saveCurrentBook()
        saveToolState()
    }

    private fun bindViews() {
        canvasView = findViewById(R.id.canvas)
        drawerPanel = findViewById(R.id.drawerPanel)
        drawerScrim = findViewById(R.id.drawerScrim)
        optionsPanel = findViewById(R.id.optionsPanel)
        colorPanel = findViewById(R.id.colorPanel)
        colorWheel = findViewById(R.id.colorWheel)
        btnUndo = findViewById(R.id.btnUndo)
        btnRedo = findViewById(R.id.btnRedo)
        imgToolChip = findViewById(R.id.imgToolChip)
        txtToolChip = findViewById(R.id.txtToolChip)
        colorChip = findViewById(R.id.colorChip)
        hexLabel = findViewById(R.id.hexLabel)
        txtZoom = findViewById(R.id.txtZoom)
        txtTitle = findViewById(R.id.txtTitle)
        txtDrawerSub = findViewById(R.id.txtDrawerSub)
        sizeRow = findViewById(R.id.sizeRow)
        opacityRow = findViewById(R.id.opacityRow)
        smoothingRow = findViewById(R.id.smoothingRow)
        symmetryRow = findViewById(R.id.symmetryRow)
        shapeRow = findViewById(R.id.shapeRow)
        selectRow = findViewById(R.id.selectRow)
        sizeBar = findViewById(R.id.sizeBar)
        opacityBar = findViewById(R.id.opacityBar)
        smoothingBar = findViewById(R.id.smoothingBar)
        brightnessBar = findViewById(R.id.brightnessBar)
        wheelPresetsRow = findViewById(R.id.wheelPresetsRow)
        chkAuto = findViewById(R.id.chkAuto)
        btnSelPaste = findViewById(R.id.btnSelPaste)
        btnSelEdit = findViewById(R.id.btnSelEdit)
        btnSelLasso = findViewById(R.id.btnSelLasso)
        btnEyedropper = findViewById(R.id.btnEyedropper)
    }

    // ---------------- الربط والإقلاع ----------------

    private fun setupListeners() {
        btnUndo.setOnClickListener { canvasView.undo() }
        btnRedo.setOnClickListener { canvasView.redo() }
        colorChip.setOnClickListener { toggleColorPanel() }
        txtZoom.setOnClickListener { showViewDialog() }
        canvasView.onColorPicked = { picked ->
            applyColor(picked)
            toast(getString(R.string.color_picked) + ": " + ColorMath.toHex(picked))
        }
        btnEyedropper.setOnClickListener { startEyedropper() }
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            saveCurrentBook()
            finish()
        }
        findViewById<ImageButton>(R.id.btnLayers).setOnClickListener { showLayersDialog() }
        findViewById<ImageButton>(R.id.btnExport).setOnClickListener { showExportDialog() }
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener { openMenu() }
        drawerScrim.setOnClickListener { closeMenu() }

        // الرصيف: شريحة الأداة الحالية (فرشاة)
        findViewById<View>(R.id.btnToolChip).setOnClickListener {
            if (currentTool == StrokeTool.PEN) toggleOptions() else selectTool(StrokeTool.PEN)
        }
        toolButtons[StrokeTool.HIGHLIGHTER] = findViewById(R.id.btnHighlighter)
        toolButtons[StrokeTool.ERASER] = findViewById(R.id.btnEraser)
        toolButtons[StrokeTool.TEXT] = findViewById(R.id.btnText)
        toolButtons[StrokeTool.SELECT] = findViewById(R.id.btnSelectTool)
        for ((tool, button) in toolButtons) {
            button.setOnClickListener { selectTool(tool) }
        }

        // لوحة الخيارات
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = applySizeBar()
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        opacityBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = applyOpacity()
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        smoothingBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = applySmoothing()
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        brightnessBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                applyColor(colorWheel.recolor(progress / 100f))
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        colorWheel.onColorChanged = { color -> applyColor(color) }

        symButtons[Symmetry.Mode.NONE] = findViewById(R.id.symNone)
        symButtons[Symmetry.Mode.VERTICAL] = findViewById(R.id.symVertical)
        symButtons[Symmetry.Mode.HORIZONTAL] = findViewById(R.id.symHorizontal)
        symButtons[Symmetry.Mode.BOTH] = findViewById(R.id.symBoth)
        for ((mode, button) in symButtons) {
            button.setOnClickListener { setSymmetry(mode) }
        }
        chkAuto.setOnCheckedChangeListener { _, checked -> canvasView.autoShape = checked }

        shapeButtons[ShapeGuide.FREEHAND] = findViewById(R.id.shapeFree)
        shapeButtons[ShapeGuide.LINE] = findViewById(R.id.shapeLine)
        shapeButtons[ShapeGuide.RECTANGLE] = findViewById(R.id.shapeRect)
        shapeButtons[ShapeGuide.ELLIPSE] = findViewById(R.id.shapeEllipse)
        shapeButtons[ShapeGuide.ARC] = findViewById(R.id.shapeArc)
        shapeButtons[ShapeGuide.ANGLE] = findViewById(R.id.shapeAngle)
        for ((guide, button) in shapeButtons) {
            button.setOnClickListener { setShapeGuide(guide) }
        }

        // أزرار التحديد
        selButtons.add(findViewById(R.id.btnSelDuplicate))
        selButtons.add(findViewById(R.id.btnSelCopy))
        selButtons.add(findViewById(R.id.btnSelCut))
        selButtons.add(findViewById(R.id.btnSelFlipH))
        selButtons.add(findViewById(R.id.btnSelFlipV))
        selButtons.add(findViewById(R.id.btnSelNone))
        selButtons.add(findViewById(R.id.btnSelDelete))

        btnSelLasso.setOnClickListener {
            canvasView.lassoMode = !canvasView.lassoMode
            updateLassoVisual()
            toast(getString(if (canvasView.lassoMode) R.string.lasso_on else R.string.lasso_off))
        }
        findViewById<Button>(R.id.btnSelDuplicate).setOnClickListener {
            if (canvasView.sketch.duplicateSelection() > 0) onSketchEdited(true)
            else toast(getString(R.string.nothing_selected))
        }
        findViewById<Button>(R.id.btnSelCopy).setOnClickListener {
            if (canvasView.sketch.copySelection() > 0) {
                toast(getString(R.string.copied))
                updateSelectionButtons()
            } else toast(getString(R.string.nothing_selected))
        }
        findViewById<Button>(R.id.btnSelCut).setOnClickListener {
            if (canvasView.sketch.cutSelection() > 0) {
                onSketchEdited(true)
                toast(getString(R.string.cut_done))
            } else toast(getString(R.string.nothing_selected))
        }
        btnSelPaste.setOnClickListener {
            if (canvasView.sketch.pasteClipboard() > 0) {
                onSketchEdited(true)
                toast(getString(R.string.pasted))
            } else toast(getString(R.string.nothing_selected))
        }
        findViewById<Button>(R.id.btnSelFlipH).setOnClickListener {
            if (canvasView.sketch.flipSelection(true) > 0) onSketchEdited(true)
        }
        findViewById<Button>(R.id.btnSelFlipV).setOnClickListener {
            if (canvasView.sketch.flipSelection(false) > 0) onSketchEdited(true)
        }
        findViewById<Button>(R.id.btnSelAll).setOnClickListener {
            val n = canvasView.sketch.selectAll()
            canvasView.invalidate()
            updateSelectionButtons()
            if (n == 0) {
                val locked = canvasView.sketch.layer(canvasView.sketch.activeLayerIndex).locked
                toast(getString(if (locked) R.string.layer_locked else R.string.nothing_selected))
            }
        }
        findViewById<Button>(R.id.btnSelNone).setOnClickListener {
            canvasView.sketch.clearSelection()
            canvasView.invalidate()
            updateSelectionButtons()
        }
        btnSelEdit.setOnClickListener {
            val sel = canvasView.sketch.selectedTextItems
            if (sel.size == 1) showTextDialog(sel.first())
            else toast(getString(R.string.select_one_text))
        }
        findViewById<Button>(R.id.btnSelDelete).setOnClickListener {
            if (canvasView.sketch.deleteSelection() > 0) {
                onSketchEdited(true)
                toast(getString(R.string.deleted_selected))
            } else toast(getString(R.string.nothing_selected))
        }

        // الدرج
        findViewById<TextView>(R.id.drawerBooks).setOnClickListener {
            closeMenu()
            saveCurrentBook()
            finish()
        }
        findViewById<TextView>(R.id.drawerLayers).setOnClickListener { closeMenu(); showLayersDialog() }
        findViewById<TextView>(R.id.drawerCanvas).setOnClickListener { closeMenu(); showCanvasDialog() }
        findViewById<TextView>(R.id.drawerBrushes).setOnClickListener { closeMenu(); showBrushPicker() }
        findViewById<TextView>(R.id.drawerFit).setOnClickListener {
            closeMenu()
            if (!fitContentOrArtboard()) toast(getString(R.string.fit_empty))
        }
        findViewById<TextView>(R.id.drawerRotateReset).setOnClickListener {
            closeMenu()
            canvasView.resetRotation()
        }
        findViewById<TextView>(R.id.drawerClear).setOnClickListener { closeMenu(); showQuickClearDialog() }
        findViewById<TextView>(R.id.drawerExport).setOnClickListener { closeMenu(); showExportDialog() }
        findViewById<TextView>(R.id.drawerImportImage).setOnClickListener { closeMenu(); pickImage() }
        findViewById<TextView>(R.id.drawerImportFile).setOnClickListener { closeMenu(); importBookFile() }
        findViewById<TextView>(R.id.drawerExportFile).setOnClickListener { closeMenu(); exportBookFile() }
        findViewById<TextView>(R.id.drawerSettings).setOnClickListener {
            closeMenu()
            SettingsDialog.show(this) { applySettings() }
        }
        findViewById<TextView>(R.id.drawerAbout).setOnClickListener { closeMenu(); AboutDialog.show(this) }

        // نداءات اللوحة
        canvasView.onHistoryChanged = { updateHistoryButtons() }
        canvasView.onSelectionChanged = { updateSelectionButtons() }
        canvasView.onTextTap = { x, y -> showTextDialog(null, x, y) }
        canvasView.onTextEdit = { item -> showTextDialog(item) }
        canvasView.onCameraChanged = { scale, rotation -> updateZoomLabel(scale, rotation) }
        canvasView.onLayerLocked = { toast(getString(R.string.layer_locked)) }
    }

    private fun setupToolButtons() {
        txtDrawerSub.text = "Roploop v$versionName — " + getString(R.string.brush_library_count, BrushLibrary.brushes.size)
    }

    private fun startup() {
        try {
            migrateLegacySketch()
            val extra = intent.getStringExtra(EXTRA_BOOK)
            val books = SketchbookStore.list(filesDir)
            val target = extra?.let { File(it) }?.takeIf { it.exists() }
                ?: books.firstOrNull { it.name == prefs.lastBook }
                ?: books.firstOrNull()
                ?: SketchbookStore.create(filesDir, getString(R.string.untitled))
            openBook(target)
        } catch (e: Exception) {
            canvasView.invalidate()
        }
    }

    private fun migrateLegacySketch() {
        val legacy = File(filesDir, "sketch.txt")
        if (!legacy.exists()) return
        if (SketchbookStore.list(filesDir).isEmpty()) {
            val f = SketchbookStore.create(filesDir, getString(R.string.untitled))
            legacy.copyTo(f, overwrite = true)
        }
        legacy.delete()
    }

    // ---------------- الورق والطبقات والألوان ----------------

    private fun openBook(file: File) {
        saveCurrentBook()
        currentBook = file
        canvasView.sketch.restore(
            try {
                SketchSerializer.parse(file.readText())
            } catch (e: Exception) {
                DocumentData(BackgroundStyle.DOTS, emptyList())
            }
        )
        canvasView.sketch.clearSelection()
        canvasView.invalidate()
        txtTitle.text = SketchbookStore.nameOf(file)
        prefs.lastBook = file.name
        if (canvasView.sketch.artboard != null) {
            canvasView.post { canvasView.fitToArtboard() }
        } else {
            canvasView.post { if (canvasView.sketch.hasVisibleContent()) canvasView.fitToContent() }
        }
        updateHistoryButtons()
        updateSelectionButtons()
    }

    private fun saveCurrentBook() {
        val f = currentBook ?: return
        if (SketchbookStore.save(f, canvasView.sketch)) {
            f.setLastModified(System.currentTimeMillis())
        }
    }

    private fun saveToolState() {
        prefs.brushId = canvasView.brushId
        prefs.strokeColor = canvasView.strokeColor
        prefs.strokeWidth = canvasView.strokeWidth
        prefs.strokeOpacity = canvasView.strokeOpacity
        prefs.smoothing = canvasView.smoothingLevel
        prefs.shapeGuide = canvasView.shapeGuide
        prefs.symmetry = canvasView.symmetryMode
    }

    private fun restoreToolState() {
        canvasView.brushId = prefs.brushId
        canvasView.strokeColor = prefs.strokeColor
        canvasView.strokeWidth = prefs.strokeWidth.coerceIn(1f, 41f)
        canvasView.strokeOpacity = prefs.strokeOpacity.coerceIn(0.1f, 1f)
        canvasView.smoothingLevel = prefs.smoothing.coerceIn(0, 3)
        canvasView.shapeGuide = prefs.shapeGuide
        canvasView.symmetryMode = prefs.symmetry
        sizeBar.progress = ((canvasView.strokeWidth - 1f) / 0.5f).roundToInt().coerceIn(0, 80)
        opacityBar.progress = ((canvasView.strokeOpacity * 100f - 10f) / 0.9f).roundToInt().coerceIn(0, 100)
        smoothingBar.progress = canvasView.smoothingLevel
        brightnessBar.progress = 100
        colorWheel.value = 1f
        applyColor(canvasView.strokeColor)
        updateSymmetryVisuals()
        updateShapeVisuals()
        updateLassoVisual()
        selectTool(StrokeTool.PEN)
    }

    private fun applySettings() {
        canvasView.autoShape = prefs.autoShape
        canvasView.usePressure = prefs.usePressure
        canvasView.rotationLocked = prefs.rotationLocked
        canvasView.zoomLocked = prefs.zoomLocked
        chkAuto.isChecked = canvasView.autoShape
        if (prefs.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // ---------------- الأدوات والخيارات ----------------

    private fun selectTool(tool: StrokeTool) {
        currentTool = tool
        canvasView.tool = tool
        canvasView.eyedropperActive = false
        updateToolVisuals()

        val drawing = tool == StrokeTool.PEN || tool == StrokeTool.HIGHLIGHTER
        sizeRow.visibility = if (tool == StrokeTool.SELECT || tool == StrokeTool.TEXT) View.GONE else View.VISIBLE
        opacityRow.visibility = if (drawing) View.VISIBLE else View.GONE
        smoothingRow.visibility = if (drawing) View.VISIBLE else View.GONE
        symmetryRow.visibility = if (drawing) View.VISIBLE else View.GONE
        shapeRow.visibility = if (drawing) View.VISIBLE else View.GONE
        selectRow.visibility = if (tool == StrokeTool.SELECT) View.VISIBLE else View.GONE
        applySizeBar()

        if (tool == StrokeTool.TEXT) {
            if (optionsOpen) {
                optionsOpen = false
                hidePanel(optionsPanel)
            }
            toast(getString(R.string.text_tool_hint))
        } else if (!optionsOpen) {
            if (colorPanelOpen) {
                colorPanelOpen = false
                hidePanel(colorPanel)
            }
            optionsOpen = true
            showPanel(optionsPanel)
        }
        if (tool == StrokeTool.SELECT) updateSelectionButtons()
    }

    private fun updateToolVisuals() {
        for ((t, btn) in toolButtons) {
            val selected = t == currentTool
            if (selected) {
                btn.setColorFilter(SELECTED)
                btn.background = roundedBg(0x221E88E5, 10f)
            } else {
                btn.clearColorFilter()
                btn.setBackgroundResource(selectableBorderlessRes)
            }
        }
        imgToolChip.setColorFilter(SELECTED)
        txtToolChip.setTextColor(SELECTED)
        imgToolChip.setImageResource(
            when (currentTool) {
                StrokeTool.HIGHLIGHTER -> R.drawable.ic_highlighter
                StrokeTool.ERASER -> R.drawable.ic_eraser
                StrokeTool.TEXT -> R.drawable.ic_text
                StrokeTool.SELECT -> R.drawable.ic_select
                else -> R.drawable.ic_pen
            }
        )
        txtToolChip.text = when (currentTool) {
            StrokeTool.PEN -> BrushLibrary.brush(canvasView.brushId).name
            StrokeTool.HIGHLIGHTER -> getString(R.string.tool_highlighter)
            StrokeTool.ERASER -> getString(R.string.tool_eraser)
            StrokeTool.TEXT -> getString(R.string.tool_text)
            StrokeTool.SELECT -> getString(R.string.tool_select)
        }
    }

    private fun setSymmetry(mode: Symmetry.Mode) {
        canvasView.symmetryMode = mode
        updateSymmetryVisuals()
    }

    private fun updateSymmetryVisuals() {
        for ((m, button) in symButtons) {
            val selected = m == canvasView.symmetryMode
            button.setTextColor(if (selected) SELECTED else getColor(R.color.panel_text))
            button.background = roundedBg(
                if (selected) 0x221E88E5 else 0x00000000, 8f,
                if (selected) SELECTED else 0xFFBDBDBD.toInt()
            )
        }
    }

    private fun setShapeGuide(guide: ShapeGuide) {
        canvasView.shapeGuide = guide
        updateShapeVisuals()
    }

    private fun updateShapeVisuals() {
        for ((g, button) in shapeButtons) {
            val selected = g == canvasView.shapeGuide
            button.setTextColor(if (selected) SELECTED else getColor(R.color.panel_text))
            button.background = roundedBg(
                if (selected) 0x221E88E5 else 0x00000000, 8f,
                if (selected) SELECTED else 0xFFBDBDBD.toInt()
            )
        }
    }

    private fun updateLassoVisual() {
        val on = canvasView.lassoMode
        btnSelLasso.setTextColor(if (on) SELECTED else getColor(R.color.panel_text))
        btnSelLasso.background = roundedBg(
            if (on) 0x221E88E5 else 0x00000000, 8f,
            if (on) SELECTED else 0xFFBDBDBD.toInt()
        )
    }

    private fun applySizeBar() {
        val p = sizeBar.progress
        if (currentTool == StrokeTool.ERASER) {
            canvasView.eraserSizeDp = 8f + p * 0.65f
        } else {
            canvasView.strokeWidth = 1f + p * 0.5f
        }
    }

    private fun applyOpacity() {
        canvasView.strokeOpacity = (10 + opacityBar.progress * 0.9f) / 100f
    }

    private fun applySmoothing() {
        canvasView.smoothingLevel = smoothingBar.progress
    }

    private fun toggleOptions() {
        if (colorPanelOpen) {
            colorPanelOpen = false
            hidePanel(colorPanel)
        }
        if (optionsOpen) {
            optionsOpen = false
            hidePanel(optionsPanel)
        } else {
            optionsOpen = true
            showPanel(optionsPanel)
        }
    }

    private fun toggleColorPanel() {
        if (optionsOpen) {
            optionsOpen = false
            hidePanel(optionsPanel)
        }
        if (colorPanelOpen) {
            colorPanelOpen = false
            hidePanel(colorPanel)
        } else {
            canvasView.eyedropperActive = false
            colorPanelOpen = true
            showPanel(colorPanel)
        }
    }

    private fun showPanel(panel: View) {
        panel.animate().cancel()
        panel.visibility = View.VISIBLE
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(140).start()
    }

    private fun hidePanel(panel: View) {
        if (panel.visibility != View.VISIBLE) return
        panel.animate().cancel()
        panel.animate().alpha(0f).setDuration(110).withEndAction {
            panel.visibility = View.GONE
            panel.alpha = 1f
        }.start()
    }

    // ---------------- الألوان ----------------

    /** يفعّل منتقي اللون من اللوحة: اللمسة التالية على اللوحة تسحب لون البكسل. */
    private fun startEyedropper() {
        if (colorPanelOpen) {
            colorPanelOpen = false
            hidePanel(colorPanel)
        }
        canvasView.eyedropperActive = true
        toast(getString(R.string.eyedropper_hint))
    }

    private fun buildWheelPresets() {
        val size = resources.getDimension(R.dimen.swatch_size).toInt()
        val margin = (size / 8).coerceAtLeast(2)
        PALETTE.forEach { color ->
            val swatch = View(this)
            val lp = LinearLayout.LayoutParams(size, size)
            lp.setMargins(margin, margin, margin, margin)
            swatch.layoutParams = lp
            swatch.setOnClickListener { applyColor(color) }
            wheelPresetsRow.addView(swatch)
            presetSwatches.add(swatch)
        }
    }

    private fun applyColor(color: Int) {
        canvasView.strokeColor = color
        if (colorWheel.currentColor != color) {
            colorWheel.syncColor(color)
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(color, hsv)
            brightnessBar.progress = (hsv[2] * 100f).roundToInt().coerceIn(0, 100)
        }
        val density = dpDensity
        colorChip.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke((2 * density).toInt(), 0xFF9E9E9E.toInt())
        }
        hexLabel.text = ColorMath.toHex(color)
        presetSwatches.forEachIndexed { i, swatch ->
            val selected = PALETTE[i] == color
            swatch.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(PALETTE[i])
                setStroke(
                    if (selected) (3 * density).toInt() else (1 * density).toInt(),
                    if (selected) SELECTED else 0xFF9E9E9E.toInt()
                )
            }
        }
    }

    // ---------------- نداءات الحالة ----------------

    private fun onSketchEdited(selectionChanged: Boolean = false) {
        canvasView.invalidate()
        updateHistoryButtons()
        if (selectionChanged) updateSelectionButtons()
    }

    private fun updateHistoryButtons() {
        btnUndo.isEnabled = canvasView.sketch.canUndo
        btnRedo.isEnabled = canvasView.sketch.canRedo
        btnUndo.alpha = if (btnUndo.isEnabled) 1f else 0.3f
        btnRedo.alpha = if (btnRedo.isEnabled) 1f else 0.3f
    }

    private fun updateSelectionButtons() {
        val has = canvasView.sketch.hasSelection
        for (b in selButtons) {
            b.isEnabled = has
            b.alpha = if (has) 1f else 0.4f
        }
        val paste = RoploopClipboard.hasContent()
        btnSelPaste.isEnabled = paste
        btnSelPaste.alpha = if (paste) 1f else 0.4f
        val oneText = canvasView.sketch.selectedTextItems.size == 1
        btnSelEdit.isEnabled = oneText
        btnSelEdit.alpha = if (oneText) 1f else 0.4f
    }

    private fun updateZoomLabel(scale: Float, rotation: Float) {
        val pct = (scale * 100f).roundToInt()
        txtZoom.text = if (abs(rotation) >= 0.5f) "$pct% · ${rotation.roundToInt()}°" else "$pct%"
    }

    // ---------------- مكتبة الفرش ----------------

    private fun showBrushPicker() {
        BrushPickerDialog.show(this, canvasView.brushId) { id ->
            canvasView.brushId = id
            selectTool(StrokeTool.PEN)
        }
    }

    // ---------------- النصوص ----------------

    private fun showTextDialog(existing: TextItem?, wx: Float = 0f, wy: Float = 0f) {
        val sketch = canvasView.sketch
        val pad = dp(18)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(6), pad, 0)
        }
        val input = EditText(this).apply {
            hint = getString(R.string.text_hint)
            setText(existing?.text ?: "")
            minLines = 2
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            textSize = 16f
        }
        root.addView(input, LinearLayout.LayoutParams(MATCH, WRAP))
        var size = existing?.size ?: 48f
        val sizeLabel = TextView(this).apply {
            text = getString(R.string.text_size_value, size.toInt())
            textSize = 13f
            setTextColor(getColor(R.color.panel_subtext))
        }
        root.addView(sizeLabel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        val sizeBar = SeekBar(this).apply {
            max = 148
            progress = (size.toInt() - 12).coerceIn(0, 148)
        }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                size = (12 + progress).toFloat()
                sizeLabel.text = getString(R.string.text_size_value, size.toInt())
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        root.addView(sizeBar, LinearLayout.LayoutParams(MATCH, WRAP))
        val styleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bold = CheckBox(this).apply {
            text = getString(R.string.bold)
            isChecked = existing?.bold ?: false
        }
        val italic = CheckBox(this).apply {
            text = getString(R.string.italic)
            isChecked = existing?.italic ?: false
        }
        styleRow.addView(bold)
        styleRow.addView(italic)
        root.addView(styleRow, LinearLayout.LayoutParams(MATCH, WRAP))

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) R.string.text_add_title else R.string.text_edit_title)
            .setView(root)
            .setPositiveButton(R.string.save) { _, _ ->
                val txt = input.text.toString().trimEnd()
                if (existing != null) {
                    if (txt.isBlank()) {
                        if (sketch.removeText(existing)) {
                            onSketchEdited(true)
                            toast(getString(R.string.text_deleted))
                        } else toast(getString(R.string.layer_locked))
                    } else {
                        val updated = existing.copy(text = txt, size = size, bold = bold.isChecked, italic = italic.isChecked)
                        if (sketch.replaceText(existing, updated)) {
                            onSketchEdited(true)
                            toast(getString(R.string.text_updated))
                        } else toast(getString(R.string.layer_locked))
                    }
                } else {
                    if (txt.isBlank()) return@setPositiveButton
                    val item = TextItem(
                        txt, wx, wy + size * 0.85f, size, canvasView.strokeColor,
                        bold = bold.isChecked, italic = italic.isChecked
                    )
                    if (sketch.addText(item)) {
                        onSketchEdited(true)
                        toast(getString(R.string.text_added))
                    } else toast(getString(R.string.layer_locked))
                }
            }
            .setNegativeButton(R.string.cancel, null)
        if (existing != null) {
            builder.setNeutralButton(R.string.delete) { _, _ ->
                if (sketch.removeText(existing)) {
                    onSketchEdited(true)
                    toast(getString(R.string.text_deleted))
                } else toast(getString(R.string.layer_locked))
            }
        }
        builder.show()
    }

    // ---------------- الطبقات ----------------

    private fun smallButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(5), dp(4), dp(5), dp(4))
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun showLayersDialog() {
        val sketch = canvasView.sketch
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), 0)
        }
        val countLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(getColor(R.color.panel_subtext))
        }
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        scroll.addView(rows)
        val dm0 = resources.displayMetrics
        val scrollHeight = min((dm0.heightPixels * 0.45f).toInt(), dp(380)).coerceAtLeast(dp(140))
        root.addView(countLabel, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, scrollHeight))

        lateinit var refresh: () -> Unit

        fun afterLayerChange(selection: Boolean = true) {
            canvasView.invalidate()
            updateHistoryButtons()
            if (selection) updateSelectionButtons()
            refresh()
        }

        val act1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        act1.addView(smallButton(getString(R.string.add_layer)) {
            sketch.addLayer()
            afterLayerChange()
            toast(getString(R.string.layer_added))
        }, LinearLayout.LayoutParams(0, WRAP, 1.2f))
        act1.addView(smallButton(getString(R.string.rename)) {
            val idx = sketch.activeLayerIndex
            promptName(getString(R.string.layer_rename_title), sketch.layer(idx).name) { n ->
                if (sketch.renameLayer(idx, n)) {
                    refresh()
                    toast(getString(R.string.layer_renamed))
                }
            }
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        act1.addView(smallButton(getString(R.string.duplicate)) {
            if (sketch.duplicateLayer(sketch.activeLayerIndex) >= 0) {
                afterLayerChange()
                toast(getString(R.string.layer_duplicated))
            }
        }, LinearLayout.LayoutParams(0, WRAP, 1f))

        val act2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        act2.addView(smallButton(getString(R.string.layer_merge)) {
            if (sketch.mergeLayerDown(sketch.activeLayerIndex)) {
                afterLayerChange()
                toast(getString(R.string.layer_merged))
            } else toast(getString(R.string.cannot_merge))
        }, LinearLayout.LayoutParams(0, WRAP, 1.3f))
        act2.addView(smallButton(getString(R.string.layer_up)) {
            if (sketch.moveLayerUp(sketch.activeLayerIndex)) {
                canvasView.invalidate()
                updateHistoryButtons()
                refresh()
            }
        }, LinearLayout.LayoutParams(0, WRAP, 0.9f))
        act2.addView(smallButton(getString(R.string.layer_down)) {
            if (sketch.moveLayerDown(sketch.activeLayerIndex)) {
                canvasView.invalidate()
                updateHistoryButtons()
                refresh()
            }
        }, LinearLayout.LayoutParams(0, WRAP, 0.9f))
        act2.addView(smallButton(getString(R.string.layer_clear)) {
            val n = sketch.clearLayer(sketch.activeLayerIndex)
            if (n == 0) toast(getString(R.string.layer_empty))
            else {
                afterLayerChange()
                toast(getString(R.string.layer_cleared))
            }
        }, LinearLayout.LayoutParams(0, WRAP, 1f))

        root.addView(act1, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(act2, LinearLayout.LayoutParams(MATCH, WRAP))

        refresh = {
            rows.removeAllViews()
            countLabel.text = getString(R.string.layers_count, sketch.layerCount)
            for (i in sketch.layerCount - 1 downTo 0) {
                val layer = sketch.layer(i)
                val active = i == sketch.activeLayerIndex
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(3), 0, dp(3))
                }
                val mark = TextView(this).apply {
                    text = if (active) "●" else "○"
                    textSize = 18f
                    setTextColor(if (active) SELECTED else getColor(R.color.panel_subtext))
                    setPadding(dp(4), 0, dp(8), 0)
                    setOnClickListener {
                        sketch.setActiveLayer(i)
                        refresh()
                    }
                }
                row.addView(mark)
                val vis = CheckBox(this).apply {
                    isChecked = layer.visible
                    contentDescription = getString(R.string.layer_visible)
                    setOnCheckedChangeListener { _, checked ->
                        sketch.setLayerVisible(i, checked)
                        canvasView.invalidate()
                        updateHistoryButtons()
                        refresh()
                    }
                }
                row.addView(vis)
                val name = TextView(this).apply {
                    text = layer.name
                    textSize = 15f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(getColor(if (layer.visible) R.color.panel_text else R.color.panel_subtext))
                    if (active) setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
                    setOnClickListener {
                        sketch.setActiveLayer(i)
                        refresh()
                    }
                    setOnLongClickListener {
                        val idx = i
                        promptName(getString(R.string.layer_rename_title), sketch.layer(idx).name) { n ->
                            if (sketch.renameLayer(idx, n)) {
                                refresh()
                                toast(getString(R.string.layer_renamed))
                            }
                        }
                        true
                    }
                }
                row.addView(name)
                val lock = CheckBox(this).apply {
                    text = getString(R.string.layer_lock)
                    textSize = 11f
                    isChecked = layer.locked
                    setOnCheckedChangeListener { _, checked ->
                        sketch.setLayerLocked(i, checked)
                        canvasView.invalidate()
                        updateHistoryButtons()
                        refresh()
                    }
                }
                row.addView(lock)
                val del = TextView(this).apply {
                    text = "✕"
                    textSize = 16f
                    setPadding(dp(10), dp(4), dp(4), dp(4))
                    setTextColor(getColor(R.color.panel_subtext))
                    setOnClickListener {
                        if (!sketch.removeLayer(i)) {
                            toast(getString(R.string.cannot_delete_last_layer))
                        } else {
                            afterLayerChange()
                        }
                    }
                }
                row.addView(del)
                rows.addView(row)
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.layers_title)
            .setView(root)
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.setOnShowListener { refresh() }
        dialog.show()
        val dm = resources.displayMetrics
        dialog.window?.setLayout(
            (dm.widthPixels * 0.94f).toInt(),
            min((dm.heightPixels * 0.8f).toInt(), dp(620))
        )
    }

    // ---------------- اللوحة والورق ----------------

    private fun showCanvasDialog() {
        val sketch = canvasView.sketch
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(10))
        }
        val scroll = ScrollView(this)
        scroll.addView(content)

        fun sectionTitle(text: String): TextView = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.panel_text))
            setPadding(0, dp(10), 0, dp(4))
        }

        fun buttonGrid(labels: List<Pair<String, Boolean>>, cols: Int, onClick: (Int) -> Unit): LinearLayout {
            val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            var row: LinearLayout? = null
            for ((index, item) in labels.withIndex()) {
                if (index % cols == 0) {
                    row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    container.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
                }
                val (label, selected) = item
                val b = Button(this).apply {
                    text = label
                    textSize = 12f
                    isAllCaps = false
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                    stateListAnimator = null
                    gravity = Gravity.CENTER
                    setTextColor(if (selected) SELECTED else getColor(R.color.panel_text))
                    background = roundedBg(
                        if (selected) 0x221E88E5 else 0x00000000, 8f,
                        if (selected) SELECTED else 0xFFBDBDBD.toInt()
                    )
                    setOnClickListener { onClick(index) }
                }
                row!!.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
            return container
        }

        lateinit var rebuild: () -> Unit
        rebuild = {
            content.removeAllViews()

            content.addView(sectionTitle(getString(R.string.paper_title)))
            val papers = PaperStyle.values()
            val paperLabels = papers.map { p ->
                val res = when (p) {
                    PaperStyle.WHITE -> R.string.paper_white
                    PaperStyle.CREAM -> R.string.paper_cream
                    PaperStyle.KRAFT -> R.string.paper_kraft
                    PaperStyle.BLUEPRINT -> R.string.paper_blueprint
                    PaperStyle.DARKPRINT -> R.string.paper_darkprint
                    PaperStyle.TRANSPARENT -> R.string.paper_transparent
                    PaperStyle.GRAPHITE -> R.string.paper_graphite
                    PaperStyle.CUSTOM -> R.string.paper_custom
                }
                getString(res) to (sketch.paper == p)
            }
            content.addView(buttonGrid(paperLabels, 2) { idx ->
                val p = papers[idx]
                sketch.paper = p
                if (p == PaperStyle.CUSTOM) sketch.paperColor = canvasView.strokeColor or 0xFF000000.toInt()
                canvasView.invalidate()
                rebuild()
            })

            content.addView(sectionTitle(getString(R.string.bg_title)))
            val backgrounds = BackgroundStyle.values()
            val bgLabels = backgrounds.map { b ->
                val res = when (b) {
                    BackgroundStyle.WHITE -> R.string.bg_white
                    BackgroundStyle.DOTS -> R.string.bg_dots
                    BackgroundStyle.GRID -> R.string.bg_grid
                    BackgroundStyle.LINES -> R.string.bg_lines
                    BackgroundStyle.ISO_GRID -> R.string.bg_iso
                    BackgroundStyle.TRIANGLE_GRID -> R.string.bg_triangle
                    BackgroundStyle.HEX_GRID -> R.string.bg_hex
                    BackgroundStyle.PERSPECTIVE_1 -> R.string.bg_persp1
                    BackgroundStyle.PERSPECTIVE_2 -> R.string.bg_persp2
                    BackgroundStyle.PERSPECTIVE_3 -> R.string.bg_persp3
                }
                getString(res) to (sketch.background == b)
            }
            content.addView(buttonGrid(bgLabels, 2) { idx ->
                sketch.background = backgrounds[idx]
                canvasView.invalidate()
                rebuild()
            })

            content.addView(sectionTitle(getString(R.string.artboard_title)))
            val boards: List<Artboard?> = listOf<Artboard?>(null) + Artboards.PRESETS
            val boardLabels = boards.map { a ->
                (if (a == null) getString(R.string.artboard_none)
                else "${a.name}  (${a.width.toInt()}×${a.height.toInt()})") to (sketch.artboard == a)
            }
            content.addView(buttonGrid(boardLabels, 2) { idx ->
                sketch.artboard = boards[idx]
                if (boards[idx] != null) canvasView.fitToArtboard() else canvasView.invalidate()
                rebuild()
            })
        }
        rebuild()

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.canvas_title)
            .setView(scroll)
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.show()
        val dm = resources.displayMetrics
        dialog.window?.setLayout(
            (dm.widthPixels * 0.94f).toInt(),
            (dm.heightPixels * 0.82f).toInt()
        )
    }

    // ---------------- المسح السريع ----------------

    private fun showQuickClearDialog() {
        val items = arrayOf(
            getString(R.string.clear_strokes),
            getString(R.string.clear_texts),
            getString(R.string.clear_images),
            getString(R.string.clear_everything)
        )
        fun finish(n: Int) {
            if (n > 0) {
                onSketchEdited(true)
                toast(getString(R.string.cleared))
            } else toast(getString(R.string.nothing_to_clear))
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.quick_clear_title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> finish(canvasView.sketch.clearContent(true, false, false))
                    1 -> finish(canvasView.sketch.clearContent(false, true, false))
                    2 -> finish(canvasView.sketch.clearContent(false, false, true))
                    else -> AlertDialog.Builder(this)
                        .setMessage(R.string.confirm_clear)
                        .setPositiveButton(R.string.yes) { _, _ -> finish(canvasView.sketch.clear()) }
                        .setNegativeButton(R.string.no, null)
                        .show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------- العرض والكاميرا ----------------

    private fun fitContentOrArtboard(): Boolean {
        if (canvasView.fitToContent()) return true
        return canvasView.fitToArtboard()
    }

    private fun showViewDialog() {
        val items = arrayOf(
            getString(R.string.view_fit_content),
            getString(R.string.view_fit_artboard),
            getString(R.string.view_zoom_100),
            getString(R.string.view_zoom_in),
            getString(R.string.view_zoom_out),
            getString(R.string.view_rotate_left),
            getString(R.string.view_rotate_right),
            getString(R.string.view_reset_rotation)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.view_title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> if (!canvasView.fitToContent()) toast(getString(R.string.fit_empty))
                    1 -> if (!canvasView.fitToArtboard()) toast(getString(R.string.fit_no_artboard))
                    2 -> {
                        if (canvasView.zoomLocked) {
                            toast(getString(R.string.zoom_locked))
                            return@setItems
                        }
                        val factor = 1f / canvasView.camera.scale.coerceAtLeast(0.001f)
                        canvasView.camera.zoomAt(factor, canvasView.width / 2f, canvasView.height / 2f)
                        canvasView.notifyCamera()
                    }
                    3 -> {
                        if (canvasView.zoomLocked) {
                            toast(getString(R.string.zoom_locked))
                            return@setItems
                        }
                        canvasView.zoomBy(1.25f)
                    }
                    4 -> {
                        if (canvasView.zoomLocked) {
                            toast(getString(R.string.zoom_locked))
                            return@setItems
                        }
                        canvasView.zoomBy(0.8f)
                    }
                    5 -> {
                        if (canvasView.rotationLocked) {
                            toast(getString(R.string.rotation_locked))
                            return@setItems
                        }
                        canvasView.rotateView(-15f)
                    }
                    6 -> {
                        if (canvasView.rotationLocked) {
                            toast(getString(R.string.rotation_locked))
                            return@setItems
                        }
                        canvasView.rotateView(15f)
                    }
                    else -> canvasView.resetRotation()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------- التصدير ----------------

    private fun showExportDialog() {
        val labels = Exports.ALL.map { kind ->
            when (kind) {
                Exports.Kind.PNG1 -> getString(R.string.png_normal)
                Exports.Kind.PNG2 -> getString(R.string.png_hd)
                Exports.Kind.PNG4 -> getString(R.string.png_uhd)
                Exports.Kind.PNG_TRANSPARENT -> getString(R.string.export_png_transparent)
                Exports.Kind.JPG -> getString(R.string.export_jpg)
                Exports.Kind.PDF_VECTOR -> getString(R.string.export_pdf_vector)
                Exports.Kind.PDF_RASTER -> getString(R.string.export_pdf_raster)
                Exports.Kind.SVG -> getString(R.string.svg_export)
                Exports.Kind.SVG_TRANSPARENT -> getString(R.string.export_svg_transparent)
                Exports.Kind.DXF -> getString(R.string.export_dxf)
                Exports.Kind.PSD -> getString(R.string.export_psd)
            }
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.export_title)
            .setItems(labels) { _, which -> requestExport(Exports.ALL[which]) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun needsStoragePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    private fun requestExport(kind: Exports.Kind) {
        if (!canvasView.sketch.hasVisibleContent()) {
            toast(getString(R.string.export_empty))
            return
        }
        if (Exports.isBusy()) {
            toast(getString(R.string.export_busy))
            return
        }
        if (needsStoragePermission()) {
            pendingStorageExport = kind
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_PERM_STORAGE)
            return
        }
        startExport(kind)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERM_STORAGE) {
            val kind = pendingStorageExport
            pendingStorageExport = null
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (kind != null) startExport(kind)
            } else {
                toast(getString(R.string.storage_permission_needed))
            }
        }
    }

    private fun startExport(kind: Exports.Kind) {
        if (!canvasView.sketch.hasVisibleContent()) {
            toast(getString(R.string.export_empty))
            return
        }
        val snapshot = canvasView.snapshotSketch()
        if (snapshot == null) {
            toast(getString(R.string.export_failed))
            return
        }
        toast(getString(R.string.exporting))
        val base = currentBook?.let { SketchbookStore.nameOf(it) } ?: getString(R.string.untitled)
        Exports.export(this, snapshot, kind, base) { res ->
            if (isFinishing || isDestroyed) return@export
            when {
                res.ok && res.note == Exports.NOTE_RASTER_FALLBACK ->
                    toast(getString(R.string.exported_pdf_raster, res.fileName))
                res.ok -> toast(getString(R.string.exported_file, res.fileName))
                else -> toast(getString(R.string.export_failed))
            }
        }
    }

    // ---------------- استيراد/تصدير الصور والكتب ----------------

    private fun pickImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf"))
        }
        startActivityForResult(intent, REQ_IMPORT_IMAGE)
    }

    private fun importImage(uri: Uri) {
        var bmp: Bitmap? = null
        try {
            val image = decodeImportedBitmap(uri)
            bmp = image
            val jpeg = StrokePainter.encodeJpeg(image, 86)
            val data = Base64Codec.encode(jpeg)
            val camera = canvasView.camera
            val scale = camera.scale.coerceAtLeast(0.001f)
            val viewW = canvasView.width.coerceAtLeast(1) / scale
            val viewH = canvasView.height.coerceAtLeast(1) / scale
            val center = camera.screenToWorld(canvasView.width / 2f, canvasView.height / 2f)
            val srcW = image.width.toFloat()
            val srcH = image.height.toFloat()
            val fit = min(viewW * 0.72f / srcW, viewH * 0.72f / srcH).coerceAtMost(4f)
            val w = srcW * fit
            val h = srcH * fit
            val item = ImageItem(
                "img_" + System.currentTimeMillis(),
                center.x - w / 2f, center.y - h / 2f, w, h, data, "image/jpeg", 1f
            )
            if (canvasView.sketch.addImage(item)) {
                onSketchEdited(true)
                toast(getString(R.string.image_imported))
            } else {
                toast(getString(R.string.layer_locked))
            }
        } catch (t: Throwable) {
            toast(getString(R.string.image_import_failed))
        } finally {
            try {
                bmp?.recycle()
            } catch (_: Throwable) {
            }
        }
    }

    /** يفكّ الملف المختار: صورة نقطية (بأقصى 1600 بكسل) أو الصفحة الأولى من PDF عبر PdfRenderer. */
    private fun decodeImportedBitmap(uri: Uri): Bitmap {
        val mime = try { contentResolver.getType(uri) } catch (e: Exception) { null }
        val name = uri.lastPathSegment ?: ""
        if (mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)) {
            return renderPdfFirstPage(uri) ?: throw IllegalArgumentException("empty pdf")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("not image")
        var sample = 1
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        while (maxSide / (sample * 2) >= 1600) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: throw IllegalArgumentException("decode failed")
        return if (max(decoded.width, decoded.height) > 1600) {
            val k = 1600f / max(decoded.width, decoded.height)
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * k).roundToInt().coerceAtLeast(1),
                (decoded.height * k).roundToInt().coerceAtLeast(1),
                true
            )
            if (scaled !== decoded) decoded.recycle()
            scaled
        } else decoded
    }

    /** يرسم الصفحة الأولى من ملف PDF (المستند المختار عبر SAF) إلى صورة نقطية بخلفية بيضاء. */
    private fun renderPdfFirstPage(uri: Uri): Bitmap? {
        val pfd = contentResolver.openFileDescriptor(uri, "r") ?: return null
        var renderer: PdfRenderer? = null
        try {
            val r = PdfRenderer(pfd)
            renderer = r
            if (r.pageCount <= 0) return null
            val page = r.openPage(0)
            try {
                // نعرض المتجهات بدقة 1600 بكسل للضلع الأكبر (تكبير الصفحات الصغيرة وتصغير الكبيرة)
                val k = min(1600f / max(page.width, page.height).coerceAtLeast(1), 8f)
                val w = (page.width * k).roundToInt().coerceIn(1, 1600)
                val h = (page.height * k).roundToInt().coerceIn(1, 1600)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bmp
            } finally {
                page.close()
            }
        } finally {
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd.close() } catch (_: Throwable) {}
        }
    }

    private fun exportBookFile() {
        saveCurrentBook()
        val file = currentBook ?: return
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
                    openBook(f)
                    toast(getString(R.string.file_imported))
                } catch (e: Exception) {
                    toast(getString(R.string.import_failed))
                }
            }
            REQ_IMPORT_IMAGE -> importImage(uri)
        }
    }

    // ---------------- الدرج ----------------

    private fun openMenu() {
        val dm = resources.displayMetrics
        drawerHiddenX = (drawerPanel.layoutDirection.let {
            if (it == View.LAYOUT_DIRECTION_RTL) 1f else -1f
        }) * (dm.widthPixels.coerceAtMost((resources.getDimension(R.dimen.drawer_width)).toInt()).toFloat())
        drawerPanel.translationX = drawerHiddenX
        drawerScrim.visibility = View.VISIBLE
        drawerScrim.alpha = 0f
        drawerScrim.animate().alpha(1f).setDuration(180).start()
        drawerPanel.visibility = View.VISIBLE
        drawerPanel.animate().translationX(0f).setDuration(200).start()
    }

    private fun closeMenu() {
        if (drawerPanel.visibility != View.VISIBLE) return
        drawerScrim.animate().alpha(0f).setDuration(150).withEndAction {
            drawerScrim.visibility = View.GONE
        }.start()
        drawerPanel.animate().translationX(drawerHiddenX).setDuration(180).withEndAction {
            drawerPanel.visibility = View.GONE
        }.start()
    }

    // ---------------- عام ----------------

    private fun promptName(title: String, initial: String, onOk: (String) -> Unit) {
        val pad = dp(20)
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

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
