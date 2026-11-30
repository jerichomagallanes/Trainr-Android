package com.jericx.trainr.presentation.editing

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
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
