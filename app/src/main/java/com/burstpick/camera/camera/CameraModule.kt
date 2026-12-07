package com.burstpick.camera.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Owns the CameraX [ProcessCameraProvider] and translates it into
 * [CameraCapabilitiesState] + zoom state.
 *
 * CameraX requires binding on the main executor, so every provider/metering
 * call below is dispatched there; the UI only ever reads the [capabilities] and
 * [zoom] flows.
 */
class CameraModule(
    private val context: Context,
) {
    private val _capabilities = MutableStateFlow(CameraCapabilitiesState.Unsupported)
    val capabilities: StateFlow<CameraCapabilitiesState> = _capabilities.asStateFlow()

    private val _zoom = MutableStateFlow(1f)
    val zoom: StateFlow<Float> = _zoom.asStateFlow()

    private var provider: ProcessCameraProvider? = null
    private var camera: androidx.camera.core.Camera? = null

    /**
     * Binds a preview to [previewView].
     *
     * [onReady] receives the resolved capabilities once binding completes, or
     * [CameraCapabilitiesState.Unsupported] when the device has no usable camera
     * for [lensFacing] — plan.md requires a graceful path for no-camera devices
     * instead of a crash.
     */
    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: CameraCapabilitiesState.LensFacing,
        onReady: (CameraCapabilitiesState) -> Unit,
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        // The lambda is a Java SAM conversion, where Kotlin forbids `return`;
        // each failure path is therefore an explicit else-branch.
        future.addListener(
            {
                val cameraProvider = runCatching { future.get() }.getOrNull()
                if (cameraProvider == null) {
                    onReady(CameraCapabilitiesState.Unsupported)
                } else {
                    provider = cameraProvider
                    bindToLens(cameraProvider, lifecycleOwner, previewView, lensFacing, onReady)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun bindToLens(
        cameraProvider: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: CameraCapabilitiesState.LensFacing,
        onReady: (CameraCapabilitiesState) -> Unit,
    ) {
        val selector = CameraSelector.Builder()
            .requireLensFacing(
                when (lensFacing) {
                    CameraCapabilitiesState.LensFacing.BACK -> CameraSelector.LENS_FACING_BACK
                    CameraCapabilitiesState.LensFacing.FRONT -> CameraSelector.LENS_FACING_FRONT
                },
            )
            .build()

        val preview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        val bound = runCatching {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
        }.getOrNull()

        if (bound == null) {
            // Requested lens is absent (e.g. front-only tablet). Report
            // unsupported so the UI disables capture rather than crashing.
            camera = null
            _capabilities.value = CameraCapabilitiesState.Unsupported
            onReady(CameraCapabilitiesState.Unsupported)
        } else {
            camera = bound
            val caps = resolveCapabilities(bound, lensFacing)
            _capabilities.value = caps
            _zoom.value = caps.minZoom
            onReady(caps)
        }
    }

    /** Applies a zoom ratio to the bound camera; CameraX clamps internally too. */
    fun setZoom(ratio: Float) {
        camera?.cameraControl?.setZoomRatio(ratio)
        _zoom.value = ratio
    }

    fun unbind() {
        provider?.unbindAll()
        camera = null
    }

    /**
     * Reads the device's zoom range. CameraX exposes bounds through the camera's
     * ZoomState; a device that reports an inverted or unusable range is
     * normalised to 1x..1x so the UI disables the slider instead of offering a
     * nonsensical span.
     */
    private fun resolveCapabilities(
        bound: androidx.camera.core.Camera,
        lensFacing: CameraCapabilitiesState.LensFacing,
    ): CameraCapabilitiesState {
        val zoomState: ZoomState? = bound.cameraInfo.zoomState.value
        val min = zoomState?.minZoomRatio ?: 1f
        val max = zoomState?.maxZoomRatio ?: 1f
        val low = minOf(min, max).takeIf { it > 0f } ?: 1f
        val high = maxOf(min, max).takeIf { it > 0f } ?: low
        return CameraCapabilitiesState(
            supportedRatios = CameraCapabilities.Ratio.entries.toList(),
            zoomRange = low..high,
            lensFacing = lensFacing,
            hdrSupported = isHdrSupported(),
        )
    }

    /**
     * HDR availability. plan.md specifies CameraX Extensions
     * `ExtensionMode.HDR` gated on `ExtensionsManager.isExtensionAvailable`.
     * That probe needs a bound selector plus a real device to be meaningful, so
     * this stays conservative (false) until it is wired during the M1 device
     * pass — the UI correctly shows "HDR not supported" rather than pretending.
     */
    private fun isHdrSupported(): Boolean = false
}
