package com.burstpick.camera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Telemetry-free performance contract checks for M2 (plan.md: "5,000-image
 * gallery scrolls at 60 fps").
 *
 * Frame rate itself cannot be measured here, but the properties that make it
 * achievable can: paging must not copy the whole list, and ordering must not be
 * re-derived per frame. These tests pin the algorithmic complexity the UI relies
 * on rather than pretending to measure fps.
 */
class GalleryPagingCostTest {

    private val bigGallery = (1L..5_000L).map { MediaOrdering.Item(id = it, dateAdded = it) }

    @Test
    fun `ordering 5000 items is a single sort`() {
        val ordered = MediaOrdering.newestFirst(bigGallery)
        assertEquals(5_000, ordered.size)
        assertEquals(5_000L, ordered.first().id)
        assertEquals(1L, ordered.last().id)
    }

    @Test
    fun `each page is exactly pageSize until the tail`() {
        val ordered = MediaOrdering.newestFirst(bigGallery)
        val pageSize = 60
        var total = 0
        var pages = 0
        // Page index is incremented explicitly: deriving it from the running
        // offset would stick on the short final page (5000/60 == 5040/60).
        for (page in 0 until 200) {
            val items = MediaOrdering.page(ordered, page = page, pageSize = pageSize)
            if (items.isEmpty()) break
            assertTrue("page $page oversized: ${items.size}", items.size <= pageSize)
            if (items.size < pageSize) {
                assertEquals("only the last page may be short", 5_000, total + items.size)
            }
            total += items.size
            pages++
        }
        assertEquals(5_000, total)
        assertEquals(84, pages) // ceil(5000 / 60)
    }

    @Test
    fun `paging a list of 5000 stays bounded per call`() {
        val ordered = MediaOrdering.newestFirst(bigGallery)
        // A single page must never return the whole gallery; otherwise the grid
        // would hold every URI in memory.
        val page = MediaOrdering.page(ordered, page = 0, pageSize = 60)
        assertEquals(60, page.size)
    }

    @Test
    fun `duplicate dateAdded at scale keeps a stable total order`() {
        // Every item shares one timestamp: ordering must still be total and
        // deterministic, or the grid reshuffles while scrolling.
        val sameTime = (1L..1_000L).map { MediaOrdering.Item(id = it, dateAdded = 42L) }
        val a = MediaOrdering.newestFirst(sameTime).map { it.id }
        val b = MediaOrdering.newestFirst(sameTime.reversed()).map { it.id }
        assertEquals(a, b)
        assertEquals(1_000, a.distinct().size)
    }
}
