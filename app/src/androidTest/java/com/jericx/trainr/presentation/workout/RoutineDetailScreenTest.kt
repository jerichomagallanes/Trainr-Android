package com.jericx.trainr.presentation.workout

import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleRegion
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.SessionOutcome
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.workout.model.AdjustedBannerUi
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// The workout as it is logged: the day's name and Finish in the bar, the
// session's stats under it, each movement's rest and sets, and Discard last.
@RunWith(AndroidJUnit4::class)
class RoutineDetailScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // Cardio & Core: the warm-up is already done, the rest is still to do.
    private val state = RoutineDetailViewModel.sampleState()
    private val intervals = state.routine.exercises[1]

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private fun plural(id: Int, count: Int, vararg args: Any) =
        composeTestRule.activity.resources.getQuantityString(id, count, *args)

    private fun stat(label: Int, value: String) = string(label) + " " + value

    private fun show(screenState: RoutineDetailUiState = state) {
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = screenState) }
        }
    }

    private fun openMenuOf(name: String) {
        composeTestRule.onNodeWithContentDescription(string(R.string.exercise_more_description, name))
            .performScrollTo()
            .performClick()
    }

    // The pad used to sit over the bottom of the session until the person left it.
    @Test
    fun tappingOutsideAFieldClosesTheNumberPad() {
        show()

        val field = composeTestRule.onAllNodes(hasSetTextAction()).onFirst()
        field.performClick()
        field.assertIsFocused()

        composeTestRule.onAllNodesWithContentDescription(string(R.string.set_column)).onFirst()
            .performClick()

        field.assertIsNotFocused()
    }

    @Test
    fun theBarNamesTheDayAndNothingElseStandsBeforeTheWork() {
        show()

        composeTestRule.onNodeWithText("CARDIO & CORE").assertIsDisplayed()
        composeTestRule.onNodeWithText("28 mins").assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.equipment_label), substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun listsEveryExerciseInTheRoutine() {
        show()

        state.routine.exercises.forEach { exercise ->
            composeTestRule.onNodeWithText(exercise.name).assertExists()
        }
    }

    // The bottom of the screen counts the rest and nothing else: a timed
    // movement is ticked like any other, with no countdown of its own.
    @Test
    fun noMovementOffersATimerOfItsOwn() {
        assertThat(state.routine.exercises.any { !it.isCompleted && it.measure == ExerciseMeasure.DURATION })
            .isTrue()
        show()

        composeTestRule.onNodeWithText("Start timer").assertDoesNotExist()
    }

    @Test
    fun aSessionUnderWayShowsHowLongItHasTakenInTheStats() {
        val started = System.currentTimeMillis() - 754_000
        show(state.copy(session = SessionClockUi(startedAtMillis = started)))

        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_duration, "12:3"), substring = true)
            .assertIsDisplayed()
    }

    // The first tick starts the clock; before it, the clock reads zero.
    @Test
    fun aDayNobodyHasStartedReadsZero() {
        show()

        composeTestRule.onNodeWithContentDescription(stat(R.string.stat_duration, "0:00"))
            .assertIsDisplayed()
    }

    @Test
    fun aMovementsNameOpensItsPage() {
        var opened: String? = null
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onOpenExercise = { opened = it }) }
        }

        composeTestRule.onNodeWithText(intervals.name).performScrollTo().performClick()

        assertThat(opened).isEqualTo(intervals.exerciseKey)
    }

    @Test
    fun howToPerformInTheMenuOpensTheSamePage() {
        var opened: String? = null
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onOpenExercise = { opened = it }) }
        }

        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.show_how_to_perform)).performClick()

        assertThat(opened).isEqualTo(intervals.exerciseKey)
    }

    @Test
    fun aRestChosenOnAMovementIsReportedWithItsPlace() {
        var chosen: Pair<Int, Int>? = null
        val resting = state.copy(routine = state.routine.withRest(intervals.position, 60))
        composeTestRule.setContent {
            TrainrTheme {
                RoutineDetailScreen(state = resting, onRestChange = { position, seconds -> chosen = position to seconds })
            }
        }

        composeTestRule.onNodeWithContentDescription(
            string(R.string.rest_change_description, string(R.string.rest_minutes_format, 1))
        ).performScrollTo().performClick()
        composeTestRule.onNodeWithText(string(R.string.rest_seconds_format, 45)).performClick()

        assertThat(chosen).isEqualTo(intervals.position to 45)
    }

    // A guess about a weight is said once for the day, not under every movement.
    @Test
    fun theWeightGuessIsSaidOnceForTheDay() {
        val guessed = state.routine.exercises.take(2).map { exercise ->
            exercise.copy(
                measure = ExerciseMeasure.WEIGHT_AND_REPS,
                sets = listOf(ExerciseSet(setNumber = 1, targetReps = 10, targetWeightKg = 20f)),
                previousSets = emptyList(),
                isCompleted = false
            )
        }
        show(state.copy(routine = state.routine.copy(exercises = guessed)))

        assertThat(
            composeTestRule.onAllNodesWithText(string(R.string.estimated_weight_note)).fetchSemanticsNodes()
        ).hasSize(1)
    }

    // The stored routine arrives after the sample one is already on screen;
    // swapping in an already-finished day must not read as finishing it.
    @Test
    fun aFinishedRoutineArrivingFromStorageReportsNothing() {
        var reported: Int? = null

        composeTestRule.setContent {
            var current by remember { mutableStateOf(state.copy(isLoaded = false)) }
            TrainrTheme {
                RoutineDetailScreen(state = current, onDayCompleted = { day, _ -> reported = day })
                LaunchedEffect(Unit) {
                    current = state.copy(routine = state.routine.completeAll())
                }
            }
        }

        composeTestRule.waitForIdle()
        assertThat(reported).isNull()
    }

    // Reopening a day already finished shows the routine, not the celebration again.
    @Test
    fun openingAnAlreadyFinishedRoutineReportsNothing() {
        var reported: Int? = null
        val finished = state.copy(routine = state.routine.completeAll())

        composeTestRule.setContent {
            TrainrTheme {
                RoutineDetailScreen(state = finished, onDayCompleted = { day, _ -> reported = day })
            }
        }

        composeTestRule.waitForIdle()
        assertThat(reported).isNull()
        composeTestRule.onNodeWithText("CARDIO & CORE").assertIsDisplayed()
    }

    @Test
    fun tickingTheLastSetReportsTheDay() {
        var reported: Int? = null

        composeTestRule.setContent {
            var current by remember { mutableStateOf(state) }
            TrainrTheme {
                RoutineDetailScreen(
                    state = current,
                    onSetChanged = { _, _ -> current = current.copy(routine = current.routine.completeAll()) },
                    onDayCompleted = { day, _ -> reported = day }
                )
            }
        }

        composeTestRule.onAllNodesWithContentDescription(string(R.string.set_complete)).onFirst()
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertThat(reported).isEqualTo(state.dayNumber)
    }

    @Test
    fun aFinishedWorkoutOffersNothingToFinish() {
        show(state.copy(routine = state.routine.completeAll()))

        composeTestRule.onNodeWithText(string(R.string.finish)).assertDoesNotExist()
    }

    @Test
    fun finishIsAskedFromTheBar() {
        var asked = 0
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onAskToFinish = { asked++ }) }
        }

        composeTestRule.onNodeWithText(string(R.string.finish)).performClick()

        assertThat(asked).isEqualTo(1)
    }

    // The question counts the sets still unticked and offers the two ways to
    // end: everything as prescribed, or only what was ticked.
    @Test
    fun finishingWithSetsLeftAsksWhatToDoWithThem() {
        var logged = 0
        var savedTicked = 0
        var keptTraining = 0
        val unticked = state.routine.untickedSetCount
        composeTestRule.setContent {
            var current by remember { mutableStateOf(state) }
            TrainrTheme {
                RoutineDetailScreen(
                    state = current,
                    onAskToFinish = { current = current.copy(isConfirmingFinish = true) },
                    onKeepTraining = {
                        keptTraining++
                        current = current.copy(isConfirmingFinish = false)
                    },
                    onCompleteRoutine = {
                        logged++
                        current = current.copy(isConfirmingFinish = false)
                    },
                    onSaveTicked = {
                        savedTicked++
                        current = current.copy(isConfirmingFinish = false)
                    }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.finish)).performClick()
        composeTestRule.onNodeWithText(plural(R.plurals.finish_unticked_title, unticked, unticked))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.finish_unticked_message)).assertIsDisplayed()

        composeTestRule.onNodeWithText(string(R.string.keep_training)).performClick()
        composeTestRule.onNodeWithText(string(R.string.finish_unticked_message)).assertDoesNotExist()

        composeTestRule.onNodeWithText(string(R.string.finish)).performClick()
        composeTestRule.onNodeWithText(string(R.string.finish_log_as_prescribed)).performClick()
        composeTestRule.onNodeWithText(string(R.string.finish)).performClick()
        composeTestRule.onNodeWithText(string(R.string.finish_save_ticked)).performClick()

        assertThat(keptTraining).isEqualTo(1)
        assertThat(logged).isEqualTo(1)
        assertThat(savedTicked).isEqualTo(1)
    }

    // A day already saved as it stood can still be finished in full, and has
    // nothing more to save as it stands.
    @Test
    fun aWorkoutFinishedEarlyIsOnlyOfferedToLogTheRest() {
        show(finishedEarly.copy(isConfirmingFinish = true))

        composeTestRule.onNodeWithText(string(R.string.finish_log_as_prescribed)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.finish_save_ticked)).assertDoesNotExist()
    }

    // Stopping because something hurts may come with nothing ticked at all, and
    // still has to be able to save the day as it stands.
    @Test
    fun savingWhatWasTickedIsOfferedWithNothingTicked() {
        show(state.copy(routine = state.routine.clearProgress(), isConfirmingFinish = true))

        composeTestRule.onNodeWithText(string(R.string.finish_save_ticked)).assertIsDisplayed()
    }

    @Test
    fun aFailedSaveSaysSoAndOffersToTryAgain() {
        var retried = 0
        composeTestRule.setContent {
            TrainrTheme {
                RoutineDetailScreen(state = state.copy(saveFailed = true), onSaveTicked = { retried++ })
            }
        }

        composeTestRule.onNodeWithText(string(R.string.finish_early_failed)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.try_again)).performClick()

        assertThat(retried).isEqualTo(1)
    }

    @Test
    fun anUntouchedWorkoutHasNothingToDiscard() {
        show(state.copy(routine = state.routine.clearProgress()))

        composeTestRule.onNodeWithText(string(R.string.discard_workout)).assertDoesNotExist()
    }

    @Test
    fun discardingAsksFirstAndSaysWhatSurvives() {
        var cleared = 0
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onClearProgress = { cleared++ }) }
        }

        composeTestRule.onNodeWithText(string(R.string.discard_workout)).performScrollTo().performClick()

        composeTestRule.onNodeWithText(string(R.string.discard_workout_message)).assertIsDisplayed()
        assertThat(cleared).isEqualTo(0)

        composeTestRule.onNodeWithText(string(R.string.discard)).performClick()

        assertThat(cleared).isEqualTo(1)
    }

    @Test
    fun cancellingADiscardKeepsTheWorkout() {
        var cleared = 0
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onClearProgress = { cleared++ }) }
        }

        composeTestRule.onNodeWithText(string(R.string.discard_workout)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(string(R.string.cancel)).performClick()

        assertThat(cleared).isEqualTo(0)
        composeTestRule.onNodeWithText(string(R.string.discard_workout)).assertIsDisplayed()
    }

    private val finishedEarly = state.copy(
        outcome = SessionOutcome(
            workoutDayId = 2,
            finishKind = FinishKind.PARTIAL,
            finishedAt = 1L,
            performedSetCount = 1,
            plannedSetCount = 4
        )
    )

    @Test
    fun tickingTheLastSetOfAWorkoutFinishedEarlyReportsNothing() {
        var reported: Int? = null

        composeTestRule.setContent {
            var current by remember { mutableStateOf(finishedEarly) }
            TrainrTheme {
                RoutineDetailScreen(
                    state = current,
                    onSetChanged = { _, _ -> current = current.copy(routine = current.routine.completeAll()) },
                    onDayCompleted = { day, _ -> reported = day },
                    onWeekCompleted = { day, _ -> reported = day }
                )
            }
        }

        composeTestRule.onAllNodesWithContentDescription(string(R.string.set_complete)).onFirst()
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertThat(reported).isNull()
    }

    @Test
    fun aWorkoutFinishedEarlyCanStillBeFinishedOrDiscarded() {
        show(finishedEarly)

        composeTestRule.onNodeWithText(
            plural(
                R.plurals.finished_early_summary_format,
                state.routine.plannedExerciseCount,
                state.routine.performedExerciseCount,
                state.routine.plannedExerciseCount
            )
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.finish)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.discard_workout)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aSessionStillRunningOffersToAdjustTodayAndAnAlternative() {
        show()

        composeTestRule.onNodeWithText(string(R.string.adjust_today)).performScrollTo().assertIsDisplayed()
        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).assertIsDisplayed()
    }

    @Test
    fun anAlternativeInTheMenuIsAskedForTheMovementItIsOn() {
        var asked: Long? = null
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onNeedAlternative = { asked = it }) }
        }

        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).performClick()

        assertThat(asked).isEqualTo(intervals.exerciseId)
    }

    @Test
    fun aSessionFinishedInFullIsNotOfferedAnAdjustment() {
        show(
            state.copy(
                routine = state.routine.completeAll(),
                outcome = SessionOutcome(
                    workoutDayId = 1,
                    finishKind = FinishKind.FULL,
                    finishedAt = 1L,
                    performedSetCount = 4,
                    plannedSetCount = 4
                )
            )
        )

        composeTestRule.onNodeWithText(string(R.string.adjust_today)).assertDoesNotExist()
        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).assertDoesNotExist()
    }

    @Test
    fun aSessionFinishedEarlyIsStillOfferedAnAdjustment() {
        show(finishedEarly.copy(adjustedBanner = AdjustedBannerUi(messageRes = R.string.adjusted_reduced_banner)))

        composeTestRule.onNodeWithText(string(R.string.adjust_today)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.undo_adjustment)).performScrollTo().assertIsDisplayed()
        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).assertIsDisplayed()
    }

    @Test
    fun anAppliedAdjustmentIsAnnouncedAndCanBeUndone() {
        var undone = false
        composeTestRule.setContent {
            TrainrTheme {
                RoutineDetailScreen(
                    state = state.copy(
                        adjustedBanner = AdjustedBannerUi(
                            messageRes = R.string.adjusted_time_banner_format,
                            regions = listOf(MuscleRegion.ARMS)
                        )
                    ),
                    onUndoAdjustment = { undone = true }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.adjusted_for_today)).performScrollTo()
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(string(R.string.adjusted_time_banner_format, string(R.string.region_arms)))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.undo_adjustment)).performClick()

        assertThat(undone).isTrue()
    }

    @Test
    fun tappingAdjustTodayOpensTheChooser() {
        var opened = false
        composeTestRule.setContent {
            TrainrTheme { RoutineDetailScreen(state = state, onOpenAdjustSheet = { opened = true }) }
        }

        composeTestRule.onNodeWithText(string(R.string.adjust_today)).performScrollTo().performClick()

        assertThat(opened).isTrue()
    }

    // The week this day belongs to is over, so the screen is the record of it.
    private val record = state.copy(
        isReadOnly = true,
        adjustedBanner = AdjustedBannerUi(messageRes = R.string.adjusted_reduced_banner)
    )

    private fun assertNoneWithContentDescription(description: String) {
        assertThat(
            composeTestRule.onAllNodesWithContentDescription(description, substring = true)
                .fetchSemanticsNodes()
        ).isEmpty()
    }

    @Test
    fun aRecordOffersNothingThatWrites() {
        show(record)

        listOf(
            R.string.finish,
            R.string.discard_workout,
            R.string.adjust_today,
            R.string.add_set,
            R.string.undo_adjustment
        ).forEach {
            composeTestRule.onNodeWithText(string(it)).assertDoesNotExist()
        }
        composeTestRule.onNodeWithText("Start timer").assertDoesNotExist()
        listOf(
            string(R.string.set_complete),
            string(R.string.delete_set),
            // The rest is said, not offered for change.
            string(R.string.rest_change_description, "|").substringBefore("|"),
        ).forEach(::assertNoneWithContentDescription)

        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.need_an_alternative)).assertDoesNotExist()
    }

    @Test
    fun aRecordShowsTheNumbersAsTheyWereLoggedAndHowTheWorkIsDone() {
        show(record)

        composeTestRule.onNodeWithText("CARDIO & CORE").assertIsDisplayed()
        composeTestRule.onNodeWithText("5:00").assertExists()
        composeTestRule.onNodeWithText(string(R.string.adjusted_for_today)).performScrollTo()
            .assertIsDisplayed()
        openMenuOf(intervals.name)
        composeTestRule.onNodeWithText(string(R.string.show_how_to_perform)).assertIsDisplayed()
    }

    @Test
    fun aRecordStillSaysWhichWorkWasDone() {
        show(record)

        assertThat(
            composeTestRule.onAllNodesWithContentDescription(string(R.string.completed)).fetchSemanticsNodes()
        ).isNotEmpty()
        assertThat(
            composeTestRule.onAllNodesWithContentDescription(string(R.string.not_completed)).fetchSemanticsNodes()
        ).isNotEmpty()
    }
}
