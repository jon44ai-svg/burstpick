package com.burstpick.camera.review

import com.burstpick.camera.analysis.FrameScore

/**
 * Review-screen selection state (plan.md M5).
 *
 * The plan specifies: top-ranked frame gets **Best**, top-3 are pre-selected,
 * the user keeps/discards, and only kept frames are copied to MediaStore. All of
 * that is pure state — so it is testable without rendering anything.
 */
data class ReviewState(
    val frames: List<ScoredFrame>,
    /** Frame indices the user has chosen to keep. */
    val selected: Set<Int> = emptySet(),
) {
    val bestFrameIndex: Int? get() = frames.firstOrNull()?.score?.frameIndex
    val topThreeIndices: List<Int> get() = frames.take(3).map { it.score.frameIndex }

    val selectedCount: Int get() = selected.size
    val canSave: Boolean get() = selected.isNotEmpty()

    /** Frames in rank order that will be written to MediaStore. */
    val framesToSave: List<ScoredFrame> get() = frames.filter { it.score.frameIndex in selected }

    companion object {
        /**
         * Builds the initial review state: top-3 pre-selected, per plan.md M5.
         *
         * If fewer than three frames exist every frame is selected, which keeps
         * the primary action (Save) available instead of leaving the user with
         * an empty selection and a disabled button.
         */
        fun from(frames: List<ScoredFrame>): ReviewState =
            ReviewState(
                frames = frames,
                selected = frames.take(3).map { it.score.frameIndex }.toSet(),
            )
    }
}

/**
 * A scored frame plus where it lives on disk.
 *
 * [path] is kept so saving does not have to re-derive the batch layout, and so
 * the review grid can load thumbnails by path.
 */
data class ScoredFrame(
    val score: FrameScore,
    val path: String,
)

object ReviewReducer {

    /** Toggles one frame. Unknown indices are ignored rather than added. */
    fun toggle(state: ReviewState, frameIndex: Int): ReviewState {
        if (state.frames.none { it.score.frameIndex == frameIndex }) return state
        val next = if (frameIndex in state.selected) {
            state.selected - frameIndex
        } else {
            state.selected + frameIndex
        }
        return state.copy(selected = next)
    }

    fun selectAll(state: ReviewState): ReviewState =
        state.copy(selected = state.frames.map { it.score.frameIndex }.toSet())

    fun clearSelection(state: ReviewState): ReviewState = state.copy(selected = emptySet())

    /**
     * Keeps exactly the frames whose indices are [indices] and discards the rest.
     *
     * Persisted selection must survive a rotation, so the state is restored from
     * saved indices and filtered against the batch actually on disk — a stale
     * index from a previous batch must not select something.
     */
    fun restore(state: ReviewState, indices: Set<Int>): ReviewState =
        state.copy(
            selected = state.frames.map { it.score.frameIndex }
                .filter { it in indices }
                .toSet(),
        )
}
