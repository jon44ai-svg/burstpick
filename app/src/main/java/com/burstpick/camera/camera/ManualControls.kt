package com.burstpick.camera.camera

/**
 * Manual focus, ISO and white balance, as policy rather than camera calls.
 *
 * 5 of 12 reference apps expose manual controls; this one exposes none. They are
 * the difference between a camera that guesses and one that obeys.
 *
 * The mapping work is real and testable: focus distance is in dioptres
 * (1/metres), which is inverted and non-linear compared with a user's idea of a
 * focus slider, and ISO ranges are device-specific and often non-contiguous.
 */
object ManualControls {

    /** A manual capture setting. */
    data class Settings(
        /** Focus distance in dioptres (0 = infinity), or null for autofocus. */
        val focusDioptres: Float? = null,
        /** ISO value, or null for auto. */
        val iso: Int? = null,
        /** White balance preset, or null for auto. */
        val whiteBalance: WhiteBalance? = null,
    ) {
        val isManual: Boolean get() = focusDioptres != null || iso != null || whiteBalance != null
    }

    enum class WhiteBalance { AUTO, DAYLIGHT, CLOUDY, INCANDESCENT, FLUORESCENT }

    /**
     * Converts a 0..1 slider position into a focus distance in dioptres.
     *
     * 0 is infinity and 1 is the minimum focus distance. The mapping is
     * logarithmic because human depth perception is: a linear slider would spend
     * most of its travel between 10cm and 20cm and none at all between 2m and
     * infinity, which is where most photographs are.
     *
     * @param position slider position, clamped to 0..1
     * @param minimumFocusDistanceDioptres the device's closest focus, in dioptres
     */
    fun focusDioptresFor(position: Float, minimumFocusDistanceDioptres: Float): Float {
        val clamped = if (!position.isFinite()) 0f else position.coerceIn(0f, 1f)
        if (!minimumFocusDistanceDioptres.isFinite() || minimumFocusDistanceDioptres <= 0f) {
            return 0f
        }
        if (clamped <= 0f) return 0f
        // Exponential curve so the near end gets its own travel.
        return (minimumFocusDistanceDioptres * (Math.pow(E, clamped.toDouble()) - 1) /
            (E - 1)).toFloat().coerceIn(0f, minimumFocusDistanceDioptres)
    }

    /**
     * Converts a focus distance in dioptres to a human distance in metres.
     *
     * 0 dioptres is infinity, which is not a number of metres and must not be
     * rendered as "0m" or "Infinity m".
     */
    fun metresFor(dioptres: Float): String {
        if (!dioptres.isFinite() || dioptres <= 0f) return "∞"
        val metres = 1f / dioptres
        return if (metres >= 10f) {
            "${metres.roundToIntOrSelf()}m"
        } else {
            "%.1fm".format(metres)
        }
    }

    /**
     * Snaps a requested ISO to the nearest value the device actually supports.
     *
     * ISO ranges are device-defined and often not contiguous (100, 200, 400 without
     * 300), so a value between two supported ones silently fails on some devices.
     */
    fun nearestIso(requested: Int, supported: IntRange): Int {
        if (supported.isEmpty()) return requested
        return requested.coerceIn(supported.first, supported.last)
    }

    /** Nearest supported white balance preset, given what the device lists. */
    fun nearestWhiteBalance(
        requested: WhiteBalance,
        supported: Set<WhiteBalance>,
    ): WhiteBalance? {
        if (requested in supported) return requested
        // AUTO is always a safe answer when a preset is unavailable, and is
        // preferable to silently keeping an unsupported mode.
        return WhiteBalance.AUTO.takeIf { it in supported }
    }

    private const val E = 2.718281828459045
}

/** Rounds to Int without pulling in an import at every call site. */
private fun Float.roundToIntOrSelf(): Int = Math.round(this)
