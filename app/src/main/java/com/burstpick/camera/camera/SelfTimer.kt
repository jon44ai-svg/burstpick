package com.burstpick.camera.camera

/**
 * Self-timer options.
 *
 * Off, 3s and 10s are the three the reference apps offer; arbitrary values are not
 * worth a slider, because a timer's purpose is a short, predictable delay the user
 * can plan a pose around.
 *
 * The countdown itself lives in the UI as a Compose effect. What is testable here
 * is the *policy*: which options exist, what the next option is, and whether a
 * capture should be delayed at all.
 */
object SelfTimer {

    enum class Option(val seconds: Int) {
        OFF(0),
        THREE(3),
        TEN(10),
    }

    /** Next option in the cycle, in the order a button should walk. */
    fun next(current: Option): Option {
        val order = Option.entries
        return order[(order.indexOf(current) + 1).mod(order.size)]
    }

    /**
     * Whether pressing the shutter should start a countdown.
     *
     * Kept as a function rather than `option != OFF` at the call site so the
     * intent is named and the OFF case cannot be forgotten in one of the two
     * capture paths (photo and burst).
     */
    fun shouldDelay(option: Option): Boolean = option.seconds > 0

    /** Milliseconds the countdown should run for. */
    fun delayMs(option: Option): Long = option.seconds * 1000L

    fun label(option: Option): String =
        if (option == Option.OFF) "Timer off" else "${option.seconds}s"
}
