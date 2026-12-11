package com.burstpick.camera.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.FocusMeteringAction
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /**
     * The arguments [bind] was called with, retained so a zoom step can rebind to a
     * different physical lens without the caller having to re-supply them.
     */
    private var bindArgs: BindArgs? = null

    private data class BindArgs(
        val lifecycleOwner: LifecycleOwner,
        val previewView: PreviewView,
        val lensFacing: CameraCapabilitiesState.LensFacing,
        val ratio: CameraCapabilities.Ratio,
        val resolution: CameraCapabilities.Resolution,
    )

    /** Lens currently bound; null until the first bind resolves it. */
    private var boundLens: ZoomLadder.LensCategory? = null

    /** Current flash preference, read whenever a capture use case is built. */
    private var flashState: FlashState = FlashState()

    /** Serialises rebinds so a fast pinch cannot interleave two bindToLifecycle calls. */
    private val rebindMutex = kotlinx.coroutines.sync.Mutex()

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
        val preview = buildPreview(previewView)
        val capture = buildCapture(ratio, resolution)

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
        // Retained so a later zoom step can rebind without the caller re-supplying
        // the lifecycle owner and surface.
        bindArgs = BindArgs(lifecycleOwner, previewView, lensFacing, ratio, resolution)
        previewViewRef = previewView
        boundLens = null
        return resolveCapabilities(result, lensFacing)
    }

    /** Preview use case bound to the given surface. */
    private fun buildPreview(previewView: PreviewView): androidx.camera.core.Preview =
        androidx.camera.core.Preview.Builder()
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

    /**
     * Capture use case for the requested ratio/resolution.
     *
     * Shared with the rebind path so switching lens cannot silently change the
     * capture resolution the user selected.
     */
    private fun buildCapture(
        ratio: CameraCapabilities.Ratio,
        resolution: CameraCapabilities.Resolution,
    ): ImageCapture {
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

        return ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(resolutionSelector)
            .setFlashMode(flashModeFor(flashState))
            .build()
    }

    /**
     * Applies the flash state to the capture use case.
     *
     * `FLASH_MODE_TORCH` is deliberately never set here: torch is driven through
     * `CameraControl.enableTorch` so it can stay on between captures, while
     * `ImageCapture`'s flash mode governs a single shot. Passing TORCH to a capture
     * use case is rejected by some devices.
     */
    private fun flashModeFor(state: FlashState): Int = when (state.captureMode()) {
        FlashState.FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
        FlashState.FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashState.FlashMode.ON, FlashState.FlashMode.TORCH -> ImageCapture.FLASH_MODE_ON
    }

    /**
     * Updates flash and torch on the live binding.
     *
     * Torch is the only one that needs the camera control; the capture flash mode
     * is read when the next ImageCapture is built, which the rebind path does.
     */
    fun applyFlash(state: FlashState) {
        flashState = state
        runCatching { camera?.cameraControl?.enableTorch(state.torchOn) }
        imageCapture?.flashMode = flashModeFor(state)
    }

    /** Whether the bound camera actually has a flash unit. */
    private var flashAvailable: Boolean = false

    /** Exposed for the UI: a dead flash control must render as unavailable. */
    val isFlashAvailable: Boolean get() = flashAvailable

    /** The device's exposure compensation range in stops. */
    fun exposureRangeStops(): ClosedFloatingPointRange<Float> {
        val state = camera?.cameraInfo?.exposureState ?: return 0f..0f
        val per = state.exposureCompensationStep.toFloat()
        // A zero step means compensation is not actually adjustable; reporting a
        // range here would let the UI offer a slider that does nothing.
        if (per <= 0f) return 0f..0f
        val range = state.exposureCompensationRange
        return (range.lower * per)..(range.upper * per)
    }

    /**
     * Applies an exposure offset in EV stops.
     *
     * The index is computed against the device's own range rather than a fixed
     * one: a device that only offers ±1 EV must clamp to ±1, not silently ignore
     * the extra stops.
     */
    fun applyExposureStops(stops: Float) {
        val control = camera?.cameraControl ?: return
        val range = exposureRangeStops()
        val index = ExposureControl.indexFor(stops, range)
        runCatching { control.setExposureCompensationIndex(index) }
    }

    /**
     * Focuses and meters at a point on the preview.
     *
     * @param xFraction horizontal position, 0..1 across the preview
     * @param yFraction vertical position, 0..1 down the preview
     * @return true when the request was accepted by the camera
     *
     * The point is expressed as a fraction rather than pixels so the caller does
     * not need to know the preview size or its letterboxing.
     */
    fun focusAt(xFraction: Float, yFraction: Float): Boolean {
        val control = camera?.cameraControl ?: return false
        val view = previewViewRef ?: return false
        val factory = view.meteringPointFactory
        // The factory works in the preview View's pixel space, so the fractions are
        // scaled by the View's own dimensions rather than the factory's.
        val width = view.width.toFloat().coerceAtLeast(1f)
        val height = view.height.toFloat().coerceAtLeast(1f)
        val point = factory.createPoint(
            xFraction.coerceIn(0f, 1f) * width,
            yFraction.coerceIn(0f, 1f) * height,
        )
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
            // Give up rather than leaving the camera hunting forever on a blank wall.
            .setAutoCancelDuration(FOCUS_AUTO_CANCEL_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        // startFocusAndMetering returns a ListenableFuture; submission itself is
        // synchronous and only throws when the camera cannot accept a request, so
        // the return value reports "the request was made", not "focus succeeded".
        return runCatching { control.startFocusAndMetering(action) }.isSuccess
    }

    /** Preview surface, retained so tap-to-focus can build a metering point. */
    private var previewViewRef: PreviewView? = null

    /** Seconds before a focus lock releases on its own. */
    private val FOCUS_AUTO_CANCEL_SECONDS = 5L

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

    /**
     * Applies a relative zoom change and, when the new ratio crosses into a
     * different lens's range, rebinds to that sensor.
     *
     * Both halves matter: the ratio makes the change feel continuous, and the
     * rebind is what stops 5x from being a cropped wide image.
     *
     * Suspending because a rebind is a real camera operation; callers run it from
     * a coroutine rather than blocking the gesture.
     *
     * @return the ratio actually in effect after clamping
     */
    suspend fun applyZoomDelta(factor: Float, ladder: List<ZoomLadder.Rung>): Float {
        val next = ZoomLadder.applyDelta(_zoom.value, factor, _minZoom, _maxZoom)
        _zoom.value = next

        val targetLens = ZoomLadder.rungFor(ladder, next)?.lens
        if (targetLens != null && targetLens != boundLens) {
            rebindToLens(targetLens)
        }
        camera?.cameraControl?.setZoomRatio(next)
        return next
    }

    /**
     * Rebinds the use cases to a different physical lens.
     *
     * Failure is tolerated: if the device cannot serve the category, the previous
     * sensor stays bound and zoom simply continues digitally. Blanking the preview
     * to report the failure would be worse than the cropped image it avoided.
     */
    private suspend fun rebindToLens(lens: ZoomLadder.LensCategory) {
        val args = bindArgs ?: return
        val bound = provider ?: return
        rebindMutex.withLock {
            if (boundLens == lens) return@withLock
            val selector = CameraSelectorFactory.forPhysicalCamera(
                args.lensFacing,
                lensIds[lens],
            )
            val ok = runCatching {
                bound.unbindAll()
                bound.bindToLifecycle(
                    args.lifecycleOwner,
                    selector,
                    buildPreview(args.previewView),
                    buildCapture(args.ratio, args.resolution),
                )
            }.isSuccess
            if (ok) {
                boundLens = lens
            } else {
                // Restore the lens that was working so the preview is not left dead.
                runCatching {
                    bound.bindToLifecycle(
                        args.lifecycleOwner,
                        CameraSelectorFactory.forPhysicalCamera(
                            args.lensFacing,
                            boundLens?.let { lensIds[it] },
                        ),
                        buildPreview(args.previewView),
                        buildCapture(args.ratio, args.resolution),
                    )
                }
            }
        }
    }

    /** Current zoom ratio, kept here so gestures compose without a round-trip. */
    private val _zoom = androidx.compose.runtime.mutableStateOf(1f)

    val zoom: Float get() = _zoom.value

    private var _minZoom = 1f
    private var _maxZoom = 1f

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
        // Cached so gesture handling does not read CameraX state on the UI thread
        // once per pinch event.
        _minZoom = minOf(min, max)
        _maxZoom = maxOf(min, max)
        _zoom.value = _zoom.value.coerceIn(_minZoom, _maxZoom)
        // A camera with no flash unit must not offer one: cycling a dead icon
        // implies the flash fired.
        flashAvailable = bound.cameraInfo.hasFlashUnit()
        flashState = flashState.copy(available = flashAvailable)
        val lenses = resolveAvailableLenses(bound, lensFacing)
        lensIds = lenses.associate { (id, category) -> category to id }
        return CameraCapabilitiesState(
            supportedRatios = CameraCapabilities.Ratio.entries.toList(),
            zoomRange = minOf(min, max)..maxOf(min, max),
            lensFacing = lensFacing,
            // HDR via CameraX Extensions is a device-pass item; false here means
            // the UI honestly shows "HDR not supported" rather than lying.
            hdrSupported = false,
            availableLenses = lenses.map { it.second },
        )
    }

    /** Physical camera id per lens, resolved alongside the capabilities. */
    private var lensIds: Map<ZoomLadder.LensCategory, String> = emptyMap()

    /**
     * Lenses the device can actually bind, widest first, with their physical ids.
     *
     * CameraX exposes no "list your lenses", and `setLensCategory` is library-only,
     * so the physical cameras are read from Camera2 interop: their ids from
     * `CameraCharacteristics`, and their focal lengths to tell wide from tele.
     * Returns empty when the device reports a single physical camera, which is the
     * signal to keep zoom digital.
     *
     * Camera2 interop is annotated experimental. Opting in here — rather than
     * project-wide — keeps the acknowledgement scoped to the one function that
     * reads camera2 characteristics, so future interop usage still has to be
     * considered on its own.
     */
    @androidx.annotation.OptIn(
        androidx.camera.camera2.interop.ExperimentalCamera2Interop::class,
    )
    private fun resolveAvailableLenses(
        bound: androidx.camera.core.Camera,
        lensFacing: CameraCapabilitiesState.LensFacing,
    ): List<Pair<String, ZoomLadder.LensCategory>> {
        return runCatching {
            val cameraId = androidx.camera.camera2.interop.Camera2CameraInfo
                .from(bound.cameraInfo)
                .cameraId
            val manager = context.getSystemService(android.content.Context.CAMERA_SERVICE)
                as android.hardware.camera2.CameraManager

            val physicalIds = manager.getCameraCharacteristics(cameraId)
                .physicalCameraIds
                .toList()

            // One physical camera means the logical camera is not composed of
            // lenses: keep zoom digital and do not offer lens steps.
            if (physicalIds.size <= 1) return emptyList()

            val focalLengths = physicalIds.map { id ->
                runCatching {
                    manager.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics
                            .LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        ?.firstOrNull() ?: 0f
                }.getOrDefault(0f)
            }
            LensResolution.orderedLenses(physicalIds, focalLengths)
        }.getOrDefault(emptyList())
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

    /**
     * Selector for a specific physical camera, so zoom can change sensor instead of
     * cropping one.
     *
     * Uses `setPhysicalCameraId`, which is public API. The tempting
     * `setLensCategory` exists in camera-core 1.7.0 but is
     * `@RestrictTo(LIBRARY_GROUP)` — lint rejects it from an app module, which is
     * how this was caught.
     *
     * A physical id the device does not recognise throws inside
     * `bindToLifecycle`, which the caller handles by restoring the previous lens.
     */
    fun forPhysicalCamera(
        lens: CameraCapabilitiesState.LensFacing,
        physicalCameraId: String?,
    ): androidx.camera.core.CameraSelector {
        val builder = androidx.camera.core.CameraSelector.Builder()
            .requireLensFacing(
                when (lens) {
                    CameraCapabilitiesState.LensFacing.BACK ->
                        androidx.camera.core.CameraSelector.LENS_FACING_BACK
                    CameraCapabilitiesState.LensFacing.FRONT ->
                        androidx.camera.core.CameraSelector.LENS_FACING_FRONT
                },
            )
        if (physicalCameraId != null) {
            builder.setPhysicalCameraId(physicalCameraId)
        }
        return builder.build()
    }
}
