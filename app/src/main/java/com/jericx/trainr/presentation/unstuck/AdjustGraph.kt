package com.jericx.trainr.presentation.unstuck

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.navArgument
import com.jericx.trainr.data.model.ModelArtifact
import com.jericx.trainr.domain.purchases.AdjustmentGate
import com.jericx.trainr.domain.unstuck.intent.DirectReason
import com.jericx.trainr.domain.unstuck.intent.UnstuckRoute
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.purchases.PaywallReason

const val FINISH_EARLY_REQUEST = "finishEarly"
const val GUIDE_REQUEST = "guide"

fun NavGraphBuilder.adjustGraph(
    navController: NavHostController,
    adjustmentGate: AdjustmentGate,
    onAskForPro: (PaywallReason) -> Unit,
    onStillChecking: () -> Unit
) {
    navigation(
        route = Screen.Adjust.route,
        startDestination = Screen.AdjustEntry.route,
        arguments = listOf(
            navArgument(Screen.Adjust.ARG_DAY_NUMBER) { type = NavType.IntType },
            navArgument(Screen.Adjust.ARG_WEEK_NUMBER) {
                type = NavType.IntType
                defaultValue = Screen.RoutineDetail.LATEST_WEEK
            },
            navArgument(Screen.Adjust.ARG_REASON) {
                type = NavType.StringType
                defaultValue = DirectReason.OTHER.name
            },
            navArgument(Screen.Adjust.ARG_EXERCISE_ID) {
                type = NavType.LongType
                defaultValue = Screen.Adjust.NO_EXERCISE
            },
            navArgument(Screen.Adjust.ARG_MINUTES) {
                type = NavType.IntType
                defaultValue = Screen.Adjust.NO_MINUTES
            }
        )
    ) {
        composable(Screen.AdjustEntry.route) { entry ->
            val graph = navController.adjustEntry(entry)
            when (graph.arguments.reason()) {
                DirectReason.LESS_TIME ->
                    TimeStep(navController, graph, adjustmentGate, onAskForPro, onStillChecking)

                DirectReason.EQUIPMENT ->
                    EquipmentStep(navController, graph, adjustmentGate, onAskForPro, onStillChecking)

                DirectReason.PAIN -> PainStep(navController, graph)
                else -> ContextStep(navController, graph)
            }
        }

        composable(Screen.AdjustTime.route) { entry ->
            TimeStep(
                navController,
                navController.adjustEntry(entry),
                adjustmentGate,
                onAskForPro,
                onStillChecking
            )
        }

        composable(Screen.AdjustEquipment.route) { entry ->
            EquipmentStep(
                navController,
                navController.adjustEntry(entry),
                adjustmentGate,
                onAskForPro,
                onStillChecking
            )
        }

        composable(Screen.AdjustContext.route) { entry ->
            ContextStep(navController, navController.adjustEntry(entry))
        }

        composable(Screen.AdjustPain.route) { entry ->
            PainStep(navController, navController.adjustEntry(entry))
        }

        composable(Screen.AdjustReview.route) { entry ->
            val graph = navController.adjustEntry(entry)
            val viewModel: AdjustmentViewModel = hiltViewModel(graph)
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            // Spent only once a change has actually landed, and before the
            // flow leaves, so a cancelled apply costs the included cycle nothing.
            LaunchedEffect(viewModel) {
                viewModel.appliedEvents.collect { proposalId ->
                    adjustmentGate.spend(proposalId)
                    navController.leaveAdjustment()
                }
            }

            // Leaving pops the graph and its view model, so the flow waits for
            // the write rather than racing it.
            LaunchedEffect(viewModel) {
                viewModel.continuedEvents.collect { navController.leaveAdjustment() }
            }

            LaunchedEffect(viewModel) {
                viewModel.finishEarlyEvents.collect { navController.requestFinishEarly() }
            }

            val review = state.review
            if (review == null) {
                // The answer lives in memory only: restored after process death
                // there is nothing to show, and the step behind asks again.
                LaunchedEffect(Unit) { navController.popBackStack() }
            } else {
                AdjustReviewScreen(
                    review = review,
                    applyError = state.applyError,
                    onApply = {
                        if (state.applyError == ApplyErrorUi.NOT_APPLIED) {
                            viewModel.retryApply()
                        } else {
                            viewModel.apply()
                        }
                    },
                    onKeepOriginal = { navController.leaveAdjustment() },
                    onContinue = viewModel::continueWorkout,
                    onFinishEarly = viewModel::finishEarly,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@Composable
private fun TimeStep(
    navController: NavHostController,
    graph: NavBackStackEntry,
    adjustmentGate: AdjustmentGate,
    onAskForPro: (PaywallReason) -> Unit,
    onStillChecking: () -> Unit
) {
    val viewModel: AdjustmentViewModel = hiltViewModel(graph)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    AdjustTimeScreen(
        state = state,
        onSelectMinutes = viewModel::selectMinutes,
        onTypeMinutes = viewModel::typeMinutes,
        // A step still takes a tap while it slides away after Back, and by
        // then the flow has left the back stack: a review opened from it has
        // no session to read.
        onShowRecommendation = dropUnlessResumed {
            navController.review(viewModel, adjustmentGate, onAskForPro, onStillChecking)
        },
        onToggleRemember = viewModel::toggleRemember,
        onKeepPlan = { navController.leaveAdjustment() },
        onBack = { navController.popBackStack() }
    )
}

@Composable
private fun EquipmentStep(
    navController: NavHostController,
    graph: NavBackStackEntry,
    adjustmentGate: AdjustmentGate,
    onAskForPro: (PaywallReason) -> Unit,
    onStillChecking: () -> Unit
) {
    val viewModel: AdjustmentViewModel = hiltViewModel(graph)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    AdjustEquipmentScreen(
        state = state,
        onSelectExercise = viewModel::selectExercise,
        onToggleEquipment = viewModel::toggleEquipment,
        onShowRecommendation = dropUnlessResumed {
            navController.review(viewModel, adjustmentGate, onAskForPro, onStillChecking)
        },
        onKeepPlan = { navController.leaveAdjustment() },
        onBack = { navController.popBackStack() }
    )
}

@Composable
private fun ContextStep(navController: NavHostController, graph: NavBackStackEntry) {
    val viewModel: AdjustmentViewModel = hiltViewModel(graph)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.routeEvents.collect { route ->
            // A note can finish being read after Back, and its answer must not
            // open a step in a flow that has already been left.
            if (!navController.isStillIn(graph)) return@collect
            when (route) {
                UnstuckRoute.TIME -> navController.navigate(Screen.AdjustTime.route)
                UnstuckRoute.EQUIPMENT -> navController.navigate(Screen.AdjustEquipment.route)
                UnstuckRoute.PAIN -> navController.navigate(Screen.AdjustPain.route)
                UnstuckRoute.GUIDE -> navController.requestGuide()
                else -> Unit
            }
        }
    }

    val context = LocalContext.current
    AdjustContextScreen(
        note = state.note,
        interpreter = state.interpreter,
        noteLength = state.noteLength,
        noteLimit = state.noteLimit,
        isNoteTooLong = state.isNoteTooLong,
        isInterpreting = state.isInterpreting,
        hint = state.contextHint,
        onTypeNote = viewModel::typeNote,
        onChoose = viewModel::chooseFromContext,
        onUseNote = { viewModel.chooseFromContext(DirectReason.OTHER) },
        onInstallModel = viewModel::installModel,
        onCancelInstall = viewModel::cancelModelInstall,
        onOpenLicence = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, ModelArtifact.LICENCE_URL.toUri()))
            }
        },
        onBack = { navController.leaveAdjustment() }
    )
}

