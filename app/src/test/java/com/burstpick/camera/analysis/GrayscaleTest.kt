package com.burstpick.camera.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrayscaleTest {

    @Test
    fun `pure channels map to expected luma`() {
        // Rec.601: green dominates, blue least. Integer coefficients within 1/255.
        assertEquals(0, Grayscale.fromArgb(intArrayOf(0xFF000000.toInt()), 1, 1)[0])
        val white = Grayscale.fromArgb(intArrayOf(0xFFFFFFFF.toInt()), 1, 1)[0]
        assertTrue("white should round to 255, got $white", kotlin.math.abs(white - 255) <= 1)
        val red = Grayscale.fromArgb(intArrayOf(0xFFFF0000.toInt()), 1, 1)[0]
        val green = Grayscale.fromArgb(intArrayOf(0xFF00FF00.toInt()), 1, 1)[0]
        val blue = Grayscale.fromArgb(intArrayOf(0xFF0000FF.toInt()), 1, 1)[0]
        assertTrue("green must dominate red ($green vs $red)", green > red)
        assertTrue("red must dominate blue ($red vs $blue)", red > blue)
    }

    @Test
    fun `alpha is ignored`() {
        val opaque = Grayscale.fromArgb(intArrayOf(0xFF808080.toInt()), 1, 1)[0]
        val transparent = Grayscale.fromArgb(intArrayOf(0x00808080), 1, 1)[0]
        assertEquals(opaque, transparent)
    }

    @Test
    fun `empty input yields empty output instead of throwing`() {
        assertEquals(0, Grayscale.fromArgb(IntArray(0), 0, 0).size)
        assertEquals(0, Grayscale.fromArgb(IntArray(0), 4, 4).size)
        assertEquals(0, Grayscale.fromArgb(intArrayOf(1, 2, 3), 0, 4).size)
    }

    @Test
    fun `short input array does not read out of bounds`() {
        // A truncated buffer must degrade, not crash: this runs on the capture
        // thread where an exception would kill the burst.
        val out = Grayscale.fromArgb(IntArray(3) { 0xFF7F7F7F.toInt() }, 10, 10)
        assertEquals(100, out.size)
    }

    @Test
    fun `downsample reduces dimensions by the step`() {
        val w = 40
        val h = 30
        val argb = IntArray(w * h) { 0xFF808080.toInt() }
        val (gray, outW, outH) = Grayscale.downsample(argb, w, h, step = 2)
        assertEquals(20, outW)
        assertEquals(15, outH)
        assertEquals(300, gray.size)
    }

    @Test
    fun `downsample step 1 is a plain conversion`() {
        val argb = IntArray(16) { 0xFF404040.toInt() }
        val (gray, outW, outH) = Grayscale.downsample(argb, 4, 4, step = 1)
        assertEquals(4, outW)
        assertEquals(4, outH)
        assertEquals(16, gray.size)
    }

    @Test
    fun `downsample preserves relative brightness`() {
        // 2x2 of black and white sampled at step 2 keeps one sample per cell.
        val argb = intArrayOf(
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(),
            0xFFFFFFFF.toInt(), 0xFF000000.toInt(),
        )
        val (gray, w, h) = Grayscale.downsample(argb, 2, 2, step = 2)
        assertEquals(1, w)
        assertEquals(1, h)
        assertEquals(0, gray[0]) // top-left sample is black
    }

    @Test
    fun `stepFor respects the pixel budget`() {
        // 12 MP must come down under a workable budget for 15 frames.
        val step = Grayscale.stepFor(pixelCount = 12_000_000, maxPixels = 250_000)
        assertTrue("step $step too small", 12_000_000 / (step * step) <= 250_000)
        assertTrue("step $step larger than needed", 12_000_000 / ((step - 1) * (step - 1)) > 250_000)
    }

    @Test
    fun `stepFor never returns less than one`() {
        assertEquals(1, Grayscale.stepFor(pixelCount = 100, maxPixels = 250_000))
        assertEquals(1, Grayscale.stepFor(pixelCount = 0, maxPixels = 250_000))
        assertEquals(1, Grayscale.stepFor(pixelCount = 1000, maxPixels = 0))
    }
}
