package com.burstpick.camera.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageScannerTest {

    private fun flat(size: Int = 24, value: Int = 128) = IntArray(size * size) { value }

    private fun checkerboard(size: Int = 24): IntArray =
        IntArray(size * size) { i -> if ((i / size + i % size) % 2 == 0) 0 else 255 }

    @Test
    fun `scan reports all three cheap metrics`() {
        val score = ImageScanner.scan(0, checkerboard(), 24, 24, minSharpness = 0f)
        assertEquals(0, score.frameIndex)
        assertTrue(score.sharpness > 0f)
        assertTrue(score.exposure in 0f..1f)
        assertTrue(score.framing in 0f..1f)
    }

    @Test
    fun `face detector is skipped below the sharpness floor`() {
        // The whole point of the floor: a blurry frame must not pay for ML Kit.
        var detectorCalls = 0
        ImageScanner.scan(
            frameIndex = 0,
            gray = flat(), // sharpness 0
            width = 24,
            height = 24,
            minSharpness = 0.5f,
            faceDetector = { _, _, _ -> detectorCalls++; ImageScanner.FaceMetrics(0.9f, 0f, 1) },
        )
        assertEquals("detector must not run on a frame below the floor", 0, detectorCalls)
    }

    @Test
    fun `face detector runs above the sharpness floor`() {
        var detectorCalls = 0
        val score = ImageScanner.scan(
            frameIndex = 0,
            gray = checkerboard(),
            width = 24,
            height = 24,
            minSharpness = 0.1f,
            faceDetector = { _, _, _ -> detectorCalls++; ImageScanner.FaceMetrics(0.9f, 0.01f, 1) },
        )
        assertEquals(1, detectorCalls)
        assertEquals(0.9f, score.smile)
        assertEquals(0.01f, score.blink)
        assertEquals(1, score.faceCount)
        assertTrue(score.hasFace)
    }

    @Test
    fun `no face degrades to null face metrics without exception`() {
        // plan.md M4: "face absence (zero faces) degrades to non-face metrics
        // without exception".
        val score = ImageScanner.scan(
            frameIndex = 0,
            gray = checkerboard(),
            width = 24,
            height = 24,
            minSharpness = 0f,
            faceDetector = { _, _, _ -> null },
        )
        assertNull(score.smile)
        assertNull(score.blink)
        assertEquals(0, score.faceCount)
        assertTrue(!score.hasFace)
        // The weighted score must still be computable from the cheap metrics.
        assertTrue(score.weightedScore(ScoreWeights.Equal) in 0f..1f)
    }

    @Test
    fun `batch scan preserves input order and indexes`() {
        val frames = listOf(flat(), checkerboard(), flat())
        val scores = ImageScanner.scanBatch(frames, 24, 24, minSharpness = 0f)
        assertEquals(listOf(0, 1, 2), scores.map { it.frameIndex })
        // Frame 1 is the textured one, so it must out-score the flat frames.
        assertTrue(scores[1].sharpness > scores[0].sharpness)
        assertTrue(scores[1].sharpness > scores[2].sharpness)
    }

    @Test
    fun `empty batch scans to empty`() {
        assertTrue(ImageScanner.scanBatch(emptyList(), 24, 24, 0f).isEmpty())
    }

    @Test
    fun `degenerate frame does not throw`() {
        val score = ImageScanner.scan(0, IntArray(0), 0, 0, minSharpness = 0f)
        assertEquals(0f, score.sharpness, 1e-6f)
        assertEquals(0f, score.exposure, 1e-6f)
        assertEquals(0f, score.framing, 1e-6f)
    }
}
