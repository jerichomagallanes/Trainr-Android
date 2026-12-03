package com.jericx.trainr.presentation.workout

import androidx.activity.ComponentActivity
import com.jericx.trainr.domain.model.WorkoutStatus
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.unstuck.PreferenceKind
import com.jericx.trainr.domain.unstuck.TrainingPreference
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.purchases.ProLinks
import com.jericx.trainr.presentation.unstuck.TodayAdjustmentKind
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WeeklyPlanScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    // "Today" decides which sessions read as missed, and so which can be moved.
    private val state = WeeklyPlanViewModel.stateFor(
        plan = SampleWorkoutData.weekOne,
        nowMillis = SampleWorkoutData.dateOf(3)
    )

    // The sample week with its unfinished day begun that long ago.
    private fun withASessionBegun(millisAgo: Long) = state.copy(
        days = state.days.map { planDay ->
            if (planDay.day.status != WorkoutStatus.IN_PROGRESS) {
                planDay
            } else {
                planDay.copy(
                    day = planDay.day.copy(
                        startedAt = System.currentTimeMillis() - millisAgo,
                        completedAt = null
                    )
                )
            }
        }
    )

    // With a session open, the next thing to do is go back into it, so the
    // way back stands where the start button would.
    @Test
    fun aSessionUnderWayPutsTheWayBackIntoItWhereTheStartButtonWas() {
        val live = withASessionBegun(millisAgo = 12 * 60_000L)
        val title = live.days.first { it.day.startedAt != null }.day.title
        var opened: WorkoutDay? = null
        composeTestRule.setContent {
            TrainrTheme { WeeklyPlanScreen(state = live, onDayClick = { opened = it }) }
        }

        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.start_next_workout)).assertDoesNotExist()
        // Twelve minutes and some seconds: the words up to the last figure.
        val spoken = string(R.string.session_bar_description, title, "12:0")
        composeTestRule
            .onNodeWithContentDescription(spoken.substringBefore("12:0") + "12:0", substring = true)
            .assertIsDisplayed()
            .performClick()

        assertThat(opened?.title).isEqualTo(title)
    }

    // A session left for hours is not one being trained, and a bar leading
    // back into it would be offering yesterday's news as the next thing to do.
    @Test
    fun aSessionLeftStandingForHoursGivesTheStartButtonBack() {
        val stale = withASessionBegun(millisAgo = 9 * 60 * 60_000L)
        composeTestRule.setContent {
            TrainrTheme { WeeklyPlanScreen(state = stale) }
        }

        composeTestRule
            .onNodeWithContentDescription(string(R.string.session_bar_title), substring = true)
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).assertIsDisplayed()
    }

    private fun setScreen(
        onDayClick: (WorkoutDay) -> Unit = {},
        onStartTodayClick: (WorkoutDay) -> Unit = {},
        onLeavePlanConfirmed: () -> Unit = {}
    ) {
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state,
                    onDayClick = onDayClick,
                    onStartTodayClick = onStartTodayClick,
                    onLeavePlanConfirmed = onLeavePlanConfirmed
                )
            }
        }
    }

    // What finishing a session actually leaves behind: the day is closed and
    // the work is logged against it.
    private fun WorkoutDay.trained() = copy(
        status = WorkoutStatus.COMPLETED,
        exercises = exercises.map { it.copy(isCompleted = true) }
    )

    private val pastWeek = WeeklyPlanViewModel.stateFor(
        plan = SampleWorkoutData.weekOne,
        isCurrentWeek = false,
        nowMillis = SampleWorkoutData.dateOf(3)
    )

    @Test
    fun aBrowsedWeekOffersAWayBackAndNoPlanActions() {
        var wentBack = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = pastWeek, onBackClick = { wentBack = true })
            }
        }

        composeTestRule.onNodeWithText(string(R.string.start_todays_workout))
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.track_weekly_progress) + " →")
            .assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(string(R.string.plan_options))
            .assertDoesNotExist()

        composeTestRule.onNodeWithContentDescription(string(R.string.back)).performClick()

        assertThat(wentBack).isTrue()
    }

    @Test
    fun theLiveWeekOpenedFromTheListTrainsButDoesNotRebuild() {
        var started: WorkoutDay? = null
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state,
                    onBackClick = {},
                    onStartTodayClick = { started = it }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.track_weekly_progress) + " →")
            .assertDoesNotExist()

        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).performClick()

        assertThat(started).isNotNull()
    }

    @Test
    fun aWeekOpenedFromTheListOffersToRunItselfAgainAndNothingElse() {
        var repeated = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = pastWeek.copy(canAddWeek = true),
                    onBackClick = {},
                    onRepeatWeekClick = { repeated = true }
                )
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.generate_next_week)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.regenerate_plan)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.repeat_this_week)).performClick()

        assertThat(repeated).isTrue()
    }

    @Test
    fun aFinishedWeekOpenedFromTheListOffersNoWayToBuildTheNextOne() {
        val finished = WeeklyPlanViewModel.stateFor(
            plan = SampleWorkoutData.weekOne.copy(
                workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
                    it.trained()
                }
            ),
        )
        composeTestRule.setContent {
            TrainrTheme { WeeklyPlanScreen(state = finished, onBackClick = {}) }
        }

        composeTestRule.onNodeWithText(string(R.string.generate_next_week).uppercase())
            .assertDoesNotExist()
    }

    @Test
    fun theHomePlanKeepsItsActionsAndHasNoWayBack() {
        setScreen()

        composeTestRule.onNodeWithContentDescription(string(R.string.back)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(string(R.string.plan_options))
            .assertIsDisplayed()
    }

    @Test
    fun startingTodaysWorkoutOpensTheFirstOutstandingDay() {
        var started: WorkoutDay? = null
        setScreen(onStartTodayClick = { started = it })

        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).performClick()

        assertThat(started?.title).isEqualTo("Cardio & Core")
    }

    private fun openMenu() {
        composeTestRule.onNodeWithContentDescription(string(R.string.plan_options)).performClick()
    }

    @Test
    fun theProfileIsReachedFromTheAppBar() {
        var asked = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = state, onUpdateProfileClick = { asked = true })
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.update_profile)).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(string(R.string.profile_and_app))
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.update_profile)).performClick()

        assertThat(asked).isTrue()
    }

    // The only way in for someone who has not hit the limit, and the only way
    // back for someone who has already paid.
    @Test
    fun proIsReachedFromTheProfileMenu() {
        var asked = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = state, onOpenProClick = { asked = true })
            }
        }

        composeTestRule.onNodeWithContentDescription(string(R.string.profile_and_app))
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.pro_name)).performClick()

        assertThat(asked).isTrue()
    }

    @Test
    fun theProfileIsStillReachableWithNoPlan() {
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = WeeklyPlanUiState(hasLoaded = true, hasPlan = false))
            }
        }

        composeTestRule.onNodeWithContentDescription(string(R.string.profile_and_app))
            .performClick()

        composeTestRule.onNodeWithText(string(R.string.update_profile)).assertIsDisplayed()
    }

    @Test
    fun aWeekOpenedFromTheListHasNoAccountMenu() {
        composeTestRule.setContent {
            TrainrTheme { WeeklyPlanScreen(state = state, onBackClick = {}) }
        }

        composeTestRule.onNodeWithContentDescription(string(R.string.profile_and_app))
            .assertDoesNotExist()
    }

    @Test
    fun aboutShowsWhichBuildIsRunning() {
        openAbout()

        composeTestRule.onNodeWithText(string(R.string.app_version_format, "9.9-test", 42))
            .assertIsDisplayed()
    }

    // The paywall is not somewhere everyone goes, and the documents have to be
    // readable without it.
    @Test
    fun aboutLinksToTheTermsAndThePrivacyPolicy() {
        val opened = mutableListOf<String>()

        openAbout(onOpenLink = { opened += it })
        composeTestRule.onNodeWithText(string(R.string.pro_terms)).performClick()
        composeTestRule.onNodeWithText(string(R.string.pro_privacy)).performClick()

        assertThat(opened).containsExactly(ProLinks.TERMS, ProLinks.PRIVACY).inOrder()
    }

    private fun openAbout(onOpenLink: (String) -> Unit = {}) {
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state,
                    versionName = "9.9-test",
                    buildNumber = 42,
                    onOpenLink = onOpenLink
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(string(R.string.profile_and_app))
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.about_the_app)).performClick()
    }

    @Test
    fun aFinishedWeekOffersStartingTheNextOne() {
        val finished = WeeklyPlanViewModel.stateFor(
            plan = SampleWorkoutData.weekOne.copy(
                workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
                    it.trained()
                }
            ),
        )
        var started = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = finished, onStartNextWeekClick = { started = true })
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.generate_next_week)).performClick()

        assertThat(started).isTrue()
    }

    @Test
    fun aFinishedWeekCanAlsoBeRepeated() {
        val finished = WeeklyPlanViewModel.stateFor(
            plan = SampleWorkoutData.weekOne.copy(
                workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
                    it.trained()
                }
            ),
        )
        var repeated = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = finished, onRepeatWeekClick = { repeated = true })
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.repeat_this_week)).performClick()

        assertThat(repeated).isTrue()
    }

    // Nothing trained in this week yet, so no confirmation stands in the way.
    @Test
    fun theWeekBeingTrainedCanBeGeneratedAgain() {
        var regenerated = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = freshWeek,
                    onRegenerateWeekClick = { regenerated = true }
                )
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.regenerate_week)).performClick()

        assertThat(regenerated).isTrue()
    }

    @Test
    fun generatingAWeekWithTrainingInItNamesWhatItCosts() {
        var regenerated = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state,
                    onRegenerateWeekClick = { regenerated = true }
                )
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.regenerate_week)).performClick()

        assertThat(regenerated).isFalse()
        composeTestRule.onNodeWithText(string(R.string.regenerate_week_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.regenerate_week_confirm)).performClick()

        assertThat(regenerated).isTrue()
    }

    // The same alert, named for what it destroys, must not be raised for a
    // rewrite that the gate will refuse.
    @Test
    fun aGatedRewriteNeverRaisesTheAlertThatNamesWhatItCosts() {
        var asked = false
        var regenerated = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state,
                    askBeforeRewritingWeek = { asked = true },
                    onRegenerateWeekClick = { regenerated = true }
                )
            }
        }

        openMenu()
        composeTestRule.onNodeWithText(string(R.string.regenerate_week)).performClick()

        assertThat(asked).isTrue()
        assertThat(regenerated).isFalse()
        composeTestRule.onNodeWithText(string(R.string.regenerate_week_title)).assertDoesNotExist()
    }

    @Test
    fun anUnfinishedWeekOffersNeitherWayOn() {
        setScreen()

        openMenu()

        composeTestRule.onNodeWithText(string(R.string.repeat_this_week)).assertDoesNotExist()
    }

    @Test
    fun anUnfinishedWeekDoesNotOfferToStartTheNextOne() {
        setScreen()

        openMenu()

        composeTestRule.onNodeWithText(string(R.string.generate_next_week)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.regenerate_plan)).assertIsDisplayed()
    }

    private fun openRegenerate() {
        composeTestRule.onNodeWithContentDescription(string(R.string.plan_options)).performClick()
        composeTestRule.onNodeWithText(string(R.string.regenerate_plan)).performClick()
    }

    @Test
    fun showsThePlanHeading() {
        setScreen()

        composeTestRule.onNodeWithText(string(R.string.your_weekly_workout_plan))
            .assertIsDisplayed()
    }

    @Test
    fun showsEveryWorkoutDayInThePlan() {
        setScreen()

        composeTestRule.onNodeWithText("Full Body Strength").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cardio & Core").assertIsDisplayed()
        composeTestRule.onNodeWithText("Lower Body Power").assertIsDisplayed()
    }

    @Test
    fun showsTheWeekdayEachWorkoutFallsOn() {
        setScreen()

        composeTestRule.onNodeWithText("Monday").assertIsDisplayed()
        composeTestRule.onNodeWithText("Wednesday").assertIsDisplayed()
        composeTestRule.onNodeWithText("Friday").assertIsDisplayed()
    }

    @Test
    fun showsEachWorkoutsStatus() {
        setScreen()

        composeTestRule.onNodeWithText(string(R.string.completed)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.status_in_progress)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.not_started)).assertIsDisplayed()
    }

    @Test
    fun tappingACardReportsThatDay() {
        var tapped: WorkoutDay? = null
        setScreen(onDayClick = { tapped = it })

        composeTestRule.onNodeWithText("Cardio & Core").performClick()

        assertThat(tapped?.title).isEqualTo("Cardio & Core")
    }

    @Test
    fun tappingTheCallToActionStartsTodaysWorkout() {
        var started = false
        setScreen(onStartTodayClick = { started = true })

        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).performClick()

        assertThat(started).isTrue()
    }

    // Nobody should confirm erasing everything they have logged and only then
    // be told the action needs Pro.
    @Test
    fun aGatedNewPlanNeverRaisesTheAlertThatThreatensYourHistory() {
        var asked = false
        var left = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state,
                    onLeavePlanConfirmed = { left = true },
                    askBeforeNewPlan = { asked = true }
                )
            }
        }

        openRegenerate()

        assertThat(asked).isTrue()
        assertThat(left).isFalse()
        composeTestRule.onNodeWithText(string(R.string.leave_plan_title)).assertDoesNotExist()
    }

    @Test
    fun regeneratingAsksBeforeLeavingThePlan() {
        var left = false
        setScreen(onLeavePlanConfirmed = { left = true })

        openRegenerate()

        composeTestRule.onNodeWithText(string(R.string.leave_plan_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.leave_plan_message)).assertIsDisplayed()
        assertThat(left).isFalse()
    }

    @Test
    fun theHomeScreenOffersNoBackArrow() {
        setScreen()

        composeTestRule.onNodeWithContentDescription(string(R.string.back)).assertDoesNotExist()
    }

    @Test
    fun cancellingKeepsYouOnThePlan() {
        var left = false
        setScreen(onLeavePlanConfirmed = { left = true })

        openRegenerate()
        composeTestRule.onNodeWithText(string(R.string.cancel)).performClick()

        composeTestRule.onNodeWithText(string(R.string.leave_plan_title)).assertDoesNotExist()
        assertThat(left).isFalse()
        composeTestRule.onNodeWithText(string(R.string.your_weekly_workout_plan)).assertIsDisplayed()
    }

    @Test
    fun confirmingLeavesSoThePlanCanBeRegenerated() {
        var left = false
        setScreen(onLeavePlanConfirmed = { left = true })

        openRegenerate()
        composeTestRule.onNodeWithText(string(R.string.leave_plan_confirm)).performClick()

        assertThat(left).isTrue()
    }
    private val freshWeek = WeeklyPlanViewModel.stateFor(
        plan = SampleWorkoutData.weekOne.copy(
            workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
                it.copy(status = WorkoutStatus.NOT_STARTED)
            }
        ),
        nowMillis = SampleWorkoutData.dateOf(1)
    )

    @Test
    fun draggingASessionPastTheNextOneReschedulesIt() {
        var move: Pair<Int, Int>? = null
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = freshWeek, onMoveDay = { from, to -> move = from to to })
            }
        }

        val first = freshWeek.days[0].day.title
        val secondCardHeight = composeTestRule.onNodeWithText(freshWeek.days[1].day.title)
            .fetchSemanticsNode().size.height

        composeTestRule.onNodeWithText(first).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, secondCardHeight * 0.4f))
            advanceEventTime(32)
            moveBy(Offset(0f, secondCardHeight * 0.4f))
            advanceEventTime(32)
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(move).isEqualTo(0 to 1)
    }

    @Test
    fun aFinishedSessionDoesNotLift() {
        var move: Pair<Int, Int>? = null
        val withFinishedFirst = WeeklyPlanViewModel.stateFor(
            plan = SampleWorkoutData.weekOne.copy(
                workoutDays = SampleWorkoutData.weekOne.workoutDays.mapIndexed { index, day ->
                    day.copy(
                        status = if (index == 0) WorkoutStatus.COMPLETED
                        else WorkoutStatus.NOT_STARTED
                    )
                }
            ),
            nowMillis = SampleWorkoutData.dateOf(1)
        )
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = withFinishedFirst,
                    onMoveDay = { from, to -> move = from to to }
                )
            }
        }

        val height = composeTestRule.onNodeWithText(withFinishedFirst.days[1].day.title)
            .fetchSemanticsNode().size.height
        composeTestRule.onNodeWithText(withFinishedFirst.days[0].day.title).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, height * 0.9f))
            advanceEventTime(32)
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(move).isNull()
    }

    @Test
    fun aBrowsedWeekDoesNotLetItsSessionsBeDragged() {
        var move: Pair<Int, Int>? = null
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = WeeklyPlanViewModel.stateFor(
                        plan = freshWeek.plan,
                        isCurrentWeek = false,
                        nowMillis = SampleWorkoutData.dateOf(1)
                    ),
                    onBackClick = {},
                    onMoveDay = { from, to -> move = from to to }
                )
            }
        }

        val first = freshWeek.days[0].day.title
        val secondCardHeight = composeTestRule.onNodeWithText(freshWeek.days[1].day.title)
            .fetchSemanticsNode().size.height

        composeTestRule.onNodeWithText(first).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, secondCardHeight * 0.8f))
            advanceEventTime(32)
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(move).isNull()
        // The order on screen is still the plan's own.
        composeTestRule.onAllNodesWithText(freshWeek.days[0].day.title)
            .fetchSemanticsNodes().let { assertThat(it).hasSize(1) }
    }

    private val weekGoneBy = WeeklyPlanViewModel.stateFor(
        plan = SampleWorkoutData.weekOne.copy(
            workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
                it.copy(status = WorkoutStatus.NOT_STARTED)
            }
        ),
        // Looked at after the week has run out, so no session can still be trained.
        nowMillis = SampleWorkoutData.dateOf(9)
    )

    // weekOne logs sets on two of its three days and none on the third, which is
    // what separates the two labels.
    private val neverTrained = weekGoneBy.days.filterNot { it.day.hasPerformedWork }
    private val trainedButNotClosed = weekGoneBy.days.filter { it.day.hasPerformedWork }

    @Test
    fun aSessionWhoseDateHasGoneReadsAsMissedOnlyWhenNothingWasLogged() {
        composeTestRule.setContent {
            TrainrTheme { WeeklyPlanScreen(state = weekGoneBy) }
        }

        assertThat(neverTrained).hasSize(1)
        assertThat(trainedButNotClosed).hasSize(2)
        neverTrained.forEach {
            composeTestRule.onNode(
                hasText(it.day.title) and hasText(string(R.string.missed))
            ).assertExists()
        }
        trainedButNotClosed.forEach {
            composeTestRule.onNode(
                hasText(it.day.title) and hasText(string(R.string.partly_done))
            ).assertExists()
        }
        // A day whose date has gone cannot be trained once its week is over, so
        // the only way on is the next week.
        composeTestRule.onNodeWithText(string(R.string.start_next_workout)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.generate_next_week).uppercase())
            .assertIsDisplayed()
    }

    @Test
    fun aMissedSessionDoesNotLift() {
        var move: Pair<Int, Int>? = null
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = weekGoneBy, onMoveDay = { from, to -> move = from to to })
            }
        }

        val missed = neverTrained.single().day.title
        val height = composeTestRule.onNodeWithText(missed)
            .fetchSemanticsNode().size.height
        composeTestRule.onNodeWithText(missed).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            moveBy(Offset(0f, -height * 0.9f))
            advanceEventTime(32)
            up()
        }
        composeTestRule.waitForIdle()

        assertThat(move).isNull()
    }

    @Test
    fun withNoPlanTheScreenSaysSoAndOffersToBuildOne() {
        var asked = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = WeeklyPlanUiState(hasLoaded = true, hasPlan = false),
                    onCreatePlanClick = { asked = true }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.no_plan_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.create_my_plan)).performClick()

        assertThat(asked).isTrue()
    }

    @Test
    fun nothingIsSaidBeforeThePlanHasBeenRead() {
        composeTestRule.setContent {
            TrainrTheme { WeeklyPlanScreen(state = WeeklyPlanUiState()) }
        }

        composeTestRule.onNodeWithText(string(R.string.no_plan_title)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).assertDoesNotExist()
    }

    @Test
    fun aFinishedWeekOffersTheNextWeekOnTheButton() {
        val finished = WeeklyPlanViewModel.stateFor(
            plan = SampleWorkoutData.weekOne.copy(
                workoutDays = SampleWorkoutData.weekOne.workoutDays.map {
                    it.trained()
                }
            ),
            nowMillis = SampleWorkoutData.dateOf(3)
        )
        var startedNextWeek = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = finished,
                    onStartNextWeekClick = { startedNextWeek = true }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.start_next_workout)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.generate_next_week).uppercase())
            .performClick()

        assertThat(startedNextWeek).isTrue()
    }

    private fun plural(id: Int, count: Int, vararg args: Any) =
        composeTestRule.activity.resources.getQuantityString(id, count, *args)

    private val todaysDay = state.days.first { it.isToday }.day

    private fun weekdayLimit(minutes: Int = 35) = TrainingPreference(
        id = 1,
        userId = 1,
        kind = PreferenceKind.TIME_LIMIT,
        minutes = minutes,
        weekday = 3,
        sourceAdjustmentId = null,
        confirmedAt = 1L,
        updatedAt = 1L
    )

    @Test
    fun anAdjustedTodayIsAnnouncedAndOpensThatSession() {
        var opened: WorkoutDay? = null
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state.copy(todayAdjustment = TodayAdjustmentKind.SHORTER),
                    onDayClick = { opened = it }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.ready_for_today)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.adjusted)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.adjusted_time_card_body))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.view_todays_workout)).performClick()

        assertThat(opened).isEqualTo(todaysDay)
    }

    @Test
    fun anAdjustedDayCarriesTheMarkerWhetherOrNotItIsToday() {
        val later = state.days.last { !it.isToday && it.day.status != WorkoutStatus.COMPLETED }
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state.copy(
                        days = state.days.map { if (it == later) it.copy(isAdjusted = true) else it }
                    )
                )
            }
        }

        composeTestRule.onAllNodesWithText(string(R.string.adjusted)).assertCountEquals(1)
        composeTestRule.onAllNodesWithText(string(R.string.not_started)).assertCountEquals(0)
        composeTestRule.onNodeWithText(string(R.string.ready_for_today)).assertDoesNotExist()
    }

    @Test
    fun anEquipmentAlternativeSaysWhatWasSwapped() {
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(state = state.copy(todayAdjustment = TodayAdjustmentKind.ALTERNATIVE))
            }
        }

        composeTestRule.onNodeWithText(string(R.string.adjusted_equipment_card_body))
            .assertIsDisplayed()
    }

    // An offer to review, never a change already made.
    @Test
    fun aWeekdayLimitOffersAShorterVersionWithThatBudget() {
        var reviewed: Pair<WorkoutDay, Int>? = null
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state.copy(todayPreference = weekdayLimit()),
                    onAdjustToday = { day, minutes -> reviewed = day to minutes }
                )
            }
        }

        composeTestRule
            .onNodeWithText(plural(R.plurals.usually_have_minutes_format, 35, 35))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.review_shorter_version)).performClick()

        assertThat(reviewed).isEqualTo(todaysDay to 35)
    }

    @Test
    fun nothingRememberedLeavesHomeWithoutACard() {
        setScreen()

        composeTestRule.onNodeWithText(string(R.string.ready_for_today)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.review_shorter_version))
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.training_preferences))
            .assertDoesNotExist()
    }

    @Test
    fun somethingRememberedPutsAWayIntoPreferencesUnderTheWeek() {
        var opened = false
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = state.copy(hasMemory = true),
                    onTrainingPreferencesClick = { opened = true }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.training_preferences))
            .performScrollTo()
            .performClick()

        assertThat(opened).isTrue()
    }

    @Test
    fun aBrowsedWeekCarriesNeitherCard() {
        composeTestRule.setContent {
            TrainrTheme {
                WeeklyPlanScreen(
                    state = pastWeek.copy(
                        todayAdjustment = TodayAdjustmentKind.SHORTER,
                        hasMemory = true
                    ),
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.ready_for_today)).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.training_preferences))
            .assertDoesNotExist()
    }
}
