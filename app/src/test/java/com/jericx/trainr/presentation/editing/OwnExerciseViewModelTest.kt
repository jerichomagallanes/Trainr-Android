package com.jericx.trainr.presentation.editing

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.catalog.OwnExerciseRepository
import com.jericx.trainr.domain.catalog.OwnExercises
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.unstuck.testCatalog
import com.jericx.trainr.presentation.Screen
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OwnExerciseViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val repository = mockk<OwnExerciseRepository>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { repository.create(any()) } answers {
            val form = firstArg<OwnExerciseForm>()
            OwnExercises.entry("own_1", form.cleanName, form.equipment!!, form.primary!!, form.measure!!)
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(name: String = "") = OwnExerciseViewModel(
        SavedStateHandle(mapOf(Screen.OwnExercise.ARG_NAME to name)),
        repository,
        testCatalog
    )

    // MARK: changing one of theirs

    private val sandbag = OwnExercises.entry(
        "own_sandbag", "Sandbag toss", Equipment.OTHER, MuscleGroup.GLUTES, ExerciseMeasure.REPS
    )
    private val towel = OwnExercises.entry(
        "own_towel", "Towel row", Equipment.NONE, MuscleGroup.LATS, ExerciseMeasure.REPS
    )

    // The shipped test catalog with two of the client's own beside it.
    private val withOwn = object : ExerciseCatalog {
        override val all = testCatalog.all
        override val own = listOf(sandbag, towel)
        override fun get(key: String) = testCatalog[key] ?: own.firstOrNull { it.key == key }
    }

    private fun editing(key: String = sandbag.key, inWorkouts: Boolean = false): OwnExerciseViewModel {
        coEvery { repository.isInWorkouts(key) } returns inWorkouts
        coEvery { repository.update(key, any()) } answers {
            val form = secondArg<OwnExerciseForm>()
            OwnExercises.entry(key, form.cleanName, form.equipment!!, form.primary!!, form.measure!!)
        }
        return OwnExerciseViewModel(
            SavedStateHandle(mapOf(Screen.OwnExercise.ARG_EDITING to key)),
            repository,
            withOwn
        )
    }

    @Test
    fun changingOneOfTheirsOpensOnItsFourAnswers() = runTest {
        val viewModel = editing()
        advanceUntilIdle()

        with(viewModel.uiState.value) {
            assertThat(isEditing).isTrue()
            assertThat(form).isEqualTo(
                OwnExerciseForm("Sandbag toss", Equipment.OTHER, MuscleGroup.GLUTES, ExerciseMeasure.REPS)
            )
            assertThat(nameIsTaken).isFalse()
            assertThat(canBeSaved).isTrue()
        }
    }

    // Its own name is not taken by itself; another of theirs has it.
    @Test
    fun onlyAnotherMovementsNameIsTaken() = runTest {
        val viewModel = editing()

        viewModel.name("SANDBAG TOSS")
        assertThat(viewModel.uiState.value.nameIsTaken).isFalse()

        viewModel.name("Towel row")
        assertThat(viewModel.uiState.value.nameIsTaken).isTrue()
        assertThat(viewModel.uiState.value.canBeSaved).isFalse()
    }

    @Test
    fun howASetIsCountedChangesWhileNoWorkoutHasIt() = runTest {
        val viewModel = editing(inWorkouts = false)
        advanceUntilIdle()

        viewModel.measure(ExerciseMeasure.DURATION)

        assertThat(viewModel.uiState.value.measureIsLocked).isFalse()
        assertThat(viewModel.uiState.value.form.measure).isEqualTo(ExerciseMeasure.DURATION)
    }

    @Test
    fun howASetIsCountedStaysOnceAWorkoutHasIt() = runTest {
        val viewModel = editing(inWorkouts = true)
        advanceUntilIdle()

        viewModel.measure(ExerciseMeasure.DURATION)

        assertThat(viewModel.uiState.value.measureIsLocked).isTrue()
        assertThat(viewModel.uiState.value.isInWorkouts).isTrue()
        assertThat(viewModel.uiState.value.form.measure).isEqualTo(ExerciseMeasure.REPS)
    }

    // Until it is known whether a workout has it, the answer is held, so a
    // tap cannot change what turns out not to be changeable.
    @Test
    fun howASetIsCountedIsHeldUntilItIsKnownWhetherAWorkoutHasIt() = runTest {
        val viewModel = editing(inWorkouts = false)

        viewModel.measure(ExerciseMeasure.DURATION)

        assertThat(viewModel.uiState.value.isInWorkouts).isNull()
        assertThat(viewModel.uiState.value.form.measure).isEqualTo(ExerciseMeasure.REPS)
    }

    @Test
    fun savingAChangeWritesItOverTheSameMovementAndSaysSo() = runTest {
        val viewModel = editing()
        advanceUntilIdle()
        val keys = mutableListOf<String>()
        val made = mutableListOf<String>()
        val collecting = launch { viewModel.editedEvents.collect { keys += it } }
        val creating = launch { viewModel.createdEvents.collect { made += it } }

        viewModel.name("Sandbag throw")
        viewModel.equipment(Equipment.KETTLEBELL)
        viewModel.save()
        advanceUntilIdle()

        coVerify { repository.update("own_sandbag", match { it.cleanName == "Sandbag throw" && it.equipment == Equipment.KETTLEBELL }) }
        coVerify(exactly = 0) { repository.create(any()) }
        assertThat(keys).containsExactly("own_sandbag")
        assertThat(made).isEmpty()
        collecting.cancel()
        creating.cancel()
    }

    @Test
    fun aChangeThatCouldNotBeWrittenLeavesTheFormToTryAgain() = runTest {
        val viewModel = editing()
        advanceUntilIdle()
        coEvery { repository.update(any(), any()) } returns null
        val keys = mutableListOf<String>()
        val collecting = launch { viewModel.editedEvents.collect { keys += it } }

        viewModel.save()
        advanceUntilIdle()

        assertThat(keys).isEmpty()
        assertThat(viewModel.uiState.value.isSaving).isFalse()
        assertThat(viewModel.uiState.value.canBeSaved).isTrue()
        collecting.cancel()
    }

    // What was typed in the search is nearly always the name they wanted.
    @Test
    fun theFormOpensOnTheNameThatWasBeingSearchedFor() {
        assertThat(viewModel("landmine press").uiState.value.form.name).isEqualTo("landmine press")
    }

    @Test
    fun itCanBeSavedOnceAllFourQuestionsAreAnswered() {
        val viewModel = viewModel("Landmine press")
        assertThat(viewModel.uiState.value.canBeSaved).isFalse()

        viewModel.equipment(Equipment.BARBELL)
        viewModel.muscle(MuscleGroup.SHOULDERS)
        assertThat(viewModel.uiState.value.canBeSaved).isFalse()
        viewModel.measure(ExerciseMeasure.WEIGHT_AND_REPS)

        assertThat(viewModel.uiState.value.canBeSaved).isTrue()
    }

    @Test
    fun aNameAnotherMovementAlreadyHasIsSaidAndCannotBeSaved() {
        val viewModel = viewModel()
        viewModel.equipment(Equipment.BARBELL)
        viewModel.muscle(MuscleGroup.QUADRICEPS)
        viewModel.measure(ExerciseMeasure.WEIGHT_AND_REPS)

        viewModel.name(testCatalog["barbell_squat"]!!.name.uppercase())

        assertThat(viewModel.uiState.value.nameIsTaken).isTrue()
        assertThat(viewModel.uiState.value.canBeSaved).isFalse()
        viewModel.save()
        coVerify(exactly = 0) { repository.create(any()) }
    }

    @Test
    fun savingHandsBackTheMovementThatWasMade() = runTest {
        val viewModel = viewModel("Landmine press")
        viewModel.equipment(Equipment.BARBELL)
        viewModel.muscle(MuscleGroup.SHOULDERS)
        viewModel.measure(ExerciseMeasure.WEIGHT_AND_REPS)

        viewModel.save()
        advanceUntilIdle()

        assertThat(viewModel.createdEvents.first()).isEqualTo("own_1")
    }

    @Test
    fun aNameStopsAtItsLimit() {
        val viewModel = viewModel()

        viewModel.name("x".repeat(200))

        assertThat(viewModel.uiState.value.form.name).hasLength(OwnExerciseForm.MAX_NAME_CHARS)
    }
}
