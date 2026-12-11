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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.burstpick.camera.camera.BurstCameraController
import com.burstpick.camera.camera.BurstSession
import com.burstpick.camera.camera.CaptureFeedback
import com.burstpick.camera.camera.ExposureControl
import com.burstpick.camera.camera.CameraCapabilities
import com.burstpick.camera.camera.CameraCapabilitiesState
import com.burstpick.camera.camera.FlashState
import com.burstpick.camera.camera.FrameReader
import com.burstpick.camera.camera.SelfTimer
import com.burstpick.camera.camera.ZoomLadder
import com.burstpick.camera.data.BurstSettings
import com.burstpick.camera.data.MediaNaming
import com.burstpick.camera.data.MediaStoreRepo
import com.burstpick.camera.ui.components.ChromePill
import com.burstpick.camera.ui.components.CircleIconButton
import com.burstpick.camera.ui.components.FlashOffIcon
import com.burstpick.camera.ui.components.FlashOnIcon
import com.burstpick.camera.ui.components.FlipCameraIcon
import com.burstpick.camera.ui.components.GridIcon
import com.burstpick.camera.ui.components.ModeBar
import com.burstpick.camera.ui.components.PillSegment
import com.burstpick.camera.ui.components.RuleOfThirdsGrid
import com.burstpick.camera.ui.components.SettingsGearIcon
import com.burstpick.camera.ui.components.ShutterButton
import com.burstpick.camera.ui.theme.BurstColors
import kotlin.math.roundToInt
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
    // Flash preference survives rotation; controllers are recreated on lens change
    // but the user's choice should not reset with them.
    var flash by remember { mutableStateOf(FlashState()) }
    // Focus ring position in preview fractions, or null when not focusing.
    var focusRing by remember { mutableStateOf<Offset?>(null) }
    // Timer choice and the live countdown (null = not counting).
    var selfTimer by rememberSaveable { mutableStateOf(SelfTimer.Option.OFF) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    // Device roll for the horizon guide; null when the sensor is absent or the
    // phone is held too far off horizon for a level line to mean anything.
    val horizonRoll = rememberHorizonRoll()
    // Bumped on each accepted press to drive the shutter pulse.
    var pressCount by remember { mutableIntStateOf(0) }
    // Exposure offset in EV stops; stays across rotation because it is a
    // deliberate picture decision, not transient UI state.
    var exposureStops by rememberSaveable { mutableStateOf(0f) }
    // Screen fill light for a front camera with no flash unit.
    var screenFlashOn by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    val cameraMissing = state.capabilities === CameraCapabilitiesState.Unsupported

    // The ladder is rebuilt whenever the device's zoom range changes, so a lens
    // switch (with its own range) cannot keep stale rungs.
    val ladder = remember(state.capabilities.minZoom, state.capabilities.maxZoom) {
        ZoomLadder.build(
            availableLenses = state.capabilities.availableLenses,
            min = state.capabilities.minZoom,
            max = state.capabilities.maxZoom,
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(BurstColors.Ink)) {
        CameraViewfinder(
            modifier = Modifier.fillMaxSize(),
            lensFacing = state.capabilities.lensFacing,
            ratio = state.ratio,
            resolution = state.resolution,
            ladder = ladder,
            // Pinch reports a multiplicative factor, so the UI state follows what
            // the controller actually applied rather than a guess.
            onZoomChanged = { applied ->
                state = CameraUiReducer.withZoom(state, applied)
            },
            onTapToFocus = { x, y ->
                val ok = controller?.focusAt(x, y) == true
                // Only show the ring when the camera accepted the request; a ring
                // over a failed focus implies a lock the user cannot rely on.
                focusRing = if (ok) Offset(x, y) else focusRing
                ok
            },
            onControllerReady = { ready ->
                controller = ready
                // A newly bound controller has no flash preference yet; hand it the
                // one the user already chose so a lens switch does not silently
                // reset flash to AUTO.
                if (ready != null) ready.applyFlash(flash)
            },
            onCapabilities = { caps ->
                state = CameraUiReducer.withCapabilities(state, caps)
                // Flash availability comes from the bound camera, not from HDR
                // support, which is a different capability entirely.
                flash = flash.copy(available = controller?.isFlashAvailable == true)
                controller?.setZoom(state.zoom)
            },
        )

        // Grid is off by default: the reference shows a clean preview, and an
        // always-on overlay fights the image the user is composing.
        if (gridOn) {
            RuleOfThirdsGrid(Modifier.fillMaxSize())
        }

        // Focus ring: drawn at the tapped point and faded out, so the user gets
        // confirmation that the tap registered without a permanent marker.
        focusRing?.let { point ->
            val fade = remember { androidx.compose.animation.core.Animatable(1f) }
            androidx.compose.runtime.LaunchedEffect(point) {
                fade.snapTo(1f)
                fade.animateTo(0f, androidx.compose.animation.core.tween(900))
                focusRing = null
            }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    color = BurstColors.Accent.copy(alpha = fade.value),
                    radius = 34.dp.toPx(),
                    center = Offset(
                        point.x * size.width,
                        point.y * size.height,
                    ),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                )
            }
        }

        // Horizon guide: a line that turns amber when level.
        horizonRoll?.let { roll ->
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val half = size.width * 0.18f
                val level = com.burstpick.camera.camera.HorizonLevel.isLevel(roll)
                val color = if (level) BurstColors.Accent else BurstColors.TextSecondary
                rotate(degrees = roll, pivot = Offset(cx, cy)) {
                    drawLine(
                        color = color.copy(alpha = if (level) 1f else 0.6f),
                        start = androidx.compose.ui.geometry.Offset(cx - half, cy),
                        end = androidx.compose.ui.geometry.Offset(cx + half, cy),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }

        // Screen fill light for a front camera with no hardware flash.
        if (screenFlashOn) {
            Box(Modifier.fillMaxSize().background(Color.White))
        }

        // Countdown overlay during a self-timer delay.
        countdown?.let { seconds ->
            Box(
                modifier = Modifier.fillMaxSize().background(BurstColors.Ink.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$seconds",
                    style = MaterialTheme.typography.displayLarge,
                    color = BurstColors.Accent,
                )
            }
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
                // Flash: amber when a mode other than OFF is active, greyed when the
                // device has no flash unit. Previously this icon had no handler, so
                // it looked like a control and did nothing.
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = flash.available,
                        ) {
                            val next = flash.next()
                            flash = next
                            controller?.applyFlash(next)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when (flash.mode) {
                        FlashState.FlashMode.OFF, FlashState.FlashMode.TORCH ->
                            FlashOffIcon(
                                modifier = Modifier.size(24.dp),
                                color = flashColor(flash),
                            )
                        else -> FlashOnIcon(
                            modifier = Modifier.size(24.dp),
                            color = flashColor(flash),
                        )
                    }
                }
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
                ladder = ladder,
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

            // Timer sits beside the mode bar: it applies to whichever mode is
            // active, so it belongs to neither one.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimerChip(
                    option = selfTimer,
                    enabled = !capturing,
                    onClick = { selfTimer = SelfTimer.next(selfTimer) },
                )

                // Exposure compensation. Shown only where the device reports an
                // adjustable range, so no slider appears that does nothing.
                val evRange = remember(controller, state.capabilities.lensFacing) {
                    controller?.exposureRangeStops() ?: 0f..0f
                }
                if (evRange.endInclusive > evRange.start) {
                    ExposureChip(
                        stops = exposureStops,
                        range = evRange,
                        onChange = {
                            exposureStops = it
                            controller?.applyExposureStops(it)
                        },
                    )
                }
            }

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
                        capturing = true

                        // Acknowledge the press immediately: a burst takes seconds,
                        // and without this the button feels dead until it finishes.
                        val effect = CaptureFeedback.effectFor(
                            frontCamera = state.capabilities.lensFacing ==
                                CameraCapabilitiesState.LensFacing.FRONT,
                            flashAvailable = flash.available,
                            flashWillFire = flash.captureMode() != FlashState.FlashMode.OFF,
                            enabled = true,
                        )
                        pressCount++
                        if (effect.haptic) {
                            haptics.performHapticFeedback(
                                androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress,
                            )
                        }
                        if (effect.screenFlash) {
                            // Lit here and cleared inside the capture coroutine
                            // below: onClick is not a suspend context, so the delay
                            // has to live somewhere that is.
                            screenFlashOn = true
                        }

                        // One entry point for both modes: the timer is applied once
                        // here, so neither capture branch can forget it.
                        scope.launch {
                            try {
                                // The fill light only needs to be up long enough to
                                // expose the sensor; holding it would blind the user.
                                if (screenFlashOn) {
                                    kotlinx.coroutines.delay(CaptureFeedback.SCREEN_FLASH_DURATION_MS)
                                    screenFlashOn = false
                                }
                                if (SelfTimer.shouldDelay(selfTimer)) {
                                    var remaining = selfTimer.seconds
                                    while (remaining > 0) {
                                        countdown = remaining
                                        kotlinx.coroutines.delay(1000)
                                        remaining--
                                    }
                                    countdown = null
                                }

                            when (mode) {
                                CaptureMode.Photo -> {
                                    // One frame, saved immediately: there is nothing
                                    // to rank against, so review would be noise.
                                    val batchId = MediaNaming.batchDirectoryName(
                                        System.currentTimeMillis(),
                                        0,
                                    )
                                    val target = java.io.File(context.cacheDir, "$batchId.jpg")
                                    val frame = withContext(Dispatchers.IO) {
                                        cam.captureFrame(target)
                                    }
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
                                    Toast.makeText(
                                        context,
                                        if (saved) "Saved" else "Photo failed",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }

                                CaptureMode.Burst -> {
                                    captureProgress = 0f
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
                                    if (outcome.isUsable) onBurstComplete(outcome)
                                }
                            }
                            } finally {
                                // finally, not a trailing statement: a capture that
                                // throws must not leave the shutter disabled forever.
                                capturing = false
                                countdown = null
                            }
                        }
                    },
                    enabled = controller != null && !cameraMissing && !capturing,
                    progress = if (capturing && mode == CaptureMode.Burst) captureProgress else null,
                    pressCount = pressCount,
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

/**
 * Zoom control: lens-labelled chips for the ladder stops, plus a continuous slider
 * for everything between them.
 *
 * The chips are what make lens selection discoverable ("0.5x / 1x / 2x / 5x" reads
 * as hardware); the slider is what makes zoom feel continuous, which chips alone
 * cannot. Both drive the same clamped value.
 */
@Composable
private fun ZoomPill(
    state: CameraUiState,
    ladder: List<ZoomLadder.Rung>,
    onZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chips = ladder.map { it.ratio }.ifEmpty { state.zoomChips }
    if (chips.size <= 1 && state.capabilities.maxZoom <= state.capabilities.minZoom) return

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (chips.size > 1) {
            ChromePill {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    chips.forEach { value ->
                        PillSegment(
                            label = formatZoom(value),
                            selected = kotlin.math.abs(state.zoom - value) < 0.05f,
                            onClick = { onZoom(value) },
                        )
                    }
                }
            }
        }

        // Official slider: without it, zoom can only land on the chips, which is
        // the "not deep enough" complaint.
        if (state.capabilities.maxZoom > state.capabilities.minZoom) {
            // SliderState is created once per range and mutated, never re-keyed on
            // value: re-keying rebuilds the state mid-drag and the thumb fights the
            // finger.
            val range = state.capabilities.minZoom..state.capabilities.maxZoom
            val sliderState = remember(range) {
                androidx.compose.material3.SliderState(
                    value = state.zoom.coerceIn(range),
                    trackRange = range,
                )
            }
            androidx.compose.runtime.LaunchedEffect(state.zoom) {
                val clamped = state.zoom.coerceIn(range)
                if (kotlin.math.abs(sliderState.value - clamped) > 0.01f) {
                    sliderState.value = clamped
                }
            }
            androidx.compose.material3.Slider(
                state = sliderState,
                onValueChange = onZoom,
                modifier = Modifier.width(180.dp).height(24.dp),
            )
        }
    }
}

