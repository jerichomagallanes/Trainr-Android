package com.jericx.trainr.presentation.workout

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.purchases.AdjustmentAllowance
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.domain.time.ElapsedClock
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

// The pause between sets. Nobody starts it: it follows a tick, runs for as
// long as that movement asks, and writes nothing.
@OptIn(ExperimentalCoroutinesApi::class)
class RestBetweenSetsTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun exercise(id: Long, key: String, rest: Int?, superset: Int? = null) = WorkoutExercise(
        id = id,
        exerciseKey = key,
        name = key,
        measure = ExerciseMeasure.WEIGHT_AND_REPS,
        sets = listOf(
            ExerciseSet(id = id * 10, setNumber = 1, targetReps = 10, targetWeightKg = 20f),
            ExerciseSet(id = id * 10 + 1, setNumber = 2, targetReps = 10, targetWeightKg = 20f)
        ),
        durationMinutes = 5,
        restTime = rest,
        supersetGroup = superset
    )

    private fun plan(vararg exercises: WorkoutExercise) = WeeklyWorkoutPlan(
        id = 7,
        userId = 1,
        weekNumber = 1,
        title = "Week",
        startDateMillis = WorkoutWeek.startOfDay(),
        workoutDays = listOf(
            WorkoutDay(
                id = 21,
                dayNumber = 1,
                title = "Today",
                status = WorkoutStatus.NOT_STARTED,
                duration = 20,
                exerciseCount = exercises.size,
                equipment = emptyList(),
                exercises = exercises.toList()
            )
        )
    )

    private fun TestScope.viewModel(
        plan: WeeklyWorkoutPlan,
        alarm: RecordingTimerAlarm = RecordingTimerAlarm(),
        clock: ElapsedClock = ElapsedClock { testScheduler.currentTime }
    ): RoutineDetailViewModel {
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(plan))
        }
        val adjustments = mockk<AdjustmentRepository>(relaxed = true).also {
            coEvery { it.getOutcome(any()) } returns null
            coEvery { it.getActiveAdjustment(any()) } returns null
        }
        return RoutineDetailViewModel(
            SavedStateHandle(
                mapOf(
                    Screen.RoutineDetail.ARG_DAY_NUMBER to 1,
                    Screen.RoutineDetail.ARG_WEEK_NUMBER to Screen.RoutineDetail.LATEST_WEEK
                )
            ),
            repository,
            adjustments,
            mockk<AdjustmentAllowance>(relaxed = true),
            SampleWorkoutData.catalog,
            clock,
            WallClock { System.currentTimeMillis() },
            alarm
        ).also { advanceUntilIdle() }
    }

    private fun RoutineDetailViewModel.exercise(position: Int): ExerciseUi =
        uiState.value.routine.exercises.first { it.position == position }

    private fun RoutineDetailViewModel.tick(position: Int, setNumber: Int, done: Boolean = true) {
        val set = exercise(position).sets.first { it.setNumber == setNumber }
        updateSet(position, set.copy(isCompleted = done))
    }

    private val rows = exercise(30, "bent_over_row", rest = 90)
    private val squats = exercise(31, "goblet_squat", rest = 60)

    @Test
    fun tickingASetStartsTheRestThatMovementAsksFor() = runTest {
        val viewModel = viewModel(plan(rows, squats))

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        assertThat(viewModel.uiState.value.rest?.remainingSeconds).isEqualTo(90)

        advanceTimeBy(30_000)
        runCurrent()
        assertThat(viewModel.uiState.value.rest?.remainingSeconds).isEqualTo(60)
    }

    @Test
    fun theRestEndsItselfAndSaysSoOnce() = runTest {
        val viewModel = viewModel(plan(rows, squats))
        var announced = 0
        val listening = launch { viewModel.restFinished.collect { announced++ } }
        runCurrent()

        viewModel.tick(position = 2, setNumber = 1)
        advanceTimeBy(61_000)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(announced).isEqualTo(1)
        // It ticked nothing and wrote nothing: the next set is still to do.
        assertThat(viewModel.exercise(2).sets[1].isCompleted).isFalse()
        listening.cancel()
    }

    @Test
    fun aMovementWhoseRestIsOffStartsNone() = runTest {
        val viewModel = viewModel(plan(exercise(30, "bent_over_row", rest = 0), squats))

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
    }

    @Test
    fun unTickingTheSetTakesItsRestBack() = runTest {
        val viewModel = viewModel(plan(rows, squats))

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.tick(position = 1, setNumber = 1, done = false)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
    }

    @Test
    fun theSetThatEndsTheSessionIsFollowedByNoRest() = runTest {
        val viewModel = viewModel(plan(rows))

        viewModel.tick(position = 1, setNumber = 1)
        viewModel.tick(position = 1, setNumber = 2)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
    }

    @Test
    fun moreTimeIsAddedAStepAtATimeAndSkippingEndsItQuietly() = runTest {
        val viewModel = viewModel(plan(rows, squats))
        var announced = 0
        val listening = launch { viewModel.restFinished.collect { announced++ } }
        runCurrent()

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.extendRest()
        assertThat(viewModel.uiState.value.rest?.remainingSeconds)
            .isEqualTo(90 + RoutineDetailViewModel.REST_STEP_SECONDS)

        viewModel.skipRest()
        advanceTimeBy(200_000)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(announced).isEqualTo(0)
        listening.cancel()
    }

    // Back to back means no rest between the two, and the screen goes to the
    // one still to do. The rest comes when the round is finished.
    @Test
    fun inASupersetTheRestWaitsForTheRound() = runTest {
        val viewModel = viewModel(
            plan(
                exercise(30, "bent_over_row", rest = 90, superset = 1),
                exercise(31, "goblet_squat", rest = 60, superset = 1)
            )
        )
        assertThat(viewModel.exercise(1).supersetLetter).isEqualTo(0)
        assertThat(viewModel.exercise(2).supersetLetter).isEqualTo(0)

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(viewModel.uiState.value.scrollToPosition).isEqualTo(2)

        viewModel.tick(position = 2, setNumber = 1)
        runCurrent()
        assertThat(viewModel.uiState.value.rest?.remainingSeconds).isEqualTo(60)
    }

    // A group one movement belongs to on its own is not a superset.
    @Test
    fun aMovementLeftAloneInItsSupersetRestsLikeAnyOther() = runTest {
        val viewModel = viewModel(plan(exercise(30, "bent_over_row", rest = 90, superset = 1), squats))

        assertThat(viewModel.exercise(1).supersetLetter).isNull()
        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()

        assertThat(viewModel.uiState.value.rest?.remainingSeconds).isEqualTo(90)
    }

    // The screen stops counting when the phone sleeps, so the end of the rest
    // is handed to the system as well, for the lock screen to say.
    @Test
    fun theAlarmIsSetForTheMomentTheRestEnds() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(rows, squats), alarm)
        val started = testScheduler.currentTime

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()

        assertThat(alarm.endsAtMillis(Countdown.REST)).isEqualTo(started + 90_000)
    }

    @Test
    fun moreTimeMovesTheAlarmWithTheRest() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(rows, squats), alarm)
        val started = testScheduler.currentTime

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.extendRest()

        assertThat(alarm.endsAtMillis(Countdown.REST))
            .isEqualTo(started + (90 + RoutineDetailViewModel.REST_STEP_SECONDS) * 1000L)
    }

    @Test
    fun aRestThatIsSkippedOrTakenBackCallsItsAlarmOff() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(rows, squats), alarm)

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.skipRest()
        assertThat(alarm.endsAtMillis(Countdown.REST)).isNull()

        viewModel.tick(position = 2, setNumber = 1)
        runCurrent()
        assertThat(alarm.endsAtMillis(Countdown.REST)).isNotNull()
        viewModel.tick(position = 2, setNumber = 1, done = false)
        runCurrent()
        assertThat(alarm.endsAtMillis(Countdown.REST)).isNull()
    }

    // Calling it off as the rest runs out would race the alarm it is: the
    // screen's own count and the system's reach the end together.
    @Test
    fun aRestThatRunsOutLeavesItsAlarmToRing() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(rows, squats), alarm)

        viewModel.tick(position = 2, setNumber = 1)
        advanceTimeBy(61_000)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(alarm.timesCalledOff(Countdown.REST)).isEqualTo(0)
    }

    @Test
    fun withNoRestRunningThereIsNothingToCallOff() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(exercise(30, "bent_over_row", rest = 0), squats), alarm)

        viewModel.tick(position = 1, setNumber = 1)
        viewModel.skipRest()
        runCurrent()

        assertThat(alarm.timesCalledOff(Countdown.REST)).isEqualTo(0)
    }

    // The lock screen said it when it happened. Coming back to the phone, the
    // bar has gone and nothing rings for a rest that ended minutes ago.
    @Test
    fun anEndThePhoneSleptThroughIsNotPlayedBack() = runTest {
        var slept = 0L
        val viewModel = viewModel(
            plan(rows, squats),
            clock = ElapsedClock { testScheduler.currentTime + slept }
        )
        var announced = 0
        val listening = launch { viewModel.restFinished.collect { announced++ } }
        runCurrent()

        viewModel.tick(position = 2, setNumber = 1)
        runCurrent()
        slept = 5 * 60_000L
        advanceTimeBy(1_000)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(announced).isEqualTo(0)
        listening.cancel()
    }

    // A timed set is a set like any other: ticked, it is done and its rest
    // begins. Nothing counts the hold itself.
    @Test
    fun tickingATimedSetStartsItsRest() = runTest {
        val plank = WorkoutExercise(
            id = 32,
            exerciseKey = "plank",
            name = "plank",
            measure = ExerciseMeasure.DURATION,
            sets = listOf(
                ExerciseSet(id = 320, setNumber = 1, targetSeconds = 45),
                ExerciseSet(id = 321, setNumber = 2, targetSeconds = 45)
            ),
            durationMinutes = 2,
            restTime = 30
        )
        val viewModel = viewModel(plan(plank, squats))

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()

        assertThat(viewModel.uiState.value.rest?.totalSeconds).isEqualTo(30)
        assertThat(viewModel.exercise(1).sets.first().actualSeconds).isNull()
    }

    @Test
    fun takingTimeOffMovesTheEndAndTheAlarmWithIt() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(rows, squats), alarm)
        val started = testScheduler.currentTime

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.shortenRest()

        assertThat(viewModel.uiState.value.rest?.remainingSeconds)
            .isEqualTo(90 - RoutineDetailViewModel.REST_STEP_SECONDS)
        assertThat(alarm.endsAtMillis(Countdown.REST))
            .isEqualTo(started + (90 - RoutineDetailViewModel.REST_STEP_SECONDS) * 1000L)
    }

    // Shortened to nothing, a rest is over the way a skipped one is: no alarm,
    // and nothing announced.
    @Test
    fun aRestShortenedToNothingEndsQuietly() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(exercise(30, "bent_over_row", rest = 20), squats), alarm)
        var announced = 0
        val listening = launch { viewModel.restFinished.collect { announced++ } }
        runCurrent()

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.shortenRest()
        assertThat(viewModel.uiState.value.rest?.remainingSeconds).isEqualTo(5)
        viewModel.shortenRest()
        advanceTimeBy(60_000)
        runCurrent()

        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(alarm.endsAtMillis(Countdown.REST)).isNull()
        assertThat(alarm.timesCalledOff(Countdown.REST)).isEqualTo(1)
        assertThat(announced).isEqualTo(0)
        listening.cancel()
    }

    @Test
    fun withNoRestRunningTakingTimeOffDoesNothing() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = viewModel(plan(rows, squats), alarm)

        viewModel.shortenRest()

        assertThat(viewModel.uiState.value.rest).isNull()
        assertThat(alarm.timesCalledOff(Countdown.REST)).isEqualTo(0)
    }

    // The rest chosen on the screen is the one the next tick counts, and a rest
    // already running is left as it is.
    @Test
    fun aRestChosenOnTheScreenIsTheOneTheNextTickCounts() = runTest {
        val viewModel = viewModel(plan(rows, squats))

        viewModel.tick(position = 1, setNumber = 1)
        runCurrent()
        viewModel.setRest(position = 1, seconds = 45)
        assertThat(viewModel.uiState.value.rest?.totalSeconds).isEqualTo(90)
        assertThat(viewModel.exercise(1).restSeconds).isEqualTo(45)

        viewModel.skipRest()
        viewModel.tick(position = 1, setNumber = 2)
        viewModel.tick(position = 2, setNumber = 1)
        runCurrent()
        assertThat(viewModel.uiState.value.rest?.totalSeconds).isEqualTo(60)

        viewModel.setRest(position = 2, seconds = 0)
        viewModel.skipRest()
        viewModel.tick(position = 2, setNumber = 1, done = false)
        viewModel.tick(position = 2, setNumber = 1)
        runCurrent()
        assertThat(viewModel.uiState.value.rest).isNull()
    }
}
