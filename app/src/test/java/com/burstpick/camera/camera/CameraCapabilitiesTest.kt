package com.burstpick.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCapabilitiesTest {

    private fun size(w: Int, h: Int) = CameraCapabilities.Size(w, h)

    // A realistic back-camera size list: multiple 4:3 and 16:9 entries plus a
    // square mode, deliberately unsorted to prove sorting is not assumed.
    private val deviceSizes = listOf(
        size(1920, 1080), // 16:9
        size(4000, 3000), // 4:3
        size(1080, 1080), // 1:1
        size(640, 480),   // 4:3
        size(4032, 3024), // 4:3, near-duplicate of 4000x3000
        size(3840, 2160), // 16:9
        size(1280, 720),  // 16:9
        size(1440, 1440), // 1:1
    )

    @Test
    fun `4_3 preset selects smallest median and largest`() {
        val ratio = CameraCapabilities.Ratio.RATIO_4_3
        // 4:3 sizes by area: 640x480 < 4000x3000 < 4032x3024
        assertEquals(size(640, 480), CameraCapabilities.selectSize(deviceSizes, ratio, CameraCapabilities.Resolution.LOW))
        assertEquals(size(4032, 3024), CameraCapabilities.selectSize(deviceSizes, ratio, CameraCapabilities.Resolution.MAX))
        // median of the three (index (3-1)/2 == 1)
        assertEquals(size(4000, 3000), CameraCapabilities.selectSize(deviceSizes, ratio, CameraCapabilities.Resolution.MEDIUM))
    }

    @Test
    fun `16_9 preset ignores non-matching ratios`() {
        val ratio = CameraCapabilities.Ratio.RATIO_16_9
        val sizes = CameraCapabilities.sizesForRatio(deviceSizes, ratio)
        assertEquals(listOf(size(1280, 720), size(1920, 1080), size(3840, 2160)), sizes)
        assertEquals(size(1920, 1080), CameraCapabilities.selectSize(deviceSizes, ratio, CameraCapabilities.Resolution.MEDIUM))
    }

    @Test
    fun `near duplicate ratio entries are deduplicated by area`() {
        // Several device sizes can share a ratio but differ in area (4032x3024
        // is 1.008x of 4000x3000). Presets must remain distinguishable, so the
        // two must not collapse to the same entry.
        val ratio = CameraCapabilities.Ratio.RATIO_4_3
        val areas = CameraCapabilities.sizesForRatio(deviceSizes, ratio).map { it.area }
        assertEquals(areas.distinct().size, areas.size)
        assertEquals(3, areas.size) // 640x480, 4000x3000, 4032x3024
    }

    @Test
    fun `missing ratio yields null instead of throwing`() {
        val only16x9 = listOf(size(1920, 1080))
        assertNull(CameraCapabilities.selectSize(only16x9, CameraCapabilities.Ratio.RATIO_1_1, CameraCapabilities.Resolution.MAX))
    }

    @Test
    fun `empty capability list yields null`() {
        assertNull(CameraCapabilities.selectSize(emptyList(), CameraCapabilities.Ratio.RATIO_4_3, CameraCapabilities.Resolution.LOW))
    }

    @Test
    fun `median preset is stable for even sized lists`() {
        val two = listOf(size(100, 100), size(400, 400))
        val picked = CameraCapabilities.selectSize(two, CameraCapabilities.Ratio.RATIO_1_1, CameraCapabilities.Resolution.MEDIUM)
        assertEquals(size(100, 100), picked)
    }

    @Test
    fun `zoom is clamped into range`() {
        assertEquals(1.0f, CameraCapabilities.clampZoom(0.1f, 1f, 8f), 1e-6f)
        assertEquals(8.0f, CameraCapabilities.clampZoom(50f, 1f, 8f), 1e-6f)
        assertEquals(3.0f, CameraCapabilities.clampZoom(3f, 1f, 8f), 1e-6f)
    }

    @Test
    fun `ultrawide min zoom below one is preserved`() {
        // Ultrawide cameras report minZoomRatio < 1.0; 0.5x must survive clamping.
        assertEquals(0.5f, CameraCapabilities.clampZoom(0.5f, 0.5f, 10f), 1e-6f)
    }

    @Test
    fun `inverted device range is normalised`() {
        // Some OEMs report max < min; the clamp must not produce a value above
        // both bounds or throw.
        val clamped = CameraCapabilities.clampZoom(5f, 8f, 1f)
        assertTrue(clamped in 1f..8f)
    }

    @Test
    fun `degenerate zero range falls back to 1x`() {
        assertEquals(1.0f, CameraCapabilities.clampZoom(4f, 0f, 0f), 1e-6f)
    }

    @Test
    fun `quick chips exclude unreachable ratios`() {
        // A device capped at 2x must not offer a 5x chip.
        assertEquals(listOf(1f, 2f), CameraCapabilities.quickZoomChips(1f, 2f))
        assertEquals(listOf(0.5f, 1f, 2f, 5f), CameraCapabilities.quickZoomChips(0.5f, 8f))
    }

    @Test
    fun `quick chips never empty`() {
        assertEquals(listOf(1f), CameraCapabilities.quickZoomChips(3f, 4f))
    }
}
