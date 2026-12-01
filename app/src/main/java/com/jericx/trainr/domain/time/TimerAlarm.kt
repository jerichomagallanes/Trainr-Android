package com.jericx.trainr.domain.time

// The two countdowns a workout has, and so the two ends there are to say: the
// rest between sets, and a set that is itself a span of time.
enum class Countdown { REST, HOLD }

// What says a countdown is over when the screen cannot: the phone is locked,
// or another app is in front. It is told when each ends, never asked to count.
// The two are kept apart, because a rest can be running while a hold is.
interface TimerAlarm {

    // The moment on the elapsed clock the countdown now ends. It has one end,
    // so a later call replaces an earlier one.
    fun setFor(countdown: Countdown, endsAtElapsedMillis: Long)

    // The countdown was skipped, paused, taken back or left behind: nothing is
    // to be said, and anything already said is taken down.
    fun cancel(countdown: Countdown)
}
