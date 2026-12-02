package com.jericx.trainr.presentation.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.intent.DirectReason
import com.jericx.trainr.presentation.common.DayChangeEffect
import com.jericx.trainr.presentation.common.components.core.TrainrOptionRow
import com.jericx.trainr.presentation.common.components.core.dismissesKeyboardOnTap
import com.jericx.trainr.presentation.common.components.layout.TrainrTopBar
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.unstuck.AdjustTodaySheet
import com.jericx.trainr.presentation.unstuck.joinAnd
import com.jericx.trainr.presentation.unstuck.labelRes
import com.jericx.trainr.presentation.workout.components.AskToNotifyOnFirstCountdown
import com.jericx.trainr.presentation.workout.components.ExerciseCard
import com.jericx.trainr.presentation.workout.components.RestBar
import com.jericx.trainr.presentation.workout.components.WorkoutStats
import com.jericx.trainr.presentation.workout.components.rememberTimerAlert
import com.jericx.trainr.presentation.workout.model.AdjustedBannerUi

@Composable
fun RoutineDetailRoute(
    onBackClick: () -> Unit = {},
    onDayCompleted: (dayNumber: Int, weekNumber: Int) -> Unit = { _, _ -> },
    onWeekCompleted: (dayNumber: Int, weekNumber: Int) -> Unit = { _, _ -> },
    onSessionSaved: (SessionSavedEvent) -> Unit = {},
    onAdjust: (DirectReason, Long?) -> Unit = { _, _ -> },
    // A movement's own page, by its catalog key.
    onOpenExercise: (String) -> Unit = {},
    finishEarlyRequested: Boolean = false,
    onFinishEarlyHandled: () -> Unit = {},
    howToRequested: String? = null,
    onHowToHandled: () -> Unit = {},
    guideRequested: Boolean = false,
    onGuideHandled: () -> Unit = {},
    viewModel: RoutineDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Returning from an adjustment brings back a different day, and a day left
    // open can outlive its own week, so the stored day and its date are read
    // again whenever this route is resumed or the date changes under it.
    DayChangeEffect { viewModel.refresh() }

    LaunchedEffect(viewModel) {
        viewModel.savedEvents.collect { onSessionSaved(it) }
    }

    LaunchedEffect(viewModel) {
        viewModel.exerciseRequests.collect { onOpenExercise(it) }
    }

    val timerAlert = rememberTimerAlert()
    // The bar leaves the bottom of the screen without a word, so the end of a
    // rest is said as well as felt.
    val view = LocalView.current
    val restOver = stringResource(R.string.rest_over)
    // Only while the app is in front: out of sight, the notification on the
    // lock screen is what says it, and the phone rings once rather than twice.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, timerAlert, lifecycle) {
        viewModel.restFinished.collect {
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@collect
            timerAlert()
            view.announceForAccessibility(restOver)
        }
    }
    AskToNotifyOnFirstCountdown(isCountingDown = state.rest != null)

    // Asked from elsewhere to stop for today: the same question Finish asks.
    LaunchedEffect(finishEarlyRequested, state.isLoaded) {
        if (!finishEarlyRequested || !state.isLoaded) return@LaunchedEffect
        onFinishEarlyHandled()
        viewModel.askToFinish()
    }

    // Waits for the stored day: the exercise to open is found in it, and the
    // request can arrive before the read that comes back with the route.
    LaunchedEffect(howToRequested, state.isLoaded) {
        val key = howToRequested ?: return@LaunchedEffect
        if (!state.isLoaded) return@LaunchedEffect
        onHowToHandled()
        viewModel.showHowToFor(key)
    }

    LaunchedEffect(guideRequested) {
        if (!guideRequested) return@LaunchedEffect
        onGuideHandled()
        viewModel.openExercisePicker()
    }

    RoutineDetailScreen(
        state = state,
        onBackClick = onBackClick,
        onOpenAdjustSheet = viewModel::openAdjustSheet,
        onDismissAdjustSheet = viewModel::dismissAdjustSheet,
        onChooseReason = { reason ->
            viewModel.dismissAdjustSheet()
            onAdjust(reason, null)
        },
        onShowHowTo = viewModel::showHowTo,
        onOpenExercise = onOpenExercise,
        onNeedAlternative = { exerciseId -> onAdjust(DirectReason.EQUIPMENT, exerciseId) },
        onUndoAdjustment = viewModel::undoAdjustment,
        onScrolled = viewModel::scrolled,
        onDayCompleted = onDayCompleted,
        onWeekCompleted = onWeekCompleted,
        onAskToFinish = viewModel::askToFinish,
        onKeepTraining = viewModel::keepTraining,
        onSaveTicked = viewModel::finishEarly,
        onSetChanged = viewModel::updateSet,
        onAddSet = viewModel::addSet,
        onDeleteSet = viewModel::deleteSet,
        onRestChange = viewModel::setRest,
        onCompleteRoutine = viewModel::completeRoutine,
        onClearProgress = viewModel::clearProgress,
        onExtendRest = viewModel::extendRest,
        onShortenRest = viewModel::shortenRest,
        onSkipRest = viewModel::skipRest
    )
}

