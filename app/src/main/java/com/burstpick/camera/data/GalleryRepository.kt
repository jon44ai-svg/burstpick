package com.burstpick.camera.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.MediaStore

/**
 * Reads the device gallery for M2.
 *
 * Queries `MediaStore` with a projection restricted to the three columns the UI
 * needs, ordered newest-first by the database rather than in memory — a 5,000
 * image gallery must not be fully materialised to sort it.
 */
class GalleryRepository(private val contentResolver: ContentResolver) {

    private val projection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.DATE_ADDED,
        MediaStore.Images.Media.DISPLAY_NAME,
    )

    /**
     * One page of the gallery, newest first.
     *
     * @return pairs of (id, dateAdded) ordered by the database. The UI pages
     *   through these with [MediaOrdering.page].
     */
    fun queryPage(limit: Int, offset: Int): List<MediaOrdering.Item> {
        val items = mutableListOf<MediaOrdering.Item>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        contentResolver.query(
            collection,
            projection,
            // Restricted to this app's own directory. A null selection here listed
            // every photo on the device, which is the system gallery's job, not an
            // in-app camera roll's.
            AppRoll.selection(),
            arrayOf(AppRoll.selectionArg()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC",
        )?.use { cursor ->
            if (cursor.moveToPosition(offset.coerceAtLeast(0))) {
                do {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                    val dateAdded =
                        cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED))
                    items += MediaOrdering.Item(id = id, dateAdded = dateAdded)
                } while (items.size < limit && cursor.moveToNext())
            }
        }
        return items
    }

    /** Content URI for opening one image full-screen (M2 viewer). */
    fun uriFor(id: Long): Uri =
        android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
}
