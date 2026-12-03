package com.jericx.trainr.presentation.editing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.domain.editing.DraftExercise
import com.jericx.trainr.domain.editing.Supersets
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.domain.editing.WorkoutFocus
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.core.TrainrTextField
import com.jericx.trainr.presentation.common.components.layout.TrainrScaffold
import com.jericx.trainr.presentation.common.components.typography.TrainrScreenTitle
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.scaledWithText
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.components.ExerciseSetTable
import com.jericx.trainr.presentation.workout.components.SupersetTag
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutDateFormatter

@Composable
fun WorkoutEditorScreen(
    state: WorkoutEditorUiState,
    onRename: (String) -> Unit = {},
    onAddExercises: () -> Unit = {},
    onReplace: (draftKey: Int) -> Unit = {},
    onRemove: (draftKey: Int) -> Unit = {},
    onMove: (from: Int, to: Int) -> Unit = { _, _ -> },
    onAddSet: (draftKey: Int) -> Unit = {},
    onRemoveSet: (draftKey: Int, setNumber: Int) -> Unit = { _, _ -> },
    onRetarget: (draftKey: Int, set: ExerciseSet) -> Unit = { _, _ -> },
    onRest: (draftKey: Int, seconds: Int) -> Unit = { _, _ -> },
    onPair: (draftKey: Int, withDraftKey: Int) -> Unit = { _, _ -> },
    onUnpair: (draftKey: Int) -> Unit = {},
    onOpenExercise: (exerciseKey: String) -> Unit = {},
    onSave: (fallbackTitle: String) -> Unit = {},
    onClose: () -> Unit = {}
) {
    val draft = state.draft
    val colors = MaterialTheme.trainrColors
    val locale = LocalLocale.current.platformLocale
    val suggestedTitle = state.focus.title()
    var askToDiscard by remember { mutableStateOf(false) }
    var isReordering by remember { mutableStateOf(false) }
    // The movement a superset is being made for, by its place in the editor:
    // held as a key so a rotation keeps the sheet on the same one.
    var pairingKey by rememberSaveable { mutableStateOf<Int?>(null) }
    val letters = Supersets.lettersOf(draft.exercises.map { it.exercise })

    // Nothing is saved until Save, so leaving with changes says so first. Back
    // and the close button are the same exit and ask the same question.
    val leave = { if (state.hasChanges) askToDiscard = true else onClose() }
    BackHandler(onBack = leave)

    if (askToDiscard) {
        DiscardChangesDialog(
            onDiscard = {
                askToDiscard = false
                onClose()
            },
            onKeepEditing = { askToDiscard = false }
        )
    }

    if (isReordering) {
        ReorderExercisesSheet(
            exercises = draft.exercises,
            onMove = onMove,
            onDismiss = { isReordering = false }
        )
    }

    draft.exercises.firstOrNull { it.key == pairingKey }?.let { pairing ->
        SupersetSheet(
            of = pairing,
            exercises = draft.exercises,
            onPick = { with ->
                pairingKey = null
                onPair(pairing.key, with)
            },
            onDismiss = { pairingKey = null }
        )
    }

    TrainrScaffold(
        onBackClick = leave,
        closeInsteadOfBack = true,
        bottomButton = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                // The reason the button is off, where the button is: a disabled
                // control that does not say why is a dead end.
                if (state.hasLoaded && draft.isMissingAnAmount) {
                    Text(
                        text = stringResource(R.string.editor_missing_amount),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.dangerInk
                    )
                }
                TrainrButton(
                    text = stringResource(R.string.save_workout),
                    onClick = { onSave(suggestedTitle) },
                    enabled = state.hasLoaded && draft.canBeSaved && !state.isSaving
                )
            }
        }
    ) { padding ->
        if (!state.hasLoaded) return@TrainrScaffold

        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_calendar_today),
                    contentDescription = null,
                    tint = colors.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.size(Spacing.small))
                Text(
                    text = WorkoutDateFormatter.formatFullDate(state.dateMillis, locale),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface
                )
            }

            TrainrScreenTitle(
                text = stringResource(
                    if (draft.isNew) R.string.editor_title_new else R.string.editor_title_edit
                ),
                modifier = Modifier.semantics { heading() }
            )

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
                Text(
                    text = stringResource(R.string.editor_name_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface
                )
                // The placeholder is the name it will be saved under if this is
                // left empty, so an empty field is an answer, not an error.
                TrainrTextField(
                    value = draft.title,
                    onValueChange = onRename,
                    placeholder = suggestedTitle
                )
            }

            if (draft.exercises.isEmpty()) {
                Text(
                    text = stringResource(R.string.editor_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceMuted
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_schedule),
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(Spacing.extraSmall))
                    Text(
                        text = pluralStringResource(R.plurals.minutes, state.minutes, state.minutes) +
                            SEPARATOR + pluralStringResource(
                                R.plurals.exercises_count,
                                draft.exercises.size,
                                draft.exercises.size
                            ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface
                    )
                }
            }

            draft.exercises.forEachIndexed { index, exercise ->
                androidx.compose.runtime.key(exercise.key) {
                    EditorExerciseCard(
                        position = index + 1,
                        draft = exercise,
                        units = state.units,
                        canReorder = draft.exercises.size > 1,
                        supersetLetter = letters[index],
                        onOpen = { onOpenExercise(exercise.exercise.exerciseKey) },
                        onReplace = { onReplace(exercise.key) },
                        onReorder = { isReordering = true },
                        onRemove = { onRemove(exercise.key) },
                        onAddSet = { onAddSet(exercise.key) },
                        onRemoveSet = { onRemoveSet(exercise.key, it.setNumber) },
                        onRetarget = { onRetarget(exercise.key, it) },
                        onRest = { onRest(exercise.key, it) },
                        onPair = { pairingKey = exercise.key },
                        onUnpair = { onUnpair(exercise.key) }
                    )
                }
            }

            if (draft.canTakeAnotherExercise) {
                TrainrButton(
                    text = stringResource(R.string.editor_add_exercise),
                    onClick = onAddExercises,
                    isPrimary = false
                )
            } else {
                Text(
                    text = stringResource(R.string.editor_full, WorkoutDraft.MAX_EXERCISES),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted
                )
            }
        }
    }
}

