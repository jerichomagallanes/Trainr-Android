package com.jericx.trainr.domain.time

// Time since the device booted, not the wall clock: a rest measures an
// interval, and a clock the system or the person can set would cut it short or
// stretch it.
fun interface ElapsedClock {
    fun elapsedMillis(): Long
}
