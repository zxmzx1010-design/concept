package com.roploop.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.CheckBox
import android.widget.LinearLayout
import com.roploop.app.core.BookSort
import com.roploop.app.core.BrushLibrary
import com.roploop.app.core.ShapeGuide
import com.roploop.app.core.Symmetry

/** إعدادات التطبيق المحفوظة محلياً (بلا أي خدمات سحابية). */
class Prefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("roploop_prefs", Context.MODE_PRIVATE)

    var autoShape: Boolean
        get() = sp.getBoolean("autoShape", true)
        set(v) = sp.edit().putBoolean("autoShape", v).apply()

    var usePressure: Boolean
        get() = sp.getBoolean("usePressure", true)
        set(v) = sp.edit().putBoolean("usePressure", v).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keepScreenOn", false)
        set(v) = sp.edit().putBoolean("keepScreenOn", v).apply()

    var rotationLocked: Boolean
        get() = sp.getBoolean("rotationLocked", false)
        set(v) = sp.edit().putBoolean("rotationLocked", v).apply()

    var zoomLocked: Boolean
        get() = sp.getBoolean("zoomLocked", false)
        set(v) = sp.edit().putBoolean("zoomLocked", v).apply()

    var lastBook: String
        get() = sp.getString("lastBook", "") ?: ""
        set(v) = sp.edit().putString("lastBook", v).apply()

    var bookSort: BookSort
        get() = try {
            BookSort.valueOf(sp.getString("bookSort", BookSort.NEWEST.name) ?: BookSort.NEWEST.name)
        } catch (e: Exception) {
            BookSort.NEWEST
        }
        set(v) = sp.edit().putString("bookSort", v.name).apply()

    // حالة أداة الرسم (تُستعاد عند فتح المحرر)
    var brushId: String
        get() = sp.getString("brushId", null)?.takeIf { BrushLibrary.exists(it) } ?: BrushLibrary.DEFAULT_ID
        set(v) = sp.edit().putString("brushId", v).apply()

    var strokeColor: Int
        get() = sp.getInt("strokeColor", 0xFF212121.toInt())
        set(v) = sp.edit().putInt("strokeColor", v).apply()

    var strokeWidth: Float
        get() = sp.getFloat("strokeWidth", 5f)
        set(v) = sp.edit().putFloat("strokeWidth", v).apply()

    var strokeOpacity: Float
        get() = sp.getFloat("strokeOpacity", 1f)
        set(v) = sp.edit().putFloat("strokeOpacity", v).apply()

    var smoothing: Int
        get() = sp.getInt("smoothing", 1)
        set(v) = sp.edit().putInt("smoothing", v).apply()

    var shapeGuide: ShapeGuide
        get() = try {
            ShapeGuide.valueOf(sp.getString("shapeGuide", ShapeGuide.FREEHAND.name) ?: ShapeGuide.FREEHAND.name)
        } catch (e: Exception) {
            ShapeGuide.FREEHAND
        }
        set(v) = sp.edit().putString("shapeGuide", v.name).apply()

    var symmetry: Symmetry.Mode
        get() = try {
            Symmetry.Mode.valueOf(sp.getString("symmetry", Symmetry.Mode.NONE.name) ?: Symmetry.Mode.NONE.name)
        } catch (e: Exception) {
            Symmetry.Mode.NONE
        }
        set(v) = sp.edit().putString("symmetry", v.name).apply()
}

/** نافذة الإعدادات المشتركة بين المكتبة والمحرر. */
object SettingsDialog {
    fun show(activity: Activity, onApplied: (() -> Unit)? = null) {
        val prefs = Prefs(activity)
        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        var autoShape = prefs.autoShape
        var usePressure = prefs.usePressure
        var keepScreenOn = prefs.keepScreenOn
        var rotationLocked = prefs.rotationLocked
        var zoomLocked = prefs.zoomLocked

        fun add(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
            val cb = CheckBox(activity).apply {
                text = activity.getString(labelRes)
                isChecked = checked
                setOnCheckedChangeListener { _, v -> onChange(v) }
            }
            root.addView(cb)
        }
        add(R.string.set_auto_shape, autoShape) { autoShape = it }
        add(R.string.set_pressure, usePressure) { usePressure = it }
        add(R.string.set_keep_screen_on, keepScreenOn) { keepScreenOn = it }
        add(R.string.set_rotation_lock, rotationLocked) { rotationLocked = it }
        add(R.string.set_zoom_lock, zoomLocked) { zoomLocked = it }

        AlertDialog.Builder(activity)
            .setTitle(R.string.settings_title)
            .setView(root)
            .setPositiveButton(R.string.ok) { _, _ ->
                prefs.autoShape = autoShape
                prefs.usePressure = usePressure
                prefs.keepScreenOn = keepScreenOn
                prefs.rotationLocked = rotationLocked
                prefs.zoomLocked = zoomLocked
                onApplied?.invoke()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

/** نافذة "حول التطبيق". */
object AboutDialog {
    fun show(activity: Activity) {
        val version = try {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "4.0"
        } catch (e: Exception) {
            "4.0"
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.about_title)
            .setMessage(activity.getString(R.string.about, version))
            .setPositiveButton(R.string.ok, null)
            .show()
    }
}