@Composable
private fun EditorExerciseCard(
    position: Int,
    draft: DraftExercise,
    units: UnitSystem,
    canReorder: Boolean,
    supersetLetter: Int?,
    onOpen: () -> Unit,
    onReplace: () -> Unit,
    onReorder: () -> Unit,
    onRemove: () -> Unit,
    onAddSet: () -> Unit,
    onRemoveSet: (ExerciseSet) -> Unit,
    onRetarget: (ExerciseSet) -> Unit,
    onRest: (Int) -> Unit,
    onPair: () -> Unit,
    onUnpair: () -> Unit
) {
    val colors = MaterialTheme.trainrColors
    val exercise = draft.exercise
    var showMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, colors.cardEdge, MaterialTheme.shapes.medium)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.tight, end = Spacing.extraSmall, top = Spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badge = POSITION_BADGE.scaledWithText()
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = badge, minHeight = badge)
                    .background(colors.surfaceEmphasis, CircleShape)
                    .padding(horizontal = Spacing.extraSmall),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = position.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceEmphasis
                )
            }

            // The name is the way into how the movement is done and what was
            // lifted last time, so it reads as the link it is.
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleSmall,
                color = colors.brandStrong,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.small)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.editor_open_exercise),
                        onClick = onOpen
                    )
            )

            Box {
                Icon(
                    painter = painterResource(R.drawable.ic_more_horiz),
                    contentDescription = stringResource(
                        R.string.editor_exercise_options,
                        exercise.name
                    ),
                    tint = colors.onSurface,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { showMenu = true }
                        .padding(Spacing.tight)
                        .size(24.dp)
                )
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = colors.surfaceRaised,
                    border = BorderStroke(1.dp, colors.raisedEdge)
                ) {
                    // A movement with a set already logged stays where it is,
                    // so the two actions that would take it away are not offered.
                    if (!draft.isLocked) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_replace)) },
                            onClick = {
                                showMenu = false
                                onReplace()
                            }
                        )
                    }
                    if (canReorder) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_reorder)) },
                            onClick = {
                                showMenu = false
                                onReorder()
                            }
                        )
                        // One or the other: a movement is in a superset or it
                        // is not, and the menu offers the way out of whichever.
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (supersetLetter == null) {
                                            R.string.editor_superset_add
                                        } else {
                                            R.string.editor_superset_remove
                                        }
                                    )
                                )
                            },
                            onClick = {
                                showMenu = false
                                if (supersetLetter == null) onPair() else onUnpair()
                            }
                        )
                    }
                    if (!draft.isLocked) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.editor_remove),
                                    color = colors.dangerInk
                                )
                            },
                            onClick = {
                                showMenu = false
                                onRemove()
                            }
                        )
                    }
                    if (draft.isLocked && !canReorder) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_logged_stays)) },
                            enabled = false,
                            onClick = {}
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            color = colors.cardRule,
            modifier = Modifier.padding(top = Spacing.small)
        )

        Column(
            modifier = Modifier.padding(
                start = Spacing.tight,
                end = Spacing.tight,
                top = Spacing.card,
                bottom = Spacing.card
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.small)
        ) {
            if (supersetLetter != null) {
                SupersetTag(letter = supersetLetter)
            }

            ExerciseSetTable(
                measure = exercise.measure,
                sets = exercise.sets,
                onSetChanged = onRetarget,
                onAddSet = onAddSet,
                onDeleteSet = onRemoveSet,
                units = units,
                isPlanning = true,
                canAddSet = exercise.sets.size < WorkoutDraft.MAX_SETS
            )

            RestChoiceRow(seconds = exercise.restTime ?: 0, onChoose = onRest)

            if (draft.isLocked) {
                Text(
                    text = stringResource(R.string.editor_logged_stays),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted
                )
            }
        }
    }
}

