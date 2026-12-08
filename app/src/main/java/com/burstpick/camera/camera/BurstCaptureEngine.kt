package com.burstpick.camera.camera

import android.content.Context
import com.burstpick.camera.data.MediaNaming
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Turns [BurstStateMachine] transitions into real files (plan.md M3).
 *
 * The state machine decides *what* should happen — including the rule that a
 * cancelled burst leaves either a valid partial or nothing. This class only
 * executes it: creating the batch directory, writing frames, and deleting the
 * directory when the machine says the batch is unusable.
 *
 * Frame bytes are supplied by the caller (CameraX writes them), so this class
 * stays testable in principle and free of camera code.
 */
class BurstCaptureEngine(
    private val context: Context,
) {
    private val _state = MutableStateFlow<BurstState>(BurstState.Idle)
    val state: StateFlow<BurstState> = _state.asStateFlow()

    private val _batchDir = MutableStateFlow<File?>(null)
    val batchDir: StateFlow<File?> = _batchDir.asStateFlow()

    /** Sequence counter so two bursts in the same millisecond cannot collide. */
    private var sequence = 0

    /**
     * Starts a burst, creating `cacheDir/batch_<ts>_<seq>/`.
     *
     * Returns false when the machine rejects the request (unsupported size), in
     * which case nothing is created on disk.
     */
    fun start(requestedFrames: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val batchId = MediaNaming.batchDirectoryName(nowMs, sequence)
        val transition = BurstStateMachine.start(batchId, requestedFrames)
        _state.value = transition.state

        if (transition.state !is BurstState.Capturing) return false

        val dir = File(context.cacheDir, batchId)
        val created = dir.mkdirs()
        if (!created && !dir.isDirectory) {
            // Storage unavailable: fail loudly rather than pretending to capture.
            _state.value = BurstState.Failed(batchId, "Cannot create batch directory ${dir.absolutePath}")
            return false
        }
        _batchDir.value = dir
        sequence++
        return true
    }

    /**
     * Records one durable frame write.
     *
     * [writeFrame] must have completed before this is called — the state machine
     * counts durable frames, and counting a write that had not landed is how a
     * "half-written file" gets into a kept batch.
     */
    fun onFramePersisted(): BurstEffect {
        val transition = BurstStateMachine.frameCaptured(_state.value)
        _state.value = transition.state
        apply(transition.effect)
        return transition.effect
    }

    /** Cancels; keeps a usable partial, otherwise removes the directory. */
    fun cancel(): BurstEffect {
        val transition = BurstStateMachine.cancel(_state.value)
        _state.value = transition.state
        apply(transition.effect)
        return transition.effect
    }

    /** Aborts on failure; never keeps a partial from the failure path. */
    fun fail(reason: String): BurstEffect {
        val transition = BurstStateMachine.fail(_state.value, reason)
        _state.value = transition.state
        apply(transition.effect)
        return transition.effect
    }

    /** Absolute path for a frame of the current batch, or null when idle. */
    fun framePath(frameIndex: Int): String? =
        _batchDir.value?.let { File(it, MediaNaming.frameFileName(frameIndex)).absolutePath }

    private fun apply(effect: BurstEffect) {
        when (effect) {
            is BurstEffect.DeleteBatchDir -> {
                _batchDir.value?.deleteRecursively()
                _batchDir.value = null
            }
            // Writes and finalisation are performed by the caller (CameraX writes
            // frames; Scorer writes score.json) — this engine owns only state and
            // the directory lifetime.
            is BurstEffect.CreateBatchDir,
            is BurstEffect.WriteFrame,
            is BurstEffect.FinaliseBatch,
            BurstEffect.NoOp,
            -> Unit
        }
    }
}
