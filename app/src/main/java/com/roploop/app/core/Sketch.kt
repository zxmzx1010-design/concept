package com.roploop.app.core

import kotlin.math.max
import kotlin.math.min

/** بيانات طبقة بعد التحليل من الملف. */
data class ParsedLayer(
    val name: String,
    val visible: Boolean,
    val strokes: List<Stroke>,
    val locked: Boolean = false,
    val texts: List<TextItem> = emptyList(),
    val images: List<ImageItem> = emptyList()
)

/** مستند كامل: خلفية + طبقات + ورق + إطار عمل اختياري. */
data class DocumentData(
    val background: BackgroundStyle,
    val layers: List<ParsedLayer>,
    val paper: PaperStyle = PaperStyle.WHITE,
    val paperColor: Int = 0,
    val artboard: Artboard? = null
)

/** عناصر الحافظة الداخلية للنسخ واللصق (تعمل بين الكتب أيضاً). */
data class ClipboardContent(
    val strokes: List<Stroke>,
    val texts: List<TextItem>,
    val images: List<ImageItem>
)

object RoploopClipboard {
    var content: ClipboardContent? = null

    fun hasContent(): Boolean {
        val c = content ?: return false
        return c.strokes.isNotEmpty() || c.texts.isNotEmpty() || c.images.isNotEmpty()
    }

    fun clear() {
        content = null
    }
}

/**
 * المستند: طبقات + محتوى (خطوط، نصوص، صور) + تحديد + سجل تراجع/إعادة.
 *
 * التراجع يعتمد لقطات كاملة للمستند (نسخ قوائم المراجع فقط — العناصر
 * ثابتة بعد الاعتماد، فاللقطة رخيصة ودقيقة).
 */
class Sketch(private val maxHistory: Int = 1000) {

    private class LayerSnapshot(
        val name: String,
        val visible: Boolean,
        val locked: Boolean,
        val strokes: List<Stroke>,
        val texts: List<TextItem>,
        val images: List<ImageItem>
    )

    private val layers = mutableListOf(Layer("Layer 1"))
    private var activeIndex = 0

    /** تغيير الخلفية والورق والإطار إعداد عرض وليس محتوى (بلا سجل تراجع). */
    var background: BackgroundStyle = BackgroundStyle.DOTS
    var paper: PaperStyle = PaperStyle.WHITE
    var paperColor: Int = 0xFFF4EDDD.toInt()
    var artboard: Artboard? = null

    private val undoStack = ArrayDeque<List<LayerSnapshot>>()
    private val redoStack = ArrayDeque<List<LayerSnapshot>>()

    private fun snapshot(): List<LayerSnapshot> =
        layers.map { LayerSnapshot(it.name, it.visible, it.locked, it.strokes.toList(), it.texts.toList(), it.images.toList()) }

    private fun applySnapshot(state: List<LayerSnapshot>) {
        layers.clear()
        for (ls in state) {
            layers.add(Layer(ls.name).apply {
                visible = ls.visible
                locked = ls.locked
                strokes.addAll(ls.strokes)
                texts.addAll(ls.texts)
                images.addAll(ls.images)
            })
        }
        if (layers.isEmpty()) layers.add(Layer("Layer 1"))
        activeIndex = activeIndex.coerceIn(0, layers.size - 1)
    }

    private fun mutate(block: () -> Unit) {
        undoStack.addLast(snapshot())
        if (undoStack.size > maxHistory) undoStack.removeFirst()
        redoStack.clear()
        block()
    }

    // ---------------- طبقات ----------------

    val layerCount: Int get() = layers.size

    fun layer(index: Int): Layer = layers[index.coerceIn(0, layers.size - 1)]

    val activeLayerIndex: Int get() = activeIndex

    fun setActiveLayer(index: Int) {
        activeIndex = index.coerceIn(0, layers.size - 1)
    }

    fun layerHasContent(index: Int): Boolean =
        index in layers.indices && !layers[index].isEmpty

