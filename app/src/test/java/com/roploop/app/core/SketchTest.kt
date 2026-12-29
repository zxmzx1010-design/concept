package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SketchTest {

    private fun stroke(vararg xy: Pair<Float, Float>): Stroke =
        Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 2f).apply {
            xy.forEach { add(it.first, it.second) }
        }

    private fun doc(vararg layers: ParsedLayer, bg: BackgroundStyle = BackgroundStyle.DOTS) =
        DocumentData(bg, layers.toList())

    // ---------------- إضافة وتراجع أساسي ----------------

    @Test
    fun addStrokeRejectsEmpty() {
        val sketch = Sketch()
        assertFalse(sketch.addStroke(Stroke(StrokeTool.PEN, 0, 2f)))
        assertEquals(0, sketch.allStrokes().size)
        assertFalse(sketch.canUndo)
    }

    @Test
    fun undoRedoCycle() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f, 1f to 1f))
        sketch.addStroke(stroke(2f to 2f, 3f to 3f))
        assertEquals(2, sketch.allStrokes().size)
        assertTrue(sketch.undo())
        assertEquals(1, sketch.allStrokes().size)
        assertTrue(sketch.canRedo)
        assertTrue(sketch.redo())
        assertEquals(2, sketch.allStrokes().size)
    }

    @Test
    fun undoAtBottomFails() {
        val sketch = Sketch()
        assertFalse(sketch.undo())
        sketch.addStroke(stroke(0f to 0f))
        assertTrue(sketch.undo())
        assertFalse(sketch.undo())
        assertFalse(sketch.canUndo)
    }

    @Test
    fun newStrokeClearsRedo() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        sketch.addStroke(stroke(1f to 1f))
        sketch.undo()
        assertTrue(sketch.canRedo)
        sketch.addStroke(stroke(5f to 5f))
        assertFalse(sketch.canRedo)
    }

    // ---------------- ممحاة ----------------

    @Test
    fun eraseRemovesOnlyNearby() {
        val sketch = Sketch()
        val near = stroke(10f to 10f)
        val far = stroke(100f to 100f)
        sketch.addStroke(near)
        sketch.addStroke(far)
        val removed = sketch.eraseAt(12f, 10f, 3f)
        assertEquals(1, removed)
        assertEquals(1, sketch.allStrokes().size)
        assertSame(far, sketch.allStrokes()[0])
    }

    @Test
    fun eraseUndoRedoRestoresOrder() {
        val sketch = Sketch()
        val a = stroke(0f to 0f)
        val b = stroke(100f to 100f)
        val c = stroke(0f to 50f)
        sketch.addStroke(a)
        sketch.addStroke(b)
        sketch.addStroke(c)
        sketch.eraseAt(100f, 100f, 1f) // يحذف b فقط
        assertEquals(listOf(a, c), sketch.allStrokes())
        sketch.undo()
        assertEquals(listOf(a, b, c), sketch.allStrokes())
        sketch.redo()
        assertEquals(listOf(a, c), sketch.allStrokes())
    }

    @Test
    fun eraseMissRecordsNothing() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        assertTrue(sketch.canUndo) // الإضافة نفسها قابلة للتراجع
        assertEquals(0, sketch.eraseAt(500f, 500f, 5f))
        assertEquals(1, sketch.allStrokes().size)
        sketch.undo()
        assertEquals(0, sketch.allStrokes().size)
        sketch.redo()
        assertEquals(1, sketch.allStrokes().size)
    }

    @Test
    fun eraseHitsMultipleStrokes() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f to 10f))
        sketch.addStroke(stroke(11f to 10f))
        sketch.addStroke(stroke(200f to 200f))
        assertEquals(2, sketch.eraseAt(10f, 10f, 2f))
        assertEquals(1, sketch.allStrokes().size)
    }

    @Test
    fun clearAndUndo() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        sketch.addStroke(stroke(1f to 1f))
        assertEquals(2, sketch.clear())
        assertEquals(0, sketch.allStrokes().size)
        assertTrue(sketch.canUndo)
        sketch.undo()
        assertEquals(2, sketch.allStrokes().size)
    }

    @Test
    fun clearOnEmptyReturnsZero() {
        val sketch = Sketch()
        assertEquals(0, sketch.clear())
        assertFalse(sketch.canUndo)
    }

    @Test
    fun historyIsCapped() {
        val sketch = Sketch(maxHistory = 3)
        repeat(5) { sketch.addStroke(stroke(it.toFloat() to 0f)) }
        assertEquals(5, sketch.allStrokes().size)
        var undos = 0
        while (sketch.undo()) undos++
        assertEquals(3, undos)
        assertEquals(2, sketch.allStrokes().size)
    }

    // ---------------- طبقات ----------------

    @Test
    fun addLayerActivatesNewLayer() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        val idx = sketch.addLayer()
        assertEquals(2, sketch.layerCount)
        assertEquals(idx, sketch.activeLayerIndex)
        sketch.addStroke(stroke(5f to 5f))
        assertEquals(1, sketch.layer(0).strokes.size) // الخط القديم باقٍ في طبقتها
        assertEquals(1, sketch.layer(1).strokes.size) // الخط الجديد في الطبقة النشطة
    }

    @Test
    fun addLayerNamesAreUnique() {
        val sketch = Sketch()
        sketch.addLayer()
        sketch.addLayer()
        assertEquals("Layer 1", sketch.layer(0).name)
        assertEquals("Layer 2", sketch.layer(1).name)
        assertEquals("Layer 3", sketch.layer(2).name)
    }

    @Test
    fun removeLayerGuarded() {
        val sketch = Sketch()
        assertFalse(sketch.removeLayer(0)) // طبقة واحدة فقط
        sketch.addLayer()
        assertTrue(sketch.removeLayer(1))
        assertEquals(1, sketch.layerCount)
        assertFalse(sketch.removeLayer(5)) // خارج النطاق
    }

    @Test
    fun eraseSkipsHiddenLayers() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f to 10f))
        sketch.addLayer()
        sketch.addStroke(stroke(10f to 10f))
        sketch.setLayerVisible(0, false)
        val removed = sketch.eraseAt(10f, 10f, 2f)
        assertEquals(1, removed) // المرئية فقط
        assertEquals(1, sketch.layer(0).strokes.size) // المخفية سليمة
        assertEquals(0, sketch.layer(1).strokes.size)
    }

    @Test
    fun layerVisibilityIsUndoable() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        sketch.setLayerVisible(0, false)
        assertFalse(sketch.layer(0).visible)
        sketch.undo()
        assertTrue(sketch.layer(0).visible)
    }

    @Test
    fun clearKeepsLayersButEmptiesThem() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        sketch.addLayer()
        sketch.addStroke(stroke(1f to 1f))
        assertEquals(2, sketch.clear())
        assertEquals(0, sketch.allStrokes().size)
        assertEquals(2, sketch.layerCount)
    }

    @Test
    fun visibleStrokesRespectsOrder() {
        val sketch = Sketch()
        val s1 = stroke(0f to 0f)
        val s2 = stroke(1f to 1f)
        sketch.addStroke(s1)
        sketch.addLayer()
        sketch.addStroke(s2)
        assertEquals(listOf(s1, s2), sketch.visibleStrokes())
        sketch.setLayerVisible(0, false)
        assertEquals(listOf(s2), sketch.visibleStrokes())
    }

    // ---------------- استرجاع ----------------

    @Test
    fun restoreReplacesEverything() {
        val sketch = Sketch()
        sketch.addStroke(stroke(0f to 0f))
        val s = stroke(9f to 9f, 8f to 8f)
        sketch.restore(doc(ParsedLayer("L1", false, listOf(s)), bg = BackgroundStyle.GRID))
        assertEquals(BackgroundStyle.GRID, sketch.background)
        assertEquals(1, sketch.layerCount)
        assertFalse(sketch.layer(0).visible)
        assertEquals(listOf(s), sketch.allStrokes())
        assertFalse(sketch.canUndo)
        assertFalse(sketch.canRedo)
    }

    @Test
    fun fromDocumentBuildsEquivalentSketch() {
        val data = doc(
            ParsedLayer("A", true, listOf(stroke(1f to 1f))),
            ParsedLayer("B", false, emptyList())
        )
        val sketch = Sketch.fromDocument(data)
        assertEquals(BackgroundStyle.DOTS, sketch.background)
        assertEquals(2, sketch.layerCount)
        assertFalse(sketch.layer(1).visible)
        assertEquals(1, sketch.allStrokes().size)
        assertFalse(sketch.canUndo)
    }
}
