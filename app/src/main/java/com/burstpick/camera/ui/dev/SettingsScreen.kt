package com.burstpick.camera.ui.dev

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.burstpick.camera.data.BurstSettings
import com.burstpick.camera.ui.theme.BurstColors

/**
 * Settings screen (plan.md M6).
 *
 * Every configurable parameter the plan lists is editable here: batch size,
 * capture rate, per-metric weights and thresholds, plus dev toggles and the
 * JSON import/export box.
 *
 * Values shown come from [settings], which is already clamped by the codec, so
 * the controls cannot disagree with what will actually be saved.
 */
@Composable
fun SettingsScreen(
    settings: BurstSettings,
    jsonText: String,
    importError: String?,
    onSettingsChange: (BurstSettings) -> Unit,
    onJsonTextChange: (String) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BurstColors.Ink)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Batch", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Batch sizes come from the state machine's allowed list, so the UI
            // cannot offer a size the machine would reject.
            listOf(5, 10, 15).forEach { size ->
                FilterChip(
                    selected = settings.frameCount == size,
                    onClick = { onSettingsChange(settings.copy(frameCount = size)) },
                    label = { Text("$size") },
                )
            }
        }

        Text(
            "Capture delay: ${settings.interFrameDelayMs} ms " +
                "(${"%.1f".format(1000f / settings.interFrameDelayMs)} fps)",
            style = MaterialTheme.typography.labelMedium,
        )
        // Keyed on the range, not the value: re-keying on the value rebuilds the
        // state on every drag delta, which is what made the thumb stutter.
        val delayRange = BurstSettings.MIN_DELAY_MS.toFloat()..BurstSettings.MAX_DELAY_MS.toFloat()
        val delayState = remember(delayRange) {
            SliderState(
                value = settings.interFrameDelayMs.toFloat(),
                steps = 20,
                trackRange = delayRange,
            )
        }
        LaunchedEffect(settings.interFrameDelayMs) {
            val target = settings.interFrameDelayMs.toFloat()
            if (kotlin.math.abs(delayState.value - target) > 0.5f) {
                delayState.value = target
            }
        }
        Slider(
            state = delayState,
            onValueChange = {
                onSettingsChange(settings.copy(interFrameDelayMs = it.toInt()))
            },
        )

        HorizontalDivider()
        Text("Weights", style = MaterialTheme.typography.titleMedium)
        WeightSlider("Sharpness", settings.sharpnessWeight) { onSettingsChange(settings.copy(sharpnessWeight = it)) }
        WeightSlider("Smile", settings.smileWeight) { onSettingsChange(settings.copy(smileWeight = it)) }
        WeightSlider("Blink", settings.blinkWeight) { onSettingsChange(settings.copy(blinkWeight = it)) }
        WeightSlider("Exposure", settings.exposureWeight) { onSettingsChange(settings.copy(exposureWeight = it)) }
        WeightSlider("Framing", settings.framingWeight) { onSettingsChange(settings.copy(framingWeight = it)) }
        Text(
            "Sum ${"%.2f".format(settings.normalisedWeights().total)} " +
                "(renormalised on save)",
            style = MaterialTheme.typography.labelSmall,
        )

        HorizontalDivider()
        Text("Thresholds", style = MaterialTheme.typography.titleMedium)
        ThresholdSlider("Min sharpness", settings.minSharpness, 0f..100f) {
            onSettingsChange(settings.copy(minSharpness = it))
        }
        ThresholdSlider("Min smile probability", settings.minSmileProb, 0f..1f) {
            onSettingsChange(settings.copy(minSmileProb = it))
        }
        ThresholdSlider("Max blink probability", settings.maxBlinkProb, 0f..1f) {
            onSettingsChange(settings.copy(maxBlinkProb = it))
        }

        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Developer mode", style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = settings.devModeEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(devModeEnabled = it)) },
            )
        }

        HorizontalDivider()
        Text("Settings JSON", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = jsonText,
            onValueChange = onJsonTextChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Import / export") },
            minLines = 6,
            isError = importError != null,
        )
        if (importError != null) {
            // Verbatim, readable error: the codec already phrased it for a user,
            // and M6 requires the failure be surfaced rather than swallowed.
            Text(
                text = importError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onExport) { Text("Export") }
            OutlinedButton(onClick = onImport) { Text("Import") }
        }
    }
}

@Composable
private fun WeightSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    StableSlider(label = label, value = value, range = 0f..1f, format = "%.2f", onChange = onChange)
}

@Composable
private fun ThresholdSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    StableSlider(label = label, value = value, range = range, format = "%.2f", onChange = onChange)
}

/**
 * A slider whose drag state survives its own value changes.
 *
 * The previous version created `SliderState` inside `remember(value)`, so every
 * `onValueChange` wrote a new value into settings, which changed the remember key,
 * which rebuilt the state mid-gesture — the thumb stuttered and fought the finger.
 *
 * The state is now keyed only on the range (it must be rebuilt when the bounds
 * change), and the value is pushed into it from the outside via LaunchedEffect so
 * an import that changes settings still moves the thumb.
 */
@Composable
private fun StableSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(
            "$label  ${format.format(value)}",
            style = MaterialTheme.typography.labelMedium,
        )
        val state = remember(range) { SliderState(value = value, steps = 0, trackRange = range) }
        LaunchedEffect(value) {
            // Only correct when the incoming value differs, so this does not fight
            // the user's own drag.
            if (kotlin.math.abs(state.value - value) > 1e-4f) {
                state.value = value
            }
        }
        Slider(state = state, onValueChange = onChange)
    }
}
