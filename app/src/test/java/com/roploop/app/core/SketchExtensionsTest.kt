package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SketchExtensionsTest {

    private fun stroke(x: Float, y: Float, tool: StrokeTool = StrokeTool.PEN): Stroke =
        Stroke(tool, 0xFF000000.toInt(), 2f).apply { add(x, y) }

    private fun text(s: String = "Hello", x: Float = 10f, y: Float = 20f) =
        TextItem(s, x, y, 24f, 0xFF112233.toInt())

    private fun image(id: String = "img1", x: Float = 100f, y: Float = 100f) =
        ImageItem(id, x, y, 80f, 60f, "aGVsbG8=", "image/png")

    // ---------------- طبقات موسّعة ----------------

    @Test
    fun lockBlocksDrawingErasingAndSelection() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f, 10f))
        sketch.setLayerLocked(0, true)
        assertTrue(sketch.layer(0).locked)
        assertFalse(sketch.addStroke(stroke(50f, 50f)))
        assertEquals(1, sketch.allStrokes().size)
        assertEquals(0, sketch.eraseAt(10f, 10f, 5f))
        assertEquals(0, sketch.selectInRect(0f, 0f, 100f, 100f))
        assertFalse(sketch.addText(text()))
        assertFalse(sketch.addImage(image()))
        sketch.setLayerLocked(0, false)
        assertTrue(sketch.addStroke(stroke(50f, 50f)))
        assertEquals(1, sketch.eraseAt(10f, 10f, 5f))
    }

    @Test
    fun lockIsUndoable() {
        val sketch = Sketch()
        sketch.setLayerLocked(0, true)
        sketch.undo()
        assertFalse(sketch.layer(0).locked)
        sketch.redo()
        assertTrue(sketch.layer(0).locked)
    }

    @Test
    fun renameLayerSanitizesAndValidates() {
        val sketch = Sketch()
        assertTrue(sketch.renameLayer(0, "Sketch | Main"))
        assertEquals("Sketch   Main", sketch.layer(0).name)
        assertFalse(sketch.renameLayer(0, "   "))
        assertFalse(sketch.renameLayer(5, "X"))
        assertEquals("Sketch   Main", sketch.layer(0).name)
        sketch.undo()
        assertEquals("Layer 1", sketch.layer(0).name)
    }

    @Test
    fun duplicateLayerCopiesAllContentAboveOriginal() {
        val sketch = Sketch()
        val s = stroke(1f, 1f)
        sketch.addStroke(s)
        sketch.addText(text())
        sketch.addImage(image())
        val idx = sketch.duplicateLayer(0)
        assertEquals(1, idx)
        assertEquals(2, sketch.layerCount)
        assertEquals(1, sketch.activeLayerIndex)
        assertEquals("Layer 1 copy", sketch.layer(1).name)
        assertEquals(1, sketch.layer(1).strokes.size)
        assertEquals(1, sketch.layer(1).texts.size)
        assertEquals(1, sketch.layer(1).images.size)
        assertSame(s, sketch.layer(1).strokes[0])
        val idx2 = sketch.duplicateLayer(0)
        assertEquals("Layer 1 copy 2", sketch.layer(idx2).name)
    }

    @Test
    fun mergeLayerDownCombinesContentAndRemovesUpper() {
        val sketch = Sketch()
        val a = stroke(1f, 1f)
        sketch.addStroke(a)
        sketch.addText(text("lower"))
        sketch.addLayer()
        val b = stroke(2f, 2f)
        sketch.addStroke(b)
        sketch.addImage(image())
        sketch.renameLayer(1, "Upper")
        assertTrue(sketch.mergeLayerDown(1))
        assertEquals(1, sketch.layerCount)
        assertEquals(listOf(a, b), sketch.allStrokes())
        assertEquals(1, sketch.allTexts().size)
        assertEquals(1, sketch.allImages().size)
        assertEquals(0, sketch.activeLayerIndex)
        assertFalse(sketch.mergeLayerDown(0))
        sketch.undo()
        assertEquals(2, sketch.layerCount)
        assertEquals("Upper", sketch.layer(1).name)
    }

    @Test
    fun moveLayerUpAndDownReorderAndTrackActive() {
        val sketch = Sketch()
        sketch.addLayer() // index 1 active
        sketch.addLayer() // index 2 active
        sketch.renameLayer(0, "A")
        sketch.renameLayer(1, "B")
        sketch.renameLayer(2, "C")
        assertTrue(sketch.moveLayerDown(2)) // A B C -> A C B، الطبقة النشطة C تنتقل مع موضعها
        assertEquals(listOf("A", "C", "B"), (0..2).map { sketch.layer(it).name })
        assertEquals("C", sketch.layer(sketch.activeLayerIndex).name)
        assertTrue(sketch.moveLayerUp(0)) // A C B -> C A B
        assertEquals(listOf("C", "A", "B"), (0..2).map { sketch.layer(it).name })
        assertFalse(sketch.moveLayerUp(2))
        assertFalse(sketch.moveLayerDown(0))
        assertFalse(sketch.moveLayer(0, 0))
        assertFalse(sketch.moveLayer(0, 9))
        sketch.undo() // يلغي C A B -> A C B
        assertEquals(listOf("A", "C", "B"), (0..2).map { sketch.layer(it).name })
    }

    @Test
    fun clearLayerOnlyEmptiesTargetAndIsUndoable() {
        val sketch = Sketch()
        sketch.addStroke(stroke(1f, 1f))
        sketch.addText(text())
        sketch.addLayer()
        sketch.addStroke(stroke(2f, 2f))
        assertEquals(2, sketch.clearLayer(0))
        assertEquals(0, sketch.layer(0).strokes.size)
        assertEquals(0, sketch.layer(0).texts.size)
        assertEquals(1, sketch.layer(1).strokes.size)
        assertEquals(0, sketch.clearLayer(0))
        assertEquals(0, sketch.clearLayer(99))
        sketch.undo()
        assertEquals(1, sketch.layer(0).strokes.size)
        assertEquals(1, sketch.layer(0).texts.size)
    }

    // ---------------- نصوص ----------------

    @Test
    fun addReplaceRemoveTextWithUndo() {
        val sketch = Sketch()
        assertFalse(sketch.addText(text("   ")))
        val t = text("Hello")
        assertTrue(sketch.addText(t))
        assertEquals(1, sketch.allTexts().size)
        val edited = t.copy(text = "World", size = 30f)
        assertTrue(sketch.replaceText(t, edited))
        assertEquals("World", sketch.allTexts()[0].text)
        assertEquals(30f, sketch.allTexts()[0].size, 0f)
        sketch.undo()
        assertEquals("Hello", sketch.allTexts()[0].text)
        sketch.undo()
        assertEquals(0, sketch.allTexts().size)
        sketch.redo()
        sketch.redo()
        assertEquals("World", sketch.allTexts()[0].text)
        assertTrue(sketch.replaceText(edited, edited.copy(text = "")))
        assertEquals(0, sketch.allTexts().size)
        sketch.undo()
        assertEquals(1, sketch.allTexts().size)
        assertTrue(sketch.removeText(sketch.allTexts()[0]))
        assertEquals(0, sketch.allTexts().size)
        sketch.undo()
        assertEquals(1, sketch.allTexts().size)
        assertFalse(sketch.replaceText(TextItem("Ghost", 0f, 0f, 10f, 0), edited))
        assertFalse(sketch.removeText(TextItem("Ghost", 0f, 0f, 10f, 0)))
    }

    @Test
    fun textBoundsContainPointAndWidthScales() {
        val t = TextItem("مرحبا", 10f, 100f, 32f, 0)
        assertTrue(t.approxWidth() > 32f)
        val b = t.bounds()
        assertTrue(t.contains(12f, 90f))
        assertFalse(t.contains(500f, 90f))
        assertTrue(b[2] > b[0] && b[3] > b[1])
        val rotated = t.copy(rotation = 45f)
        assertNotSame(t, rotated)
    }

    // ---------------- صور ----------------

    @Test
    fun addReplaceImageWithUndo() {
        val sketch = Sketch()
        assertFalse(sketch.addImage(ImageItem("x", 0f, 0f, 10f, 10f, "")))
        assertFalse(sketch.addImage(ImageItem("x", 0f, 0f, 0f, 10f, "abc")))
        val img = image()
        assertTrue(sketch.addImage(img))
        assertEquals(1, sketch.allImages().size)
        val moved = img.copy(x = 200f, y = 220f)
        assertTrue(sketch.replaceImage(img, moved))
        assertEquals(200f, sketch.allImages()[0].x, 0f)
        sketch.undo()
        assertEquals(100f, sketch.allImages()[0].x, 0f)
        sketch.undo()
        assertEquals(0, sketch.allImages().size)
        sketch.redo()
        // العنصر القديم مختلف مرجعياً لكن متساوٍ بالقيمة فيُستبدل
        assertTrue(sketch.replaceImage(image(), img.copy(x = 1f)))
        assertEquals(1f, sketch.allImages()[0].x, 0f)
        sketch.undo()
        assertEquals(100f, sketch.allImages()[0].x, 0f)
        assertFalse(sketch.replaceImage(image("missing"), img))
        assertTrue(img.contains(110f, 110f))
        assertFalse(img.contains(500f, 500f))
    }

    // ---------------- تحديد موسّع ----------------

    @Test
    fun selectInRectIncludesTextsAndImagesAndSkipsLocked() {
        val sketch = Sketch()
        val s = stroke(10f, 10f)
        val t = text("In", 20f, 30f)
        val i = image("a", 30f, 30f)
        sketch.addStroke(s)
        sketch.addText(t)
        sketch.addImage(i)
        assertEquals(3, sketch.selectInRect(0f, 0f, 200f, 200f))
        assertTrue(sketch.hasSelection)
        assertEquals(3, sketch.selectionCount)
        assertTrue(sketch.isTextSelected(t))
        assertTrue(sketch.isImageSelected(i))
        sketch.addLayer()
        val lockedStroke = stroke(15f, 15f)
        sketch.addStroke(lockedStroke)
        val lockedText = text("Locked", 15f, 15f)
        sketch.addText(lockedText)
        sketch.setLayerLocked(1, true)
        assertEquals(3, sketch.selectInRect(0f, 0f, 200f, 200f))
        assertFalse(sketch.selection.contains(lockedStroke))
        assertFalse(sketch.isTextSelected(lockedText))
    }

    @Test
    fun lassoSelectsItemsInsidePolygon() {
        val sketch = Sketch()
        val inside = stroke(20f, 20f)
        val outside = stroke(300f, 300f)
        sketch.addStroke(inside)
        sketch.addStroke(outside)
        sketch.addText(text("center", 50f, 50f))
        sketch.addImage(image("in", 30f, 30f))
        sketch.addImage(image("out", 400f, 400f))
        val poly = listOf(Vec2(0f, 0f), Vec2(100f, 0f), Vec2(100f, 100f), Vec2(0f, 100f))
        assertEquals(3, sketch.selectLasso(poly))
        assertTrue(sketch.selection.contains(inside))
        assertFalse(sketch.selection.contains(outside))
        assertEquals(0, sketch.selectLasso(listOf(Vec2(0f, 0f), Vec2(1f, 1f))))
        assertEquals(0, sketch.selectLasso(emptyList()))
    }

    @Test
    fun selectAllOnlyActiveLayer() {
        val sketch = Sketch()
        sketch.addStroke(stroke(1f, 1f))
        sketch.addText(text())
        sketch.addLayer()
        sketch.addStroke(stroke(2f, 2f))
        assertEquals(1, sketch.selectAll())
        assertEquals(1, sketch.selectionCount)
        sketch.setLayerLocked(1, true)
        assertEquals(0, sketch.selectAll())
        assertEquals(0, sketch.selectionCount)
    }

    @Test
    fun selectionBoundsCoversAllKindsAndNullWhenEmpty() {
        val sketch = Sketch()
        assertNull(sketch.selectionBounds())
        sketch.addStroke(stroke(0f, 0f))
        sketch.addText(text("T", 100f, 100f))
        sketch.addImage(image("i", 200f, 200f))
        sketch.selectInRect(-100f, -100f, 1000f, 1000f)
        val b = sketch.selectionBounds()!!
        assertTrue(b[0] <= 0f)
        assertTrue(b[1] <= 0f)
        assertTrue(b[2] >= 280f)
        assertTrue(b[3] >= 260f)
    }

    // ---------------- نقل/تكرار/قص/لصق/قلب/حذف ----------------

    @Test
    fun moveSelectionMovesTextsAndImagesToo() {
        val sketch = Sketch()
        sketch.addText(text("Move", 10f, 20f))
        sketch.addImage(image("m", 100f, 100f))
        sketch.selectInRect(0f, 0f, 300f, 300f)
        assertEquals(2, sketch.moveSelection(5f, -5f))
        assertEquals(15f, sketch.allTexts()[0].x, 0f)
        assertEquals(15f, sketch.allTexts()[0].y, 0f)
        assertEquals(105f, sketch.allImages()[0].x, 0f)
        assertEquals(95f, sketch.allImages()[0].y, 0f)
        assertTrue(sketch.isImageSelected(sketch.allImages()[0]))
        sketch.undo()
        assertEquals(10f, sketch.allTexts()[0].x, 0f)
        assertEquals(100f, sketch.allImages()[0].x, 0f)
    }

    @Test
    fun duplicateSelectionOffsetsCopiesAndIsOneUndoStep() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f, 10f))
        sketch.addText(text("D", 10f, 10f))
        sketch.addImage(image("d", 10f, 10f))
        sketch.selectInRect(0f, 0f, 400f, 400f)
        assertEquals(3, sketch.duplicateSelection(20f, 5f))
        assertEquals(2, sketch.allStrokes().size)
        assertEquals(30f, sketch.allStrokes()[1].points[0].x, 1e-4f)
        assertEquals(15f, sketch.allStrokes()[1].points[0].y, 1e-4f)
        assertEquals(2, sketch.allTexts().size)
        assertEquals(30f, sketch.allTexts()[1].x, 0f)
        assertEquals(2, sketch.allImages().size)
        assertEquals(30f, sketch.allImages()[1].x, 0f)
        assertEquals(3, sketch.selectionCount)
        assertTrue(sketch.selection.contains(sketch.allStrokes()[1]))
        sketch.undo()
        assertEquals(1, sketch.allStrokes().size)
        assertEquals(1, sketch.allTexts().size)
        assertEquals(1, sketch.allImages().size)
        sketch.clearSelection()
        assertEquals(0, sketch.duplicateSelection())
    }

    @Test
    fun copyCutPasteRoundTrip() {
        RoploopClipboard.clear()
        val sketch = Sketch()
        sketch.addStroke(stroke(10f, 10f))
        sketch.addText(text("Copy", 10f, 10f))
        sketch.addImage(image("c", 10f, 10f))
        sketch.selectInRect(0f, 0f, 400f, 400f)
        assertEquals(3, sketch.copySelection())
        assertTrue(RoploopClipboard.hasContent())
        assertEquals(3, sketch.pasteClipboard(5f, 5f))
        assertEquals(2, sketch.allStrokes().size)
        assertEquals(15f, sketch.allStrokes()[1].points[0].x, 1e-4f)
        assertEquals(3, sketch.selectionCount)
        // اللصق في طبقة جديدة
        sketch.addLayer()
        assertEquals(3, sketch.pasteClipboard())
        assertEquals(1, sketch.layer(1).strokes.size)
        assertEquals(1, sketch.layer(1).texts.size)
        assertEquals(1, sketch.layer(1).images.size)
        // القص يحذف الأصل (وليس النسخة الملصوقة) ويترك الحافظة
        sketch.setActiveLayer(0)
        sketch.selectInRect(0f, 10f, 11f, 11f)
        assertEquals(3, sketch.selectionCount)
        assertEquals(3, sketch.cutSelection())
        assertEquals(1, sketch.layer(0).strokes.size)
        assertTrue(RoploopClipboard.hasContent())
        sketch.undo()
        assertEquals(2, sketch.layer(0).strokes.size)
        // نسخة الحافظة مستقلة (نسخ الخط ينشئ نسخة)
        val clip = RoploopClipboard.content!!
        assertNotSame(sketch.layer(0).strokes[0], clip.strokes[0])
        RoploopClipboard.clear()
        assertFalse(RoploopClipboard.hasContent())
        assertEquals(0, sketch.pasteClipboard())
    }

    @Test
    fun pasteIntoLockedLayerIsRejected() {
        RoploopClipboard.content = ClipboardContent(listOf(stroke(0f, 0f)), emptyList(), emptyList())
        val sketch = Sketch()
        sketch.setLayerLocked(0, true)
        assertEquals(0, sketch.pasteClipboard())
        assertEquals(0, sketch.allStrokes().size)
        RoploopClipboard.clear()
    }

    @Test
    fun flipSelectionHorizontalAndVertical() {
        val sketch = Sketch()
        val s = Stroke(StrokeTool.PEN, 0, 2f).apply { add(0f, 0f); add(10f, 0f) }
        sketch.addStroke(s)
        sketch.selectAll()
        // حدود الخط: -2..12 أفقياً، -2..2 رأسياً
        assertEquals(1, sketch.flipSelection(true))
        val h = sketch.allStrokes()[0]
        assertEquals(10f, h.points[0].x, 1e-3f)
        assertEquals(0f, h.points[1].x, 1e-3f)
        assertEquals(0f, h.points[0].y, 1e-4f)
        // الحدود لم تتغير (متماثلة) → القلب الرأسي يعكس y حول 0
        assertEquals(1, sketch.flipSelection(false))
        val v = sketch.allStrokes()[0]
        assertEquals(0f, v.points[0].y, 1e-3f)
        assertEquals(0f, v.points[1].y, 1e-3f)
        sketch.undo()
        sketch.undo()
        assertEquals(0f, sketch.allStrokes()[0].points[0].x, 1e-4f)
        assertEquals(10f, sketch.allStrokes()[0].points[1].x, 1e-4f)
    }

    @Test
    fun flipSelectionMovesTextsAndImages() {
        val sketch = Sketch()
        val t = text("Hi", 10f, 20f)
        val img = image("f", 100f, 50f)
        sketch.addText(t)
        sketch.addImage(img)
        sketch.selectInRect(0f, 0f, 400f, 400f)
        val b = sketch.selectionBounds()!!
        val cx = (b[0] + b[2]) / 2f
        val cy = (b[1] + b[3]) / 2f
        assertEquals(2, sketch.flipSelection(true))
        assertEquals(2f * cx - (10f + t.approxWidth()), sketch.allTexts()[0].x, 1e-3f)
        assertEquals(2f * cx - 180f, sketch.allImages()[0].x, 1e-3f)
        assertEquals(2, sketch.flipSelection(false))
        assertEquals(2f * cy - 20f, sketch.allTexts()[0].y, 1e-3f)
        assertEquals(2f * cy - 110f, sketch.allImages()[0].y, 1e-3f)
        assertTrue(sketch.isTextSelected(sketch.allTexts()[0]))
        assertTrue(sketch.isImageSelected(sketch.allImages()[0]))
        assertEquals(0, sketch.flipSelection(true).let { sketch.clearSelection(); sketch.flipSelection(true) })
    }

    @Test
    fun deleteSelectionRemovesTextsAndImagesAtomically() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f, 10f))
        sketch.addText(text("X", 10f, 10f))
        sketch.addImage(image("x", 10f, 10f))
        sketch.selectInRect(0f, 0f, 400f, 400f)
        assertEquals(3, sketch.deleteSelection())
        assertEquals(0, sketch.totalItemCount())
        assertFalse(sketch.hasSelection)
        sketch.undo()
        assertEquals(3, sketch.totalItemCount())
        assertEquals(0, sketch.deleteSelection())
    }

    // ---------------- مسح سريع وحدود ----------------

    @Test
    fun quickClearSelective() {
        val sketch = Sketch()
        sketch.addStroke(stroke(1f, 1f))
        sketch.addText(text("keep"))
        sketch.addImage(image("keep"))
        assertEquals(1, sketch.clearContent(clearStrokes = true, clearTexts = false, clearImages = false))
        assertEquals(0, sketch.allStrokes().size)
        assertEquals(1, sketch.allTexts().size)
        assertEquals(1, sketch.allImages().size)
        assertEquals(2, sketch.clearContent(clearStrokes = false, clearTexts = true, clearImages = true))
        assertEquals(0, sketch.totalItemCount())
        assertEquals(0, sketch.clearContent(true, true, true))
        sketch.undo() // يعيد النصوص والصور
        assertEquals(1, sketch.allTexts().size)
        sketch.undo() // يعيد الخط
        assertEquals(1, sketch.allStrokes().size)
    }

    @Test
    fun contentBoundsIncludesAllVisibleAndRespectsArtboard() {
        val sketch = Sketch()
        assertNull(sketch.contentBounds())
        assertFalse(sketch.hasVisibleContent())
        sketch.addStroke(stroke(10f, 10f))
        sketch.addText(text("T", 100f, 120f))
        sketch.addImage(image("b", 300f, 300f))
        val b = sketch.contentBounds()!!
        assertTrue(b[0] <= 10f)
        assertTrue(b[1] <= 10f)
        assertTrue(b[2] >= 380f)
        assertTrue(b[3] >= 360f)
        sketch.artboard = Artboard("A4", 1240f, 1754f)
        val ab = sketch.contentBounds(useArtboard = true)!!
        assertEquals(0f, ab[0], 0f)
        assertEquals(0f, ab[1], 0f)
        assertEquals(1240f, ab[2], 0f)
        assertEquals(1754f, ab[3], 0f)
        val withMargin = sketch.contentBounds(useArtboard = true, margin = 10f)!!
        assertEquals(-10f, withMargin[0], 0f)
        assertEquals(1764f, withMargin[3], 0f)
        // إخفاء كل الطبقات → null
        sketch.setLayerVisible(0, false)
        assertNull(sketch.contentBounds())
        assertFalse(sketch.hasVisibleContent())
        // لكن visibleOnly=false يشمل الطبقات المخفية (لأجل تصدير PSD متعدد الطبقات)
        val all = sketch.contentBounds(visibleOnly = false)!!
        assertTrue(all[0] <= 10f)
        assertTrue(all[1] <= 10f)
        assertTrue(all[2] >= 380f)
        assertTrue(all[3] >= 360f)
    }

    @Test
    fun documentDataCarriesPaperAndArtboard() {
        val ab = Artboard("Square", 1600f, 1600f)
        val sketch = Sketch.fromDocument(
            DocumentData(
                BackgroundStyle.HEX_GRID,
                listOf(ParsedLayer("L", true, emptyList(), locked = true, texts = listOf(text()), images = listOf(image()))),
                paper = PaperStyle.CREAM,
                paperColor = 0xFF123456.toInt(),
                artboard = ab
            )
        )
        assertEquals(BackgroundStyle.HEX_GRID, sketch.background)
        assertEquals(PaperStyle.CREAM, sketch.paper)
        assertEquals(ab, sketch.artboard)
        assertTrue(sketch.layer(0).locked)
        assertEquals(1, sketch.allTexts().size)
        assertEquals(1, sketch.allImages().size)
        assertFalse(sketch.addStroke(stroke(0f, 0f)))
    }

    @Test
    fun backgroundAndPaperPalettes() {
        assertEquals(10, BackgroundStyle.values().size)
        assertEquals(BackgroundStyle.HEX_GRID, BackgroundStyle.fromName("HEX_GRID"))
        assertEquals(BackgroundStyle.DOTS, BackgroundStyle.fromName("UNKNOWN"))
        assertEquals(8, PaperStyle.values().size)
        assertEquals(PaperStyle.WHITE, PaperStyle.fromName("WHITE"))
        assertEquals(PaperStyle.WHITE, PaperStyle.fromName("??"))
        assertEquals(0x00FFFFFF, PaperStyle.TRANSPARENT.color(0))
        assertTrue(PaperStyle.DARKPRINT.isDark(0))
        assertTrue(PaperStyle.BLUEPRINT.isDark(0))
        assertFalse(PaperStyle.CREAM.isDark(0))
        assertEquals(0xFF010203.toInt(), PaperStyle.CUSTOM.color(0xFF010203.toInt()))
    }

    @Test
    fun artboardPresetsAreValid() {
        assertEquals(10, Artboards.PRESETS.size)
        assertTrue(Artboards.PRESETS.all { it.width > 0f && it.height > 0f && it.name.isNotBlank() })
        assertTrue(Artboards.PRESETS.any { it.name == "A4" })
    }
}
