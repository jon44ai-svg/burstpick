package com.burstpick.camera.camera

/**
 * Whether a saved frame should carry its location.
 *
 * 7 of 12 reference apps geotag, and this one captured no location at all. The
 * decision is separated from reading the GPS and from writing EXIF because both of
 * those need a device, while "may this photo be tagged?" is the part with privacy
 * consequences and is worth testing.
 */
object GeoTagPolicy {

    /** A location to write, or the absence of one. */
    data class Coordinate(val latitude: Double, val longitude: Double) {
        /**
         * Whether the pair is a real point on Earth.
         *
         * A fix of 0,0 is the classic "GPS returned nothing" value and is in the
         * Gulf of Guinea, so tagging it would put every photo there.
         */
        val isValid: Boolean
            get() = latitude.isFinite() && longitude.isFinite() &&
                latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
                !(latitude == 0.0 && longitude == 0.0)
    }

    /**
     * The coordinate that should be written to EXIF, or null for none.
     *
     * @param permissionGranted whether location access is currently held
     * @param userEnabled the user's own preference, so tagging is opt-in even
     *   with permission
     * @param coordinate the latest fix, if any
     */
    fun coordinateToWrite(
        permissionGranted: Boolean,
        userEnabled: Boolean,
        coordinate: Coordinate?,
    ): Coordinate? {
        if (!permissionGranted || !userEnabled) return null
        return coordinate?.takeIf { it.isValid }
    }

    /** Whether a photo can be tagged at all, for greying out the control. */
    fun isAvailable(permissionGranted: Boolean, userEnabled: Boolean): Boolean =
        permissionGranted && userEnabled
}
