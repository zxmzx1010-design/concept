package com.roploop.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.roploop.app.core.BrushLibrary
import com.roploop.app.core.Camera
import com.roploop.app.core.ImageItem
import com.roploop.app.core.PaperStyle
import com.roploop.app.core.PressureInk
import com.roploop.app.core.ShapeGuide
import com.roploop.app.core.ShapeSnapper
import com.roploop.app.core.Sketch
import com.roploop.app.core.SketchSerializer
import com.roploop.app.core.Stroke
import com.roploop.app.core.StrokePoint
import com.roploop.app.core.StrokeSmoother
import com.roploop.app.core.StrokeTool
import com.roploop.app.core.Symmetry
import com.roploop.app.core.TextItem
import com.roploop.app.core.Vec2
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * لوحة Roploop اللانهائية (v4):
 * - فرش متعددة ترسم بمحرك StrokePainter (14 حزمة / 182 فرشاة).
 * - شبكات وخلفيات متعددة + بدلات ورق + إطار عمل.
 * - إيماءات إصبعين: تحريك + تكبير + تدوير (مع أقفال).
 * - أدلة أشكال (خط/مستطيل/بيضاوي/قوس/زاوية) + اكتشاف تلقائي للأشكال.
 * - تحديد مستطيل/حر (Lasso) للخطوط والنصوص والصور مع تحريك جماعي.
 * - أدوات: فرشاة، قلم تحديد، ممحاة، نص، تحديد.
 */
class DrawingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    val camera = Camera()
    val sketch = Sketch()

    // ---------------- إعدادات الأداة الحالية ----------------
    var tool: StrokeTool = StrokeTool.PEN
    var brushId: String = BrushLibrary.DEFAULT_ID
    var strokeColor: Int = 0xFF212121.toInt()
    var strokeWidth: Float = 5f
    var strokeOpacity: Float = 1f
    var smoothingLevel: Int = 1
    var symmetryMode: Symmetry.Mode = Symmetry.Mode.NONE
    var eraserSizeDp: Float = 24f
    var shapeGuide: ShapeGuide = ShapeGuide.FREEHAND
    var autoShape: Boolean = true
    var usePressure: Boolean = true
    var rotationLocked: Boolean = false
    var zoomLocked: Boolean = false
    var lassoMode: Boolean = false

    /** وضع سحب اللون من اللوحة: اللمسة التالية تسحب لون البكسل بدل الرسم. */
    var eyedropperActive: Boolean = false

    // ---------------- نداءات ----------------
    var onHistoryChanged: (() -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null
    var onTextTap: ((Float, Float) -> Unit)? = null
    var onTextEdit: ((TextItem) -> Unit)? = null
    var onCameraChanged: ((Float, Float) -> Unit)? = null
    var onLayerLocked: (() -> Unit)? = null
    var onColorPicked: ((Int) -> Unit)? = null

    private var pickingTouch = false

    private var liveStroke: Stroke? = null
    private var drawingPointerId = -1
    private var gestureMode = false
    private var lastFocusX = 0f
    private var lastFocusY = 0f
    private var lastSpan = 0f
    private var lastAngle = 0f

    private var symAxisX = 0f
    private var symAxisY = 0f

    // التحديد
    private var selecting = false
    private var movingSelection = false
    private var rectStartX = 0f
    private var rectStartY = 0f
    private var rectCurX = 0f
    private var rectCurY = 0f
    private var lastMoveX = 0f
    private var lastMoveY = 0f
    private var moveTotalX = 0f
    private var moveTotalY = 0f
    private var moveOffsetX = 0f
    private var moveOffsetY = 0f

    // التحديد الحر (Lasso)
    private var lassoDrawing = false
    private val lassoPoints = ArrayList<Vec2>()

    // النص: نقرة بلا سحب
    private var textDownX = 0f
    private var textDownY = 0f
    private var textMoved = false

    // الممحاة: مؤشر دائري
    private var eraserX = 0f
    private var eraserY = 0f
    private var showEraser = false

    // أرسم
    private val scrimPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0x3C000000
    }
    private val artboardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF1E88E5.toInt()
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFF1E88E5.toInt()
        alpha = 80
    }
    private val selRectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF1E88E5.toInt()
    }
    private val selRectFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF1E88E5.toInt()
        alpha = 30
    }
    private val eraserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xCC1E88E5.toInt()
    }
    private val checkerDark = Paint().apply { color = 0xFFE2E4E6.toInt() }
    private val checkerLight = Paint().apply { color = 0xFFFFFFFF.toInt() }
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val overlayFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val scratchPath = Path()
    private val scratchRect = android.graphics.RectF()

    // ---------------- الرسم ----------------

    override fun onDraw(canvas: Canvas) {
        val paper = sketch.paper
        if (paper == PaperStyle.TRANSPARENT) drawChecker(canvas) else canvas.drawColor(paper.color(sketch.paperColor))

        val unit = 1f / camera.scale.coerceAtLeast(0.001f)
        canvas.save()
        canvas.concat(camera.toMatrix())

        // الخلفية الشبكية
        if (sketch.background != com.roploop.app.core.BackgroundStyle.WHITE) {
            val b = worldScreenBounds()
            StrokePainter.drawGrid(
                canvas, sketch.background, paper.isDark(sketch.paperColor),
                b[0], b[1], b[2], b[3], adaptiveSpacing(), unit
            )
        }

        // إطار العمل: تعتيم الخارج + إطار
        val ab = sketch.artboard
        if (ab != null) {
            val c0 = camera.screenToWorld(0f, 0f)
            val c1 = camera.screenToWorld(width.toFloat(), 0f)
            val c2 = camera.screenToWorld(width.toFloat(), height.toFloat())
            val c3 = camera.screenToWorld(0f, height.toFloat())
            scratchPath.reset()
            scratchPath.moveTo(c0.x, c0.y)
            scratchPath.lineTo(c1.x, c1.y)
            scratchPath.lineTo(c2.x, c2.y)
            scratchPath.lineTo(c3.x, c3.y)
            scratchPath.close()
            scratchPath.addRect(0f, 0f, ab.width, ab.height, Path.Direction.CW)
            scratchPath.fillType = Path.FillType.EVEN_ODD
            canvas.drawPath(scratchPath, scrimPaint)
            scratchPath.fillType = Path.FillType.WINDING
            artboardBorderPaint.strokeWidth = 1.6f * unit
            canvas.drawRect(0f, 0f, ab.width, ab.height, artboardBorderPaint)
        }

        // محتوى الطبقات + إزاحة السحب المعلّقة
        val moving = movingSelection && (moveOffsetX != 0f || moveOffsetY != 0f)
        for (li in 0 until sketch.layerCount) {
            val l = sketch.layer(li)
            if (!l.visible) continue
            for (img in l.images) {
                if (moving && sketch.isImageSelected(img)) {
                    canvas.save(); canvas.translate(moveOffsetX, moveOffsetY)
                    StrokePainter.renderImage(canvas, img)
                    canvas.restore()
                } else StrokePainter.renderImage(canvas, img)
            }
            for (s in l.strokes) {
                if (moving && sketch.isStrokeSelected(s)) {
                    canvas.save(); canvas.translate(moveOffsetX, moveOffsetY)
                    StrokePainter.renderStroke(canvas, s)
                    canvas.restore()
                } else StrokePainter.renderStroke(canvas, s)
            }
            for (t in l.texts) {
                if (moving && sketch.isTextSelected(t)) {
                    canvas.save(); canvas.translate(moveOffsetX, moveOffsetY)
                    StrokePainter.renderText(canvas, t)
                    canvas.restore()
                } else StrokePainter.renderText(canvas, t)
            }
        }

        // الخط الحي + انعكاسات التماثل
        val live = liveStroke
        if (live != null && !live.isEmpty) {
            val preview = if (shapeGuide != ShapeGuide.FREEHAND && live.points.size >= 2) {
                val pts = ShapeSnapper.applyGuide(live.points, shapeGuide)
                Stroke(live.tool, live.color, live.baseWidth, pts.toMutableList(), live.brushId, live.opacity)
            } else live
            StrokePainter.renderStroke(canvas, preview)
            if (symmetryMode != Symmetry.Mode.NONE) {
                for (mode in Symmetry.mirrorModes(symmetryMode)) {
                    Symmetry.mirroredStroke(preview, mode, symAxisX, symAxisY)?.let {
                        StrokePainter.renderStroke(canvas, it)
                    }
                }
            }
        }

        // مؤشر الممحاة
        if (showEraser && tool == StrokeTool.ERASER) {
            eraserPaint.strokeWidth = 1.6f * unit
            canvas.drawCircle(eraserX, eraserY, eraserRadiusWorld(), eraserPaint)
        }

        // هالات التحديد (فضاء العالم)
        if (sketch.hasSelection) drawSelectionHighlight(canvas, unit, moving)

        canvas.restore()

        // مستطيل التحديد (فضاء الشاشة)
        if (selecting) {
            val l = min(rectStartX, rectCurX)
            val t = min(rectStartY, rectCurY)
            val r = max(rectStartX, rectCurX)
            val b = max(rectStartY, rectCurY)
            canvas.drawRect(l, t, r, b, selRectFill)
            canvas.drawRect(l, t, r, b, screenDashPaint())
        }
        // مضلع Lasso
        if (lassoDrawing && lassoPoints.size >= 2) {
            scratchPath.reset()
            val first = camera.worldToScreen(lassoPoints[0].x, lassoPoints[0].y)
            scratchPath.moveTo(first.x, first.y)
            for (i in 1 until lassoPoints.size) {
                val sp = camera.worldToScreen(lassoPoints[i].x, lassoPoints[i].y)
                scratchPath.lineTo(sp.x, sp.y)
            }
            val paint = screenDashPaint()
            canvas.drawPath(scratchPath, paint)
            val last = camera.worldToScreen(lassoPoints.last().x, lassoPoints.last().y)
            canvas.drawLine(last.x, last.y, first.x, first.y, paint)
        }
    }

    /** قلم التحديد فوق الشاشة (خط متقطع بلون التمييز). */
    private fun screenDashPaint(): Paint {
        val d = resources.displayMetrics.density
        selRectPaint.strokeWidth = 2f * d
        selRectPaint.pathEffect = DashPathEffect(floatArrayOf(9f * d, 6f * d), 0f)
        return selRectPaint
    }

    private fun drawSelectionHighlight(canvas: Canvas, unit: Float, moving: Boolean) {
        val dx = if (moving) moveOffsetX else 0f
        val dy = if (moving) moveOffsetY else 0f
        overlayPaint.strokeJoin = Paint.Join.ROUND
        for (li in 0 until sketch.layerCount) {
            val l = sketch.layer(li)
            if (!l.visible) continue
            for (img in l.images) {
                if (!sketch.isImageSelected(img)) continue
                scratchRect.set(img.x + dx, img.y + dy, img.x + img.width + dx, img.y + img.height + dy)
                overlayPaint.color = 0xFF1E88E5.toInt()
                overlayPaint.alpha = 70
                overlayPaint.pathEffect = DashPathEffect(floatArrayOf(10f * unit, 7f * unit), 0f)
                overlayPaint.strokeWidth = 2f * unit
                overlayFill.color = 0x1E1E88E5
                canvas.drawRect(scratchRect, overlayFill)
                canvas.drawRect(scratchRect, overlayPaint)
            }
            for (s in l.strokes) {
                if (!sketch.isStrokeSelected(s) || s.isEmpty) continue
                highlightPaint.strokeWidth = s.uniformWidth() + 10f * unit
                if (s.points.size == 1) {
                    val p = s.points[0]
                    canvas.drawCircle(p.x + dx, p.y + dy, highlightPaint.strokeWidth * 0.5f, highlightPaint)
                } else {
                    scratchPath.reset()
                    scratchPath.moveTo(s.points[0].x + dx, s.points[0].y + dy)
                    for (i in 1 until s.points.size) scratchPath.lineTo(s.points[i].x + dx, s.points[i].y + dy)
                    canvas.drawPath(scratchPath, highlightPaint)
                }
            }
            for (t in l.texts) {
                if (!sketch.isTextSelected(t)) continue
                val b = t.bounds()
                scratchRect.set(b[0] + dx, b[1] + dy, b[2] + dx, b[3] + dy)
                overlayPaint.color = 0xFF1E88E5.toInt()
                overlayPaint.alpha = 180
                overlayPaint.pathEffect = DashPathEffect(floatArrayOf(10f * unit, 7f * unit), 0f)
                overlayPaint.strokeWidth = 2f * unit
                canvas.drawRect(scratchRect, overlayPaint)
            }
        }
    }

    private fun drawChecker(canvas: Canvas) {
        val cell = 14f * resources.displayMetrics.density
        val cols = (width / cell).toInt() + 1
        val rows = (height / cell).toInt() + 1
        canvas.drawColor(0xFFE2E4E6.toInt())
        for (r in 0 until rows) {
            for (c in (r and 1) until cols step 2) {
                canvas.drawRect(c * cell, r * cell, (c + 1) * cell, (r + 1) * cell, checkerLight)
            }
        }
    }

    private fun adaptiveSpacing(): Float {
        var s = 64f
        val sc = camera.scale.coerceAtLeast(0.001f)
        while (s * sc < 26f) s *= 2f
        while (s * sc > 112f) s /= 2f
        return s
    }

    /** حدود الشاشة في فضاء العالم [minX, minY, maxX, maxY] (يراعي الدوران). */
    private fun worldScreenBounds(): FloatArray {
        val c0 = camera.screenToWorld(0f, 0f)
        val c1 = camera.screenToWorld(width.toFloat(), 0f)
        val c2 = camera.screenToWorld(width.toFloat(), height.toFloat())
        val c3 = camera.screenToWorld(0f, height.toFloat())
        return floatArrayOf(
            min(min(c0.x, c1.x), min(c2.x, c3.x)),
            min(min(c0.y, c1.y), min(c2.y, c3.y)),
            max(max(c0.x, c1.x), max(c2.x, c3.x)),
            max(max(c0.y, c1.y), max(c2.y, c3.y))
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0 && oldh == 0 && w > 0 && h > 0 && !viewInitialized) {
            viewInitialized = true
            camera.tx = w / 2f
            camera.ty = h / 2f
        }
        notifyCamera()
    }

    private var viewInitialized = false

    // ---------------- اللمس ----------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // لمسة سحب اللون: تُستهلك كاملةً (ضغط/سحب/رفع) دون رسم
        if (pickingTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                pickingTouch = false
            }
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (eyedropperActive) {
                    pickingTouch = true
                    pickColorAt(event.getX(0), event.getY(0))
                    return true
                }
                gestureMode = false
                drawingPointerId = event.getPointerId(0)
                handleDown(event, 0)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                cancelLive()
                if (selecting) selecting = false
                if (lassoDrawing) { lassoDrawing = false; lassoPoints.clear() }
                if (movingSelection) {
                    movingSelection = false
                    moveOffsetX = 0f
                    moveOffsetY = 0f
                }
                showEraser = false
                gestureMode = true
                updateGestureRefs(event)
            }

            MotionEvent.ACTION_MOVE -> handleMove(event)

            MotionEvent.ACTION_POINTER_UP -> { /* نُبقي وضع الإيماءة حتى رفع آخر إصبع */ }

            MotionEvent.ACTION_UP -> {
                if (gestureMode) {
                    gestureMode = false
                    drawingPointerId = -1
                } else {
                    handleUp(event)
                }
                invalidate()
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelLive()
                gestureMode = false
                selecting = false
                lassoDrawing = false
                lassoPoints.clear()
                movingSelection = false
                moveOffsetX = 0f
                moveOffsetY = 0f
                showEraser = false
                drawingPointerId = -1
                invalidate()
            }
        }
        return true
    }

    /** يرسم اللوحة الحالية في صورة مؤقتة ويسحب لون البكسل عند نقطة اللمس (منتقي الألوان). */
    private fun pickColorAt(sx: Float, sy: Float) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val bmp = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (t: Throwable) {
            return
        }
        try {
            draw(Canvas(bmp))
            val px = sx.toInt().coerceIn(0, w - 1)
            val py = sy.toInt().coerceIn(0, h - 1)
            val pixel = bmp.getPixel(px, py)
            val picked = Color.rgb(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            eyedropperActive = false
            onColorPicked?.invoke(picked)
        } finally {
            bmp.recycle()
        }
    }

    private class Hit(val stroke: Stroke?, val text: TextItem?, val image: ImageItem?)

    private fun density(): Float = resources.displayMetrics.density

    private fun eraserRadiusWorld(): Float = eraserSizeDp * density() / camera.scale.coerceAtLeast(0.001f)

    private fun hitRadiusWorld(): Float = 14f * density() / camera.scale.coerceAtLeast(0.001f)

    private fun itemAt(wx: Float, wy: Float): Hit? {
        val r = hitRadiusWorld()
        for (li in sketch.layerCount - 1 downTo 0) {
            val l = sketch.layer(li)
            if (!l.visible || l.locked) continue
            for (ti in l.texts.indices.reversed()) {
                val t = l.texts[ti]
                if (t.contains(wx, wy, r * 0.35f)) return Hit(null, t, null)
            }
            for (si in l.strokes.indices.reversed()) {
                val s = l.strokes[si]
                if (s.containsPoint(wx, wy, r)) return Hit(s, null, null)
            }
            for (ii in l.images.indices.reversed()) {
                val img = l.images[ii]
                if (img.contains(wx, wy, r * 0.25f)) return Hit(null, null, img)
            }
        }
        return null
    }

    private fun textAt(wx: Float, wy: Float): TextItem? {
        val r = hitRadiusWorld() * 0.35f
        for (li in sketch.layerCount - 1 downTo 0) {
            val l = sketch.layer(li)
            if (!l.visible || l.locked) continue
            for (ti in l.texts.indices.reversed()) {
                val t = l.texts[ti]
                if (t.contains(wx, wy, r)) return t
            }
        }
        return null
    }

    private fun handleDown(event: MotionEvent, idx: Int) {
        val sx = event.getX(idx)
        val sy = event.getY(idx)
        when (tool) {
            StrokeTool.SELECT -> {
                val w = camera.screenToWorld(sx, sy)
                val hit = itemAt(w.x, w.y)
                if (hit != null) {
                    val already = (hit.stroke != null && sketch.isStrokeSelected(hit.stroke)) ||
                        (hit.text != null && sketch.isTextSelected(hit.text)) ||
                        (hit.image != null && sketch.isImageSelected(hit.image))
                    if (!already) {
                        sketch.selectOnly(
                            listOfNotNull(hit.stroke),
                            listOfNotNull(hit.text),
                            listOfNotNull(hit.image)
                        )
                        onSelectionChanged?.invoke()
                    }
                    movingSelection = true
                    lastMoveX = w.x
                    lastMoveY = w.y
                    moveTotalX = 0f
                    moveTotalY = 0f
                    moveOffsetX = 0f
                    moveOffsetY = 0f
                } else if (lassoMode) {
                    lassoDrawing = true
                    lassoPoints.clear()
                    lassoPoints.add(w)
                } else {
                    selecting = true
                    rectStartX = sx
                    rectStartY = sy
                    rectCurX = sx
                    rectCurY = sy
                }
            }
            StrokeTool.ERASER -> {
                showEraser = true
                eraseAt(sx, sy)
            }
            StrokeTool.TEXT -> {
                textDownX = sx
                textDownY = sy
                textMoved = false
            }
            StrokeTool.PEN, StrokeTool.HIGHLIGHTER -> {
                if (sketch.layer(sketch.activeLayerIndex).locked) {
                    onLayerLocked?.invoke()
                    return
                }
                val center = camera.screenToWorld(width / 2f, height / 2f)
                symAxisX = center.x
                symAxisY = center.y
                val w = camera.screenToWorld(sx, sy)
                val p = pressureOf(event, idx, 0.5f)
                val id = if (tool == StrokeTool.HIGHLIGHTER) BrushLibrary.DEFAULT_ID else brushId
                liveStroke = Stroke(tool, strokeColor, strokeWidth, brushId = id, opacity = strokeOpacity).apply {
                    add(w.x, w.y, p)
                }
            }
        }
        invalidate()
    }

    private fun pressureOf(event: MotionEvent, idx: Int, previous: Float): Float {
        if (!usePressure) return 0.6f
        val raw = try { event.getPressure(idx) } catch (e: Exception) { 1f }
        val p = if (raw <= 0.02f) 0.5f else raw.coerceIn(0.05f, 1f)
        return PressureInk.smoothPressure(p, previous)
    }

    private fun handleMove(event: MotionEvent) {
        if (gestureMode) {
            updateGesture(event)
            return
        }
        when (tool) {
            StrokeTool.SELECT -> {
                if (movingSelection) {
                    val idx = event.findPointerIndex(drawingPointerId).let { if (it < 0) 0 else it }
                    val w = camera.screenToWorld(event.getX(idx), event.getY(idx))
                    val dx = w.x - lastMoveX
                    val dy = w.y - lastMoveY
                    moveOffsetX += dx
                    moveOffsetY += dy
                    moveTotalX += dx
                    moveTotalY += dy
                    lastMoveX = w.x
                    lastMoveY = w.y
                    invalidate()
                } else if (selecting) {
                    rectCurX = event.x
                    rectCurY = event.y
                    invalidate()
                } else if (lassoDrawing) {
                    val w = camera.screenToWorld(event.x, event.y)
                    val last = lassoPoints.lastOrNull()
                    val minDist = 3f * density() / camera.scale
                    if (last == null || hypot((w.x - last.x).toDouble(), (w.y - last.y).toDouble()) >= minDist) {
                        if (lassoPoints.size < 1500) lassoPoints.add(w)
                        invalidate()
                    }
                }
                return
            }
            StrokeTool.TEXT -> {
                val dx = event.x - textDownX
                val dy = event.y - textDownY
                if (dx * dx + dy * dy > (10f * density()) * (10f * density())) textMoved = true
                return
            }
            StrokeTool.ERASER -> {
                val idx = event.findPointerIndex(drawingPointerId).let { if (it < 0) 0 else it }
                eraseAt(event.getX(idx), event.getY(idx))
                invalidate()
                return
            }
            else -> {}
        }
        val idx = event.findPointerIndex(drawingPointerId)
        if (idx < 0) return
        val stroke = liveStroke ?: return
        val sx = event.getX(idx)
        val sy = event.getY(idx)
        val last = stroke.points.last()
        val lastScreen = camera.worldToScreen(last.x, last.y)
        val dx = lastScreen.x - sx
        val dy = lastScreen.y - sy
        if (dx * dx + dy * dy >= 2.25f) { // > 1.5px على الشاشة
            val w = camera.screenToWorld(sx, sy)
            val p = pressureOf(event, idx, last.pressure)
            stroke.add(w.x, w.y, p)
            invalidate()
        }
    }

    private fun handleUp(event: MotionEvent) {
        when (tool) {
            StrokeTool.SELECT -> {
                when {
                    movingSelection -> {
                        movingSelection = false
                        if (abs(moveTotalX) > 0.01f || abs(moveTotalY) > 0.01f) {
                            if (sketch.moveSelection(moveTotalX, moveTotalY) > 0) onHistoryChanged?.invoke()
                            onSelectionChanged?.invoke()
                        }
                        moveOffsetX = 0f
                        moveOffsetY = 0f
                    }
                    selecting -> {
                        selecting = false
                        val drag = hypot((rectCurX - rectStartX).toDouble(), (rectCurY - rectStartY).toDouble())
                        if (drag < 10f * density()) {
                            if (sketch.hasSelection) {
                                sketch.clearSelection()
                                onSelectionChanged?.invoke()
                            }
                        } else {
                            val w0 = camera.screenToWorld(rectStartX, rectStartY)
                            val w1 = camera.screenToWorld(rectCurX, rectCurY)
                            sketch.selectInRect(
                                min(w0.x, w1.x), min(w0.y, w1.y),
                                max(w0.x, w1.x), max(w0.y, w1.y)
                            )
                            onSelectionChanged?.invoke()
                        }
                    }
                    lassoDrawing -> {
                        lassoDrawing = false
                        if (lassoPoints.size >= 3) sketch.selectLasso(lassoPoints.toList()) else sketch.clearSelection()
                        lassoPoints.clear()
                        onSelectionChanged?.invoke()
                    }
                }
                return
            }
            StrokeTool.TEXT -> {
                showEraser = false
                if (!textMoved) {
                    val w = camera.screenToWorld(textDownX, textDownY)
                    val hitText = textAt(w.x, w.y)
                    if (hitText != null) onTextEdit?.invoke(hitText)
                    else onTextTap?.invoke(w.x, w.y)
                }
                return
            }
            StrokeTool.ERASER -> {
                showEraser = false
                return
            }
            else -> {}
        }
        commitLive()
    }

    private fun eraseAt(sx: Float, sy: Float) {
        val w = camera.screenToWorld(sx, sy)
        eraserX = w.x
        eraserY = w.y
        showEraser = true
        if (sketch.eraseAt(w.x, w.y, eraserRadiusWorld()) > 0) {
            if (sketch.hasSelection) onSelectionChanged?.invoke()
            onHistoryChanged?.invoke()
        }
    }

    private fun commitLive() {
        val s = liveStroke ?: return
        liveStroke = null
        if (s.isEmpty) return

        var finalPts: List<StrokePoint>
        if (shapeGuide != ShapeGuide.FREEHAND && s.points.size >= 2) {
            finalPts = ShapeSnapper.applyGuide(s.points, shapeGuide)
            if (shapeGuide == ShapeGuide.ARC && smoothingLevel > 0) {
                finalPts = StrokeSmoother.chaikin(finalPts, min(smoothingLevel, 1))
            }
        } else {
            val raw = s.points.toList()
            val detected: List<StrokePoint>? =
                if (autoShape && s.tool == StrokeTool.PEN) ShapeSnapper.autoDetect(raw) else null
            finalPts = when {
                detected != null -> detected
                smoothingLevel > 0 -> StrokeSmoother.chaikin(raw, smoothingLevel)
                else -> raw
            }
        }

        val built = Stroke(s.tool, s.color, s.baseWidth, ArrayList(finalPts), s.brushId, s.opacity)
        if (built.isEmpty) return

        val group = ArrayList<Stroke>(4)
        group.add(built)
        if (symmetryMode != Symmetry.Mode.NONE) {
            for (mode in Symmetry.mirrorModes(symmetryMode)) {
                Symmetry.mirroredStroke(built, mode, symAxisX, symAxisY)?.let { group.add(it) }
            }
        }
        if (sketch.addStrokeGroup(group) > 0) onHistoryChanged?.invoke()
    }

    private fun cancelLive() {
        liveStroke = null
    }

    // ---------------- إيماءات إصبعين (تحريك + تكبير + تدوير) ----------------

    private fun span(event: MotionEvent): Float {
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return hypot(dx.toDouble(), dy.toDouble()).toFloat()
    }

    private fun angleOf(event: MotionEvent): Float {
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun updateGestureRefs(event: MotionEvent) {
        if (event.pointerCount >= 2) {
            lastFocusX = (event.getX(0) + event.getX(1)) / 2f
            lastFocusY = (event.getY(0) + event.getY(1)) / 2f
            lastSpan = span(event)
            lastAngle = angleOf(event)
        }
    }

    private fun updateGesture(event: MotionEvent) {
        if (event.pointerCount < 2) return
        val fx = (event.getX(0) + event.getX(1)) / 2f
        val fy = (event.getY(0) + event.getY(1)) / 2f
        camera.panBy(fx - lastFocusX, fy - lastFocusY)
        val newSpan = span(event)
        if (!zoomLocked && lastSpan > 0.5f && newSpan > 0.5f) {
            camera.zoomAt(newSpan / lastSpan, fx, fy)
        }
        if (!rotationLocked) {
            val delta = Camera.normalizeAngle(angleOf(event) - lastAngle)
            if (abs(delta) > 0.05f) camera.rotateBy(delta, fx, fy)
        }
        lastFocusX = fx
        lastFocusY = fy
        lastSpan = newSpan
        lastAngle = angleOf(event)
        notifyCamera()
    }

    // ---------------- أوامر عامة ----------------

    fun undo() {
        if (sketch.undo()) {
            invalidate()
            onHistoryChanged?.invoke()
            onSelectionChanged?.invoke()
        }
    }

    fun redo() {
        if (sketch.redo()) {
            invalidate()
            onHistoryChanged?.invoke()
            onSelectionChanged?.invoke()
        }
    }

    fun clearAll() {
        if (sketch.clear() > 0) {
            invalidate()
            onHistoryChanged?.invoke()
            onSelectionChanged?.invoke()
        }
    }

    fun zoomBy(factor: Float) {
        if (zoomLocked) return
        camera.zoomAt(factor, width / 2f, height / 2f)
        notifyCamera()
    }

    fun rotateView(deltaDeg: Float) {
        if (rotationLocked) return
        camera.rotateBy(deltaDeg, width / 2f, height / 2f)
        notifyCamera()
    }

    fun resetRotation() {
        camera.resetRotation(width / 2f, height / 2f)
        notifyCamera()
    }

    fun notifyCamera() {
        invalidate()
        onCameraChanged?.invoke(camera.scale, camera.rotation)
    }

    /** ملاءمة كل المحتوى الظاهر (أو الإطار إن وُجد). */
    fun fitToContent(): Boolean {
        val b = sketch.contentBounds(useArtboard = false) ?: return false
        camera.fitToBounds(b[0], b[1], b[2], b[3], width.toFloat(), height.toFloat())
        notifyCamera()
        return true
    }

    /** ملاءمة إطار العمل. */
    fun fitToArtboard(): Boolean {
        val ab = sketch.artboard ?: return false
        camera.fitToBounds(0f, 0f, ab.width, ab.height, width.toFloat(), height.toFloat())
        notifyCamera()
        return true
    }

    /** نسخة مستقلة من المستند (للتصدير في خيط خلفي). */
    fun snapshotSketch(): Sketch? = try {
        Sketch.fromDocument(SketchSerializer.parse(SketchSerializer.serialize(sketch)))
    } catch (e: Exception) {
        null
    }

    /** يرسم محتوى المستند فقط (للتصدير المتجهي/الملفات). */
    fun contentWorldBounds(): FloatArray? = sketch.contentBounds(useArtboard = sketch.artboard != null)
}
