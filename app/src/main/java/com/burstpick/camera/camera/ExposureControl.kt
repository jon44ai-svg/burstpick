package com.burstpick.camera.camera

/**
 * Exposure compensation and HDR, as policy rather than camera calls.
 *
 * Both are capabilities the app *reported* but never exposed: `hdrSupported` was
 * read into the UI state and then only used to grey out the wrong icon, and
 * exposure had no control at all. 8 of 12 reference apps offer exposure
 * compensation; 6 offer an HDR toggle.
 *
 * CameraX takes exposure as an index, not a stop value, so the mapping is the
 * part worth testing.
 */
object ExposureControl {

    /** Steps either side of zero. */
    const val MAX_STEPS = 2

    /** How many index steps correspond to one EV stop. */
    const val INDEX_PER_STOP = 3

    /** The index range for a device whose compensation range is [-2, +2] stops. */
    fun indexRange(stopsRange: ClosedFloatingPointRange<Float>): IntRange {
        val low = minOf(stopsRange.start, stopsRange.endInclusive)
        val high = maxOf(stopsRange.start, stopsRange.endInclusive)
        val lowIndex = Math.round(low * INDEX_PER_STOP)
        val highIndex = Math.round(high * INDEX_PER_STOP)
        // A device reporting a degenerate or inverted range must still yield a
        // usable, non-empty range rather than throwing at `coerceIn`.
        return if (highIndex < lowIndex) highIndex..lowIndex else lowIndex..highIndex
    }

    /**
     * Maps a desired EV offset to the nearest legal index for this device.
     *
     * Devices differ: some offer ±2 EV, some ±3, some only ±1. Requesting an
     * out-of-range EV silently fails on some devices and clamps on others, so the
     * clamp happens here, in one place.
     */
    fun indexFor(stops: Float, stopsRange: ClosedFloatingPointRange<Float>): Int {
        val range = indexRange(stopsRange)
        if (!stops.isFinite()) return 0.coerceIn(range)
        return Math.round(stops * INDEX_PER_STOP).coerceIn(range)
    }

    /** Human label: "+1", "0", "-0.7". */
    fun label(stops: Float): String {
        if (!stops.isFinite() || kotlin.math.abs(stops) < 0.05f) return "0"
        val rounded = Math.round(stops * 10) / 10f
        val sign = if (rounded > 0) "+" else ""
        // Trim a trailing ".0" so "+1" does not read as "+1.0".
        val text = if (rounded == rounded.toInt().toFloat()) {
            rounded.toInt().toString()
        } else {
            "%.1f".format(rounded)
        }
        return "$sign$text"
    }

    /** Clamps a requested EV into what the device can actually do. */
    fun clampStops(stops: Float, stopsRange: ClosedFloatingPointRange<Float>): Float {
        if (!stops.isFinite()) return 0f
        val low = minOf(stopsRange.start, stopsRange.endInclusive)
        val high = maxOf(stopsRange.start, stopsRange.endInclusive)
        if (low > high) return 0f
        return stops.coerceIn(low, high)
    }
}

/**
 * Whether HDR can actually be turned on.
 *
 * The distinction matters because a toggle that is present but does nothing is
 * worse than one that is visibly unavailable: the user shoots believing HDR is on.
 */
object HdrPolicy {

    enum class State { UNAVAILABLE, OFF, ON }

    /**
     * @param supported whether the bound camera reports HDR capability
     * @param requested the user's preference
     */
    fun state(supported: Boolean, requested: Boolean): State = when {
        !supported -> State.UNAVAILABLE
        requested -> State.ON
        else -> State.OFF
    }

    /** Whether the toggle should respond to taps at all. */
    fun canToggle(supported: Boolean): Boolean = supported

    /** Label for the control, which must say "unavailable" rather than "off". */
    fun label(state: State): String = when (state) {
        State.UNAVAILABLE -> "HDR unavailable"
        State.OFF -> "HDR off"
        State.ON -> "HDR on"
    }
}
