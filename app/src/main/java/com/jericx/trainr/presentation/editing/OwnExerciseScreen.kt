package com.jericx.trainr.presentation.editing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.EquipmentChoices
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.asDisplayText
import com.jericx.trainr.presentation.common.components.core.EquipmentChoiceChip
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.core.TrainrFieldError
import com.jericx.trainr.presentation.common.components.core.TrainrTextField
import com.jericx.trainr.presentation.common.components.core.TrainrToggleChip
import com.jericx.trainr.presentation.common.components.core.dismissesKeyboardOnTap
import com.jericx.trainr.presentation.common.components.layout.TrainrScaffold
import com.jericx.trainr.presentation.common.components.typography.TrainrScreenTitle
import com.jericx.trainr.presentation.common.getLocalizedName
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors

// Four questions and nothing else: what it is called, what it needs, what it
// trains, and how a set of it is counted. Each is asked the way the app
// already asks it elsewhere, so nothing here has to be learned.
@Composable
fun OwnExerciseScreen(
    state: OwnExerciseUiState,
    onName: (String) -> Unit = {},
    onEquipment: (Equipment) -> Unit = {},
    onMuscle: (MuscleGroup) -> Unit = {},
    onMeasure: (ExerciseMeasure) -> Unit = {},
    onSave: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val colors = MaterialTheme.trainrColors
    val form = state.form

    TrainrScaffold(
        onBackClick = onBack,
        bottomButton = {
            TrainrButton(
                text = stringResource(if (state.isEditing) R.string.own_save else R.string.own_create),
                onClick = onSave,
                enabled = state.canBeSaved
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .dismissesKeyboardOnTap()
                .padding(horizontal = Spacing.screen, vertical = Spacing.medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium)
        ) {
            TrainrScreenTitle(
                text = stringResource(if (state.isEditing) R.string.own_title_edit else R.string.own_title_new),
                modifier = Modifier.semantics { heading() }
            )

            Question(label = stringResource(R.string.own_name_label)) {
                TrainrTextField(
                    value = form.name,
                    onValueChange = onName,
                    placeholder = stringResource(R.string.own_name_placeholder)
                )
                TrainrFieldError(
                    message = stringResource(R.string.own_name_taken).takeIf { state.nameIsTaken }
                )
            }

            Question(label = stringResource(R.string.own_equipment_label)) {
                EquipmentChoices.chunked(COLUMNS).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                        pair.forEach { equipment ->
                            EquipmentChoiceChip(
                                equipment = equipment,
                                label = equipment.getLocalizedName(),
                                selected = equipment == form.equipment,
                                onClick = { onEquipment(equipment) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size < COLUMNS) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            Question(label = stringResource(R.string.own_muscle_label)) {
                MuscleSections.forEach { (heading, muscles) ->
                    Text(
                        text = stringResource(heading),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceMuted
                    )
                    muscles.chunked(COLUMNS).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                            pair.forEach { muscle ->
                                TrainrToggleChip(
                                    text = muscle.asDisplayText(),
                                    selected = muscle == form.primary,
                                    onClick = { onMuscle(muscle) },
                                    modifier = Modifier.weight(1f),
                                    height = ComponentHeight.Medium,
                                    horizontalPadding = Spacing.tight
                                )
                            }
                            if (pair.size < COLUMNS) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Question(label = stringResource(R.string.own_measure_label)) {
                MEASURES.forEach { (measure, label) ->
                    TrainrToggleChip(
                        text = stringResource(label),
                        selected = measure == form.measure,
                        onClick = { onMeasure(measure) },
                        height = ComponentHeight.Medium,
                        horizontalPadding = Spacing.tight,
                        enabled = !state.measureIsLocked
                    )
                }
                // Said only once it is known: a workout has it, so the sets
                // already written, and anything logged, are in this shape.
                if (state.isInWorkouts == true) {
                    Text(
                        text = stringResource(R.string.own_measure_locked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun Question(label: String, answer: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.trainrColors.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        answer()
    }
}

private val MEASURES = listOf(
    ExerciseMeasure.WEIGHT_AND_REPS to R.string.own_measure_weight,
    ExerciseMeasure.REPS to R.string.own_measure_reps,
    ExerciseMeasure.DURATION to R.string.own_measure_time
)

@Preview(showBackground = true, heightDp = 1400)
@Composable
private fun OwnExerciseScreenPreview() {
    TrainrTheme {
        OwnExerciseScreen(
            state = OwnExerciseUiState(
                form = OwnExerciseForm(
                    name = "Landmine press",
                    equipment = Equipment.BARBELL,
                    primary = MuscleGroup.SHOULDERS,
                    measure = ExerciseMeasure.WEIGHT_AND_REPS
                )
            )
        )
    }
}
