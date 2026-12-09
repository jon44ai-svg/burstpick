package com.burstpick.camera.camera

import com.burstpick.camera.camera.ZoomLadder.LensCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomLadderTest {

    // ---- applyDelta: the rule that stops pinch from jumping ----

    @Test
    fun `pinching out multiplies the current ratio`() {
        assertEquals(2f, ZoomLadder.applyDelta(current = 1f, factor = 2f, min = 1f, max = 8f), 1e-4f)
    }

    @Test
    fun `a second pinch continues from the first, not from a base`() {
        // This is the jump users see when zoom is set absolutely from gesture
        // state instead of relatively.
        val first = ZoomLadder.applyDelta(1f, 2f, 1f, 8f)
        val second = ZoomLadder.applyDelta(first, 2f, 1f, 8f)
        assertEquals(4f, second, 1e-4f)
    }

    @Test
    fun `the result is clamped to the device range`() {
        assertEquals(8f, ZoomLadder.applyDelta(6f, 10f, 1f, 8f), 1e-4f)
        assertEquals(1f, ZoomLadder.applyDelta(2f, 0.01f, 1f, 8f), 1e-4f)
    }

    @Test
    fun `an ultrawide device can go below 1x`() {
        assertEquals(0.5f, ZoomLadder.applyDelta(1f, 0.5f, 0.5f, 8f), 1e-4f)
    }

    @Test
    fun `a NaN pinch factor leaves zoom untouched`() {
        // A ScaleGestureDetector can report NaN on a degenerate span; letting it
        // through poisons every later multiplication.
        assertEquals(2f, ZoomLadder.applyDelta(2f, Float.NaN, 1f, 8f), 1e-4f)
    }

    @Test
    fun `a zero pinch factor leaves zoom untouched`() {
        assertEquals(2f, ZoomLadder.applyDelta(2f, 0f, 1f, 8f), 1e-4f)
    }

    @Test
    fun `a NaN current ratio recovers to the floor`() {
        assertEquals(1f, ZoomLadder.applyDelta(Float.NaN, 2f, 1f, 8f), 1e-4f)
    }

    @Test
    fun `an inverted device range still works`() {
        // Some OEMs report max < min; the ladder must not produce an empty set.
        assertEquals(2f, ZoomLadder.applyDelta(1f, 2f, max = 1f, min = 8f), 1e-4f)
    }

    // ---- build: which stops exist, and on which lens ----

    @Test
    fun `a single-lens device gets a digital-only ladder`() {
        val ladder = ZoomLadder.build(listOf(LensCategory.DEFAULT), min = 1f, max = 8f)
        assertTrue("every stop should bind the one available lens",
            ladder.all { it.lens == LensCategory.DEFAULT })
        assertEquals(listOf(1f, 2f, 5f, 8f), ladder.map { it.ratio })
    }

    @Test
    fun `a three-lens device maps stops to the right sensors`() {
        val ladder = ZoomLadder.build(
            availableLenses = listOf(
                LensCategory.ULTRA_WIDE,
                LensCategory.DEFAULT,
                LensCategory.TELEPHOTO,
            ),
            min = 0.5f,
            max = 10f,
        )
        val byRatio = ladder.associate { it.ratio to it.lens }
        assertEquals(LensCategory.ULTRA_WIDE, byRatio[0.5f])
        assertEquals(LensCategory.DEFAULT, byRatio[1f])
        assertEquals(LensCategory.TELEPHOTO, byRatio[2f])
        assertEquals(LensCategory.TELEPHOTO, byRatio[5f])
    }

    @Test
    fun `no stop exceeds what the device reports`() {
        val ladder = ZoomLadder.build(listOf(LensCategory.DEFAULT), min = 1f, max = 3f)
        assertTrue(ladder.all { it.ratio in 1f..3f })
        assertTrue("5x must not appear on a 3x device", ladder.none { it.ratio > 3f })
    }

    @Test
    fun `an ultrawide stop is omitted when the device cannot go below 1x`() {
        val ladder = ZoomLadder.build(listOf(LensCategory.DEFAULT), min = 1f, max = 8f)
        assertTrue(ladder.none { it.ratio < 1f })
    }

    @Test
    fun `a degenerate range still yields one usable stop`() {
        // Fixed-focus camera: min == max == 1. The UI must not divide by zero or
        // render an empty pill.
        val ladder = ZoomLadder.build(listOf(LensCategory.DEFAULT), min = 1f, max = 1f)
        assertEquals(listOf(1f), ladder.map { it.ratio })
    }

    @Test
    fun `the ladder is ascending so the UI can render it in order`() {
        val ladder = ZoomLadder.build(
            listOf(LensCategory.ULTRA_WIDE, LensCategory.DEFAULT, LensCategory.TELEPHOTO),
            min = 0.5f,
            max = 10f,
        )
        assertEquals(ladder.map { it.ratio }, ladder.map { it.ratio }.sorted())
    }

    // ---- rungFor: which lens serves a continuous value ----

    @Test
    fun `a ratio between stops uses the stop below it`() {
        val ladder = ZoomLadder.build(
            listOf(LensCategory.ULTRA_WIDE, LensCategory.DEFAULT, LensCategory.TELEPHOTO),
            0.5f, 10f,
        )
        assertEquals(LensCategory.DEFAULT, ZoomLadder.rungFor(ladder, 1.5f)?.lens)
        assertEquals(LensCategory.TELEPHOTO, ZoomLadder.rungFor(ladder, 2.0f)?.lens)
    }

    @Test
    fun `below the first stop falls back to the first rung`() {
        val ladder = ZoomLadder.build(listOf(LensCategory.DEFAULT), 1f, 8f)
        assertEquals(1f, ZoomLadder.rungFor(ladder, 0.9f)?.ratio)
    }

    @Test
    fun `an empty ladder has no rung rather than throwing`() {
        assertEquals(null, ZoomLadder.rungFor(emptyList(), 1f))
    }
}
