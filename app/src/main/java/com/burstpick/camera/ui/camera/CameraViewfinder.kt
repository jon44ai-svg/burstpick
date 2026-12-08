package com.burstpick.camera.ui.camera

import android.content.Context
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import com.burstpick.camera.camera.BurstCameraController
import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState
import kotlinx.coroutines.launch

/**
 * Live CameraX preview bound to the Compose lifecycle.
 *
 * This is the piece that turns the M1 placeholder into a real viewfinder: it
 * creates a [PreviewView], binds preview + capture through
 * [BurstCameraController], and unbinds on dispose so the camera is released when
 * the tab is left (holding it would drain battery and lock the sensor).
 */
@Composable
fun CameraViewfinder(
    modifier: Modifier = Modifier,
    lensFacing: CameraCapabilitiesState.LensFacing = CameraCapabilitiesState.LensFacing.BACK,
    ratio: CameraCapabilities.Ratio = CameraCapabilities.Ratio.RATIO_4_3,
    resolution: CameraCapabilities.Resolution = CameraCapabilities.Resolution.MEDIUM,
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
        modifier = modifier,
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
