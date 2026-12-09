package com.burstpick.camera.camera

import com.burstpick.camera.camera.SelfTimer.Option
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfTimerTest {

    @Test
    fun `cycling walks off three ten and back`() {
        assertEquals(Option.THREE, SelfTimer.next(Option.OFF))
        assertEquals(Option.TEN, SelfTimer.next(Option.THREE))
        assertEquals(Option.OFF, SelfTimer.next(Option.TEN))
    }

    @Test
    fun `off does not delay a capture`() {
        assertFalse(SelfTimer.shouldDelay(Option.OFF))
    }

    @Test
    fun `both timed options delay a capture`() {
        assertTrue(SelfTimer.shouldDelay(Option.THREE))
        assertTrue(SelfTimer.shouldDelay(Option.TEN))
    }

    @Test
    fun `delay matches the advertised seconds`() {
        assertEquals(3000L, SelfTimer.delayMs(Option.THREE))
        assertEquals(10_000L, SelfTimer.delayMs(Option.TEN))
        assertEquals(0L, SelfTimer.delayMs(Option.OFF))
    }

    @Test
    fun `labels distinguish off from a zero delay`() {
        assertEquals("Timer off", SelfTimer.label(Option.OFF))
        assertEquals("3s", SelfTimer.label(Option.THREE))
        assertEquals("10s", SelfTimer.label(Option.TEN))
    }

    @Test
    fun `every option is reachable by cycling`() {
        // A cycle that skips a value makes it unreachable from the UI.
        val seen = mutableSetOf(Option.OFF)
        var o = Option.OFF
        repeat(Option.entries.size - 1) {
            o = SelfTimer.next(o)
            seen += o
        }
        assertEquals(Option.entries.toSet(), seen)
    }
}
