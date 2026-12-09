package com.burstpick.camera.camera

import com.burstpick.camera.camera.FlashState.FlashMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashStateTest {

    private val available = FlashState(available = true)

    @Test
    fun `cycling walks off auto on off torch`() {
        assertEquals(FlashMode.ON, available.copy(mode = FlashMode.AUTO).next().mode)
        assertEquals(FlashMode.TORCH, available.copy(mode = FlashMode.ON).next().mode)
        assertEquals(FlashMode.OFF, available.copy(mode = FlashMode.TORCH).next().mode)
        assertEquals(FlashMode.AUTO, available.copy(mode = FlashMode.OFF).next().mode)
    }

    @Test
    fun `torch mode turns the torch on`() {
        val torch = available.copy(mode = FlashMode.ON).next()
        assertEquals(FlashMode.TORCH, torch.mode)
        assertTrue(torch.torchOn)
    }

    @Test
    fun `leaving torch mode turns the torch off`() {
        // A torch left burning after the user cycled away is a battery bug that
        // looks like the flash is stuck on.
        val after = available.copy(mode = FlashMode.TORCH).next()
        assertFalse(after.torchOn)
    }

    @Test
    fun `a device with no flash reports off and no torch`() {
        val noFlash = FlashState(mode = FlashMode.TORCH, torchOn = true, available = false)
        val next = noFlash.next()
        assertEquals(FlashMode.OFF, next.mode)
        assertFalse(next.torchOn)
    }

    @Test
    fun `capture mode never returns torch`() {
        // Torch is a framing light, not a per-shot mode; handing TORCH to
        // ImageCapture is meaningless and some devices reject it.
        assertEquals(FlashMode.ON, available.copy(mode = FlashMode.TORCH).captureMode())
    }

    @Test
    fun `capture mode passes through the real modes`() {
        assertEquals(FlashMode.OFF, available.copy(mode = FlashMode.OFF).captureMode())
        assertEquals(FlashMode.AUTO, available.copy(mode = FlashMode.AUTO).captureMode())
        assertEquals(FlashMode.ON, available.copy(mode = FlashMode.ON).captureMode())
    }

    @Test
    fun `an unavailable flash always captures with flash off`() {
        assertEquals(FlashMode.OFF, FlashState(available = false).captureMode())
    }

    @Test
    fun `every mode has a distinct label`() {
        val labels = FlashMode.entries.map { available.copy(mode = it).label() }
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun `an unavailable flash says so rather than claiming off`() {
        // "Flash off" would imply the user can turn it on.
        assertEquals("Flash unavailable", FlashState(available = false).label())
    }
}
