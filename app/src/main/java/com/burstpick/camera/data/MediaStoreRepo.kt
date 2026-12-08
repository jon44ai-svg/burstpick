package com.burstpick.camera.data

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Copies kept frames into `MediaStore/Pictures/BurstPick/` (plan.md M5).
 *
 * Uses `RELATIVE_PATH`, so the target is public on API 29+ with no write
 * permission — which is why the manifest declares `READ_MEDIA_IMAGES` only.
 * Whether the cache may be cleared is decided by [SavePlan], not here.
 */
class MediaStoreRepo(private val contentResolver: ContentResolver) {

    /**
     * Writes one frame.
     *
     * @return true only when a row was inserted *and* the bytes were copied.
     *   A false result must leave the cache intact (see `SavePlan.canClearCache`).
     */
    fun save(source: File, displayName: String): Boolean {
        if (!source.isFile || source.length() == 0L) return false

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/$ALBUM_NAME",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri: Uri? = contentResolver.insert(collection, values)
        if (uri == null) return false

        return try {
            contentResolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: return false

            contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
            true
        } catch (e: Exception) {
            // A partial row would appear in the gallery as a broken image, so it
            // is removed rather than left behind. The delete itself may fail
            // (the row may never have been committed), which is not actionable.
            try {
                contentResolver.delete(uri, null, null)
            } catch (_: Exception) {
                // Nothing further to do: the save already failed.
            }
            false
        }
    }

    /**
     * Writes every planned frame, stopping at the first failure.
     *
     * Stopping matters: continuing after a failure would report a count that
     * disagrees with what is actually in the gallery.
     */
    fun saveAll(writes: List<SavePlan.Write>): Int {
        var succeeded = 0
        for (write in writes) {
            if (!save(File(write.sourcePath), write.displayName)) return succeeded
            succeeded++
        }
        return succeeded
    }

    companion object {
        const val ALBUM_NAME = "BurstPick"
    }
}
