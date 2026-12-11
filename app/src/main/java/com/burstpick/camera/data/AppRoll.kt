package com.burstpick.camera.data

/**
 * The `MediaStore` selection that restricts the in-app gallery to BurstPick's own
 * output.
 *
 * The app previously queried all of `MediaStore.Images` with `selection = null`,
 * so the "gallery" listed every photo on the device — the user's holiday snaps
 * mixed in with their burst frames, with no way to tell which was which. A camera
 * app's in-app roll is its own directory; the whole-device library is the system
 * gallery's job.
 *
 * The column name and directory are written as literals rather than read from
 * `MediaStore.Images.Media.RELATIVE_PATH` and `Environment.DIRECTORY_PICTURES`.
 * Those fields are `null` under the mockable `android.jar` used by JVM unit tests
 * (they are not inlined into the bytecode), so referencing them would make every
 * assertion here compare against null and prove nothing. The literal values are
 * fixed by the platform and are exactly what those constants resolve to on a
 * device.
 */
object AppRoll {

    /** Directory under `Pictures/` that this app writes to. */
    const val ALBUM_NAME = MediaStoreRepo.ALBUM_NAME

    /** The MediaStore column holding the directory a row lives in. */
    internal const val RELATIVE_PATH_COLUMN = "relative_path"

    /** The `Pictures` directory name as MediaStore stores it. */
    internal const val PICTURES_DIR = "Pictures"

    /**
     * SQL selection matching rows in this app's directory only.
     *
     * `RELATIVE_PATH` is stored with a trailing slash by MediaStore
     * (`Pictures/BurstPick/`), so the pattern must not anchor the end.
     */
    fun selection(): String = "$RELATIVE_PATH_COLUMN LIKE ?"

    /**
     * The argument for [selection].
     *
     * `LIKE` treats `%` and `_` as wildcards. The album name is a constant here so
     * neither can appear, but the helper escapes them anyway so a future rename
     * cannot silently turn the pattern into a broader match.
     */
    fun selectionArg(): String = "$PICTURES_DIR/" + escapeLike(ALBUM_NAME) + "%"

    /** Escapes LIKE metacharacters so a name is matched literally. */
    internal fun escapeLike(raw: String): String =
        raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    /**
     * Whether a row's `RELATIVE_PATH` belongs to this app.
     *
     * Used to reconcile rows returned by a broader query, and by tests, so the
     * matching rule is verified without a MediaStore.
     */
    fun belongsToApp(relativePath: String?): Boolean {
        if (relativePath == null) return false
        val expected = "$PICTURES_DIR/$ALBUM_NAME"
        return relativePath.trimEnd('/').equals(expected, ignoreCase = false)
    }
}
