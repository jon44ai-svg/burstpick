package com.burstpick.camera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavePlanTest {

    private fun kept(vararg indices: Int) = indices.map { it to "/cache/batch_1/frame_${it.toString().padStart(3, '0')}.jpg" }.toList()

    @Test
    fun `every kept frame becomes one write in rank order`() {
        val plan = SavePlan.forKeptFrames(kept(2, 0, 5), batchId = "batch_1")
        assertEquals(listOf(2, 0, 5), plan.writes.map { it.frameIndex })
        assertEquals(3, plan.writes.size)
    }

    @Test
    fun `display names are unique so nothing is overwritten`() {
        val plan = SavePlan.forKeptFrames(kept(0, 1, 2, 3), batchId = "batch_1")
        assertFalse(SavePlan.hasDuplicateNames(plan))
        assertEquals(4, plan.writes.map { it.displayName }.toSet().size)
    }

    @Test
    fun `already saved frames are not written twice`() {
        // A retry after a partial failure must not duplicate files.
        val plan = SavePlan.forKeptFrames(kept(0, 1, 2), batchId = "batch_1", alreadySaved = setOf(1))
        assertEquals(listOf(0, 2), plan.writes.map { it.frameIndex })
    }

    @Test
    fun `nothing kept means no writes and cache may not be cleared`() {
        val plan = SavePlan.forKeptFrames(emptyList(), batchId = "batch_1")
        assertTrue(plan.writes.isEmpty())
        assertFalse(plan.mayClearCacheAfterwards)
    }

    @Test
    fun `cache is cleared only when every write succeeded`() {
        assertTrue(SavePlan.canClearCache(planned = 3, succeeded = 3))
        assertFalse(SavePlan.canClearCache(planned = 3, succeeded = 2))
        assertFalse(SavePlan.canClearCache(planned = 3, succeeded = 0))
    }

    @Test
    fun `zero planned writes never authorises clearing`() {
        // Guards the empty-selection path: nothing written means nothing to
        // justify deleting the user's cached burst.
        assertFalse(SavePlan.canClearCache(planned = 0, succeeded = 0))
    }

    @Test
    fun `more successes than planned is still safe to clear`() {
        assertTrue(SavePlan.canClearCache(planned = 2, succeeded = 3))
    }
}
