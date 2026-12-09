package com.burstpick.camera.camera

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Horizon level from an accelerometer reading.
 *
 * 11 of the 12 reference apps show a level indicator, and it is the only
 * high-adoption guidance feature this app lacked. It is pure maths over a sensor
 * vector so the behaviour is testable without a device — which matters, because
 * the sensor itself cannot be exercised here.
 *
 * Axis convention (Android device coordinates, phone held in portrait to shoot):
 * X points right along the screen, Y points up toward the top of the screen, Z
 * out of the screen toward the user. Gravity therefore reads as **-Y** when the
 * phone is held level, not -Z: -Z is a phone lying flat on a table.
 */
object HorizonLevel {

    /** Degrees of roll beyond which the level is considered clearly tilted. */
    const val LEVEL_TOLERANCE_DEGREES = 1f

    /**
     * Roll in degrees: positive tilts right, negative tilts left, 0 is level.
     *
     * @param x accelerometer X, in m/s²
     * @param y accelerometer Y, in m/s²
     * @param z accelerometer Z, in m/s²
     * @return null when the reading is unusable, so the UI can hide the indicator
     *   rather than showing a stuck level
     */
    fun rollDegrees(x: Float, y: Float, z: Float): Float? {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
        val horizontal = sqrt(x * x + y * y)
        // Lying flat on a table gives x≈y≈0 and a large |z|. A roll angle derived
        // from that is noise, and the user is not framing a shot anyway.
        if (horizontal < MIN_HORIZONTAL_GRAVITY) return null
        // Negated Y so that "held level" is 0 degrees rather than 180: gravity
        // points along -Y when the phone is upright.
        return Math.toDegrees(atan2(x.toDouble(), -y.toDouble())).toFloat()
    }

    /** Whether the device is level enough to show the "level" state. */
    fun isLevel(rollDegrees: Float): Boolean =
        rollDegrees.isFinite() && abs(rollDegrees) <= LEVEL_TOLERANCE_DEGREES

    /**
     * Whether the device is tilted so far that "level" is not the useful signal —
     * the user is shooting portrait or upside down, where a level line is noise.
     */
    fun isBeyondUsefulRange(rollDegrees: Float): Boolean =
        !rollDegrees.isFinite() || abs(rollDegrees) > MAX_USEFUL_DEGREES

    /** Below this horizontal acceleration the reading is dominated by noise. */
    private const val MIN_HORIZONTAL_GRAVITY = 0.5f

    /** Past this roll the user is clearly not trying to hold the horizon. */
    private const val MAX_USEFUL_DEGREES = 45f
}
