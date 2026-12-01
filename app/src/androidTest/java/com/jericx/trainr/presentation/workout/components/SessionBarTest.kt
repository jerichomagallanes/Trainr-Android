package com.jericx.trainr.presentation.workout.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionBarTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    // Which workout, how long it has been going, and the way back into it:
    // read as one thing, and the whole of it is the control.
    @Test
    fun theBarSaysWhichWorkoutIsUnderWayAndForHowLongAndLeadsBackToIt() {
        var resumed = 0
        composeTestRule.setContent {
            TrainrTheme {
                SessionBar(title = "Full Body Strength", seconds = 754, onResume = { resumed++ })
            }
        }

        composeTestRule
            .onNodeWithContentDescription(
                string(R.string.session_bar_description, "Full Body Strength", "12:34")
            )
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()

        assertThat(resumed).isEqualTo(1)
    }
}
