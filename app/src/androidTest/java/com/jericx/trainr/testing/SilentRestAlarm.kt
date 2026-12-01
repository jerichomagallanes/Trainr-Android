package com.jericx.trainr.testing

import com.jericx.trainr.domain.time.RestAlarm

// A screen test is about the screen: nothing is handed to the system to ring later.
object SilentRestAlarm : RestAlarm {
    override fun setFor(endsAtElapsedMillis: Long) = Unit
    override fun cancel() = Unit
}
