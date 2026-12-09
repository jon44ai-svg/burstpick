package com.burstpick.camera.ui.camera

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.burstpick.camera.camera.BurstCameraController
import com.burstpick.camera.camera.BurstSession
import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState
import com.burstpick.camera.camera.FrameReader
import com.burstpick.camera.data.BurstSettings
import com.burstpick.camera.data.MediaNaming
import com.burstpick.camera.data.MediaStoreRepo
import com.burstpick.camera.ui.components.ChromePill
import com.burstpick.camera.ui.components.CircleIconButton
import com.burstpick.camera.ui.components.FlashOffIcon
import com.burstpick.camera.ui.components.FlipCameraIcon
import com.burstpick.camera.ui.components.GridIcon
import com.burstpick.camera.ui.components.ModeBar
import com.burstpick.camera.ui.components.PillSegment
import com.burstpick.camera.ui.components.RuleOfThirdsGrid
import com.burstpick.camera.ui.components.SettingsGearIcon
import com.burstpick.camera.ui.components.ShutterButton
import com.burstpick.camera.ui.theme.BurstColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Capture modes the shutter supports. */
enum class CaptureMode(val label: String) {
    /** One frame, saved straight away — ordinary camera behaviour. */
    Photo("PHOTO"),

    /** A burst of frames, analysed and offered for review. */
    Burst("BURST"),
}

/**
 * Live camera screen, laid out to match the reference design.
 *
 * Edge to edge on purpose: the chrome floats over the viewfinder instead of
 * taking vertical space from it, which is how the reference keeps the preview
 * large on a phone. Order top→bottom mirrors it — icon row, preview with thirds
 * grid, zoom pill, mode bar, ratio pill, shutter row.
 *
 * Two modes: PHOTO takes one frame and saves it immediately; BURST runs the
 * scoring session and hands the batch to review. There is no VIDEO mode — the app
 * has no encoder, and a tab that does nothing is worse than no tab.
 */
@Composable
fun CameraScreen(
    settings: BurstSettings,
    onBurstComplete: (BurstSession.Outcome) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = { },
    onOpenGallery: () -> Unit = { },
) {
    // The whole screen sits behind the permission gate, so nothing below can run
    // against a camera that was never granted.
    CameraPermissionGate(modifier = modifier) {
        CameraScreenContent(
            settings = settings,
            onBurstComplete = onBurstComplete,
            onOpenSettings = onOpenSettings,
            onOpenGallery = onOpenGallery,
        )
    }
}