/** Zoom labels: 0.5x, 1x, 2x — never 1.0x. */
private fun formatZoom(value: Float): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.05f) {
        "${value.roundToInt()}x"
    } else {
        "${"%.1f".format(value)}x"
    }

/**
 * Tint for the flash control.
 *
 * Amber whenever flash will actually fire, so the state reads at a glance; grey
 * when the device has no flash unit, because a coloured control implies it works.
 */
private fun flashColor(state: FlashState) = when {
    !state.available -> BurstColors.TextDisabled
    state.mode == FlashState.FlashMode.OFF -> BurstColors.TextPrimary
    else -> BurstColors.Accent
}

/**
 * Self-timer chip: shows the current delay and cycles on tap.
 *
 * Disabled while a capture is running so the delay cannot change mid-count, which
 * would make the shutter fire at a time the user did not choose.
 */
@Composable
private fun TimerChip(
    option: SelfTimer.Option,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = option != SelfTimer.Option.OFF
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (active) BurstColors.Accent else BurstColors.SurfaceRaised)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = SelfTimer.label(option),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) BurstColors.Ink else BurstColors.TextSecondary,
        )
    }
}

/**
 * Exposure chip: shows the current offset and steps through the legal stops.
 *
 * Cycling rather than a slider because exposure is adjusted a third of a stop at a
 * time in practice, and five taps covers the whole range faster than dragging a
 * small slider over a viewfinder.
 */
@Composable
private fun ExposureChip(
    stops: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val step = 1f / 3f
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (stops != 0f) BurstColors.Accent else BurstColors.SurfaceRaised)
            .clickable {
                // Wrap back to the low end once the top is reached, so the control
                // is never stuck.
                val next = stops + step
                onChange(if (next > range.endInclusive + 1e-3f) range.start else next)
            }
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = "EV ${ExposureControl.label(stops)}",
            style = MaterialTheme.typography.labelSmall,
            color = if (stops != 0f) BurstColors.Ink else BurstColors.TextSecondary,
        )
    }
}
