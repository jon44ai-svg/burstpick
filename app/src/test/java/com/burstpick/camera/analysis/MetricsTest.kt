package com.burstpick.camera.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Metric algorithms operate on grayscale pixel arrays (0..255) so they can be
 * tested on the JVM with synthetic images and no Android bitmap/ML Kit.
 */
class MetricsTest {

    /** Uniform mid-gray image: no edges, flat histogram centre. */
    private fun flat(size: Int = 8, value: Int = 128): IntArray = IntArray(size * size) { value }

    /** Step edge down the middle: one strong vertical edge, half dark half light. */
    private fun stepEdge(size: Int = 16, low: Int = 0, high: Int = 255): IntArray =
        IntArray(size * size) { i -> if (i % size < size / 2) low else high }

    /** Checkerboard: high-frequency edges everywhere. */
    private fun checkerboard(size: Int = 16): IntArray =
        IntArray(size * size) { i -> if ((i / size + i % size) % 2 == 0) 0 else 255 }

    // ---- Sharpness (Laplacian variance) ---------------------------------

    @Test
    fun `flat image has near zero sharpness`() {
        // A uniform patch has no second derivative anywhere, so Laplacian
        // variance must be ~0 — this is what "blurry" means numerically.
        assertEquals(0.0, Sharpness.laplacianVariance(flat(), 8, 8), 1e-6)
    }

    @Test
    fun `checkerboard is sharper than a step edge which is sharper than flat`() {
        val checker = Sharpness.laplacianVariance(checkerboard(), 16, 16)
        val edge = Sharpness.laplacianVariance(stepEdge(), 16, 16)
        val flatness = Sharpness.laplacianVariance(flat(), 8, 8)
        assertTrue("checkerboard ($checker) should exceed step edge ($edge)", checker > edge)
        assertTrue("step edge ($edge) should exceed flat ($flatness)", edge > flatness)
    }

    @Test
    fun `sharpness is normalised to zero through one`() {
        // The scoring model expects 0..1, so the raw variance is squashed.
        listOf(flat(), stepEdge(), checkerboard()).forEach { px ->
            val n = Sharpness.score(px, 16, 16)
            assertTrue("score $n out of range", n in 0f..1f)
        }
    }

    @Test
    fun `fully blurry image scores low and textured image scores high`() {
        assertTrue(Sharpness.score(flat(), 8, 8) < 0.1f)
        assertTrue(Sharpness.score(checkerboard(), 16, 16) > 0.4f)
    }

    @Test
    fun `single pixel and empty images do not throw`() {
        // A 1x1 image has no interior neighbours; the implementation must
        // return 0 rather than dividing by zero or indexing out of bounds.
        assertEquals(0.0, Sharpness.laplacianVariance(intArrayOf(200), 1, 1), 1e-6)
        assertEquals(0f, Sharpness.score(IntArray(0), 0, 0), 1e-6f)
    }

    // ---- Exposure (histogram centring) ----------------------------------

    @Test
    fun `mid gray is optimally exposed`() {
        assertEquals(1f, Exposure.score(flat(value = 128), 8, 8), 0.02f)
    }

    @Test
    fun `black frame is underexposed`() {
        assertTrue("pure black should score low", Exposure.score(flat(value = 0), 8, 8) < 0.1f)
    }

    @Test
    fun `white frame is overexposed`() {
        assertTrue("pure white should score low", Exposure.score(flat(value = 255), 8, 8) < 0.1f)
    }

    @Test
    fun `exposure score decreases monotonically away from mid gray`() {
        val scores = listOf(128, 160, 192, 224, 255).map { Exposure.score(flat(value = it), 8, 8) }
        scores.zipWithNext { a, b -> assertTrue("expected decreasing: $a >= $b", a >= b) }
    }

    @Test
    fun `clipped frame with mostly white is penalised by white wall detection`() {
        // Half the frame blown out to 255: plan.md wants white-wall detection,
        // because a bright background inflates mean brightness without being
        // a good exposure.
        val halfBlown = IntArray(64) { i -> if (i < 32) 255 else 60 }
        assertTrue(Exposure.score(halfBlown, 8, 8) < Exposure.score(flat(value = 128), 8, 8))
    }

    @Test
    fun `empty image scores zero not NaN`() {
        val s = Exposure.score(IntArray(0), 0, 0)
        assertTrue("must be finite, got $s", s.isFinite())
        assertEquals(0f, s, 1e-6f)
    }

    // ---- Framing (rule of thirds) ---------------------------------------

    @Test
    fun `subject on a thirds intersection scores highest`() {
        // A single bright blob centred on the top-left thirds intersection
        // (w/3, h/3) should beat the same blob dead-centre.
        val onThirds = Framing.score(blobAt(9, 9, size = 27), 27, 27)
        val centre = Framing.score(blobAt(13, 13, size = 27), 27, 27)
        assertTrue("thirds ($onThirds) should beat centre ($centre)", onThirds > centre)
    }

    @Test
    fun `framing score is bounded`() {
        listOf(blobAt(9, 9, 27), blobAt(0, 0, 27), flat()).forEach {
            val s = Framing.score(it, 27, 27)
            assertTrue("out of range: $s", s in 0f..1f)
        }
    }

    @Test
    fun `uniform image has no subject and scores low`() {
        assertTrue(Framing.score(flat(value = 128), 8, 8) < 0.2f)
    }

    @Test
    fun `empty image is handled`() {
        assertEquals(0f, Framing.score(IntArray(0), 0, 0), 1e-6f)
    }

    /** Bright blob of radius 2 around (cx, cy) on a dark field. */
    private fun blobAt(cx: Int, cy: Int, size: Int): IntArray =
        IntArray(size * size) { i ->
            val x = i % size
            val y = i / size
            if (kotlin.math.abs(x - cx) <= 2 && kotlin.math.abs(y - cy) <= 2) 255 else 0
        }
}
