package com.burstpick.camera.ui.camera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.burstpick.camera.R
import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState
import kotlin.math.roundToInt

/**
 * Camera controls stacked under the preview: aspect ratio + resolution picker,
 * quick zoom chips, fine zoom slider, lens switch and the HDR toggle.
 *
 * The HDR control is disabled (not just inert) when the device lacks HDR, and
 * carries the plan.md wording "HDR not supported on this device".
 */
@Composable
fun CameraControls(
    state: CameraUiState,
    onZoom: (Float) -> Unit,
    onRatio: (CameraCapabilities.Ratio) -> Unit,
    onResolution: (CameraCapabilities.Resolution) -> Unit,
    onSwitchLens: () -> Unit,
    onToggleHdr: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Aspect ratio
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CameraCapabilities.Ratio.entries.forEach { ratio ->
                val label = when (ratio) {
                    CameraCapabilities.Ratio.RATIO_4_3 -> "4:3"
                    CameraCapabilities.Ratio.RATIO_16_9 -> "16:9"
                    CameraCapabilities.Ratio.RATIO_1_1 -> "1:1"
                }
                FilterChip(
                    selected = state.ratio == ratio,
                    onClick = { onRatio(ratio) },
                    enabled = ratio in state.capabilities.supportedRatios,
                    label = { Text(label) },
                )
            }
        }

        // Resolution preset
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CameraCapabilities.Resolution.entries.forEach { preset ->
                val label = when (preset) {
                    CameraCapabilities.Resolution.LOW -> "Low"
                    CameraCapabilities.Resolution.MEDIUM -> "Medium"
                    CameraCapabilities.Resolution.MAX -> "Max"
                }
                FilterChip(
                    selected = state.resolution == preset,
                    onClick = { onResolution(preset) },
                    label = { Text(label) },
                )
            }
        }

        // Quick zoom chips
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.zoomChips.forEach { chip ->
                AssistChip(
                    onClick = { onZoom(chip) },
                    label = {
                        Text(if (chip == chip.roundToInt().toFloat()) "${chip.roundToInt()}x" else "${chip}x")
                    },
                )
            }
        }

        // Fine zoom slider. Slides within the reported range only; on a camera
        // with no zoom the range is degenerate and the slider is disabled.
        val zoomState = remember(state.zoom, state.capabilities.minZoom, state.capabilities.maxZoom) {
            SliderState(
                value = state.zoom.coerceIn(state.capabilities.minZoom, state.capabilities.maxZoom),
                steps = 0,
                trackRange = state.capabilities.minZoom..state.capabilities.maxZoom,
            )
        }
        Slider(
            state = zoomState,
            onValueChange = onZoom,
            enabled = state.capabilities.maxZoom > state.capabilities.minZoom,
        )
        Text(
            text = "Zoom ${"%.1f".format(state.zoom)}x",
            style = MaterialTheme.typography.labelMedium,
        )

        // Lens switch + HDR
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onSwitchLens) {
                Text(
                    when (state.capabilities.lensFacing) {
                        CameraCapabilitiesState.LensFacing.BACK -> "Switch to front"
                        CameraCapabilitiesState.LensFacing.FRONT -> "Switch to back"
                    },
                )
            }
            FilterChip(
                selected = state.hdrActive,
                onClick = onToggleHdr,
                enabled = state.capabilities.hdrSupported,
                label = {
                    Text(
                        if (state.capabilities.hdrSupported) {
                            "HDR"
                        } else {
                            stringResource(R.string.hdr_not_supported)
                        },
                    )
                },
                colors = FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

/** Placeholder used until M1 binds a live preview surface. */
@Composable
fun CameraPreviewPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text("Camera preview binds in M1", style = MaterialTheme.typography.bodyMedium)
    }
}
