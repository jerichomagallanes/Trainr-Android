package com.jericx.trainr.presentation.workout.model

// The pause between two sets, counted down from the tick that ended the first.
// It knows when it ends rather than counting ticks, as the exercise countdown
// does, so a spell in the background loses no time.
data class RestTimerUi(
    // The set whose tick started it: un-ticking that set is taking the rest back.
    val exerciseId: Long,
    val setNumber: Int,
    val totalSeconds: Int,
    val remainingSeconds: Int,
    val endsAtMillis: Long
) {
    val display: String
        get() = "${remainingSeconds / SECONDS_PER_MINUTE}:" +
            (remainingSeconds % SECONDS_PER_MINUTE).toString().padStart(2, '0')

    val fractionLeft: Float
        get() = if (totalSeconds <= 0) 0f else remainingSeconds.toFloat() / totalSeconds

    // Whole seconds, rounded up: zero only once the rest has truly ended.
    fun remaining(nowMillis: Long): Int {
        val left = endsAtMillis - nowMillis
        return ((left + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).coerceAtLeast(0).toInt()
    }

    fun advanced(nowMillis: Long) = copy(remainingSeconds = remaining(nowMillis))

    fun extended(seconds: Int, nowMillis: Long): RestTimerUi {
        val endsAt = endsAtMillis + seconds * MILLIS_PER_SECOND
        return copy(totalSeconds = totalSeconds + seconds, endsAtMillis = endsAt).advanced(nowMillis)
    }

    companion object {
        fun started(exerciseId: Long, setNumber: Int, seconds: Int, nowMillis: Long) = RestTimerUi(
            exerciseId = exerciseId,
            setNumber = setNumber,
            totalSeconds = seconds,
            remainingSeconds = seconds,
            endsAtMillis = nowMillis + seconds * MILLIS_PER_SECOND
        )

        private const val SECONDS_PER_MINUTE = 60
        private const val MILLIS_PER_SECOND = 1000L
    }
}
