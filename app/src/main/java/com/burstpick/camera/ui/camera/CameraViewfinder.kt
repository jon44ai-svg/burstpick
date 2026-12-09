package com.burstpick.camera.ui.camera

import android.content.Context
import androidx.camera.view.PreviewView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import com.burstpick.camera.camera.BurstCameraController
import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState
import com.burstpick.camera.camera.ZoomLadder
import kotlinx.coroutines.launch

/**
 * Live CameraX preview bound to the Compose lifecycle.
 *
 * Creates a [PreviewView], binds preview + capture through
 * [BurstCameraController], and unbinds on dispose so the camera is released when
 * the tab is left (holding it would drain battery and lock the sensor).
 *
 * Pinch-to-zoom is handled here with `detectTransformGestures` rather than by
 * migrating to `CameraXViewfinder`: that composable would require
 * `camera-compose`, which is built against Compose 1.11.2 while this project's
 * BOM pins 1.13.x. The gesture is four lines either way, and the rebind logic
 * stays in the controller where it is testable.
 */
@Composable
fun CameraViewfinder(
    modifier: Modifier = Modifier,
    lensFacing: CameraCapabilitiesState.LensFacing = CameraCapabilitiesState.LensFacing.BACK,
    ratio: CameraCapabilities.Ratio = CameraCapabilities.Ratio.RATIO_4_3,
    resolution: CameraCapabilities.Resolution = CameraCapabilities.Resolution.MEDIUM,
    ladder: List<ZoomLadder.Rung> = emptyList(),
    onZoomChanged: (Float) -> Unit = { },
    onTapToFocus: (Float, Float) -> Boolean = { _, _ -> false },
    onControllerReady: (BurstCameraController?) -> Unit,
    onCapabilities: (CameraCapabilitiesState) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Keyed on the lens: switching front/back must rebind, since a CameraSelector
    // cannot change on a live binding.
    val controller = remember(lensFacing) { BurstCameraController(context) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    AndroidView(
        // Pinch is detected on the Compose side; `zoomChange` is a multiplicative
        // factor, which is what keeps consecutive pinches continuous instead of
        // snapping back to a base value.
        modifier = modifier
            .pointerInput(controller) {
                detectTapGestures { offset ->
                    // Fractions, not pixels: the controller converts using the
                    // preview's own metering factory, so letterboxing and rotation
                    // are accounted for in one place.
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    onTapToFocus(offset.x / w, offset.y / h)
                }
            }
            .pointerInput(controller) {
                detectTransformGestures { _, _, zoomChange, _ ->
                    if (zoomChange != 1f) {
                        scope.launch {
                            runCatching { controller.applyZoomDelta(zoomChange, ladder) }
                                .onSuccess(onZoomChanged)
                        }
                    }
                }
            },
        factory = { ctx ->
            PreviewView(ctx).also { view ->
                view.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                view.scaleType = PreviewView.ScaleType.FILL_CENTER
                previewView = view
            }
        },
    )

    androidx.compose.runtime.LaunchedEffect(previewView, lensFacing) {
        val view = previewView ?: return@LaunchedEffect
        val caps = controller.bind(lifecycleOwner, view, lensFacing, ratio, resolution)
        onCapabilities(caps)
        onControllerReady(controller)
    }

    DisposableEffect(controller) {
        onDispose {
            // Release the sensor; otherwise the camera stays hot in the background.
            onControllerReady(null)
            scope.launch { runCatching { controller.unbind() } }
        }
    }
}
