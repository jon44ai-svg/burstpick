package com.burstpick.camera.data

/**
 * Save-to-MediaStore planning (plan.md M5).
 *
 * `ContentResolver.insert` and file copying are Android APIs, but *what* gets
 * written and in what order is pure logic, and it carries the failure rules the
 * plan cares about: the batch cache is deleted only after every kept frame has
 * been saved successfully, and a partial failure keeps the cache so the user can
 * retry instead of losing their frames.
 */
object SavePlan {

    /** One write the adapter must perform. */
    data class Write(
        val sourcePath: String,
        val displayName: String,
        val frameIndex: Int,
    )

    /**
     * Ordered writes for the kept frames, plus whether the cache may be cleared.
     *
     * Order follows rank, so the first file written is the Best frame.
     */
    data class Plan(
        val writes: List<Write>,
        /** True only when there is at least one write to perform. */
        val mayClearCacheAfterwards: Boolean,
    )

    /**
     * @param kept ranked frames the user kept, highest rank first
     * @param batchId batch directory name, used in the saved filename
     * @param alreadySaved frame indices already persisted on a previous attempt
     */
    fun forKeptFrames(
        kept: List<Pair<Int, String>>,
        batchId: String,
        alreadySaved: Set<Int> = emptySet(),
    ): Plan {
        val writes = kept
            .filter { (index, _) -> index !in alreadySaved }
            .map { (index, path) ->
                Write(
                    sourcePath = path,
                    displayName = MediaNaming.savedFileName(batchId, index),
                    frameIndex = index,
                )
            }
        return Plan(writes = writes, mayClearCacheAfterwards = writes.isNotEmpty())
    }

    /**
     * Whether the cache may be deleted after [succeeded] of [planned] writes.
     *
     * Deleting the cache when a write failed would destroy the user's frames with
     * nothing in the gallery to show for it, so the plan requires that this is
     * false unless every write succeeded.
     */
    fun canClearCache(planned: Int, succeeded: Int): Boolean =
        planned > 0 && succeeded >= planned

    /** Duplicate display names would silently overwrite each other in MediaStore. */
    fun hasDuplicateNames(plan: Plan): Boolean =
        plan.writes.map { it.displayName }.toSet().size != plan.writes.size
}
