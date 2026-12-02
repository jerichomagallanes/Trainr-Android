package com.jericx.trainr.presentation.workout.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.Injury
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.toRoutineUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// One movement of the workout: its name, what to watch, its rest and its sets,
// with the rest of what there is to know about it a tap away.
@RunWith(AndroidJUnit4::class)
class ExerciseCardTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) = composeTestRule.activity.getString(id, *args)

    private val intervals = SampleWorkoutData
        .dayFor(SampleWorkoutData.DEFAULT_DAY_NUMBER)
        .toRoutineUi(catalog = SampleWorkoutData.catalog).exercises[1]
        .copy(restSeconds = 90)

    private fun setCard(
        exercise: ExerciseUi = intervals,
        onOpen: () -> Unit = {},
        onRestChange: (Int) -> Unit = {},
        onNeedAlternative: (() -> Unit)? = null,
        isReadOnly: Boolean = false
    ) {
        composeTestRule.setContent {
            TrainrTheme {
                ExerciseCard(
                    exercise = exercise,
                    onOpen = onOpen,
                    onRestChange = onRestChange,
                    onNeedAlternative = onNeedAlternative,
                    isReadOnly = isReadOnly
                )
            }
        }
    }

    private fun openMenu() {
        composeTestRule
            .onNodeWithContentDescription(string(R.string.exercise_more_description, intervals.name))
            .performClick()
    }

    private val ninetySeconds get() = string(R.string.rest_minutes_seconds_format, 1, 30)

    @Test
    fun showsTheNameAndTheRestBetweenItsSets() {
        setCard()

        composeTestRule.onNodeWithText("High-Intensity Intervals").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(
            string(R.string.rest_change_description, ninetySeconds)
        ).assertIsDisplayed()
    }

    // A movement is done when its sets are: there is no second tick for the
    // whole of it, and no countdown to start on it.
    @Test
    fun thereIsNoTickForTheWholeMovementAndNoTimerToStart() {
        setCard()

        composeTestRule.onNodeWithContentDescription(string(R.string.exercise_complete)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.start_timer)).assertDoesNotExist()
    }

    // What it trains, how it is done and its video are on its own page.
    @Test
    fun theMovementsDetailsAreOnItsPageNotTheCard() {
        setCard(intervals.copy(primaryMuscle = "Chest", description = "Hard, then easy."))

        composeTestRule.onNodeWithText(string(R.string.muscle_primary_label), substring = true)
            .assertDoesNotExist()
        composeTestRule.onNodeWithText("Hard, then easy.").assertDoesNotExist()
    }

    @Test
    fun tappingTheNameOpensTheMovementsPage() {
        var opened = 0
        setCard(onOpen = { opened++ })

        composeTestRule.onNodeWithText("High-Intensity Intervals").performClick()

        assertThat(opened).isEqualTo(1)
    }

    @Test
    fun theMenuOpensTheMovementsPageAndOffersAnAlternative() {
        var opened = 0
        var alternatives = 0
        setCard(onOpen = { opened++ }, onNeedAlternative = { alternatives++ })

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.show_how_to_perform)).performClick()
        openMenu()
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).performClick()

        assertThat(opened).isEqualTo(1)
        assertThat(alternatives).isEqualTo(1)
    }

    @Test
    fun noAlternativeIsOfferedWhereThereIsNone() {
        setCard(onNeedAlternative = null)

        openMenu()

        composeTestRule.onNodeWithText(string(R.string.show_how_to_perform)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).assertDoesNotExist()
    }

    @Test
    fun choosingARestReportsIt() {
        var chosen: Int? = null
        setCard(onRestChange = { chosen = it })

        composeTestRule.onNodeWithContentDescription(
            string(R.string.rest_change_description, ninetySeconds)
        ).performClick()
        composeTestRule.onNodeWithText(string(R.string.rest_minutes_format, 2)).performClick()

        assertThat(chosen).isEqualTo(120)
    }

    @Test
    fun aRestOfNoneReadsAsOff() {
        setCard(intervals.copy(restSeconds = 0))

        // Read out as the control it is: what the rest is, and that it changes.
        composeTestRule.onNodeWithContentDescription(
            string(R.string.rest_change_description, string(R.string.rest_off))
        ).assertIsDisplayed()
    }

    // On a record the rest is said and not offered for change.
    @Test
    fun aRecordsRestOnlySaysWhatItWas() {
        setCard(isReadOnly = true)

        composeTestRule.onNodeWithContentDescription(
            string(R.string.rest_chip_format, ninetySeconds)
        ).performClick()

        composeTestRule.onNodeWithText(string(R.string.rest_minutes_format, 2)).assertDoesNotExist()
    }

    @Test
    fun anExerciseWithNoSetsStillOffersAddSet() {
        setCard(intervals.copy(sets = emptyList()))

        composeTestRule.onNodeWithText(string(R.string.add_set)).assertIsDisplayed()
    }

    // Every injury the client declared gets heard, in sight, mid-set.
    @Test
    fun eachInjuryTheMovementAsksCareWithIsALineOnTheCard() {
        setCard(intervals.copy(cautions = listOf(Injury.KNEE, Injury.HIP, Injury.ANKLE)))

        composeTestRule.onNodeWithText(string(R.string.caution_knee)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.caution_hip)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.caution_ankle)).assertIsDisplayed()
    }

    @Test
    fun aMovementNoInjuryTouchesSaysNothingToWatch() {
        setCard(intervals.copy(cautions = emptyList()))

        composeTestRule.onNodeWithText(string(R.string.caution_knee)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.caution_title)).assertDoesNotExist()
    }
}
