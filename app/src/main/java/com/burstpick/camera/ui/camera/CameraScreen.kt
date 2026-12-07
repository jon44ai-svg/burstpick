package com.burstpick.camera.ui.camera

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.burstpick.camera.camera.CameraCapabilitiesState
import com.burstpick.camera.camera.CameraModule

/**
 * M1 camera screen: preview placeholder plus the full control surface.
 *
 * State lives in the composable for now. Hoisting it into a ViewModel is
 * required once the burst engine (M3) must observe it; doing that before there
 * is a second consumer would be premature.
 */
@Composable
fun CameraScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(CameraUiState()) }

    // CameraModule is constructed but not yet bound to a live PreviewView: doing
    // so needs a device to verify against, and this host cannot run an emulator.
    remember(context) { CameraModule(context) }

    Column(modifier = modifier.fillMaxSize()) {
        CameraPreviewPlaceholder(modifier = Modifier.weight(1f).fillMaxWidth())
        CameraControls(
            state = state,
            onZoom = { state = CameraUiReducer.withZoom(state, it) },
            onRatio = { state = CameraUiReducer.withRatio(state, it) },
            onResolution = { state = CameraUiReducer.withResolution(state, it) },
            onSwitchLens = {
                val next = when (state.capabilities.lensFacing) {
                    CameraCapabilitiesState.LensFacing.BACK -> CameraCapabilitiesState.LensFacing.FRONT
                    CameraCapabilitiesState.LensFacing.FRONT -> CameraCapabilitiesState.LensFacing.BACK
                }
                state = CameraUiReducer.withCapabilities(state, state.capabilities.copy(lensFacing = next))
            },
            onToggleHdr = { state = CameraUiReducer.withHdrToggled(state) },
        )
        Text(
            text = "Live preview binding is the remaining M1 step",
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp),
        )
    }
}