@Composable
fun RoutineDetailScreen(
    state: RoutineDetailUiState,
    modifier: Modifier = Modifier,
    onBackClick: () -> Unit = {},
    onSetChanged: (Int, ExerciseSet) -> Unit = { _, _ -> },
    onAddSet: (Int) -> Unit = {},
    onDeleteSet: (Int, Int) -> Unit = { _, _ -> },
    onRestChange: (position: Int, seconds: Int) -> Unit = { _, _ -> },
    onCompleteRoutine: () -> Unit = {},
    onClearProgress: () -> Unit = {},
    onExtendRest: () -> Unit = {},
    onShortenRest: () -> Unit = {},
    onSkipRest: () -> Unit = {},
    onDayCompleted: (dayNumber: Int, weekNumber: Int) -> Unit = { _, _ -> },
    onWeekCompleted: (dayNumber: Int, weekNumber: Int) -> Unit = { _, _ -> },
    onAskToFinish: () -> Unit = {},
    onKeepTraining: () -> Unit = {},
    onSaveTicked: () -> Unit = {},
    onOpenAdjustSheet: () -> Unit = {},
    onDismissAdjustSheet: () -> Unit = {},
    onChooseReason: (DirectReason) -> Unit = {},
    onShowHowTo: (Int) -> Unit = {},
    onOpenExercise: (String) -> Unit = {},
    onNeedAlternative: (Long) -> Unit = {},
    onUndoAdjustment: () -> Unit = {},
    onScrolled: () -> Unit = {}
) {
    // Only the transition ends the day: null means nothing loaded has been seen
    // yet, so the first loaded state primes and a finished routine is not re-finished.
    var wasComplete by remember { mutableStateOf<Boolean?>(null) }
    var askToDiscard by remember { mutableStateOf(false) }

    val routine = state.routine
    val requesters = remember { mutableMapOf<Int, BringIntoViewRequester>() }

    LaunchedEffect(state.scrollToPosition) {
        val position = state.scrollToPosition ?: return@LaunchedEffect
        requesters[position]?.bringIntoView()
        onScrolled()
    }

    LaunchedEffect(routine.isComplete, state.isLoaded) {
        if (!state.isLoaded || state.isReadOnly) return@LaunchedEffect

        val isComplete = routine.isComplete
        val previous = wasComplete
        wasComplete = isComplete

        // A session closed as finished early is not re-celebrated by ticking its last box.
        if (previous != null && isComplete && !previous && !state.isFinishedEarly) {
            if (state.completesTheWeek) {
                onWeekCompleted(state.dayNumber, state.weekNumber)
            } else {
                onDayCompleted(state.dayNumber, state.weekNumber)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TrainrTopBar(
            onBackClick = onBackClick,
            showLogo = false,
            // In capitals, the way Trainr titles a screen.
            title = routine.title.takeIf { state.isLoaded && it.isNotBlank() }
                ?.uppercase(LocalLocale.current.platformLocale),
            actions = {
                if (state.canFinish) FinishButton(onClick = onAskToFinish)
            }
        )

        // A blank moment is honest; a sample routine here is one nobody is doing.
        if (!state.isLoaded) return@Column

        WorkoutStats(routine = routine, session = state.session, units = state.unitSystem)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .dismissesKeyboardOnTap()
                .padding(horizontal = Spacing.screen, vertical = Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(Spacing.section)
        ) {
            if (state.isFinishedEarly) {
                Text(
                    text = pluralStringResource(
                        R.plurals.finished_early_summary_format,
                        routine.plannedExerciseCount,
                        routine.performedExerciseCount,
                        routine.plannedExerciseCount
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.trainrColors.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.trainrColors.surfaceSunken, MaterialTheme.shapes.small)
                        .padding(horizontal = Spacing.card, vertical = 12.dp)
                )
            }

            state.adjustedBanner?.let { banner ->
                AdjustedBanner(
                    banner = banner,
                    showUndo = !state.isReadOnly && state.outcome?.finishKind != FinishKind.FULL,
                    onUndo = onUndoAdjustment
                )
            }

            state.undoKeptSets?.let { kept ->
                Text(
                    text = pluralStringResource(R.plurals.undo_kept_logged, kept, kept),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.trainrColors.onSurfaceMuted
                )
            }

            if (state.hasRemainingWork) {
                TrainrOptionRow(
                    title = stringResource(R.string.adjust_today),
                    description = stringResource(R.string.adjust_today_hint),
                    onClick = onOpenAdjustSheet
                )
            }

            // Said once for the day rather than under every movement it is true of.
            if (routine.exercises.any { it.isEstimated }) {
                Text(
                    text = stringResource(R.string.estimated_weight_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.trainrColors.onSurfaceMuted
                )
            }

            routine.exercises.forEach { exercise ->
                key(exercise.position) {
                    val requester = remember { BringIntoViewRequester() }
                    requesters[exercise.position] = requester
                    val offersAlternative = state.hasRemainingWork &&
                        exercise.sets.any { !it.isCompleted }
                    ExerciseCard(
                        exercise = exercise,
                        onSetChanged = { onSetChanged(exercise.position, it) },
                        onAddSet = { onAddSet(exercise.position) },
                        onDeleteSet = { onDeleteSet(exercise.position, it.setNumber) },
                        onOpen = {
                            if (exercise.exerciseKey.isNotBlank()) onOpenExercise(exercise.exerciseKey)
                        },
                        onRestChange = { onRestChange(exercise.position, it) },
                        onNeedAlternative = if (offersAlternative) {
                            { onNeedAlternative(exercise.exerciseId) }
                        } else {
                            null
                        },
                        units = state.unitSystem,
                        isReadOnly = state.isReadOnly,
                        modifier = Modifier.bringIntoViewRequester(requester)
                    )
                }
            }

            if (!state.isReadOnly && routine.hasProgress) {
                DiscardButton(onClick = { askToDiscard = true })
            }
        }

        state.rest?.let { rest ->
            RestBar(
                rest = rest,
                onAddTime = onExtendRest,
                onSkip = onSkipRest,
                onSubtractTime = onShortenRest
            )
        }
    }

    if (state.showAdjustSheet) {
        AdjustTodaySheet(
            dayTitle = routine.title,
            exercises = routine.exercises.map { it.name },
            onChoose = onChooseReason,
            onShowHowTo = onShowHowTo,
            onDismiss = onDismissAdjustSheet,
            startOnExercises = state.isPickingExercise
        )
    }

    if (state.isConfirmingFinish && !state.saveFailed) {
        FinishDialog(
            unticked = routine.untickedSetCount,
            canSaveTicked = state.canSaveTicked,
            onLogAll = onCompleteRoutine,
            onSaveTicked = onSaveTicked,
            onKeepTraining = onKeepTraining
        )
    }

    if (state.saveFailed) {
        AlertDialog(
            onDismissRequest = onKeepTraining,
            text = { Text(text = stringResource(R.string.finish_early_failed)) },
            confirmButton = {
                TextButton(onClick = onSaveTicked) {
                    Text(text = stringResource(R.string.try_again), color = MaterialTheme.trainrColors.brandStrong)
                }
            },
            dismissButton = {
                TextButton(onClick = onKeepTraining) {
                    Text(text = stringResource(R.string.cancel), color = MaterialTheme.trainrColors.onSurface)
                }
            }
        )
    }

    if (askToDiscard) {
        AlertDialog(
            onDismissRequest = { askToDiscard = false },
            title = { Text(text = stringResource(R.string.discard_workout_title)) },
            text = { Text(text = stringResource(R.string.discard_workout_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askToDiscard = false
                        onClearProgress()
                    }
                ) {
                    Text(text = stringResource(R.string.discard), color = MaterialTheme.trainrColors.dangerInk)
                }
            },
            dismissButton = {
                TextButton(onClick = { askToDiscard = false }) {
                    Text(text = stringResource(R.string.cancel), color = MaterialTheme.trainrColors.onSurface)
                }
            }
        )
    }
}

// The one way to end a day that still has sets to do: it asks what to do with
// them rather than guessing.
@Composable
private fun FinishButton(onClick: () -> Unit) {
    val colors = MaterialTheme.trainrColors
    Box(
        modifier = Modifier
            .padding(end = Spacing.tight)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            // Brand under a label counts as large text, as on the primary button.
            .background(colors.brandLarge)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = FINISH_HEIGHT)
            .padding(horizontal = Spacing.card),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.finish),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onBrand
        )
    }
}

