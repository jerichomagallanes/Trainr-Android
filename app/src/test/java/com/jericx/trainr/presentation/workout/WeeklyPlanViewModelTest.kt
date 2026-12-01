package com.jericx.trainr.presentation.workout

import androidx.lifecycle.SavedStateHandle
import com.jericx.trainr.presentation.Screen
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.unstuck.AdjustmentReason
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.PreferenceKind
import com.jericx.trainr.domain.unstuck.SessionOutcome
import com.jericx.trainr.domain.unstuck.TrainingPreference
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.presentation.unstuck.TodayAdjustmentKind
import com.jericx.trainr.presentation.unstuck.feedback.appliedAdjustment
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.presentation.workout.util.isReadyForTheNextWeek
import com.jericx.trainr.presentation.workout.util.mondayOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyPlanViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var userRepository: UserRepository
    private lateinit var adjustmentRepository: AdjustmentRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        userRepository = mockk(relaxed = true)
        adjustmentRepository = mockk(relaxed = true)
        coEvery { adjustmentRepository.getOutcomes(any()) } returns emptyList()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Home passes no week; Weekly Progress passes the one that was tapped.
    private fun viewModel(weekNumber: Int? = null) = WeeklyPlanViewModel(
        SavedStateHandle(
            weekNumber?.let { mapOf(Screen.WeekPlan.ARG_WEEK_NUMBER to it) } ?: emptyMap()
        ),
        userRepository,
        adjustmentRepository,
        SampleWorkoutData.catalog,
        WallClock { System.currentTimeMillis() }
    )

    private fun storePlans(vararg plans: WeeklyWorkoutPlan) {
        coEvery { userRepository.getLatestWeeklyWorkoutPlan(1) } returns
            plans.maxByOrNull { it.weekNumber }
        plans.forEach { plan ->
            coEvery { userRepository.getWeeklyWorkoutPlan(1, plan.weekNumber) } returns plan
        }
    }

    private val storedPlan = WeeklyWorkoutPlan(
        id = 9,
        userId = 1,
        weekNumber = 1,
        title = "Stored week",
        workoutDays = listOf(
            WorkoutDay(
                id = 1,
                dayNumber = 2,
                title = "Stored workout",
                status = WorkoutStatus.NOT_STARTED,
                duration = 30,
                exerciseCount = 3,
                equipment = emptyList(),
                exercises = listOf(WorkoutExercise(name = "Stored movement"))
            )
        )
    )

    @Test
    fun fallsBackToSampleDataWhenThereIsNoUser() = runTest {
        coEvery { userRepository.getCurrentUser() } returns null

        val viewModel = viewModel()
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(hasLoaded).isTrue()
            assertThat(hasPlan).isFalse()
            assertThat(days).isEmpty()
        }
    }

    @Test
    fun fallsBackToSampleDataWhenTheUserHasNoPlanYet() = runTest {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans()

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.hasPlan).isFalse()
    }

    @Test
    fun usesTheStoredPlanWhenOneExists() = runTest {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(storedPlan)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.plan).isEqualTo(storedPlan)
        assertThat(viewModel.uiState.value.hasPlan).isTrue()
    }

    @Test
    fun showsTheWeekThatWasAskedFor() = runTest {
        val weekTwo = storedPlan.copy(id = 10, weekNumber = 2, title = "Second week")
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(storedPlan, weekTwo)

        val viewModel = viewModel(weekNumber = 1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.plan).isEqualTo(storedPlan)
    }

    @Test
    fun showsTheLatestWeekWhenSeveralAreStored() = runTest {
        val weekTwo = storedPlan.copy(id = 10, weekNumber = 2, title = "Second week")
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(weekTwo, storedPlan)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.plan).isEqualTo(weekTwo)
    }

    @Test
    fun aStoredPlanRendersItsOwnDates() = runTest {
        val start = 1_755_000_000_000L
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(storedPlan.copy(startDateMillis = start))

        val viewModel = viewModel()
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(weekStartMillis).isEqualTo(start)
            assertThat(days.single().dateMillis)
                .isEqualTo(WorkoutWeek.dateOfDay(start, storedPlan.workoutDays.single().dayNumber))
            assertThat(weekEndMillis).isEqualTo(WorkoutWeek.dateOfDay(start, 7))
        }
    }

    @Test
    fun givesEveryWorkoutDayADate() = runTest {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(SampleWorkoutData.weekOne)

        val viewModel = viewModel()
        advanceUntilIdle()

        val days = viewModel.uiState.value.days
        assertThat(days).hasSize(SampleWorkoutData.weekOne.workoutDays.size)
        assertThat(days.map { it.dateMillis }.toSet()).hasSize(days.size)
    }

    @Test
    fun todaysWorkoutIsTheFirstDayStillOutstanding() {
        val state = WeeklyPlanViewModel.stateFor(
            SampleWorkoutData.weekOne,
            nowMillis = SampleWorkoutData.dateOf(3)
        )

        assertThat(state.nextWorkout?.day?.title).isEqualTo("Cardio & Core")
    }
    private fun weekStarting(start: Long, vararg statuses: WorkoutStatus) = storedPlan.copy(
        startDateMillis = start,
        workoutDays = statuses.mapIndexed { index, status ->
            storedPlan.workoutDays.first().copy(
                id = index + 1L,
                dayNumber = index + 1,
                status = status,
                exercises = storedPlan.workoutDays.first().exercises.map {
                    it.copy(isCompleted = status == WorkoutStatus.COMPLETED)
                }
            )
        }
    )

    @Test
    fun aFinishedWeekCanStartTheNextOne() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekStarting(start, WorkoutStatus.COMPLETED, WorkoutStatus.COMPLETED),
            nowMillis = start + TimeUnit.DAYS.toMillis(2)
        )

        assertThat(state.canStartNextWeek).isTrue()
    }

    // A missed day must not strand the plan, so a week whose dates have run out also leads on
    @Test
    fun anExpiredWeekCanStartTheNextOneEvenUnfinished() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekStarting(start, WorkoutStatus.COMPLETED, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(8)
        )

        assertThat(state.canStartNextWeek).isTrue()
    }

    @Test
    fun anUnfinishedWeekStillRunningCannotSkipAhead() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekStarting(start, WorkoutStatus.COMPLETED, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(2)
        )

        assertThat(state.canStartNextWeek).isFalse()
    }


    private fun sessions(vararg statuses: WorkoutStatus) = listOf(1, 3, 5)
        .mapIndexed { index, slot ->
            storedPlan.workoutDays.first().copy(
                id = index + 1L,
                dayNumber = slot,
                title = "Session $index",
                status = statuses.getOrElse(index) { WorkoutStatus.NOT_STARTED }
            )
        }

    // Sessions swap weekday slots; the slots themselves stay where they are.
    @Test
    fun movingASessionLaterHandsItTheLaterWeekdaySlot() {
        val moved = WeeklyPlanViewModel.reorderedDays(sessions(), from = 0, to = 2)

        assertThat(moved.map { it.title })
            .containsExactly("Session 1", "Session 2", "Session 0").inOrder()
        assertThat(moved.map { it.dayNumber }).containsExactly(1, 3, 5).inOrder()
    }

    @Test
    fun movingASessionEarlierPushesTheOthersDown() {
        val moved = WeeklyPlanViewModel.reorderedDays(sessions(), from = 2, to = 0)

        assertThat(moved.map { it.title })
            .containsExactly("Session 2", "Session 0", "Session 1").inOrder()
        assertThat(moved.map { it.dayNumber }).containsExactly(1, 3, 5).inOrder()
    }

    @Test
    fun aFinishedSessionCannotBeMoved() {
        val days = sessions(WorkoutStatus.COMPLETED)

        assertThat(WeeklyPlanViewModel.reorderedDays(days, from = 0, to = 2)).isEqualTo(days)
    }

    @Test
    fun nothingCanBeDraggedAcrossAFinishedSession() {
        val days = sessions(WorkoutStatus.NOT_STARTED, WorkoutStatus.COMPLETED)

        assertThat(WeeklyPlanViewModel.reorderedDays(days, from = 2, to = 0)).isEqualTo(days)
        assertThat(WeeklyPlanViewModel.reorderedDays(days, from = 0, to = 2)).isEqualTo(days)
    }

    @Test
    fun aMoveThatGoesNowhereChangesNothing() {
        val days = sessions()

        assertThat(WeeklyPlanViewModel.reorderedDays(days, from = 1, to = 1)).isEqualTo(days)
        assertThat(WeeklyPlanViewModel.reorderedDays(days, from = 0, to = 9)).isEqualTo(days)
    }

    @Test
    fun aMovedSessionIsPersistedOnItsNewWeekday() = runTest {
        val plan = storedPlan.copy(workoutDays = sessions())
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(plan)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.moveDay(from = 0, to = 1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.plan.workoutDays.map { it.title })
            .containsExactly("Session 1", "Session 0", "Session 2").inOrder()
        coVerify {
            userRepository.updateWorkoutDay(
                match { it.title == "Session 0" && it.dayNumber == 3 },
                plan.id
            )
        }
        coVerify {
            userRepository.updateWorkoutDay(
                match { it.title == "Session 1" && it.dayNumber == 1 },
                plan.id
            )
        }
    }

    private fun loggedSet(number: Int, done: Boolean) =
        ExerciseSet(setNumber = number, isCompleted = done)

    private fun weekOfSessions(start: Long, vararg statuses: WorkoutStatus) = storedPlan.copy(
        startDateMillis = start,
        workoutDays = statuses.mapIndexed { index, status ->
            storedPlan.workoutDays.first().copy(
                id = index + 1L,
                dayNumber = index + 1,
                title = "Session $index",
                status = status,
                exercises = storedPlan.workoutDays.first().exercises.map {
                    it.copy(isCompleted = status == WorkoutStatus.COMPLETED)
                }
            )
        }
    )

    // Missed is derived from the calendar, never stored, so moving a day later un-misses it
    @Test
    fun anUnfinishedDayThatHasPassedReadsAsMissed() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.NOT_STARTED, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(1)
        )

        assertThat(state.days[0].isMissed).isTrue()
        assertThat(state.days[1].isMissed).isFalse()
    }

    @Test
    fun aFinishedDayInThePastIsNotMissed() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.COMPLETED),
            nowMillis = start + TimeUnit.DAYS.toMillis(3)
        )

        assertThat(state.days[0].isMissed).isFalse()
    }

    // The day opens as a record that plainly shows the sets that were logged,
    // so the card may not chip it the way it chips a day nobody touched.
    @Test
    fun aDayThatHasPassedWithWorkLoggedOnItIsPartlyDoneRatherThanMissed() {
        val start = mondayOf(1_755_000_000_000L)
        val week = weekOfSessions(start, WorkoutStatus.IN_PROGRESS)
        val trained = week.copy(
            workoutDays = week.workoutDays.map { day ->
                day.copy(
                    exercises = day.exercises.map {
                        it.copy(sets = listOf(loggedSet(1, done = true), loggedSet(2, done = false)))
                    }
                )
            }
        )

        val state = WeeklyPlanViewModel.stateFor(
            plan = trained,
            nowMillis = start + TimeUnit.DAYS.toMillis(3)
        )

        assertThat(state.days[0].isMissed).isFalse()
        assertThat(state.days[0].isPartlyDone).isTrue()
    }

    @Test
    fun aDayThatHasPassedWithNothingLoggedOnItIsStillMissed() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.IN_PROGRESS),
            nowMillis = start + TimeUnit.DAYS.toMillis(3)
        )

        assertThat(state.days[0].isMissed).isTrue()
        assertThat(state.days[0].isPartlyDone).isFalse()
    }

    // The plan screen, the progress screen and the readiness rule each dated a
    // plan with no start date their own way, which put the same week in two
    // different years.
    @Test
    fun everyScreenDatesAPlanWithNoStartDateFromTheDayItWasMade() {
        val created = mondayOf(1_755_000_000_000L) + TimeUnit.HOURS.toMillis(9)
        val plan = storedPlan.copy(startDateMillis = null, createdAt = created)
        val dayAfterTheWeek = WorkoutWeek.dateOfDay(WorkoutWeek.startOfDay(created), 8)

        val state = WeeklyPlanViewModel.stateFor(plan = plan, nowMillis = created)
        val progress = WeeklyProgressViewModel.weekProgressOf(plan, nowMillis = created)

        assertThat(state.weekStartMillis).isEqualTo(WorkoutWeek.startOfDay(created))
        assertThat(progress.startDateMillis).isEqualTo(state.weekStartMillis)
        assertThat(plan.isReadyForTheNextWeek(nowMillis = created)).isFalse()
        assertThat(plan.isReadyForTheNextWeek(nowMillis = dayAfterTheWeek)).isTrue()
    }

    // Frozen means a day whose date has gone: it can be neither dragged nor dropped onto
    @Test
    fun everyDayThatHasPassedIsFrozen() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.NOT_STARTED, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(1)
        )

        assertThat(state.days[0].isFrozen).isTrue()
        assertThat(state.days[1].isFrozen).isFalse()
    }

    @Test
    fun theStartButtonSkipsDaysThatHavePassed() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.NOT_STARTED, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(1)
        )

        assertThat(state.nextWorkout?.day?.title).isEqualTo("Session 1")
        assertThat(state.nextWorkoutIsToday).isTrue()
    }

    @Test
    fun theStartButtonNamesTheNextDayWhenThereIsNoneToday() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            // Sessions on Monday and Wednesday, looked at on Tuesday.
            plan = storedPlan.copy(
                startDateMillis = start,
                workoutDays = listOf(1, 3).mapIndexed { index, slot ->
                    storedPlan.workoutDays.first().copy(
                        id = index + 1L,
                        dayNumber = slot,
                        title = "Session $index",
                        status = WorkoutStatus.NOT_STARTED
                    )
                }
            ),
            nowMillis = start + TimeUnit.DAYS.toMillis(1)
        )

        assertThat(state.nextWorkout?.day?.title).isEqualTo("Session 1")
        assertThat(state.nextWorkoutIsToday).isFalse()
    }

    @Test
    fun theStartButtonFallsBackToAMissedDayWhenNothingIsLeft() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(5)
        )

        assertThat(state.nextWorkout?.day?.title).isEqualTo("Session 0")
        assertThat(state.nextWorkoutIsToday).isFalse()
    }

    // Readiness counts the outcome, so the start button must too, or a week
    // closed with nothing logged offers neither a session nor a way on.
    @Test
    fun aDayClosedWithNothingPerformedIsStillOfferedAsTheNextSession() {
        val start = mondayOf(1_755_000_000_000L)
        val week = weekOfSessions(start, WorkoutStatus.COMPLETED, WorkoutStatus.COMPLETED)
        val state = WeeklyPlanViewModel.stateFor(
            plan = week.copy(
                workoutDays = week.workoutDays.mapIndexed { index, day ->
                    if (index == 0) day else day.copy(
                        exercises = day.exercises.map { it.copy(isCompleted = false) }
                    )
                }
            ),
            nowMillis = start + TimeUnit.DAYS.toMillis(1)
        )

        assertThat(state.nextWorkout?.day?.title).isEqualTo("Session 1")
        assertThat(state.canStartNextWeek).isFalse()
    }

    // The day screen reads a week that is over as a record, so home cannot send
    // anyone to it as the next session.
    @Test
    fun aWeekWhoseDatesRanOutOffersNoMissedDayToStart() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(7)
        )

        assertThat(state.nextWorkout).isNull()
        assertThat(state.canStartNextWeek).isTrue()
    }

    @Test
    fun nothingIsClaimedBeforeThePlanHasBeenRead() = runTest {
        coEvery { userRepository.getCurrentUser() } returns null

        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.hasLoaded).isFalse()

        advanceUntilIdle()
        with(viewModel.uiState.value) {
            assertThat(hasLoaded).isTrue()
            assertThat(hasPlan).isFalse()
        }
    }

    @Test
    fun aFinishedWeekHasNoNextWorkoutToStart() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.COMPLETED, WorkoutStatus.COMPLETED),
            nowMillis = start + TimeUnit.DAYS.toMillis(2)
        )

        assertThat(state.nextWorkout).isNull()
        assertThat(state.canStartNextWeek).isTrue()
    }

    @Test
    fun aWeekWithWorkLeftStillOffersIt() {
        val start = mondayOf(1_755_000_000_000L)
        val state = WeeklyPlanViewModel.stateFor(
            plan = weekOfSessions(start, WorkoutStatus.COMPLETED, WorkoutStatus.NOT_STARTED),
            nowMillis = start + TimeUnit.DAYS.toMillis(1)
        )

        assertThat(state.nextWorkout?.day?.title).isEqualTo("Session 1")
    }

    @Test
    fun aDayFinishedEarlyCarriesItsFinishKind() = runTest {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(storedPlan)
        coEvery { adjustmentRepository.getOutcomes(listOf(1L)) } returns listOf(
            SessionOutcome(
                workoutDayId = 1,
                finishKind = FinishKind.PARTIAL,
                finishedAt = 5L,
                performedSetCount = 2,
                plannedSetCount = 6
            )
        )

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.days.single().finishKind).isEqualTo(FinishKind.PARTIAL)
    }

    private val todayPlan = storedPlan.copy(
        startDateMillis = WorkoutWeek.startOfDay(),
        workoutDays = listOf(storedPlan.workoutDays.first().copy(dayNumber = 1))
    )

    private val todayWeekday = WorkoutWeek.isoWeekdayOf(WorkoutWeek.startOfDay())

    private fun planLoaded(plan: WeeklyWorkoutPlan = todayPlan) {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(plan)
    }

    private fun storedLimit(weekday: Int, minutes: Int = 35) = TrainingPreference(
        id = 2,
        userId = 1,
        kind = PreferenceKind.TIME_LIMIT,
        minutes = minutes,
        weekday = weekday,
        sourceAdjustmentId = null,
        confirmedAt = 1L,
        updatedAt = 1L
    )

    @Test
    fun aDayWithAnAdjustmentStandingIsMarkedAdjusted() {
        val adjusted = SampleWorkoutData.weekOne.workoutDays.last().id
        val state = WeeklyPlanViewModel.stateFor(
            plan = SampleWorkoutData.weekOne,
            adjustedDayIds = setOf(adjusted)
        )

        assertThat(state.days.filter { it.isAdjusted }.map { it.day.id }).containsExactly(adjusted)
    }

    @Test
    fun theStandingAdjustmentsAreReadForEveryDayOfTheWeek() = runTest {
        planLoaded()
        coEvery { adjustmentRepository.getActiveAdjustments(listOf(1L)) } returns
            listOf(appliedAdjustment(1))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.days.single().isAdjusted).isTrue()
    }

    @Test
    fun aDraggedWeekKeepsItsAdjustedMarkers() = runTest {
        val plan = storedPlan.copy(workoutDays = sessions())
        val adjusted = plan.workoutDays[1].id
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(plan)
        coEvery { adjustmentRepository.getActiveAdjustments(plan.workoutDays.map { it.id }) } returns
            listOf(appliedAdjustment(adjusted))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.moveDay(from = 0, to = 1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.days.filter { it.isAdjusted }.map { it.day.id })
            .containsExactly(adjusted)
    }

    @Test
    fun anAdjustmentStillStandingOnTodayShowsTheReadyCard() = runTest {
        planLoaded()
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns
            appliedAdjustment(1).copy(reason = AdjustmentReason.EQUIPMENT_UNAVAILABLE)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayAdjustment)
            .isEqualTo(TodayAdjustmentKind.ALTERNATIVE)
        assertThat(viewModel.uiState.value.todayPreference).isNull()
    }

    // The session is over, so there is nothing left to be ready for.
    @Test
    fun aFinishedTodayShowsNeitherCard() = runTest {
        planLoaded()
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns appliedAdjustment(1)
        coEvery { adjustmentRepository.getOutcomes(any()) } returns listOf(
            SessionOutcome(
                workoutDayId = 1,
                finishKind = FinishKind.FULL,
                finishedAt = 5L,
                performedSetCount = 6,
                plannedSetCount = 6
            )
        )
        coEvery { adjustmentRepository.getPreference(any(), any(), any()) } returns
            storedLimit(todayWeekday)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayAdjustment).isNull()
        assertThat(viewModel.uiState.value.todayPreference).isNull()
    }

    @Test
    fun aWeekdayLimitShowsThePreferenceCardWhenNothingIsAdjusted() = runTest {
        planLoaded()
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns null
        coEvery { adjustmentRepository.getPreference(1, PreferenceKind.TIME_LIMIT, todayWeekday) } returns
            storedLimit(todayWeekday)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayPreference?.minutes).isEqualTo(35)
        assertThat(viewModel.uiState.value.todayAdjustment).isNull()
    }

    // The limit belongs to one weekday, so another day's session never reads it.
    @Test
    fun aLimitStoredForAnotherWeekdayShowsNoCard() = runTest {
        planLoaded()
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns null
        coEvery { adjustmentRepository.getPreference(any(), any(), any()) } returns null

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayPreference).isNull()
    }

    @Test
    fun anAdjustmentTakesPrecedenceOverTheWeekdayLimit() = runTest {
        planLoaded()
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns appliedAdjustment(1)
        coEvery { adjustmentRepository.getPreference(any(), any(), any()) } returns
            storedLimit(todayWeekday)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayAdjustment).isEqualTo(TodayAdjustmentKind.SHORTER)
        assertThat(viewModel.uiState.value.todayPreference).isNull()
    }

    @Test
    fun theWayIntoPreferencesAppearsOnlyOnceSomethingIsRemembered() = runTest {
        planLoaded()

        assertThat(viewModel().also { advanceUntilIdle() }.uiState.value.hasMemory).isFalse()

        coEvery { adjustmentRepository.getPreferences(1) } returns listOf(storedLimit(todayWeekday))

        assertThat(viewModel().also { advanceUntilIdle() }.uiState.value.hasMemory).isTrue()
    }

    // The card is about the session sitting in today's slot, not about the slot.
    @Test
    fun draggingAnotherSessionIntoTodayDropsTheAdjustedCard() = runTest {
        val today = todayPlan.workoutDays.first()
        val tomorrow = today.copy(id = 2, dayNumber = 2, title = "Tomorrow")
        planLoaded(todayPlan.copy(workoutDays = listOf(today, tomorrow)))
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns appliedAdjustment(1)
        coEvery { adjustmentRepository.getActiveAdjustment(2) } returns null
        coEvery { adjustmentRepository.getPreference(any(), any(), any()) } returns null

        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.todayAdjustment).isEqualTo(TodayAdjustmentKind.SHORTER)

        viewModel.moveDay(from = 0, to = 1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayAdjustment).isNull()
    }

    // A week being looked back on is a record; nothing about today belongs on it.
    @Test
    fun aBrowsedWeekCarriesNoCards() = runTest {
        val newer = todayPlan.copy(id = 11, weekNumber = 2)
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(todayPlan, newer)
        coEvery { adjustmentRepository.getActiveAdjustment(1) } returns appliedAdjustment(1)

        val viewModel = viewModel(weekNumber = 1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.todayAdjustment).isNull()
        assertThat(viewModel.uiState.value.hasMemory).isFalse()
    }

    // --- shaping the week by hand ---

    private val trainableWeek = SampleWorkoutData.weekOne.copy(
        id = 9,
        userId = 1,
        // Begins today, so every day of it is still to come.
        startDateMillis = WorkoutWeek.startOfDay(),
        workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
            it.copy(
                status = WorkoutStatus.NOT_STARTED,
                completedAt = null,
                exercises = it.exercises.map { exercise ->
                    exercise.copy(
                        isCompleted = false,
                        sets = exercise.sets.map { set ->
                            set.copy(isCompleted = false, actualReps = null, actualSeconds = null)
                        }
                    )
                }
            )
        }
    )

    private fun shapedHome(plan: WeeklyWorkoutPlan = trainableWeek): WeeklyPlanViewModel {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(plan)
        return viewModel()
    }

    @Test
    fun theDaysWithNoWorkoutThatAreStillToComeAreFree() = runTest {
        val viewModel = shapedHome()
        advanceUntilIdle()

        val taken = trainableWeek.workoutDays.map { it.dayNumber }
        assertThat(viewModel.uiState.value.freeDays.map { it.dayNumber })
            .containsExactlyElementsIn((1..7).filterNot { it in taken }).inOrder()
    }

    @Test
    fun anOlderWeekHasNoFreeDaysBecauseItIsARecord() = runTest {
        coEvery { userRepository.getCurrentUser() } returns UserProfile(id = 1)
        storePlans(trainableWeek, trainableWeek.copy(id = 10, weekNumber = 2))
        val viewModel = viewModel(weekNumber = 1)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isCurrentWeek).isFalse()
        assertThat(viewModel.uiState.value.freeDays).isEmpty()
    }

    @Test
    fun deletingAnUntrainedWorkoutRemovesItAndRereads() = runTest {
        val viewModel = shapedHome()
        advanceUntilIdle()
        val target = trainableWeek.workoutDays.last()

        viewModel.deleteDay(target.id)
        advanceUntilIdle()

        coVerify(exactly = 1) { userRepository.deleteWorkoutDays(listOf(target.id), 9, any()) }
    }

    // Logged work is never touched.
    @Test
    fun aWorkoutWithLoggedWorkCannotBeDeleted() = runTest {
        val logged = trainableWeek.copy(
            workoutDays = trainableWeek.workoutDays.map { day ->
                day.copy(
                    status = WorkoutStatus.IN_PROGRESS,
                    exercises = day.exercises.map { exercise ->
                        exercise.copy(sets = exercise.sets.map { it.copy(isCompleted = true) })
                    }
                )
            }
        )
        val viewModel = shapedHome(logged)
        advanceUntilIdle()

        viewModel.deleteDay(logged.workoutDays.first().id)
        viewModel.buildMyOwnWeek()
        advanceUntilIdle()

        coVerify(exactly = 0) { userRepository.deleteWorkoutDays(any(), any(), any()) }
    }

    @Test
    fun aCopyLandsOnTheChosenDayWithNothingOfHowTheFirstWent() = runTest {
        val saved = io.mockk.slot<WorkoutDay>()
        coEvery { userRepository.saveEditedDay(capture(saved), 9, any()) } returns 99
        val viewModel = shapedHome()
        advanceUntilIdle()
        val source = trainableWeek.workoutDays.first()
        val free = viewModel.uiState.value.freeDays.first().dayNumber

        viewModel.duplicateDay(source.id, free)
        advanceUntilIdle()

        with(saved.captured) {
            assertThat(id).isEqualTo(0)
            assertThat(dayNumber).isEqualTo(free)
            assertThat(title).isEqualTo(source.title)
            assertThat(status).isEqualTo(WorkoutStatus.NOT_STARTED)
            assertThat(exercises.map { it.exerciseKey }).isEqualTo(source.exercises.map { it.exerciseKey })
            assertThat(exercises.flatMap { it.sets }.map { it.id }.distinct()).containsExactly(0L)
        }
    }

    @Test
    fun aCopyCannotLandOnADayThatIsTaken() = runTest {
        val viewModel = shapedHome()
        advanceUntilIdle()
        val source = trainableWeek.workoutDays.first()

        viewModel.duplicateDay(source.id, trainableWeek.workoutDays.last().dayNumber)
        advanceUntilIdle()

        coVerify(exactly = 0) { userRepository.saveEditedDay(any(), any(), any()) }
    }

    @Test
    fun buildingYourOwnWeekClearsEveryWorkoutNothingWasLoggedIn() = runTest {
        val viewModel = shapedHome()
        advanceUntilIdle()

        viewModel.buildMyOwnWeek()
        advanceUntilIdle()

        coVerify(exactly = 1) {
            userRepository.deleteWorkoutDays(trainableWeek.workoutDays.map { it.id }, 9, any())
        }
    }
}
