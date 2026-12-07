package com.burstpick.camera.analysis

/**
 * Ranking logic for a captured batch (plan.md M4/M5).
 *
 * Kept pure and separate from [ScoreModel] so the tie-breaking rule — which the
 * plan pins as "sorted by score, ties by recency" — is unit-testable without a
 * camera, a device, or ML Kit.
 */
object Scorer {

    /**
     * Ranks [frames] highest-score first, breaking ties by **recency**
     * (plan.md M5: "ties by recency").
     *
     * Recency is the higher frame index: frames are captured in order, so index
     * N is newer than index N-1. Returning [ScoreReport] means the review UI
     * renders the list as-is and cannot disagree with the ranking the badges
     * were derived from.
     */
    fun rank(frames: List<FrameScore>, weights: ScoreWeights): ScoreReport {
        val ordered = frames.sortedWith(
            compareByDescending<FrameScore> { it.weightedScore(weights) }
                .thenByDescending { it.frameIndex },
        )
        return ScoreReport(frames = ordered, weights = weights)
    }

    /**
     * Frames below [minSharpness] are dropped before ranking, matching the plan's
     * "frames below are discarded early" threshold. A batch where *everything*
     * is blurry keeps the single sharpest frame rather than returning nothing,
     * because an empty review screen is a worse outcome than a poor suggestion.
     */
    fun keepAboveSharpness(frames: List<FrameScore>, minSharpness: Float): List<FrameScore> {
        val kept = frames.filter { it.sharpness >= minSharpness }
        if (kept.isNotEmpty()) return kept
        val sharpest = frames.maxByOrNull { it.sharpness }
        return if (sharpest == null) emptyList() else listOf(sharpest)
    }
}
