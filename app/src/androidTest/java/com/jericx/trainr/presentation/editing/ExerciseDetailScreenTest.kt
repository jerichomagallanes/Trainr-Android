package com.jericx.trainr.presentation.editing

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.editing.ExerciseRecords
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.PerformedSet
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExerciseDetailScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) =
        composeTestRule.activity.getString(id, *args)

    private val bench = ExerciseDetailUiState(
        hasLoaded = true,
        name = "Bench Press (Barbell)",
        measure = ExerciseMeasure.WEIGHT_AND_REPS,
        primary = MuscleGroup.CHEST,
        secondary = listOf(MuscleGroup.TRICEPS),
        summary = "The barbell press.",
        steps = listOf("Lie on the bench.", "Press the bar up.")
    )

    private var accepted = 0
    private var deleted = 0
    private var edited = 0

    private fun setScreen(
        state: ExerciseDetailUiState,
        offer: ExerciseOffer? = null,
        allowsChanges: Boolean = true
    ) {
        composeTestRule.setContent {
            TrainrTheme {
                ExerciseDetailScreen(
                    state = state,
                    offer = offer,
                    onAccept = { accepted++ },
                    onEdit = { edited++ },
                    onDelete = { deleted++ },
                    allowsChanges = allowsChanges
                )
            }
        }
    }

    @Test
    fun itOpensOnHowTheMovementIsDone() {
        setScreen(bench)

        composeTestRule.onNodeWithText("BENCH PRESS (BARBELL)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Lie on the bench.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Press the bar up.").assertIsDisplayed()
    }

    @Test
    fun aMovementNeverTrainedSaysItsHistoryStartsOnceItIs() {
        setScreen(bench)

        composeTestRule.onNodeWithText(string(R.string.exercise_tab_history)).performClick()

        composeTestRule.onNodeWithText(string(R.string.exercise_no_history)).assertIsDisplayed()
    }

    @Test
    fun historyShowsTheRecordsAndEverySessionBehindThem() {
        val sets = listOf(PerformedSet(1, reps = 8, weightKg = 60f), PerformedSet(2, reps = 6, weightKg = 60f))
        setScreen(
            bench.copy(
                sessions = listOf(LoggedSessionUi(dayId = 1, title = "Push", dateMillis = 0L, sets = sets)),
                records = ExerciseRecords(
                    heaviest = sets[0], strongest = sets[0], estimatedOneRepMaxKg = 76f, biggest = sets[0]
                )
            )
        )

        composeTestRule.onNodeWithText(string(R.string.exercise_tab_history)).performClick()

        composeTestRule.onNodeWithText(string(R.string.exercise_records)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.record_heaviest)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.record_one_rep_max)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Push").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("60 kg × 6").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun openedFromThePickerItOffersToAddTheMovement() {
        setScreen(bench, offer = ExerciseOffer.ADD)

        composeTestRule.onNodeWithText(string(R.string.exercise_add_to_workout).uppercase()).performClick()

        assertThat(accepted).isEqualTo(1)
    }

    @Test
    fun openedWhileReplacingItOffersToUseTheMovementInstead() {
        setScreen(bench, offer = ExerciseOffer.REPLACE)

        composeTestRule.onNodeWithText(string(R.string.exercise_use_instead).uppercase())
            .assertIsDisplayed()
    }

    // On a movement already in the workout there is nothing to add.
    @Test
    fun openedOnlyToReadItOffersNothing() {
        setScreen(bench)

        composeTestRule
            .onAllNodesWithText(string(R.string.exercise_add_to_workout).uppercase())
            .assertCountEquals(0)
        composeTestRule
            .onAllNodesWithText(string(R.string.exercise_use_instead).uppercase())
            .assertCountEquals(0)
    }

    // There is no how-to to switch to on a movement the client made, so there
    // is no switch: the page is what they have done with it.
    @Test
    fun aMovementOfTheirOwnShowsItsHistoryAndNoHowTo() {
        setScreen(bench.copy(isOwn = true, name = "Landmine twist", steps = emptyList(), summary = ""))

        composeTestRule.onNodeWithText(string(R.string.own_no_how_to)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.exercise_no_history)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.exercise_tab_how_to)).assertDoesNotExist()
    }

    @Test
    fun deletingAMovementOfTheirOwnAsksFirst() {
        setScreen(bench.copy(isOwn = true, canChange = true, name = "Landmine twist", steps = emptyList()))

        composeTestRule.onNodeWithText(string(R.string.own_delete)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(string(R.string.own_delete_title, "Landmine twist"))
            .assertIsDisplayed()
        assertThat(deleted).isEqualTo(0)

        composeTestRule.onAllNodesWithText(string(R.string.own_delete))[1].performClick()
        assertThat(deleted).isEqualTo(1)
    }

    // Still on their list, it is still theirs to change.
    @Test
    fun aMovementOfTheirOwnCanBeChangedFromItsPage() {
        setScreen(bench.copy(isOwn = true, canChange = true, name = "Landmine twist", steps = emptyList()))

        composeTestRule.onNodeWithText(string(R.string.own_edit).uppercase()).performScrollTo().performClick()

        assertThat(edited).isEqualTo(1)
    }

    // Deleted, it is only its history: there is nothing left to change or
    // take off a list it is no longer on.
    @Test
    fun aMovementOfTheirOwnTheyHaveDeletedIsOnlyItsHistory() {
        setScreen(bench.copy(isOwn = true, canChange = false, name = "Landmine twist", steps = emptyList()))

        composeTestRule.onNodeWithText(string(R.string.own_no_how_to)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.own_edit).uppercase()).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.own_delete)).assertDoesNotExist()
    }

    // Opened from a workout, the page is there to read: changing one of their
    // own movements is the editor's to offer.
    @Test
    fun openedFromAWorkoutTheirOwnMovementIsOnlyToRead() {
        setScreen(
            bench.copy(isOwn = true, canChange = true, name = "Landmine twist", steps = emptyList()),
            allowsChanges = false
        )

        composeTestRule.onNodeWithText(string(R.string.own_no_how_to)).assertIsDisplayed()
        composeTestRule.onNodeWithText(string(R.string.own_edit).uppercase()).assertDoesNotExist()
        composeTestRule.onNodeWithText(string(R.string.own_delete)).assertDoesNotExist()
    }

    @Test
    fun aMovementThatShipsWithTheAppCannotBeDeleted() {
        setScreen(bench)

        composeTestRule.onNodeWithText(string(R.string.own_delete)).assertDoesNotExist()
    }
}