    /** كل الخطوط عبر كل الطبقات بترتيبها (للحفظ والتصدير). */
    fun allStrokes(): List<Stroke> = layers.flatMap { it.strokes }

    /** الخطوط المرئية فقط بترتيب الرسم (للرسم والتصدير المرئي). */
    fun visibleStrokes(): List<Stroke> = layers.filter { it.visible }.flatMap { it.strokes }

    fun allTexts(): List<TextItem> = layers.flatMap { it.texts }

    fun visibleTexts(): List<TextItem> = layers.filter { it.visible }.flatMap { it.texts }

    fun allImages(): List<ImageItem> = layers.flatMap { it.images }

    fun visibleImages(): List<ImageItem> = layers.filter { it.visible }.flatMap { it.images }

    fun totalItemCount(): Int = layers.sumOf { it.strokes.size + it.texts.size + it.images.size }

    /** يضيف طبقة جديدة فوق الجميع ويعيّنها نشطة. يرجع فهرسها. */
    fun addLayer(): Int {
        var idx = layers.size + 1
        while (layers.any { it.name == "Layer $idx" }) idx++
        val name = "Layer $idx"
        mutate {
            layers.add(Layer(name))
            activeIndex = layers.size - 1
        }
        return layers.size - 1
    }

    /** يحذف طبقة. مرفوض إذا كانت الأخيرة. */
    fun removeLayer(index: Int): Boolean {
        if (layers.size <= 1) return false
        if (index !in layers.indices) return false
        mutate { layers.removeAt(index) }
        activeIndex = activeIndex.coerceIn(0, layers.size - 1)
        selectedStrokes.removeAll { s -> layers.none { l -> l.strokes.any { it === s } } }
        selectedTexts.clear()
        selectedImages.clear()
        return true
    }

    fun setLayerVisible(index: Int, visible: Boolean) {
        if (index !in layers.indices) return
        if (layers[index].visible == visible) return
        mutate { layers[index].visible = visible }
    }

    fun setLayerLocked(index: Int, locked: Boolean) {
        if (index !in layers.indices) return
        if (layers[index].locked == locked) return
        mutate { layers[index].locked = locked }
    }

    /** إعادة تسمية طبقة. ترجع false للاسم الفارغ أو الفهرس الخاطئ. */
    fun renameLayer(index: Int, newName: String): Boolean {
        if (index !in layers.indices) return false
        val clean = newName.trim().replace('|', ' ').replace('\n', ' ')
        if (clean.isEmpty()) return false
        if (layers[index].name == clean) return true
        mutate { layers[index].name = clean }
        return true
    }

    /** مسح محتوى طبقة واحدة (خطوط + نصوص + صور). يرجع عدد العناصر المحذوفة. */
    fun clearLayer(index: Int): Int {
        if (index !in layers.indices) return 0
        val l = layers[index]
        val n = l.strokes.size + l.texts.size + l.images.size
        if (n == 0) return 0
        mutate {
            l.strokes.clear()
            l.texts.clear()
            l.images.clear()
        }
        clearSelection()
        return n
    }

    /** تكرار طبقة كاملة فوقها وتعيين النسخة نشطة. يرجع فهرس النسخة أو -1. */
    fun duplicateLayer(index: Int): Int {
        if (index !in layers.indices) return -1
        val src = layers[index]
        var n = 1
        var name = "${src.name} copy"
        while (layers.any { it.name == name }) {
            n++
            name = "${src.name} copy $n"
        }
        val copy = Layer(name).apply {
            visible = src.visible
            locked = src.locked
            strokes.addAll(src.strokes)
            texts.addAll(src.texts)
            images.addAll(src.images)
        }
        mutate {
            layers.add(index + 1, copy)
            activeIndex = index + 1
        }
        clearSelection()
        return index + 1
    }

