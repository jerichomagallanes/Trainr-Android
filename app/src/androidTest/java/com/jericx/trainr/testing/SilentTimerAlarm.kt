package com.jericx.trainr.testing

import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.domain.time.TimerAlarm

// A screen test is about the screen: nothing is handed to the system to ring later.
object SilentTimerAlarm : TimerAlarm {
    override fun setFor(countdown: Countdown, endsAtElapsedMillis: Long) = Unit
    override fun cancel(countdown: Countdown) = Unit
}
