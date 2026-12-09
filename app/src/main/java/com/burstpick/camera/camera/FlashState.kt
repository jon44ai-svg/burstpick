package com.burstpick.camera.camera

/**
 * Flash and torch state.
 *
 * The camera screen had a flash *icon* that did nothing: it rendered greyed-out
 * text with no handler, so there was no way to turn flash on at all. This is the
 * state that makes the icon real.
 *
 * Flash mode and torch are deliberately separate controls. Flash fires once per
 * capture; torch is a continuous light that stays on for framing in the dark.
 * Conflating them is the usual mistake — a torch left on drains the battery while
 * the user thinks they only enabled "flash".
 */
data class FlashState(
    val mode: FlashMode = FlashMode.AUTO,
    val torchOn: Boolean = false,
    /** Whether the bound camera reports a flash unit at all. */
    val available: Boolean = false,
) {
    enum class FlashMode { OFF, AUTO, ON, TORCH }

    /**
     * Next mode in the cycle a shutter-row button walks through.
     *
     * On a device with no flash unit every mode collapses to OFF: cycling through
     * states that cannot happen is worse than a button that does nothing visible,
     * because it implies the flash fired.
     */
    fun next(): FlashState {
        if (!available) return copy(mode = FlashMode.OFF, torchOn = false)
        val order = listOf(FlashMode.OFF, FlashMode.AUTO, FlashMode.ON, FlashMode.TORCH)
        val nextMode = order[(order.indexOf(mode) + 1).mod(order.size)]
        return copy(mode = nextMode, torchOn = nextMode == FlashMode.TORCH)
    }

    /** The mode actually usable for a capture (torch is not a per-shot mode). */
    fun captureMode(): FlashMode =
        if (!available) FlashMode.OFF else if (mode == FlashMode.TORCH) FlashMode.ON else mode

    fun label(): String = if (!available) "Flash unavailable" else when (mode) {
        FlashMode.OFF -> "Flash off"
        FlashMode.AUTO -> "Flash auto"
        FlashMode.ON -> "Flash on"
        FlashMode.TORCH -> "Torch on"
    }
}
