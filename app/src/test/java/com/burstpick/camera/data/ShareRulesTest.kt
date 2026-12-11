package com.burstpick.camera.data

import com.burstpick.camera.data.ShareRules.ShareTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareRulesTest {

    @Test
    fun `a saved frame can be shared`() {
        assertTrue(ShareRules.canShare(ShareTarget(mediaId = 42, displayName = "a.jpg")))
    }

    @Test
    fun `an unsaved frame cannot be shared`() {
        // MediaStore ids start at 1; 0 or negative is what an unsaved frame looks
        // like, and a content URI for it points at nothing.
        assertFalse(ShareRules.canShare(ShareTarget(0, "a.jpg")))
        assertFalse(ShareRules.canShare(ShareTarget(-1, "a.jpg")))
    }

    @Test
    fun `the mime type is jpeg`() {
        assertEquals("image/jpeg", ShareRules.mimeType())
    }

    @Test
    fun `the share subject is never blank`() {
        // Some targets render an empty title as a broken entry.
        assertTrue(ShareRules.subject().isNotBlank())
    }

    @Test
    fun `a disabled watermark produces no text`() {
        assertNull(ShareRules.watermarkText(enabled = false, appName = "BurstPick", timestamp = 1L))
    }

    @Test
    fun `an enabled watermark names the app`() {
        assertEquals(
            "BurstPick",
            ShareRules.watermarkText(enabled = true, appName = "BurstPick", timestamp = null),
        )
    }

    @Test
    fun `an enabled watermark can include the capture time`() {
        assertEquals(
            "BurstPick · 1700000000000",
            ShareRules.watermarkText(true, "BurstPick", 1700000000000L),
        )
    }

    @Test
    fun `a blank app name falls back rather than stamping whitespace`() {
        assertEquals("BurstPick", ShareRules.watermarkText(true, "   ", null))
    }
}
