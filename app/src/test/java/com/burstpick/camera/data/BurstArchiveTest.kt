package com.burstpick.camera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstArchiveTest {

    private fun record(id: String, at: Long, saved: List<String> = listOf("a.jpg")) =
        BurstRecord(
            batchId = id,
            createdAt = at,
            rankedFrameIndices = listOf(0, 1),
            bestFrameIndex = 0,
            keptFrameIndices = listOf(0),
            savedDisplayNames = saved,
        )

    @Test
    fun `adding a record puts it first`() {
        val list = BurstArchive.add(emptyList(), record("b1", 100))
        assertEquals(listOf("b1"), list.map { it.batchId })
    }

    @Test
    fun `newer bursts sort before older ones`() {
        var list = BurstArchive.add(emptyList(), record("old", 100))
        list = BurstArchive.add(list, record("new", 200))
        assertEquals(listOf("new", "old"), list.map { it.batchId })
    }

    @Test
    fun `re-saving the same burst replaces rather than duplicates`() {
        // Saving twice (kept more frames, tried again) must not make two history
        // rows for one capture.
        var list = BurstArchive.add(emptyList(), record("b1", 100, listOf("a.jpg")))
        list = BurstArchive.add(list, record("b1", 100, listOf("a.jpg", "b.jpg")))
        assertEquals(1, list.size)
        assertEquals(listOf("a.jpg", "b.jpg"), list.first().savedDisplayNames)
    }

    @Test
    fun `the archive is capped and drops the oldest`() {
        var list = emptyList<BurstRecord>()
        repeat(5) { i -> list = BurstArchive.add(list, record("b$i", i.toLong()), max = 3) }
        assertEquals(3, list.size)
        assertEquals(listOf("b4", "b3", "b2"), list.map { it.batchId })
    }

    @Test
    fun `a cap smaller than one still keeps one record`() {
        // Defensive: a 0 would make the history screen permanently empty.
        val list = BurstArchive.add(emptyList(), record("b1", 1), max = 0)
        assertEquals(1, list.size)
    }

    @Test
    fun `removing drops only the named record`() {
        var list = BurstArchive.add(emptyList(), record("b1", 100))
        list = BurstArchive.add(list, record("b2", 200))
        val after = BurstArchive.remove(list, "b1")
        assertEquals(listOf("b2"), after.map { it.batchId })
    }

    @Test
    fun `a record whose files are all gone is stale`() {
        val list = listOf(record("gone", 100, listOf("x.jpg", "y.jpg")))
        val stale = BurstArchive.staleRecords(list) { false }
        assertEquals(listOf("gone"), stale.map { it.batchId })
    }

    @Test
    fun `a record with any surviving file is not stale`() {
        val list = listOf(record("partial", 100, listOf("x.jpg", "y.jpg")))
        val stale = BurstArchive.staleRecords(list) { it == "y.jpg" }
        assertTrue(stale.isEmpty())
    }

    @Test
    fun `an unsaved burst is never stale`() {
        // Nothing was saved, so there is nothing missing; reporting it stale would
        // delete the user's chance to look at frames that still exist in cache.
        val list = listOf(record("unsaved", 100, saved = emptyList()))
        assertTrue(BurstArchive.staleRecords(list) { false }.isEmpty())
    }

    @Test
    fun `records preserve ranking order`() {
        val r = BurstRecord("b", 1, listOf(3, 1, 2), 3, listOf(3), emptyList())
        assertEquals(listOf(3, 1, 2), r.rankedFrameIndices)
        assertEquals(3, r.bestFrameIndex)
    }
}