    /** يدمج الطبقة index في الطبقة التي تحتها (index - 1). */
    fun mergeLayerDown(index: Int): Boolean {
        if (index !in 1 until layers.size) return false
        mutate {
            val upper = layers[index]
            val lower = layers[index - 1]
            lower.strokes.addAll(upper.strokes)
            lower.texts.addAll(upper.texts)
            lower.images.addAll(upper.images)
            layers.removeAt(index)
        }
        activeIndex = (index - 1).coerceIn(0, layers.size - 1)
        clearSelection()
        return true
    }

    /** يعيد ترتيب الطبقات: from إلى الموضع to. */
    fun moveLayer(from: Int, to: Int): Boolean {
        if (from !in layers.indices || to !in layers.indices || from == to) return false
        mutate {
            val moved = layers.removeAt(from)
            layers.add(to, moved)
        }
        activeIndex = when {
            activeIndex == from -> to
            from < activeIndex && to >= activeIndex -> activeIndex - 1
            from > activeIndex && to <= activeIndex -> activeIndex + 1
            else -> activeIndex
        }
        return true
    }

    fun moveLayerUp(index: Int): Boolean = moveLayer(index, index + 1)

    fun moveLayerDown(index: Int): Boolean = moveLayer(index, index - 1)

    // ---------------- محتوى: خطوط ----------------

    /** يضيف خطاً إلى الطبقة النشطة. يرجع false إذا كان الخط فارغاً أو الطبقة مقفولة. */
    fun addStroke(stroke: Stroke): Boolean {
        if (stroke.isEmpty || layers[activeIndex].locked) return false
        mutate { layers[activeIndex].strokes.add(stroke) }
        return true
    }

    /** يضيف عدة خطوط كخطوة تراجع واحدة (للتماثل). يرجع عدد المضاف. */
    fun addStrokeGroup(strokes: List<Stroke>): Int {
        if (layers[activeIndex].locked) return 0
        val nonEmpty = strokes.filter { !it.isEmpty }
        if (nonEmpty.isEmpty()) return 0
        mutate {
            for (s in nonEmpty) layers[activeIndex].strokes.add(s)
        }
        return nonEmpty.size
    }

    /** يمسح الخطوط الملامسة في الطبقات المرئية غير المقفولة فقط. يرجع عدد المحذوف. */
    fun eraseAt(x: Float, y: Float, radius: Float): Int {
        var removed = 0
        for (l in layers) {
            if (!l.visible || l.locked) continue
            for (s in l.strokes) {
                if (s.containsPoint(x, y, radius)) removed++
            }
        }
        if (removed == 0) return 0
        mutate {
            for (l in layers) {
                if (!l.visible || l.locked) continue
                val hit = l.strokes.filter { it.containsPoint(x, y, radius) }
                l.strokes.removeAll(HashSet(hit))
            }
        }
        return removed
    }

    /** يمسح كل المحتوى (خطوط ونصوص وصور) في كل الطبقات. يرجع عدد العناصر المحذوفة. */
    fun clear(): Int {
        val n = totalItemCount()
        if (n == 0) return 0
        mutate {
            for (l in layers) {
                l.strokes.clear()
                l.texts.clear()
                l.images.clear()
            }
        }
        clearSelection()
        return n
    }

    /** مسح سريع انتقائي (Quick Clear): خطوط/نصوص/صور. خطوة تراجع واحدة. */
    fun clearContent(clearStrokes: Boolean, clearTexts: Boolean, clearImages: Boolean): Int {
        var n = 0
        for (l in layers) {
            if (clearStrokes) n += l.strokes.size
            if (clearTexts) n += l.texts.size
            if (clearImages) n += l.images.size
        }
        if (n == 0) return 0
        mutate {
            for (l in layers) {
                if (clearStrokes) l.strokes.clear()
                if (clearTexts) l.texts.clear()
                if (clearImages) l.images.clear()
            }
        }
        clearSelection()
        return n
    }

    // ---------------- محتوى: نصوص ----------------

