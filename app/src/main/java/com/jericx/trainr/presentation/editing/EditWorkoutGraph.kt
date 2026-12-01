package com.jericx.trainr.presentation.editing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.navArgument
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.presentation.Screen

fun NavGraphBuilder.editWorkoutGraph(navController: NavHostController) {
    navigation(
        route = Screen.EditWorkout.route,
        startDestination = Screen.WorkoutEditor.route,
        arguments = listOf(
            navArgument(Screen.EditWorkout.ARG_DAY_NUMBER) { type = NavType.IntType },
            navArgument(Screen.EditWorkout.ARG_DAY_ID) {
                type = NavType.LongType
                defaultValue = Screen.EditWorkout.NEW_DAY
            }
        )
    ) {
        composable(Screen.WorkoutEditor.route) { entry ->
            val editor: WorkoutEditorViewModel = hiltViewModel(navController.editEntry(entry))
            val state by editor.uiState.collectAsStateWithLifecycle()

            // Leaving pops the graph and the draft with it, so the flow waits
            // for the write rather than racing it.
            LaunchedEffect(editor) {
                editor.savedEvents.collect { navController.leaveEditor() }
            }

            // A day that can no longer be edited (finished, or its date gone
            // by while the app was away) has no form to show.
            LaunchedEffect(state.isUnavailable) {
                if (state.isUnavailable) navController.leaveEditor()
            }

            WorkoutEditorScreen(
                state = state,
                onRename = editor::rename,
                onAddExercises = {
                    navController.goFrom(entry, Screen.ExercisePicker.createRoute())
                },
                onReplace = { draftKey ->
                    navController.goFrom(entry, Screen.ExercisePicker.createRoute(replacing = draftKey))
                },
                onRemove = editor::remove,
                onMove = editor::move,
                onAddSet = editor::addSet,
                onRemoveSet = editor::removeSet,
                onRetarget = editor::retarget,
                onRest = editor::rest,
                onPair = editor::pair,
                onUnpair = editor::unpair,
                onOpenExercise = { key ->
                    navController.goFrom(entry, Screen.ExerciseDetail.createRoute(key))
                },
                onSave = editor::save,
                onClose = { navController.leaveEditor() }
            )
        }

        composable(
            route = Screen.ExercisePicker.route,
            arguments = listOf(
                navArgument(Screen.ExercisePicker.ARG_REPLACING) {
                    type = NavType.IntType
                    defaultValue = Screen.ExercisePicker.NOTHING
                }
            )
        ) { entry ->
            val editor: WorkoutEditorViewModel = hiltViewModel(navController.editEntry(entry))
            val picker: ExercisePickerViewModel = hiltViewModel()
            val state by picker.uiState.collectAsStateWithLifecycle()
            val replacing = entry.arguments?.getInt(Screen.ExercisePicker.ARG_REPLACING)
                ?.takeIf { it != Screen.ExercisePicker.NOTHING }

            // What the two pages opened from here hand back: one of the
            // client's own was made, or one was deleted.
            val created by entry.savedStateHandle
                .getStateFlow<String?>(Screen.OwnExercise.RESULT_CREATED, null)
                .collectAsStateWithLifecycle()
            LaunchedEffect(created) {
                created?.let {
                    entry.savedStateHandle[Screen.OwnExercise.RESULT_CREATED] = null
                    picker.created(it)
                }
            }
            val deleted by entry.savedStateHandle
                .getStateFlow(Screen.OwnExercise.RESULT_DELETED, false)
                .collectAsStateWithLifecycle()
            LaunchedEffect(deleted) {
                if (deleted) {
                    entry.savedStateHandle[Screen.OwnExercise.RESULT_DELETED] = false
                    picker.refresh()
                }
            }
            // Changed on its page: the list shows it under its new name.
            val edited by entry.savedStateHandle
                .getStateFlow(Screen.OwnExercise.RESULT_EDITED, false)
                .collectAsStateWithLifecycle()
            LaunchedEffect(edited) {
                if (edited) {
                    entry.savedStateHandle[Screen.OwnExercise.RESULT_EDITED] = false
                    picker.refresh()
                }
            }

            LaunchedEffect(picker) {
                val draft = editor.uiState.value.draft
                picker.configure(
                    inWorkout = draft.keysInUse,
                    replacing = draft.exercises.firstOrNull { it.key == replacing }
                        ?.exercise?.exerciseKey,
                    room = WorkoutDraft.MAX_EXERCISES - draft.exercises.size
                )
            }

            ExercisePickerScreen(
                state = state,
                onSearch = picker::search,
                onFilter = picker::filter,
                countFor = picker::countFor,
                onToggle = picker::toggle,
                onReplaceWith = { key ->
                    replacing?.let { editor.replace(it, key) }
                    navController.backToEditor()
                },
                onOpenExercise = { key ->
                    val known = key in editor.uiState.value.draft.keysInUse
                    navController.goFrom(
                        entry,
                        Screen.ExerciseDetail.createRoute(
                            exerciseKey = key,
                            replacing = replacing ?: Screen.ExercisePicker.NOTHING,
                            offer = !known
                        )
                    )
                },
                onCreateOwn = { name ->
                    navController.goFrom(
                        entry,
                        Screen.OwnExercise.createRoute(
                            name = name,
                            replacing = replacing ?: Screen.ExercisePicker.NOTHING
                        )
                    )
                },
                onAddSelected = {
                    editor.add(state.selected)
                    navController.backToEditor()
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.ExerciseDetail.route,
            arguments = listOf(
                navArgument(Screen.ExerciseDetail.ARG_EXERCISE_KEY) { type = NavType.StringType },
                navArgument(Screen.ExerciseDetail.ARG_REPLACING) {
                    type = NavType.IntType
                    defaultValue = Screen.ExercisePicker.NOTHING
                },
                navArgument(Screen.ExerciseDetail.ARG_OFFER) {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            val editor: WorkoutEditorViewModel = hiltViewModel(navController.editEntry(entry))
            val detail: ExerciseDetailViewModel = hiltViewModel()
            val state by detail.uiState.collectAsStateWithLifecycle()
            val replacing = entry.arguments?.getInt(Screen.ExerciseDetail.ARG_REPLACING)
                ?.takeIf { it != Screen.ExercisePicker.NOTHING }
            val offered = entry.arguments?.getBoolean(Screen.ExerciseDetail.ARG_OFFER) == true

            LaunchedEffect(detail) {
                detail.deletedEvents.collect {
                    navController.previousBackStackEntry?.savedStateHandle
                        ?.set(Screen.OwnExercise.RESULT_DELETED, true)
                    navController.popBackStack()
                }
            }
            // Back from changing it: the page reads it again, and tells the
            // page under it, which may be listing it.
            val edited by entry.savedStateHandle
                .getStateFlow(Screen.OwnExercise.RESULT_EDITED, false)
                .collectAsStateWithLifecycle()
            LaunchedEffect(edited) {
                if (edited) {
                    entry.savedStateHandle[Screen.OwnExercise.RESULT_EDITED] = false
                    detail.refresh()
                    navController.previousBackStackEntry?.savedStateHandle
                        ?.set(Screen.OwnExercise.RESULT_EDITED, true)
                }
            }

            ExerciseDetailScreen(
                state = state,
                offer = when {
                    !offered -> null
                    replacing != null -> ExerciseOffer.REPLACE
                    else -> ExerciseOffer.ADD
                },
                onAccept = {
                    if (replacing != null) {
                        editor.replace(replacing, detail.exerciseKey)
                    } else {
                        editor.add(listOf(detail.exerciseKey))
                    }
                    navController.backToEditor()
                },
                onEdit = {
                    navController.goFrom(entry, Screen.OwnExercise.createRoute(editing = detail.exerciseKey))
                },
                onDelete = detail::delete,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.OwnExercise.route,
            arguments = listOf(
                navArgument(Screen.OwnExercise.ARG_NAME) {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument(Screen.OwnExercise.ARG_REPLACING) {
                    type = NavType.IntType
                    defaultValue = Screen.ExercisePicker.NOTHING
                },
                navArgument(Screen.OwnExercise.ARG_EDITING) {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { entry ->
            val editor: WorkoutEditorViewModel = hiltViewModel(navController.editEntry(entry))
            val own: OwnExerciseViewModel = hiltViewModel()
            val state by own.uiState.collectAsStateWithLifecycle()
            val replacing = entry.arguments?.getInt(Screen.OwnExercise.ARG_REPLACING)
                ?.takeIf { it != Screen.ExercisePicker.NOTHING }

            // Made while replacing, it is the replacement, as a tap on any
            // other row would have been. Made while adding, it goes back to
            // the list ticked, beside whatever was ticked before it.
            LaunchedEffect(own) {
                own.createdEvents.collect { key ->
                    if (replacing != null) {
                        editor.replace(replacing, key)
                        navController.backToEditor()
                    } else {
                        navController.previousBackStackEntry?.savedStateHandle
                            ?.set(Screen.OwnExercise.RESULT_CREATED, key)
                        navController.popBackStack()
                    }
                }
            }
            // Changed, it is changed in the workout being edited too, which
            // is about to be saved over what is stored.
            LaunchedEffect(own) {
                own.editedEvents.collect { key ->
                    editor.ownExerciseChanged(key)
                    navController.previousBackStackEntry?.savedStateHandle
                        ?.set(Screen.OwnExercise.RESULT_EDITED, true)
                    navController.popBackStack()
                }
            }

            OwnExerciseScreen(
                state = state,
                onName = own::name,
                onEquipment = own::equipment,
                onMuscle = own::muscle,
                onMeasure = own::measure,
                onSave = own::save,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

@Composable
private fun NavHostController.editEntry(entry: NavBackStackEntry): NavBackStackEntry =
    remember(entry) { getBackStackEntry(Screen.EditWorkout.route) }

// A screen on its way out still takes taps for as long as it takes to leave.
// Going deeper from one would be navigating inside a graph that has already
// been popped, which the controller answers by rebuilding the graph without
// the arguments it needs and crashing. A tap on a screen that is no longer the
// one in front is a tap on nothing.
private fun NavHostController.goFrom(entry: NavBackStackEntry, route: String) {
    if (entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) navigate(route)
}

private fun NavHostController.backToEditor() {
    popBackStack(Screen.WorkoutEditor.route, inclusive = false)
}

private fun NavHostController.leaveEditor() {
    popBackStack(Screen.EditWorkout.route, inclusive = true)
}
