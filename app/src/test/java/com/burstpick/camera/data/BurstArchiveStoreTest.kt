package com.burstpick.camera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BurstArchiveStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun record(id: String, at: Long) = BurstRecord(
        batchId = id,
        createdAt = at,
        rankedFrameIndices = listOf(0),
        bestFrameIndex = 0,
        keptFrameIndices = listOf(0),
        savedDisplayNames = listOf("$id.jpg"),
    )

    @Test
    fun `a missing index loads as empty rather than throwing`() {
        val store = BurstArchiveStore(File(temp.root, "missing.json"))
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun `a blank file loads as empty`() {
        val f = temp.newFile("blank.json").apply { writeText("  ") }
        assertTrue(BurstArchiveStore(f).load().isEmpty())
    }

    @Test
    fun `a corrupt index loads as empty instead of crashing`() {
        // A half-written index must not stop the app from taking photos.
        val f = temp.newFile("corrupt.json").apply { writeText("{not json") }
        assertTrue(BurstArchiveStore(f).load().isEmpty())
    }

    @Test
    fun `a record round-trips through the file`() {
        val f = File(temp.root, "index.json")
        val store = BurstArchiveStore(f)
        store.add(record("b1", 100))

        // A fresh store reads what the previous one wrote, which is the property
        // that matters across process restarts.
        val reloaded = BurstArchiveStore(f).load()
        assertEquals(listOf("b1"), reloaded.map { it.batchId })
        assertEquals(listOf("b1.jpg"), reloaded.first().savedDisplayNames)
    }

    @Test
    fun `records accumulate newest first`() {
        val f = File(temp.root, "index.json")
        val store = BurstArchiveStore(f)
        store.add(record("old", 100))
        store.add(record("new", 200))
        assertEquals(listOf("new", "old"), store.load().map { it.batchId })
    }

    @Test
    fun `removing persists the deletion`() {
        val f = File(temp.root, "index.json")
        val store = BurstArchiveStore(f)
        store.add(record("b1", 100))
        store.add(record("b2", 200))
        store.remove("b1")
        assertEquals(listOf("b2"), BurstArchiveStore(f).load().map { it.batchId })
    }

    @Test
    fun `a nested parent directory is created`() {
        val f = File(temp.root, "nested/dir/index.json")
        BurstArchiveStore(f).add(record("b1", 1))
        assertTrue(f.isFile)
    }
}
