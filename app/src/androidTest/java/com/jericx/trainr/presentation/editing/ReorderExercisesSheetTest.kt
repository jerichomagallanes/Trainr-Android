package com.jericx.trainr.presentation.editing

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReorderExercisesSheetTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private val exercises = WorkoutDraft.of(SampleWorkoutData.weekOne.workoutDays.last()).exercises
    private val moves = mutableListOf<Pair<Int, Int>>()
    private var dismissed = 0

    private fun setSheet() {
        composeTestRule.setContent {
            TrainrTheme {
                ReorderExercisesSheet(
                    exercises = exercises,
                    onMove = { from, to -> moves += from to to },
                    onDismiss = { dismissed++ }
                )
            }
        }
    }

    private fun hasMove(label: String) = SemanticsMatcher("has the action '$label'") { node ->
        node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == label }
    }

    // The handle sits at the trailing edge of the row, and is the whole of how
    // a row is moved.
    @Test
    fun draggingARowsHandlePastTheNextRowMovesItOnePlace() {
        setSheet()

        val row = composeTestRule.onNode(hasMove(string(R.string.editor_move_down, exercises[0].exercise.name)))
        row.performTouchInput {
            val handle = Offset(right - 30f, centerY)
            down(handle)
            moveBy(Offset(0f, height * 0.4f))
            moveBy(Offset(0f, height * 0.4f))
            moveBy(Offset(0f, height * 0.4f))
            up()
        }

        assertThat(moves).containsExactly(0 to 1)
    }

    @Test
    fun aDragThatDoesNotReachTheNextRowMovesNothing() {
        setSheet()

        composeTestRule.onNode(hasMove(string(R.string.editor_move_down, exercises[0].exercise.name)))
            .performTouchInput {
                down(Offset(right - 30f, centerY))
                moveBy(Offset(0f, height * 0.2f))
                up()
            }

        assertThat(moves).isEmpty()
    }

    // One way to move a row. Arrows beside the handle would be a second
    // answer to the same question.
    @Test
    fun thereAreNoArrowsToTap() {
        setSheet()

        exercises.forEach {
            composeTestRule
                .onAllNodesWithContentDescription(string(R.string.editor_move_up, it.exercise.name))
                .assertCountEquals(0)
            composeTestRule
                .onAllNodesWithContentDescription(string(R.string.editor_move_down, it.exercise.name))
                .assertCountEquals(0)
        }
    }

    // A screen reader has no finger to drag with, and is given the moves as
    // actions on the row: down only from the top, up only from the bottom.
    @Test
    fun aScreenReaderIsGivenTheMovesAsActions() {
        setSheet()
        val first = exercises.first().exercise.name
        val last = exercises.last().exercise.name

        composeTestRule.onAllNodes(hasMove(string(R.string.editor_move_down, first))).assertCountEquals(1)
        composeTestRule.onAllNodes(hasMove(string(R.string.editor_move_up, first))).assertCountEquals(0)
        composeTestRule.onAllNodes(hasMove(string(R.string.editor_move_up, last))).assertCountEquals(1)
        composeTestRule.onAllNodes(hasMove(string(R.string.editor_move_down, last))).assertCountEquals(0)
    }

    @Test
    fun doneClosesTheSheet() {
        setSheet()

        composeTestRule.onNodeWithText(string(R.string.done).uppercase()).performClick()

        assertThat(dismissed).isEqualTo(1)
    }
}
