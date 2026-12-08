package com.burstpick.camera.analysis

/**
 * Orchestrates the per-frame analysis pipeline (plan.md M4).
 *
 * The plan fixes the order — Sharpness → Exposure → Framing → FaceReader — but
 * the order only matters for cost: a frame that fails the sharpness floor is
 * discarded before the expensive ML Kit pass. This class encodes that, and takes
 * the face detector as a function so it is testable without ML Kit.
 */
object ImageScanner {

    /**
     * Face metrics for one frame, or null when no face was detected.
     *
     * Mirrors the ML Kit `enableClassification` output the plan calls for: a
     * smile probability and a blink (eyes-closed) probability in 0..1.
     */
    data class FaceMetrics(
        val smileProb: Float,
        val blinkProb: Float,
        val faceCount: Int,
    )

    /**
     * Analyses one frame.
     *
     * @param gray grayscale pixels, 0..255
     * @param faceDetector expensive: only invoked when the frame passes the
     *   sharpness floor, which is what makes a 15-frame burst affordable.
     * @param minSharpness frames below this skip face detection and score 0 face
     *   metrics, matching "frames below are discarded early"
     */
    fun scan(
        frameIndex: Int,
        gray: IntArray,
        width: Int,
        height: Int,
        minSharpness: Float,
        faceDetector: (IntArray, Int, Int) -> FaceMetrics? = { _, _, _ -> null },
    ): FrameScore {
        val sharpness = Sharpness.score(gray, width, height)
        val exposure = Exposure.score(gray, width, height)
        val framing = Framing.score(gray, width, height)

        // Cheap metrics are always reported; the expensive one is gated. A
        // frame below the floor is not discarded outright — it still appears in
        // the review grid as a low-ranked candidate, which the user can see.
        val face = if (sharpness >= minSharpness) faceDetector(gray, width, height) else null

        return FrameScore(
            frameIndex = frameIndex,
            sharpness = sharpness,
            exposure = exposure,
            framing = framing,
            smile = face?.smileProb,
            blink = face?.blinkProb,
            faceCount = face?.faceCount ?: 0,
        )
    }

    /**
     * Analyses a whole batch, preserving frame order as input order.
     *
     * Ranking is [Scorer]'s job, so this deliberately does not sort: the caller
     * needs the original order to map scores back to files on disk.
     */
    fun scanBatch(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        minSharpness: Float,
        faceDetector: (IntArray, Int, Int) -> FaceMetrics? = { _, _, _ -> null },
    ): List<FrameScore> = frames.mapIndexed { index, gray ->
        scan(index, gray, width, height, minSharpness, faceDetector)
    }
}
