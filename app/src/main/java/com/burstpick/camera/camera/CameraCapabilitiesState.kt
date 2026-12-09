package com.burstpick.camera.camera

/**
 * What a camera can do, resolved once after binding so the UI never queries
 * CameraX on the main thread during composition.
 *
 * [hdrSupported] mirrors the plan.md requirement that the HDR control be
 * *visibly disabled* on unsupported devices rather than silently unresponsive.
 */
data class CameraCapabilitiesState(
    val supportedRatios: List<CameraCapabilities.Ratio>,
    val zoomRange: ClosedFloatingPointRange<Float>,
    val lensFacing: LensFacing,
    val hdrSupported: Boolean,
    /**
     * Lenses this camera actually exposes, widest first. Empty means the device
     * reported nothing usable, in which case zoom stays digital on one sensor.
     */
    val availableLenses: List<ZoomLadder.LensCategory> = emptyList(),
) {
    enum class LensFacing { BACK, FRONT }

    val quickZoomChips: List<Float> = CameraCapabilities.quickZoomChips(zoomRange.start, zoomRange.endInclusive)
    val minZoom: Float get() = zoomRange.start
    val maxZoom: Float get() = zoomRange.endInclusive

    /** Clamps a pinch/slider value into this device's range. */
    fun clampZoom(requested: Float): Float = CameraCapabilities.clampZoom(requested, minZoom, maxZoom)

    companion object {
        /**
         * Conservative fallback for devices that report no usable capability
         * data, so the UI renders a disabled state instead of crashing.
         */
        val Unsupported = CameraCapabilitiesState(
            supportedRatios = CameraCapabilities.Ratio.entries.toList(),
            zoomRange = 1f..1f,
            lensFacing = LensFacing.BACK,
            hdrSupported = false,
        )
    }
}
