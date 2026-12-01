package com.jericx.trainr.domain.time

// What says a rest is over when the screen cannot: the phone is locked, or
// another app is in front. It is told when the rest ends, never asked to count.
interface RestAlarm {

    // The moment on the elapsed clock the rest now ends. A rest has one end,
    // so a later call replaces an earlier one.
    fun setFor(endsAtElapsedMillis: Long)

    // The rest was skipped, taken back or left behind: nothing is to be said,
    // and anything already said is taken down.
    fun cancel()
}
