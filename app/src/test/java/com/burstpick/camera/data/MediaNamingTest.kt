package com.burstpick.camera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gallery paging and MediaStore naming rules (plan.md M2 + M5).
 *
 * Kept pure: no MediaStore/ContentResolver here, only the ordering, paging and
 * filename-collision rules that M2's 5,000-image gallery and M5's save step
 * depend on. The Android side is a thin adapter over these.
 */
class MediaNamingTest {

    private fun batch(ids: List<Long>) = ids

    @Test
    fun `newest first ordering`() {
        // Gallery shows newest captures first; MediaStore DATE_ADDED descending.
        val ordered = MediaOrdering.newestFirst(
            listOf(
                MediaOrdering.Item(id = 1, dateAdded = 100),
                MediaOrdering.Item(id = 2, dateAdded = 300),
                MediaOrdering.Item(id = 3, dateAdded = 200),
            ),
        )
        assertEquals(listOf(2L, 3L, 1L), ordered.map { it.id })
    }

    @Test
    fun `stable for identical timestamps`() {
        // Same second is common with burst captures; order must be deterministic
        // so the gallery does not reshuffle on every query.
        val items = listOf(
            MediaOrdering.Item(id = 10, dateAdded = 500),
            MediaOrdering.Item(id = 11, dateAdded = 500),
            MediaOrdering.Item(id = 12, dateAdded = 500),
        )
        val a = MediaOrdering.newestFirst(items).map { it.id }
        val b = MediaOrdering.newestFirst(items.reversed()).map { it.id }
        assertEquals(a, b)
        assertEquals(listOf(12L, 11L, 10L), a) // id desc breaks the tie
    }

    @Test
    fun `empty gallery orders to empty`() {
        assertTrue(MediaOrdering.newestFirst(emptyList()).isEmpty())
    }

    @Test
    fun `paging covers every item exactly once`() {
        val items = (1L..25L).map { MediaOrdering.Item(id = it, dateAdded = it) }
        val ordered = MediaOrdering.newestFirst(items)
        val pageSize = 10
        val collected = mutableListOf<Long>()
        var page = 0
        while (true) {
            val slice = MediaOrdering.page(ordered, page, pageSize)
            if (slice.isEmpty()) break
            collected += slice.map { it.id }
            page++
        }
        assertEquals(25, collected.size)
        assertEquals(collected.distinct().size, collected.size)
        assertEquals(ordered.map { it.id }, collected)
    }

    @Test
    fun `page beyond the end is empty`() {
        val items = (1L..5L).map { MediaOrdering.Item(id = it, dateAdded = it) }
        assertTrue(MediaOrdering.page(MediaOrdering.newestFirst(items), page = 3, pageSize = 10).isEmpty())
    }

    @Test
    fun `negative page is treated as first page`() {
        val items = (1L..5L).map { MediaOrdering.Item(id = it, dateAdded = it) }
        assertEquals(2, MediaOrdering.page(MediaOrdering.newestFirst(items), page = -1, pageSize = 2).size)
    }

    @Test
    fun `zero page size yields empty instead of looping forever`() {
        val items = (1L..5L).map { MediaOrdering.Item(id = it, dateAdded = it) }
        assertTrue(MediaOrdering.page(MediaOrdering.newestFirst(items), page = 0, pageSize = 0).isEmpty())
    }

    // ---- Filename collisions (M3 re-burst in the same second) -----------

    @Test
    fun `same second bursts get distinct filenames`() {
        // plan.md M3 risk: "timestamp collisions when re-bursting in the same
        // second". Two bursts in the same second must not overwrite each other.
        val a = MediaNaming.batchDirectoryName(timestampMs = 1_700_000_000_000, sequence = 0)
        val b = MediaNaming.batchDirectoryName(timestampMs = 1_700_000_000_000, sequence = 1)
        assertTrue("collision: $a == $b", a != b)
    }

    @Test
    fun `frame filename is zero padded for lexical ordering`() {
        // Sorting filenames lexically must match numeric frame order, otherwise
        // frame_10 sorts before frame_2 and the review screen shuffles.
        val names = (0 until 12).map { MediaNaming.frameFileName(it) }
        assertEquals(names.sorted(), names)
        assertTrue(names.first().endsWith("000.jpg"))
    }

    @Test
    fun `saved filename carries batch and frame for traceability`() {
        val n = MediaNaming.savedFileName(batchId = "batch_1700000000000_0", frameIndex = 7)
        assertTrue("should mention frame: $n", n.contains("007"))
        assertTrue("must end .jpg: $n", n.endsWith(".jpg"))
    }

    @Test
    fun `filenames contain no path separators`() {
        // A batch id from a corrupt settings blob must not escape the directory.
        listOf(
            MediaNaming.batchDirectoryName(1L, 0),
            MediaNaming.frameFileName(3),
            MediaNaming.savedFileName("batch_1_0", 3),
        ).forEach { n ->
            assertFalse("path separator in $n", n.contains("/"))
            assertFalse("path separator in $n", n.contains("\\"))
            assertFalse("dot-dot in $n", n.contains(".."))
        }
    }

    @Test
    fun `batch id is sanitised when used as a directory`() {
        val n = MediaNaming.batchDirectoryName(1_700_000_000_000, 2)
        assertFalse(n.contains("/"))
        assertTrue(n.startsWith("batch_"))
    }
}