    fun addText(item: TextItem): Boolean {
        if (item.text.isBlank() || layers[activeIndex].locked) return false
        mutate { layers[activeIndex].texts.add(item) }
        return true
    }

    /** يستبدل نصاً بنسخة معدلة (نفس المرجع أو نفس القيمة). */
    fun replaceText(old: TextItem, new: TextItem): Boolean {
        if (new.text.isBlank()) return removeText(old)
        var li = -1
        var idx = -1
        for ((i, l) in layers.withIndex()) {
            val k = indexOfIdentity(l.texts, old)
            if (k >= 0) { li = i; idx = k; break }
        }
        if (li < 0) {
            for ((i, l) in layers.withIndex()) {
                val k = l.texts.indexOf(old)
                if (k >= 0) { li = i; idx = k; break }
            }
        }
        if (li < 0) return false
        val targetLayer = li
        val targetIdx = idx
        mutate { layers[targetLayer].texts[targetIdx] = new }
        if (selectedTexts.remove(old)) selectedTexts.add(new)
        return true
    }

    fun removeText(item: TextItem): Boolean {
        var removed = false
        for (l in layers) {
            if (l.locked) continue
            if (indexOfIdentity(l.texts, item) >= 0 || l.texts.contains(item)) {
                removed = true
                break
            }
        }
        if (!removed) return false
        mutate {
            for (l in layers) {
                if (l.locked) continue
                val idx = indexOfIdentity(l.texts, item).let { if (it >= 0) it else l.texts.indexOf(item) }
                if (idx >= 0) l.texts.removeAt(idx)
            }
        }
        selectedTexts.remove(item)
        return true
    }

    // ---------------- محتوى: صور ----------------

    fun addImage(item: ImageItem): Boolean {
        if (item.width <= 0f || item.height <= 0f || item.data.isEmpty()) return false
        if (layers[activeIndex].locked) return false
        mutate { layers[activeIndex].images.add(item) }
        return true
    }

    fun replaceImage(old: ImageItem, new: ImageItem): Boolean {
        var li = -1
        var idx = -1
        for ((i, l) in layers.withIndex()) {
            val k = indexOfIdentity(l.images, old)
            if (k >= 0) { li = i; idx = k; break }
        }
        if (li < 0) {
            for ((i, l) in layers.withIndex()) {
                val k = l.images.indexOf(old)
                if (k >= 0) { li = i; idx = k; break }
            }
        }
        if (li < 0) return false
        val targetLayer = li
        val targetIdx = idx
        mutate { layers[targetLayer].images[targetIdx] = new }
        if (selectedImages.remove(old)) selectedImages.add(new)
        return true
    }

    private fun <T> indexOfIdentity(list: List<T>, item: T): Int {
        for (i in list.indices) if (list[i] === item) return i
        return -1
    }

    // ---------------- التحديد ----------------

    private val selectedStrokes = HashSet<Stroke>()
    private val selectedTexts = HashSet<TextItem>()
    private val selectedImages = HashSet<ImageItem>()

    /** الخطوط المحددة حالياً (نسخة آمنة). */
    val selection: Set<Stroke> get() = HashSet(selectedStrokes)
    val selectedTextItems: Set<TextItem> get() = HashSet(selectedTexts)
    val selectedImageItems: Set<ImageItem> get() = HashSet(selectedImages)

    val hasSelection: Boolean
        get() = selectedStrokes.isNotEmpty() || selectedTexts.isNotEmpty() || selectedImages.isNotEmpty()

    val selectionCount: Int
        get() = selectedStrokes.size + selectedTexts.size + selectedImages.size

    fun isStrokeSelected(s: Stroke): Boolean = selectedStrokes.contains(s)
    fun isTextSelected(t: TextItem): Boolean = selectedTexts.contains(t)
    fun isImageSelected(i: ImageItem): Boolean = selectedImages.contains(i)

