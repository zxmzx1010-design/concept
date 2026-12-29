package com.roploop.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.roploop.app.core.BrushLibrary
import com.roploop.app.core.BrushPack
import kotlin.math.max
import kotlin.math.min

/**
 * معاينات إجرائية للفرش: كل معاينة تُرسم على Bitmap صغير بمحرك StrokePainter
 * نفسه المستخدم على اللوحة، وتُخزَّن في ذاكرة مؤقتة (بلا أي صور من الإنترنت).
 */
object BrushPreview {
    private const val W = 300
    private const val H = 84
    private val cache: LruCache<String, Bitmap> by lazy { LruCache(260) }

    fun get(brushId: String): Bitmap {
        cache.get(brushId)?.let { return it }
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFFFDFBF4.toInt())
        val brush = BrushLibrary.brush(brushId)
        val baseW = (5.5f * (0.6f + 0.4f * brush.widthFactor.coerceAtMost(3f))).coerceIn(3.5f, 11f)
        val stroke = StrokePainter.sampleStroke(
            brushId, 0xFF263238.toInt(), 22f, H * 0.5f, W - 22f, H * 0.5f, baseW, H * 0.2f
        )
        val passes = when {
            brush.opacity < 0.5f -> 3
            brush.opacity < 0.72f -> 2
            else -> 1
        }
        repeat(passes) { StrokePainter.renderStroke(canvas, stroke) }
        cache.put(brushId, bmp)
        return bmp
    }
}

/** نافذة اختيار الفرشاة: تبويبات الحزم الـ 14 + شبكة معاينات لكل فرشاة. */
object BrushPickerDialog {

    fun show(activity: Activity, currentId: String, onPick: (String) -> Unit) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = max(1, (v * density).toInt())
        val metrics = activity.resources.displayMetrics

        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val tabs = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        val tabsScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabs)
        }
        val info = TextView(activity).apply {
            textSize = 12f
            setTextColor(activity.getColor(R.color.panel_subtext))
            setPadding(dp(14), 0, dp(14), dp(6))
        }
        val cols = max(2, (metrics.widthPixels / density / 190f).toInt().coerceAtMost(4))
        val grid = GridView(activity).apply {
            numColumns = cols
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(2)
            horizontalSpacing = 0
            clipToPadding = false
            setPadding(dp(6), dp(4), dp(6), dp(6))
        }
        val gridHeight = min((metrics.heightPixels * 0.58f).toInt(), dp(560))
        root.addView(tabsScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, gridHeight))

        var selectedPack: BrushPack = BrushLibrary.packOf(currentId) ?: BrushLibrary.packs.first()
        var current = currentId
        val tabButtons = ArrayList<Pair<Button, BrushPack>>()
        lateinit var dialog: AlertDialog

        fun adapterFor(pack: BrushPack): BaseAdapter = object : BaseAdapter() {
            override fun getCount(): Int = pack.brushes.size
            override fun getItem(position: Int): Any = pack.brushes[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val brush = pack.brushes[position]
                val selected = brush.id == current
                val cell = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(4), dp(4), dp(6))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(if (selected) 0x221E88E5 else 0x00000000)
                        setStroke(dp(if (selected) 2 else 1), if (selected) 0xFF1E88E5.toInt() else 0x33888888)
                    }
                }
                val iv = ImageView(activity).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(BrushPreview.get(brush.id))
                }
                cell.addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
                val tv = TextView(activity).apply {
                    text = brush.name
                    textSize = 11f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(activity.getColor(if (selected) R.color.accent else R.color.panel_text))
                    setPadding(0, dp(2), 0, 0)
                }
                cell.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                cell.setOnClickListener {
                    current = brush.id
                    onPick(brush.id)
                    dialog.dismiss()
                }
                return cell
            }
        }

        fun refresh() {
            for ((b, p) in tabButtons) {
                val active = p === selectedPack
                b.setTextColor(if (active) 0xFFFFFFFF.toInt() else activity.getColor(R.color.panel_text))
                b.background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (active) 0xFF1E88E5.toInt() else activity.getColor(R.color.bar_bg))
                    setStroke(dp(1), if (active) 0xFF1E88E5.toInt() else 0xFFBDBDBD.toInt())
                }
            }
            info.text = if (selectedPack.description.isNotBlank()) {
                selectedPack.name + " — " + selectedPack.description
            } else {
                activity.getString(R.string.brush_pack_info, selectedPack.name, selectedPack.brushes.size)
            }
            grid.adapter = adapterFor(selectedPack)
            grid.setSelection(0)
        }

        for (pack in BrushLibrary.packs) {
            val b = Button(activity).apply {
                text = pack.name
                textSize = 12f
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                stateListAnimator = null
                setPadding(dp(12), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    if (selectedPack !== pack) {
                        selectedPack = pack
                        refresh()
                    }
                }
            }
            tabs.addView(b)
            tabButtons.add(b to pack)
        }

        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.brush_library_title)
            .setView(root)
            .setNegativeButton(R.string.close, null)
            .create()
        refresh()
        dialog.show()
        dialog.window?.setLayout(
            (metrics.widthPixels * 0.95f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
}
