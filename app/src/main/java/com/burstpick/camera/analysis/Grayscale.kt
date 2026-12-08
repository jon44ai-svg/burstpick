package com.burstpick.camera.analysis

/**
 * ARGB → luma conversion (plan.md M4).
 *
 * The metrics operate on a dense grayscale `IntArray`, but camera frames arrive
 * as ARGB bitmaps. This is the bridge, and it is pure so the conversion is
 * unit-tested rather than only exercised on a device.
 */
object Grayscale {

    /**
     * Rec. 601 luma, integer math.
     *
     * Integer coefficients (77/150/29 over 256) rather than the float form: this
     * runs on every pixel of up to 15 full-resolution frames inside a burst, and
     * the rounding difference is imperceptible to the metrics downstream.
     */
    fun fromArgb(pixels: IntArray, width: Int, height: Int, pixelStride: Int = 1): IntArray {
        if (width <= 0 || height <= 0 || pixels.isEmpty()) return IntArray(0)
        val count = width * height
        val out = IntArray(count)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val src = (y * width + x) * pixelStride
                if (src >= pixels.size) return out
                val c = pixels[src]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                out[y * width + x] = (r * 77 + g * 150 + b * 29) shr 8
            }
        }
        return out
    }

    /**
     * Downscales by integer [step] before conversion.
     *
     * A 4000×3000 frame is 12 M pixels; running five metrics over 15 of those
     * inside a burst would stall the analysis. Sampling every Nth pixel keeps the
     * statistics representative while cutting the cost by step².
     */
    fun downsample(
        pixels: IntArray,
        width: Int,
        height: Int,
        step: Int,
    ): Triple<IntArray, Int, Int> {
        if (step <= 1) return Triple(fromArgb(pixels, width, height), width, height)
        val outW = width / step
        val outH = height / step
        if (outW <= 0 || outH <= 0) return Triple(IntArray(0), 0, 0)
        val out = IntArray(outW * outH)
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                val c = pixels[(y * step) * width + (x * step)]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                out[y * outW + x] = (r * 77 + g * 150 + b * 29) shr 8
            }
        }
        return Triple(out, outW, outH)
    }

    /**
     * Sampling step that brings a frame under [maxPixels].
     *
     * Computed as a power-of-two-ish integer so the sampled grid stays even and
     * the rule-of-thirds geometry is not skewed by a lopsided downscale.
     */
    fun stepFor(pixelCount: Int, maxPixels: Int): Int {
        if (pixelCount <= maxPixels || maxPixels <= 0) return 1
        var step = 1
        while (pixelCount / (step * step) > maxPixels) step++
        return step
    }
}
