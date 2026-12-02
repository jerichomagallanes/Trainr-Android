package com.jericx.trainr.domain.time

// The countdown a workout has, and so the end there is to say: the rest
// between sets. Kept as a kind rather than assumed, so the alarm, its
// notification and the screen agree on which countdown they mean.
enum class Countdown { REST }

// What says a countdown is over when the screen cannot: the phone is locked,
// or another app is in front. It is told when each ends, never asked to count.
interface TimerAlarm {

    // The moment on the elapsed clock the countdown now ends. It has one end,
    // so a later call replaces an earlier one.
    fun setFor(countdown: Countdown, endsAtElapsedMillis: Long)

    // The countdown was skipped, paused, taken back or left behind: nothing is
    // to be said, and anything already said is taken down.
    fun cancel(countdown: Countdown)
}
