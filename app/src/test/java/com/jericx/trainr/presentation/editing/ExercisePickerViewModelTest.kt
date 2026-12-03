package com.jericx.trainr.presentation.editing

import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.catalog.OwnExercises
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.unstuck.testCatalog
import com.jericx.trainr.domain.unstuck.testUser
import io.mockk.coEvery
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

@OptIn(ExperimentalCoroutinesApi::class)
class ExercisePickerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var workouts: UserRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        workouts = mockk(relaxed = true)
        coEvery { workouts.getCurrentUser() } returns
            testUser(kit = listOf(Equipment.DUMBBELL)).copy(id = 1)
        coEvery { workouts.getRecentExerciseKeys(1, any()) } returns
            listOf("barbell_squat", "push_up")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun picker() = ExercisePickerViewModel(workouts, testCatalog)

    // Drawn before the suggestions are known, the list would sit where it was
    // and they would arrive above the top of the screen.
    @Test
    fun nothingIsListedUntilWhatGoesAboveTheListIsKnown() = runTest {
        val picker = picker()
        picker.configure(inWorkout = emptySet(), replacing = "barbell_squat", room = 5)
        assertThat(picker.uiState.value.hasLoaded).isFalse()

        advanceUntilIdle()

        with(picker.uiState.value) {
            assertThat(hasLoaded).isTrue()
            assertThat(isReplacing).isTrue()
            assertThat(suggested).isNotEmpty()
            assertThat(results).hasSize(testCatalog.all.size)
        }
    }

    @Test
    fun replacingSuggestsWhatTheClientCanDoAndNeverTheMovementItself() = runTest {
        val picker = picker()
        picker.configure(inWorkout = setOf("barbell_squat", "goblet_squat"), replacing = "barbell_squat", room = 5)
        advanceUntilIdle()

        with(picker.uiState.value) {
            assertThat(suggested.map { it.key }).containsNoneOf("barbell_squat", "goblet_squat")
            suggested.forEach { assertThat(it.equipment).isAnyOf(Equipment.DUMBBELL, Equipment.NONE) }
            assertThat(recent.map { it.key }).containsExactly("push_up")
        }
    }

    @Test
    fun addingSuggestsNothingAndListsWhatWasTrainedLately() = runTest {
        val picker = picker()
        picker.configure(inWorkout = setOf("push_up"), replacing = null, room = 5)
        advanceUntilIdle()

        with(picker.uiState.value) {
            assertThat(isReplacing).isFalse()
            assertThat(suggested).isEmpty()
            assertThat(recent.map { it.key }).containsExactly("barbell_squat", "push_up").inOrder()
            assertThat(recent.last().isInWorkout).isTrue()
        }
    }

    @Test
    fun tickedMovementsKeepTheOrderTheyWereTickedIn() = runTest {
        val picker = picker()
        picker.configure(inWorkout = setOf("push_up"), replacing = null, room = 2)
        advanceUntilIdle()

        picker.toggle("plank")
        picker.toggle("barbell_squat")
        picker.toggle("push_up")
        picker.toggle("barbell_bench_press")

        with(picker.uiState.value) {
            // One already in the workout cannot be ticked, and neither can a
            // third when the workout has room for two.
            assertThat(selected).containsExactly("plank", "barbell_squat").inOrder()
            assertThat(results.first { it.key == "plank" }.isSelected).isTrue()
        }

        picker.toggle("plank")
        assertThat(picker.uiState.value.selected).containsExactly("barbell_squat")
    }

    @Test
    fun searchingAndFilteringNarrowTheListAndTheCountSaysSoFirst() = runTest {
        val picker = picker()
        picker.configure(inWorkout = emptySet(), replacing = null, room = 5)
        advanceUntilIdle()

        val dumbbellChest = picker.countFor(setOf(Equipment.DUMBBELL), setOf(MuscleGroup.CHEST))
        picker.filter(setOf(Equipment.DUMBBELL), setOf(MuscleGroup.CHEST))

        with(picker.uiState.value) {
            assertThat(isNarrowed).isTrue()
            assertThat(results).hasSize(dumbbellChest)
            results.forEach {
                assertThat(it.equipment).isEqualTo(Equipment.DUMBBELL)
                assertThat(it.primary).isEqualTo(MuscleGroup.CHEST)
            }
        }

        picker.search("fly")
        picker.uiState.value.results.forEach { assertThat(it.name.lowercase()).contains("fly") }
    }

    // The shipped catalog with one movement of the client's own beside it.
    private val landmine = OwnExercises.entry(
        key = "own_landmine",
        name = "Landmine press",
        equipment = Equipment.BARBELL,
        primary = MuscleGroup.SHOULDERS,
        measure = ExerciseMeasure.WEIGHT_AND_REPS
    )
    private val withTheirs = object : ExerciseCatalog {
        override val all = testCatalog.all
        override val own = listOf(landmine)
        override fun get(key: String) = testCatalog[key] ?: landmine.takeIf { it.key == key }
    }

    @Test
    fun whatTheClientMadeHasItsOwnPlaceAboveTheList() = runTest {
        val picker = ExercisePickerViewModel(workouts, withTheirs)
        picker.configure(inWorkout = emptySet(), replacing = null, room = 5)
        advanceUntilIdle()

        with(picker.uiState.value) {
            assertThat(yours.map { it.key }).containsExactly("own_landmine")
            assertThat(yours.single().isOwn).isTrue()
            assertThat(results).hasSize(testCatalog.all.size + 1)
        }
    }

    // They made it to use it, and what they had ticked is still ticked.
    @Test
    fun aMovementJustMadeArrivesTicked() = runTest {
        val picker = ExercisePickerViewModel(workouts, withTheirs)
        picker.configure(inWorkout = emptySet(), replacing = null, room = 5)
        advanceUntilIdle()
        picker.toggle("push_up")

        picker.created("own_landmine")

        assertThat(picker.uiState.value.selected).containsExactly("push_up", "own_landmine").inOrder()
        assertThat(picker.uiState.value.yours.single().isSelected).isTrue()
    }

    @Test
    fun aDeletedMovementIsNoLongerTicked() = runTest {
        var theirs = listOf(landmine)
        val catalog = object : ExerciseCatalog {
            override val all = testCatalog.all
            override val own get() = theirs
            override fun get(key: String) = testCatalog[key] ?: landmine.takeIf { it.key == key }
        }
        val picker = ExercisePickerViewModel(workouts, catalog)
        picker.configure(inWorkout = emptySet(), replacing = null, room = 5)
        advanceUntilIdle()
        picker.toggle("own_landmine")

        theirs = emptyList()
        picker.refresh()

        assertThat(picker.uiState.value.selected).isEmpty()
        assertThat(picker.uiState.value.yours).isEmpty()
    }
}
