package com.jericx.trainr.presentation.workout

import com.jericx.trainr.domain.time.RestAlarm

// Stands in for the system's alarm: it remembers what it was told and rings nothing.
class RecordingRestAlarm : RestAlarm {

    // Null when nothing is set.
    var endsAtMillis: Long? = null
        private set
    var timesCalledOff = 0
        private set

    override fun setFor(endsAtElapsedMillis: Long) {
        endsAtMillis = endsAtElapsedMillis
    }

    override fun cancel() {
        endsAtMillis = null
        timesCalledOff++
    }
}
