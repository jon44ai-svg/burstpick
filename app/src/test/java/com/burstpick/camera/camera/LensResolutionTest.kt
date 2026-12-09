package com.burstpick.camera.camera

import com.burstpick.camera.camera.ZoomLadder.LensCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LensResolutionTest {

    @Test
    fun `a single lens is the default lens`() {
        assertEquals(listOf(LensCategory.DEFAULT), LensResolution.classify(listOf(4.3f)))
    }

    @Test
    fun `three lenses classify as wide main and tele`() {
        // Typical phone: 2.2mm ultra-wide, 4.3mm main, 9.0mm tele.
        assertEquals(
            listOf(LensCategory.ULTRA_WIDE, LensCategory.DEFAULT, LensCategory.TELEPHOTO),
            LensResolution.classify(listOf(2.2f, 4.3f, 9.0f)),
        )
    }

    @Test
    fun `two lenses classify as wide and main`() {
        assertEquals(
            listOf(LensCategory.ULTRA_WIDE, LensCategory.DEFAULT),
            LensResolution.classify(listOf(2.0f, 4.2f)),
        )
    }

    @Test
    fun `two near-identical lenses are not split into wide and tele`() {
        // Some devices expose two sensors of the same focal length for different
        // purposes; calling one "ultra-wide" would rebind for no benefit.
        val result = LensResolution.classify(listOf(4.2f, 4.25f))
        assertTrue("both should be DEFAULT, got $result",
            result.all { it == LensCategory.DEFAULT })
    }

    @Test
    fun `garbage focal lengths do not crash or produce bogus classes`() {
        val result = LensResolution.classify(listOf(0f, -1f, Float.NaN))
        assertEquals(LensCategory.DEFAULT, result.first())
    }

    @Test
    fun `an empty set yields no classes`() {
        assertTrue(LensResolution.classify(emptyList()).isEmpty())
    }

    @Test
    fun `orderedLenses sorts by focal length ascending`() {
        val ordered = LensResolution.orderedLenses(
            ids = listOf("tele", "wide", "main"),
            focalLengthsMm = listOf(9.0f, 2.2f, 4.3f),
        )
        assertEquals(listOf("wide", "main", "tele"), ordered.map { it.first })
        assertEquals(
            listOf(LensCategory.ULTRA_WIDE, LensCategory.DEFAULT, LensCategory.TELEPHOTO),
            ordered.map { it.second },
        )
    }

    @Test
    fun `orderedLenses keeps one lens per category`() {
        // Two sensors at the same focal length must not produce two DEFAULT rungs.
        val ordered = LensResolution.orderedLenses(
            ids = listOf("a", "b", "c"),
            focalLengthsMm = listOf(4.2f, 4.25f, 9.0f),
        )
        assertEquals(ordered.map { it.second }.distinct().size, ordered.size)
    }

    @Test
    fun `mismatched id and focal-length counts are rejected`() {
        // Silent misalignment would bind the wrong physical camera.
        assertTrue(LensResolution.orderedLenses(listOf("a", "b"), listOf(4f)).isEmpty())
    }
}