@Composable
private fun PainStep(navController: NavHostController, graph: NavBackStackEntry) {
    // The flow's own view model, which holds the note; pain asks the policy nothing.
    val viewModel: AdjustmentViewModel = hiltViewModel(graph)

    LaunchedEffect(viewModel) {
        viewModel.finishEarlyEvents.collect { navController.requestFinishEarly() }
    }

    AdjustPainScreen(
        onSaveAndFinishEarly = viewModel::finishEarly,
        onReturn = { navController.leaveAdjustment() },
        onBack = { navController.leaveAdjustment() }
    )
}

@Composable
private fun NavHostController.adjustEntry(entry: NavBackStackEntry): NavBackStackEntry =
    remember(entry) { getBackStackEntry(Screen.Adjust.route) }

private fun NavHostController.isStillIn(graph: NavBackStackEntry): Boolean =
    runCatching { getBackStackEntry(Screen.Adjust.route) }.getOrNull()?.id == graph.id

private fun NavHostController.review(
    viewModel: AdjustmentViewModel,
    adjustmentGate: AdjustmentGate,
    onAskForPro: (PaywallReason) -> Unit,
    onStillChecking: () -> Unit
) {
    val proposalId = viewModel.showRecommendation()
    if (viewModel.uiState.value.review == null) return
    // Nothing was proposed, so there is nothing to sell: the gate answers for
    // a change to today's plan, not for being told the plan already fits.
    val decision = proposalId?.let { adjustmentGate.decide(it) }
        ?: AdjustmentGate.Decision.ALLOWED

    // The draft stays in the graph's view model, so the answer is still there
    // when the paywall or the notice is dismissed.
    when (decision) {
        AdjustmentGate.Decision.ASK -> onAskForPro(PaywallReason.ADJUST)
        AdjustmentGate.Decision.WAIT -> onStillChecking()
        AdjustmentGate.Decision.ALLOWED -> navigate(Screen.AdjustReview.route)
    }
}

// Opened from home there is no session screen behind the flow, so leaving
// means dropping the graph itself.
private fun NavHostController.leaveAdjustment() {
    if (!popBackStack(Screen.RoutineDetail.route, inclusive = false)) {
        popBackStack(Screen.Adjust.route, inclusive = true)
    }
}

private fun NavHostController.requestFinishEarly() {
    routineDetailEntry()?.savedStateHandle?.set(FINISH_EARLY_REQUEST, true)
    leaveAdjustment()
}

// The how-to lives on the session screen, so the flow hands the question back
// rather than growing a second way to show it.
private fun NavHostController.requestGuide() {
    routineDetailEntry()?.savedStateHandle?.set(GUIDE_REQUEST, true)
    leaveAdjustment()
}

private fun NavHostController.routineDetailEntry(): NavBackStackEntry? =
    runCatching { getBackStackEntry(Screen.RoutineDetail.route) }.getOrNull()

private fun android.os.Bundle?.reason(): DirectReason =
    this?.getString(Screen.Adjust.ARG_REASON)
        ?.let { name -> DirectReason.entries.firstOrNull { it.name == name } }
        ?: DirectReason.OTHER
