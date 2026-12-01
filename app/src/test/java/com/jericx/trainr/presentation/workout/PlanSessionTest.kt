package com.jericx.trainr.presentation.workout

import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import org.junit.Test

// The session as the plan sees it: the one under way, which the bar at the
// foot of the plan leads back into, and what a finished one took, which its
// card shows.
class PlanSessionTest {

    private val nineOClock = 9 * HOUR

    private fun day(
        number: Int,
        startedAt: Long? = null,
        completedAt: Long? = null
    ) = WeeklyPlanDay(
        day = WorkoutDay(
            id = number.toLong(),
            dayNumber = number,
            title = "Day $number",
            status = when {
                completedAt != null -> WorkoutStatus.COMPLETED
                startedAt != null -> WorkoutStatus.IN_PROGRESS
                else -> WorkoutStatus.NOT_STARTED
            },
            duration = 30,
            exerciseCount = 1,
            equipment = emptyList(),
            exercises = listOf(
                WorkoutExercise(
                    name = "Rows",
                    sets = listOf(ExerciseSet(setNumber = 1, targetReps = 10, isCompleted = startedAt != null))
                )
            ),
            completedAt = completedAt,
            startedAt = startedAt
        ),
        dateMillis = 0
    )

    private fun week(vararg days: WeeklyPlanDay, ended: Boolean = false) =
        WeeklyPlanUiState(days = days.toList(), weekHasEnded = ended, hasPlan = true, hasLoaded = true)

    @Test
    fun aWeekNobodyHasStartedHasNoSessionUnderWay() {
        assertThat(week(day(1), day(3)).liveSession).isNull()
    }

    @Test
    fun aDayBegunAndNotFinishedIsTheSessionUnderWay() {
        val state = week(day(1), day(3, startedAt = nineOClock))

        assertThat(state.liveSession?.day?.dayNumber).isEqualTo(3)
        assertThat(state.liveSession?.sessionClock?.isRunning).isTrue()
    }

    @Test
    fun aFinishedDayIsNotUnderWay() {
        val state = week(day(1, startedAt = nineOClock, completedAt = nineOClock + 40 * MINUTE), day(3))

        assertThat(state.liveSession).isNull()
    }

    // Its days are records: nothing on them is being trained.
    @Test
    fun aWeekThatIsOverHasNoSessionUnderWay() {
        val state = week(day(1, startedAt = nineOClock), ended = true)

        assertThat(state.liveSession).isNull()
    }

    @Test
    fun ofTwoSessionsLeftOpenTheNewestIsTheOneUnderWay() {
        val state = week(day(1, startedAt = nineOClock), day(3, startedAt = nineOClock + HOUR))

        assertThat(state.liveSession?.day?.dayNumber).isEqualTo(3)
    }

    @Test
    fun aFinishedSessionKnowsWhatItTookInWholeMinutes() {
        val took = day(1, startedAt = nineOClock, completedAt = nineOClock + 40 * MINUTE + 1_000)

        assertThat(took.tookMinutes).isEqualTo(41)
    }

    @Test
    fun aSessionOverInSecondsStillTookAMinute() {
        val took = day(1, startedAt = nineOClock, completedAt = nineOClock + 20_000)

        assertThat(took.tookMinutes).isEqualTo(1)
    }

    // Nothing to show is better than a guess: a day finished before it was
    // timed, one still going, and one left standing for most of a day.
    @Test
    fun aDayThatWasNotTimedToAnEndTookNothingTheCardCanShow() {
        assertThat(day(1, completedAt = nineOClock).tookMinutes).isNull()
        assertThat(day(1, startedAt = nineOClock).tookMinutes).isNull()
        assertThat(day(1, startedAt = nineOClock, completedAt = nineOClock + 9 * HOUR).tookMinutes).isNull()
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
