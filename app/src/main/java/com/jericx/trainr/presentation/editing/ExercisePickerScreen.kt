package com.jericx.trainr.presentation.editing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.asDisplayText
import com.jericx.trainr.presentation.common.components.core.EquipmentDisc
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.core.TrainrQuietButton
import com.jericx.trainr.presentation.common.components.core.TrainrTextField
import com.jericx.trainr.presentation.common.components.layout.TrainrTopBar
import com.jericx.trainr.presentation.common.components.typography.TrainrScreenTitle
import com.jericx.trainr.presentation.common.getLocalizedName
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors

@Composable
fun ExercisePickerScreen(
    state: ExercisePickerUiState,
    onSearch: (String) -> Unit = {},
    onFilter: (Set<Equipment>, Set<MuscleGroup>) -> Unit = { _, _ -> },
    countFor: (Set<Equipment>, Set<MuscleGroup>) -> Int = { _, _ -> 0 },
    onToggle: (exerciseKey: String) -> Unit = {},
    onReplaceWith: (exerciseKey: String) -> Unit = {},
    onOpenExercise: (exerciseKey: String) -> Unit = {},
    onCreateOwn: (name: String) -> Unit = {},
    onAddSelected: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val colors = MaterialTheme.trainrColors
    var showEquipment by remember { mutableStateOf(false) }
    var showMuscles by remember { mutableStateOf(false) }

    if (showEquipment) {
        EquipmentFilterSheet(
            chosen = state.equipment,
            countFor = { countFor(it, state.muscles) },
            onApply = {
                showEquipment = false
                onFilter(it, state.muscles)
            },
            onDismiss = { showEquipment = false }
        )
    }

    if (showMuscles) {
        MuscleFilterSheet(
            chosen = state.muscles,
            countFor = { countFor(state.equipment, it) },
            onApply = {
                showMuscles = false
                onFilter(state.equipment, it)
            },
            onDismiss = { showMuscles = false }
        )
    }

    // One tap on a row does the one thing the screen was opened for: it ticks
    // a movement to add, or it is the replacement.
    val onPick: (PickerExercise) -> Unit = { exercise ->
        if (state.isReplacing) onReplaceWith(exercise.key) else onToggle(exercise.key)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        TrainrTopBar(onBackClick = onBack)

        Column(
            modifier = Modifier.padding(horizontal = Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            TrainrScreenTitle(
                text = stringResource(
                    if (state.isReplacing) R.string.picker_title_replace else R.string.picker_title_add
                ),
                modifier = Modifier.semantics { heading() }
            )
            TrainrTextField(
                value = state.query,
                onValueChange = onSearch,
                placeholder = stringResource(R.string.picker_search)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                FilterButton(
                    label = state.equipment.equipmentLabel(),
                    isActive = state.equipment.isNotEmpty(),
                    onClick = { showEquipment = true },
                    modifier = Modifier.weight(1f)
                )
                FilterButton(
                    label = state.muscles.muscleLabel(),
                    isActive = state.muscles.isNotEmpty(),
                    onClick = { showMuscles = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (!state.hasLoaded) {
            Box(modifier = Modifier.weight(1f))
        } else LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(top = Spacing.small, bottom = Spacing.large)
        ) {
            // First in the list, so it is the next thing seen by someone whose
            // search has just come back empty, and it takes what they typed
            // with it: that is nearly always the name they wanted.
            item(key = "create") {
                TrainrQuietButton(
                    text = stringResource(R.string.picker_create_own),
                    onClick = { onCreateOwn(state.query.trim()) },
                    modifier = Modifier.padding(horizontal = Spacing.screen)
                )
            }
            if (!state.isNarrowed && state.suggested.isNotEmpty()) {
                item(key = "suggested") { SectionHeading(stringResource(R.string.picker_suggested)) }
                items(state.suggested, key = { "suggested:${it.key}" }) { exercise ->
                    ExerciseRow(exercise, state.isReplacing, { onPick(exercise) }, onOpenExercise)
                }
            }
            if (!state.isNarrowed && state.recent.isNotEmpty()) {
                item(key = "recent") { SectionHeading(stringResource(R.string.picker_recent)) }
                items(state.recent, key = { "recent:${it.key}" }) { exercise ->
                    ExerciseRow(exercise, state.isReplacing, { onPick(exercise) }, onOpenExercise)
                }
            }
            if (!state.isNarrowed && state.yours.isNotEmpty()) {
                item(key = "yours") { SectionHeading(stringResource(R.string.picker_yours)) }
                items(state.yours, key = { "yours:${it.key}" }) { exercise ->
                    ExerciseRow(exercise, state.isReplacing, { onPick(exercise) }, onOpenExercise)
                }
            }
            item(key = "all") {
                SectionHeading(
                    if (state.isNarrowed) {
                        pluralStringResource(
                            R.plurals.picker_results,
                            state.results.size,
                            state.results.size
                        )
                    } else {
                        stringResource(R.string.picker_all)
                    }
                )
            }
            if (state.results.isEmpty()) {
                item(key = "none") {
                    Text(
                        text = stringResource(R.string.picker_nothing_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.medium)
                    )
                }
            }
            items(state.results, key = { it.key }) { exercise ->
                ExerciseRow(exercise, state.isReplacing, { onPick(exercise) }, onOpenExercise)
            }
        }

        // Replacing ends on the tap, so only adding has anything to confirm.
        if (!state.isReplacing) {
            HorizontalDivider(color = colors.raisedEdge)
            TrainrButton(
                text = if (state.selected.isEmpty()) {
                    stringResource(R.string.picker_add_none)
                } else {
                    pluralStringResource(
                        R.plurals.picker_add_count,
                        state.selected.size,
                        state.selected.size
                    )
                },
                onClick = onAddSelected,
                enabled = state.selected.isNotEmpty(),
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.screen, vertical = Spacing.medium)
            )
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.trainrColors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screen)
            .padding(top = Spacing.medium, bottom = Spacing.extraSmall)
            .semantics { heading() }
    )
}

// Filled once it is narrowing the list, the way a chosen chip is everywhere
// else in the app, so a filter left on is never mistaken for one that is off.
@Composable
private fun FilterButton(
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.trainrColors
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (isActive) colors.onSurfaceSelected else colors.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (isActive) colors.surfaceSelected else colors.surfaceCard)
            .border(1.dp, colors.outlineControl, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = ComponentHeight.Field)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = Spacing.tight)
    )
}

