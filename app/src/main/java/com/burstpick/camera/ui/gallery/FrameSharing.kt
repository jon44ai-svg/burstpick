package com.burstpick.camera.ui.gallery

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.burstpick.camera.data.ShareRules

/**
 * Shares a saved frame through the system share sheet.
 *
 * The URI is built from the MediaStore id rather than a file path: the app writes
 * through MediaStore, so a path may not exist outside its own sandbox on newer
 * Android, while a `content://` URI is exactly what other apps are allowed to read.
 *
 * Wrapped in runCatching because a device with no share target must not crash the
 * gallery — sharing is an affordance, not a core function.
 */
fun shareFrame(context: Context, mediaId: Long, displayName: String): Boolean {
    val target = ShareRules.ShareTarget(mediaId = mediaId, displayName = displayName)
    if (!ShareRules.canShare(target)) return false

    val uri: Uri = android.content.ContentUris.withAppendedId(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        target.mediaId,
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = ShareRules.mimeType()
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, ShareRules.subject())
        // Granting read access is what lets the receiving app open the stream;
        // without it the share appears to work and then fails to load.
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, ShareRules.subject()).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(chooser) }.isSuccess
}
