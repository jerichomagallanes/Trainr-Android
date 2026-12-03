package com.jericx.trainr.presentation.unstuck

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jericx.trainr.R
import com.jericx.trainr.data.local.TrainrDatabase
import com.jericx.trainr.data.preferences.ThemePreferences
import com.jericx.trainr.domain.diagnostics.Breadcrumbs
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExperienceLevel
import com.jericx.trainr.domain.model.FitnessGoal
import com.jericx.trainr.domain.model.Gender
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.purchases.AdjustmentAllowance
import com.jericx.trainr.domain.purchases.AdjustmentGate
import com.jericx.trainr.domain.purchases.FreeGenerationAllowance
import com.jericx.trainr.domain.purchases.ProGate
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.presentation.AppContent
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.testing.HiltTestActivity
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// A step is still drawn, and still takes a tap, for as long as it slides away
// after Back. 2.0 crashed in that moment: the tap opened the review inside a
// flow the back stack had already dropped, with no session for it to read.
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AdjustLeavingTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var repository: UserRepository

    @Inject
    lateinit var database: TrainrDatabase

    @Inject
    lateinit var themePreferences: ThemePreferences

    @Inject
    lateinit var breadcrumbs: Breadcrumbs

    @Before
    fun setUp() {
        hiltRule.inject()
        database.clearAllTables()
    }

    private fun string(id: Int) = composeTestRule.activity.getString(id)

    private fun waitFor(text: String) {
        composeTestRule.waitUntil(timeoutMillis = 20_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // Two sample days' unperformed exercises on today, so 35 minutes is a real
    // cut and the policy has something to propose.
    private fun seedLongDayToday() = runBlocking {
        val userId = repository.saveUser(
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
        val exercises =
            (SampleWorkoutData.dayFor(5).exercises + SampleWorkoutData.dayFor(3).exercises)
                .filter { exercise -> exercise.sets.none { it.isCompleted } }
        repository.saveWeeklyWorkoutPlan(
            SampleWorkoutData.weekOne.copy(
                id = 0,
                userId = userId,
                startDateMillis = WorkoutWeek.startOfDay(),
                workoutDays = listOf(
                    SampleWorkoutData.dayFor(5).copy(
                        id = 0,
                        dayNumber = 1,
                        status = WorkoutStatus.NOT_STARTED,
                        exerciseCount = exercises.size,
                        exercises = exercises
                    )
                )
            )
        )
    }

    private fun startApp() {
        val proGate = ProGate(
            isPro = { false },
            hasRead = { true },
            readFailed = { false },
            canSell = { true },
            allowance = object : FreeGenerationAllowance {
                override fun hasBeenUsed() = true
                override fun markUsed() = Unit
            }
        )
        val adjustmentGate = AdjustmentGate(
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
        composeTestRule.setContent {
            AppContent(
                versionName = "1.0",
                themePreferences = themePreferences,
                proGate = proGate,
                adjustmentGate = adjustmentGate,
                breadcrumbs = breadcrumbs,
                startDestination = Screen.Home.route
            )
        }
        waitFor(string(R.string.start_todays_workout))
    }

    @Test
    fun aTapOnAStepThatIsLeavingIsIgnored() {
        seedLongDayToday()
        startApp()

        composeTestRule.onNodeWithText(string(R.string.start_todays_workout)).performClick()
        waitFor(string(R.string.adjust_today))
        composeTestRule.onNodeWithText(string(R.string.adjust_today))
            .performScrollTo().performClick()
        waitFor(string(R.string.adjust_reason_time))
        composeTestRule.onNodeWithText(string(R.string.adjust_reason_time))
            .performScrollTo().performClick()
        waitFor(string(R.string.adjust_time_title))
        composeTestRule.onNode(hasSetTextAction()).performTextInput("35")
        composeTestRule.waitForIdle()

        // The clock is held so the step is caught mid-slide, and the button's
        // own action is called so the tap cannot land on the screen behind it.
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithContentDescription(string(R.string.back)).performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText(string(R.string.show_recommendation).uppercase())
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.autoAdvance = true

        waitFor(string(R.string.adjust_today))
        composeTestRule.onNodeWithText(string(R.string.adjust_review_time_title))
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.adjust_time_title)).assertDoesNotExist()
    }
}