    fun selectStrokes(strokes: List<Stroke>) {
        selectedStrokes.clear()
        selectedTexts.clear()
        selectedImages.clear()
        selectedStrokes.addAll(strokes)
    }

    fun selectOnly(strokes: List<Stroke>, texts: List<TextItem>, images: List<ImageItem>) {
        selectedStrokes.clear()
        selectedTexts.clear()
        selectedImages.clear()
        selectedStrokes.addAll(strokes)
        selectedTexts.addAll(texts)
        selectedImages.addAll(images)
    }

    /** يحدد العناصر التي تمر نقطة/حدودها داخل المستطيل العالمي. يرجع عدد المحدد. */
    fun selectInRect(minX: Float, minY: Float, maxX: Float, maxY: Float): Int {
        selectedStrokes.clear()
        selectedTexts.clear()
        selectedImages.clear()
        for (l in layers) {
            if (l.locked) continue
            for (s in l.strokes) {
                if (s.points.any { it.x >= minX && it.x <= maxX && it.y >= minY && it.y <= maxY }) {
                    selectedStrokes.add(s)
                }
            }
            for (t in l.texts) {
                if (rectsOverlap(minX, minY, maxX, maxY, t.bounds())) selectedTexts.add(t)
            }
            for (img in l.images) {
                if (rectsOverlap(minX, minY, maxX, maxY, img.bounds())) selectedImages.add(img)
            }
        }
        return selectionCount
    }

