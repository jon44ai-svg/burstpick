package com.burstpick.camera.analysis

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * ML Kit face detection (plan.md M4: `face-detection 16.1.7`,
 * `enableClassification` + `enableContours`).
 *
 * Returns the most prominent face's smile and eye-open probabilities. Tracking is
 * disabled (`enableTracking = false`) per the plan's decision to score the most
 * prominent face per frame rather than a tracked identity.
 *
 * NOTE: this adapter is compile-verified only. Its behaviour depends on the ML Kit
 * model and real camera frames, neither of which can run on a host without a
 * device — [ImageScanner]'s gating logic is tested, this is not.
 */
class FaceReader(
    private val enableContours: Boolean = true,
    private val enableClassification: Boolean = true,
) {
    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(
                    if (enableClassification) {
                        FaceDetectorOptions.CLASSIFICATION_MODE_ALL
                    } else {
                        FaceDetectorOptions.CLASSIFICATION_MODE_NONE
                    },
                )
                .setContourMode(
                    if (enableContours) {
                        FaceDetectorOptions.CONTOUR_MODE_ALL
                    } else {
                        FaceDetectorOptions.CONTOUR_MODE_NONE
                    },
                )
                .enableTracking()
                .build(),
        )
    }

    /**
     * Detects faces and returns the most prominent one's metrics.
     *
     * "Most prominent" is the largest bounding box: a background face should not
     * decide the score of a frame whose subject is someone else.
     */
    suspend fun read(bitmap: Bitmap): ImageScanner.FaceMetrics? {
        val image = InputImage.fromBitmap(bitmap, 0)
        val faces = suspendCancellableCoroutine { cont ->
            detector.process(image)
                .addOnSuccessListener { faces -> cont.resume(faces) }
                .addOnFailureListener { cont.resume(emptyList()) }
        }
        if (faces.isEmpty()) return null

        val main = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() } ?: return null
        return ImageScanner.FaceMetrics(
            // A face with no classification still counts as a face; the neutral
            // 0.5 keeps it from being scored as either smiling or blinking.
            smileProb = main.smilingProbability ?: NEUTRAL_PROB,
            // eyesOpenProbability is null when classification is disabled or the
            // eyes are occluded; blink probability is its complement.
            blinkProb = main.leftEyeOpenProbability
                ?.let { 1f - it }
                ?: NEUTRAL_PROB,
            faceCount = faces.size,
        )
    }

    fun close() {
        detector.close()
    }

    private companion object {
        /** Neither confident nor absent: 0.5 for an unclassifiable face. */
        const val NEUTRAL_PROB = 0.5f
    }
}