@Composable
private fun ExerciseRow(
    exercise: PickerExercise,
    isReplacing: Boolean,
    onPick: () -> Unit,
    onOpenExercise: (String) -> Unit
) {
    val colors = MaterialTheme.trainrColors
    // A movement already in the workout cannot be in it twice. It stays in the
    // list, greyed and labelled, because vanishing would read as missing.
    val available = !exercise.isInWorkout

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = available, role = Role.Button, onClick = onPick)
            .semantics { if (!isReplacing) selected = exercise.isSelected }
            .padding(start = Spacing.screen, end = Spacing.small)
            .heightIn(min = ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EquipmentDisc(
            equipment = exercise.equipment,
            size = DISC,
            iconSize = DISC_ICON,
            modifier = Modifier.alpha(if (available) 1f else UNAVAILABLE_ALPHA)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Spacing.tight)
                .alpha(if (available) 1f else UNAVAILABLE_ALPHA)
        ) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Text(
                text = when {
                    !available -> stringResource(R.string.picker_in_workout)
                    exercise.isOwn -> stringResource(
                        R.string.own_tag_and_muscle_format,
                        stringResource(R.string.own_tag),
                        exercise.primary.asDisplayText()
                    )
                    else -> exercise.primary.asDisplayText()
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted
            )
        }

        if (!isReplacing && available) {
            Icon(
                painter = painterResource(
                    if (exercise.isSelected) R.drawable.ic_check_box else R.drawable.ic_check_box_blank
                ),
                contentDescription = null,
                tint = if (exercise.isSelected) colors.statusDoneInk else colors.outlineControl,
                modifier = Modifier.size(CHECK)
            )
        }

        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = stringResource(R.string.picker_about_exercise, exercise.name),
            tint = colors.onSurfaceMuted,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button) { onOpenExercise(exercise.key) }
                .padding(Spacing.tight)
                .size(24.dp)
        )
    }
}

@Composable
private fun Set<Equipment>.equipmentLabel(): String = when (size) {
    0 -> stringResource(R.string.picker_all_equipment)
    1 -> single().getLocalizedName()
    else -> pluralStringResource(R.plurals.picker_equipment_chosen, size, size)
}

@Composable
private fun Set<MuscleGroup>.muscleLabel(): String = when (size) {
    0 -> stringResource(R.string.picker_all_muscles)
    1 -> single().asDisplayText()
    else -> pluralStringResource(R.plurals.picker_muscles_chosen, size, size)
}

private val ROW_HEIGHT = 64.dp
private val DISC = 44.dp
private val DISC_ICON = 28.dp
private val CHECK = 24.dp
private const val UNAVAILABLE_ALPHA = 0.45f

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun ExercisePickerScreenPreview() {
    val rows = listOf(
        PickerExercise("barbell_bench_press", "Bench Press (Barbell)", MuscleGroup.CHEST, Equipment.BARBELL, isSelected = true),
        PickerExercise("push_up", "Push Up", MuscleGroup.CHEST, Equipment.NONE, isInWorkout = true),
        PickerExercise("plank", "Plank", MuscleGroup.ABDOMINALS, Equipment.NONE)
    )
    TrainrTheme {
        Box {
            ExercisePickerScreen(
                state = ExercisePickerUiState(
                    hasLoaded = true,
                    recent = rows.take(1),
                    results = rows,
                    selected = listOf("barbell_bench_press")
                )
            )
        }
    }
}
