package com.jericx.trainr.presentation.workout

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutDateFormatter
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanEditingTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    // Day three of the sample week: day one is finished and past, day three is
    // today and under way, day five is still to come and untouched.
    private val state = WeeklyPlanViewModel.stateFor(
        plan = SampleWorkoutData.weekOne,
        nowMillis = SampleWorkoutData.dateOf(3)
    )
    private val finished = state.days[0].day
    private val untouched = state.days[2].day

    private val opened = mutableListOf<WorkoutDay>()
    private val edited = mutableListOf<WorkoutDay>()
    private val added = mutableListOf<Int>()
    private val copied = mutableListOf<Pair<Long, Int>>()
    private val deleted = mutableListOf<Long>()
    private var cleared = 0
    private var ownWeeks = 0

    private fun setScreen(
        shown: WeeklyPlanUiState = state,
        onBackClick: (() -> Unit)? = null
    ) {
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = shown,
                    onDayClick = { opened += it },
                    onEditDay = { edited += it },
                    onAddWorkout = { added += it },
                    onDuplicateDay = { id, to -> copied += id to to },
                    onDeleteDay = { deleted += it },
                    onBuildMyOwnWeek = { cleared++ },
                    onStartOwnWeekClick = { ownWeeks++ },
                    onBackClick = onBackClick
                )
            }
        }
    }

    private fun openMenuOf(day: WorkoutDay) {
        composeTestRule
            .onNodeWithContentDescription(string(R.string.plan_day_options, day.title))
            .performScrollTo()
            .performClick()
    }

    // The card behind the button opens the workout. The button must not.
    @Test
    fun aDaysMenuOpensTheMenuAndNotTheWorkout() {
        setScreen()

        openMenuOf(untouched)

        composeTestRule.onNodeWithText(string(R.string.plan_edit_workout)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.plan_duplicate_workout)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.plan_delete_workout)).assertIsDisplayed()
        assertThat(opened).isEmpty()
    }

    @Test
    fun editOpensTheEditorForThatDay() {
        setScreen()

        openMenuOf(untouched)
        composeTestRule.onNodeWithText(string(R.string.plan_edit_workout)).performClick()

        assertThat(edited).containsExactly(untouched)
    }

    // A finished workout is a record: it can be copied and nothing else.
    @Test
    fun aFinishedWorkoutOffersACopyAndNothingThatWouldChangeIt() {
        setScreen()

        openMenuOf(finished)

        composeTestRule.onNodeWithText(string(R.string.plan_duplicate_workout)).assertIsDisplayed()
        composeTestRule.onAllNodesWithText(string(R.string.plan_edit_workout)).assertCountEquals(0)
        composeTestRule.onAllNodesWithText(string(R.string.plan_delete_workout)).assertCountEquals(0)
    }

    @Test
    fun deletingAsksFirstAndOnlyThenDeletes() {
        setScreen()

        openMenuOf(untouched)
        composeTestRule.onNodeWithText(string(R.string.plan_delete_workout)).performClick()

        composeTestRule.onNodeWithText(string(R.string.plan_delete_title)).assertIsDisplayed()
        assertThat(deleted).isEmpty()

        composeTestRule.onNodeWithText(string(R.string.plan_delete_confirm)).performClick()
        assertThat(deleted).containsExactly(untouched.id)
    }

    // Days two and three are gone or taken, so the question offers four, six
    // and seven and cannot be answered with a day that is not free.
    @Test
    fun addingAWorkoutOffersOnlyTheDaysThatCanTakeOne() {
        setScreen()
        assertThat(state.freeDays.map { it.dayNumber }).containsExactly(4, 6, 7).inOrder()

        composeTestRule.onNodeWithText(string(R.string.plan_add_workout).uppercase())
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.plan_pick_day_add_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(weekdayOf(4)).performClick()

        assertThat(added).containsExactly(4)
    }

    @Test
    fun aCopyGoesToTheDayThatWasChosen() {
        setScreen()

        openMenuOf(finished)
        composeTestRule.onNodeWithText(string(R.string.plan_duplicate_workout)).performClick()
        composeTestRule.onNodeWithText(weekdayOf(6)).performClick()

        assertThat(copied).containsExactly(finished.id to 6)
    }

    // The editor shows the whole workout, so today's adjustment goes first,
    // and the client is told before it does.
    @Test
    fun editingAWorkoutAdjustedForTodayAsksBeforeUndoingIt() {
        setScreen(
            state.copy(
                days = state.days.map { if (it.day.id == untouched.id) it.copy(isAdjusted = true) else it }
            )
        )

        openMenuOf(untouched)
        composeTestRule.onNodeWithText(string(R.string.plan_edit_workout)).performClick()

        composeTestRule.onNodeWithText(string(R.string.plan_edit_adjusted_title)).assertIsDisplayed()
        assertThat(edited).isEmpty()

        composeTestRule.onNodeWithText(string(R.string.plan_edit_adjusted_confirm)).performClick()
        assertThat(edited).containsExactly(untouched)
    }

    @Test
    fun buildingYourOwnWeekSaysWhatItClearsAndWaitsForAYes() {
        setScreen()

        composeTestRule.onNodeWithContentDescription(string(R.string.plan_options)).performClick()
        composeTestRule.onNodeWithText(string(R.string.plan_build_own)).performClick()

        composeTestRule.onNodeWithText(string(R.string.plan_build_own_title)).assertIsDisplayed()
        assertThat(cleared).isEqualTo(0)

        composeTestRule.onNodeWithText(string(R.string.plan_build_own_confirm)).performClick()
        assertThat(cleared).isEqualTo(1)
    }

    // A week opened from Weekly Progress is a record, whichever week it is.
    @Test
    fun aWeekOpenedFromTheListCannotBeShaped() {
        setScreen(onBackClick = {})

        composeTestRule
            .onAllNodesWithText(string(R.string.plan_add_workout).uppercase())
            .assertCountEquals(0)
        state.days.forEach {
            composeTestRule
                .onAllNodes(
                    androidx.compose.ui.test.hasContentDescription(
                        string(R.string.plan_day_options, it.day.title)
                    )
                )
                .assertCountEquals(0)
        }
    }

    @Test
    fun anEmptyWeekSaysSoAndOffersTheWayToFillIt() {
        setScreen(
            WeeklyPlanViewModel.stateFor(
                plan = SampleWorkoutData.weekOne.copy(workoutDays = emptyList()),
                nowMillis = SampleWorkoutData.dateOf(3)
            )
        )

        composeTestRule.onNodeWithText(string(R.string.plan_empty_week_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.plan_add_workout).uppercase())
            .assertIsDisplayed()
    }

    private fun weekdayOf(dayNumber: Int): String =
        WorkoutDateFormatter.formatWeekday(SampleWorkoutData.dateOf(dayNumber), Locale.getDefault())

    // The same words once the week is over, when they mean the next one. An
    // empty week clears nothing, so there is nothing to confirm.
    @Test
    fun onceTheWeekIsOverBuildingYourOwnStartsTheNextOneEmpty() {
        setScreen(state.copy(canAddWeek = true))

        composeTestRule.onNodeWithContentDescription(string(R.string.plan_options)).performClick()
        composeTestRule.onNodeWithText(string(R.string.plan_build_own)).performClick()

        composeTestRule.onAllNodesWithText(string(R.string.plan_build_own_title)).assertCountEquals(0)
        assertThat(ownWeeks).isEqualTo(1)
        assertThat(cleared).isEqualTo(0)
    }

    // With no plan at all there are two ways on, and one of them asks nothing.
    @Test
    fun withNoPlanAnEmptyWeekIsOfferedBesideAWrittenOne() {
        setScreen(state.copy(hasPlan = false))

        composeTestRule.onNodeWithText(string(R.string.create_my_plan).uppercase()).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.plan_build_own)).performClick()

        assertThat(ownWeeks).isEqualTo(1)
    }
}
