package com.jericx.trainr.presentation.workout

import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.domain.time.TimerAlarm

// Stands in for the system's alarm: it remembers what it was told and rings nothing.
class RecordingTimerAlarm : TimerAlarm {

    private val ends = mutableMapOf<Countdown, Long>()
    private val callsOff = mutableMapOf<Countdown, Int>()

    // Null when nothing is set for that countdown.
    fun endsAtMillis(countdown: Countdown): Long? = ends[countdown]

    fun timesCalledOff(countdown: Countdown): Int = callsOff[countdown] ?: 0

    override fun setFor(countdown: Countdown, endsAtElapsedMillis: Long) {
        ends[countdown] = endsAtElapsedMillis
    }

    override fun cancel(countdown: Countdown) {
        ends.remove(countdown)
        callsOff[countdown] = timesCalledOff(countdown) + 1
    }
}
