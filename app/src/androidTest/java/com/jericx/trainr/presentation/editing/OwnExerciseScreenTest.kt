package com.jericx.trainr.presentation.editing

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OwnExerciseScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private val measures = mutableListOf<ExerciseMeasure>()
    private var saves = 0

    private fun setScreen(state: OwnExerciseUiState) {
        composeTestRule.setContent {
            TrainrTheme {
                OwnExerciseScreen(
                    state = state,
                    onMeasure = { measures += it },
                    onSave = { saves++ }
                )
            }
        }
    }

    private fun createButton() = composeTestRule.onNode(
        hasText(string(R.string.own_create).uppercase()) and hasClickAction()
    )

    private val answered = OwnExerciseForm(
        name = "Landmine twist",
        equipment = Equipment.BARBELL,
        primary = MuscleGroup.ABDOMINALS,
        measure = ExerciseMeasure.WEIGHT_AND_REPS
    )

    @Test
    fun itAsksItsFourQuestionsAndCannotBeSavedUntilTheyAreAnswered() {
        setScreen(OwnExerciseUiState(form = OwnExerciseForm(name = "Landmine twist")))

        composeTestRule.onNodeWithText(string(R.string.own_title_new)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.own_equipment_label)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.own_muscle_label)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.own_measure_label)).performScrollTo().assertIsDisplayed()
        createButton().assertIsNotEnabled()

        composeTestRule.onNodeWithText(string(R.string.own_measure_time)).performScrollTo().performClick()
        assertThat(measures).containsExactly(ExerciseMeasure.DURATION)
    }

    @Test
    fun onceAnsweredItCanBeCreated() {
        setScreen(OwnExerciseUiState(form = answered))

        createButton().assertIsEnabled().performClick()

        assertThat(saves).isEqualTo(1)
    }

    @Test
    fun aNameThatIsTakenSaysSoWhereTheNameIsTyped() {
        setScreen(OwnExerciseUiState(form = answered, nameIsTaken = true))

        composeTestRule.onNodeWithText(string(R.string.own_name_taken)).assertIsDisplayed()
        createButton().assertIsNotEnabled()
    }
}
