package com.burstpick.camera.camera

/**
 * The zoom ladder: which ratio steps exist, and which physical lens serves each.
 *
 * Two problems this solves, both observed in the reference apps:
 *
 * 1. **Pinch cannot jump.** Zoom is changed by *delta*, never by an absolute
 *    value computed from gesture state, so handing over between pinch, a chip
 *    and a slider cannot make the image leap.
 * 2. **Zoom should change sensor, not just crop.** `setZoomRatio` is digital; the
 *    image degrades as it crops. Where the device exposes more than one lens
 *    (`setLensCategory`), crossing a ladder step rebinds to the matching sensor,
 *    and interpolation between steps stays digital.
 *
 * Pure: no CameraX types, so the ladder maths is unit-testable without a device.
 */
object ZoomLadder {

    /** A lens the device can bind, with the ratios it should serve. */
    data class Rung(
        val ratio: Float,
        val lens: LensCategory,
    )

    /** Mirrors `CameraSelector.LENS_CATEGORY_*` without importing CameraX. */
    enum class LensCategory { ULTRA_WIDE, DEFAULT, TELEPHOTO }

    /**
     * Where a delta-zoom credential lands.
     *
     * @param current the ratio in effect before this gesture
     * @param factor  multiplier from a pinch (1f = no change), or a chip target
     * @param min     device minimum, inclusive
     * @param max     device maximum, inclusive
     */
    fun applyDelta(current: Float, factor: Float, min: Float, max: Float): Float {
        val low = minOf(min, max)
        val high = maxOf(min, max)
        // A pinch that reports 0 or NaN would otherwise collapse the zoom to the
        // floor or poison it outright; treat both as "no change".
        if (!factor.isFinite() || factor <= 0f) return current.coerceIn(low, high)
        if (!current.isFinite()) return low.coerceIn(low, high)
        return (current * factor).coerceIn(low, high)
    }

    /**
     * Builds the ladder for a device.
     *
     * @param availableLenses lenses the device actually reports, widest first
     * @param min device minimum ratio
     * @param max device maximum ratio
     */
    fun build(
        availableLenses: List<LensCategory>,
        min: Float,
        max: Float,
    ): List<Rung> {
        val low = minOf(min, max).takeIf { it > 0f && it.isFinite() } ?: 1f
        val high = maxOf(min, max).takeIf { it > 0f && it.isFinite() } ?: low

        // Candidate stops, in the order a user expects them.
        val candidates = buildList {
            if (low <= 0.5f) add(0.5f)
            add(1f)
            if (high >= 2f) add(2f)
            if (high >= 5f) add(5f)
            if (high > 5f) add(high)
        }.filter { it in low - EPSILON..high + EPSILON }
            .distinct()
            .sorted()

        // Assign a lens per stop: sub-1x belongs to ultra-wide, long stops to
        // telephoto, everything else to the default sensor. When the device has
        // only one lens, every stop collapses onto it and zoom stays digital.
        val order = availableLenses.distinct()
        val ultra = LensCategory.ULTRA_WIDE.takeIf { it in order }
        val tele = LensCategory.TELEPHOTO.takeIf { it in order }
        // DEFAULT is the fallback even if the device did not enumerate it: an
        // unlabelled camera can still zoom digitally, and a null lens would make
        // every stop unusable.
        val standard = LensCategory.DEFAULT.takeIf { it in order }
            ?: order.firstOrNull()
            ?: LensCategory.DEFAULT

        return candidates.map { ratio ->
            val lens = when {
                ratio < 1f && ultra != null -> ultra
                ratio >= TELE_STOP && tele != null -> tele
                else -> standard
            }
            Rung(ratio = ratio, lens = lens)
        }
    }

    /** The rung whose lens should be bound for [ratio]; the nearest stop at or below. */
    fun rungFor(ladder: List<Rung>, ratio: Float): Rung? =
        ladder.lastOrNull { it.ratio <= ratio + EPSILON } ?: ladder.firstOrNull()

    /** A stop at which the telephoto lens becomes worthwhile, if present. */
    private const val TELE_STOP = 2f
    private const val EPSILON = 1e-3f
}
