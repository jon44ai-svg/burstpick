package com.burstpick.camera.analysis

import kotlinx.serialization.Serializable

/**
 * Weights applied when combining per-frame metrics into a single ranking score.
 *
 * Plan.md §4.3 defines this as a `@Serializable` DTO so it round-trips through
 * `score.json` and the dev-mode settings blob (M6) without a separate mapper.
 */
@Serializable
data class ScoreWeights(
    val sharpness: Float = 0.25f,
    val smile: Float = 0.20f,
    val blink: Float = 0.15f,
    val exposure: Float = 0.20f,
    val framing: Float = 0.20f,
) {
    val total: Float get() = sharpness + smile + blink + exposure + framing

    /**
     * Rescales the weights so they sum to 1.0.
     *
     * Dev mode lets a user type arbitrary weights, including all zeros or
     * negatives; an unnormalised sum would make the ranking arbitrary, and a
     * zero sum would divide by zero. Falls back to equal weights.
     */
    fun normalised(): ScoreWeights {
        val positive = listOf(sharpness, smile, blink, exposure, framing).map { it.coerceAtLeast(0f) }
        val sum = positive.sum()
        if (sum <= 0f) {
            return ScoreWeights(0.2f, 0.2f, 0.2f, 0.2f, 0.2f)
        }
        return ScoreWeights(
            sharpness = positive[0] / sum,
            smile = positive[1] / sum,
            blink = positive[2] / sum,
            exposure = positive[3] / sum,
            framing = positive[4] / sum,
        )
    }

    companion object {
        val Equal = ScoreWeights(0.2f, 0.2f, 0.2f, 0.2f, 0.2f)
    }
}

/**
 * Per-frame metric scores, each normalised to 0..1.
 *
 * [faceCount] is carried so the UI can label a frame "no face" instead of
 * implying the smile/blink numbers mean something they do not — plan.md M4
 * requires face absence to degrade to non-face metrics without exception.
 */
@Serializable
data class FrameScore(
    val frameIndex: Int,
    val sharpness: Float,
    val exposure: Float,
    val framing: Float,
    val smile: Float? = null,
    val blink: Float? = null,
    val faceCount: Int = 0,
) {
    /** True when face-derived metrics were unavailable for this frame. */
    val hasFace: Boolean get() = faceCount > 0 && smile != null && blink != null

    /**
     * Weighted aggregate. Face metrics are dropped when absent and the
     * remaining weights renormalised, so a faceless frame is not scored as if
     * it had a perfectly neutral face.
     */
    fun weightedScore(weights: ScoreWeights): Float {
        val w = weights.normalised()
        return if (hasFace) {
            sharpness * w.sharpness +
                exposure * w.exposure +
                framing * w.framing +
                smile!! * w.smile +
                blink!! * w.blink
        } else {
            val faceWeight = w.smile + w.blink
            if (faceWeight >= 1f) {
                // Degenerate config: only face weights set, and no face here.
                (sharpness + exposure + framing) / 3f
            } else {
                val scale = 1f / (1f - faceWeight)
                (sharpness * w.sharpness + exposure * w.exposure + framing * w.framing) * scale
            }
        }
    }
}

/**
 * A ranked batch: the plan's `score.json` sidecar (plan.md §4.1).
 *
 * [frames] is stored in rank order so the review UI (M5) can render it without
 * re-sorting, and [bestFrameIndex] is the **Best** badge target.
 */
@Serializable
data class ScoreReport(
    val frames: List<FrameScore>,
    val weights: ScoreWeights,
) {
    val bestFrameIndex: Int? get() = frames.firstOrNull()?.frameIndex
    val topThree: List<Int> get() = frames.take(3).map { it.frameIndex }
}
