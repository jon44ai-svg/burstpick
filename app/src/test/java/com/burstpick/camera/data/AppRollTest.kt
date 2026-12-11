package com.burstpick.camera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRollTest {

    @Test
    fun `the selection filters on relative path`() {
        // The column name is a literal, not MediaStore's constant, because those
        // constants are null under the mockable android.jar used by JVM tests.
        assertTrue(AppRoll.selection().contains(AppRoll.RELATIVE_PATH_COLUMN))
        assertTrue("selection must be parameterised, not interpolated",
            AppRoll.selection().contains("?"))
    }

    @Test
    fun `the argument points at Pictures slash BurstPick`() {
        assertEquals("Pictures/BurstPick%", AppRoll.selectionArg())
    }

    @Test
    fun `the argument does not anchor the trailing slash`() {
        // MediaStore stores "Pictures/BurstPick/" with a trailing slash, so a
        // pattern ending in "/" would match nothing.
        assertFalse(AppRoll.selectionArg().endsWith("/"))
    }

    @Test
    fun `a row in the app directory belongs to the app`() {
        assertTrue(AppRoll.belongsToApp("Pictures/BurstPick/"))
        assertTrue(AppRoll.belongsToApp("Pictures/BurstPick"))
    }

    @Test
    fun `a row elsewhere on the device does not belong`() {
        assertFalse(AppRoll.belongsToApp("Pictures/Holiday/"))
        assertFalse(AppRoll.belongsToApp("DCIM/Camera/"))
        assertFalse(AppRoll.belongsToApp(null))
    }

    @Test
    fun `a similarly named directory is not mistaken for the app roll`() {
        // "Pictures/BurstPickOld/" must not match; this is why belongsToApp
        // compares the whole path rather than using startsWith.
        assertFalse(AppRoll.belongsToApp("Pictures/BurstPickOld/"))
    }

    @Test
    fun `LIKE metacharacters in a name are escaped`() {
        // A bare % would match everything; if the album were ever renamed to
        // something containing a wildcard, the roll would list the whole device.
        assertEquals("100\\%", AppRoll.escapeLike("100%"))
        assertEquals("a\\_b", AppRoll.escapeLike("a_b"))
        assertEquals("a\\\\b", AppRoll.escapeLike("a\\b"))
    }
}
