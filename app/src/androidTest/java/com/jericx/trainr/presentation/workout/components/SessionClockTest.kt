package com.jericx.trainr.presentation.workout.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionClockTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    @Test
    fun aSessionUnderWayShowsHowLongItHasBeenGoingAndCounts() {
        var now = 754_000L
        composeTestRule.setContent {
            TrainrTheme { SessionClock(SessionClockUi(startedAtMillis = 0), now = { now }) }
        }

        // Read as one thing, so the time is found by what the clock is called.
        composeTestRule.onNodeWithContentDescription(string(R.string.session_time_description, "12:34"))
            .assertIsDisplayed()

        now = 756_000L
        composeTestRule.mainClock.advanceTimeBy(1_100)

        composeTestRule.onNodeWithContentDescription(string(R.string.session_time_description, "12:36"))
            .assertIsDisplayed()
    }

    // A finished day keeps the time it took, whatever the time is now.
    @Test
    fun aFinishedSessionShowsTheTimeItTookAndStandsStill() {
        composeTestRule.setContent {
            TrainrTheme {
                SessionClock(
                    SessionClockUi(startedAtMillis = 0, endedAtMillis = 2_467_000),
                    now = { 9_999_000 }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(string(R.string.session_took_description, "41:07"))
            .assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(
            string(R.string.session_time_description, ""), substring = true
        ).assertDoesNotExist()
    }

    // A session left for hours is not one being trained any more.
    @Test
    fun aSessionLeftStandingForHoursShowsNoClock() {
        composeTestRule.setContent {
            TrainrTheme {
                SessionClock(
                    SessionClockUi(startedAtMillis = 0),
                    now = { SessionClockUi.STALE_AFTER_MILLIS + 1 }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(
            string(R.string.session_time_description, ""), substring = true
        ).assertDoesNotExist()
    }
}