@Composable
private fun FinishDialog(
    unticked: Int,
    canSaveTicked: Boolean,
    onLogAll: () -> Unit,
    onSaveTicked: () -> Unit,
    onKeepTraining: () -> Unit
) {
    val colors = MaterialTheme.trainrColors
    AlertDialog(
        onDismissRequest = onKeepTraining,
        title = { Text(text = pluralStringResource(R.plurals.finish_unticked_title, unticked, unticked)) },
        text = { Text(text = stringResource(R.string.finish_unticked_message)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onLogAll) {
                    Text(
                        text = stringResource(R.string.finish_log_as_prescribed),
                        color = colors.brandStrong,
                        textAlign = TextAlign.End
                    )
                }
                if (canSaveTicked) {
                    TextButton(onClick = onSaveTicked) {
                        Text(
                            text = stringResource(R.string.finish_save_ticked),
                            color = colors.brandStrong,
                            textAlign = TextAlign.End
                        )
                    }
                }
                TextButton(onClick = onKeepTraining) {
                    Text(text = stringResource(R.string.keep_training), color = colors.onSurface)
                }
            }
        }
    )
}

// Clearing a day is the last thing on it and asks first: every tick and every
// number typed goes, and the workout stays as it was planned.
@Composable
private fun DiscardButton(onClick: () -> Unit) {
    val colors = MaterialTheme.trainrColors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ComponentHeight.Medium)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surfaceControl)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.discard_workout),
            style = MaterialTheme.typography.titleMedium,
            color = colors.dangerInk
        )
    }
}

