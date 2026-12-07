package com.burstpick.camera.navigation

/**
 * Single-activity navigation graph (plan.md §4.2: `navigation/NavHost`).
 *
 * Routes are modelled as data rather than strings so the only way to reach a
 * screen is through a typed destination — a typo cannot produce a dead screen.
 */
sealed interface Destination {
    data object Camera : Destination
    data object Gallery : Destination
    data class Review(val batchId: String) : Destination
    data object Settings : Destination
    data object DevMode : Destination
}

object NavGraph {

    /** Bottom-bar destinations, in display order. */
    val primary: List<Destination> = listOf(Destination.Camera, Destination.Gallery, Destination.Settings)

    /**
     * Whether Back from one destination goes to [to].
     *
     * Review is deliberately *not* reachable from the gallery: it belongs to the
     * capture flow, and a stale batch id from history would open a directory
     * that no longer exists.
     */
    fun backFrom(from: Destination): Destination? = when (from) {
        Destination.Camera -> null
        Destination.Gallery -> Destination.Camera
        Destination.Settings -> Destination.Camera
        Destination.DevMode -> Destination.Settings
        is Destination.Review -> Destination.Camera
    }

    /** A batch id must be non-blank to navigate to review. */
    fun reviewFor(batchId: String): Destination? =
        if (batchId.isBlank()) null else Destination.Review(batchId)
}
