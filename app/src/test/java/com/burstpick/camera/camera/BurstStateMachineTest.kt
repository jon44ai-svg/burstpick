package com.burstpick.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstStateMachineTest {

    @Test
    fun `valid sizes start a burst and create its directory`() {
        BurstStateMachine.allowedSizes.forEach { size ->
            val t = BurstStateMachine.start("batch_1", size)
            val s = t.state as BurstState.Capturing
            assertEquals(size, s.total)
            assertEquals(0, s.captured)
            assertEquals(BurstEffect.CreateBatchDir("batch_1"), t.effect)
        }
    }

    @Test
    fun `unsupported size fails instead of silently clamping`() {
        val t = BurstStateMachine.start("batch_1", 7)
        assertTrue(t.state is BurstState.Failed)
        assertEquals(BurstEffect.NoOp, t.effect)
    }

    @Test
    fun `ten frame burst completes on exactly the tenth frame`() {
        var state: BurstState = BurstStateMachine.start("b", 10).state
        repeat(9) { i ->
            val t = BurstStateMachine.frameCaptured(state)
            state = t.state
            val capturing = state as BurstState.Capturing
            assertEquals(i + 1, capturing.captured)
            assertTrue("frame ${i + 1} must write", t.effect is BurstEffect.WriteFrame)
        }
        val finalT = BurstStateMachine.frameCaptured(state)
        assertEquals(BurstState.Complete("b", 10), finalT.state)
        assertEquals(BurstEffect.FinaliseBatch("b", 10), finalT.effect)
    }

    @Test
    fun `frames beyond the total do not restart the burst`() {
        var state: BurstState = BurstStateMachine.start("b", 5).state
        repeat(5) { state = BurstStateMachine.frameCaptured(state).state }
        assertTrue(state is BurstState.Complete)
        // A late callback must be inert, not start a new batch.
        val late = BurstStateMachine.frameCaptured(state)
        assertEquals(BurstState.Complete("b", 5), late.state)
        assertEquals(BurstEffect.NoOp, late.effect)
    }

    @Test
    fun `cancel after zero frames deletes the directory`() {
        val running = BurstStateMachine.start("b", 10).state
        val t = BurstStateMachine.cancel(running)
        val cancelled = t.state as BurstState.Cancelled
        assertEquals(0, cancelled.captured)
        assertFalse(cancelled.keepPartial)
        assertEquals(BurstEffect.DeleteBatchDir("b"), t.effect)
    }

    @Test
    fun `cancel mid burst keeps a usable partial`() {
        var state: BurstState = BurstStateMachine.start("b", 10).state
        repeat(4) { state = BurstStateMachine.frameCaptured(state).state }
        val t = BurstStateMachine.cancel(state)
        val cancelled = t.state as BurstState.Cancelled
        assertEquals(4, cancelled.captured)
        assertTrue(cancelled.keepPartial)
        // Finalise, never delete: the four complete frames stay usable.
        assertEquals(BurstEffect.FinaliseBatch("b", 4), t.effect)
    }

    @Test
    fun `frames arriving after cancel are ignored`() {
        var state: BurstState = BurstStateMachine.start("b", 10).state
        state = BurstStateMachine.frameCaptured(state).state
        state = BurstStateMachine.cancel(state).state
        val late = BurstStateMachine.frameCaptured(state)
        assertTrue(late.state is BurstState.Cancelled)
        assertEquals(BurstEffect.NoOp, late.effect)
    }

    @Test
    fun `failure always discards the partial`() {
        var state: BurstState = BurstStateMachine.start("b", 15).state
        repeat(7) { state = BurstStateMachine.frameCaptured(state).state }
        val t = BurstStateMachine.fail(state, "disk full")
        val failed = t.state as BurstState.Failed
        assertEquals("disk full", failed.reason)
        assertEquals(BurstEffect.DeleteBatchDir("b"), t.effect)
    }

    @Test
    fun `progress reflects captured frames`() {
        var state: BurstState = BurstStateMachine.start("b", 5).state
        assertEquals(0f, (state as BurstState.Capturing).progress, 1e-6f)
        state = BurstStateMachine.frameCaptured(state).state
        assertEquals(0.2f, (state as BurstState.Capturing).progress, 1e-6f)
        assertEquals(4, state.remaining)
    }

    @Test
    fun `inter frame delay stays inside the 3 to 5 fps band`() {
        // 10 fps requested -> clamped to 5 -> 200ms
        assertEquals(200, BurstStateMachine.interFrameDelayMs(10f))
        // 1 fps requested -> clamped to 3 -> 333ms
        assertEquals(333, BurstStateMachine.interFrameDelayMs(1f))
        // Mid-band value passes through.
        assertEquals(250, BurstStateMachine.interFrameDelayMs(4f))
    }
}