@Composable
private fun AdjustedBanner(
    banner: AdjustedBannerUi,
    showUndo: Boolean,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.trainrColors
    val regions = banner.regions.map { stringResource(it.labelRes) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken, MaterialTheme.shapes.small)
            .padding(horizontal = Spacing.card, vertical = 12.dp)
    ) {
        Text(
            text = stringResource(R.string.adjusted_for_today),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface
        )
        Text(
            text = when (banner.messageRes) {
                R.string.adjusted_replaced_banner_format ->
                    stringResource(banner.messageRes, banner.fromName, banner.toName)

                R.string.adjusted_time_banner_format ->
                    stringResource(banner.messageRes, joinAnd(regions))

                else -> stringResource(banner.messageRes)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            // Applying or undoing changes this line and nothing else moves, so
            // a screen reader would otherwise never hear that the day changed.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (showUndo) {
            Text(
                text = stringResource(R.string.undo_adjustment),
                style = MaterialTheme.typography.titleMedium,
                color = colors.brandStrong,
                modifier = Modifier
                    .padding(top = Spacing.small)
                    .heightIn(min = ComponentHeight.Medium)
                    .clickable(role = Role.Button, onClick = onUndo)
            )
        }
    }
}

private val FINISH_HEIGHT = 36.dp

@Preview(showBackground = true, heightDp = 2400)
@Composable
private fun RoutineDetailScreenPreview() {
    TrainrTheme {
        RoutineDetailScreen(state = RoutineDetailViewModel.sampleState())
    }
}
