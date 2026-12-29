package com.roploop.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GalleryStoreTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun moveToTrashRemovesFromActiveListAndShowsInTrash() {
        val a = SketchbookStore.create(folder.root, "Alpha")
        val b = SketchbookStore.create(folder.root, "Beta")
        val trashed = SketchbookStore.moveToTrash(folder.root, a)
        assertNotNull(trashed)
        assertFalse(a.exists())
        assertTrue(trashed!!.exists())
        assertEquals(1, SketchbookStore.list(folder.root).size)
        assertEquals("Beta", SketchbookStore.nameOf(SketchbookStore.list(folder.root)[0]))
        val trash = SketchbookStore.listTrash(folder.root)
        assertEquals(1, trash.size)
        assertEquals("Alpha", SketchbookStore.trashDisplayName(trash[0]))
        assertNull(SketchbookStore.moveToTrash(folder.root, a))
    }

    @Test
    fun moveToTrashHandlesDuplicateNamesAtSameMillis() {
        val a = SketchbookStore.create(folder.root, "Same")
        val b = SketchbookStore.create(folder.root, "Same")
        val t1 = SketchbookStore.moveToTrash(folder.root, a)!!
        val t2 = SketchbookStore.moveToTrash(folder.root, b)!!
        assertTrue(t1.exists() && t2.exists())
        assertFalse(t1.name == t2.name)
        val names = SketchbookStore.listTrash(folder.root).map { SketchbookStore.trashDisplayName(it) }.toSet()
        assertEquals(setOf("Same", "Same 2"), names)
    }

    @Test
    fun displayNameHandlesTrashWithCollisionPrefix() {
        val f = SketchbookStore.create(folder.root, "My Book")
        val t = SketchbookStore.moveToTrash(folder.root, f)!!
        // محاكاة تصادم: بادئة "2_"
        val collide = File(t.parentFile, "2_${t.name}")
        assertTrue(t.renameTo(collide))
        assertEquals("My Book", SketchbookStore.trashDisplayName(collide))
    }

    @Test
    fun restoreBringsBookBackWithOriginalName() {
        val f = SketchbookStore.create(folder.root, "To Restore")
        val t = SketchbookStore.moveToTrash(folder.root, f)!!
        val restored = SketchbookStore.restore(folder.root, t)
        assertNotNull(restored)
        assertTrue(restored!!.exists())
        assertFalse(t.exists())
        assertEquals("To Restore", SketchbookStore.nameOf(restored))
        assertEquals(1, SketchbookStore.list(folder.root).size)
        assertEquals(0, SketchbookStore.listTrash(folder.root).size)
        assertNull(SketchbookStore.restore(folder.root, t))
    }

    @Test
    fun restoreWithNameCollisionGetsUniqueName() {
        val f = SketchbookStore.create(folder.root, "Twin")
        val t = SketchbookStore.moveToTrash(folder.root, f)!!
        SketchbookStore.create(folder.root, "Twin")
        val restored = SketchbookStore.restore(folder.root, t)!!
        assertEquals("Twin 2", SketchbookStore.nameOf(restored))
        assertEquals(2, SketchbookStore.list(folder.root).size)
    }

    @Test
    fun deleteForeverRemovesFromTrash() {
        val f = SketchbookStore.create(folder.root, "Doomed")
        val t = SketchbookStore.moveToTrash(folder.root, f)!!
        assertTrue(SketchbookStore.deleteForever(t))
        assertFalse(t.exists())
        assertEquals(0, SketchbookStore.listTrash(folder.root).size)
    }

    @Test
    fun purgeRemovesOnlyExpiredItems() {
        val old = SketchbookStore.create(folder.root, "Old")
        val fresh = SketchbookStore.create(folder.root, "Fresh")
        val tOld = SketchbookStore.moveToTrash(folder.root, old)!!
        val tFresh = SketchbookStore.moveToTrash(folder.root, fresh)!!
        val now = System.currentTimeMillis() + 1000
        val oldTime = now - SketchbookStore.TRASH_RETENTION_MS - 5000
        assertTrue(tOld.setLastModified(oldTime))
        assertEquals(1, SketchbookStore.purgeTrash(folder.root, now = now))
        assertFalse(tOld.exists())
        assertTrue(tFresh.exists())
        assertEquals(1, SketchbookStore.listTrash(folder.root).size)
        // لا شيء منتهٍ بعد
        assertEquals(0, SketchbookStore.purgeTrash(folder.root, now = now))
    }

    @Test
    fun retentionIsThirtyDays() {
        assertEquals(30L * 24 * 60 * 60 * 1000, SketchbookStore.TRASH_RETENTION_MS)
    }

    @Test
    fun searchIsCaseInsensitiveByName() {
        SketchbookStore.create(folder.root, "Mountain Lake")
        SketchbookStore.create(folder.root, "City Night")
        SketchbookStore.create(folder.root, "mountain Trail")
        assertEquals(2, SketchbookStore.search(folder.root, "MOUNTAIN").size)
        assertEquals(1, SketchbookStore.search(folder.root, "night").size)
        assertEquals(0, SketchbookStore.search(folder.root, "zzz").size)
        assertEquals(3, SketchbookStore.search(folder.root, "   ").size) // استعلام فارغ يرجع الكل
        assertEquals(3, SketchbookStore.search(folder.root, "").size)
    }

    @Test
    fun listSupportsSortOrders() {
        val c = SketchbookStore.create(folder.root, "Charlie")
        val a = SketchbookStore.create(folder.root, "alpha")
        val b = SketchbookStore.create(folder.root, "Bravo")
        a.setLastModified(1_000_000L)
        b.setLastModified(2_000_000L)
        c.setLastModified(3_000_000L)
        assertEquals(listOf("Charlie", "Bravo", "alpha"), SketchbookStore.list(folder.root, null, BookSort.NEWEST).map { SketchbookStore.nameOf(it) })
        assertEquals(listOf("alpha", "Bravo", "Charlie"), SketchbookStore.list(folder.root, null, BookSort.OLDEST).map { SketchbookStore.nameOf(it) })
        assertEquals(listOf("alpha", "Bravo", "Charlie"), SketchbookStore.list(folder.root, null, BookSort.NAME_AZ).map { SketchbookStore.nameOf(it) })
        assertEquals(listOf("Charlie", "Bravo", "alpha"), SketchbookStore.list(folder.root, null, BookSort.NAME_ZA).map { SketchbookStore.nameOf(it) })
        // بحث + ترتيب
        assertEquals(listOf("alpha", "Charlie"), SketchbookStore.list(folder.root, "l", BookSort.NAME_AZ).map { SketchbookStore.nameOf(it) })
        assertEquals(listOf("Bravo"), SketchbookStore.list(folder.root, "rav", BookSort.NEWEST).map { SketchbookStore.nameOf(it) })
    }
}
