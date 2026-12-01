package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.scaledWithText
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.toRoutineUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.jericx.trainr.presentation.common.cautionText

@Composable
fun ExerciseCard(
    exercise: ExerciseUi,
    onToggleCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    onSetChanged: (ExerciseSet) -> Unit = {},
    onAddSet: () -> Unit = {},
    onDeleteSet: (ExerciseSet) -> Unit = {},
    units: UnitSystem = UnitSystem.Default,
    isReadOnly: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val colors = MaterialTheme.trainrColors
    val accentInk = if (exercise.isCompleted) colors.statusDoneInk else colors.onSurface
    val accentOutline = if (exercise.isCompleted) colors.statusDoneEdge else colors.cardEdge
    val accentDivider = if (exercise.isCompleted) colors.statusDoneEdge else colors.cardRule
    val accentFill = if (exercise.isCompleted) colors.statusDone else colors.surfaceEmphasis
    val onAccentFill = if (exercise.isCompleted) colors.onStatus else colors.onSurfaceEmphasis

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, accentOutline, MaterialTheme.shapes.medium)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.tight, end = Spacing.tight, top = Spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badge = POSITION_BADGE.scaledWithText()
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = badge, minHeight = badge)
                    .background(accentFill, CircleShape)
                    .padding(horizontal = Spacing.extraSmall),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = exercise.position.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = onAccentFill
                )
            }

            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleSmall,
                color = accentInk,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.small)
            )

            Icon(
                painter = painterResource(
                    if (exercise.isCompleted) R.drawable.ic_check_box
                    else R.drawable.ic_check_box_blank
                ),
                contentDescription = stringResource(
                    when {
                        !isReadOnly -> R.string.exercise_complete
                        exercise.isCompleted -> R.string.completed
                        else -> R.string.not_completed
                    }
                ),
                tint = if (exercise.isCompleted) colors.statusDoneInk else colors.outlineControl,
                modifier = Modifier
                    .size(EXERCISE_CHECK.scaledWithText())
                    .then(
                        if (isReadOnly) {
                            Modifier
                        } else {
                            Modifier.toggleable(
                                value = exercise.isCompleted,
                                role = Role.Checkbox,
                                onValueChange = { onToggleCompleted() }
                            )
                        }
                    )
            )
        }

        HorizontalDivider(
            color = accentDivider,
            modifier = Modifier.padding(top = Spacing.card)
        )

        Column(
            modifier = Modifier.padding(
                start = Spacing.tight,
                end = Spacing.tight,
                top = Spacing.card,
                bottom = Spacing.screen
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.screen)
        ) {
            // The muscles belong to the movement's name, not to the coaching
            // note under it, so the pair sits closer than the card's rhythm.
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
                exercise.supersetLetter?.let { letter ->
                    SupersetTag(
                        letter = letter,
                        modifier = Modifier.padding(bottom = Spacing.extraSmall)
                    )
                }

                if (exercise.primaryMuscle.isNotBlank()) {
                    Text(
                        text = buildAnnotatedString {
                            append(stringResource(R.string.muscle_primary_label) + ": ")
                            withStyle(
                                SpanStyle(color = accentInk, fontWeight = FontWeight.Medium)
                            ) {
                                append(exercise.primaryMuscle)
                            }
                            if (exercise.secondaryMuscles.isNotEmpty()) {
                                append(MUSCLE_SEPARATOR)
                                append(stringResource(R.string.muscle_secondary_label) + ": ")
                                append(exercise.secondaryMuscles.joinToString(", "))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted
                    )
                }

                if (exercise.description.isNotBlank()) {
                    Text(
                        text = exercise.description,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 18.sp),
                        color = colors.onSurface
                    )
                }

                if (exercise.cautions.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.caution_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.dangerInk
                    )
                    exercise.cautions.forEach { injury ->
                        Text(
                            text = injury.cautionText(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.dangerInk
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_schedule),
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.minutes,
                        exercise.minutes,
                        exercise.minutes
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(start = Spacing.extraSmall)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                // Drawn even when empty: gating it on sets takes away the only
                // Add set button a live day has.
                ExerciseSetTable(
                    measure = exercise.measure,
                    sets = exercise.sets,
                    onSetChanged = onSetChanged,
                    onAddSet = onAddSet,
                    onDeleteSet = onDeleteSet,
                    previousSets = exercise.previousSets,
                    units = units,
                    isReadOnly = isReadOnly
                )

                if (exercise.isEstimated) {
                    Text(
                        text = stringResource(R.string.estimated_weight_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted
                    )
                }
            }

            content()
        }
    }
}

private const val MUSCLE_SEPARATOR = "  \u00b7  "

private val POSITION_BADGE = 20.dp
private val EXERCISE_CHECK = 30.dp

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun ExerciseCardPreview() {
    TrainrTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.section),
            modifier = Modifier.padding(Spacing.screen)
        ) {
            SampleWorkoutData.dayFor(SampleWorkoutData.DEFAULT_DAY_NUMBER)
                .toRoutineUi(catalog = SampleWorkoutData.catalog).exercises.take(3).forEach { exercise ->
                ExerciseCard(exercise = exercise, onToggleCompleted = {})
            }
        }
    }
}
