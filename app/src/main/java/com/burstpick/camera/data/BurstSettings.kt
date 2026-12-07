package com.burstpick.camera.data

import com.burstpick.camera.analysis.ScoreWeights
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The full configurable parameter set (plan.md §4.3).
 *
 * `@Serializable` so dev mode's JSON import/export needs no mapper, and so it can
 * be stored in DataStore under a single string key.
 */
@Serializable
data class BurstSettings(
    /** Frames per burst. Constrained to 5, 10 or 15 by [clamped]. */
    val frameCount: Int = 10,
    /** Milliseconds between captures; 200..333 corresponds to the 3-5 fps band. */
    val interFrameDelayMs: Int = 250,
    val sharpnessWeight: Float = 0.25f,
    val smileWeight: Float = 0.20f,
    val blinkWeight: Float = 0.15f,
    val exposureWeight: Float = 0.20f,
    val framingWeight: Float = 0.20f,
    /** Frames below this sharpness are discarded early (0-100). */
    val minSharpness: Float = 30f,
    /** Smile probability above which a face counts as smiling (0-1). */
    val minSmileProb: Float = 0.6f,
    /** Blink probability above which a frame is penalised (0-1). */
    val maxBlinkProb: Float = 0.2f,
    /** Dev-mode UI (import/export, raw scores) enabled. */
    val devModeEnabled: Boolean = false,
) {
    fun normalisedWeights(): ScoreWeights = ScoreWeights(
        sharpness = sharpnessWeight,
        smile = smileWeight,
        blink = blinkWeight,
        exposure = exposureWeight,
        framing = framingWeight,
    )

    /**
     * Constrains user-editable values into the product's ranges.
     *
     * Dev mode lets a user hand-edit JSON, so an imported file is untrusted:
     * `frameCount = 400` or `interFrameDelayMs = 1` would otherwise produce a
     * burst the hardware cannot sustain, or an invalid batch size the state
     * machine rejects at runtime. Clamping here keeps the two in agreement.
     */
    fun clamped(): BurstSettings {
        val allowed = listOf(5, 10, 15)
        val nearestFrames = allowed.minByOrNull { kotlin.math.abs(it - frameCount) } ?: 10
        return copy(
            frameCount = nearestFrames,
            interFrameDelayMs = interFrameDelayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS),
            sharpnessWeight = sharpnessWeight.coerceAtLeast(0f),
            smileWeight = smileWeight.coerceAtLeast(0f),
            blinkWeight = blinkWeight.coerceAtLeast(0f),
            exposureWeight = exposureWeight.coerceAtLeast(0f),
            framingWeight = framingWeight.coerceAtLeast(0f),
            minSharpness = minSharpness.coerceIn(0f, 100f),
            minSmileProb = minSmileProb.coerceIn(0f, 1f),
            maxBlinkProb = maxBlinkProb.coerceIn(0f, 1f),
        )
    }

    companion object {
        /** 1000/5 fps and 1000/3 fps, the plan's 3-5 fps band. */
        const val MIN_DELAY_MS = 200
        const val MAX_DELAY_MS = 333
    }
}

/**
 * Result of a decode attempt: either settings, or a human-readable reason.
 *
 * A thrown [kotlinx.serialization.SerializationException] would cross the UI
 * boundary and either crash the settings screen or be swallowed, so failure is
 * modelled as data — the plan requires a "readable error" with current settings
 * untouched.
 */
data class SettingsDecodeResult(val settings: BurstSettings?, val error: String?)

/**
 * JSON codec for [BurstSettings] (plan.md M6 dev-mode import/export).
 *
 * Strict settings: unknown keys are rejected so a settings file from a newer
 * schema cannot half-apply, which is the "settings-blob forward/backward
 * compat" risk M6 calls out.
 */
object BurstSettingsCodec {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = false
        encodeDefaults = true
    }

    /** Canonical export form: identical for equal settings. */
    fun encode(settings: BurstSettings): String =
        json.encodeToString(BurstSettings.serializer(), settings)

    /**
     * Decodes and clamps. Never throws: unparseable or wrong-shaped input yields
     * a result with a null [SettingsDecodeResult.settings] and a non-blank error
     * that the dev screen can render verbatim.
     */
    fun decode(raw: String): SettingsDecodeResult {
        if (raw.isBlank()) {
            return SettingsDecodeResult(null, "Settings file is empty")
        }
        return try {
            val parsed = json.decodeFromString(BurstSettings.serializer(), raw)
            SettingsDecodeResult(parsed.clamped(), null)
        } catch (e: kotlinx.serialization.SerializationException) {
            SettingsDecodeResult(null, "Not a valid BurstPick settings file: ${e.message?.take(160) ?: "unparseable JSON"}")
        } catch (e: IllegalArgumentException) {
            SettingsDecodeResult(null, "Settings file has invalid values: ${e.message?.take(160) ?: "bad value"}")
        }
    }
}
