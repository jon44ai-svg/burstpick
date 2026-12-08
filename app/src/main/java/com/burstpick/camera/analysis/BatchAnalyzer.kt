package com.burstpick.camera.analysis

import kotlinx.serialization.json.Json
import java.io.File

/**
 * Analyses a batch directory end to end (plan.md M4 → M5 handoff).
 *
 * The camera side only has to hand over grayscale frames in capture order; this
 * turns them into a ranked [ScoreReport], writes the `score.json` sidecar the
 * plan calls for, and returns the same report the review screen renders.
 *
 * Pure apart from the file write, so the whole pipeline is exercised in unit
 * tests against a temporary directory — the ML Kit face detector is injected as
 * a function so tests do not need a model.
 */
object BatchAnalyzer {

    /** Result of a full batch analysis. */
    data class Result(
        val report: ScoreReport,
        /** Paths in rank order, index-aligned with `report.frames`. */
        val rankedPaths: List<String>,
        /** Frames dropped by the sharpness floor before ranking. */
        val droppedCount: Int,
        /** True when the sidecar was written. */
        val scoreJsonWritten: Boolean,
    )

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = false
        encodeDefaults = true
    }

    /**
     * Analyses [frames] (grayscale, capture order) and writes `score.json`.
     *
     * @param faces ML Kit face detection, injected; returns null per frame when no
     *   face is found. Called only for frames above the sharpness floor.
     * @param maxPixels downsample budget, so a 12 MP burst does not stall.
     */
    fun analyze(
        batchDir: File,
        frames: List<IntArray>,
        width: Int,
        height: Int,
        weights: ScoreWeights,
        minSharpness: Float,
        faceDetector: (IntArray, Int, Int) -> ImageScanner.FaceMetrics? = { _, _, _ -> null },
        writeSidecar: Boolean = true,
    ): Result {
        val scores = frames.mapIndexed { index, gray ->
            ImageScanner.scan(
                frameIndex = index,
                gray = gray,
                width = width,
                height = height,
                minSharpness = minSharpness,
                faceDetector = faceDetector,
            )
        }

        val kept = Scorer.keepAboveSharpness(scores, minSharpness)
        val dropped = scores.size - kept.size
        val report = Scorer.rank(kept, weights)

        // Paths follow capture order; ranking reorders indices, so map back
        // through the original index rather than assuming position.
        val rankedPaths = report.frames.map { score ->
            File(batchDir, com.burstpick.camera.data.MediaNaming.frameFileName(score.frameIndex))
                .absolutePath
        }

        val written = if (writeSidecar) {
            runCatching { writeSidecar(batchDir, report) }.getOrDefault(false)
        } else {
            false
        }

        return Result(
            report = report,
            rankedPaths = rankedPaths,
            droppedCount = dropped,
            scoreJsonWritten = written,
        )
    }

    /** Writes `score.json` atomically enough that a partial file is never left. */
    fun writeSidecar(batchDir: File, report: ScoreReport): Boolean {
        if (!batchDir.isDirectory) return false
        val target = File(batchDir, SCORE_FILE)
        val tmp = File(batchDir, "$SCORE_FILE.tmp")
        return try {
            tmp.writeText(json.encodeToString(ScoreReport.serializer(), report))
            // Rename over the target so a crash mid-write cannot leave a
            // truncated score.json that the next launch would fail to parse.
            tmp.renameTo(target) || run {
                target.delete()
                tmp.renameTo(target)
            }
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }

    /** Reads the sidecar, or null when absent/corrupt. */
    fun readSidecar(batchDir: File): ScoreReport? {
        val file = File(batchDir, SCORE_FILE)
        if (!file.isFile) return null
        return try {
            json.decodeFromString(ScoreReport.serializer(), file.readText())
        } catch (e: Exception) {
            null
        }
    }

    const val SCORE_FILE = "score.json"
}
