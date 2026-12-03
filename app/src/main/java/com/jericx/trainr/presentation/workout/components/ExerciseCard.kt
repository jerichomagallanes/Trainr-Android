package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.presentation.common.cautionText
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.scaledWithText
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.editing.restChoices
import com.jericx.trainr.presentation.editing.restText
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.toRoutineUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData

// One movement of the session: its name, what to watch, how long it rests, and
// the sets. Everything else about the movement (what it trains, how it is
// done, its video, its history) is a tap away on its own page, so the sets
// being logged are what this block is made of. A movement is done when all of
// its sets are ticked; there is no second tick for the whole of it.
@Composable
fun ExerciseCard(
    exercise: ExerciseUi,
    modifier: Modifier = Modifier,
    onSetChanged: (ExerciseSet) -> Unit = {},
    onAddSet: () -> Unit = {},
    onDeleteSet: (ExerciseSet) -> Unit = {},
    // The movement's own page.
    onOpen: () -> Unit = {},
    onRestChange: (Int) -> Unit = {},
    // Null when no alternative is offered: the day is a record, the movement
    // is done, or it was never one the plan can swap.
    onNeedAlternative: (() -> Unit)? = null,
    units: UnitSystem = UnitSystem.Default,
    isReadOnly: Boolean = false
) {
    val colors = MaterialTheme.trainrColors
    val howTo = stringResource(R.string.show_how_to_perform)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.small)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.brandStrong,
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = howTo, onClick = onOpen)
                    .heightIn(min = NAME_HEIGHT)
                    .padding(vertical = Spacing.small)
            )
            ExerciseMenu(
                name = exercise.name,
                onOpen = onOpen,
                onNeedAlternative = onNeedAlternative
            )
        }

        exercise.supersetLetter?.let { letter -> SupersetTag(letter = letter) }

        // What to watch stays in sight: it matters in the middle of a set, not
        // only on the movement's page.
        exercise.cautions.forEach { injury ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = colors.dangerInk,
                    modifier = Modifier.size(CAUTION_ICON.scaledWithText())
                )
                Text(
                    text = injury.cautionText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.dangerInk,
                    modifier = Modifier.padding(start = Spacing.extraSmall)
                )
            }
        }

        RestChip(
            seconds = exercise.restSeconds,
            onChoose = onRestChange,
            isReadOnly = isReadOnly
        )

        // Drawn even when empty: gating it on sets takes away the only Add set
        // button a live day has.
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
    }
}

@Composable
private fun ExerciseMenu(
    name: String,
    onOpen: () -> Unit,
    onNeedAlternative: (() -> Unit)?
) {
    val colors = MaterialTheme.trainrColors
    var isOpen by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.exercise_more_description, name),
                tint = colors.onSurface
            )
        }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            containerColor = colors.surfaceRaised,
            border = BorderStroke(1.dp, colors.raisedEdge)
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.show_how_to_perform), color = colors.onSurface) },
                onClick = {
                    isOpen = false
                    onOpen()
                }
            )
            onNeedAlternative?.let { alternative ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.need_an_alternative), color = colors.onSurface) },
                    onClick = {
                        isOpen = false
                        alternative()
                    }
                )
            }
        }
    }
}

// How long this movement rests between sets, said where the sets are and
// changed from there: the same choices, and the same stored rest, as the
// editor's row. On a record it only says.
@Composable
private fun RestChip(
    seconds: Int,
    onChoose: (Int) -> Unit,
    isReadOnly: Boolean
) {
    val colors = MaterialTheme.trainrColors
    var isChoosing by remember { mutableStateOf(false) }
    val value = restText(seconds)
    val label = stringResource(R.string.rest_chip_format, value)
    val description = stringResource(R.string.rest_change_description, value)

    Box {
        Row(
            modifier = Modifier
                .clip(MaterialTheme.shapes.medium)
                .background(colors.surfaceControl)
                .then(
                    if (isReadOnly) {
                        Modifier.clearAndSetSemantics { contentDescription = label }
                    } else {
                        Modifier
                            .clickable(role = Role.Button) { isChoosing = true }
                            .clearAndSetSemantics {
                                contentDescription = description
                                role = Role.Button
                                onClick {
                                    isChoosing = true
                                    true
                                }
                            }
                    }
                )
                .heightIn(min = CHIP_HEIGHT)
                .padding(horizontal = Spacing.tight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_schedule),
                contentDescription = null,
                tint = colors.onSurface,
                modifier = Modifier.size(CHIP_ICON.scaledWithText())
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                modifier = Modifier.padding(start = Spacing.extraSmall)
            )
        }

        DropdownMenu(
            expanded = isChoosing,
            onDismissRequest = { isChoosing = false },
            containerColor = colors.surfaceRaised,
            border = BorderStroke(1.dp, colors.raisedEdge)
        ) {
            restChoices(seconds).forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = restText(choice),
                            fontWeight = if (choice == seconds) FontWeight.SemiBold else null,
                            color = if (choice == seconds) colors.brandStrong else colors.onSurface
                        )
                    },
                    onClick = {
                        isChoosing = false
                        onChoose(choice)
                    }
                )
            }
        }
    }
}

private val NAME_HEIGHT = 48.dp
private val CHIP_HEIGHT = 36.dp
private val CHIP_ICON = 18.dp
private val CAUTION_ICON = 16.dp

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun ExerciseCardPreview() {
    TrainrTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.section),
            modifier = Modifier.padding(Spacing.screen)
        ) {
            SampleWorkoutData.dayFor(SampleWorkoutData.DEFAULT_DAY_NUMBER)
                .toRoutineUi(catalog = SampleWorkoutData.catalog).exercises.take(3).forEach { exercise ->
                    ExerciseCard(exercise = exercise, onNeedAlternative = {})
                }
        }
    }
}
