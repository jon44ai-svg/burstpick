package com.burstpick.camera.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavGraphTest {

    @Test
    fun `camera is the root and has no back target`() {
        assertNull(NavGraph.backFrom(Destination.Camera))
    }

    @Test
    fun `primary tabs return to the camera`() {
        assertEquals(Destination.Camera, NavGraph.backFrom(Destination.Gallery))
        assertEquals(Destination.Camera, NavGraph.backFrom(Destination.Settings))
    }

    @Test
    fun `dev mode returns to settings not the camera`() {
        // Dev mode is reached from Settings; sending Back to Camera would lose
        // the user's place in the settings tree.
        assertEquals(Destination.Settings, NavGraph.backFrom(Destination.DevMode))
    }

    @Test
    fun `review returns to the camera`() {
        assertEquals(Destination.Camera, NavGraph.backFrom(Destination.Review("batch_1")))
    }

    @Test
    fun `primary tabs are exactly camera gallery settings in order`() {
        assertEquals(
            listOf(Destination.Camera, Destination.Gallery, Destination.Settings),
            NavGraph.primary,
        )
    }

    @Test
    fun `blank batch id cannot open review`() {
        // A stale or empty id would open a cache directory that no longer exists.
        assertNull(NavGraph.reviewFor(""))
        assertNull(NavGraph.reviewFor("   "))
    }

    @Test
    fun `valid batch id opens review`() {
        assertEquals(Destination.Review("batch_1700000000000_0"), NavGraph.reviewFor("batch_1700000000000_0"))
    }
}
