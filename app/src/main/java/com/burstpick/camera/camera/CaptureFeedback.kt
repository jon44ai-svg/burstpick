package com.burstpick.camera.camera

/**
 * Decides what feedback a capture should give.
 *
 * Every reference camera app acknowledges the shutter — 7 of 12 animate it — and
 * this one gave none: no animation, no sound, no haptic, so a burst of ten frames
 * felt like nothing happening.
 *
 * The policy is separated from the Compose effects so it is testable: "which
 * feedback" is a decision, while "how to animate" is a UI detail.
 */
object CaptureFeedback {

    /** What the shutter should do on press. */
    data class Effect(
        val animateShutter: Boolean,
        val haptic: Boolean,
        /**
         * True when the screen should light up as a fill light, i.e. a front
         * camera with no hardware flash.
         */
        val screenFlash: Boolean,
    )

    /**
     * @param frontCamera whether the bound lens faces the user
     * @param flashAvailable whether the lens has a hardware flash unit
     * @param flashWillFire whether flash is on and would actually fire
     * @param enabled false when the shutter is disabled, so a press that does
     *   nothing must not imply it did
     */
    fun effectFor(
        frontCamera: Boolean,
        flashAvailable: Boolean,
        flashWillFire: Boolean,
        enabled: Boolean,
    ): Effect {
        if (!enabled) return Effect(false, false, false)
        return Effect(
            animateShutter = true,
            // Haptics confirm the press even when the user is looking at the
            // subject rather than the screen.
            haptic = true,
            // Only a front camera needs a screen fill: the rear one either has a
            // flash unit or the shot is not a selfie. Firing the screen when the
            // hardware flash is already going would wash the frame out.
            screenFlash = frontCamera && !flashAvailable && !flashWillFire,
        )
    }

    /** How long the screen flash stays up, in millis. */
    const val SCREEN_FLASH_DURATION_MS = 220L

    /** How long the shutter press animation runs, in millis. */
    const val SHUTTER_PULSE_MS = 120L
}
