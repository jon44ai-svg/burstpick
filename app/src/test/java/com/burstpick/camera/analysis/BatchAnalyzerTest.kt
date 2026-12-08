package com.burstpick.camera.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BatchAnalyzerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val w = 24
    private val h = 24

    private fun flat(value: Int = 128) = IntArray(w * h) { value }

    private fun checkerboard() = IntArray(w * h) { i -> if ((i / w + i % w) % 2 == 0) 0 else 255 }

    private fun dir(): java.io.File = temp.newFolder("batch_1")

    @Test
    fun `analysis ranks the sharpest frame first`() {
        val frames = listOf(flat(), checkerboard(), flat())
        val result = BatchAnalyzer.analyze(
            batchDir = dir(),
            frames = frames,
            width = w,
            height = h,
            weights = ScoreWeights.Equal,
            minSharpness = 0f,
        )
        assertEquals("the textured frame must rank first", 1, result.report.bestFrameIndex)
        assertEquals(3, result.report.frames.size)
    }

    @Test
    fun `ranked paths align with the ranked frames`() {
        // Review renders rank order; a mismatch here would save the wrong file.
        val result = BatchAnalyzer.analyze(
            dir(), listOf(flat(), checkerboard(), flat()), w, h, ScoreWeights.Equal, 0f,
        )
        assertEquals(3, result.rankedPaths.size)
        result.rankedPaths.forEachIndexed { rank, path ->
            val index = result.report.frames[rank].frameIndex
            assertTrue(
                "rank $rank path '$path' should belong to frame $index",
                path.endsWith("frame_${index.toString().padStart(3, '0')}.jpg"),
            )
        }
    }

    @Test
    fun `sidecar is written and reads back identically`() {
        val batch = dir()
        val frames = listOf(flat(), checkerboard())
        val result = BatchAnalyzer.analyze(batch, frames, w, h, ScoreWeights.Equal, 0f)
        assertTrue("sidecar should have been written", result.scoreJsonWritten)

        val back = BatchAnalyzer.readSidecar(batch)
        assertNotNull(back)
        assertEquals(result.report, back)
    }

    @Test
    fun `missing sidecar reads as null`() {
        assertNull(BatchAnalyzer.readSidecar(dir()))
    }

    @Test
    fun `corrupt sidecar reads as null instead of throwing`() {
        // A truncated score.json must not brick the review screen on relaunch.
        val batch = dir()
        java.io.File(batch, BatchAnalyzer.SCORE_FILE).writeText("{not json")
        assertNull(BatchAnalyzer.readSidecar(batch))
    }

    @Test
    fun `write to a non-directory reports failure rather than throwing`() {
        val fake = java.io.File(temp.root, "not_a_dir")
        fake.writeText("x")
        assertTrue(!BatchAnalyzer.writeSidecar(fake, ScoreReport(emptyList(), ScoreWeights.Equal)))
    }

    @Test
    fun `blurry frames below the floor are dropped from ranking`() {
        val frames = listOf(flat(), flat(), checkerboard())
        val result = BatchAnalyzer.analyze(dir(), frames, w, h, ScoreWeights.Equal, minSharpness = 1f)
        assertTrue("flat frames should be dropped", result.droppedCount >= 1)
        assertEquals(1, result.report.frames.size)
        assertEquals(2, result.report.bestFrameIndex)
    }

    @Test
    fun `an entirely blurry batch still yields the sharpest frame`() {
        // An empty review screen is worse than a poor suggestion.
        val result = BatchAnalyzer.analyze(
            dir(), listOf(flat(100), flat(101), flat(102)), w, h, ScoreWeights.Equal, minSharpness = 99f,
        )
        assertEquals(1, result.report.frames.size)
    }

    @Test
    fun `face detector is consulted only for frames above the floor`() {
        var calls = 0
        // Floor of 0.5, not 1.0: `score` is v/(v+K), which approaches but never
        // reaches 1.0, so a 1.0 floor would reject even a perfect checkerboard.
        BatchAnalyzer.analyze(
            dir(),
            listOf(flat(), checkerboard()),
            w, h, ScoreWeights.Equal,
            minSharpness = 0.5f,
            faceDetector = { _, _, _ -> calls++; ImageScanner.FaceMetrics(0.8f, 0.1f, 1) },
        )
        assertEquals("only the sharp frame may pay for ML Kit", 1, calls)
    }

    @Test
    fun `empty batch produces an empty report and writes nothing`() {
        val result = BatchAnalyzer.analyze(dir(), emptyList(), w, h, ScoreWeights.Equal, 0f)
        assertTrue(result.report.frames.isEmpty())
        assertNull(result.report.bestFrameIndex)
        assertTrue(result.rankedPaths.isEmpty())
    }
}
