package com.jericx.trainr.presentation.editing

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExercisePickerScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private fun plural(id: Int, count: Int) =
        composeTestRule.activity.resources.getQuantityString(id, count, count)

    private val bench = PickerExercise("barbell_bench_press", "Bench Press (Barbell)", MuscleGroup.CHEST, Equipment.BARBELL)
    private val pushUp = PickerExercise("push_up", "Push Up", MuscleGroup.CHEST, Equipment.NONE)
    private val plank = PickerExercise("plank", "Plank", MuscleGroup.ABDOMINALS, Equipment.NONE)

    private val toggled = mutableListOf<String>()
    private val replacedWith = mutableListOf<String>()
    private val openedExercises = mutableListOf<String>()
    private val createdFrom = mutableListOf<String>()
    private var addRequests = 0

    private fun setScreen(state: ExercisePickerUiState) {
        composeTestRule.setContent {
            TrainrTheme {
                ExercisePickerScreen(
                    state = state,
                    onToggle = { toggled += it },
                    onReplaceWith = { replacedWith += it },
                    onOpenExercise = { openedExercises += it },
                    onCreateOwn = { createdFrom += it },
                    onAddSelected = { addRequests++ }
                )
            }
        }
    }

    private fun adding(vararg rows: PickerExercise, selected: List<String> = emptyList()) =
        ExercisePickerUiState(hasLoaded = true, results = rows.toList(), selected = selected)

    @Test
    fun tappingAMovementTicksItAndTheButtonCountsWhatIsTicked() {
        setScreen(adding(bench.copy(isSelected = true), pushUp, selected = listOf(bench.key)))

        composeTestRule.onNodeWithText(pushUp.name).performClick()
        assertThat(toggled).containsExactly(pushUp.key)

        composeTestRule
            .onNode(hasText(plural(R.plurals.picker_add_count, 1).uppercase()) and hasClickAction())
            .assertIsEnabled()
            .performClick()
        assertThat(addRequests).isEqualTo(1)
    }

    @Test
    fun withNothingTickedThereIsNothingToAdd() {
        setScreen(adding(bench, pushUp))

        composeTestRule
            .onNode(hasText(string(R.string.picker_add_none).uppercase()) and hasClickAction())
            .assertIsNotEnabled()
    }

    // A movement is in a workout once, so one already there stays in the list,
    // says why, and takes no tap.
    @Test
    fun aMovementAlreadyInTheWorkoutSaysSoAndCannotBeTicked() {
        setScreen(adding(bench.copy(isInWorkout = true), pushUp))

        composeTestRule.onNodeWithText(string(R.string.picker_in_workout)).assertIsDisplayed()
        composeTestRule.onNodeWithText(bench.name).performClick()

        assertThat(toggled).isEmpty()
    }

    // Replacing ends on the tap: there is nothing to tick and nothing to confirm.
    @Test
    fun replacingTakesTheMovementThatWasTapped() {
        setScreen(
            ExercisePickerUiState(
                hasLoaded = true,
                isReplacing = true,
                suggested = listOf(pushUp),
                results = listOf(bench, plank)
            )
        )

        composeTestRule.onNodeWithText(string(R.string.picker_title_replace)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.picker_suggested)).assertIsDisplayed()
        composeTestRule.onNodeWithText(pushUp.name).performClick()

        assertThat(replacedWith).containsExactly(pushUp.key)
        assertThat(toggled).isEmpty()
        composeTestRule
            .onAllNodesWithText(string(R.string.picker_add_none).uppercase())
            .assertCountEquals(0)
    }

    // Searching is asking a question, and the shortcuts are not an answer to it.
    @Test
    fun aSearchShowsItsResultsAndNothingAboveThem() {
        setScreen(
            ExercisePickerUiState(
                hasLoaded = true,
                query = "plank",
                recent = listOf(bench),
                results = listOf(plank)
            )
        )

        composeTestRule.onNodeWithText(plural(R.plurals.picker_results, 1)).assertIsDisplayed()
        composeTestRule.onAllNodesWithText(string(R.string.picker_recent)).assertCountEquals(0)
        composeTestRule.onAllNodesWithText(bench.name).assertCountEquals(0)
    }

    @Test
    fun aSearchThatFindsNothingSaysWhatToTry() {
        setScreen(ExercisePickerUiState(hasLoaded = true, query = "zzz"))

        composeTestRule.onNodeWithText(string(R.string.picker_nothing_found)).assertIsDisplayed()
    }

    @Test
    fun theInfoButtonOpensTheMovementWithoutTickingIt() {
        setScreen(adding(bench))

        composeTestRule
            .onNodeWithContentDescription(string(R.string.picker_about_exercise, bench.name))
            .performClick()

        assertThat(openedExercises).containsExactly(bench.key)
        assertThat(toggled).isEmpty()
    }

    // What was being searched for is nearly always the name they wanted, so it
    // goes with them to the form.
    @Test
    fun creatingYourOwnTakesWhatWasTypedWithIt() {
        setScreen(ExercisePickerUiState(hasLoaded = true, query = " landmine twist "))

        composeTestRule.onNodeWithText(string(R.string.picker_nothing_found)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.picker_create_own)).performClick()

        assertThat(createdFrom).containsExactly("landmine twist")
    }

    @Test
    fun whatTheClientMadeHasItsOwnHeadingAndSaysItIsTheirs() {
        val theirs = PickerExercise(
            "own_1", "Landmine twist", MuscleGroup.ABDOMINALS, Equipment.BARBELL, isOwn = true
        )
        setScreen(
            ExercisePickerUiState(hasLoaded = true, yours = listOf(theirs), results = listOf(bench))
        )

        composeTestRule.onNodeWithText(string(R.string.picker_yours)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Landmine twist").performClick()

        assertThat(toggled).containsExactly("own_1")
    }
}
