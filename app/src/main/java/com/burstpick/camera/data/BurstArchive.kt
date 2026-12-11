package com.burstpick.camera.data

import kotlinx.serialization.Serializable

/**
 * A record of one finished burst, kept after its cache directory is deleted.
 *
 * The app deleted `cacheDir/batch_*` as soon as the user tapped Save, so a burst
 * was unreachable the moment it finished: no way to re-open it, compare frames
 * again, or check what the scorer decided. Only the MediaStore copies survived,
 * stripped of their ranking.
 *
 * This is the durable half — metadata and paths, not pixels. The pixels live in
 * MediaStore once saved, which is what keeps the archive small enough to keep
 * indefinitely.
 */
@Serializable
data class BurstRecord(
    /** Directory name the burst was captured into, e.g. `batch_20261209_101500_0`. */
    val batchId: String,
    /** Epoch millis of capture. */
    val createdAt: Long,
    /** Frame indices ranked best-first. */
    val rankedFrameIndices: List<Int>,
    /** The top-ranked frame index, or null for a burst with no usable frames. */
    val bestFrameIndex: Int?,
    /** Frames the user kept; empty when review was abandoned. */
    val keptFrameIndices: List<Int>,
    /** Display names in MediaStore, index-aligned with [rankedFrameIndices]. */
    val savedDisplayNames: List<String>,
)

/**
 * The burst history index.
 *
 * Pure list operations so retention and ordering are testable without a
 * filesystem. The store persists the result; this decides what belongs in it.
 */
object BurstArchive {

    /** How many finished bursts to retain. */
    const val MAX_RECORDS = 50

    /**
     * Adds [record] to [existing], newest first, dropping the oldest beyond
     * [MAX_RECORDS].
     *
     * A repeat of the same batch replaces the earlier entry rather than
     * duplicating it: saving a burst twice (keep more frames, try again) must not
     * produce two history rows for one capture.
     */
    fun add(existing: List<BurstRecord>, record: BurstRecord, max: Int = MAX_RECORDS): List<BurstRecord> =
        (listOf(record) + existing.filter { it.batchId != record.batchId })
            .sortedByDescending { it.createdAt }
            .take(max.coerceAtLeast(1))

    /** Removes a record by id, for a burst the user explicitly deleted. */
    fun remove(existing: List<BurstRecord>, batchId: String): List<BurstRecord> =
        existing.filter { it.batchId != batchId }

    /**
     * Records whose saved files can no longer be found, so the UI can prune them
     * instead of showing tiles that open nothing.
     *
     * A record with no saved names is a burst that was never saved and is not
     * reported as stale — it has nothing to be stale about.
     */
    fun staleRecords(
        existing: List<BurstRecord>,
        exists: (String) -> Boolean,
    ): List<BurstRecord> = existing.filter { record ->
        record.savedDisplayNames.isNotEmpty() && record.savedDisplayNames.none(exists)
    }
}
