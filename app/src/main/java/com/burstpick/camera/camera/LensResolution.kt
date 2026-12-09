package com.burstpick.camera.camera

/**
 * Identifies which physical sensor is the ultra-wide, the main, and the telephoto.
 *
 * Why focal length and not a CameraX "lens category": `CameraSelector.Builder
 * .setLensCategory` exists in camera-core 1.7.0 but is annotated
 * `@RestrictTo(LIBRARY_GROUP)`, so lint rejects it from an app module — it is not
 * third-party API. `setPhysicalCameraId` **is** public, and
 * `CameraCharacteristics.getPhysicalCameraIds()` plus
 * `LENS_INFO_AVAILABLE_FOCAL_LENGTHS` are public platform API. So the lens has to
 * be identified by its own focal length rather than by a vendor category label.
 *
 * Pure maths, so the classification is unit-testable without a camera.
 */
object LensResolution {

    /**
     * Classifies each focal length as seen from one logical camera.
     *
     * The main sensor is the one whose focal length is closest to the geometric
     * median of the set: on a three-lens phone that is the middle lens, and on a
     * two-lens phone the shorter of the two is ultra-wide.
     *
     * @param focalLengthsMm focal length of each physical camera, in millimetres
     * @return category per index, or an empty list if there is nothing to classify
     */
    fun classify(focalLengthsMm: List<Float>): List<ZoomLadder.LensCategory> {
        if (focalLengthsMm.isEmpty()) return emptyList()
        val usable = focalLengthsMm.filter { it.isFinite() && it > 0f }
        // Every value unreadable: the device still has the camera(s) it reported,
        // so treat them all as the default lens. Returning an empty list here would
        // make the caller think the device has no camera at all.
        if (usable.isEmpty()) {
            return List(focalLengthsMm.size) { ZoomLadder.LensCategory.DEFAULT }
        }
        if (usable.size == 1) return List(focalLengthsMm.size) { ZoomLadder.LensCategory.DEFAULT }

        val sorted = usable.sorted()
        // Geometric median keeps the main sensor the main sensor even when a
        // telephoto is 10x the wide rather than 2x.
        val median = sorted[sorted.size / 2]

        return focalLengthsMm.map { fl ->
            when {
                !fl.isFinite() || fl <= 0f -> ZoomLadder.LensCategory.DEFAULT
                // 15% band around the median, so two near-identical sensors are not
                // reported as ultra-wide and telephoto.
                fl < median * 0.85f -> ZoomLadder.LensCategory.ULTRA_WIDE
                fl > median * 1.15f -> ZoomLadder.LensCategory.TELEPHOTO
                else -> ZoomLadder.LensCategory.DEFAULT
            }
        }
    }

    /**
     * Orders lenses widest first and drops duplicates, so the zoom ladder maps
     * rising ratios onto progressively narrower sensors.
     *
     * @param ids physical camera ids, index-aligned with [focalLengthsMm]
     */
    fun orderedLenses(
        ids: List<String>,
        focalLengthsMm: List<Float>,
    ): List<Pair<String, ZoomLadder.LensCategory>> {
        if (ids.size != focalLengthsMm.size) return emptyList()
        val categories = classify(focalLengthsMm)
        if (categories.isEmpty()) return emptyList()
        return ids.zip(focalLengthsMm)
            .mapIndexed { i, (id, fl) -> Triple(id, fl, categories[i]) }
            .sortedBy { it.second }
            .distinctBy { it.third }
            .map { it.first to it.third }
    }
}
