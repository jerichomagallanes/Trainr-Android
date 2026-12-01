package com.jericx.trainr.presentation.editing

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.data.local.TrainrDatabase
import com.jericx.trainr.data.preferences.ThemePreferences
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.catalog.OwnExerciseRepository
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
import com.jericx.trainr.presentation.AppContent
import com.jericx.trainr.presentation.Screen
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

// One of the client's own, already in a saved workout, renamed from its page
// with nothing stood in: the plan, the editor, the page and the form are the
// app's own, and so is the database the new name has to reach.
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class OwnExerciseEditingJourneyTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var users: UserRepository

    @Inject
    lateinit var ownExercises: OwnExerciseRepository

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

    private fun string(id: Int, vararg args: Any) = composeTestRule.activity.getString(id, *args)

    @Test
    fun aMovementOfTheirOwnRenamedFromItsPageIsRenamedInTheWorkoutThatHasIt() {
        val dayId = seedTomorrowWithTheirOwn()
        open()

        composeTestRule.onNodeWithContentDescription(string(R.string.plan_day_options, DAY_TITLE))
            .performClick()
        composeTestRule.onNodeWithText(string(R.string.plan_edit_workout)).performClick()
        waitFor(string(R.string.editor_title_edit))

        composeTestRule.onNodeWithText(OLD_NAME).performScrollTo().performClick()
        waitFor(string(R.string.own_edit).uppercase())
        composeTestRule.onNodeWithText(string(R.string.own_edit).uppercase()).performScrollTo().performClick()

        // The form is the one it was made with, answered. A workout has it,
        // so how a set is counted is held, and the page says why.
        waitFor(string(R.string.own_title_edit))
        composeTestRule.onNodeWithText(string(R.string.own_measure_locked)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.own_measure_time)).assertIsNotEnabled()

        composeTestRule.onNode(hasSetTextAction() and hasText(OLD_NAME)).performScrollTo()
            .performTextReplacement(NEW_NAME)
        composeTestRule.onNode(hasText(string(R.string.own_save).uppercase()) and hasClickAction())
            .performClick()

        // Back on its page, under its new name.
        waitFor(NEW_NAME.uppercase())

        // And in the workout being edited, which is saved over what is stored.
        composeTestRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor(string(R.string.editor_title_edit))
        composeTestRule.onNodeWithText(NEW_NAME).performScrollTo().assertIsDisplayed()
        assertThat(composeTestRule.onAllNodesWithText(OLD_NAME).fetchSemanticsNodes()).isEmpty()

        // The stored workout had it renamed before anything was saved.
        assertThat(storedNames(dayId)).contains(NEW_NAME)
        assertThat(storedNames(dayId)).doesNotContain(OLD_NAME)
    }

    private fun storedNames(dayId: Long) = runBlocking {
        checkNotNull(users.getWorkoutDay(dayId)).exercises.map { it.name }
    }

    private fun waitFor(text: String) {
        composeTestRule.waitUntil(SETTLE_MILLIS) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun open() {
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
        waitFor(DAY_TITLE)
    }

    // Tomorrow, so the workout is still to come and can be edited.
    private fun seedTomorrowWithTheirOwn(): Long = runBlocking {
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
        val made = checkNotNull(
            ownExercises.create(
                OwnExerciseForm(
                    name = OLD_NAME,
                    equipment = Equipment.OTHER,
                    primary = MuscleGroup.GLUTES,
                    measure = ExerciseMeasure.REPS
                )
            )
        )
        val today = WorkoutWeek.startOfDay()
        users.saveWeeklyWorkoutPlan(
            WeeklyWorkoutPlan(
                userId = userId,
                weekNumber = 1,
                title = "Week 1",
                startDateMillis = today,
                workoutDays = listOf(
                    WorkoutDay(
                        dayNumber = 2,
                        title = DAY_TITLE,
                        status = WorkoutStatus.NOT_STARTED,
                        duration = 10,
                        exerciseCount = 1,
                        equipment = emptyList(),
                        exercises = listOf(
                            WorkoutExercise(
                                exerciseKey = made.key,
                                name = made.name,
                                measure = ExerciseMeasure.REPS,
                                sets = listOf(
                                    ExerciseSet(setNumber = 1, targetReps = 10),
                                    ExerciseSet(setNumber = 2, targetReps = 10)
                                ),
                                durationMinutes = 4,
                                restTime = 60
                            )
                        )
                    )
                )
            )
        )
        checkNotNull(users.getWeeklyWorkoutPlan(userId, 1)).workoutDays.single().id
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
        const val DAY_TITLE = "Glutes"
        const val OLD_NAME = "Sandbag toss"
        const val NEW_NAME = "Sandbag throw"
        const val SETTLE_MILLIS = 20_000L
    }
}
