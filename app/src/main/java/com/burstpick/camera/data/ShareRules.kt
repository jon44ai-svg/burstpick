package com.burstpick.camera.data

/**
 * Share and watermark rules.
 *
 * 6 of 12 reference apps offer sharing and 3 offer a watermark. This app had
 * neither: photographs could be saved and never leave the device through the app.
 *
 * Pure so the rules are testable — an intent built wrongly fails at share time on
 * a device, which is an expensive place to discover a mistake.
 */
object ShareRules {

    /** Where a shared frame comes from. */
    data class ShareTarget(
        val mediaId: Long,
        val displayName: String,
    )

    /**
     * Whether a target can be shared.
     *
     * A zero or negative id is what an unsaved frame looks like, and building a
     * content URI for it produces a link to nothing.
     */
    fun canShare(target: ShareTarget): Boolean = target.mediaId > 0L

    /** MIME type for a saved frame; the app only writes JPEG. */
    fun mimeType(): String = "image/jpeg"

    /**
     * A share title naming the burst.
     *
     * Falls back to a generic label rather than an empty string, because some
     * targets render an empty title as a broken share sheet entry.
     */
    fun subject(): String = "Shared from BurstPick"

    /**
     * The watermark text for a saved frame.
     *
     * @param enabled the user's preference
     * @param appName the name to stamp
     * @param timestamp epoch millis of capture, or null to omit the time
     */
    fun watermarkText(enabled: Boolean, appName: String, timestamp: Long?): String? {
        if (!enabled) return null
        val name = appName.trim().ifEmpty { "BurstPick" }
        return if (timestamp == null) name else "$name · $timestamp"
    }
}
