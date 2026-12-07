package com.burstpick.camera.camera

/**
 * Burst capture state machine (plan.md M3).
 *
 * Deliberately free of CameraX, coroutines and file I/O: the exit criteria this
 * encodes are "cancel mid-burst leaves a valid partial or none (no half-written
 * files)" and "frame counting is exact", both of which are rules about
 * transitions, not about pixels. The engine that owns the camera feeds these
 * events in.
 */
sealed interface BurstState {
    /** Nothing captured; the shutter can start a burst. */
    data object Idle : BurstState

    /** A burst is running. [captured] frames are durably written. */
    data class Capturing(
        val batchId: String,
        val total: Int,
        val captured: Int = 0,
    ) : BurstState {
        val remaining: Int get() = (total - captured).coerceAtLeast(0)
        val progress: Float get() = if (total == 0) 0f else captured.toFloat() / total
    }

    /** All [total] frames written; analysis may start. */
    data class Complete(val batchId: String, val total: Int) : BurstState

    /**
     * Cancelled after [captured] frames. [keepPartial] records whether those
     * frames are usable: the engine may only keep a partial batch when at least
     * one frame is complete on disk.
     */
    data class Cancelled(val batchId: String, val captured: Int, val keepPartial: Boolean) : BurstState

    /** Terminal failure; nothing on disk is trustworthy. */
    data class Failed(val batchId: String?, val reason: String) : BurstState
}

/** Side effects the engine must perform when a transition is accepted. */
sealed interface BurstEffect {
    data class CreateBatchDir(val batchId: String) : BurstEffect
    data class WriteFrame(val batchId: String, val frameIndex: Int) : BurstEffect
    data class FinaliseBatch(val batchId: String, val frames: Int) : BurstEffect
    /** Deletes the batch directory: used when a cancel leaves nothing usable. */
    data class DeleteBatchDir(val batchId: String) : BurstEffect
    data object NoOp : BurstEffect
}

/**
 * Result of feeding one event: the next state plus the effect the caller must
 * apply. Returning the effect instead of performing I/O keeps this testable and
 * makes the "no half-written files" rule checkable in a unit test.
 */
data class BurstTransition(val state: BurstState, val effect: BurstEffect)

object BurstStateMachine {

    /** Frames the product offers (plan.md §"Batch size selector"). */
    val allowedSizes = listOf(5, 10, 15)
    const val DEFAULT_SIZE = 10

    /**
     * Starts a burst. Invalid sizes are rejected rather than clamped, so a
     * misconfigured dev-mode value surfaces as [BurstState.Failed] instead of
     * silently capturing a different number of frames than the UI shows.
     */
    fun start(batchId: String, requestedFrames: Int): BurstTransition {
        if (requestedFrames !in allowedSizes) {
            return BurstTransition(
                BurstState.Failed(batchId, "Unsupported batch size $requestedFrames; allowed $allowedSizes"),
                BurstEffect.NoOp,
            )
        }
        return BurstTransition(
            BurstState.Capturing(batchId, requestedFrames, captured = 0),
            BurstEffect.CreateBatchDir(batchId),
        )
    }

    /**
     * Records one durable frame write. A frame arriving when no burst is running
     * is ignored: capture callbacks can arrive after a cancel, and writing them
     * would resurrect a batch the user discarded.
     */
    fun frameCaptured(state: BurstState): BurstTransition = when (state) {
        is BurstState.Capturing -> {
            val next = state.copy(captured = state.captured + 1)
            if (next.captured >= next.total) {
                BurstTransition(
                    BurstState.Complete(next.batchId, next.total),
                    BurstEffect.FinaliseBatch(next.batchId, next.total),
                )
            } else {
                BurstTransition(next, BurstEffect.WriteFrame(next.batchId, next.captured))
            }
        }
        else -> BurstTransition(state, BurstEffect.NoOp)
    }

    /**
     * Cancels. The partial batch is kept only when at least one frame is
     * complete, otherwise the directory is deleted — this is the plan's
     * "cancel mid-burst leaves a valid partial or none (no half-written files)"
     * requirement.
     */
    fun cancel(state: BurstState): BurstTransition = when (state) {
        is BurstState.Capturing -> {
            val keep = state.captured > 0
            BurstTransition(
                BurstState.Cancelled(state.batchId, state.captured, keep),
                if (keep) BurstEffect.FinaliseBatch(state.batchId, state.captured) else BurstEffect.DeleteBatchDir(state.batchId),
            )
        }
        else -> BurstTransition(state, BurstEffect.NoOp)
    }

    /** Capture failed mid-burst: never keep a partial from a failure path. */
    fun fail(state: BurstState, reason: String): BurstTransition = when (state) {
        is BurstState.Capturing -> BurstTransition(
            BurstState.Failed(state.batchId, reason),
            BurstEffect.DeleteBatchDir(state.batchId),
        )
        else -> BurstTransition(BurstState.Failed(null, reason), BurstEffect.NoOp)
    }

    /**
     * Inter-frame delay for a target rate, clamped into the product's 3-5 fps
     * band (plan.md §"Capture rate").
     */
    fun interFrameDelayMs(fps: Float): Int {
        val clamped = fps.coerceIn(MIN_FPS, MAX_FPS)
        return (1000f / clamped).toInt()
    }

    const val MIN_FPS = 3f
    const val MAX_FPS = 5f
}
