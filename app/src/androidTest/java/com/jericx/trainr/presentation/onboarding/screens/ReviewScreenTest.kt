package com.jericx.trainr.presentation.onboarding.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.common.Constants
import com.jericx.trainr.domain.model.ExperienceLevel
import com.jericx.trainr.domain.model.FitnessGoal
import com.jericx.trainr.domain.model.Gender
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int) = composeTestRule.activity.getString(id)

    private val sampleProfile = UserProfile(
        firstName = "Jericho",
        age = 30,
        height = 175f,
        weight = 72f
    )

    private fun setScreen(profile: UserProfile) {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(userProfile = profile, onConfirmClick = {}, onBackClick = {})
            }
        }
    }

    private fun routineSentence(profile: UserProfile) =
        composeTestRule.activity.getString(
            R.string.routine_description,
            composeTestRule.activity.getString(
                R.string.program_length_format,
                profile.workoutDaysPerWeek
            ),
            composeTestRule.activity.getString(
                when (profile.fitnessGoal) {
                    FitnessGoal.WEIGHT_LOSS -> R.string.goal_focus_lose_weight
                    FitnessGoal.MUSCLE_GAIN -> R.string.goal_focus_build_muscle
                    FitnessGoal.STRENGTH -> R.string.goal_focus_get_stronger
                    FitnessGoal.ENDURANCE -> R.string.goal_focus_improve_endurance
                    FitnessGoal.GENERAL_FITNESS -> R.string.goal_focus_general_fitness
                    FitnessGoal.FLEXIBILITY -> R.string.goal_focus_flexibility
                }
            )
        )

    @Test
    fun theRoutinePreviewNamesTheGoalTheUserChose() {
        val profile = sampleProfile.copy(
            fitnessGoal = FitnessGoal.ENDURANCE,
            workoutDaysPerWeek = 4
        )
        setScreen(profile)

        composeTestRule.onNodeWithText(routineSentence(profile))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.goal_focus_general_fitness), substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun theRoutinePreviewNamesTheWorkoutStyleTheUserChose() {
        val profile = sampleProfile.copy(
            fitnessGoal = FitnessGoal.MUSCLE_GAIN,
            workoutDaysPerWeek = 3
        )
        setScreen(profile)

        composeTestRule.onNodeWithText(routineSentence(profile))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun twoDifferentGoalsProduceTwoDifferentSentences() {
        val endurance = sampleProfile.copy(fitnessGoal = FitnessGoal.ENDURANCE)
        val strength = sampleProfile.copy(fitnessGoal = FitnessGoal.STRENGTH)

        assertThat(routineSentence(endurance)).isNotEqualTo(routineSentence(strength))
    }

    @Test
    fun displaysScreenTitle() {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    onConfirmClick = {},
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.your_fitness_profile))
            .assertIsDisplayed()
    }

    @Test
    fun everySectionOffersAnEdit() {
        var personal = false
        var goals = false
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    onConfirmClick = {},
                    onBackClick = {},
                    onEditPersonal = { personal = true },
                    onEditGoals = { goals = true }
                )
            }
        }

        // Five: one Edit per onboarding step.
        composeTestRule.onAllNodesWithText(string(R.string.edit))
            .assertCountEquals(5)
        composeTestRule.onAllNodesWithText(string(R.string.edit))[0].performClick()
        composeTestRule.onAllNodesWithText(string(R.string.edit))[2].performClick()
        assertThat(personal).isTrue()
        assertThat(goals).isTrue()
    }

    @Test
    fun regeneratingShowsACloseInsteadOfABack() {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    onConfirmClick = {},
                    onBackClick = {},
                    isRegenerating = true
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(string(R.string.close)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(string(R.string.back)).assertDoesNotExist()
    }

    @Test
    fun confirmButtonFiresCallback() {
        var confirmed = false
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    onConfirmClick = { confirmed = true },
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.generate_my_workout_plan))
            .performClick()

        assertThat(confirmed).isTrue()
    }
    private fun setupProgress() = composeTestRule.onAllNodes(
        hasProgressBarRangeInfo(ProgressBarRangeInfo(current = 6f, range = 0f..7f))
    )

    @Test
    fun theLastStepOfSetupSaysHowFarThroughItIs() {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(userProfile = sampleProfile, onConfirmClick = {}, onBackClick = {})
            }
        }

        setupProgress().assertCountEquals(1)
    }

    @Test
    fun reviewingFromThePlanCountsNothing() {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    isProfileUpdate = true,
                    onConfirmClick = {},
                    onBackClick = {}
                )
            }
        }

        setupProgress().assertCountEquals(0)
    }

    @Test
    fun theProfileUpdateSavesInsteadOfGenerating() {
        var saved = false
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    isProfileUpdate = true,
                    onConfirmClick = { saved = true },
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.generate_my_workout_plan))
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.routine_preview_label))
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.review_profile_description))
            .assertIsDisplayed()

        composeTestRule.onNodeWithText(string(R.string.save_profile)).performClick()

        assertThat(saved).isTrue()
    }


    // Stored in centimetres and kilograms whatever units were typed, and read
    // back as the pounds that were typed rather than a rounded neighbour.
    @Test
    fun measurementsReadBackInTheUnitsTheyWereEnteredIn() {
        val typedAsPounds = 159f / Constants.Workout.KG_TO_LBS
        setScreen(
            sampleProfile.copy(bodyUnitSystem = UnitSystem.IMPERIAL, weight = typedAsPounds)
        )

        composeTestRule.onNodeWithText("159 lbs").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("5'9\"").assertIsDisplayed()
    }

    @Test
    fun aMetricProfileStillReadsInCentimetresAndKilograms() {
        setScreen(sampleProfile)

        composeTestRule.onNodeWithText(string(R.string.weight_kg_format).format(72f))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.height_cm_format).format(175))
            .assertIsDisplayed()
    }

    // The picker and the read-back drew the experience level from two string
    // keys holding the same English, so only one of them was ever pinned.
    @Test
    fun theProfileReadsBackTheExperienceLevelItHolds() {
        setScreen(sampleProfile.copy(experienceLevel = ExperienceLevel.ADVANCED))

        composeTestRule.onNodeWithText(string(R.string.advanced))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.beginner)).assertDoesNotExist()
    }

    // The picker and the read-back drew the gender from two string keys holding
    // the same English, so only one of them was ever pinned.
    @Test
    fun theProfileReadsBackTheGenderItHolds() {
        setScreen(sampleProfile.copy(gender = Gender.FEMALE))

        composeTestRule.onNodeWithText(string(R.string.female))
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.male)).assertDoesNotExist()
    }

    @Test
    fun thePersonalCardShowsTheNameItCollects() {
        setScreen(sampleProfile)

        composeTestRule.onNodeWithText(string(R.string.name_label)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Jericho").assertIsDisplayed()
    }

    // The plan prescribes loads around declared injuries, so the caveat comes first.
    @Test
    fun theHealthDisclaimerIsShownBeforeAPlanIsGenerated() {
        setScreen(sampleProfile)

        composeTestRule.onNodeWithText(string(R.string.health_disclaimer))
            .assertIsDisplayed()
    }

    // Saving a profile writes no plan, so the caveat would be about nothing.
    @Test
    fun theHealthDisclaimerIsAbsentWhenOnlySavingTheProfile() {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    isProfileUpdate = true,
                    onConfirmClick = {},
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.health_disclaimer))
            .assertDoesNotExist()
    }

    @Test
    fun measurementsAreTheirOwnCardWithTheirOwnEdit() {
        var editedPersonal = false
        var editedMeasurements = false
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    onConfirmClick = {},
                    onBackClick = {},
                    onEditPersonal = { editedPersonal = true },
                    onEditMeasurements = { editedMeasurements = true }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.measurements_label))
            .performScrollTo()
            .assertIsDisplayed()

        // The second Edit belongs to the measurements card.
        composeTestRule.onAllNodesWithText(string(R.string.edit))[1].performClick()

        assertThat(editedMeasurements).isTrue()
        assertThat(editedPersonal).isFalse()
    }

    @Test
    fun thePersonalCardNoLongerCarriesTheMeasurements() {
        setScreen(sampleProfile)

        composeTestRule.onNodeWithText(string(R.string.personal_information))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.height_label))
            .performScrollTo()
            .assertIsDisplayed()
    }

    // Offered where a first week is about to be written, and nowhere a week
    // already exists to be lost.
    @Test
    fun aFirstProfileCanStartFromAnEmptyWeekInstead() {
        var built = 0
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(
                    userProfile = sampleProfile,
                    onConfirmClick = {},
                    onBackClick = {},
                    onBuildOwnClick = { built++ }
                )
            }
        }

        composeTestRule.onNodeWithText(string(R.string.review_build_own)).performClick()

        assertThat(built).isEqualTo(1)
    }

    @Test
    fun withoutThatOfferOnlyTheWrittenWeekIsOnTheTable() {
        composeTestRule.setContent {
            TrainrTheme {
                ReviewScreen(userProfile = sampleProfile, onConfirmClick = {}, onBackClick = {})
            }
        }

        composeTestRule.onNodeWithText(string(R.string.review_build_own)).assertDoesNotExist()
    }
}
