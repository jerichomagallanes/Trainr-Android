package com.jericx.trainr.presentation.workout.model

// How long today's session has taken: counted from the first thing done, on
// the wall clock so it carries on through leaving the screen or the app, and
// standing still once the day is finished.
data class SessionClockUi(
    val startedAtMillis: Long,
    // Null while the session is still going.
    val endedAtMillis: Long? = null
) {
    val isRunning: Boolean get() = endedAtMillis == null

    // Null when there is nothing honest to show: a clock set back behind the
    // start, or a session left so long that it is no longer one being trained.
    fun seconds(nowMillis: Long): Int? {
        val span = (endedAtMillis ?: nowMillis) - startedAtMillis
        return if (span < 0 || span >= STALE_AFTER_MILLIS) null else (span / MILLIS_PER_SECOND).toInt()
    }

    // What a finished session took, in whole minutes and never fewer than
    // one. Null while it is still going, and whenever seconds() is.
    val tookMinutes: Int?
        get() = endedAtMillis?.let { seconds(it) }
            ?.let { ((it + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE).coerceAtLeast(1) }

    companion object {
        // The clock of a day, when it has one: a day begun.
        fun of(startedAtMillis: Long?, completedAtMillis: Long?): SessionClockUi? =
            startedAtMillis?.let { SessionClockUi(it, completedAtMillis) }

        // Minutes and seconds, and hours only once there is one.
        fun display(seconds: Int): String {
            val hours = seconds / SECONDS_PER_HOUR
            val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
            val rest = (seconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')
            return if (hours == 0) "$minutes:$rest" else "$hours:${minutes.toString().padStart(2, '0')}:$rest"
        }

        const val STALE_AFTER_MILLIS = 4 * 60 * 60 * 1000L
        private const val MILLIS_PER_SECOND = 1000L
        private const val SECONDS_PER_MINUTE = 60
        private const val SECONDS_PER_HOUR = 3600
    }
}
