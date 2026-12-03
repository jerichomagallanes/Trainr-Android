package com.jericx.trainr.presentation.editing

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExercises
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.AppliedAdjustment
import com.jericx.trainr.domain.unstuck.planned
import com.jericx.trainr.domain.unstuck.testCatalog
import com.jericx.trainr.domain.unstuck.testUser
import com.jericx.trainr.presentation.Screen
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutEditorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var workouts: UserRepository
    private lateinit var adjustments: AdjustmentRepository

    private val user = testUser().copy(id = 1)

    // The week began on day zero; "now" is its second day.
    private val now = DAY

    private val push = WorkoutDay(
        id = 20, dayNumber = 3, title = "Push", duration = 30, exerciseCount = 2,
        equipment = emptyList(),
        exercises = listOf(
            planned("barbell_bench_press", sets = 3, id = 1, weightKg = 60f),
            planned("push_up", sets = 3, id = 2, reps = 12)
        )
    )
    private val gone = push.copy(id = 21, dayNumber = 1, title = "Yesterday")
    private val finished = push.copy(id = 22, dayNumber = 5, status = WorkoutStatus.COMPLETED)

    private val plan = WeeklyWorkoutPlan(
        id = 9, userId = 1, weekNumber = 1, title = "Week", startDateMillis = 0L,
        workoutDays = listOf(gone, push, finished)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        workouts = mockk(relaxed = true)
        adjustments = mockk(relaxed = true)
        coEvery { workouts.getCurrentUser() } returns user
        coEvery { workouts.getLatestWeeklyWorkoutPlan(1) } returns plan
        every { workouts.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(plan))
        plan.workoutDays.forEach { coEvery { workouts.getWorkoutDay(it.id) } returns it }
        coEvery { adjustments.getActiveAdjustment(any()) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun editor(dayId: Long = push.id, dayNumber: Int = push.dayNumber) =
        WorkoutEditorViewModel(
            SavedStateHandle(
                mapOf(
                    Screen.EditWorkout.ARG_DAY_ID to dayId,
                    Screen.EditWorkout.ARG_DAY_NUMBER to dayNumber
                )
            ),
            workouts,
            adjustments,
            testCatalog,
            WallClock { now }
        )

    @Test
    fun itOpensOnTheWorkoutAsStoredWithNothingChanged() = runTest {
        val editor = editor()
        advanceUntilIdle()

        with(editor.uiState.value) {
            assertThat(hasLoaded).isTrue()
            assertThat(isUnavailable).isFalse()
            assertThat(draft.title).isEqualTo("Push")
            assertThat(draft.exercises.map { it.exercise.exerciseKey })
                .containsExactly("barbell_bench_press", "push_up").inOrder()
            assertThat(hasChanges).isFalse()
            assertThat(dateMillis).isEqualTo(2 * DAY)
            assertThat(minutes).isGreaterThan(0)
        }
    }

    // Today's adjustment hides part of the workout, so it is put back before
    // the editor reads the day it is about to show.
    @Test
    fun anActiveAdjustmentIsUndoneBeforeTheWorkoutIsRead() = runTest {
        val applied = mockk<AppliedAdjustment>(relaxed = true) { every { id } returns 77 }
        coEvery { adjustments.getActiveAdjustment(push.id) } returns applied

        editor()
        advanceUntilIdle()

        coVerifyOrder {
            adjustments.undo(77, now)
            workouts.getWorkoutDay(push.id)
        }
    }

    // A finished workout and one whose day has gone are records.
    @Test
    fun aWorkoutThatIsARecordCannotBeOpenedForEditing() = runTest {
        listOf(finished, gone).forEach { record ->
            val editor = editor(record.id, record.dayNumber)
            advanceUntilIdle()

            assertThat(editor.uiState.value.isUnavailable).isTrue()
        }
    }

    @Test
    fun aNewWorkoutNeedsAFreeDayThatIsStillToCome() = runTest {
        val free = editor(Screen.EditWorkout.NEW_DAY, dayNumber = 4)
        val taken = editor(Screen.EditWorkout.NEW_DAY, dayNumber = 3)
        val past = editor(Screen.EditWorkout.NEW_DAY, dayNumber = 1)
        advanceUntilIdle()

        assertThat(free.uiState.value.isUnavailable).isFalse()
        assertThat(free.uiState.value.draft.isNew).isTrue()
        assertThat(free.uiState.value.draft.dayNumber).isEqualTo(4)
        assertThat(taken.uiState.value.isUnavailable).isTrue()
        assertThat(past.uiState.value.isUnavailable).isTrue()
    }

    @Test
    fun anAddedMovementArrivesWithNumbersAndCountsAsAChange() = runTest {
        val editor = editor()
        advanceUntilIdle()

        editor.add(listOf("barbell_squat", "push_up"))
        advanceUntilIdle()

        val state = editor.uiState.value
        assertThat(state.draft.exercises.map { it.exercise.exerciseKey })
            .containsExactly("barbell_bench_press", "push_up", "barbell_squat").inOrder()
        assertThat(state.draft.exercises.last().exercise.sets).isNotEmpty()
        assertThat(state.draft.exercises.last().exercise.sets.first().targetWeightKg).isNotNull()
        assertThat(state.hasChanges).isTrue()
    }

    // Counted in reps on both sides, the replacement keeps the shape it took
    // over: bench had three sets, and so does what stands in for it.
    @Test
    fun aReplacementKeepsTheSetCountOfWhatItReplaced() = runTest {
        val editor = editor()
        advanceUntilIdle()
        val benchKey = editor.uiState.value.draft.exercises.first().key
        editor.addSet(benchKey)
        editor.addSet(benchKey)

        editor.replace(benchKey, "dumbbell_bench_press")
        advanceUntilIdle()

        val replaced = editor.uiState.value.draft.exercises.first().exercise
        assertThat(replaced.exerciseKey).isEqualTo("dumbbell_bench_press")
        assertThat(replaced.sets).hasSize(5)
    }

    @Test
    fun undoingEveryChangeIsNoChange() = runTest {
        val editor = editor()
        advanceUntilIdle()
        val key = editor.uiState.value.draft.exercises.first().key

        editor.move(0, 1)
        assertThat(editor.uiState.value.hasChanges).isTrue()
        editor.move(1, 0)
        assertThat(editor.uiState.value.hasChanges).isFalse()

        editor.addSet(key)
        editor.removeSet(key, 4)
        assertThat(editor.uiState.value.hasChanges).isFalse()
    }

    @Test
    fun savingWritesTheEditedDayOnceAndSaysItIsDone() = runTest {
        val written = slot<WorkoutDay>()
        coEvery { workouts.saveEditedDay(capture(written), plan.id, now) } returns push.id
        val editor = editor()
        advanceUntilIdle()

        editor.rename("  Chest day ")
        editor.remove(editor.uiState.value.draft.exercises.last().key)
        editor.save("Workout")
        editor.save("Workout")
        advanceUntilIdle()

        editor.savedEvents.first()
        coVerify(exactly = 1) { workouts.saveEditedDay(any(), plan.id, now) }
        with(written.captured) {
            assertThat(id).isEqualTo(push.id)
            assertThat(title).isEqualTo("Chest day")
            assertThat(exercises.map { it.exerciseKey }).containsExactly("barbell_bench_press")
            assertThat(exerciseCount).isEqualTo(1)
            assertThat(equipment).containsExactly("Barbell")
            assertThat(duration).isGreaterThan(0)
        }
    }

    @Test
    fun aWorkoutLeftUnnamedIsSavedUnderTheNameItIsOffered() = runTest {
        val written = slot<WorkoutDay>()
        coEvery { workouts.saveEditedDay(capture(written), any(), any()) } returns 1
        val editor = editor(Screen.EditWorkout.NEW_DAY, dayNumber = 4)
        advanceUntilIdle()
        editor.add(listOf("barbell_squat"))
        advanceUntilIdle()

        editor.save("Legs")
        advanceUntilIdle()

        assertThat(written.captured.title).isEqualTo("Legs")
        assertThat(written.captured.id).isEqualTo(0)
        assertThat(written.captured.dayNumber).isEqualTo(4)
        assertThat(editor.uiState.value.focus).isNotEmpty()
    }

    @Test
    fun anEmptyWorkoutIsNeverWritten() = runTest {
        val editor = editor(Screen.EditWorkout.NEW_DAY, dayNumber = 4)
        advanceUntilIdle()

        editor.save("Workout")
        advanceUntilIdle()

        coVerify(exactly = 0) { workouts.saveEditedDay(any(), any(), any()) }
    }

    private companion object {
        const val DAY = 86_400_000L
    }

    // MARK: one of the client's own, changed from its page

    private val sandbag = OwnExercises.entry(
        "own_sandbag", "Sandbag toss", Equipment.OTHER, MuscleGroup.GLUTES, ExerciseMeasure.REPS
    )

    // The shipped catalog with the client's own beside it, as the page that
    // changes one would leave it.
    private class OwnBeside(var entry: CatalogExercise) : ExerciseCatalog {
        override val all = testCatalog.all
        override val own get() = listOf(entry)
        override fun get(key: String) = testCatalog[key] ?: entry.takeIf { it.key == key }
    }

    private fun editorWith(catalog: ExerciseCatalog, day: WorkoutDay = push): WorkoutEditorViewModel {
        coEvery { workouts.getWorkoutDay(day.id) } returns day
        val week = plan.copy(workoutDays = listOf(gone, day, finished))
        coEvery { workouts.getLatestWeeklyWorkoutPlan(1) } returns week
        every { workouts.getWeeklyWorkoutPlans(1) } returns flowOf(listOf(week))
        return WorkoutEditorViewModel(
            SavedStateHandle(
                mapOf(Screen.EditWorkout.ARG_DAY_ID to day.id, Screen.EditWorkout.ARG_DAY_NUMBER to day.dayNumber)
            ),
            workouts,
            adjustments,
            catalog,
            WallClock { now }
        )
    }

    // The workout is about to be saved over what is stored, so it takes the
    // new name or it would write the old one back. A rename made on another
    // page is not a change to this workout to ask about on leaving.
    @Test
    fun aRenamedMovementTakesItsNewNameWithoutCountingAsAChange() = runTest {
        val stored = push.copy(
            exercises = push.exercises + WorkoutExercise(
                id = 3, exerciseKey = sandbag.key, name = sandbag.name, measure = ExerciseMeasure.REPS,
                sets = listOf(ExerciseSet(id = 30, setNumber = 1, targetReps = 10)), sortOrder = 3
            )
        )
        val catalog = OwnBeside(sandbag)
        val editor = editorWith(catalog, stored)
        advanceUntilIdle()

        catalog.entry = sandbag.copy(name = "Sandbag throw")
        editor.ownExerciseChanged(sandbag.key)
        advanceUntilIdle()

        val names = editor.uiState.value.draft.exercises.map { it.exercise.name }
        assertThat(names).contains("Sandbag throw")
        assertThat(names).doesNotContain("Sandbag toss")
        assertThat(editor.uiState.value.hasChanges).isFalse()
    }

    // Counted another way, one this edit has just added is made again the way
    // adding it would make it, as many sets as it had.
    @Test
    fun oneJustAddedAndCountedAnotherWayIsMadeAgainWithItsSets() = runTest {
        val catalog = OwnBeside(sandbag)
        val editor = editorWith(catalog)
        advanceUntilIdle()
        editor.add(listOf(sandbag.key))
        advanceUntilIdle()
        val added = editor.uiState.value.draft.exercises.single { it.exercise.exerciseKey == sandbag.key }
        editor.addSet(added.key)

        catalog.entry = sandbag.copy(measure = ExerciseMeasure.DURATION)
        editor.ownExerciseChanged(sandbag.key)
        advanceUntilIdle()

        val timed = editor.uiState.value.draft.exercises.single { it.exercise.exerciseKey == sandbag.key }.exercise
        assertThat(timed.measure).isEqualTo(ExerciseMeasure.DURATION)
        assertThat(timed.sets).hasSize(added.exercise.sets.size + 1)
        assertThat(timed.sets.all { it.targetReps == null }).isTrue()
    }
}