    /** تحديد حر (Lasso): كل عنصر يقع داخل/يمر عبر المضلع المحدب أو المقعر. */
    fun selectLasso(polygon: List<Vec2>): Int {
        selectedStrokes.clear()
        selectedTexts.clear()
        selectedImages.clear()
        if (polygon.size < 3) return 0
        for (l in layers) {
            if (l.locked) continue
            for (s in l.strokes) {
                if (s.points.any { pointInPolygon(it.x, it.y, polygon) }) selectedStrokes.add(s)
            }
            for (t in l.texts) {
                val b = t.bounds()
                if (pointInPolygon((b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f, polygon)) selectedTexts.add(t)
            }
            for (img in l.images) {
                val b = img.bounds()
                if (pointInPolygon((b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f, polygon)) selectedImages.add(img)
            }
        }
        return selectionCount
    }

    /** يحدد كل عناصر الطبقة النشطة (Select > All). */
    fun selectAll(): Int {
        clearSelection()
        if (layers[activeIndex].locked) return 0
        val l = layers[activeIndex]
        selectOnly(l.strokes.toList(), l.texts.toList(), l.images.toList())
        return selectionCount
    }

    fun clearSelection() {
        selectedStrokes.clear()
        selectedTexts.clear()
        selectedImages.clear()
    }

    fun selectionBounds(): FloatArray? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        fun include(b: FloatArray?) {
            if (b == null) return
            minX = min(minX, b[0])
            minY = min(minY, b[1])
            maxX = max(maxX, b[2])
            maxY = max(maxY, b[3])
        }
        for (s in selectedStrokes) include(s.bounds())
        for (t in selectedTexts) include(t.bounds())
        for (i in selectedImages) include(i.bounds())
        if (minX > maxX) return null
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    // ---------------- عمليات التحديد ----------------

    private fun translateStroke(s: Stroke, dx: Float, dy: Float): Stroke =
        Stroke.fromPoints(
            s.tool, s.color, s.baseWidth,
            s.points.map { StrokePoint(it.x + dx, it.y + dy, it.pressure) },
            s.brushId, s.opacity
        )

    /**
     * يحرك المحدد (خطوط + نصوص + صور) بإزاحة — ينشئ نسخاً جديدة دون تعديل
     * القديمة (فتبقى لقطات التراجع سليمة). خطوة تراجع واحدة.
     */
    fun moveSelection(dx: Float, dy: Float): Int {
        if (!hasSelection || (dx == 0f && dy == 0f)) return 0
        val strokeRepl = HashMap<Stroke, Stroke>()
        val textRepl = HashMap<TextItem, TextItem>()
        val imageRepl = HashMap<ImageItem, ImageItem>()
        for (l in layers) {
            for (s in l.strokes) if (selectedStrokes.contains(s)) strokeRepl[s] = translateStroke(s, dx, dy)
            for (t in l.texts) if (selectedTexts.contains(t)) textRepl[t] = t.copy(x = t.x + dx, y = t.y + dy)
            for (img in l.images) if (selectedImages.contains(img)) imageRepl[img] = img.copy(x = img.x + dx, y = img.y + dy)
        }
        if (strokeRepl.isEmpty() && textRepl.isEmpty() && imageRepl.isEmpty()) return 0
        var count = 0
        mutate {
            for (l in layers) {
                for (i in l.strokes.indices) {
                    val r = strokeRepl[l.strokes[i]]
                    if (r != null) { l.strokes[i] = r; count++ }
                }
                for (i in l.texts.indices) {
                    val r = textRepl[l.texts[i]]
                    if (r != null) { l.texts[i] = r; count++ }
                }
                for (i in l.images.indices) {
                    val r = imageRepl[l.images[i]]
                    if (r != null) { l.images[i] = r; count++ }
                }
            }
        }
        selectedStrokes.clear()
        selectedStrokes.addAll(strokeRepl.values)
        selectedTexts.clear()
        selectedTexts.addAll(textRepl.values)
        selectedImages.clear()
        selectedImages.addAll(imageRepl.values)
        return count
    }

    /** ينسخ عناصر التحديد ويكرّرها ملاصقة (Duplicate) في نفس الطبقات. */
    fun duplicateSelection(dx: Float = 12f, dy: Float = 12f): Int {
        if (!hasSelection) return 0
        val addStrokes = ArrayList<Pair<Int, Stroke>>()
        val addTexts = ArrayList<Pair<Int, TextItem>>()
        val addImages = ArrayList<Pair<Int, ImageItem>>()
        for (li in layers.indices) {
            val l = layers[li]
            if (l.locked) continue
            for (s in l.strokes) if (selectedStrokes.contains(s)) addStrokes.add(li to translateStroke(s, dx, dy))
            for (t in l.texts) if (selectedTexts.contains(t)) addTexts.add(li to t.copy(x = t.x + dx, y = t.y + dy))
            for (img in l.images) if (selectedImages.contains(img)) addImages.add(li to img.copy(x = img.x + dx, y = img.y + dy))
        }
        val total = addStrokes.size + addTexts.size + addImages.size
        if (total == 0) return 0
        mutate {
            for ((li, s) in addStrokes) layers[li].strokes.add(s)
            for ((li, t) in addTexts) layers[li].texts.add(t)
            for ((li, img) in addImages) layers[li].images.add(img)
        }
        selectedStrokes.clear()
        selectedStrokes.addAll(addStrokes.map { it.second })
        selectedTexts.clear()
        selectedTexts.addAll(addTexts.map { it.second })
        selectedImages.clear()
        selectedImages.addAll(addImages.map { it.second })
        return total
    }

    /** ينسخ المحدد إلى الحافظة الداخلية (تعمل بين الكتب). يرجع عدد العناصر. */
    fun copySelection(): Int {
        if (!hasSelection) return 0
        val strokes = ArrayList<Stroke>()
        val texts = ArrayList<TextItem>()
        val images = ArrayList<ImageItem>()
        for (l in layers) {
            for (s in l.strokes) if (selectedStrokes.contains(s)) strokes.add(translateStroke(s, 0f, 0f))
            for (t in l.texts) if (selectedTexts.contains(t)) texts.add(t)
            for (img in l.images) if (selectedImages.contains(img)) images.add(img)
        }
        val total = strokes.size + texts.size + images.size
        if (total == 0) return 0
        RoploopClipboard.content = ClipboardContent(strokes, texts, images)
        return total
    }

    /** يقص المحدد: نسخ ثم حذف بخطوة تراجع واحدة. */
    fun cutSelection(): Int {
        if (copySelection() == 0) return 0
        return deleteSelection()
    }

    /**
     * يلصق محتوى الحافظة في الطبقة النشطة مع إزاحة (افتراضياً إزاحة بسيطة
     * حتى لا يختفي اللصق فوق الأصل). يرجع عدد الملصوق.
     */
    fun pasteClipboard(dx: Float = 16f, dy: Float = 16f): Int {
        val clip = RoploopClipboard.content ?: return 0
        if (layers[activeIndex].locked) return 0
        val newStrokes = clip.strokes.map { translateStroke(it, dx, dy) }
        val newTexts = clip.texts.map { it.copy(x = it.x + dx, y = it.y + dy) }
        val newImages = clip.images.map { it.copy(x = it.x + dx, y = it.y + dy) }
        val total = newStrokes.size + newTexts.size + newImages.size
        if (total == 0) return 0
        mutate {
            layers[activeIndex].strokes.addAll(newStrokes)
            layers[activeIndex].texts.addAll(newTexts)
            layers[activeIndex].images.addAll(newImages)
        }
        selectOnly(newStrokes, newTexts, newImages)
        return total
    }

    /** يقلب عناصر التحديد أفقياً أو رأسياً حول مركز حدودها. خطوة واحدة. */
    fun flipSelection(horizontal: Boolean): Int {
        val b = selectionBounds() ?: return 0
        val cx = (b[0] + b[2]) / 2f
        val cy = (b[1] + b[3]) / 2f
        val strokeRepl = HashMap<Stroke, Stroke>()
        val textRepl = HashMap<TextItem, TextItem>()
        val imageRepl = HashMap<ImageItem, ImageItem>()
        for (l in layers) {
            for (s in l.strokes) if (selectedStrokes.contains(s)) {
                val pts = s.points.map {
                    if (horizontal) StrokePoint(2f * cx - it.x, it.y, it.pressure)
                    else StrokePoint(it.x, 2f * cy - it.y, it.pressure)
                }
                strokeRepl[s] = Stroke.fromPoints(s.tool, s.color, s.baseWidth, pts, s.brushId, s.opacity)
            }
            for (t in l.texts) if (selectedTexts.contains(t)) {
                textRepl[t] = if (horizontal) t.copy(x = 2f * cx - (t.x + t.approxWidth()))
                else t.copy(y = 2f * cy - t.y)
            }
            for (img in l.images) if (selectedImages.contains(img)) {
                imageRepl[img] = if (horizontal) img.copy(x = 2f * cx - (img.x + img.width))
                else img.copy(y = 2f * cy - (img.y + img.height))
            }
        }
        if (strokeRepl.isEmpty() && textRepl.isEmpty() && imageRepl.isEmpty()) return 0
        var count = 0
        mutate {
            for (l in layers) {
                for (i in l.strokes.indices) {
                    val r = strokeRepl[l.strokes[i]]
                    if (r != null) { l.strokes[i] = r; count++ }
                }
                for (i in l.texts.indices) {
                    val r = textRepl[l.texts[i]]
                    if (r != null) { l.texts[i] = r; count++ }
                }
                for (i in l.images.indices) {
                    val r = imageRepl[l.images[i]]
                    if (r != null) { l.images[i] = r; count++ }
                }
            }
        }
        selectedStrokes.clear()
        selectedStrokes.addAll(strokeRepl.values)
        selectedTexts.clear()
        selectedTexts.addAll(textRepl.values)
        selectedImages.clear()
        selectedImages.addAll(imageRepl.values)
        return count
    }

    /** يحذف المحدد (خطوط ونصوص وصور). خطوة تراجع واحدة. يرجع عدد المحذوف. */
    fun deleteSelection(): Int {
        if (!hasSelection) return 0
        var removed = 0
        for (l in layers) {
            removed += l.strokes.count { selectedStrokes.contains(it) }
            removed += l.texts.count { selectedTexts.contains(it) }
            removed += l.images.count { selectedImages.contains(it) }
        }
        if (removed == 0) {
            clearSelection()
            return 0
        }
        mutate {
            for (l in layers) {
                l.strokes.removeAll { selectedStrokes.contains(it) }
                l.texts.removeAll { selectedTexts.contains(it) }
                l.images.removeAll { selectedImages.contains(it) }
            }
        }
        clearSelection()
        return removed
    }

    // ---------------- حدود وفحص المحتوى ----------------

    /**
     * حدود المحتوى (خطوط + نصوص + صور)، أو حدود إطار العمل إن طُلب وكان مضبوطاً.
     * [visibleOnly] = false يشمل الطبقات المخفية أيضاً (مفيد لتصدير PSD متعدد الطبقات).
     */
    fun contentBounds(useArtboard: Boolean = false, margin: Float = 0f, visibleOnly: Boolean = true): FloatArray? {
        if (useArtboard) {
            artboard?.let {
                return floatArrayOf(-margin, -margin, it.width + margin, it.height + margin)
            }
        }
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        fun include(b: FloatArray?) {
            if (b == null) return
            if (b[0] < minX) minX = b[0]
            if (b[1] < minY) minY = b[1]
            if (b[2] > maxX) maxX = b[2]
            if (b[3] > maxY) maxY = b[3]
        }
        for (l in layers) {
            if (visibleOnly && !l.visible) continue
            for (s in l.strokes) include(s.bounds())
            for (t in l.texts) include(t.bounds())
            for (img in l.images) include(img.bounds())
        }
        if (minX > maxX) return null
        return floatArrayOf(minX - margin, minY - margin, maxX + margin, maxY + margin)
    }

    fun hasVisibleContent(): Boolean = layers.any { it.visible && !it.isEmpty }

    // ---------------- تراجع ----------------

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.addLast(snapshot())
        applySnapshot(undoStack.removeLast())
        clearSelection()
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.addLast(snapshot())
        applySnapshot(redoStack.removeLast())
        clearSelection()
        return true
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** يستبدل المستند كاملاً ويصفّر السجل (عند فتح/استيراد كتاب). */
    fun restore(data: DocumentData) {
        clearSelection()
        layers.clear()
        for (pl in data.layers) {
            layers.add(Layer(pl.name).apply {
                visible = pl.visible
                locked = pl.locked
                strokes.addAll(pl.strokes)
                texts.addAll(pl.texts)
                images.addAll(pl.images)
            })
        }
        if (layers.isEmpty()) layers.add(Layer("Layer 1"))
        background = data.background
        paper = data.paper
        paperColor = data.paperColor
        artboard = data.artboard
        activeIndex = 0
        undoStack.clear()
        redoStack.clear()
    }

    companion object {
        fun empty(): Sketch = Sketch()

        fun fromDocument(data: DocumentData): Sketch {
            val sketch = Sketch()
            sketch.restore(data)
            return sketch
        }
    }
}

private fun rectsOverlap(aMinX: Float, aMinY: Float, aMaxX: Float, aMaxY: Float, b: FloatArray): Boolean =
    aMinX <= b[2] && aMaxX >= b[0] && aMinY <= b[3] && aMaxY >= b[1]

/** خوارزمية الأشعة لفحص نقطة داخل مضلع. */
private fun pointInPolygon(px: Float, py: Float, poly: List<Vec2>): Boolean {
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val xi = poly[i].x
        val yi = poly[i].y
        val xj = poly[j].x
        val yj = poly[j].y
        if (((yi > py) != (yj > py)) &&
            (px < (xj - xi) * (py - yi) / ((yj - yi).let { if (it == 0f) 1e-9f else it }) + xi)
        ) {
            inside = !inside
        }
        j = i
    }
    return inside
}
