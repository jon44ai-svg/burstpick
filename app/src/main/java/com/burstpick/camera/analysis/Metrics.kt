package com.burstpick.camera.analysis

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Sharpness via Laplacian variance.
 *
 * Convolves the grayscale image with the 4-neighbour Laplacian kernel
 * ```
 *  0  1  0
 *  1 -4  1
 *  0  1  0
 * ```
 * and returns the variance of the response. A uniform patch yields all zeros
 * (variance 0); a textured or edge-rich patch yields large responses. This is
 * the standard "is it blurry" metric — out-of-focus regions have their second
 * derivative smoothed away.
 */
object Sharpness {

    /** Raw Laplacian response variance. 0 for images smaller than 3x3. */
    fun laplacianVariance(pixels: IntArray, width: Int, height: Int): Double {
        if (width < 3 || height < 3 || pixels.size < width * height) return 0.0
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        // Interior pixels only: the border has no full 4-neighbourhood.
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val i = y * width + x
                val lap = (
                    pixels[i - width] +
                        pixels[i + width] +
                        pixels[i - 1] +
                        pixels[i + 1] -
                        4 * pixels[i]
                    ).toDouble()
                sum += lap
                sumSq += lap * lap
                n++
            }
        }
        if (n == 0) return 0.0
        val mean = sum / n
        return (sumSq / n) - (mean * mean)
    }

    /**
     * Sharpness normalised to 0..1 by squashing the raw variance.
     *
     * The raw value is unbounded and depends on the image size and contrast, so
     * scoring needs a monotonic map into the range [FrameScore] weights expect.
     * `v / (v + K)` is used rather than a hard clip because clipping would make
     * every sharp image score exactly 1.0 and destroy the ranking among them.
     */
    fun score(pixels: IntArray, width: Int, height: Int): Float {
        if (width < 3 || height < 3 || pixels.isEmpty()) return 0f
        val variance = laplacianVariance(pixels, width, height)
        if (!variance.isFinite() || variance <= 0.0) return 0f
        return (variance / (variance + KNEE)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Variance at which the score is 0.5. Chosen from the reference-batch
     * calibration in plan.md M4: sharp frames land well above, blurred ones
     * well below.
     */
    private const val KNEE = 800.0
}

/**
 * Exposure quality by histogram centring, plus white-wall detection.
 *
 * A well-exposed frame sits near mid-gray on average. A frame that is half
 * blown out has a *mean* near mid-gray too, which is why the mean alone is
 * insufficient — the plan asks for white-wall detection, so the fraction of
 * clipped pixels reduces the score.
 */
object Exposure {

    /** Fraction of pixels at or above the clipping threshold. */
    private fun clippedFraction(pixels: IntArray): Float {
        if (pixels.isEmpty()) return 0f
        val clipped = pixels.count { it >= CLIP_HIGH || it <= CLIP_LOW }
        return clipped.toFloat() / pixels.size
    }

    fun score(pixels: IntArray, width: Int, height: Int): Float {
        if (pixels.isEmpty() || width * height <= 0) return 0f
        var sum = 0.0
        for (p in pixels) sum += p
        val mean = sum / pixels.size

        // Distance from mid-gray (127.5), normalised so 0 and 255 give 0.
        val centrePenalty = (abs(mean - MID_GRAY) / MID_GRAY).coerceIn(0.0, 1.0)
        val centring = (1.0 - centrePenalty).toFloat()

        // A frame that is a third or more clipped is a white wall / black hole.
        val clippingPenalty = (clippedFraction(pixels) / CLIP_TOLERANCE).coerceIn(0f, 1f)
        return (centring * (1f - clippingPenalty)).coerceIn(0f, 1f)
    }

    private const val MID_GRAY = 127.5
    private const val CLIP_HIGH = 250
    private const val CLIP_LOW = 5

    /** Fraction of clipped pixels at which exposure score reaches zero. */
    private const val CLIP_TOLERANCE = 0.33f
}

/**
 * Framing quality by rule-of-thirds placement.
 *
 * Finds the luminance centroid (the "subject" of a frame) and scores how close
 * it sits to one of the four thirds intersections. A centred subject is
 * compositionally weaker than one on an intersection, which is what the plan
 * asks the metric to express. A uniform frame has no subject and scores low
 * rather than being credited with a perfect centre.
 */
object Framing {

    /** Weighted centroid of luminance *deviation* above a coverage threshold. */
    fun score(pixels: IntArray, width: Int, height: Int): Float {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return 0f

        val count = width * height
        var sum = 0.0
        for (i in 0 until count) sum += pixels[i]
        val mean = sum / count

        // Framing is about where the *subject* sits, so weight each pixel by how
        // far it departs from the frame's own mean luminance. Without this, a
        // uniform grey wall scores highly simply because the image centre happens
        // to lie near a third — it has no subject to frame at all.
        var total = 0.0
        var cx = 0.0
        var cy = 0.0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val w = abs(pixels[y * width + x] - mean)
                total += w
                cx += w * x
                cy += w * y
            }
        }
        // No deviation means no discernible subject. Also guards the division.
        if (total / count < MIN_MEAN_DEVIATION) return 0f
        cx /= total
        cy /= total

        // Distance to the nearest thirds intersection, normalised by the image
        // diagonal so it is resolution-independent.
        val diagonal = sqrt((width * width + height * height).toDouble())
        val best = THIRDS.minOf { (fx, fy) ->
            val dx = cx - fx * width
            val dy = cy - fy * height
            sqrt(dx * dx + dy * dy)
        }
        // On an intersection: 1.0. A third of the diagonal away: 0.0.
        return (1.0 - (best / (diagonal / 3.0))).coerceIn(0.0, 1.0).toFloat()
    }

    private val THIRDS = listOf(
        1.0 / 3 to 1.0 / 3,
        2.0 / 3 to 1.0 / 3,
        1.0 / 3 to 2.0 / 3,
        2.0 / 3 to 2.0 / 3,
    )

    /** Below this mean deviation from frame luminance there is no subject. */
    private const val MIN_MEAN_DEVIATION = 2.0
}
