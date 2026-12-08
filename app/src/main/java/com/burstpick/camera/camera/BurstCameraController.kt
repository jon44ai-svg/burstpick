package com.burstpick.camera.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.burstpick.camera.analysis.Grayscale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * CameraX capture adapter for the burst loop (plan.md M3).
 *
 * Owns the preview *and* the capture use case on a single binding, because a
 * burst must not re-bind between frames — re-binding per frame would drop the
 * preview and add hundreds of ms of latency inside a 3–5 fps window.
 *
 * Every Android-specific concern lives here; the frame loop itself is driven by
 * [BurstSession], which is pure Kotlin.
 */
class BurstCameraController(private val context: Context) {

    private val _capabilities = MutableStateFlow(CameraCapabilitiesState.Unsupported)
    val capabilities: StateFlow<CameraCapabilitiesState> = _capabilities.asStateFlow()

    private var provider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var camera: androidx.camera.core.Camera? = null

    /** CameraX needs a background executor for capture callbacks. */
    private val captureExecutor = Executors.newSingleThreadExecutor()

    /**
     * Resolves the provider, binds preview + capture to [previewView], and
     * reports the resulting capabilities through the flow.
     *
     * Fails soft: a device with no usable camera reports
     * [CameraCapabilitiesState.Unsupported] so the shutter disables instead of
     * the app crashing on launch.
     */
    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: CameraCapabilitiesState.LensFacing,
        ratio: CameraCapabilities.Ratio,
        resolution: CameraCapabilities.Resolution,
    ): CameraCapabilitiesState = suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                val bound = runCatching { future.get() }.getOrNull()
                val result = if (bound == null) {
                    CameraCapabilitiesState.Unsupported
                } else {
                    provider = bound
                    bindUseCases(bound, lifecycleOwner, previewView, lensFacing, ratio, resolution)
                }
                _capabilities.value = result
                if (cont.isActive) cont.resume(result)
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun bindUseCases(
        bound: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: CameraCapabilitiesState.LensFacing,
        ratio: CameraCapabilities.Ratio,
        resolution: CameraCapabilities.Resolution,
    ): CameraCapabilitiesState {
        val selector = CameraSelectorFactory.forLens(lensFacing)
        val preview = androidx.camera.core.Preview.Builder()
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        // Target the requested ratio/resolution explicitly: letting CameraX pick
        // means a 1:1 request can silently capture 4:3 on some devices.
        val resolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                androidx.camera.core.resolutionselector.AspectRatioStrategy(
                    androidx.camera.core.AspectRatio.RATIO_4_3,
                    androidx.camera.core.resolutionselector.AspectRatioStrategy.FALLBACK_RULE_AUTO,
                ),
            )
            .setResolutionStrategy(
                ResolutionStrategy(
                    targetSizeFor(ratio, resolution),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                ),
            )
            .build()

        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(resolutionSelector)
            .build()

        val result = runCatching {
            bound.unbindAll()
            bound.bindToLifecycle(lifecycleOwner, selector, preview, capture)
        }.getOrNull()

        if (result == null) {
            imageCapture = null
            camera = null
            // Requested lens missing (front-only tablet, emulator without camera):
            // report unsupported so capture is disabled rather than crashing.
            return CameraCapabilitiesState.Unsupported
        }

        camera = result
        imageCapture = capture
        return resolveCapabilities(result, lensFacing)
    }

    /** Best-effort target size from the requested preset. */
    private fun targetSizeFor(
        ratio: CameraCapabilities.Ratio,
        resolution: CameraCapabilities.Resolution,
    ): android.util.Size {
        val longEdge = when (resolution) {
            CameraCapabilities.Resolution.LOW -> 1280
            CameraCapabilities.Resolution.MEDIUM -> 1920
            CameraCapabilities.Resolution.MAX -> 4096
        }
        val shortEdge = (longEdge * ratio.height) / ratio.width
        return android.util.Size(longEdge, shortEdge)
    }

    /**
     * Captures one frame and writes it to [target], returning its downsampled
     * grayscale form for scoring.
     *
     * The bitmap conversion happens here because `ImageProxy` must be closed
     * before the next capture, so the pixels have to be copied out synchronously.
     *
     * @return grayscale pixels plus dimensions, or null when the capture failed
     *   (in which case the burst must treat it as a failure, not a dropped frame).
     */
    suspend fun captureFrame(target: File): CapturedFrame? = suspendCancellableCoroutine { cont ->
        val capture = imageCapture
        if (capture == null) {
            if (cont.isActive) cont.resume(null)
            return@suspendCancellableCoroutine
        }

        val options = ImageCapture.OutputFileOptions.Builder(target).build()
        capture.takePicture(
            options,
            captureExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // Reading the bitmap back is the only way to get pixels from a
                    // file-backed capture; done off the main thread.
                    val decoded = runCatching {
                        android.graphics.BitmapFactory.decodeFile(target.absolutePath)
                    }.getOrNull()
                    val frame = decoded?.let { bitmap ->
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                        val step = Grayscale.stepFor(pixels.size, MAX_ANALYSIS_PIXELS)
                        val (gray, w, h) = Grayscale.downsample(pixels, bitmap.width, bitmap.height, step)
                        bitmap.recycle()
                        CapturedFrame(gray = gray, width = w, height = h, path = target.absolutePath)
                    }
                    if (cont.isActive) cont.resume(frame)
                }

                override fun onError(exception: ImageCaptureException) {
                    // Remove the partial file so a failed frame cannot be counted.
                    target.delete()
                    if (cont.isActive) cont.resume(null)
                }
            },
        )
    }

    /** Zoom, clamped by the same pure logic the UI uses. */
    fun setZoom(requested: Float) {
        val caps = _capabilities.value
        val clamped = caps.clampZoom(requested)
        camera?.cameraControl?.setZoomRatio(clamped)
    }

    fun unbind() {
        provider?.unbindAll()
        imageCapture = null
        camera = null
        captureExecutor.shutdown()
    }

    private fun resolveCapabilities(
        bound: androidx.camera.core.Camera,
        lensFacing: CameraCapabilitiesState.LensFacing,
    ): CameraCapabilitiesState {
        val zoomState = bound.cameraInfo.zoomState.value
        val min = zoomState?.minZoomRatio ?: 1f
        val max = zoomState?.maxZoomRatio ?: 1f
        return CameraCapabilitiesState(
            supportedRatios = CameraCapabilities.Ratio.entries.toList(),
            zoomRange = minOf(min, max)..maxOf(min, max),
            lensFacing = lensFacing,
            // HDR via CameraX Extensions is a device-pass item; false here means
            // the UI honestly shows "HDR not supported" rather than lying.
            hdrSupported = false,
        )
    }

    /** Pixels plus dimensions for scoring. */
    data class CapturedFrame(
        val gray: IntArray,
        val width: Int,
        val height: Int,
        val path: String,
    ) {
        // IntArray has identity equals; data-class equality is required by tests.
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is CapturedFrame) return false
            return width == other.width &&
                height == other.height &&
                path == other.path &&
                gray.contentEquals(other.gray)
        }

        override fun hashCode(): Int {
            var result = gray.contentHashCode()
            result = 31 * result + width
            result = 31 * result + height
            result = 31 * result + path.hashCode()
            return result
        }
    }

    private companion object {
        /**
         * Analysis budget per frame. Scoring 15 full-resolution frames would stall
         * a burst; 250k pixels keeps the statistics while fitting the frame loop.
         */
        const val MAX_ANALYSIS_PIXELS = 250_000
    }
}

/** Selector construction, kept out so it is trivially readable. */
internal object CameraSelectorFactory {
    fun forLens(lens: CameraCapabilitiesState.LensFacing): androidx.camera.core.CameraSelector =
        androidx.camera.core.CameraSelector.Builder()
            .requireLensFacing(
                when (lens) {
                    CameraCapabilitiesState.LensFacing.BACK ->
                        androidx.camera.core.CameraSelector.LENS_FACING_BACK
                    CameraCapabilitiesState.LensFacing.FRONT ->
                        androidx.camera.core.CameraSelector.LENS_FACING_FRONT
                },
            )
            .build()
}
