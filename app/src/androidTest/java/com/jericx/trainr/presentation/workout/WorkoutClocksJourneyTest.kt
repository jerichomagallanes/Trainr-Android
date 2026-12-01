package com.jericx.trainr.presentation.workout

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.data.alerts.TimerNotification
import com.jericx.trainr.data.local.TrainrDatabase
import com.jericx.trainr.data.preferences.ThemePreferences
import com.jericx.trainr.domain.diagnostics.Breadcrumbs
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.ExperienceLevel
import com.jericx.trainr.domain.model.FitnessGoal
import com.jericx.trainr.domain.model.Gender
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.purchases.AdjustmentAllowance
import com.jericx.trainr.domain.purchases.AdjustmentGate
import com.jericx.trainr.domain.purchases.FreeGenerationAllowance
import com.jericx.trainr.domain.purchases.ProGate
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.presentation.AppContent
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.testing.HiltTestActivity
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// The clocks of a workout with nothing stood in. A set ticked or a hold started,
// the phone put to sleep beside the bench, and the end of the countdown said on
// the lock screen; in front, the same rest ends with nothing posted, because
// there the screen says it. And the session itself: under way on the plan, with
// the way back into it, once the workout has been left.
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class WorkoutClocksJourneyTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var users: UserRepository

    @Inject
    lateinit var database: TrainrDatabase

    @Inject
    lateinit var themePreferences: ThemePreferences

    @Inject
    lateinit var breadcrumbs: Breadcrumbs

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notifications = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        hiltRule.inject()
        database.clearAllTables()
        TimerNotification.dismissAll(context)
    }

    // A screen left off would fail every test that runs after this one.
    @After
    fun tearDown() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        TimerNotification.dismissAll(context)
    }

    @Test
    fun aRestThatEndsWithThePhoneAsleepOnTheWorkoutIsSaidOnTheLockScreen() {
        seedToday()
        startTodaysWorkout()
        tickTheFirstSet()

        shell("input keyevent KEYCODE_SLEEP")

        assertThat(waitUntilSaid(REST_SECONDS * 1_000L + PATIENCE_MILLIS)).isTrue()
    }

    // A plank is held with the phone on the floor, and the screen goes dark
    // long before a long hold is over.
    @Test
    fun aHoldThatEndsWithThePhoneAsleepOnTheWorkoutIsSaidOnTheLockScreen() {
        seedToday()
        startTodaysWorkout()
        composeTestRule.onNodeWithText(string(R.string.start_timer)).performScrollTo().performClick()
        composeTestRule.waitUntil(PATIENCE_MILLIS) {
            composeTestRule.onAllNodesWithText(string(R.string.exercise_in_progress))
                .fetchSemanticsNodes().isNotEmpty()
        }

        shell("input keyevent KEYCODE_SLEEP")

        assertThat(waitUntilSaid(HOLD_SECONDS * 1_000L + PATIENCE_MILLIS, Countdown.HOLD)).isTrue()
        assertThat(isSaid(Countdown.REST)).isFalse()
    }

    @Test
    fun aRestThatEndsWithTheAppInFrontPostsNothing() {
        seedToday()
        startTodaysWorkout()
        tickTheFirstSet()

        composeTestRule.waitUntil(REST_SECONDS * 1_000L + PATIENCE_MILLIS) {
            composeTestRule.onAllNodesWithText(string(R.string.rest_skip))
                .fetchSemanticsNodes().isEmpty()
        }

        assertThat(waitUntilSaid(SETTLE_MILLIS)).isFalse()
    }

    // The session is the day's, not the screen's, so the plan knows of it: the
    // way back into it stands where "Start today's workout" was.
    @Test
    fun aWorkoutLeftUnderWayIsOnThePlanWithTheWayBackIntoIt() {
        seedToday()
        startTodaysWorkout()
        tickTheFirstSet()

        composeTestRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        val bar = string(R.string.session_bar_title)
        composeTestRule.waitUntil(PATIENCE_MILLIS) {
            composeTestRule.onAllNodesWithContentDescription(bar, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).assertDoesNotExist()

        composeTestRule.onAllNodesWithContentDescription(bar, substring = true).onFirst().performClick()

        waitFor("Bicep Curls")
        composeTestRule.onNodeWithContentDescription(
            composeTestRule.activity.getString(R.string.session_time_description, ""),
            substring = true
        ).assertIsDisplayed()
    }

    private fun tickTheFirstSet() {
        composeTestRule.onAllNodesWithContentDescription(string(R.string.set_complete))
            .onFirst().performScrollTo().performClick()
        composeTestRule.waitUntil(PATIENCE_MILLIS) {
            composeTestRule.onAllNodesWithText(string(R.string.rest_skip))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun isSaid(countdown: Countdown = Countdown.REST): Boolean =
        notifications.activeNotifications.any { it.id == TimerNotification.idOf(countdown) }

    private fun waitUntilSaid(withinMillis: Long, countdown: Countdown = Countdown.REST): Boolean {
        val deadline = SystemClock.elapsedRealtime() + withinMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isSaid(countdown)) return true
            Thread.sleep(POLL_MILLIS)
        }
        return isSaid(countdown)
    }

    private fun shell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(command).close()
    }

    private fun string(id: Int) = composeTestRule.activity.getString(id)

    private fun curls() = WorkoutExercise(
        exerciseKey = "bicep_curl",
        name = "Bicep Curls",
        measure = ExerciseMeasure.REPS,
        sets = listOf(
            ExerciseSet(setNumber = 1, targetReps = 10),
            ExerciseSet(setNumber = 2, targetReps = 10)
        ),
        durationMinutes = 2,
        restTime = REST_SECONDS
    )

    private fun plank() = WorkoutExercise(
        exerciseKey = "plank",
        name = "Plank",
        measure = ExerciseMeasure.DURATION,
        sets = listOf(ExerciseSet(setNumber = 1, targetSeconds = HOLD_SECONDS)),
        durationMinutes = 1,
        sortOrder = 1
    )

    private fun seedToday() = runBlocking {
        val userId = users.saveUser(
            UserProfile(
                firstName = "Jericho",
                age = 30,
                gender = Gender.MALE,
                weight = 80f,
                fitnessGoal = FitnessGoal.MUSCLE_GAIN,
                experienceLevel = ExperienceLevel.INTERMEDIATE,
                availableEquipment = listOf(Equipment.DUMBBELL),
                workoutDaysPerWeek = 3,
                workoutDuration = 40
            )
        )
        users.saveWeeklyWorkoutPlan(
            WeeklyWorkoutPlan(
                userId = userId,
                weekNumber = 1,
                title = "Week 1",
                startDateMillis = WorkoutWeek.startOfDay(),
                workoutDays = listOf(
                    WorkoutDay(
                        dayNumber = 1,
                        title = "Arms",
                        status = WorkoutStatus.NOT_STARTED,
                        duration = 10,
                        exerciseCount = 2,
                        equipment = emptyList(),
                        exercises = listOf(curls(), plank())
                    )
                )
            )
        )
    }

    private fun startTodaysWorkout() {
        composeTestRule.setContent {
            AppContent(
                versionName = "1.0",
                themePreferences = themePreferences,
                proGate = openProGate(),
                adjustmentGate = openAdjustmentGate(),
                breadcrumbs = breadcrumbs,
                startDestination = Screen.Home.route
            )
        }
        waitFor(string(R.string.start_todays_workout))
        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).performClick()
        waitFor("Bicep Curls")
    }

    private fun waitFor(text: String) {
        composeTestRule.waitUntil(SETTLE_MILLIS * 4) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openProGate() = ProGate(
        isPro = { false },
        hasRead = { true },
        readFailed = { false },
        canSell = { true },
        allowance = object : FreeGenerationAllowance {
            override fun hasBeenUsed() = false
            override fun markUsed() = Unit
        }
    )

    private fun openAdjustmentGate() = AdjustmentGate(
        isPro = { false },
        hasRead = { true },
        readFailed = { false },
        canSell = { true },
        allowance = object : AdjustmentAllowance {
            override fun includedCycleId(): String? = null
            override fun consume(cycleId: String) = Unit
            override fun restore(cycleId: String) = Unit
        }
    )

    private companion object {
        const val REST_SECONDS = 5
        const val HOLD_SECONDS = 5
        const val PATIENCE_MILLIS = 10_000L
        const val SETTLE_MILLIS = 5_000L
        const val POLL_MILLIS = 100L
    }
}
