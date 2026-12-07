package com.burstpick.camera.review

import com.burstpick.camera.analysis.FrameScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewReducerTest {

    private fun frame(index: Int, sharpness: Float = 0.8f) =
        ScoredFrame(
            score = FrameScore(index, sharpness, 0.8f, 0.8f, 0.9f, 1f, 1),
            path = "/cache/batch_1/frame_${index.toString().padStart(3, '0')}.jpg",
        )

    /** Ranked frames, as [com.burstpick.camera.analysis.Scorer] would return them. */
    private fun ranked(count: Int) = (0 until count).map { frame(it, sharpness = 1f - it / 20f) }

    @Test
    fun `top three are preselected on open`() {
        val state = ReviewState.from(ranked(10))
        assertEquals(setOf(0, 1, 2), state.selected)
    }

    @Test
    fun `small batch preselects everything so save stays available`() {
        val state = ReviewState.from(ranked(2))
        assertEquals(setOf(0, 1), state.selected)
        assertTrue(state.canSave)
    }

    @Test
    fun `best frame is the top ranked one`() {
        assertEquals(0, ReviewState.from(ranked(10)).bestFrameIndex)
    }

    @Test
    fun `empty batch cannot save`() {
        val state = ReviewState.from(emptyList())
        assertFalse(state.canSave)
        assertEquals(emptySet<Int>(), state.selected)
        assertEquals(null, state.bestFrameIndex)
    }

    @Test
    fun `toggle deselects a preselected frame`() {
        val state = ReviewReducer.toggle(ReviewState.from(ranked(10)), 1)
        assertEquals(setOf(0, 2), state.selected)
    }

    @Test
    fun `toggle selects an unselected frame`() {
        val state = ReviewReducer.toggle(ReviewState.from(ranked(10)), 7)
        assertEquals(setOf(0, 1, 2, 7), state.selected)
    }

    @Test
    fun `unknown frame index is ignored`() {
        val before = ReviewState.from(ranked(5))
        val after = ReviewReducer.toggle(before, 99)
        assertEquals(before, after)
    }

    @Test
    fun `deselecting everything disables save`() {
        val state = ReviewReducer.clearSelection(ReviewState.from(ranked(5)))
        assertFalse(state.canSave)
        assertTrue(state.framesToSave.isEmpty())
    }

    @Test
    fun `select all then save order follows rank not tap order`() {
        // Saved files must be ordered by rank so the first saved frame is the
        // Best one, regardless of what order the user tapped.
        var state = ReviewState.from(ranked(5))
        state = ReviewReducer.clearSelection(state)
        listOf(4, 1, 3).forEach { state = ReviewReducer.toggle(state, it) }
        assertEquals(listOf(1, 3, 4), state.framesToSave.map { it.score.frameIndex })
    }

    @Test
    fun `restore filters stale indices from a previous batch`() {
        // A persisted selection from a 10-frame batch must not select anything
        // outside a 3-frame batch restored after rotation.
        val state = ReviewReducer.restore(ReviewState.from(ranked(3)), setOf(0, 5, 9))
        assertEquals(setOf(0), state.selected)
    }

    @Test
    fun `restore keeps valid indices exactly`() {
        val state = ReviewReducer.restore(ReviewState.from(ranked(10)), setOf(2, 4))
        assertEquals(setOf(2, 4), state.selected)
    }

    @Test
    fun `selection survives a round trip through saved indices`() {
        var state = ReviewState.from(ranked(8))
        state = ReviewReducer.toggle(state, 6)
        state = ReviewReducer.toggle(state, 0)
        val persisted = state.selected
        val restored = ReviewReducer.restore(ReviewState.from(ranked(8)), persisted)
        assertEquals(state.selected, restored.selected)
    }
}
