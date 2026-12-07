package com.burstpick.camera.analysis

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScorerTest {

    private fun frame(
        index: Int,
        sharpness: Float = 0.8f,
        exposure: Float = 0.8f,
        framing: Float = 0.8f,
        smile: Float? = 0.9f,
        blink: Float? = 1.0f,
        faceCount: Int = 1,
    ) = FrameScore(index, sharpness, exposure, framing, smile, blink, faceCount)

    @Test
    fun `weights normalise to one`() {
        val n = ScoreWeights(4f, 3f, 2f, 1f, 0f).normalised()
        assertEquals(1f, n.total, 1e-5f)
    }

    @Test
    fun `all zero weights fall back to equal`() {
        val n = ScoreWeights(0f, 0f, 0f, 0f, 0f).normalised()
        assertEquals(1f, n.total, 1e-5f)
        assertEquals(0.2f, n.sharpness, 1e-5f)
    }

    @Test
    fun `negative weights are treated as zero`() {
        val n = ScoreWeights(-5f, 1f, 1f, 1f, 1f).normalised()
        assertEquals(0f, n.sharpness, 1e-6f)
        assertEquals(0.25f, n.smile, 1e-5f)
    }

    @Test
    fun `higher sharpness ranks first`() {
        val weights = ScoreWeights.Equal
        val sharp = frame(0, sharpness = 0.95f)
        val blurry = frame(1, sharpness = 0.30f)
        val report = Scorer.rank(listOf(blurry, sharp), weights)
        assertEquals(0, report.bestFrameIndex)
    }

    @Test
    fun `ties break by recency so the newer frame wins`() {
        // Identical metrics: the later capture must be the Best frame.
        val older = frame(3)
        val newer = frame(7)
        val report = Scorer.rank(listOf(newer, older), ScoreWeights.Equal)
        assertEquals(7, report.bestFrameIndex)
    }

    @Test
    fun `top three preselection follows rank order`() {
        val frames = listOf(
            frame(0, sharpness = 0.10f, exposure = 0.1f, framing = 0.1f, smile = 0.1f, blink = 0.1f),
            frame(1, sharpness = 0.90f, exposure = 0.9f, framing = 0.9f, smile = 0.9f, blink = 0.9f),
            frame(2, sharpness = 0.50f, exposure = 0.5f, framing = 0.5f, smile = 0.5f, blink = 0.5f),
            frame(3, sharpness = 0.70f, exposure = 0.7f, framing = 0.7f, smile = 0.7f, blink = 0.7f),
        )
        val report = Scorer.rank(frames, ScoreWeights.Equal)
        assertEquals(listOf(1, 3, 2), report.topThree)
        assertEquals(listOf(0), report.frames.drop(3).map { it.frameIndex })
    }

    @Test
    fun `faceless frame is scored on non face metrics only`() {
        val weights = ScoreWeights.Equal
        val faceless = FrameScore(0, sharpness = 1f, exposure = 1f, framing = 1f, faceCount = 0)
        // All non-face metrics perfect: must still score 1.0, not be dragged
        // down to 0.6 by missing smile/blink.
        assertEquals(1f, faceless.weightedScore(weights), 1e-5f)
    }

    @Test
    fun `face present uses all five weights`() {
        val weights = ScoreWeights.Equal
        val neutral = frame(0, sharpness = 0f, exposure = 0f, framing = 0f, smile = 0f, blink = 0f)
        assertEquals(0f, neutral.weightedScore(weights), 1e-5f)
    }

    @Test
    fun `face meterics only config degrades gracefully without a face`() {
        val faceOnly = ScoreWeights(0f, 0.5f, 0.5f, 0f, 0f)
        val faceless = FrameScore(0, sharpness = 0.5f, exposure = 0.5f, framing = 0.5f, faceCount = 0)
        // Must not divide by zero or produce NaN.
        val score = faceless.weightedScore(faceOnly)
        assertTrue(score.isFinite())
        assertEquals(0.5f, score, 1e-5f)
    }

    @Test
    fun `blurry batch keeps the sharpest frame`() {
        val frames = listOf(
            frame(0, sharpness = 0.10f),
            frame(1, sharpness = 0.25f),
            frame(2, sharpness = 0.05f),
        )
        val kept = Scorer.keepAboveSharpness(frames, minSharpness = 0.30f)
        assertEquals(1, kept.size)
        assertEquals(1, kept.first().frameIndex)
    }

    @Test
    fun `threshold keeps only passing frames`() {
        val frames = listOf(frame(0, sharpness = 0.9f), frame(1, sharpness = 0.1f))
        assertEquals(listOf(0), Scorer.keepAboveSharpness(frames, 0.3f).map { it.frameIndex })
    }

    @Test
    fun `empty batch ranks to an empty report`() {
        val report = Scorer.rank(emptyList(), ScoreWeights.Equal)
        assertTrue(report.frames.isEmpty())
        assertNull(report.bestFrameIndex)
        assertTrue(report.topThree.isEmpty())
    }

    @Test
    fun `report round trips through score_json`() {
        val report = Scorer.rank(listOf(frame(0), frame(1, sharpness = 0.2f)), ScoreWeights.Equal)
        val json = Json.encodeToString(ScoreReport.serializer(), report)
        val back = Json.decodeFromString(ScoreReport.serializer(), json)
        assertEquals(report, back)
    }

    @Test
    fun `faceless frame round trips with null face metrics`() {
        val report = ScoreReport(
            frames = listOf(FrameScore(0, 0.5f, 0.5f, 0.5f, smile = null, blink = null, faceCount = 0)),
            weights = ScoreWeights.Equal,
        )
        val back = Json.decodeFromString(ScoreReport.serializer(), Json.encodeToString(ScoreReport.serializer(), report))
        assertEquals(report, back)
        assertNull(back.frames.first().smile)
    }
}
