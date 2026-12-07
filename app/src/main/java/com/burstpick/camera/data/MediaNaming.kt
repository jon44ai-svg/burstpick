package com.burstpick.camera.data

/**
 * Gallery ordering and paging (plan.md M2).
 *
 * Pure so the 5,000-image gallery's ordering and the pager that must cover every
 * item exactly once are testable without MediaStore.
 */
object MediaOrdering {

    data class Item(val id: Long, val dateAdded: Long)

    /**
     * Newest first, ties broken by **id descending**.
     *
     * Burst captures routinely share a `DATE_ADDED` second, and MediaStore does
     * not promise a stable order for equal keys — without the id tie-break the
     * gallery would reshuffle between queries.
     */
    fun newestFirst(items: List<Item>): List<Item> =
        items.sortedWith(compareByDescending<Item> { it.dateAdded }.thenByDescending { it.id })

    /**
     * One page of [ordered], clamped defensively.
     *
     * A negative page is treated as the first page and a non-positive page size
     * yields empty rather than looping forever in a pager that advances by size.
     */
    fun page(ordered: List<Item>, page: Int, pageSize: Int): List<Item> {
        if (pageSize <= 0) return emptyList()
        val start = (page.coerceAtLeast(0)).toLong() * pageSize
        if (start >= ordered.size) return emptyList()
        val from = start.toInt()
        val to = minOf(from + pageSize, ordered.size)
        return ordered.subList(from, to)
    }
}

/**
 * Filenames and directory names for batches and frames (plan.md M3 + M5).
 *
 * Used for `cacheDir/batch_<ts>/frame_000.jpg` and for the name a kept frame
 * gets in `MediaStore/Pictures/BurstPick/`.
 */
object MediaNaming {

    /**
     * Batch directory name, including a sequence suffix so two bursts in the
     * same second cannot collide (plan.md M3 lists timestamp collisions as a
     * known risk).
     */
    fun batchDirectoryName(timestampMs: Long, sequence: Int): String =
        "batch_${sanitise(timestampMs.toString())}_${sanitise(sequence.toString())}"

    /**
     * Frame filename, zero padded to three digits so lexical sort matches frame
     * order (unpadded, `frame_10.jpg` sorts before `frame_2.jpg`).
     */
    fun frameFileName(frameIndex: Int): String =
        "frame_" + frameIndex.coerceAtLeast(0).toString().padStart(3, '0') + ".jpg"

    /**
     * Filename for a frame copied into MediaStore, carrying the batch id and
     * frame number so a saved image can be traced back to its burst.
     */
    fun savedFileName(batchId: String, frameIndex: Int): String =
        "BurstPick_${sanitise(batchId)}_" + frameIndex.coerceAtLeast(0).toString().padStart(3, '0') + ".jpg"

    /**
     * Strips anything that could escape a directory or break a path.
     *
     * Batch ids are persisted in `score.json` and re-read later, so they are
     * untrusted input: a value containing `/` or `..` must not be able to write
     * outside the intended directory.
     */
    private fun sanitise(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)
}
