package com.burstpick.camera.camera

import com.burstpick.camera.camera.GeoTagPolicy.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTagPolicyTest {

    private val cambridge = Coordinate(52.2053, 0.1218)

    @Test
    fun `a granted and enabled photo gets its location`() {
        assertEquals(cambridge, GeoTagPolicy.coordinateToWrite(true, true, cambridge))
    }

    @Test
    fun `denied permission writes nothing`() {
        assertNull(GeoTagPolicy.coordinateToWrite(false, true, cambridge))
    }

    @Test
    fun `a disabled preference writes nothing even with permission`() {
        // Tagging must stay opt-in: permission is not consent to publish where the
        // user was.
        assertNull(GeoTagPolicy.coordinateToWrite(true, false, cambridge))
    }

    @Test
    fun `no fix means no tag`() {
        assertNull(GeoTagPolicy.coordinateToWrite(true, true, null))
    }

    @Test
    fun `null island is rejected`() {
        // 0,0 is what a failed fix returns; tagging it would place every photo in
        // the Gulf of Guinea.
        assertFalse(Coordinate(0.0, 0.0).isValid)
        assertNull(GeoTagPolicy.coordinateToWrite(true, true, Coordinate(0.0, 0.0)))
    }

    @Test
    fun `out of range coordinates are rejected`() {
        assertFalse(Coordinate(91.0, 0.0).isValid)
        assertFalse(Coordinate(0.0, 181.0).isValid)
        assertFalse(Coordinate(-91.0, 0.0).isValid)
    }

    @Test
    fun `non-finite coordinates are rejected`() {
        assertFalse(Coordinate(Double.NaN, 0.0).isValid)
        assertFalse(Coordinate(0.0, Double.POSITIVE_INFINITY).isValid)
    }

    @Test
    fun `the poles and the antimeridian are valid`() {
        // The extremes are legal positions, not errors; rejecting them would drop
        // photos taken in Antarctica or Fiji.
        assertTrue(Coordinate(90.0, 0.0).isValid)
        assertTrue(Coordinate(-90.0, 180.0).isValid)
        assertTrue(Coordinate(-90.0, -180.0).isValid)
    }

    @Test
    fun `a southern western coordinate is valid`() {
        assertTrue(Coordinate(-33.8688, -151.2093).isValid)
    }

    @Test
    fun `availability needs both permission and the preference`() {
        assertTrue(GeoTagPolicy.isAvailable(true, true))
        assertFalse(GeoTagPolicy.isAvailable(false, true))
        assertFalse(GeoTagPolicy.isAvailable(true, false))
    }
}
