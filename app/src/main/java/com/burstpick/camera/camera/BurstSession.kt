package com.burstpick.camera.camera

import com.burstpick.camera.analysis.BatchAnalyzer
import com.burstpick.camera.analysis.ScoreWeights
import com.burstpick.camera.data.BurstSettings
import com.burstpick.camera.data.MediaNaming
import kotlinx.coroutines.delay
import java.io.File

/**
 * Drives one burst from shutter press to a ranked review payload (plan.md M3→M5).
 *
 * Deliberately free of CameraX: it takes a `capture` function that writes one
 * frame and returns its grayscale pixels. That keeps the timing, counting, cancel
 * and failure rules testable with a fake camera, and means the real device path
 * and the test path run *the same* orchestration code rather than two similar
 * copies.
 */
class BurstSession(
    private val cacheDir: File,
    private val settings: BurstSettings,
    private val faceDetector: (IntArray, Int, Int) -> com.burstpick.camera.analysis.ImageScanner.FaceMetrics? =
        { _, _, _ -> null },
    /**
     * Decodes a frame from disk back to grayscale. Injected so this class stays
     * pure Kotlin and testable on the JVM; the device build supplies
     * [FrameReader::readGray].
     */
    private val frameReader: (File) -> IntArray? = { null },
    private val onProgress: (BurstState) -> Unit = {},
) {

    /** Outcome of a completed burst. */
    data class Outcome(
        val batchId: String,
        val state: BurstState,
        /** Ranked frames ready for the review screen. */
        val analysis: BatchAnalyzer.Result?,
        /** Frames captured but not persisted or never delivered. */
        val capturedCount: Int,
    ) {
        val isUsable: Boolean get() = analysis != null && analysis.report.frames.isNotEmpty()
    }

    private var batchDir: File? = null
    private var sequence = 0
    private var frameIndex = 0
    private var state: BurstState = BurstState.Idle

    /** Dimensions of the most recent frame, reused by the cancel-partial path. */
    private var pendingWidth = 0
    private var pendingHeight = 0

    /** Path of the batch on disk once [run] has started. */
    val activeBatchDir: File? get() = batchDir

    /** Current machine state; mirrors what [onProgress] has been told. */
    val currentState: BurstState get() = state

    /**
     * Runs a burst of [frameCount] frames at [interFrameDelayMs] spacing.
     *
     * @param capture writes frame [Int] to the given file and returns its
     *   downsampled grayscale pixels, or null when the capture failed.
     * @param nowMs injected clock so batch ids are deterministic in tests.
     */
    suspend fun run(
        frameCount: Int,
        interFrameDelayMs: Int,
        nowMs: Long = System.currentTimeMillis(),
        capture: suspend (frameIndex: Int, target: File) -> Frame?,
    ): Outcome {
        val batchId = MediaNaming.batchDirectoryName(nowMs, sequence++)
        val started = BurstStateMachine.start(batchId, frameCount)
        state = started.state
        onProgress(state)

        // A rejected size (dev-mode value outside 5/10/15) is a hard failure: no
        // directory is created and nothing is captured.
        if (state !is BurstState.Capturing) {
            return Outcome(batchId, state, analysis = null, capturedCount = 0)
        }

        val dir = File(cacheDir, batchId)
        if (!dir.mkdirs() && !dir.isDirectory) {
            val failed = BurstStateMachine.fail(state, "Cannot create batch directory")
            state = failed.state
            onProgress(state)
            return Outcome(batchId, state, analysis = null, capturedCount = 0)
        }
        batchDir = dir

        val grays = mutableListOf<IntArray>()
        var analysisWidth = 0
        var analysisHeight = 0

        for (i in 0 until frameCount) {
            // Space the frames: the plan's 3–5 fps band is realised by sleeping
            // between captures, since CameraX has no native burst interval.
            if (i > 0) delay(interFrameDelayMs.toLong())

            val target = File(dir, MediaNaming.frameFileName(i))
            val frame = capture(i, target)

            if (frame == null) {
                // A failed capture ends the burst: continuing would produce a
                // batch whose frame count disagrees with what the UI promised.
                target.delete()
                val failed = BurstStateMachine.fail(state, "Frame $i failed to capture")
                state = failed.state
                onProgress(state)
                dir.deleteRecursively()
                batchDir = null
                return Outcome(batchId, state, analysis = null, capturedCount = i)
            }

            frameIndex = i + 1
            grays += frame.gray
            analysisWidth = frame.width
            analysisHeight = frame.height
            pendingWidth = frame.width
            pendingHeight = frame.height

            val transition = BurstStateMachine.frameCaptured(state)
            state = transition.state
            onProgress(state)
        }

        if (state is BurstState.Capturing) {
            // Defensive: the loop should have completed the machine exactly.
            state = BurstState.Complete(batchId, frameIndex)
        }

        // Frames on disk but unusable pixels (0x0) still produce a report with
        // zero metrics rather than throwing; the review screen can show it.
        val analysis = BatchAnalyzer.analyze(
            batchDir = dir,
            frames = grays,
            width = analysisWidth,
            height = analysisHeight,
            weights = settings.normalisedWeights(),
            minSharpness = settings.minSharpness,
            faceDetector = faceDetector,
        )

        return Outcome(batchId, state, analysis, frameIndex)
    }

    /**
     * Cancels a running burst.
     *
     * Keeps a usable partial when at least one frame landed, otherwise deletes the
     * directory — the plan's "cancel leaves a valid partial or none".
     */
    fun cancel(): Outcome {
        val transition = BurstStateMachine.cancel(state)
        state = transition.state
        onProgress(state)

        val dir = batchDir
        val cancelled = state as? BurstState.Cancelled
        if (dir == null || cancelled == null) {
            return Outcome((cancelled?.batchId ?: ""), state, analysis = null, frameIndex)
        }

        if (!cancelled.keepPartial) {
            dir.deleteRecursively()
            batchDir = null
            return Outcome(cancelled.batchId, state, analysis = null, 0)
        }

        // Partial kept: analyse the frames that actually exist so the user can
        // still review what they got.
        val existing = (0 until cancelled.captured)
            .map { File(dir, MediaNaming.frameFileName(it)) }
            .filter { it.isFile }
        if (existing.isEmpty()) {
            dir.deleteRecursively()
            batchDir = null
            return Outcome(cancelled.batchId, state, analysis = null, 0)
        }

        // Grayscale must be re-derived from disk, since the in-flight frames were
        // never handed back after the cancel.
        val grays = existing.mapNotNull { frameReader(it) }
        val dims = dimensionsOf(grays, cancelled.captured)
        val analysis = BatchAnalyzer.analyze(
            batchDir = dir,
            frames = grays,
            width = dims.first,
            height = dims.second,
            weights = settings.normalisedWeights(),
            minSharpness = settings.minSharpness,
            faceDetector = faceDetector,
        )
        return Outcome(cancelled.batchId, state, analysis, existing.size)
    }

    /**
     * Dimensions for a partial batch.
     *
     * The injected reader returns only pixels, so the side is recovered from the
     * pixel count assuming a square-ish sampling grid; the exact values only feed
     * the thirds geometry, which is scale-invariant.
     */
    private fun dimensionsOf(grays: List<IntArray>, captured: Int): Pair<Int, Int> {
        val first = grays.firstOrNull() ?: return 0 to 0
        if (pendingWidth > 0 && pendingHeight > 0) return pendingWidth to pendingHeight
        val side = kotlin.math.sqrt(first.size.toDouble()).toInt()
        return side to side
    }

    /** Discards the batch entirely, used when the user rejects every frame. */
    fun discard() {
        batchDir?.deleteRecursively()
        batchDir = null
        state = BurstState.Idle
        onProgress(state)
    }

    /** One captured frame's analysis input. */
    data class Frame(
        val gray: IntArray,
        val width: Int,
        val height: Int,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Frame) return false
            return width == other.width && height == other.height && gray.contentEquals(other.gray)
        }

        override fun hashCode(): Int = 31 * (31 * gray.contentHashCode() + width) + height
    }
}

/** Minimal JPEG → grayscale reader used only for the cancel-partial path. */
object FrameReader {

    /**
     * Decodes [file] and returns downsampled grayscale, or null when unreadable.
     *
     * Uses `inSampleSize` rather than decoding full resolution then shrinking, so
     * reading a 15-frame partial does not allocate 15 × 48 MB bitmaps.
     */
    fun readGray(file: File, maxPixels: Int = 250_000): IntArray? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while ((bounds.outWidth / sample) * (bounds.outHeight / sample) > maxPixels) sample *= 2

        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val gray = com.burstpick.camera.analysis.Grayscale.fromArgb(pixels, bitmap.width, bitmap.height)
        bitmap.recycle()
        return gray
    }

    /** Width/height of the decoded image, honouring the same sampling rule. */
    fun dimensions(file: File, maxPixels: Int = 250_000): Pair<Int, Int>? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while ((bounds.outWidth / sample) * (bounds.outHeight / sample) > maxPixels) sample *= 2
        return (bounds.outWidth / sample) to (bounds.outHeight / sample)
    }
}
