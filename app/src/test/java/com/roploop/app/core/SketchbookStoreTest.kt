package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SketchbookStoreTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private fun sampleSketch(): Sketch {
        val s = Stroke(StrokeTool.PEN, 0xFFB71C1C.toInt(), 3f).apply {
            add(4f, 5f, 0.7f)
            add(6f, 7f)
        }
        return Sketch.fromDocument(
            DocumentData(
                BackgroundStyle.GRID,
                listOf(ParsedLayer("Layer 1", true, listOf(s)))
            )
        )
    }

    @Test
    fun createAppearsInList() {
        val f = SketchbookStore.create(folder.root, "My Book")
        assertTrue(f.exists())
        val list = SketchbookStore.list(folder.root)
        assertEquals(1, list.size)
        assertEquals("My Book", SketchbookStore.nameOf(list[0]))
    }

    @Test
    fun nameOfHandlesSpaces() {
        val f = SketchbookStore.create(folder.root, "Rainy Day Sketch")
        assertEquals("Rainy Day Sketch", SketchbookStore.nameOf(f))
    }

    @Test
    fun unlimitedBooks() {
        repeat(25) { SketchbookStore.create(folder.root, "Book $it") }
        assertEquals(25, SketchbookStore.list(folder.root).size)
    }

    @Test
    fun saveLoadRoundTrip() {
        val f = SketchbookStore.create(folder.root, "Book")
        assertTrue(SketchbookStore.save(f, sampleSketch()))

        val loaded = SketchbookStore.load(f)
        assertEquals(BackgroundStyle.GRID, loaded.background)
        assertEquals(1, loaded.allStrokes().size)
        val s = loaded.allStrokes()[0]
        assertEquals(StrokeTool.PEN, s.tool)
        assertEquals(0xFFB71C1C.toInt(), s.color)
        assertEquals(3f, s.baseWidth, 1e-6f)
        assertEquals(2, s.points.size)
        assertEquals(0.7f, s.points[0].pressure, 1e-6f)
    }

    @Test
    fun renameReplacesFile() {
        val f = SketchbookStore.create(folder.root, "Old")
        val renamed = SketchbookStore.rename(folder.root, f, "New")
        assertFalse(f.exists())
        assertTrue(renamed.exists())
        assertEquals("New", SketchbookStore.nameOf(renamed))
    }

    @Test
    fun duplicateKeepsBothWithSameContent() {
        val f = SketchbookStore.create(folder.root, "Orig")
        SketchbookStore.save(f, sampleSketch())
        val copy = SketchbookStore.duplicate(folder.root, f)
        assertEquals(2, SketchbookStore.list(folder.root).size)
        assertEquals("Orig", SketchbookStore.nameOf(f))
        assertEquals("Orig 2", SketchbookStore.nameOf(copy))
        assertEquals(1, SketchbookStore.load(copy).allStrokes().size)
    }

    @Test
    fun deleteRemoves() {
        val f = SketchbookStore.create(folder.root, "Gone")
        assertTrue(SketchbookStore.delete(f))
        assertEquals(0, SketchbookStore.list(folder.root).size)
    }

    @Test
    fun loadCorruptedThrows() {
        val f = SketchbookStore.create(folder.root, "Bad")
        f.writeText("TOTALLY NOT A BOOK")
        assertThrows(IllegalArgumentException::class.java) { SketchbookStore.load(f) }
    }

    @Test
    fun listIsNewestFirst() {
        val a = SketchbookStore.create(folder.root, "A")
        Thread.sleep(15)
        SketchbookStore.create(folder.root, "B")
        a.setLastModified(System.currentTimeMillis() + 10_000)
        val list = SketchbookStore.list(folder.root)
        assertEquals("A", SketchbookStore.nameOf(list[0]))
        assertEquals("B", SketchbookStore.nameOf(list[1]))
    }
}
