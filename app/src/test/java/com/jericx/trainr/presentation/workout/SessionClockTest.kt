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
import com.jericx.trainr.domain.time.ElapsedClock
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

// How long the session has taken. Nobody starts or stops it: it runs from the
// first thing done to the day being finished, and it is kept with the day so
// leaving the screen does not lose it.
@OptIn(ExperimentalCoroutinesApi::class)
class SessionClockTest {

    private val testDispatcher = StandardTestDispatcher()
    private var now = WorkoutWeek.startOfDay() + 9 * HOUR

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun exercise(id: Long, key: String, done: Boolean = false) = WorkoutExercise(
        id = id,
        exerciseKey = key,
        name = key,
        measure = ExerciseMeasure.WEIGHT_AND_REPS,
        sets = listOf(
            ExerciseSet(id = id * 10, setNumber = 1, targetReps = 10, targetWeightKg = 20f, isCompleted = done),
            ExerciseSet(id = id * 10 + 1, setNumber = 2, targetReps = 10, targetWeightKg = 20f, isCompleted = done)
        ),
        durationMinutes = 5,
        restTime = 0,
        isCompleted = done
    )

    private val plank = WorkoutExercise(
        id = 32,
        exerciseKey = "plank",
        name = "plank",
        measure = ExerciseMeasure.DURATION,
        sets = listOf(ExerciseSet(id = 320, setNumber = 1, targetSeconds = 45)),
        durationMinutes = 2,
        restTime = 0
    )

    private fun plan(
        vararg exercises: WorkoutExercise,
        startedAt: Long? = null,
        completedAt: Long? = null,
        weekStart: Long = WorkoutWeek.startOfDay()
    ) = WeeklyWorkoutPlan(
        id = 7,
        userId = 1,
        weekNumber = 1,
        title = "Week",
        startDateMillis = weekStart,
        workoutDays = listOf(
            WorkoutDay(
                id = 21,
                dayNumber = 1,
                title = "Today",
                status = if (completedAt == null) WorkoutStatus.NOT_STARTED else WorkoutStatus.COMPLETED,
                duration = 20,
                exerciseCount = exercises.size,
                equipment = emptyList(),
                exercises = exercises.toList(),
                completedAt = completedAt,
                startedAt = startedAt
            )
        )
    )

    private fun repositoryWith(plan: WeeklyWorkoutPlan) = mockk<UserRepository>(relaxed = true).also {
        coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
        every { it.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(plan))
    }

