package com.jericx.trainr.presentation.workout.model

// A countdown that knows when it ends rather than counting ticks: a late tick,
// or a spell in the background, otherwise loses time for good.
data class ExerciseTimerUi(
    val position: Int,
    val remainingSeconds: Int,
    val isRunning: Boolean,
    val totalSeconds: Int = remainingSeconds,
    // The row the countdown was started on: a reload may leave a different
    // movement at that position, and the hold must not follow it there.
    val exerciseId: Long = 0,
    // The set being held. What the countdown measured is that set's and no
    // other's, whichever set is next by the time it runs out.
    val setNumber: Int = 0,
    // Null while paused, when remainingSeconds is the truth instead.
    val endsAtMillis: Long? = null,
    val isFinished: Boolean = false,
    // A hold that does not say how long is timed the other way: up from
    // nothing, until it is stopped. Then the two below are the truth, and
    // there is no end for the countdown's fields to describe.
    val countsUp: Boolean = false,
    val elapsedSeconds: Int = 0,
    // Null while paused, when elapsedSeconds is the truth instead.
    val runningSinceMillis: Long? = null
) {
    val display: String
        get() = (if (countsUp) elapsedSeconds else remainingSeconds).let { shown ->
            "${shown / SECONDS_PER_MINUTE}:" + (shown % SECONDS_PER_MINUTE).toString().padStart(2, '0')
        }

    // What an open hold has been held for. Whole seconds, rounded down: a
    // second is counted once it has been held.
    fun elapsed(nowMillis: Long): Int {
        val since = runningSinceMillis ?: return elapsedSeconds
        return ((nowMillis - since) / MILLIS_PER_SECOND).coerceIn(0L, MAX_OPEN_SECONDS.toLong()).toInt()
    }

    // Left running that long, nobody is holding anything any more.
    val hasRunItsCourse: Boolean get() = countsUp && elapsedSeconds >= MAX_OPEN_SECONDS

    // Whole seconds, rounded up: zero only once the interval has truly ended.
    fun remaining(nowMillis: Long): Int {
        val endsAt = endsAtMillis ?: return remainingSeconds
        val left = endsAt - nowMillis
        return ((left + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).coerceAtLeast(0).toInt()
    }

    fun advanced(nowMillis: Long) = if (countsUp) {
        copy(elapsedSeconds = elapsed(nowMillis))
    } else {
        copy(remainingSeconds = remaining(nowMillis))
    }

    fun paused(nowMillis: Long) = if (countsUp) {
        copy(elapsedSeconds = elapsed(nowMillis), isRunning = false, runningSinceMillis = null)
    } else {
        copy(remainingSeconds = remaining(nowMillis), isRunning = false, endsAtMillis = null)
    }

    fun resumed(nowMillis: Long) = if (countsUp) {
        copy(isRunning = true, runningSinceMillis = nowMillis - elapsedSeconds * MILLIS_PER_SECOND)
    } else {
        copy(isRunning = true, endsAtMillis = nowMillis + remainingSeconds * MILLIS_PER_SECOND)
    }

    fun finished() = copy(
        remainingSeconds = 0,
        isRunning = false,
        endsAtMillis = null,
        isFinished = true
    )

    fun reset() = copy(
        remainingSeconds = totalSeconds,
        isRunning = false,
        endsAtMillis = null,
        isFinished = false,
        elapsedSeconds = 0,
        runningSinceMillis = null
    )

    companion object {
        fun running(
            position: Int,
            exerciseId: Long,
            setNumber: Int,
            totalSeconds: Int,
            nowMillis: Long
        ) =
            ExerciseTimerUi(
                position = position,
                remainingSeconds = totalSeconds,
                isRunning = true,
                totalSeconds = totalSeconds,
                exerciseId = exerciseId,
                setNumber = setNumber,
                endsAtMillis = nowMillis + totalSeconds * MILLIS_PER_SECOND
            )

        // For a hold that says no length: counted up from nothing.
        fun countingUp(position: Int, exerciseId: Long, setNumber: Int, nowMillis: Long) =
            ExerciseTimerUi(
                position = position,
                remainingSeconds = 0,
                isRunning = true,
                exerciseId = exerciseId,
                setNumber = setNumber,
                countsUp = true,
                runningSinceMillis = nowMillis
            )

        const val MAX_OPEN_SECONDS = 3600
        private const val SECONDS_PER_MINUTE = 60
        private const val MILLIS_PER_SECOND = 1000L
    }
}
