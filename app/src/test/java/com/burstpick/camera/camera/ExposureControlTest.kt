package com.burstpick.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExposureControlTest {

    private val twoStops = -2f..2f

    @Test
    fun `zero EV maps to index zero`() {
        assertEquals(0, ExposureControl.indexFor(0f, twoStops))
    }

    @Test
    fun `one stop is three index steps`() {
        assertEquals(3, ExposureControl.indexFor(1f, twoStops))
        assertEquals(-3, ExposureControl.indexFor(-1f, twoStops))
    }

    @Test
    fun `a request beyond the device range is clamped`() {
        // Some devices fail silently on an out-of-range index; clamping here means
        // one behaviour everywhere.
        assertEquals(6, ExposureControl.indexFor(5f, twoStops))
        assertEquals(-6, ExposureControl.indexFor(-5f, twoStops))
    }

    @Test
    fun `a narrow device range clamps sooner`() {
        assertEquals(3, ExposureControl.indexFor(2f, -1f..1f))
    }

    @Test
    fun `an inverted range still yields a usable index`() {
        // Defensive: an OEM reporting the range backwards must not throw at
        // coerceIn, which is easy to do with an empty range.
        val index = ExposureControl.indexFor(0f, 2f..-2f)
        assertTrue(index in -6..6)
    }

    @Test
    fun `a NaN request falls back to zero rather than corrupting the index`() {
        assertEquals(0, ExposureControl.indexFor(Float.NaN, twoStops))
    }

    @Test
    fun `labels carry an explicit sign for positive values`() {
        assertEquals("+1", ExposureControl.label(1f))
        assertEquals("-1", ExposureControl.label(-1f))
        assertEquals("0", ExposureControl.label(0f))
    }

    @Test
    fun `fractional thirds read as one decimal`() {
        assertEquals("+0.3", ExposureControl.label(0.333f))
        assertEquals("-0.7", ExposureControl.label(-0.667f))
    }

    @Test
    fun `a tiny non-zero value is treated as zero`() {
        // Otherwise the UI flickers between "0" and "+0.0" at rest.
        assertEquals("0", ExposureControl.label(0.01f))
    }

    @Test
    fun `clamping keeps an in-range value untouched`() {
        assertEquals(0.7f, ExposureControl.clampStops(0.7f, twoStops), 1e-4f)
    }

    @Test
    fun `clamping bounds an out-of-range value`() {
        assertEquals(2f, ExposureControl.clampStops(9f, twoStops), 1e-4f)
        assertEquals(-2f, ExposureControl.clampStops(-9f, twoStops), 1e-4f)
    }
}

class HdrPolicyTest {

    @Test
    fun `an unsupported camera reports unavailable`() {
        assertEquals(HdrPolicy.State.UNAVAILABLE, HdrPolicy.state(supported = false, requested = true))
    }

    @Test
    fun `a supported camera honours the preference`() {
        assertEquals(HdrPolicy.State.OFF, HdrPolicy.state(true, false))
        assertEquals(HdrPolicy.State.ON, HdrPolicy.state(true, true))
    }

    @Test
    fun `the toggle is inert on an unsupported camera`() {
        assertFalse(HdrPolicy.canToggle(false))
        assertTrue(HdrPolicy.canToggle(true))
    }

    @Test
    fun `unavailable is labelled differently from off`() {
        // "HDR off" implies the user can turn it on; that would be a lie.
        assertTrue(HdrPolicy.label(HdrPolicy.State.UNAVAILABLE).contains("unavailable"))
        assertFalse(HdrPolicy.label(HdrPolicy.State.OFF).contains("unavailable"))
    }

    @Test
    fun `every state has a distinct label`() {
        val labels = HdrPolicy.State.entries.map { HdrPolicy.label(it) }
        assertEquals(labels.size, labels.toSet().size)
    }
}