    private fun TestScope.viewModel(
        plan: WeeklyWorkoutPlan,
        repository: UserRepository = repositoryWith(plan)
    ): RoutineDetailViewModel {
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
            ElapsedClock { testScheduler.currentTime },
            WallClock { now },
            RecordingTimerAlarm()
        ).also { advanceUntilIdle() }
    }

    private fun RoutineDetailViewModel.exercise(position: Int): ExerciseUi =
        uiState.value.routine.exercises.first { it.position == position }

    private fun RoutineDetailViewModel.tick(position: Int, setNumber: Int, done: Boolean = true) {
        val set = exercise(position).sets.first { it.setNumber == setNumber }
        updateSet(position, set.copy(isCompleted = done))
    }

    private val RoutineDetailViewModel.session: SessionClockUi? get() = uiState.value.session

    @Test
    fun aDayNobodyHasStartedHasNoClock() = runTest {
        val viewModel = viewModel(plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat")))

        assertThat(viewModel.session).isNull()
    }

    @Test
    fun theClockStartsWithTheFirstSetTickedAndIsKeptWithTheDay() = runTest {
        val plan = plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat"))
        val repository = repositoryWith(plan)
        val viewModel = viewModel(plan, repository)

        viewModel.tick(position = 1, setNumber = 1)
        advanceUntilIdle()

        assertThat(viewModel.session).isEqualTo(SessionClockUi(startedAtMillis = now))
        coVerify(exactly = 1) { repository.setSessionStart(21, now) }
    }

    @Test
    fun whatIsDoneAfterwardsDoesNotStartItAgain() = runTest {
        val plan = plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat"))
        val repository = repositoryWith(plan)
        val viewModel = viewModel(plan, repository)
        val started = now

        viewModel.tick(position = 1, setNumber = 1)
        now += 6 * MINUTE
        viewModel.tick(position = 1, setNumber = 2)
        viewModel.toggleExercise(2)
        advanceUntilIdle()

        assertThat(viewModel.session?.startedAtMillis).isEqualTo(started)
        coVerify(exactly = 1) { repository.setSessionStart(any(), any()) }
    }

    // A hold is training too: the session does not wait for its tick.
    @Test
    fun startingAHoldStartsTheClock() = runTest {
        val viewModel = viewModel(plan(plank, exercise(31, "goblet_squat")))

        viewModel.startTimer(viewModel.exercise(1))

        assertThat(viewModel.session?.startedAtMillis).isEqualTo(now)
        viewModel.stopTimer()
    }

    @Test
    fun takingBackTheOnlyThingDoneIsNotHavingStarted() = runTest {
        val plan = plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat"))
        val repository = repositoryWith(plan)
        val viewModel = viewModel(plan, repository)

        viewModel.tick(position = 1, setNumber = 1)
        viewModel.tick(position = 1, setNumber = 1, done = false)
        advanceUntilIdle()

        assertThat(viewModel.session).isNull()
        coVerify { repository.setSessionStart(21, null) }
    }

    @Test
    fun takingBackOneOfTwoThingsDoneLeavesTheClockRunning() = runTest {
        val viewModel = viewModel(plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat")))

        viewModel.tick(position = 1, setNumber = 1)
        viewModel.tick(position = 2, setNumber = 1)
        viewModel.tick(position = 2, setNumber = 1, done = false)
        advanceUntilIdle()

        assertThat(viewModel.session?.isRunning).isTrue()
    }

    @Test
    fun finishingTheDayStopsTheClockAtTheTimeItTook() = runTest {
        val viewModel = viewModel(plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat")))
        val started = now

        viewModel.tick(position = 1, setNumber = 1)
        advanceUntilIdle()
        now += 41 * MINUTE
        viewModel.completeRoutine()
        advanceUntilIdle()

        val session = checkNotNull(viewModel.session)
        assertThat(session.isRunning).isFalse()
        assertThat(session.startedAtMillis).isEqualTo(started)
        assertThat(session.seconds(now + HOUR)).isEqualTo(41 * 60)
    }

    @Test
    fun startingOverTakesTheClockWithTheTicks() = runTest {
        val plan = plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat"))
        val repository = repositoryWith(plan)
        val viewModel = viewModel(plan, repository)

        viewModel.tick(position = 1, setNumber = 1)
        advanceUntilIdle()
        viewModel.clearProgress()
        advanceUntilIdle()

        assertThat(viewModel.session).isNull()
        coVerify { repository.updateWorkoutDay(match { it.startedAt == null }, any()) }
    }

    // Leaving the screen, or the app, loses nothing: the start is the day's.
    @Test
    fun aSessionAlreadyUnderWayComesBackStillCounting() = runTest {
        val started = now - 12 * MINUTE
        val viewModel = viewModel(
            plan(exercise(30, "bent_over_row", done = true), exercise(31, "goblet_squat"), startedAt = started)
        )

        assertThat(viewModel.session).isEqualTo(SessionClockUi(startedAtMillis = started))
        assertThat(viewModel.session?.seconds(now)).isEqualTo(12 * 60)
    }

    // That session is over. What is done now begins another.
    @Test
    fun aStartLeftStandingFromLongAgoIsReplacedByTheNextThingDone() = runTest {
        val viewModel = viewModel(
            plan(exercise(30, "bent_over_row"), exercise(31, "goblet_squat"), startedAt = now - 9 * HOUR)
        )
        assertThat(viewModel.session?.seconds(now)).isNull()

        viewModel.tick(position = 1, setNumber = 1)
        advanceUntilIdle()

        assertThat(viewModel.session?.startedAtMillis).isEqualTo(now)
    }

    // A finished day keeps the time it took; an unfinished one from a week
    // that is over was never timed to an end, so it shows none.
    @Test
    fun aRecordShowsTheTimeADayTookAndNothingForOneNeverFinished() = runTest {
        val lastWeek = WorkoutWeek.startOfDay() - 8 * 24 * HOUR
        val started = lastWeek + 9 * HOUR
        val finished = viewModel(
            plan(
                exercise(30, "bent_over_row", done = true),
                startedAt = started,
                completedAt = started + 38 * MINUTE,
                weekStart = lastWeek
            )
        )
        val abandoned = viewModel(
            plan(exercise(30, "bent_over_row"), startedAt = started, weekStart = lastWeek)
        )

        assertThat(finished.uiState.value.isReadOnly).isTrue()
        assertThat(finished.session?.seconds(now)).isEqualTo(38 * 60)
        assertThat(abandoned.session).isNull()
    }

    @Test
    fun theClockReadsInMinutesAndSecondsAndInHoursOnceThereIsOne() {
        assertThat(SessionClockUi.display(0)).isEqualTo("0:00")
        assertThat(SessionClockUi.display(59)).isEqualTo("0:59")
        assertThat(SessionClockUi.display(754)).isEqualTo("12:34")
        assertThat(SessionClockUi.display(3_723)).isEqualTo("1:02:03")
    }

    @Test
    fun aClockSetBackBehindTheStartShowsNothingRatherThanANegativeTime() {
        assertThat(SessionClockUi(startedAtMillis = 10_000).seconds(nowMillis = 4_000)).isNull()
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