@Composable
private fun DiscardChangesDialog(onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(text = stringResource(R.string.editor_discard_title)) },
        text = { Text(text = stringResource(R.string.editor_discard_message)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(
                    text = stringResource(R.string.editor_discard_confirm),
                    color = MaterialTheme.trainrColors.dangerInk
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(
                    text = stringResource(R.string.editor_keep_editing),
                    color = MaterialTheme.trainrColors.onSurface
                )
            }
        }
    )
}

// The name a workout is saved under when nobody typed one: what it trains
// most, in the words people use for their own.
@Composable
internal fun List<WorkoutFocus>.title(): String {
    val names = map { stringResource(it.labelRes()) }
    return when (names.size) {
        0 -> stringResource(R.string.workout_default_title)
        1 -> names.single()
        else -> stringResource(R.string.join_and_format, names[0], names[1])
    }
}

private fun WorkoutFocus.labelRes(): Int = when (this) {
    WorkoutFocus.CHEST -> R.string.focus_chest
    WorkoutFocus.BACK -> R.string.focus_back
    WorkoutFocus.SHOULDERS -> R.string.focus_shoulders
    WorkoutFocus.ARMS -> R.string.focus_arms
    WorkoutFocus.CORE -> R.string.focus_core
    WorkoutFocus.LEGS -> R.string.focus_legs
    WorkoutFocus.CARDIO -> R.string.focus_cardio
    WorkoutFocus.FULL_BODY -> R.string.focus_full_body
}

private const val SEPARATOR = "  ·  "
private val POSITION_BADGE = 20.dp

@Preview(showBackground = true, heightDp = 1100)
@Composable
private fun WorkoutEditorScreenPreview() {
    val day = SampleWorkoutData.weekOne.workoutDays.first()
    TrainrTheme {
        WorkoutEditorScreen(
            state = WorkoutEditorUiState(
                hasLoaded = true,
                draft = WorkoutDraft.of(day),
                dateMillis = SampleWorkoutData.weekStartMillis,
                focus = listOf(WorkoutFocus.CHEST, WorkoutFocus.ARMS),
                minutes = 42
            )
        )
    }
}
