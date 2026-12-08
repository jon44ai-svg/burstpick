package com.burstpick.camera.data

import com.burstpick.camera.analysis.FrameScore
import com.burstpick.camera.analysis.ScoreReport
import com.burstpick.camera.analysis.ScoreWeights
import com.burstpick.camera.camera.BurstEffect
import com.burstpick.camera.camera.BurstState
import com.burstpick.camera.camera.BurstStateMachine
import com.burstpick.camera.camera.CameraCapabilitiesState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M7 hardening: the edge cases plan.md M7 explicitly lists.
 *
 * Each test encodes a failure mode the plan says must degrade gracefully rather
 * than crash — storage full, cancel, no camera, hostile persisted data.
 */
class HardeningTest {

    private fun start(frames: Int = 10) = BurstStateMachine.start("batch_1", frames).state

    private fun capture(state: BurstState, times: Int): BurstState {
        var s = state
        repeat(times) { s = BurstStateMachine.frameCaptured(s).state }
        return s
    }

    // ---- Storage full (plan.md M7) ---------------------------------------

    @Test
    fun `storage failure discards the batch instead of keeping a partial`() {
        // "storage-full burst fails gracefully with user-visible message"
        val running = capture(start(15), 6)
        val failed = BurstStateMachine.fail(running, "No space left on device")
        val state = failed.state as BurstState.Failed
        assertEquals("must not keep a partial", BurstEffect.DeleteBatchDir("batch_1"), failed.effect)
        assertTrue("reason must be user-visible", state.reason.contains("space"))
    }

    @Test
    fun `cancel with zero frames leaves nothing on disk`() {
        val cancelled = BurstStateMachine.cancel(start(10))
        assertEquals(BurstEffect.DeleteBatchDir("batch_1"), cancelled.effect)
        assertFalse((cancelled.state as BurstState.Cancelled).keepPartial)
    }

    @Test
    fun `cancel after frames keeps what is usable`() {
        val cancelled = BurstStateMachine.cancel(capture(start(10), 3))
        assertEquals(BurstEffect.FinaliseBatch("batch_1", 3), cancelled.effect)
        assertTrue((cancelled.state as BurstState.Cancelled).keepPartial)
    }

    @Test
    fun `failure before any frame still reports a reason`() {
        val failed = BurstStateMachine.fail(BurstState.Idle, "camera unavailable")
        assertTrue((failed.state as BurstState.Failed).reason.isNotBlank())
    }

    // ---- No-camera / permission denial (plan.md M7) ----------------------

    @Test
    fun `unsupported capabilities disable controls instead of throwing`() {
        val caps = CameraCapabilitiesState.Unsupported
        assertFalse(caps.hdrSupported)
        assertEquals("slider must be disabled, not inverted", caps.minZoom, caps.maxZoom)
        assertEquals("no unreachable chips", listOf(1f), caps.quickZoomChips)
    }

    @Test
    fun `clamping a zoom on an unsupported camera is total`() {
        val caps = CameraCapabilitiesState.Unsupported
        listOf(-5f, 0f, 0.5f, 1f, 100f, Float.NaN, Float.POSITIVE_INFINITY).forEach { z ->
            val clamped = caps.clampZoom(z)
            assertTrue("clampZoom($z) = $clamped must be finite", clamped.isFinite())
            assertEquals(1f, clamped, 1e-3f)
        }
    }

    // ---- Round-trip integrity (plan.md M4/M6) ----------------------------

    @Test
    fun `score json survives frames with null face metrics`() {
        val report = ScoreReport(
            frames = listOf(
                FrameScore(0, 0.9f, 0.9f, 0.9f, null, null, 0),
                FrameScore(1, 0.5f, 0.5f, 0.5f, 0.7f, 0.1f, 1),
            ),
            weights = ScoreWeights.Equal,
        )
        val json = Json.encodeToString(ScoreReport.serializer(), report)
        assertEquals(report, Json.decodeFromString(ScoreReport.serializer(), json))
    }

    @Test
    fun `settings with every field at a boundary still round trips`() {
        val extreme = BurstSettings(
            frameCount = 5,
            interFrameDelayMs = BurstSettings.MAX_DELAY_MS,
            sharpnessWeight = 1f,
            smileWeight = 1f,
            blinkWeight = 1f,
            exposureWeight = 1f,
            framingWeight = 1f,
            minSharpness = 100f,
            minSmileProb = 1f,
            maxBlinkProb = 0f,
            devModeEnabled = false,
        )
        val back = BurstSettingsCodec.decode(BurstSettingsCodec.encode(extreme)).settings!!
        assertEquals(extreme.normalisedWeights().total, back.normalisedWeights().total, 1e-4f)
        assertTrue(back.minSharpness in 0f..100f)
    }

    // ---- Filename safety (path traversal) --------------------------------

    @Test
    fun `hostile batch id cannot escape the cache directory`() {
        // score.json is re-read on a later launch, so a tampered value must not
        // be able to traverse out of cacheDir.
        listOf("../../etc/passwd", "..", "a/b/c", "batch/../../x").forEach { hostile ->
            val name = MediaNaming.savedFileName(hostile, 0)
            assertFalse("path separator leaked: $name", name.contains("/"))
            assertFalse("dot-dot leaked: $name", name.contains(".."))
        }
    }

    @Test
    fun `negative frame index does not produce a weird filename`() {
        assertEquals("frame_000.jpg", MediaNaming.frameFileName(-5))
    }
}