/** The camera UI proper; only composed once CAMERA is granted. */
@Composable
private fun CameraScreenContent(
    settings: BurstSettings,
    onBurstComplete: (BurstSession.Outcome) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaStore = remember { MediaStoreRepo(context.contentResolver) }

    var state by remember { mutableStateOf(CameraUiState()) }
    var controller by remember { mutableStateOf<BurstCameraController?>(null) }
    // Saveable so the toggle survives rotation: a grid the user turned off
    // reappearing on rotate would feel like the setting did not stick.
    var gridOn by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(CaptureMode.Burst) }
    var captureProgress by remember { mutableStateOf<Float?>(null) }
    var capturing by remember { mutableStateOf(false) }

    val cameraMissing = state.capabilities === CameraCapabilitiesState.Unsupported

    Box(modifier = Modifier.fillMaxSize().background(BurstColors.Ink)) {
        CameraViewfinder(
            modifier = Modifier.fillMaxSize(),
            lensFacing = state.capabilities.lensFacing,
            ratio = state.ratio,
            resolution = state.resolution,
            onControllerReady = { controller = it },
            onCapabilities = { caps ->
                state = CameraUiReducer.withCapabilities(state, caps)
                controller?.setZoom(state.zoom)
            },
        )

        // Grid is off by default: the reference shows a clean preview, and an
        // always-on overlay fights the image the user is composing.
        if (gridOn) {
            RuleOfThirdsGrid(Modifier.fillMaxSize())
        }

        if (cameraMissing) {
            Text(
                text = "Camera unavailable",
                style = MaterialTheme.typography.bodyMedium,
                color = BurstColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        }

        // --- Top row: flash, grid toggle on the left; settings on the right ---
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = 44.dp, start = 20.dp, end = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                // Flash is reported unsupported by the driver, so it renders in
                // the secondary colour instead of pretending to be a live toggle.
                FlashOffIcon(
                    modifier = Modifier.size(24.dp),
                    color = if (state.capabilities.hdrSupported) {
                        BurstColors.TextPrimary
                    } else {
                        BurstColors.TextSecondary
                    },
                )
                // Grid toggle: amber when on, so the state is obvious without a label.
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { gridOn = !gridOn },
                    contentAlignment = Alignment.Center,
                ) {
                    GridIcon(
                        color = if (gridOn) BurstColors.Accent else BurstColors.TextPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenSettings,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SettingsGearIcon(
                    color = BurstColors.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // --- Bottom stack ---
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ZoomPill(
                state = state,
                onZoom = {
                    state = CameraUiReducer.withZoom(state, it)
                    controller?.setZoom(state.zoom)
                },
            )

            Spacer(Modifier.height(12.dp))

            // No VIDEO tab: there is no recorder behind it.
            ModeBar(
                modes = CaptureMode.entries.map { it.label },
                selected = mode.label,
                onSelect = { label ->
                    CaptureMode.entries.firstOrNull { it.label == label }?.let { mode = it }
                },
            )

            Spacer(Modifier.height(8.dp))

            ChromePill {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf(
                        "1:1" to CameraCapabilities.Ratio.RATIO_1_1,
                        "4:3" to CameraCapabilities.Ratio.RATIO_4_3,
                        "16:9" to CameraCapabilities.Ratio.RATIO_16_9,
                    ).forEach { (label, ratio) ->
                        PillSegment(
                            label = label,
                            selected = state.ratio == ratio,
                            onClick = { state = CameraUiReducer.withRatio(state, ratio) },
                            enabled = ratio in state.capabilities.supportedRatios,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Gallery thumbnail placeholder until the last-shot preview lands.
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BurstColors.SurfaceRaised)
                        .clickable(onClick = onOpenGallery),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "•",
                        color = BurstColors.TextSecondary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                ShutterButton(
                    onClick = {
                        val cam = controller
                        if (cam == null || capturing) return@ShutterButton
                        when (mode) {
                            CaptureMode.Photo -> {
                                // One frame, saved immediately: there is nothing
                                // to rank against, so a review step would be noise.
                                capturing = true
                                scope.launch {
                                    val batchId = MediaNaming.batchDirectoryName(
                                        System.currentTimeMillis(),
                                        0,
                                    )
                                    val target = java.io.File(context.cacheDir, "$batchId.jpg")
                                    val frame = withContext(Dispatchers.IO) { cam.captureFrame(target) }
                                    val saved = if (frame != null) {
                                        withContext(Dispatchers.IO) {
                                            mediaStore.save(
                                                source = target,
                                                displayName = MediaNaming.savedFileName(batchId, 0),
                                            )
                                        }
                                    } else {
                                        false
                                    }
                                    withContext(Dispatchers.IO) { target.delete() }
                                    capturing = false
                                    Toast.makeText(
                                        context,
                                        if (saved) "Saved" else "Photo failed",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }

                            CaptureMode.Burst -> {
                                capturing = true
                                captureProgress = 0f
                                scope.launch {
                                    val session = BurstSession(
                                        cacheDir = context.cacheDir,
                                        settings = settings,
                                        frameReader = { file -> FrameReader.readGray(file) },
                                    )
                                    val outcome = session.run(
                                        frameCount = settings.frameCount,
                                        interFrameDelayMs = settings.interFrameDelayMs,
                                    ) { index, target ->
                                        captureProgress = index.toFloat() / settings.frameCount
                                        cam.captureFrame(target)?.let {
                                            BurstSession.Frame(
                                                gray = it.gray,
                                                width = it.width,
                                                height = it.height,
                                            )
                                        }
                                    }
                                    captureProgress = null
                                    capturing = false
                                    if (outcome.isUsable) onBurstComplete(outcome)
                                }
                            }
                        }
                    },
                    enabled = controller != null && !cameraMissing && !capturing,
                    progress = if (capturing && mode == CaptureMode.Burst) captureProgress else null,
                )

                CircleIconButton(
                    onClick = {
                        val next = when (state.capabilities.lensFacing) {
                            CameraCapabilitiesState.LensFacing.BACK ->
                                CameraCapabilitiesState.LensFacing.FRONT
                            CameraCapabilitiesState.LensFacing.FRONT ->
                                CameraCapabilitiesState.LensFacing.BACK
                        }
                        state = CameraUiReducer.withCapabilities(
                            state,
                            state.capabilities.copy(lensFacing = next),
                        )
                    },
                ) {
                    FlipCameraIcon(
                        color = BurstColors.TextPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            if (capturing) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (mode == CaptureMode.Burst) {
                        "Capturing ${settings.frameCount} frames"
                    } else {
                        "Saving photo"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = BurstColors.Accent,
                )
            }
        }
    }
}

/** Zoom pill; hidden entirely on a fixed-focus camera with one zoom level. */
@Composable
private fun ZoomPill(state: CameraUiState, onZoom: (Float) -> Unit) {
    val chips = state.zoomChips
    if (chips.size <= 1) return

    ChromePill {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            chips.forEach { value ->
                PillSegment(
                    label = if (value == 1f) "1x" else "${value.toInt()}",
                    selected = kotlin.math.abs(state.zoom - value) < 0.05f,
                    onClick = { onZoom(value) },
                )
            }
        }
    }
}
