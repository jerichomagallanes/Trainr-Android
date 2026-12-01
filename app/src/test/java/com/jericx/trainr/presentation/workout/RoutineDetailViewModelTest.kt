package com.jericx.trainr.presentation.workout

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.domain.catalog.MuscleRegion
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.R
import com.jericx.trainr.domain.purchases.AdjustmentAllowance
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.domain.time.ElapsedClock
import com.jericx.trainr.domain.time.TimerAlarm
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.ActualOrigin
import com.jericx.trainr.domain.unstuck.AdjustmentProposal
import com.jericx.trainr.domain.unstuck.AdjustmentReason
import com.jericx.trainr.domain.unstuck.AppliedAdjustment
import com.jericx.trainr.domain.unstuck.ChangeKind
import com.jericx.trainr.domain.unstuck.ExerciseSnapshot
import com.jericx.trainr.domain.unstuck.ProposalChange
import com.jericx.trainr.domain.unstuck.ReasonCode
import com.jericx.trainr.domain.unstuck.SetSnapshot
import com.jericx.trainr.domain.unstuck.TradeoffCode
import com.jericx.trainr.domain.unstuck.UndoResult
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.SessionOutcome
import com.jericx.trainr.presentation.workout.model.ExerciseTimerUi
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.measuredSet
import com.jericx.trainr.presentation.workout.model.isOn
import com.jericx.trainr.presentation.workout.model.derivedExerciseCount
import com.jericx.trainr.presentation.workout.model.remainingMinutes
import com.jericx.trainr.presentation.workout.model.visibleExercises
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.util.Calendar
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoutineDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun emptyRepository(): UserRepository = mockk<UserRepository>(relaxed = true)
        .also { coEvery { it.getCurrentUser() } returns null }

    private fun emptyAdjustments(): AdjustmentRepository = mockk<AdjustmentRepository>(relaxed = true)
        .also { coEvery { it.getOutcome(any()) } returns null }

    private class FakeAllowance(private var included: String? = null) : AdjustmentAllowance {
        override fun includedCycleId() = included
        override fun consume(cycleId: String) {
            if (included == null) included = cycleId
        }

        override fun restore(cycleId: String) {
            if (included == cycleId) included = null
        }
    }

    // The countdown reads a clock rather than counting ticks, so the fake tracks
    // the scheduler and keeps virtual and real time in step; the skew stands in
    // for a device that slept through part of a hold.
    private class TestClock(private val scheduler: TestCoroutineScheduler) : ElapsedClock {
        var skewMillis = 0L
        override fun elapsedMillis(): Long = scheduler.currentTime + skewMillis
    }

    // The date the screen is being read on, which a test moves the way midnight
    // does under a screen nobody has touched.
    private class TestWallClock(var now: Long = System.currentTimeMillis()) : WallClock {
        override fun nowMillis(): Long = now
    }

    private fun TestScope.viewModel(
        dayNumber: Int = SampleWorkoutData.DEFAULT_DAY_NUMBER,
        repository: UserRepository = emptyRepository(),
        weekNumber: Int = Screen.RoutineDetail.LATEST_WEEK,
        adjustments: AdjustmentRepository = emptyAdjustments(),
        allowance: AdjustmentAllowance = FakeAllowance(),
        clock: ElapsedClock = TestClock(testScheduler),
        wallClock: WallClock = TestWallClock(),
        timerAlarm: TimerAlarm = RecordingTimerAlarm()
    ) = RoutineDetailViewModel(
        SavedStateHandle(
            mapOf(
                Screen.RoutineDetail.ARG_DAY_NUMBER to dayNumber,
                Screen.RoutineDetail.ARG_WEEK_NUMBER to weekNumber
            )
        ),
        repository,
        adjustments,
        allowance,
        SampleWorkoutData.catalog,
        clock,
        wallClock,
        timerAlarm
    )

    // A week that is over turns its days into records, so a fixture meant to be
    // written to has to be dated against the day the test runs.
    private fun weekStartingDaysAgo(days: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = WorkoutWeek.startOfDay()
            add(Calendar.DAY_OF_YEAR, -days)
        }.timeInMillis

    // The routine screen holds nothing until the stored week has been read, so tests must let that happen first
    private fun TestScope.loadedViewModel(
        dayNumber: Int = SampleWorkoutData.DEFAULT_DAY_NUMBER,
        repository: UserRepository = repositoryWith(
            SampleWorkoutData.weekOne.copy(startDateMillis = weekStartingDaysAgo(0))
        ),
        weekNumber: Int = Screen.RoutineDetail.LATEST_WEEK,
        clock: ElapsedClock = TestClock(testScheduler)
    ) = viewModel(dayNumber, repository, weekNumber, clock = clock)
        .also { advanceUntilIdle() }

    private fun RoutineDetailViewModel.exercise(position: Int): ExerciseUi =
        uiState.value.routine.exercises.first { it.position == position }

    private fun RoutineDetailViewModel.isCompleted(position: Int) = exercise(position).isCompleted

    // Cardio & Core is the week's second workout day even though its dayNumber is 3 (Wednesday)
    @Test
    fun theRoutineKnowsWhichWorkoutDayOfTheWeekItIs() = runTest {
        assertThat(loadedViewModel().uiState.value.dayNumber).isEqualTo(2)
    }

    private fun day(
        number: Int,
        status: WorkoutStatus,
        performed: Boolean = status == WorkoutStatus.COMPLETED
    ) = WorkoutDay(
        dayNumber = number,
        title = "Day $number",
        status = status,
        duration = 30,
        exerciseCount = 4,
        equipment = emptyList(),
        exercises = listOf(WorkoutExercise(name = "Movement", isCompleted = performed))
    )

    @Test
    fun finishingTheLastOutstandingDayEndsTheWeek() {
        val days = listOf(
            day(1, WorkoutStatus.COMPLETED),
            day(3, WorkoutStatus.IN_PROGRESS),
            day(5, WorkoutStatus.COMPLETED)
        )

        assertThat(RoutineDetailViewModel.completesTheWeek(days, dayNumber = 2)).isTrue()
    }

    // A day closed early with nothing logged is not a day of training, so it
    // cannot be what the week is celebrated for.
    @Test
    fun aDayClosedWithNothingPerformedLeavesTheWeekOpen() {
        val days = listOf(
            day(1, WorkoutStatus.COMPLETED, performed = false),
            day(3, WorkoutStatus.IN_PROGRESS),
            day(5, WorkoutStatus.COMPLETED)
        )

        assertThat(RoutineDetailViewModel.completesTheWeek(days, dayNumber = 2)).isFalse()
    }

    @Test
    fun aDayStillToDoLeavesTheWeekOpen() {
        val days = listOf(
            day(1, WorkoutStatus.COMPLETED),
            day(3, WorkoutStatus.IN_PROGRESS),
            day(5, WorkoutStatus.NOT_STARTED)
        )

        assertThat(RoutineDetailViewModel.completesTheWeek(days, dayNumber = 2)).isFalse()
    }

    @Test
    fun aDayInProgressAlsoLeavesTheWeekOpen() {
        val days = listOf(
            day(1, WorkoutStatus.IN_PROGRESS),
            day(3, WorkoutStatus.IN_PROGRESS)
        )

        assertThat(RoutineDetailViewModel.completesTheWeek(days, dayNumber = 2)).isFalse()
    }

    @Test
    fun aOneDayWeekEndsWithItsOnlyDay() {
        val days = listOf(day(1, WorkoutStatus.IN_PROGRESS))

        assertThat(RoutineDetailViewModel.completesTheWeek(days, dayNumber = 1)).isTrue()
    }

    // Friday is still untouched in the stored week, so Wednesday ends the day.
    @Test
    fun theSampleRoutineEndsTheDayRatherThanTheWeek() = runTest {
        assertThat(loadedViewModel().uiState.value.completesTheWeek).isFalse()
    }

    @Test
    fun aRoutineIsNotCompleteUntilEveryExerciseIs() = runTest {
        val viewModel = loadedViewModel()

        assertThat(viewModel.uiState.value.routine.isComplete).isFalse()

        viewModel.completeRoutine()

        assertThat(viewModel.uiState.value.routine.isComplete).isTrue()
    }

    // A countdown is as long as the hold it times: the next set still to do.
    private fun RoutineDetailViewModel.seconds(position: Int): Int =
        checkNotNull(exercise(position).measuredSet?.targetSeconds) { "nothing to time at $position" }

    @Test
    fun startingATimerCountsDownFromTheHoldItTimes() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2))

        advanceTimeBy(3_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2) - 3)
    }

    @Test
    fun pausingHoldsTheCountdownWhereItIs() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.pauseTimer()
        advanceTimeBy(10_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2) - 3)
        assertThat(viewModel.uiState.value.timer?.isRunning).isFalse()
    }

    @Test
    fun resumingCarriesOnFromWhereItPaused() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.pauseTimer()
        viewModel.resumeTimer()
        advanceTimeBy(2_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2) - 5)
        assertThat(viewModel.uiState.value.timer?.isRunning).isTrue()
    }

    @Test
    fun resettingReturnsToTheFullIntervalAndHoldsItThere() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(30_000)
        runCurrent()
        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2) - 30)

        viewModel.resetTimer()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2))
        assertThat(viewModel.uiState.value.timer?.isRunning).isFalse()
    }

    @Test
    fun aResetTimerDoesNotTickUntilItIsResumed() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(30_000)
        runCurrent()
        viewModel.resetTimer()
        advanceTimeBy(10_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2))

        viewModel.resumeTimer()
        advanceTimeBy(3_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(viewModel.seconds(2) - 3)
    }

    @Test
    fun resettingWithNoTimerRunningChangesNothing() = runTest {
        val viewModel = loadedViewModel()

        viewModel.resetTimer()

        assertThat(viewModel.uiState.value.timer).isNull()
    }

    @Test
    fun stoppingClearsTheTimerWithoutCompletingTheExercise() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.stopTimer()

        assertThat(viewModel.uiState.value.timer).isNull()
        assertThat(viewModel.isCompleted(2)).isFalse()
    }

    // The pause between sets of a movement counted in reps is the rest's to
    // count. A second clock over the same minutes would time nothing and log
    // nothing, so there is none to start.
    @Test
    fun aMovementCountedInRepsHasNoCountdownToStart() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(4))
        runCurrent()

        assertThat(viewModel.uiState.value.timer).isNull()
        val sets = viewModel.exercise(4).sets
        assertThat(sets.none { it.isCompleted }).isTrue()
        assertThat(sets.mapNotNull { it.actualSeconds }).isEmpty()
    }

    @Test
    fun theCountdownReachingZeroEndsAtZeroRatherThanDisappearing() = runTest {
        val viewModel = loadedViewModel()

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(hold * 1_000L)
        runCurrent()

        val timer = viewModel.uiState.value.timer
        assertThat(timer?.isFinished).isTrue()
        assertThat(timer?.isRunning).isFalse()
        assertThat(timer?.remainingSeconds).isEqualTo(0)
    }

    // A screen that was away for the end has nothing to catch up on: a haptic
    // and a tone minutes late belong to no countdown the person can see.
    @Test
    fun theEndOfACountdownNobodyWasWatchingIsNotKeptForLater() = runTest {
        val viewModel = loadedViewModel()

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(hold * 1_000L)
        advanceUntilIdle()

        val alerts = mutableListOf<Unit>()
        val collecting = launch { viewModel.timerFinished.toList(alerts) }
        advanceUntilIdle()

        assertThat(alerts).isEmpty()
        collecting.cancel()
    }

    @Test
    fun theEndOfTheCountdownIsAnnouncedOnce() = runTest {
        val viewModel = loadedViewModel()
        val alerts = mutableListOf<Unit>()
        val collecting = launch { viewModel.timerFinished.toList(alerts) }

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(hold * 1_000L)
        advanceUntilIdle()

        assertThat(alerts).hasSize(1)
        collecting.cancel()
    }

    // A span of time is what the countdown measured, so it may fill that set
    // and nothing else. The tick is still the person's.
    // The minutes on the card are the whole block rounded up; counting those
    // down would log a hold nobody held.
    @Test
    fun aTimedSetIsCountedDownForTheHoldItAsksFor() = runTest {
        val viewModel = loadedViewModel(dayNumber = 1, repository = repositoryWith(timedPlan))

        viewModel.startTimer(viewModel.exercise(1))

        assertThat(viewModel.uiState.value.timer?.totalSeconds).isEqualTo(HOLD_SECONDS)
        assertThat(viewModel.exercise(1).minutes * 60).isGreaterThan(HOLD_SECONDS)
    }

    @Test
    fun theCountdownReachingZeroLogsTheTimeItMeasuredOnATimedSet() = runTest {
        val repository = repositoryWith(timedPlan)
        val viewModel = loadedViewModel(dayNumber = 1, repository = repository)

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(HOLD_SECONDS * 1_000L)
        advanceUntilIdle()

        val set = viewModel.exercise(1).sets.single()
        assertThat(set.actualSeconds).isEqualTo(HOLD_SECONDS)
        assertThat(set.actualOrigin).isEqualTo(ActualOrigin.MEASURED)
        assertThat(set.isCompleted).isFalse()
        assertThat(viewModel.isCompleted(1)).isFalse()
        coVerify { repository.updateExerciseSet(match { it.actualSeconds != null }, 50) }
    }

    // Each hold of a movement done in several is timed for itself: the
    // countdown is one set long, and what it measured is that set's alone.
    @Test
    fun onATimedExerciseOfSeveralSetsTheCountdownFillsTheSetItTimed() = runTest {
        val viewModel = loadedViewModel()

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        assertThat(viewModel.uiState.value.timer?.totalSeconds).isEqualTo(hold)
        advanceTimeBy(hold * 1_000L)
        advanceUntilIdle()

        val sets = viewModel.exercise(2).sets
        assertThat(sets.first().actualSeconds).isEqualTo(hold)
        assertThat(sets.drop(1).mapNotNull { it.actualSeconds }).isEmpty()
        assertThat(sets.none { it.isCompleted }).isTrue()
        assertThat(viewModel.isCompleted(2)).isFalse()
    }

    // Ticking the set that was held puts the button back for the next one.
    @Test
    fun tickingTheSetThatWasHeldMakesWayForTheNextHold() = runTest {
        val viewModel = loadedViewModel()

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(hold * 1_000L)
        advanceUntilIdle()
        viewModel.updateSet(2, viewModel.exercise(2).sets.first().copy(isCompleted = true))
        runCurrent()
        assertThat(viewModel.uiState.value.timer).isNull()

        viewModel.startTimer(viewModel.exercise(2))
        assertThat(viewModel.uiState.value.timer?.setNumber).isEqualTo(2)
        viewModel.stopTimer()
        viewModel.skipRest()
    }

    // A hold under way is not ended by ticking a set that came before it.
    @Test
    fun tickingAnEarlierSetLeavesTheHoldUnderWayAlone() = runTest {
        val viewModel = loadedViewModel()

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(hold * 1_000L)
        advanceUntilIdle()
        viewModel.stopTimer()
        viewModel.startTimer(viewModel.exercise(2))
        assertThat(viewModel.uiState.value.timer?.setNumber).isEqualTo(2)

        viewModel.updateSet(2, viewModel.exercise(2).sets.first().copy(isCompleted = true))
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.setNumber).isEqualTo(2)
        viewModel.stopTimer()
        viewModel.skipRest()
    }

    private val timedPlan = WeeklyWorkoutPlan(
        id = 9,
        userId = 1,
        weekNumber = 1,
        title = "Timed week",
        startDateMillis = weekStartingDaysAgo(0),
        workoutDays = listOf(
            WorkoutDay(
                id = 41,
                dayNumber = 1,
                title = "Stored Core",
                status = WorkoutStatus.NOT_STARTED,
                duration = 5,
                exerciseCount = 1,
                equipment = emptyList(),
                exercises = listOf(
                    WorkoutExercise(
                        id = 50,
                        exerciseKey = "plank",
                        name = "Plank",
                        measure = ExerciseMeasure.DURATION,
                        sets = listOf(
                            ExerciseSet(id = 500, setNumber = 1, targetSeconds = HOLD_SECONDS)
                        ),
                        durationMinutes = 5
                    )
                )
            )
        )
    )

    // The screen stops counting when the phone sleeps, and a plank is held
    // with the phone on the floor, so the end of a hold is handed to the
    // system as well, for the lock screen to say.
    private fun TestScope.heldViewModel(
        alarm: RecordingTimerAlarm,
        clock: ElapsedClock = TestClock(testScheduler)
    ) = viewModel(
        dayNumber = 1,
        repository = repositoryWith(timedPlan),
        clock = clock,
        timerAlarm = alarm
    ).also { advanceUntilIdle() }

    @Test
    fun startingAHoldHandsItsEndToTheAlarm() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = heldViewModel(alarm)
        val started = testScheduler.currentTime

        viewModel.startTimer(viewModel.exercise(1))

        assertThat(alarm.endsAtMillis(Countdown.HOLD)).isEqualTo(started + HOLD_SECONDS * 1_000L)
        assertThat(alarm.endsAtMillis(Countdown.REST)).isNull()
        viewModel.stopTimer()
    }

    // A hold that is paused is not one the lock screen should end, and one
    // carried on again ends later than it would have.
    @Test
    fun pausingCallsTheAlarmOffAndResumingSetsItForTheNewEnd() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = heldViewModel(alarm)

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(10_000)
        runCurrent()
        viewModel.pauseTimer()
        assertThat(alarm.endsAtMillis(Countdown.HOLD)).isNull()

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.resumeTimer()

        assertThat(alarm.endsAtMillis(Countdown.HOLD))
            .isEqualTo(testScheduler.currentTime + (HOLD_SECONDS - 10) * 1_000L)
        viewModel.stopTimer()
    }

    @Test
    fun stoppingOrResettingAHoldCallsItsAlarmOff() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = heldViewModel(alarm)

        viewModel.startTimer(viewModel.exercise(1))
        viewModel.stopTimer()
        assertThat(alarm.endsAtMillis(Countdown.HOLD)).isNull()

        viewModel.startTimer(viewModel.exercise(1))
        viewModel.resetTimer()
        assertThat(alarm.endsAtMillis(Countdown.HOLD)).isNull()
        viewModel.stopTimer()
    }

    @Test
    fun tickingTheSetBeingHeldCallsItsAlarmOff() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = heldViewModel(alarm)

        viewModel.startTimer(viewModel.exercise(1))
        viewModel.updateSet(1, viewModel.exercise(1).sets.single().copy(isCompleted = true))
        advanceUntilIdle()

        assertThat(alarm.endsAtMillis(Countdown.HOLD)).isNull()
    }

    // Calling it off as the hold runs out would race the alarm it is: the
    // screen's own count and the system's reach the end together.
    @Test
    fun aHoldThatRunsOutLeavesItsAlarmToRing() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = heldViewModel(alarm)

        viewModel.startTimer(viewModel.exercise(1))
        val calledOffBefore = alarm.timesCalledOff(Countdown.HOLD)
        advanceTimeBy(HOLD_SECONDS * 1_000L)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.timer?.isFinished).isTrue()
        assertThat(alarm.timesCalledOff(Countdown.HOLD)).isEqualTo(calledOffBefore)
    }

    // The lock screen said it when it happened. Coming back to the phone, the
    // hold is logged and nothing rings for an end that is minutes old.
    @Test
    fun aHoldThePhoneSleptThroughIsLoggedButNotPlayedBack() = runTest {
        val clock = TestClock(testScheduler)
        val viewModel = heldViewModel(RecordingTimerAlarm(), clock)
        val alerts = mutableListOf<Unit>()
        val collecting = launch { viewModel.timerFinished.toList(alerts) }

        viewModel.startTimer(viewModel.exercise(1))
        runCurrent()
        clock.skewMillis += 5 * 60_000L
        advanceTimeBy(1_000)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.timer?.isFinished).isTrue()
        assertThat(viewModel.exercise(1).sets.single().actualSeconds).isEqualTo(HOLD_SECONDS)
        assertThat(alerts).isEmpty()
        collecting.cancel()
    }

    // A hold that says no length has nothing to count down from, so it is
    // counted up until the person stops it, and what it read is what was held.
    private val openHoldPlan get() = timedPlan.copy(
        workoutDays = timedPlan.workoutDays.map { day ->
            day.copy(
                exercises = day.exercises.map { exercise ->
                    exercise.copy(
                        sets = listOf(
                            ExerciseSet(id = 500, setNumber = 1),
                            ExerciseSet(id = 501, setNumber = 2)
                        )
                    )
                }
            )
        }
    )

    private fun TestScope.openHoldViewModel(
        alarm: RecordingTimerAlarm = RecordingTimerAlarm(),
        repository: UserRepository = repositoryWith(openHoldPlan)
    ) = viewModel(dayNumber = 1, repository = repository, timerAlarm = alarm)
        .also { advanceUntilIdle() }

    @Test
    fun aHoldThatSaysNoLengthIsCountedUpFromNothing() = runTest {
        val alarm = RecordingTimerAlarm()
        val viewModel = openHoldViewModel(alarm)

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(23_000)
        runCurrent()

        val timer = viewModel.uiState.value.timer
        assertThat(timer?.countsUp).isTrue()
        assertThat(timer?.isRunning).isTrue()
        assertThat(timer?.display).isEqualTo("0:23")
        // Nothing ends it but the person, so there is no end to hand the lock screen.
        assertThat(alarm.endsAtMillis(Countdown.HOLD)).isNull()
        viewModel.stopTimer()
    }

    @Test
    fun stoppingAnOpenHoldLogsWhatItWasHeldForOnItsSetAndTicksNothing() = runTest {
        val repository = repositoryWith(openHoldPlan)
        val viewModel = openHoldViewModel(repository = repository)

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(47_000)
        runCurrent()
        viewModel.stopTimer()
        advanceUntilIdle()

        val sets = viewModel.exercise(1).sets
        assertThat(sets[0].actualSeconds).isEqualTo(47)
        assertThat(sets[0].actualOrigin).isEqualTo(ActualOrigin.MEASURED)
        assertThat(sets[0].isCompleted).isFalse()
        assertThat(sets[1].actualSeconds).isNull()
        assertThat(viewModel.uiState.value.timer).isNull()
        coVerify { repository.updateExerciseSet(match { it.actualSeconds == 47 }, 50) }

        // And the next one it times is the next set.
        viewModel.startTimer(viewModel.exercise(1))
        assertThat(viewModel.uiState.value.timer?.setNumber).isEqualTo(2)
        viewModel.stopTimer()
    }

    @Test
    fun pausingAnOpenHoldHoldsItsTimeAndResumingCarriesOn() = runTest {
        val viewModel = openHoldViewModel()

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(10_000)
        runCurrent()
        viewModel.pauseTimer()
        advanceTimeBy(30_000)
        runCurrent()
        assertThat(viewModel.uiState.value.timer?.display).isEqualTo("0:10")

        viewModel.resumeTimer()
        advanceTimeBy(5_000)
        runCurrent()
        assertThat(viewModel.uiState.value.timer?.display).isEqualTo("0:15")

        viewModel.resetTimer()
        assertThat(viewModel.uiState.value.timer?.display).isEqualTo("0:00")
        assertThat(viewModel.uiState.value.timer?.isRunning).isFalse()
        viewModel.stopTimer()
        advanceUntilIdle()

        // Stopped at nothing, there is nothing to log.
        assertThat(viewModel.exercise(1).sets[0].actualSeconds).isNull()
    }

    // Ticking the set is stopping the watch: what it read is what was held.
    @Test
    fun tickingTheSetWhileItsOpenHoldIsCountedLogsWhatTheWatchRead() = runTest {
        val viewModel = openHoldViewModel()

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(31_000)
        runCurrent()
        viewModel.updateSet(1, viewModel.exercise(1).sets[0].copy(isCompleted = true))
        runCurrent()

        val set = viewModel.exercise(1).sets[0]
        assertThat(set.isCompleted).isTrue()
        assertThat(set.actualSeconds).isEqualTo(31)
        assertThat(set.actualOrigin).isEqualTo(ActualOrigin.MEASURED)
        assertThat(viewModel.uiState.value.timer).isNull()
        viewModel.skipRest()
    }

    // A time typed by hand is the person's word, and the watch does not argue.
    @Test
    fun aTimeTypedForTheSetIsKeptOverWhatTheWatchRead() = runTest {
        val viewModel = openHoldViewModel()

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(31_000)
        runCurrent()
        viewModel.updateSet(
            1, viewModel.exercise(1).sets[0].copy(actualSeconds = 40, isCompleted = true)
        )
        runCurrent()

        assertThat(viewModel.exercise(1).sets[0].actualSeconds).isEqualTo(40)
        viewModel.skipRest()
    }

    // Left running for an hour, nobody is holding anything: the count stops
    // where it is rather than running on behind a screen for ever.
    @Test
    fun anOpenHoldLeftRunningForAnHourStopsCounting() = runTest {
        val viewModel = openHoldViewModel()

        viewModel.startTimer(viewModel.exercise(1))
        advanceUntilIdle()

        val timer = viewModel.uiState.value.timer
        assertThat(timer?.isRunning).isFalse()
        assertThat(timer?.elapsedSeconds).isEqualTo(ExerciseTimerUi.MAX_OPEN_SECONDS)
        viewModel.resetTimer()
        viewModel.stopTimer()
    }

    @Test
    fun theCountdownKeepsRunningRightUpToTheLastSecond() = runTest {
        val viewModel = loadedViewModel()

        val hold = viewModel.seconds(2)
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(hold * 1_000L - 1_000L)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(1)
        assertThat(viewModel.isCompleted(2)).isFalse()
    }

    @Test
    fun startingAnotherExerciseReplacesTheRunningTimer() = runTest {
        val sidePlank = timedPlan.workoutDays.single().exercises.single().copy(
            id = 51,
            exerciseKey = "side_plank",
            name = "Side Plank",
            sets = listOf(ExerciseSet(id = 510, setNumber = 1, targetSeconds = 30)),
            sortOrder = 1
        )
        val twoHolds = timedPlan.copy(
            workoutDays = timedPlan.workoutDays.map { day ->
                day.copy(exercises = day.exercises + sidePlank, exerciseCount = 2)
            }
        )
        val viewModel = loadedViewModel(dayNumber = 1, repository = repositoryWith(twoHolds))

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(1_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.position).isEqualTo(2)
        assertThat(viewModel.uiState.value.timer?.remainingSeconds).isEqualTo(29)
        viewModel.stopTimer()
    }

    @Test
    fun tickingTheExerciseOffClearsItsTimer() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.toggleExercise(2)
        advanceTimeBy(5_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer).isNull()
        assertThat(viewModel.isCompleted(2)).isTrue()
    }

    // Time off the screen is still time: a countdown is a span of wall clock,
    // not a count of the ticks the process managed to run.
    @Test
    fun aCountdownTheDeviceSleptThroughComesBackToWhatIsReallyLeft() = runTest {
        val clock = TestClock(testScheduler)
        val viewModel = loadedViewModel(clock = clock)

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        clock.skewMillis += 25_000
        advanceTimeBy(1_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer?.remainingSeconds)
            .isEqualTo(viewModel.seconds(2) - 29)
        assertThat(viewModel.uiState.value.timer?.isRunning).isTrue()
    }

    @Test
    fun aCountdownThatRanOutWhileTheScreenWasAwayReadsAsFinishedRatherThanFrozen() = runTest {
        val clock = TestClock(testScheduler)
        val viewModel = loadedViewModel(
            dayNumber = 1,
            repository = repositoryWith(timedPlan),
            clock = clock
        )

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(3_000)
        runCurrent()
        clock.skewMillis += HOLD_SECONDS * 1_000L
        advanceTimeBy(1_000)
        runCurrent()

        val timer = viewModel.uiState.value.timer
        assertThat(timer?.isFinished).isTrue()
        assertThat(timer?.isRunning).isFalse()
        assertThat(timer?.remainingSeconds).isEqualTo(0)
    }

    // A countdown belongs to the exercise it was started on, not to the place
    // that exercise held: an adjustment can leave another movement there.
    @Test
    fun anExerciseReplacedUnderTheCountdownTakesItWithIt() = runTest {
        val substituted = timedPlan.copy(
            workoutDays = timedPlan.workoutDays.map { day ->
                day.copy(
                    exercises = day.exercises.map {
                        it.copy(id = 51, exerciseKey = "side_plank", name = "Side Plank")
                    }
                )
            }
        )
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns
                flowOf(listOf(timedPlan)) andThen flowOf(listOf(substituted))
        }
        val viewModel = loadedViewModel(dayNumber = 1, repository = repository)

        viewModel.startTimer(viewModel.exercise(1))
        viewModel.refresh()
        advanceTimeBy(HOLD_SECONDS * 1_000L)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.timer).isNull()
        val set = viewModel.exercise(1).sets.single()
        assertThat(set.actualSeconds).isNull()
        assertThat(set.actualOrigin).isNotEqualTo(ActualOrigin.MEASURED)
        coVerify(exactly = 0) {
            repository.updateExerciseSet(match { it.actualSeconds != null }, any())
        }
    }

    // Ticking the set is the natural end of a hold, and it must take the
    // countdown with it: nothing may go on running once its controls are gone.
    @Test
    fun tickingTheSetStopsTheCountdownAndLeavesNothingBehind() = runTest {
        val viewModel = loadedViewModel(dayNumber = 1, repository = repositoryWith(timedPlan))
        val alerts = mutableListOf<Unit>()
        val collecting = launch { viewModel.timerFinished.toList(alerts) }

        viewModel.startTimer(viewModel.exercise(1))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.updateSet(1, viewModel.exercise(1).sets.single().copy(isCompleted = true))
        advanceTimeBy(HOLD_SECONDS * 1_000L)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.timer).isNull()
        assertThat(viewModel.isCompleted(1)).isTrue()
        val set = viewModel.exercise(1).sets.single()
        assertThat(set.actualSeconds).isNull()
        assertThat(set.actualOrigin).isNotEqualTo(ActualOrigin.MEASURED)
        assertThat(alerts).isEmpty()
        collecting.cancel()
    }

    @Test
    fun untickingAnExerciseLeavesAnotherExercisesTimerAlone() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.toggleExercise(1)

        assertThat(viewModel.uiState.value.timer?.position).isEqualTo(2)
    }

    @Test
    fun tutorialsStartClosedAndToggleOpenAndShut() = runTest {
        val viewModel = loadedViewModel()

        assertThat(viewModel.uiState.value.expandedVideo).isNull()

        viewModel.toggleVideo(2)
        assertThat(viewModel.uiState.value.expandedVideo?.position).isEqualTo(2)

        viewModel.toggleVideo(2)
        assertThat(viewModel.uiState.value.expandedVideo).isNull()
    }

    // The card shows a tutorial only when it is stamped with that card's own
    // exercise, so a request by key has to carry the identity and not just the place.
    @Test
    fun guidanceOpensTheTutorialOnTheExerciseItNames() = runTest {
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan))
        advanceUntilIdle()

        viewModel.showHowToFor("goblet_squat")

        val named = viewModel.exercise(2)
        assertThat(viewModel.uiState.value.scrollToPosition).isEqualTo(named.position)
        with(viewModel.uiState.value) {
            assertThat((expandedHowTo ?: expandedVideo).isOn(named)).isTrue()
        }
    }

    // The player is a WebView living as long as the section is open, so two open at once means two of them
    @Test
    fun openingATutorialClosesWhicheverWasOpen() = runTest {
        val viewModel = loadedViewModel()

        viewModel.toggleVideo(2)
        viewModel.toggleVideo(3)

        assertThat(viewModel.uiState.value.expandedVideo?.position).isEqualTo(3)
    }

    // The card went back to naming the original movement while the player under
    // it went on demonstrating the substitute nobody was doing any more.
    @Test
    fun undoingAnAdjustmentTakesTheWithdrawnSubstitutesTutorialWithIt() = runTest {
        val viewModel = substitutedViewModel()
        assertThat(viewModel.exercise(2).name).isEqualTo("Dumbbell Step-Ups")
        viewModel.toggleVideo(2)

        viewModel.undoAdjustment()
        advanceUntilIdle()

        assertThat(viewModel.exercise(2).name).isEqualTo("Goblet Squats")
        assertThat(viewModel.uiState.value.expandedVideo).isNull()
    }

    @Test
    fun theRestoredMovementsOwnTutorialStillOpens() = runTest {
        val viewModel = substitutedViewModel()
        viewModel.toggleVideo(2)
        viewModel.undoAdjustment()
        advanceUntilIdle()

        viewModel.toggleVideo(2)

        assertThat(viewModel.uiState.value.expandedVideo?.exerciseId)
            .isEqualTo(viewModel.exercise(2).exerciseId)
    }

    @Test
    fun anyReloadThatFindsAnotherMovementAtThePositionClosesTheTutorial() = runTest {
        val viewModel = substitutedViewModel()
        viewModel.toggleHowTo(2)
        viewModel.toggleVideo(2)

        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.expandedHowTo).isNull()
        assertThat(viewModel.uiState.value.expandedVideo).isNull()
    }

    @Test
    fun aReloadLeavesATutorialOnTheMovementThatStayedPutOpen() = runTest {
        val viewModel = substitutedViewModel()
        viewModel.toggleVideo(1)

        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.exercise(1).name).isEqualTo("Bent-Over Rows")
        assertThat(viewModel.uiState.value.expandedVideo?.position).isEqualTo(1)
    }

    // The second position holds a substitute until the adjustment goes, when the
    // movement it replaced comes back to exactly that place in the day.
    private fun TestScope.substitutedViewModel(): RoutineDetailViewModel {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied() andThen null
        coEvery { adjustments.undo(5L, any()) } returns UndoResult.Restored(applied(), 0)
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns
                flowOf(listOf(planWithSubstituteInPlace())) andThen flowOf(listOf(storedPlan))
        }
        return viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
            .also { advanceUntilIdle() }
    }

    private fun planWithSubstituteInPlace() = storedPlan.copy(
        workoutDays = storedPlan.workoutDays.map { day ->
            if (day.id != 22L) {
                day
            } else {
                day.copy(
                    exercises = listOf(
                        day.exercises[0],
                        day.exercises[1].omitting(from = 1),
                        storedExercise(35, "dumbbell_step_up", "Dumbbell Step-Ups")
                    )
                )
            }
        }
    )

    @Test
    fun aGuidanceNoteOpensTheSheetOnTheExercisesAndTheReasonsOtherwise() = runTest {
        val viewModel = loadedViewModel()

        viewModel.openExercisePicker()

        assertThat(viewModel.uiState.value.showAdjustSheet).isTrue()
        assertThat(viewModel.uiState.value.isPickingExercise).isTrue()

        viewModel.dismissAdjustSheet()
        viewModel.openAdjustSheet()

        assertThat(viewModel.uiState.value.showAdjustSheet).isTrue()
        assertThat(viewModel.uiState.value.isPickingExercise).isFalse()
    }

    @Test
    fun completingTheWholeRoutineClearsTheTimer() = runTest {
        val viewModel = loadedViewModel()

        viewModel.startTimer(viewModel.exercise(2))
        advanceTimeBy(3_000)
        runCurrent()
        viewModel.completeRoutine()
        advanceTimeBy(5_000)
        runCurrent()

        assertThat(viewModel.uiState.value.timer).isNull()
        assertThat(viewModel.uiState.value.routine.isComplete).isTrue()
    }

    private fun storedExercise(id: Long, key: String, name: String, done: Boolean = false) =
        WorkoutExercise(
            id = id,
            exerciseKey = key,
            name = name,
            measure = ExerciseMeasure.WEIGHT_AND_REPS,
            sets = listOf(
                ExerciseSet(id = id * 10, setNumber = 1, targetReps = 12, targetWeightKg = 20f),
                ExerciseSet(id = id * 10 + 1, setNumber = 2, targetReps = 12, targetWeightKg = 20f)
            ),
            durationMinutes = 8,
            isCompleted = done
        )

    private val storedPlan = WeeklyWorkoutPlan(
        id = 7,
        userId = 1,
        weekNumber = 1,
        title = "Stored week",
        startDateMillis = weekStartingDaysAgo(0),
        workoutDays = listOf(
            WorkoutDay(
                id = 21,
                dayNumber = 1,
                title = "Stored Strength",
                status = WorkoutStatus.COMPLETED,
                duration = 8,
                exerciseCount = 1,
                equipment = listOf("Dumbbells"),
                exercises = listOf(storedExercise(30, "plank", "Plank", done = true)),
                completedAt = 1L
            ),
            WorkoutDay(
                id = 22,
                dayNumber = 3,
                title = "Stored Pull",
                status = WorkoutStatus.NOT_STARTED,
                duration = 16,
                exerciseCount = 2,
                equipment = listOf("Dumbbells"),
                exercises = listOf(
                    storedExercise(32, "bent_over_row", "Bent-Over Rows"),
                    storedExercise(33, "goblet_squat", "Goblet Squats")
                )
            )
        )
    )

    private fun repositoryWith(plan: WeeklyWorkoutPlan): UserRepository =
        mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(plan))
        }

    // The weekday exists in every week, so only the requested week number tells the routines apart
    @Test
    fun loadsTheDayOfTheRequestedWeek() = runTest {
        val laterWeek = storedPlan.copy(
            id = 8,
            weekNumber = 2,
            title = "Later week",
            workoutDays = storedPlan.workoutDays.map {
                it.copy(id = it.id + 100, title = it.title + " Again")
            }
        )
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(storedPlan, laterWeek))
        }

        val viewModel = viewModel(dayNumber = 3, repository = repository, weekNumber = 1)
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(routine.title).isEqualTo("Stored Pull")
            assertThat(weekNumber).isEqualTo(1)
        }
    }

    @Test
    fun loadsTheNewestWeekWhenNoneWasRequested() = runTest {
        val laterWeek = storedPlan.copy(
            id = 8,
            weekNumber = 2,
            title = "Later week",
            workoutDays = storedPlan.workoutDays.map {
                it.copy(id = it.id + 100, title = it.title + " Again")
            }
        )
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(storedPlan, laterWeek))
        }

        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(routine.title).isEqualTo("Stored Pull Again")
            assertThat(weekNumber).isEqualTo(2)
        }
    }

    @Test
    fun loadsTheStoredDayWhenOneExists() = runTest {
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan))
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(routine.title).isEqualTo("Stored Pull")
            assertThat(isLoaded).isTrue()
            assertThat(dayNumber).isEqualTo(2)
            assertThat(equipment).containsExactly("Dumbbells")
        }
    }

    // The completion guard has to tell the routine's arrival from the client finishing the day
    @Test
    fun theStateIsNotLoadedUntilTheRepositoryAnswers() = runTest {
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan))

        assertThat(viewModel.uiState.value.isLoaded).isFalse()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoaded).isTrue()
    }

    @Test
    fun togglingAnExercisePersistsItAndMarksTheDayInProgress() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.toggleExercise(1)
        advanceUntilIdle()

        coVerify {
            repository.updateWorkoutExercise(match { it.id == 32L && it.isCompleted }, 22L)
            repository.updateWorkoutDay(
                match { it.status == WorkoutStatus.IN_PROGRESS && it.completedAt == null },
                7L
            )
        }
    }

    @Test
    fun finishingTheRoutinePersistsTheDayAsCompleted() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.completeRoutine()
        advanceUntilIdle()

        coVerify {
            repository.updateWorkoutExercise(match { it.id == 32L && it.isCompleted }, 22L)
            repository.updateWorkoutExercise(match { it.id == 33L && it.isCompleted }, 22L)
            repository.updateWorkoutDay(
                match { it.status == WorkoutStatus.COMPLETED && it.completedAt != null },
                7L
            )
        }
    }

    @Test
    fun editingASetPersistsIt() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        val logged = viewModel.exercise(1).sets.first().copy(actualReps = 9, isCompleted = true)
        viewModel.updateSet(1, logged)
        advanceUntilIdle()

        coVerify {
            repository.updateExerciseSet(match { it.id == 320L && it.actualReps == 9 }, 32L)
        }
    }

    @Test
    fun aTypedNumberIsStoredAsTyped() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.updateSet(1, viewModel.exercise(1).sets.first().copy(actualReps = 9))
        advanceUntilIdle()

        coVerify {
            repository.updateExerciseSet(
                match { it.id == 320L && it.actualReps == 9 && it.actualOrigin == ActualOrigin.TYPED },
                32L
            )
        }
    }

    @Test
    fun deletingASetRemovesItsRowAndRenumbersTheRest() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.deleteSet(1, viewModel.exercise(1).sets.first().setNumber)
        advanceUntilIdle()

        assertThat(viewModel.exercise(1).sets.map { it.setNumber }).containsExactly(1)
        coVerify { repository.deleteExerciseSet(320L) }
        coVerify {
            repository.updateExerciseSet(match { it.id == 321L && it.setNumber == 1 }, 32L)
        }
    }

    // Deleting down to no sets at all is allowed, because Add set brings one back
    @Test
    fun everySetOfAnExerciseCanBeDeleted() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        repeat(2) {
            viewModel.exercise(1).sets.firstOrNull()?.let { set ->
                viewModel.deleteSet(1, set.setNumber)
            }
        }
        advanceUntilIdle()

        assertThat(viewModel.exercise(1).sets).isEmpty()
        coVerify(exactly = 2) { repository.deleteExerciseSet(any()) }
    }

    @Test
    fun anAddedSetIsPersistedAndKeepsItsStorageId() = runTest {
        val repository = repositoryWith(storedPlan)
        coEvery { repository.addExerciseSet(any(), 32L) } returns 99L
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.addSet(1)
        advanceUntilIdle()

        val added = viewModel.exercise(1).sets.last()
        assertThat(added.setNumber).isEqualTo(3)
        assertThat(added.id).isEqualTo(99L)
        coVerify { repository.addExerciseSet(match { it.setNumber == 3 }, 32L) }
    }

    @Test
    fun theRoutineCarriesEachExercisesPreviousPerformance() = runTest {
        val repository = repositoryWith(storedPlan)
        val history = listOf(
            ExerciseSet(id = 900, setNumber = 1, actualReps = 11, actualWeightKg = 18f, isCompleted = true)
        )
        coEvery {
            repository.getPreviousSets(1, "bent_over_row", 22, Long.MAX_VALUE)
        } returns history

        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        assertThat(viewModel.exercise(1).previousSets).isEqualTo(history)
        assertThat(viewModel.exercise(2).previousSets).isEmpty()
    }

    // A finished day shows the history it had at its own completion, not performances logged since
    @Test
    fun aFinishedDaysHistoryStopsAtItsOwnCompletion() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 1, repository = repository)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.routine.title).isEqualTo("Stored Strength")
        coVerify { repository.getPreviousSets(1, "plank", 21, 1L) }
    }

    @Test
    fun nothingStoredMeansNothingWritten() = runTest {
        val repository = emptyRepository()
        val viewModel = viewModel(repository = repository)
        advanceUntilIdle()

        viewModel.toggleExercise(3)
        viewModel.updateSet(3, ExerciseSet(setNumber = 1, targetReps = 12, actualReps = 20))
        viewModel.addSet(3)
        viewModel.deleteSet(3, 1)
        viewModel.completeRoutine()
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.updateWorkoutExercise(any(), any()) }
        coVerify(exactly = 0) { repository.updateWorkoutDay(any(), any()) }
        coVerify(exactly = 0) { repository.updateExerciseSet(any(), any()) }
        coVerify(exactly = 0) { repository.addExerciseSet(any(), any()) }
        coVerify(exactly = 0) { repository.deleteExerciseSet(any()) }
    }
    // The day is stored the way it is read back: by the PREVIOUS column and by next week's prompt
    @Test
    fun completingTheRoutineStoresThePrescribedNumbers() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.completeRoutine()
        advanceUntilIdle()

        coVerify {
            repository.updateExerciseSet(
                match { it.id == 320L && it.actualReps == it.targetReps && it.isCompleted },
                32L
            )
        }
    }

    @Test
    fun tickingASingleExerciseStoresItsPrescribedNumbers() = runTest {
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.toggleExercise(1)
        advanceUntilIdle()

        coVerify {
            repository.updateExerciseSet(match { it.actualReps == it.targetReps }, 32L)
        }
    }

    private fun partialOutcome(dayId: Long = 22L) = SessionOutcome(
        id = 5,
        workoutDayId = dayId,
        finishKind = FinishKind.PARTIAL,
        finishedAt = 2L,
        performedSetCount = 1,
        plannedSetCount = 4
    )

    @Test
    fun finishingEarlyMarksTheDayCompleteWithoutFillingASet() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()

        viewModel.updateSet(1, viewModel.exercise(1).sets.first().copy(actualReps = 9, isCompleted = true))
        advanceUntilIdle()
        viewModel.askToFinishEarly()
        viewModel.finishEarly()
        advanceUntilIdle()

        coVerify {
            repository.updateWorkoutDay(
                match { it.id == 22L && it.status == WorkoutStatus.COMPLETED && it.completedAt != null },
                7L
            )
            adjustments.saveOutcome(
                match {
                    it.workoutDayId == 22L && it.finishKind == FinishKind.PARTIAL &&
                        it.performedSetCount == 1 && it.plannedSetCount == 4
                }
            )
        }
        coVerify(exactly = 1) { repository.updateExerciseSet(any(), any()) }
        coVerify(exactly = 0) { repository.updateWorkoutExercise(any(), any()) }
        with(viewModel.uiState.value) {
            assertThat(outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)
            assertThat(isConfirmingFinishEarly).isFalse()
            assertThat(routine.exercises.count { it.isCompleted }).isEqualTo(0)
        }
    }

    @Test
    fun finishingEarlyReportsAFailedSaveAndRetries() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        coEvery { adjustments.saveOutcome(any()) } throws IllegalStateException("disk full") andThen 1L
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()

        viewModel.askToFinishEarly()
        viewModel.finishEarly()
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(saveFailed).isTrue()
            assertThat(outcome).isNull()
            assertThat(isConfirmingFinishEarly).isTrue()
        }
        coVerify {
            repository.updateWorkoutDay(match { it.id == 22L && it.status == WorkoutStatus.COMPLETED }, 7L)
            repository.updateWorkoutDay(match { it.id == 22L && it.status == WorkoutStatus.NOT_STARTED }, 7L)
        }

        viewModel.retryFinishEarly()
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(saveFailed).isFalse()
            assertThat(outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)
            assertThat(isConfirmingFinishEarly).isFalse()
        }
        coVerify(exactly = 2) { adjustments.saveOutcome(any()) }
    }

    @Test
    fun aSecondTapWhileSavingIsIgnored() = runTest {
        val adjustments = emptyAdjustments()
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan), adjustments = adjustments)
        advanceUntilIdle()
        val events = mutableListOf<SessionSavedEvent>()
        val collecting = launch { viewModel.savedEvents.toList(events) }

        viewModel.finishEarly()
        viewModel.finishEarly()
        advanceUntilIdle()

        assertThat(events).hasSize(1)
        coVerify(exactly = 1) { adjustments.saveOutcome(any()) }
        collecting.cancel()
    }

    @Test
    fun slidingToCompleteRecordsAFullOutcome() = runTest {
        val adjustments = emptyAdjustments()
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan), adjustments = adjustments)
        advanceUntilIdle()

        viewModel.completeRoutine()
        advanceUntilIdle()

        coVerify {
            adjustments.saveOutcome(
                match {
                    it.workoutDayId == 22L && it.finishKind == FinishKind.FULL &&
                        it.performedSetCount == 4 && it.plannedSetCount == 4
                }
            )
        }
        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.FULL)
    }

    @Test
    fun aFinishedEarlyDayStaysCompleteWhenANumberIsCorrected() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()

        viewModel.finishEarly()
        advanceUntilIdle()
        viewModel.updateSet(1, viewModel.exercise(1).sets.first().copy(actualReps = 9))
        advanceUntilIdle()

        coVerify(exactly = 0) {
            repository.updateWorkoutDay(match { it.status != WorkoutStatus.COMPLETED }, any())
            adjustments.deleteOutcome(any())
        }
        coVerify { repository.updateExerciseSet(match { it.id == 320L && it.actualReps == 9 }, 32L) }
        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)
    }

    private fun TestScope.finishedEarlyViewModel(
        repository: UserRepository = repositoryWith(storedPlan),
        adjustments: AdjustmentRepository = emptyAdjustments()
    ): RoutineDetailViewModel {
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()
        viewModel.finishEarly()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)
        return viewModel
    }

    @Test
    fun tickingASetOnAFinishedEarlyDayReopensIt() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        val viewModel = finishedEarlyViewModel(repository, adjustments)

        viewModel.updateSet(1, viewModel.exercise(1).sets.first().copy(isCompleted = true))
        advanceUntilIdle()

        coVerify { adjustments.deleteOutcome(22L) }
        coVerify {
            repository.updateWorkoutDay(
                match { it.id == 22L && it.status == WorkoutStatus.NOT_STARTED && it.completedAt == null },
                7L
            )
        }
        assertThat(viewModel.uiState.value.outcome).isNull()
        assertThat(viewModel.uiState.value.hasRemainingWork).isTrue()
    }

    @Test
    fun tickingAnExerciseOnAFinishedEarlyDayReopensIt() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        val viewModel = finishedEarlyViewModel(repository, adjustments)

        viewModel.toggleExercise(2)
        advanceUntilIdle()

        coVerify { adjustments.deleteOutcome(22L) }
        coVerify {
            repository.updateWorkoutDay(match { it.id == 22L && it.status == WorkoutStatus.IN_PROGRESS }, 7L)
        }
        assertThat(viewModel.uiState.value.outcome).isNull()
    }

    @Test
    fun startingOverAFinishedEarlyDayReopensIt() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        val viewModel = finishedEarlyViewModel(repository, adjustments)

        viewModel.clearProgress()
        advanceUntilIdle()

        coVerify { adjustments.deleteOutcome(22L) }
        coVerify {
            repository.updateWorkoutDay(
                match { it.id == 22L && it.status == WorkoutStatus.NOT_STARTED && it.completedAt == null },
                7L
            )
        }
        assertThat(viewModel.uiState.value.outcome).isNull()
    }

    @Test
    fun startingOverAFullyCompletedDayClearsItsOutcomeToo() = runTest {
        val repository = repositoryWith(storedPlan)
        val adjustments = emptyAdjustments()
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()
        viewModel.completeRoutine()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.FULL)

        viewModel.clearProgress()
        advanceUntilIdle()

        coVerify { adjustments.deleteOutcome(22L) }
        coVerify {
            repository.updateWorkoutDay(
                match { it.id == 22L && it.status == WorkoutStatus.NOT_STARTED && it.completedAt == null },
                7L
            )
        }
        assertThat(viewModel.uiState.value.outcome).isNull()
    }

    @Test
    fun correctingANumberOnAFullyCompletedDayLeavesItsOutcomeAlone() = runTest {
        val adjustments = emptyAdjustments()
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan), adjustments = adjustments)
        advanceUntilIdle()
        viewModel.completeRoutine()
        advanceUntilIdle()

        viewModel.updateSet(1, viewModel.exercise(1).sets.first().copy(actualReps = 9))
        advanceUntilIdle()

        coVerify(exactly = 0) { adjustments.deleteOutcome(any()) }
        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.FULL)
    }

    @Test
    fun startingOverWithdrawsASubstituteKeptOnlyForItsPerformedSet() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns null
        coEvery { adjustments.withdrawUndoneSubstitutes(22L) } returns 1
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns
                flowOf(listOf(planWithKeptSubstitute())) andThen flowOf(listOf(storedPlan))
        }
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.routine.exercises).hasSize(3)

        viewModel.clearProgress()
        advanceUntilIdle()

        coVerify { adjustments.withdrawUndoneSubstitutes(22L) }
        assertThat(viewModel.uiState.value.routine.exercises.map { it.name })
            .containsExactly("Bent-Over Rows", "Goblet Squats")
    }

    @Test
    fun startingOverLeavesTheDayAloneWhenNothingIsWithdrawn() = runTest {
        val adjustments = emptyAdjustments()
        val repository = repositoryWith(storedPlan)
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()

        viewModel.clearProgress()
        advanceUntilIdle()

        coVerify { adjustments.withdrawUndoneSubstitutes(22L) }
        coVerify(exactly = 1) { repository.getWeeklyWorkoutPlans(1) }
    }

    private fun planWithKeptSubstitute() = storedPlan.copy(
        workoutDays = storedPlan.workoutDays.map { day ->
            if (day.id != 22L) {
                day
            } else {
                day.copy(
                    exercises = day.exercises + storedExercise(34, "dumbbell_step_up", "Step-Ups").copy(
                        addedBy = 5L,
                        sets = listOf(
                            ExerciseSet(
                                id = 340,
                                setNumber = 1,
                                targetReps = 12,
                                actualReps = 12,
                                isCompleted = true
                            )
                        )
                    )
                )
            }
        }
    )

    @Test
    fun addingOrDeletingASetOnAFinishedEarlyDayReopensIt() = runTest {
        val adjustments = emptyAdjustments()
        val viewModel = finishedEarlyViewModel(adjustments = adjustments)

        viewModel.addSet(1)
        advanceUntilIdle()
        coVerify(exactly = 1) { adjustments.deleteOutcome(22L) }
        assertThat(viewModel.uiState.value.outcome).isNull()

        viewModel.finishEarly()
        advanceUntilIdle()
        viewModel.deleteSet(1, 1)
        advanceUntilIdle()

        coVerify(exactly = 2) { adjustments.deleteOutcome(22L) }
        assertThat(viewModel.uiState.value.outcome).isNull()
    }

    @Test
    fun aReopenedDayCanBeFinishedEarlyAgainOrInFull() = runTest {
        val adjustments = emptyAdjustments()
        val viewModel = finishedEarlyViewModel(adjustments = adjustments)

        viewModel.toggleExercise(1)
        advanceUntilIdle()
        viewModel.finishEarly()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)
        assertThat(viewModel.uiState.value.outcome?.performedSetCount).isEqualTo(2)

        viewModel.completeRoutine()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.FULL)
        assertThat(viewModel.uiState.value.hasRemainingWork).isFalse()
        coVerify(exactly = 3) { adjustments.saveOutcome(any()) }
    }

    @Test
    fun completingAReopenedDayStampsItsOwnTime() = runTest {
        val finishedEarlier = storedPlan.copy(
            workoutDays = storedPlan.workoutDays.map {
                if (it.id == 22L) it.copy(status = WorkoutStatus.COMPLETED, completedAt = 1L) else it
            }
        )
        val repository = repositoryWith(finishedEarlier)
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getOutcome(22L) } returns partialOutcome()
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()

        viewModel.completeRoutine()
        advanceUntilIdle()

        coVerify { adjustments.deleteOutcome(22L) }
        coVerify {
            repository.updateWorkoutDay(
                match { it.id == 22L && it.status == WorkoutStatus.COMPLETED && it.completedAt != 1L },
                7L
            )
        }
        coVerify(exactly = 0) { repository.updateWorkoutDay(match { it.completedAt == 1L }, any()) }
    }

    @Test
    fun adjustingIsOfferedByTheWorkLeftNotByTheOutcome() = runTest {
        val viewModel = finishedEarlyViewModel()
        assertThat(viewModel.uiState.value.hasRemainingWork).isTrue()

        viewModel.completeRoutine()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.hasRemainingWork).isFalse()
    }

    @Test
    fun aStoredOutcomeIsLoadedIntoState() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getOutcome(22L) } returns partialOutcome()

        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan), adjustments = adjustments)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.outcome).isEqualTo(partialOutcome())
    }

    // The event is what navigates, and only a save sends one: a screen rebuilt
    // around a stored outcome must not be sent to the saved screen again.
    @Test
    fun theSavedEventFiresOnce() = runTest {
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan))
        advanceUntilIdle()
        val events = mutableListOf<SessionSavedEvent>()
        val collecting = launch { viewModel.savedEvents.toList(events) }

        viewModel.finishEarly()
        advanceUntilIdle()

        assertThat(events).containsExactly(
            SessionSavedEvent(
                dayNumber = 2,
                weekNumber = 1,
                performedExercises = 0,
                plannedExercises = 2
            )
        )

        val adjustments = emptyAdjustments()
        coEvery { adjustments.getOutcome(22L) } returns partialOutcome()
        val restored = viewModel(dayNumber = 3, repository = repositoryWith(storedPlan), adjustments = adjustments)
        val restoredEvents = mutableListOf<SessionSavedEvent>()
        val collectingRestored = launch { restored.savedEvents.toList(restoredEvents) }
        advanceUntilIdle()

        assertThat(restoredEvents).isEmpty()
        assertThat(restored.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)
        collecting.cancel()
        collectingRestored.cancel()
    }

    private fun WorkoutExercise.omitting(from: Int) = copy(
        sets = sets.map { if (it.setNumber >= from) it.copy(omittedBy = 5L) else it }
    )

    private fun adjustedPlan() = storedPlan.copy(
        workoutDays = storedPlan.workoutDays.map { day ->
            if (day.id != 22L) {
                day
            } else {
                day.copy(
                    exercises = listOf(
                        day.exercises[0].omitting(from = 1),
                        day.exercises[1].omitting(from = 2)
                    )
                )
            }
        }
    )

    private fun replaceProposal() = AdjustmentProposal(
        proposalId = "proposal-1",
        requestId = "request-1",
        sessionId = "day:22",
        baseRevision = "revision-1",
        policyVersion = "test",
        changes = listOf(
            ProposalChange(
                kind = ChangeKind.REPLACE_UNPERFORMED,
                before = ExerciseSnapshot(
                    exerciseInstanceId = "exercise:33",
                    catalogKey = "goblet_squat",
                    sets = listOf(SetSnapshot("set:330", 12, 20f, null, null))
                ),
                after = ExerciseSnapshot(
                    exerciseInstanceId = "new",
                    catalogKey = "dumbbell_step_up",
                    sets = listOf(SetSnapshot("new:1", 12, null, null, null))
                )
            )
        ),
        preservedPerformedSetIds = emptyList(),
        reasonCode = ReasonCode.EQUIPMENT_CONSTRAINT,
        tradeoffCode = TradeoffCode.DIFFERENT_RESISTANCE.wire,
        factReferences = emptyList()
    )

    private fun applied(proposal: AdjustmentProposal = replaceProposal()) = AppliedAdjustment(
        id = 5,
        workoutDayId = 22,
        proposal = proposal,
        reason = AdjustmentReason.EQUIPMENT_UNAVAILABLE,
        appliedAt = 1L
    )

    @Test
    fun anOmittedSetIsHiddenFromTheRoutine() = runTest {
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(adjustedPlan()))
        advanceUntilIdle()

        val exercises = viewModel.uiState.value.routine.exercises
        assertThat(exercises.map { it.name }).containsExactly("Goblet Squats")
        assertThat(exercises.single().sets).hasSize(1)
    }

    @Test
    fun aHiddenExerciseDoesNotBlockCompletion() = runTest {
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(adjustedPlan()))
        advanceUntilIdle()

        viewModel.toggleExercise(1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.routine.isComplete).isTrue()
    }

    @Test
    fun anAdjustedDayReportsFewerExercisesAndMinutesThanItsStoredColumns() {
        val day = adjustedPlan().workoutDays.first { it.id == 22L }

        assertThat(day.derivedExerciseCount()).isLessThan(day.exerciseCount)
        assertThat(day.remainingMinutes(UserProfile(id = 1), SampleWorkoutData.catalog))
            .isLessThan(day.duration)
    }

    // One estimate for the header, the plan card and the per-exercise minutes,
    // adjusted or not: a stale stored duration is never what the screen shows.
    @Test
    fun theHeaderAndThePlanCardAgreeOnTheMinutes() = runTest {
        val plan = adjustedPlan()
        val day = plan.workoutDays.first { it.id == 22L }
        val card = WeeklyPlanViewModel.stateFor(
            plan = plan,
            user = UserProfile(id = 1),
            catalog = SampleWorkoutData.catalog
        ).days.first { it.day.id == 22L }

        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(plan))
        advanceUntilIdle()

        val header = checkNotNull(viewModel.uiState.value.totalMinutes)
        assertThat(header).isEqualTo(card.minutes)
        assertThat(header).isEqualTo(day.remainingMinutes(UserProfile(id = 1), SampleWorkoutData.catalog))
        assertThat(header).isNotEqualTo(day.duration)
        assertThat(viewModel.uiState.value.routine.exercises.map { it.minutes })
            .isNotEqualTo(day.visibleExercises.map { it.durationMinutes })
    }

    // The cards and the review print the day's own names, and one screen may
    // not call the same exercise two things.
    @Test
    fun theBannerNamesTheReplacedExerciseAsTheDayStoresIt() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied()
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(planWithSubstitute()),
            adjustments = adjustments
        )
        advanceUntilIdle()

        val banner = checkNotNull(viewModel.uiState.value.adjustedBanner)
        assertThat(banner.messageRes).isEqualTo(R.string.adjusted_replaced_banner_format)
        assertThat(banner.fromName).isEqualTo("Goblet Squats")
        assertThat(banner.toName).isEqualTo("Dumbbell Step-Ups")
        assertThat(banner.fromName).isNotEqualTo(SampleWorkoutData.catalog["goblet_squat"]?.name)
        assertThat(banner.toName).isNotEqualTo(SampleWorkoutData.catalog["dumbbell_step_up"]?.name)
    }

    @Test
    fun theBannerListsRegionsInTheOrderTheReviewUses() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied(reduceProposal())
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(storedPlan),
            adjustments = adjustments
        )
        advanceUntilIdle()

        val banner = checkNotNull(viewModel.uiState.value.adjustedBanner)
        assertThat(banner.messageRes).isEqualTo(R.string.adjusted_time_banner_format)
        assertThat(banner.regions)
            .containsExactly(MuscleRegion.SHOULDERS, MuscleRegion.QUADS)
            .inOrder()
    }

    private fun planWithSubstitute() = adjustedPlan().let { plan ->
        plan.copy(
            workoutDays = plan.workoutDays.map { day ->
                if (day.id != 22L) {
                    day
                } else {
                    day.copy(
                        exercises = day.exercises +
                            storedExercise(35, "dumbbell_step_up", "Dumbbell Step-Ups")
                    )
                }
            }
        )
    }

    private fun reduceProposal() = replaceProposal().copy(
        changes = listOf(
            reduction("exercise:33", "goblet_squat"),
            reduction("exercise:32", "barbell_overhead_press")
        )
    )

    private fun reduction(instanceId: String, key: String) = ProposalChange(
        kind = ChangeKind.REDUCE_UNPERFORMED,
        before = ExerciseSnapshot(instanceId, key, listOf(SetSnapshot("set:1", 12, null, null, null))),
        after = ExerciseSnapshot(instanceId, key, emptyList())
    )

    @Test
    fun undoRefreshesTheDay() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied() andThen null
        coEvery { adjustments.undo(5L, any()) } returns UndoResult.Restored(applied(), 2)
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns
                flowOf(listOf(adjustedPlan())) andThen flowOf(listOf(storedPlan))
        }

        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.routine.exercises).hasSize(1)

        viewModel.undoAdjustment()
        advanceUntilIdle()

        coVerify { adjustments.undo(5L, any()) }
        assertThat(viewModel.uiState.value.routine.exercises).hasSize(2)
        assertThat(viewModel.uiState.value.adjustedBanner).isNull()
        assertThat(viewModel.uiState.value.undoKeptSets).isEqualTo(2)

        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.undoKeptSets).isNull()
    }

    @Test
    fun undoingGivesTheIncludedCycleBack() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied() andThen null
        coEvery { adjustments.undo(5L, any()) } returns UndoResult.Restored(applied(), 0)
        val allowance = FakeAllowance("proposal-1")
        val viewModel = viewModel(
            dayNumber = 3, repository = repositoryWith(adjustedPlan()), adjustments = adjustments, allowance = allowance
        )
        advanceUntilIdle()

        viewModel.undoAdjustment()
        advanceUntilIdle()

        assertThat(allowance.includedCycleId()).isNull()
    }

    @Test
    fun undoingReopensAFinishedEarlyDay() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied() andThen null
        coEvery { adjustments.undo(5L, any()) } returns UndoResult.Restored(applied(), 0)
        var saved: SessionOutcome? = null
        coEvery { adjustments.saveOutcome(any()) } coAnswers { saved = firstArg(); 1L }
        coEvery { adjustments.getOutcome(22L) } coAnswers { saved }
        val repository = mockk<UserRepository>(relaxed = true).also {
            coEvery { it.getCurrentUser() } returns UserProfile(id = 1)
            every { it.getWeeklyWorkoutPlans(1) } returns
                flowOf(listOf(adjustedPlan())) andThen flowOf(listOf(storedPlan))
        }
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()
        viewModel.finishEarly()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.outcome?.finishKind).isEqualTo(FinishKind.PARTIAL)

        viewModel.undoAdjustment()
        advanceUntilIdle()

        coVerify { adjustments.deleteOutcome(22L) }
        assertThat(viewModel.uiState.value.outcome).isNull()
        coVerify {
            repository.updateWorkoutDay(match { it.id == 22L && it.status != WorkoutStatus.COMPLETED }, 7L)
        }
    }

    @Test
    fun anUndoThatDidNotLandKeepsTheCycleSpent() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied()
        coEvery { adjustments.undo(5L, any()) } returns UndoResult.Failed(IllegalStateException("disk full"))
        val allowance = FakeAllowance("proposal-1")
        val viewModel = viewModel(
            dayNumber = 3, repository = repositoryWith(adjustedPlan()), adjustments = adjustments, allowance = allowance
        )
        advanceUntilIdle()

        viewModel.undoAdjustment()
        advanceUntilIdle()

        assertThat(allowance.includedCycleId()).isEqualTo("proposal-1")
    }

    // Undo brings the omitted rows back, and two sets numbered the same would
    // send an edit or a swipe to the wrong row.
    @Test
    fun anAddedSetNumbersPastTheOmittedRows() = runTest {
        val repository = repositoryWith(adjustedPlan())
        val viewModel = viewModel(dayNumber = 3, repository = repository)
        advanceUntilIdle()

        viewModel.addSet(1)
        advanceUntilIdle()

        assertThat(viewModel.exercise(1).sets.map { it.setNumber }).containsExactly(1, 3).inOrder()
        coVerify { repository.addExerciseSet(match { it.setNumber == 3 }, 33L) }
    }

    @Test
    fun aDayFromAWeekThatIsOverIsARecord() = runTest {
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(storedPlan.copy(startDateMillis = weekStartingDaysAgo(7)))
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isReadOnly).isTrue()
    }

    // The week's last day is today's, so a day earlier in it is still a session
    // someone can correct an hour later
    @Test
    fun aDayInTheWeekBeingTrainedStaysWritable() = runTest {
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(storedPlan.copy(startDateMillis = weekStartingDaysAgo(6)))
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isReadOnly).isFalse()
    }

    // A plan with no stored start date runs from the day it was created, which
    // is how the progress screen has always dated it.
    @Test
    fun aDayFromAPlanWithNoStartDateIsDatedFromTheDayThePlanWasMade() = runTest {
        val created = weekStartingDaysAgo(1)
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(
                storedPlan.copy(startDateMillis = null, createdAt = created)
            )
        )
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(dateMillis).isEqualTo(WorkoutWeek.dateOfDay(created, 3))
            assertThat(isReadOnly).isFalse()
        }
    }

    // Nothing re-reads the date while the screen stays composed, so the week it
    // was opened in has to be settled again every time the day is read.
    @Test
    fun aDayLeftOpenPastTheEndOfItsWeekIsARecordWhenItIsReadAgain() = runTest {
        val wallClock = TestWallClock()
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(storedPlan.copy(startDateMillis = weekStartingDaysAgo(6))),
            wallClock = wallClock
        )
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isReadOnly).isFalse()

        wallClock.now += TimeUnit.DAYS.toMillis(1)
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isReadOnly).isTrue()
    }

    @Test
    fun aFinishedDayInTheWeekBeingTrainedStaysWritable() = runTest {
        val finished = storedPlan.copy(
            workoutDays = storedPlan.workoutDays.map {
                it.copy(status = WorkoutStatus.COMPLETED, completedAt = 1L)
            }
        )
        val viewModel = viewModel(dayNumber = 3, repository = repositoryWith(finished))
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isReadOnly).isFalse()
    }

    @Test
    fun aRecordOffersNeitherAnAdjustmentNorTheWorkItNeverFinished() = runTest {
        val viewModel = viewModel(
            dayNumber = 3,
            repository = repositoryWith(storedPlan.copy(startDateMillis = weekStartingDaysAgo(7)))
        )
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.routine.hasUnperformedWork).isTrue()
        assertThat(viewModel.uiState.value.hasRemainingWork).isFalse()
    }

    @Test
    fun noMutatorTouchesADayFromAWeekThatIsOver() = runTest {
        val adjustments = emptyAdjustments()
        coEvery { adjustments.getActiveAdjustment(22L) } returns applied()
        val repository = repositoryWith(
            adjustedPlan().copy(startDateMillis = weekStartingDaysAgo(7))
        )
        val viewModel = viewModel(dayNumber = 3, repository = repository, adjustments = adjustments)
        advanceUntilIdle()

        val before = viewModel.uiState.value
        val set = viewModel.exercise(1).sets.first()

        viewModel.toggleExercise(1)
        viewModel.updateSet(1, set.copy(actualReps = 9, isCompleted = true))
        viewModel.addSet(1)
        viewModel.deleteSet(1, set.setNumber)
        viewModel.completeRoutine()
        viewModel.askToFinishEarly()
        viewModel.finishEarly()
        viewModel.clearProgress()
        viewModel.startTimer(viewModel.exercise(1))
        viewModel.openAdjustSheet()
        viewModel.openExercisePicker()
        viewModel.undoAdjustment()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value).isEqualTo(before)
        coVerify(exactly = 0) {
            repository.updateWorkoutDay(any(), any())
            repository.updateWorkoutExercise(any(), any())
            repository.updateExerciseSet(any(), any())
            repository.addExerciseSet(any(), any())
            repository.deleteExerciseSet(any())
            adjustments.saveOutcome(any())
            adjustments.deleteOutcome(any())
            adjustments.undo(any(), any())
        }
    }

    private companion object {
        // Not a whole minute: the block the card shows rounds up to one.
        const val HOLD_SECONDS = 45
    }
}
