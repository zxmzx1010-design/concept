package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SketchSelectionTest {

    private fun stroke(vararg xy: Pair<Float, Float>): Stroke =
        Stroke(StrokeTool.PEN, 0xFF000000.toInt(), 2f).apply {
            xy.forEach { add(it.first, it.second) }
        }

    @Test
    fun selectInRectPicksContainedStrokes() {
        val sketch = Sketch()
        val inside = stroke(10f to 10f)
        val outside = stroke(100f to 100f)
        sketch.addStroke(inside)
        sketch.addStroke(outside)
        val n = sketch.selectInRect(0f, 0f, 50f, 50f)
        assertEquals(1, n)
        assertTrue(sketch.selection.contains(inside))
        assertFalse(sketch.selection.contains(outside))
    }

    @Test
    fun selectInRectReplacesPreviousSelection() {
        val sketch = Sketch()
        val a = stroke(10f to 10f)
        val b = stroke(120f to 120f)
        sketch.addStroke(a)
        sketch.addStroke(b)
        sketch.selectInRect(0f, 0f, 50f, 50f)
        sketch.selectInRect(100f, 100f, 200f, 200f)
        assertEquals(1, sketch.selection.size)
        assertTrue(sketch.selection.contains(b))
    }

    @Test
    fun clearSelection() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f to 10f))
        sketch.selectInRect(0f, 0f, 50f, 50f)
        assertTrue(sketch.hasSelection)
        sketch.clearSelection()
        assertFalse(sketch.hasSelection)
    }

    @Test
    fun moveSelectionCreatesNewStrokesAndKeepsOldIntact() {
        val sketch = Sketch()
        val original = stroke(10f to 10f, 20f to 20f)
        sketch.addStroke(original)
        sketch.selectStrokes(listOf(original))
        val moved = sketch.moveSelection(5f, -3f)
        assertEquals(1, moved)

        // الخط الأصلي لم يُمسّ (لقطات التراجع سليمة)
        assertEquals(10f, original.points[0].x, 1e-4f)
        assertEquals(10f, original.points[0].y, 1e-4f)

        val current = sketch.allStrokes()[0]
        assertNotSame(original, current)
        assertEquals(15f, current.points[0].x, 1e-4f)
        assertEquals(7f, current.points[0].y, 1e-4f)

        // المجمدة حدّثت إلى النسخة الجديدة
        assertTrue(sketch.selection.contains(current))
        assertFalse(sketch.selection.contains(original))
    }

    @Test
    fun moveSelectionIsSingleUndoStep() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f to 10f))
        sketch.selectInRect(0f, 0f, 50f, 50f)
        sketch.moveSelection(30f, 0f)
        sketch.moveSelection(0f, 30f) // ثانيتان = خطوتان
        assertEquals(40f, sketch.allStrokes()[0].points[0].x, 1e-4f)
        sketch.undo() // يلغي الحركة الثانية فقط: (40, 10)
        assertEquals(40f, sketch.allStrokes()[0].points[0].x, 1e-4f)
        assertEquals(10f, sketch.allStrokes()[0].points[0].y, 1e-4f)
        sketch.undo() // يلغي الحركة الأولى: (10, 10)
        assertEquals(10f, sketch.allStrokes()[0].points[0].x, 1e-4f)
        assertEquals(10f, sketch.allStrokes()[0].points[0].y, 1e-4f)
    }

    @Test
    fun moveSelectionZeroIsNoop() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f to 10f))
        sketch.selectInRect(0f, 0f, 50f, 50f)
        val before = sketch.allStrokes()[0]
        assertEquals(0, sketch.moveSelection(0f, 0f))
        assertEquals(before, sketch.allStrokes()[0])
    }

    @Test
    fun deleteSelectionRemovesAndUndoes() {
        val sketch = Sketch()
        val keep = stroke(200f to 200f)
        val gone = stroke(10f to 10f)
        sketch.addStroke(keep)
        sketch.addStroke(gone)
        sketch.selectInRect(0f, 0f, 50f, 50f)
        assertEquals(1, sketch.deleteSelection())
        assertEquals(listOf(keep), sketch.allStrokes())
        assertFalse(sketch.hasSelection)
        sketch.undo()
        assertEquals(2, sketch.allStrokes().size)
    }

    @Test
    fun addStrokeGroupIsAtomic() {
        val sketch = Sketch()
        val group = listOf(stroke(0f to 0f), stroke(5f to 5f), stroke(9f to 9f))
        assertEquals(3, sketch.addStrokeGroup(group))
        assertEquals(3, sketch.allStrokes().size)
        assertTrue(sketch.canUndo)
        sketch.undo() // خطوة واحدة تحذف الثلاثة
        assertEquals(0, sketch.allStrokes().size)
    }

    @Test
    fun addStrokeGroupIgnoresEmpty() {
        val sketch = Sketch()
        val mixed = listOf(stroke(0f to 0f), Stroke(StrokeTool.PEN, 0, 2f))
        assertEquals(1, sketch.addStrokeGroup(mixed))
    }

    @Test
    fun restoreClearsSelection() {
        val sketch = Sketch()
        sketch.addStroke(stroke(10f to 10f))
        sketch.selectInRect(0f, 0f, 50f, 50f)
        sketch.restore(DocumentData(BackgroundStyle.DOTS, emptyList()))
        assertFalse(sketch.hasSelection)
    }
}
