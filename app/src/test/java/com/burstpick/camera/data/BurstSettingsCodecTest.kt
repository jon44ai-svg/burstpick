package com.burstpick.camera.data

import com.burstpick.camera.analysis.ScoreWeights
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dev-mode settings codec (plan.md M6).
 *
 * The exit criterion is exact: "Export -> device A -> import on device B
 * restores every setting byte-for-byte; corrupt JSON file rejected with a
 * readable error and current settings untouched."
 */
class BurstSettingsCodecTest {

    private fun full() = BurstSettings(
        frameCount = 15,
        interFrameDelayMs = 210,
        sharpnessWeight = 0.30f,
        smileWeight = 0.10f,
        blinkWeight = 0.05f,
        exposureWeight = 0.25f,
        framingWeight = 0.30f,
        minSharpness = 42f,
        minSmileProb = 0.7f,
        maxBlinkProb = 0.15f,
        devModeEnabled = true,
    )

    @Test
    fun `round trip preserves every field exactly`() {
        // Not approximately: the exit criterion is byte-for-byte equality.
        val original = full()
        val restored = BurstSettingsCodec.decode(BurstSettingsCodec.encode(original)).settings
        assertEquals(original, restored)
    }

    @Test
    fun `defaults round trip`() {
        assertEquals(
            BurstSettings(),
            BurstSettingsCodec.decode(BurstSettingsCodec.encode(BurstSettings())).settings,
        )
    }

    @Test
    fun `decoding garbage returns a readable failure not an exception`() {
        val result = BurstSettingsCodec.decode("this is not json")
        assertNull("must not produce settings", result.settings)
        assertNotNull("must explain what went wrong", result.error)
        assertTrue(result.error!!.isNotBlank())
    }

    @Test
    fun `decoding a truncated blob returns a failure`() {
        val half = BurstSettingsCodec.encode(full()).take(40)
        val result = BurstSettingsCodec.decode(half)
        assertNull(result.settings)
        assertNotNull(result.error)
    }

    @Test
    fun `decoding valid json of the wrong shape returns a failure`() {
        val result = BurstSettingsCodec.decode("""{"unrelated": true}""")
        assertNull(result.settings)
        assertNotNull(result.error)
    }

    @Test
    fun `empty input returns a failure`() {
        val result = BurstSettingsCodec.decode("")
        assertNull(result.settings)
        assertNotNull(result.error)
    }

    @Test
    fun `imported settings are clamped to the product ranges`() {
        // Dev mode is user-editable: a hand-edited file must not be able to set
        // a 400-frame burst or a 120 fps capture rate.
        val absurd = full().copy(frameCount = 400, interFrameDelayMs = 1, minSharpness = -50f, minSmileProb = 9f)
        val restored = BurstSettingsCodec.decode(BurstSettingsCodec.encode(absurd)).settings!!
        assertTrue("frameCount ${restored.frameCount}", restored.frameCount in listOf(5, 10, 15))
        assertTrue("delay ${restored.interFrameDelayMs}", restored.interFrameDelayMs in 200..333)
        assertTrue("minSharpness ${restored.minSharpness}", restored.minSharpness in 0f..100f)
        assertTrue("minSmileProb ${restored.minSmileProb}", restored.minSmileProb in 0f..1f)
    }

    @Test
    fun `weights are normalised on import`() {
        val restored = BurstSettingsCodec.decode(BurstSettingsCodec.encode(full())).settings!!
        assertEquals(1f, restored.normalisedWeights().total, 1e-4f)
    }

    @Test
    fun `export produces a stable canonical form`() {
        // Two encodes of equal settings must be identical, or "byte-for-byte"
        // comparison across devices would fail for non-semantic reasons.
        val a = BurstSettingsCodec.encode(full())
        val b = BurstSettingsCodec.encode(full())
        assertEquals(a, b)
    }
}
