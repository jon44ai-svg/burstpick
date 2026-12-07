package com.burstpick.camera.ui.camera

import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraUiReducerTest {

    private val hdrOff = CameraCapabilitiesState(
        supportedRatios = listOf(CameraCapabilities.Ratio.RATIO_4_3, CameraCapabilities.Ratio.RATIO_16_9),
        zoomRange = 1f..8f,
        lensFacing = CameraCapabilitiesState.LensFacing.BACK,
        hdrSupported = false,
    )

    private val hdrOn = hdrOff.copy(hdrSupported = true)

    private val ultrawide = CameraCapabilitiesState(
        supportedRatios = CameraCapabilities.Ratio.entries.toList(),
        zoomRange = 0.5f..10f,
        lensFacing = CameraCapabilitiesState.LensFacing.BACK,
        hdrSupported = true,
    )

    @Test
    fun `zoom is clamped on set`() {
        val s = CameraUiReducer.withZoom(CameraUiState(capabilities = hdrOff), 99f)
        assertEquals(8f, s.zoom, 1e-6f)
    }

    @Test
    fun `hdr request ignored when unsupported`() {
        val start = CameraUiState(capabilities = hdrOff)
        val toggled = CameraUiReducer.withHdrToggled(start)
        assertFalse(toggled.hdrRequested)
        assertFalse(toggled.hdrActive)
    }

    @Test
    fun `hdr toggles when supported`() {
        val start = CameraUiState(capabilities = hdrOn)
        val toggled = CameraUiReducer.withHdrToggled(start)
        assertTrue(toggled.hdrRequested)
        assertTrue(toggled.hdrActive)
    }

    @Test
    fun `switching to a lens without hdr clears the request`() {
        val on = CameraUiReducer.withHdrToggled(CameraUiState(capabilities = hdrOn))
        assertTrue(on.hdrRequested)
        val switched = CameraUiReducer.withCapabilities(on, hdrOff)
        assertFalse(switched.hdrRequested)
        assertFalse(switched.hdrActive)
    }

    @Test
    fun `switching lens clamps zoom to the new range`() {
        val zoomed = CameraUiReducer.withZoom(CameraUiState(capabilities = ultrawide), 10f)
        assertEquals(10f, zoomed.zoom, 1e-6f)
        val switched = CameraUiReducer.withCapabilities(zoomed, hdrOff) // 1x..8x
        assertEquals(8f, switched.zoom, 1e-6f)
    }

    @Test
    fun `switching lens falls back to a supported ratio`() {
        val sq = CameraUiReducer.withRatio(CameraUiState(capabilities = ultrawide), CameraCapabilities.Ratio.RATIO_1_1)
        assertEquals(CameraCapabilities.Ratio.RATIO_1_1, sq.ratio)
        val switched = CameraUiReducer.withCapabilities(sq, hdrOff)
        assertEquals(CameraCapabilities.Ratio.RATIO_4_3, switched.ratio)
    }

    @Test
    fun `selecting an unsupported ratio is a no-op`() {
        val start = CameraUiState(capabilities = hdrOff)
        val after = CameraUiReducer.withRatio(start, CameraCapabilities.Ratio.RATIO_1_1)
        assertEquals(start.ratio, after.ratio)
    }

    @Test
    fun `ultrawide min zoom below one survives`() {
        val s = CameraUiReducer.withZoom(CameraUiState(capabilities = ultrawide), 0.5f)
        assertEquals(0.5f, s.zoom, 1e-6f)
    }

    @Test
    fun `capture size follows ratio and resolution`() {
        val sizes = listOf(CameraCapabilities.Size(640, 480), CameraCapabilities.Size(4000, 3000))
        val s = CameraUiState(
            capabilities = hdrOff,
            ratio = CameraCapabilities.Ratio.RATIO_4_3,
            resolution = CameraCapabilities.Resolution.MAX,
        )
        assertEquals(CameraCapabilities.Size(4000, 3000), s.captureSize(sizes))
    }
}
