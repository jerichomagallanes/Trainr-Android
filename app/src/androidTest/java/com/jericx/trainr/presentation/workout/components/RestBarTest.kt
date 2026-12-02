package com.jericx.trainr.presentation.workout.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.RoutineDetailScreen
import com.jericx.trainr.presentation.workout.RoutineDetailViewModel
import com.jericx.trainr.presentation.workout.model.RestTimerUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestBarTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private val rest = RestTimerUi(
        exerciseId = 1,
        setNumber = 1,
        totalSeconds = 90,
        remainingSeconds = 72,
        endsAtMillis = 0
    )

    @Test
    fun theRestSaysHowLongIsLeftAndOffersLessTimeMoreTimeOrNone() {
        var subtracted = 0
        var added = 0
        var skipped = 0
        composeTestRule.setContent {
            TrainrTheme {
                RestBar(
                    rest = rest,
                    onAddTime = { added++ },
                    onSkip = { skipped++ },
                    onSubtractTime = { subtracted++ }
                )
            }
        }

        // The face keeps its width: minutes always two digits.
        composeTestRule.onNodeWithText("01:12").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(string(R.string.rest_remaining, "1:12"))
            .assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(string(R.string.rest_subtract_time_description))
            .performClick()
        composeTestRule.onNodeWithContentDescription(string(R.string.rest_add_time_description))
            .performClick()
        composeTestRule.onNodeWithContentDescription(string(R.string.rest_skip_description))
            .performClick()

        assertThat(subtracted).isEqualTo(1)
        assertThat(added).isEqualTo(1)
        assertThat(skipped).isEqualTo(1)
    }

    // Pinned under the workout rather than inside a card, so it is in the same
    // place whichever movement is on screen, and absent when nobody is resting.
    @Test
    fun theWorkoutShowsTheRestOnlyWhileThereIsOne() {
        val state = RoutineDetailViewModel.sampleState()
        var resting by mutableStateOf(true)
        composeTestRule.setContent {
            TrainrTheme {
                RoutineDetailScreen(state = state.copy(rest = rest.takeIf { resting }))
            }
        }

        composeTestRule.onNodeWithText("01:12").assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.rest_skip)).assertIsDisplayed()

        resting = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(string(R.string.rest_skip)).assertDoesNotExist()
    }
}
