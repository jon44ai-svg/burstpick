package com.burstpick.camera.camera

import com.burstpick.camera.camera.ManualControls.WhiteBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualControlsTest {

    private val minFocus = 10f // dioptres, i.e. 10cm closest focus

    @Test
    fun `slider at zero is infinity`() {
        assertEquals(0f, ManualControls.focusDioptresFor(0f, minFocus), 1e-4f)
        assertEquals("∞", ManualControls.metresFor(0f))
    }

    @Test
    fun `slider at one is the closest focus distance`() {
        assertEquals(minFocus, ManualControls.focusDioptresFor(1f, minFocus), 1e-4f)
    }

    @Test
    fun `the curve is monotonic`() {
        // A focus slider that can go backwards mid-travel is unusable.
        var previous = -1f
        for (i in 0..20) {
            val d = ManualControls.focusDioptresFor(i / 20f, minFocus)
            assertTrue("dioptres decreased at $i: $previous -> $d", d >= previous)
            previous = d
        }
    }

    @Test
    fun `the mid-travel position is not the arithmetic midpoint`() {
        // The whole reason for a curve: linear would put 5 dioptres (20cm) at the
        // centre, leaving nothing for the distances people actually shoot at.
        val mid = ManualControls.focusDioptresFor(0.5f, minFocus)
        assertTrue("expected below linear midpoint, got $mid", mid < minFocus / 2f)
    }

    @Test
    fun `a position outside zero to one is clamped`() {
        assertEquals(0f, ManualControls.focusDioptresFor(-3f, minFocus), 1e-4f)
        assertEquals(minFocus, ManualControls.focusDioptresFor(4f, minFocus), 1e-4f)
    }

    @Test
    fun `a NaN position falls back to infinity rather than a random distance`() {
        assertEquals(0f, ManualControls.focusDioptresFor(Float.NaN, minFocus), 1e-4f)
    }

    @Test
    fun `a degenerate focus range yields infinity instead of dividing by zero`() {
        assertEquals(0f, ManualControls.focusDioptresFor(0.5f, 0f), 1e-4f)
    }

    @Test
    fun `metres are labelled for near and far`() {
        assertEquals("0.5m", ManualControls.metresFor(2f))
        assertEquals("2.0m", ManualControls.metresFor(0.5f))
    }

    @Test
    fun `distant focus reads as whole metres`() {
        // 1/0.05 = 20m; a decimal there is noise.
        assertEquals("20m", ManualControls.metresFor(0.05f))
    }

    @Test
    fun `ISO is clamped into the supported range`() {
        assertEquals(800, ManualControls.nearestIso(999, 100..800))
        assertEquals(100, ManualControls.nearestIso(50, 100..800))
        assertEquals(400, ManualControls.nearestIso(400, 100..800))
    }

    @Test
    fun `an empty ISO range leaves the request untouched`() {
        // Defensive: coerceIn on an empty range throws.
        assertEquals(3200, ManualControls.nearestIso(3200, IntRange.EMPTY))
    }

    @Test
    fun `a supported white balance preset is kept`() {
        val supported = setOf(WhiteBalance.AUTO, WhiteBalance.DAYLIGHT)
        assertEquals(
            WhiteBalance.DAYLIGHT,
            ManualControls.nearestWhiteBalance(WhiteBalance.DAYLIGHT, supported),
        )
    }

    @Test
    fun `an unsupported preset falls back to auto`() {
        val supported = setOf(WhiteBalance.AUTO)
        assertEquals(
            WhiteBalance.AUTO,
            ManualControls.nearestWhiteBalance(WhiteBalance.CLOUDY, supported),
        )
    }

    @Test
    fun `with no supported presets the answer is null rather than a lie`() {
        assertEquals(
            null,
            ManualControls.nearestWhiteBalance(WhiteBalance.CLOUDY, emptySet()),
        )
    }

    @Test
    fun `settings report manual only when something is overridden`() {
        assertTrue(!ManualControls.Settings().isManual)
        assertTrue(ManualControls.Settings(iso = 400).isManual)
        assertTrue(ManualControls.Settings(focusDioptres = 2f).isManual)
        assertTrue(ManualControls.Settings(whiteBalance = WhiteBalance.DAYLIGHT).isManual)
    }
}
