package com.burstpick.camera.ui.camera

import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState

/**
 * Immutable camera-screen UI state. Pure (no CameraX/Android types) so the
 * view-model transitions are unit-testable, and so Compose can diff cheaply.
 */
data class CameraUiState(
    val capabilities: CameraCapabilitiesState = CameraCapabilitiesState.Unsupported,
    val zoom: Float = 1f,
    val ratio: CameraCapabilities.Ratio = CameraCapabilities.Ratio.RATIO_4_3,
    val resolution: CameraCapabilities.Resolution = CameraCapabilities.Resolution.MEDIUM,
    /** User's HDR preference; only honoured when the device supports it. */
    val hdrRequested: Boolean = false,
    val isCapturing: Boolean = false,
) {
    /** HDR is effectively on only when both requested and supported. */
    val hdrActive: Boolean get() = hdrRequested && capabilities.hdrSupported

    /** Chips the UI should render for this device's zoom range. */
    val zoomChips: List<Float> get() = capabilities.quickZoomChips

    /** Selected capture size, or null when the device cannot honour the ratio. */
    fun captureSize(availableSizes: List<CameraCapabilities.Size>): CameraCapabilities.Size? =
        CameraCapabilities.selectSize(availableSizes, ratio, resolution)
}

/**
 * Transitions for [CameraUiState]. Extracted from the composable so the
 * clamping/switching rules have unit tests rather than only being exercised by
 * tapping a device.
 */
object CameraUiReducer {

    fun withCapabilities(state: CameraUiState, capabilities: CameraCapabilitiesState): CameraUiState {
        // Keep zoom sane when switching to a lens with a different range, and
        // drop HDR if the new lens cannot do it.
        val ratio = if (state.ratio in capabilities.supportedRatios) {
            state.ratio
        } else {
            capabilities.supportedRatios.firstOrNull() ?: CameraCapabilities.Ratio.RATIO_4_3
        }
        return state.copy(
            capabilities = capabilities,
            zoom = capabilities.clampZoom(state.zoom),
            ratio = ratio,
            hdrRequested = state.hdrRequested && capabilities.hdrSupported,
        )
    }

    fun withZoom(state: CameraUiState, requested: Float): CameraUiState =
        state.copy(zoom = state.capabilities.clampZoom(requested))

    fun withRatio(state: CameraUiState, ratio: CameraCapabilities.Ratio): CameraUiState =
        if (ratio in state.capabilities.supportedRatios) state.copy(ratio = ratio) else state

    fun withResolution(state: CameraUiState, resolution: CameraCapabilities.Resolution): CameraUiState =
        state.copy(resolution = resolution)

    /**
     * Toggling HDR on an unsupported device is a no-op: the request must not be
     * recorded, otherwise the state would claim HDR is active right after the
     * UI showed it disabled.
     */
    fun withHdrToggled(state: CameraUiState): CameraUiState =
        if (!state.capabilities.hdrSupported) {
            state
        } else {
            state.copy(hdrRequested = !state.hdrRequested)
        }
}
