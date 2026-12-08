package com.burstpick.camera.camera

import androidx.camera.core.AspectRatio

/**
 * Pure capability logic for M1: aspect-ratio and resolution preset selection,
 * and zoom clamping. Kept free of CameraX types so it is unit-testable on the
 * JVM without a camera device — plan.md §8.2 requires logic to be covered by
 * unit tests, and device capability matrices are the risk M1 calls out.
 */
object CameraCapabilities {

    /** Aspect ratios the product spec offers (plan.md §"Frame size & ratios"). */
    enum class Ratio(val width: Int, val height: Int) {
        RATIO_4_3(4, 3),
        RATIO_16_9(16, 9),
        RATIO_1_1(1, 1),
        ;

        val value: Float get() = width.toFloat() / height.toFloat()

        /** CameraX legacy [AspectRatio] constant for this ratio, if it has one. */
        fun asCameraXAspectRatio(): Int? = when (this) {
            RATIO_4_3 -> AspectRatio.RATIO_4_3
            RATIO_16_9 -> AspectRatio.RATIO_16_9
            RATIO_1_1 -> null
        }
    }

    /** Resolution presets offered per aspect ratio (plan.md §"Frame size"). */
    enum class Resolution { LOW, MEDIUM, MAX }

    /**
     * A device-reported capture size. `width`/`height` are in pixels.
     */
    data class Size(val width: Int, val height: Int) {
        val area: Long get() = width.toLong() * height.toLong()

        /** True when this size's aspect ratio is within [tolerance] of [ratio]. */
        fun matches(ratio: Ratio, tolerance: Float = 0.02f): Boolean =
            kotlin.math.abs(valueOfRatio() - ratio.value) <= tolerance

        fun valueOfRatio(): Float = width.toFloat() / height.toFloat()
    }

    /**
     * Sizes whose aspect ratio matches [ratio], ordered small to large.
     *
     * Device size lists routinely contain several near-duplicates (e.g. 4000x3000
     * and 4032x3024 for 4:3), so exact-ratio filtering alone yields presets that
     * are indistinguishable to the user. Deduplicates by area.
     */
    fun sizesForRatio(available: List<Size>, ratio: Ratio): List<Size> =
        available
            .filter { it.matches(ratio) }
            .distinctBy { it.area }
            .sortedBy { it.area }

    /**
     * Picks the capture size for a [preset], or null when the device reports no
     * size for [ratio] (some devices expose a single ratio only).
     *
     * MEDIUM is the median by area, not by index, so a list that happens to be
     * unsorted still yields a sane middle preset.
     */
    fun selectSize(
        available: List<Size>,
        ratio: Ratio,
        preset: Resolution,
    ): Size? {
        val candidates = sizesForRatio(available, ratio)
        if (candidates.isEmpty()) return null
        return when (preset) {
            Resolution.LOW -> candidates.first()
            Resolution.MAX -> candidates.last()
            Resolution.MEDIUM -> candidates[(candidates.size - 1) / 2]
        }
    }

    /**
     * Clamps a requested zoom ratio into the device-reported range.
     *
     * Ultrawide cameras report minZoomRatio < 1.0 and some OEMs report an
     * inverted or degenerate range, so the bounds are normalised before use
     * (M1 risk: "zoom range clamping off on ultrawide").
     */
    fun clampZoom(requested: Float, minZoom: Float, maxZoom: Float): Float {
        val low = minOf(minZoom, maxZoom).takeIf { it > 0f && it.isFinite() } ?: 1f
        val high = maxOf(minZoom, maxZoom).takeIf { it > 0f && it.isFinite() } ?: low
        // NaN and infinities come from uninitialised sensor state; coerceIn cannot
        // normalise NaN (NaN compares false everywhere, so it passes through), so
        // it is mapped to the identity zoom explicitly.
        if (!requested.isFinite()) return 1f
        return requested.coerceIn(low, maxOf(low, high))
    }

    /**
     * Quick-chip zoom ratios the UI offers (plan.md §"Zoom controls"),
     * filtered to those the device can actually reach, plus 1x always.
     */
    fun quickZoomChips(minZoom: Float, maxZoom: Float): List<Float> {
        val low = minOf(minZoom, maxZoom).takeIf { it > 0f } ?: 1f
        val high = maxOf(minZoom, maxZoom).takeIf { it > 0f } ?: low
        return listOf(0.5f, 1f, 2f, 5f)
            .filter { it >= low - EPSILON && it <= high + EPSILON }
            .ifEmpty { listOf(1f) }
    }

    private const val EPSILON = 1e-3f
}
