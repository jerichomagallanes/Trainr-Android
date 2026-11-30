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
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.domain.editing.WorkoutFocus
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutEditorScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private val untouched: WorkoutDay = SampleWorkoutData.weekOne.workoutDays.last()

    private val replaced = mutableListOf<Int>()
    private val removed = mutableListOf<Int>()
    private val saved = mutableListOf<String>()
    private val rested = mutableListOf<Pair<Int, Int>>()
    private val paired = mutableListOf<Pair<Int, Int>>()
    private val unpaired = mutableListOf<Int>()
    private var addRequests = 0
    private var closed = 0

    private fun setScreen(state: WorkoutEditorUiState) {
        composeTestRule.setContent {
            TrainrTheme {
                WorkoutEditorScreen(
                    state = state,
                    onAddExercises = { addRequests++ },
                    onReplace = { replaced += it },
                    onRemove = { removed += it },
                    onRest = { key, seconds -> rested += key to seconds },
                    onPair = { key, with -> paired += key to with },
                    onUnpair = { unpaired += it },
                    onSave = { saved += it },
                    onClose = { closed++ }
                )
            }
        }
    }

    private fun stateOf(
        draft: WorkoutDraft,
        hasChanges: Boolean = false,
        focus: List<WorkoutFocus> = emptyList()
    ) = WorkoutEditorUiState(
        hasLoaded = true,
        draft = draft,
        dateMillis = SampleWorkoutData.dateOf(5),
        focus = focus,
        minutes = 30,
        hasChanges = hasChanges
    )

    private fun saveButton() = composeTestRule.onNode(
        hasText(string(R.string.save_workout).uppercase()) and hasClickAction()
    )

    @Test
    fun aWorkoutShowsEveryMovementInOrder() {
        setScreen(stateOf(WorkoutDraft.of(untouched)))

        untouched.exercises.forEach {
            composeTestRule.onNodeWithText(it.name).performScrollTo().assertIsDisplayed()
        }
        saveButton().assertIsEnabled()
    }

    @Test
    fun anEmptyWorkoutSaysWhatToDoAndCannotBeSaved() {
        setScreen(stateOf(WorkoutDraft(dayNumber = 5)))

        composeTestRule.onNodeWithText(string(R.string.editor_empty)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.editor_title_new)).assertIsDisplayed()
        saveButton().assertIsNotEnabled()

        composeTestRule.onNodeWithText(string(R.string.editor_add_exercise).uppercase()).performClick()
        assertThat(addRequests).isEqualTo(1)
    }

    @Test
    fun aMovementCanBeReplacedOrRemovedFromItsMenu() {
        val draft = WorkoutDraft.of(untouched)
        val first = draft.exercises.first()
        setScreen(stateOf(draft))

        composeTestRule
            .onNodeWithContentDescription(string(R.string.editor_exercise_options, first.exercise.name))
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.editor_replace)).performClick()
        assertThat(replaced).containsExactly(first.key)

        composeTestRule
            .onNodeWithContentDescription(string(R.string.editor_exercise_options, first.exercise.name))
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.editor_remove)).performClick()
        assertThat(removed).containsExactly(first.key)
    }

    // Logged work is never touched, so the two actions that would take the
    // movement away are not there to be tapped.
    @Test
    fun aMovementWithALoggedSetCannotBeReplacedOrRemoved() {
        val started = untouched.copy(
            exercises = untouched.exercises.mapIndexed { index, exercise ->
                if (index != 0) exercise else exercise.copy(
                    sets = exercise.sets.mapIndexed { set, it -> it.copy(isCompleted = set == 0) }
                )
            }
        )
        val draft = WorkoutDraft.of(started)
        setScreen(stateOf(draft))

        composeTestRule
            .onNodeWithContentDescription(
                string(R.string.editor_exercise_options, draft.exercises.first().exercise.name)
            )
            .performClick()

        composeTestRule.onNodeWithText(string(R.string.editor_reorder)).assertIsDisplayed()
        composeTestRule.onAllNodesWithText(string(R.string.editor_replace)).assertCountEquals(0)
        composeTestRule.onAllNodesWithText(string(R.string.editor_remove)).assertCountEquals(0)
    }

    @Test
    fun aSetWithNoAmountSaysWhySaveIsOff() {
        val blank = untouched.copy(
            exercises = untouched.exercises.take(1).map { exercise ->
                exercise.copy(
                    sets = exercise.sets.map { it.copy(targetReps = null, targetSeconds = null) }
                )
            }
        )
        setScreen(stateOf(WorkoutDraft.of(blank)))

        composeTestRule.onNodeWithText(string(R.string.editor_missing_amount)).assertIsDisplayed()
        saveButton().assertIsNotEnabled()
    }

    // Nothing is saved until Save, so leaving with changes says so first.
    @Test
    fun closingWithChangesAsksAndClosingWithoutDoesNot() {
        setScreen(stateOf(WorkoutDraft.of(untouched), hasChanges = true))

        composeTestRule.onNodeWithContentDescription(string(R.string.close)).performClick()
        composeTestRule.onNodeWithText(string(R.string.editor_discard_title)).assertIsDisplayed()
        assertThat(closed).isEqualTo(0)

        composeTestRule.onNodeWithText(string(R.string.editor_keep_editing)).performClick()
        assertThat(closed).isEqualTo(0)

        composeTestRule.onNodeWithContentDescription(string(R.string.close)).performClick()
        composeTestRule.onNodeWithText(string(R.string.editor_discard_confirm)).performClick()
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun closingAnUntouchedWorkoutJustCloses() {
        setScreen(stateOf(WorkoutDraft.of(untouched)))

        composeTestRule.onNodeWithContentDescription(string(R.string.close)).performClick()

        assertThat(closed).isEqualTo(1)
    }

    // An empty name is an answer: the workout is saved under what it trains.
    @Test
    fun aWorkoutNobodyNamedIsSavedUnderWhatItTrains() {
        setScreen(
            stateOf(
                WorkoutDraft.of(untouched).renamed(""),
                focus = listOf(WorkoutFocus.LEGS, WorkoutFocus.CORE)
            )
        )

        saveButton().performClick()

        assertThat(saved).containsExactly(
            string(
                R.string.join_and_format,
                string(R.string.focus_legs),
                string(R.string.focus_core)
            )
        )
    }

    // One row says what the rest is and changes it.
    @Test
    fun aMovementsRestIsShownAndChosenFromItsOwnRow() {
        val draft = WorkoutDraft.of(untouched).let { it.resting(it.exercises[0].key, 90) }
        setScreen(stateOf(draft))

        composeTestRule
            .onNodeWithContentDescription(
                string(
                    R.string.rest_change_description,
                    string(R.string.rest_minutes_seconds_format, 1, 30)
                )
            )
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.rest_off)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.rest_minutes_format, 2)).performClick()

        assertThat(rested).containsExactly(draft.exercises[0].key to 120)
    }

    @Test
    fun aSupersetIsMadeByChoosingWhatToDoItWith() {
        val draft = WorkoutDraft.of(untouched)
        val first = draft.exercises[0]
        val second = draft.exercises[1]
        setScreen(stateOf(draft))

        composeTestRule
            .onNodeWithContentDescription(string(R.string.editor_exercise_options, first.exercise.name))
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.editor_superset_add)).performClick()

        composeTestRule.onNodeWithText(string(R.string.superset_sheet_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.superset_sheet_hint, first.exercise.name))
            .assertIsDisplayed()
        composeTestRule.onAllNodesWithText(second.exercise.name)[1].performClick()

        assertThat(paired).containsExactly(first.key to second.key)
    }

    // Both movements say which superset they are in, and the menu of either
    // offers the way out of it instead of the way in.
    @Test
    fun aSupersetIsNamedOnBothMovementsAndCanBeLeft() {
        val draft = WorkoutDraft.of(untouched).let { it.pairing(it.exercises[0].key, it.exercises[1].key) }
        setScreen(stateOf(draft))

        composeTestRule
            .onAllNodesWithText(string(R.string.superset_label, "A").uppercase())
            .assertCountEquals(2)

        composeTestRule
            .onNodeWithContentDescription(
                string(R.string.editor_exercise_options, draft.exercises[1].exercise.name)
            )
            .performScrollTo()
            .performClick()
        composeTestRule.onAllNodesWithText(string(R.string.editor_superset_add)).assertCountEquals(0)
        composeTestRule.onNodeWithText(string(R.string.editor_superset_remove)).performClick()

        assertThat(unpaired).containsExactly(draft.exercises[1].key)
    }
}
