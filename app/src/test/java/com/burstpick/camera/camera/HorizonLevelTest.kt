package com.burstpick.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonLevelTest {

    // Gravity is ~9.81 m/s². A phone held upright to shoot reads it along -Y.

    @Test
    fun `a device held level reads zero`() {
        assertEquals(0f, HorizonLevel.rollDegrees(0f, -9.81f, 0f)!!, 0.01f)
    }

    @Test
    fun `tilting right gives a positive roll`() {
        // 30 degrees right: gravity splits into +X and -Y.
        val roll = HorizonLevel.rollDegrees(4.905f, -8.496f, 0f)!!
        assertTrue("expected positive roll, got $roll", roll > 0f)
        assertEquals(30f, roll, 0.5f)
    }

    @Test
    fun `tilting left gives a negative roll`() {
        val roll = HorizonLevel.rollDegrees(-4.905f, -8.496f, 0f)!!
        assertTrue("expected negative roll, got $roll", roll < 0f)
        assertEquals(-30f, roll, 0.5f)
    }

    @Test
    fun `a flat-on-table reading is unusable rather than level`() {
        // x and y near zero means the angle is noise; hiding the indicator is
        // honest, showing 0 degrees is not.
        assertNull(HorizonLevel.rollDegrees(0f, 0f, -9.81f))
    }

    @Test
    fun `non-finite sensor values are rejected`() {
        assertNull(HorizonLevel.rollDegrees(Float.NaN, 1f, 1f))
        assertNull(HorizonLevel.rollDegrees(1f, Float.POSITIVE_INFINITY, 1f))
    }

    @Test
    fun `within one degree counts as level`() {
        assertTrue(HorizonLevel.isLevel(0f))
        assertTrue(HorizonLevel.isLevel(0.9f))
        assertTrue(HorizonLevel.isLevel(-0.9f))
    }

    @Test
    fun `beyond one degree is not level`() {
        assertFalse(HorizonLevel.isLevel(1.5f))
        assertFalse(HorizonLevel.isLevel(-2f))
    }

    @Test
    fun `a NaN roll is not level`() {
        assertFalse(HorizonLevel.isLevel(Float.NaN))
    }

    @Test
    fun `holding the phone upright portrait is beyond the useful range`() {
        // Rolled 90 degrees the horizon line would be vertical and useless.
        assertTrue(HorizonLevel.isBeyondUsefulRange(90f))
        assertTrue(HorizonLevel.isBeyondUsefulRange(-90f))
    }

    @Test
    fun `a normal hand-held tilt stays in range`() {
        assertFalse(HorizonLevel.isBeyondUsefulRange(10f))
        assertFalse(HorizonLevel.isBeyondUsefulRange(-30f))
    }
}
