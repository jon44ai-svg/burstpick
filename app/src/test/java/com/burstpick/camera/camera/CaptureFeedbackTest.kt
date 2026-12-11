package com.burstpick.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureFeedbackTest {

    @Test
    fun `a normal press animates and buzzes`() {
        val e = CaptureFeedback.effectFor(
            frontCamera = false,
            flashAvailable = true,
            flashWillFire = false,
            enabled = true,
        )
        assertTrue(e.animateShutter)
        assertTrue(e.haptic)
    }

    @Test
    fun `a disabled shutter produces no feedback`() {
        // Feedback on a press that did nothing is a lie: the user would wait for a
        // photo that is not being taken.
        val e = CaptureFeedback.effectFor(false, true, false, enabled = false)
        assertFalse(e.animateShutter)
        assertFalse(e.haptic)
        assertFalse(e.screenFlash)
    }

    @Test
    fun `a front camera with no flash lights the screen`() {
        // The only fill light a front camera has.
        val e = CaptureFeedback.effectFor(
            frontCamera = true,
            flashAvailable = false,
            flashWillFire = false,
            enabled = true,
        )
        assertTrue(e.screenFlash)
    }

    @Test
    fun `a rear camera never lights the screen`() {
        val e = CaptureFeedback.effectFor(
            frontCamera = false,
            flashAvailable = false,
            flashWillFire = false,
            enabled = true,
        )
        assertFalse(e.screenFlash)
    }

    @Test
    fun `a front camera with a real flash unit does not light the screen`() {
        // A few devices have a front flash; firing the screen as well would
        // overexpose the face.
        val e = CaptureFeedback.effectFor(
            frontCamera = true,
            flashAvailable = true,
            flashWillFire = false,
            enabled = true,
        )
        assertFalse(e.screenFlash)
    }

    @Test
    fun `screen flash is suppressed when the hardware flash will fire`() {
        // Both at once would wash the frame out.
        val e = CaptureFeedback.effectFor(
            frontCamera = true,
            flashAvailable = false,
            flashWillFire = true,
            enabled = true,
        )
        assertFalse(e.screenFlash)
    }

    @Test
    fun `the durations are short enough to feel like a confirmation`() {
        // A screen flash longer than a few hundred millis reads as a bug, and a
        // shutter animation longer than that feels laggy.
        assertTrue(CaptureFeedback.SCREEN_FLASH_DURATION_MS <= 400)
        assertTrue(CaptureFeedback.SHUTTER_PULSE_MS <= 250)
    }

    @Test
    fun `the shutter pulse is shorter than the screen flash`() {
        // The pulse acknowledges the press; the flash has to stay up long enough
        // to expose the sensor.
        assertTrue(CaptureFeedback.SHUTTER_PULSE_MS < CaptureFeedback.SCREEN_FLASH_DURATION_MS)
    }

    @Test
    fun `effect is stable for identical inputs`() {
        val a = CaptureFeedback.effectFor(true, false, false, true)
        val b = CaptureFeedback.effectFor(true, false, false, true)
        assertEquals(a, b)
    }
}
