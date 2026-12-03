package com.jericx.trainr.presentation.workout.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.RoutineUi
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// The stats at the top of the workout: how long, how much, how many.
@RunWith(AndroidJUnit4::class)
class WorkoutStatsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private fun stat(label: Int, value: String) = string(label) + " " + value

    // Two sets ticked: 25 kg × 10 typed, and an untouched 20 kg × 12 that was
    // done as prescribed. A third, unticked, adds nothing.
    private val routine = RoutineUi(
        title = "Full Body",
        exercises = listOf(
            ExerciseUi(
                position = 1,
                name = "Goblet Squats",
                description = "",
                minutes = 6,
                measure = ExerciseMeasure.WEIGHT_AND_REPS,
                sets = listOf(
                    ExerciseSet(
                        setNumber = 1, targetReps = 12, targetWeightKg = 20f,
                        actualReps = 10, actualWeightKg = 25f, isCompleted = true
                    ),
                    ExerciseSet(setNumber = 2, targetReps = 12, targetWeightKg = 20f, isCompleted = true),
                    ExerciseSet(setNumber = 3, targetReps = 12, targetWeightKg = 20f)
                )
            )
        )
    )

    @Test
    fun aSessionUnderWayShowsHowLongItHasBeenGoingAndCounts() {
        var now = 754_000L
        composeTestRule.setContent {
            TrainrTheme {
                WorkoutStats(
                    routine = routine,
                    session = SessionClockUi(startedAtMillis = 0),
                    units = UnitSystem.METRIC,
                    now = { now }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_duration, "12:34"))
            .assertIsDisplayed()

        now = 756_000L
        composeTestRule.mainClock.advanceTimeBy(1_100)

        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_duration, "12:36"))
            .assertIsDisplayed()
    }

    // A finished day keeps the time it took, whatever the time is now.
    @Test
    fun aFinishedSessionShowsTheTimeItTookAndStandsStill() {
        composeTestRule.setContent {
            TrainrTheme {
                WorkoutStats(
                    routine = routine,
                    session = SessionClockUi(startedAtMillis = 0, endedAtMillis = 2_467_000),
                    units = UnitSystem.METRIC,
                    now = { 9_999_000 }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_duration, "41:07"))
            .assertIsDisplayed()
    }

    // Before the first tick there is no session, and a session left for hours
    // is not one being trained any more: both read as nothing yet.
    @Test
    fun noSessionReadsAsZero() {
        composeTestRule.setContent {
            TrainrTheme {
                WorkoutStats(
                    routine = routine,
                    session = SessionClockUi(startedAtMillis = 0),
                    units = UnitSystem.METRIC,
                    now = { SessionClockUi.STALE_AFTER_MILLIS + 1 }
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_duration, "0:00"))
            .assertIsDisplayed()
    }

    @Test
    fun theVolumeAndSetsCountTheTickedSets() {
        composeTestRule.setContent {
            TrainrTheme { WorkoutStats(routine = routine, session = null, units = UnitSystem.METRIC) }
        }

        composeTestRule.onNodeWithContentDescription(
            stat(R.string.stat_volume, string(R.string.volume_kg_format, "490"))
        ).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_sets, "2"))
            .assertIsDisplayed()
    }

    // Stored in kilograms, read in the person's own unit.
    @Test
    fun theVolumeIsInPoundsForSomeoneWhoReadsPounds() {
        composeTestRule.setContent {
            TrainrTheme { WorkoutStats(routine = routine, session = null, units = UnitSystem.IMPERIAL) }
        }

        composeTestRule.onNodeWithContentDescription(
            stat(R.string.stat_volume, string(R.string.volume_lb_format, "1,080"))
        ).assertIsDisplayed()
    }
}
