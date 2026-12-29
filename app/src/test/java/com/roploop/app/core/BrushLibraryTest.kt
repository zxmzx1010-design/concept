package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushLibraryTest {

    @Test
    fun libraryHas182BrushesAcross14Packs() {
        assertEquals(182, BrushLibrary.brushes.size)
        assertEquals(182, BrushLibrary.packs.sumOf { it.brushes.size })
        assertEquals(14, BrushLibrary.packs.size)
        assertTrue(BrushLibrary.packs.all { it.brushes.isNotEmpty() })
        assertEquals(14, BrushLibrary.packs.map { it.id }.toSet().size)
    }

    @Test
    fun brushIdsAreUniqueAndNonBlank() {
        val ids = BrushLibrary.brushes.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.isNotBlank() && !it.contains(';') && !it.contains(' ') })
    }

    @Test
    fun defaultBrushIsPenWithNeutralParameters() {
        val b = BrushLibrary.brush(null)
        assertEquals(BrushLibrary.DEFAULT_ID, b.id)
        assertEquals(BrushKind.PEN, b.kind)
        assertEquals(1f, b.widthFactor, 1e-6f)
        assertEquals(1f, b.opacity, 1e-6f)
        assertEquals(1f, b.pressure, 1e-6f)
        assertEquals("Pen", b.name)
        assertTrue(BrushLibrary.exists(BrushLibrary.DEFAULT_ID))
        assertFalse(BrushLibrary.exists("nope"))
        assertEquals(b.id, BrushLibrary.brush("unknown.id").id)
    }

    @Test
    fun everyPackHasDescriptionAndValidParameters() {
        for (p in BrushLibrary.packs) {
            assertTrue(p.id.isNotBlank())
            assertTrue(p.name.isNotBlank())
            for (b in p.brushes) {
                assertEquals(p.name, b.pack)
                assertTrue(b.name.isNotBlank())
                assertTrue(b.id.startsWith(p.id + "."))
                assertTrue(b.widthFactor > 0f)
                assertTrue(b.opacity in 0f..1f)
                assertTrue(b.pressure in 0f..1f)
                assertTrue(b.spacing > 0f)
                assertTrue(b.grain in 0f..1f)
            }
        }
        assertTrue(BrushLibrary.packs.filter { it.id != "basics" && it.id != "demo" }.all { it.description.isNotBlank() })
    }

    @Test
    fun conceptsPackNamesArePresent() {
        val names = BrushLibrary.packs.map { it.name }.toSet()
        for (expected in listOf(
            "Basics", "Waterful", "Crosshatching", "Ink and Blot Textures", "Halftones",
            "Memphis Patterns", "Exterior Walls", "Tiling Patterns", "Pencils", "Airbrushes",
            "Spray Paints", "Pastels", "Pens", "Demo Pack"
        )) {
            assertTrue("missing pack $expected", names.contains(expected))
        }
    }

    @Test
    fun allBrushKindsAreRepresented() {
        val kinds = BrushLibrary.brushes.map { it.kind }.toSet()
        for (k in BrushKind.values()) {
            assertTrue("no brush of kind $k", kinds.contains(k))
        }
    }

    @Test
    fun packOfFindsOwningPack() {
        assertEquals("basics", BrushLibrary.packOf(BrushLibrary.DEFAULT_ID)?.id)
        val halftone = BrushLibrary.brushes.first { it.kind == BrushKind.HALFTONE }
        assertEquals("Halftones", BrushLibrary.packOf(halftone.id)?.name)
        assertEquals(null, BrushLibrary.packOf("nope"))
    }

    @Test
    fun toolsPackMatchesInventory() {
        assertEquals(8, BrushLibrary.toolPackNames.size)
        assertTrue(BrushLibrary.toolPackNames.containsAll(listOf("Text", "Selection", "Rotate", "Zoom")))
    }

    @Test
    fun brushLookupByIdFromEachPack() {
        for (p in BrushLibrary.packs) {
            val b = BrushLibrary.brush(p.brushes.first().id)
            assertNotNull(b)
            assertTrue(b.id.startsWith(p.id + "."))
        }
    }
}
