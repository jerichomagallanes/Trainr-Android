package com.jericx.trainr.presentation

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import com.jericx.trainr.R
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.compose.rememberNavController
import com.jericx.trainr.BuildConfig
import com.jericx.trainr.domain.diagnostics.Breadcrumbs
import com.jericx.trainr.data.preferences.AppearanceMode
import com.jericx.trainr.data.preferences.ThemePreferences
import com.jericx.trainr.data.ads.Ads
import com.jericx.trainr.data.purchases.Entitlements
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.unstuck.intent.DirectReason
import com.jericx.trainr.presentation.common.theme.DarkTrainrColors
import com.jericx.trainr.presentation.common.theme.LightTrainrColors
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.onboarding.OnboardingState
import com.jericx.trainr.presentation.onboarding.OnboardingStep
import com.jericx.trainr.presentation.onboarding.OnboardingViewModel
import com.jericx.trainr.presentation.onboarding.StepEditDraft
import com.jericx.trainr.presentation.onboarding.screens.BasicInfoScreen
import com.jericx.trainr.presentation.onboarding.screens.BodyMetricsScreen
import com.jericx.trainr.presentation.onboarding.screens.FitnessGoalScreen
import com.jericx.trainr.domain.purchases.AdjustmentGate
import com.jericx.trainr.domain.purchases.ProGate
import com.jericx.trainr.presentation.onboarding.screens.GeneratingScreen
import com.jericx.trainr.presentation.purchases.PaywallReason
import com.jericx.trainr.presentation.purchases.ProPaywallRoute
import com.jericx.trainr.presentation.purchases.ProNoticeDialog
import com.jericx.trainr.presentation.purchases.ProPromptSheet
import com.jericx.trainr.presentation.purchases.ProRoute
import com.jericx.trainr.presentation.onboarding.screens.LimitationsScreen
import com.jericx.trainr.presentation.onboarding.screens.ReviewScreen
import com.jericx.trainr.presentation.onboarding.screens.WelcomeScreen
import com.jericx.trainr.presentation.onboarding.screens.WorkoutSetupScreen
import com.jericx.trainr.presentation.splash.SplashScreen
import com.jericx.trainr.presentation.unstuck.DebriefRoute
import com.jericx.trainr.presentation.unstuck.EditPreferenceRoute
import com.jericx.trainr.presentation.unstuck.FINISH_EARLY_REQUEST
import com.jericx.trainr.presentation.unstuck.GUIDE_REQUEST
import com.jericx.trainr.presentation.unstuck.NoteSavedRoute
import com.jericx.trainr.presentation.unstuck.PreferencesRoute
import com.jericx.trainr.presentation.editing.ExerciseDetailScreen
import com.jericx.trainr.presentation.editing.ExerciseDetailViewModel
import com.jericx.trainr.presentation.editing.editWorkoutGraph
import com.jericx.trainr.presentation.unstuck.adjustGraph
import com.jericx.trainr.presentation.unstuck.feedback.HOW_TO_REQUEST
import com.jericx.trainr.presentation.unstuck.feedback.feedbackGraph
import com.jericx.trainr.presentation.workout.DayCompletedRoute
import com.jericx.trainr.presentation.workout.RoutineDetailRoute
import com.jericx.trainr.presentation.workout.SessionSavedRoute
import com.jericx.trainr.presentation.workout.WeeklyPlanRoute
import com.jericx.trainr.presentation.workout.NextWeekViewModel
import com.jericx.trainr.presentation.workout.WeekCompletedRoute
import com.jericx.trainr.presentation.workout.WeeklyProgressRoute
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import java.util.Locale

private fun dayAndWeekArguments(dayArg: String, weekArg: String) = listOf(
    navArgument(dayArg) { type = NavType.IntType },
    navArgument(weekArg) {
        type = NavType.IntType
        defaultValue = Screen.RoutineDetail.LATEST_WEEK
    }
)

private val editArguments = listOf(
    navArgument(Screen.EditableStep.ARG_EDIT) {
        type = NavType.BoolType
        defaultValue = false
    }
)

// Seed a step only once answered: the profile's defaults are real values and
// would read as choices nobody made.
private fun OnboardingState.filledFor(
    step: OnboardingStep,
    editing: Boolean
): UserProfile? = if (editing || step in answeredSteps) userProfile else null

private val NavBackStackEntry.isEditing: Boolean
    get() = arguments?.getBoolean(Screen.EditableStep.ARG_EDIT) ?: false

private fun AppearanceMode.isDark(systemInDarkTheme: Boolean): Boolean = when (this) {
    AppearanceMode.SYSTEM -> systemInDarkTheme
    AppearanceMode.LIGHT -> false
    AppearanceMode.DARK -> true
}

@Composable
private fun AppearanceMode.resolvedToDark(): Boolean = isDark(isSystemInDarkTheme())

// The starting window is drawn from res/values-night before this app runs, so
// the night qualifier only follows the preference if the platform is told it.
// Below API 31 there is no such mechanism; the repaint in onCreate is the cure.
private fun Context.persistAppNightMode(appearance: AppearanceMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val uiModeManager = getSystemService(UiModeManager::class.java) ?: return
    uiModeManager.setApplicationNightMode(
        when (appearance) {
            AppearanceMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            AppearanceMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            AppearanceMode.DARK -> UiModeManager.MODE_NIGHT_YES
        }
    )
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var themePreferences: ThemePreferences

    @Inject
    lateinit var proGate: ProGate

    @Inject
    lateinit var adjustmentGate: AdjustmentGate

    @Inject
    lateinit var breadcrumbs: Breadcrumbs

    @Inject
    lateinit var entitlements: Entitlements

    @Inject
    lateinit var ads: Ads

    // The app ships English copy only, so dates and numbers have to be English
    // too, whatever the device says. The configured context must become the
    // activity's base before any resources are read, so it cannot move to
    // onCreate.
    override fun attachBaseContext(newBase: Context) {
        Locale.setDefault(Locale.ENGLISH)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(Locale.ENGLISH)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        // Repaint only when the preference disagrees with the qualifier the
        // starting window was drawn from: painting it either way replaces the
        // platform theme's background and shifts the navigation bar strip.
        startupOverride()?.let { window.setBackgroundDrawable(ColorDrawable(it)) }

        lifecycleScope.launch(Dispatchers.IO) { entitlements.refresh() }
        ads.gatherConsent(this)

        val versionName = BuildConfig.VERSION_NAME
        val buildNumber = BuildConfig.VERSION_CODE

        setContent {
            AppContent(
                versionName = versionName,
                buildNumber = buildNumber,
                themePreferences = themePreferences,
                proGate = proGate,
                adjustmentGate = adjustmentGate,
                breadcrumbs = breadcrumbs
            )
        }
    }

    private fun startupOverride(): Int? {
        val uiMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val qualifierIsNight = uiMode == Configuration.UI_MODE_NIGHT_YES
        val dark = themePreferences.appearance.value.isDark(qualifierIsNight)
        if (dark == qualifierIsNight) return null
        return if (dark) {
            DarkTrainrColors.surfacePage.toArgb()
        } else {
            LightTrainrColors.surfacePage.toArgb()
        }
    }
}

@Composable
fun AppContent(
    versionName: String,
    buildNumber: Int = 0,
    themePreferences: ThemePreferences,
    proGate: ProGate,
    adjustmentGate: AdjustmentGate,
    breadcrumbs: Breadcrumbs,
    // Where the app opens. Only a test starts anywhere else: the splash decides
    // between the plan and the welcome on a timer, which a test would spend two
    // seconds waiting out before it could reach what it came to check.
    startDestination: String = Screen.SplashScreen.route
) {
    val context = LocalContext.current
    val navController = rememberNavController()

    // The week is charged for where it is written, not here: this runs only if
    // the screen that asked for it is still up to invoke it.
    val weekBuilt: () -> Unit = {
        navController.navigate(Screen.Home.route) {
            popUpTo(0) { inclusive = true }
        }
    }
    val leave: () -> Unit = { navController.popBackStack() }

    // Route patterns only, never their filled-in arguments, so a crash report
    // carries no client data.
    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow.collect { entry ->
            entry.destination.route?.let { breadcrumbs.record("screen: ${it.substringBefore('?')}") }
        }
    }

    val onboardingViewModel: OnboardingViewModel = hiltViewModel()
    val onboardingState by onboardingViewModel.onboardingState.collectAsStateWithLifecycle()

    val splashScreenDuration = 2000L
    // Asked of the view model rather than remembered here: a configuration
    // change recreates the Activity and the navigation back stack comes back
    // with it, so a remembered flag would start the wait again and land the
    // person somewhere they never left.
    var showSplashScreen by remember {
        mutableStateOf(
            startDestination == Screen.SplashScreen.route &&
                !onboardingViewModel.startupDecided
        )
    }

    LaunchedEffect(showSplashScreen) {
        if (showSplashScreen) {
            // Resolved before showSplashScreen flips: that flip restarts this
            // effect and would cancel a suspend call sitting after it.
            val destination = if (onboardingViewModel.hasCompletedOnboarding()) {
                Screen.Home.route
            } else {
                Screen.Welcome.route
            }
            delay(splashScreenDuration)
            onboardingViewModel.startupDecided = true
            showSplashScreen = false
            // The whole stack, not the splash alone: popping a destination that
            // is no longer there would leave this a push onto whatever is.
            navController.navigate(destination) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    // Asked for where the tap happened, so the limit is explained before anyone
    // is shown a price.
    var prompt by remember { mutableStateOf<PaywallReason?>(null) }

    // A tap that arrived before the store answered. Saying so beats guessing:
    // letting it through gives a week away, and asking for money may be asking
    // a subscriber to buy what they already own.
    var gateNotice by remember { mutableStateOf<Int?>(null) }

    fun askThen(reason: PaywallReason, action: () -> Unit) {
        when (proGate.decide()) {
            ProGate.Decision.ALLOWED -> action()
            ProGate.Decision.ASK -> prompt = reason
            ProGate.Decision.WAIT -> gateNotice = R.string.pro_still_checking
        }
    }

    val appearance by themePreferences.appearance.collectAsStateWithLifecycle()

    LaunchedEffect(appearance) { context.persistAppNightMode(appearance) }

    TrainrTheme(darkTheme = appearance.resolvedToDark()) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            color = MaterialTheme.trainrColors.surfacePage
        ) {
            ProNoticeDialog(noticeRes = gateNotice, onDismiss = { gateNotice = null })

            prompt?.let { reason ->
                ProPromptSheet(
                    reason = reason,
                    onContinue = {
                        prompt = null
                        navController.navigate(Screen.Paywall.createRoute(reason))
                    },
                    onDismiss = { prompt = null }
                )
            }

            NavHost(navController = navController, startDestination = startDestination) {
                composable(route = Screen.SplashScreen.route) {
                    SplashScreen(versionName = versionName)
                }

                composable(Screen.Welcome.route) {
                    WelcomeScreen(
                        onGetStartedClick = {
                            navController.navigate(Screen.BasicInfo.createRoute())
                        }
                    )
                }

                composable(
                    route = Screen.BasicInfo.route,
                    arguments = editArguments
                ) { entry ->
                    val editing = entry.isEditing
                    val draft: StepEditDraft = viewModel(viewModelStoreOwner = entry)
                    BasicInfoScreen(
                        initial = onboardingState.filledFor(OnboardingStep.BASIC_INFO, editing),
                        isEditing = editing,
                        inProgress = if (editing) draft.basicInfo
                        else onboardingViewModel.basicInfoEntry,
                        onEntryChanged = { typed ->
                            if (editing) draft.basicInfo = typed
                            else onboardingViewModel.basicInfoEntry = typed
                        },
                        onNextClick = { firstName, age, gender, experience ->
                            onboardingViewModel.updateBasicInfo(firstName, age, gender, experience)
                            if (editing) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(Screen.BodyMetrics.createRoute())
                            }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.BodyMetrics.route,
                    arguments = editArguments
                ) { entry ->
                    val editing = entry.isEditing
                    val draft: StepEditDraft = viewModel(viewModelStoreOwner = entry)
                    BodyMetricsScreen(
                        initial = onboardingState.filledFor(OnboardingStep.BODY_METRICS, editing),
                        age = onboardingState.userProfile.age.takeIf { it > 0 },
                        isEditing = editing,
                        inProgress = if (editing) draft.bodyMetrics
                        else onboardingViewModel.bodyMetricsEntry,
                        onEntryChanged = { typed ->
                            if (editing) draft.bodyMetrics = typed
                            else onboardingViewModel.bodyMetricsEntry = typed
                        },
                        onNextClick = { height, weight, units ->
                            onboardingViewModel.updateBodyMetrics(height, weight, units)
                            if (editing) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(Screen.FitnessGoal.createRoute())
                            }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.FitnessGoal.route,
                    arguments = editArguments
                ) { entry ->
                    val editing = entry.isEditing
                    val draft: StepEditDraft = viewModel(viewModelStoreOwner = entry)
                    FitnessGoalScreen(
                        initial = onboardingState.filledFor(OnboardingStep.GOALS, editing),
                        isEditing = editing,
                        inProgress = if (editing) draft.fitnessGoal
                        else onboardingViewModel.fitnessGoalEntry,
                        onEntryChanged = { typed ->
                            if (editing) draft.fitnessGoal = typed
                            else onboardingViewModel.fitnessGoalEntry = typed
                        },
                        onNextClick = { goal ->
                            onboardingViewModel.updateFitnessGoal(goal)
                            if (editing) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(Screen.WorkoutSetup.createRoute())
                            }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.WorkoutSetup.route,
                    arguments = editArguments
                ) { entry ->
                    val editing = entry.isEditing
                    val draft: StepEditDraft = viewModel(viewModelStoreOwner = entry)
                    WorkoutSetupScreen(
                        initial = onboardingState.filledFor(OnboardingStep.SETUP, editing),
                        isEditing = editing,
                        bodyUnits = onboardingState.userProfile.bodyUnitSystem,
                        stockedEquipment = onboardingViewModel.stockedEquipment,
                        inProgress = if (editing) draft.workoutSetup
                        else onboardingViewModel.workoutSetupEntry,
                        onEntryChanged = { typed ->
                            if (editing) draft.workoutSetup = typed
                            else onboardingViewModel.workoutSetupEntry = typed
                        },
                        longestSessionMinutes = onboardingViewModel::longestSessionMinutes,
                        onNextClick = { equipment, liftingUnits, days, duration ->
                            onboardingViewModel.updateWorkoutSetup(
                                equipment, liftingUnits, days, duration
                            )
                            if (editing) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(Screen.Limitations.createRoute())
                            }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.Limitations.route,
                    arguments = editArguments
                ) { entry ->
                    val editing = entry.isEditing
                    val draft: StepEditDraft = viewModel(viewModelStoreOwner = entry)
                    LimitationsScreen(
                        initial = onboardingState.filledFor(OnboardingStep.LIMITATIONS, editing),
                        isEditing = editing,
                        inProgress = if (editing) draft.limitations
                        else onboardingViewModel.limitationsEntry,
                        onEntryChanged = { typed ->
                            if (editing) draft.limitations = typed
                            else onboardingViewModel.limitationsEntry = typed
                        },
                        onNextClick = { injuries ->
                            onboardingViewModel.updateLimitations(injuries)
                            if (editing) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(Screen.Review.createRoute())
                            }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.Review.route,
                    arguments = listOf(
                        navArgument(Screen.Review.ARG_FROM_PLAN) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument(Screen.Review.ARG_PROFILE_ONLY) {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { entry ->
                    val fromPlan =
                        entry.arguments?.getBoolean(Screen.Review.ARG_FROM_PLAN) ?: false
                    val profileOnly =
                        entry.arguments?.getBoolean(Screen.Review.ARG_PROFILE_ONLY) ?: false
                    ReviewScreen(
                        userProfile = onboardingState.userProfile,
                        isRegenerating = fromPlan,
                        isProfileUpdate = profileOnly,
                        onConfirmClick = {
                            if (profileOnly) {
                                onboardingViewModel.updateProfileOnly {
                                    navController.popBackStack(
                                        Screen.Home.route,
                                        inclusive = false
                                    )
                                }
                            } else if (fromPlan) {
                                askThen(PaywallReason.FRESH_PLAN) { navController.navigate(Screen.Generating.route) }
                            } else {
                                navController.navigate(Screen.Generating.route)
                            }
                        },
                        onBackClick = { navController.popBackStack() },
                        onEditPersonal = {
                            navController.navigate(Screen.BasicInfo.createRoute(edit = true))
                        },
                        onEditMeasurements = {
                            navController.navigate(Screen.BodyMetrics.createRoute(edit = true))
                        },
                        onEditGoals = {
                            navController.navigate(Screen.FitnessGoal.createRoute(edit = true))
                        },
                        onEditSetup = {
                            navController.navigate(Screen.WorkoutSetup.createRoute(edit = true))
                        },
                        onEditLimitations = {
                            navController.navigate(Screen.Limitations.createRoute(edit = true))
                        },
                        onBuildOwnClick = if (fromPlan || profileOnly) {
                            null
                        } else {
                            { onboardingViewModel.startWithOwnWeek(onSuccess = weekBuilt) }
                        }
                    )
                }

                composable(Screen.Generating.route) {
                    GeneratingScreen(
                        isReady = onboardingState.isCompleted,
                        onStart = { onboardingViewModel.saveUserProfile() },
                        onDone = weekBuilt,
                        failure = onboardingState.generationFailure,
                        onRetry = { onboardingViewModel.saveUserProfile() },
                        onGiveUp = leave,
                        giveUpLabel = R.string.back_to_profile
                    )
                }

                composable(Screen.WeeklyProgress.route) {
                    WeeklyProgressRoute(
                        onBackClick = { navController.popBackStack() },
                        onWeekClick = { week ->
                            navController.navigate(Screen.WeekPlan.createRoute(week.weekNumber))
                        },
                        onLastWeekDeleted = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(
                    route = Screen.WeekPlan.route,
                    arguments = listOf(
                        navArgument(Screen.WeekPlan.ARG_WEEK_NUMBER) { type = NavType.IntType }
                    )
                ) { entry ->
                    val weekNumber = entry.arguments
                        ?.getInt(Screen.WeekPlan.ARG_WEEK_NUMBER) ?: 1
                    val openDay = { day: WorkoutDay ->
                        navController.navigate(
                            Screen.RoutineDetail.createRoute(day.dayNumber, weekNumber)
                        )
                    }
                    val nextWeekViewModel: NextWeekViewModel = hiltViewModel()
                    val weekWasRepeated by nextWeekViewModel.isReady
                        .collectAsStateWithLifecycle()

                    LaunchedEffect(weekWasRepeated) {
                        if (weekWasRepeated) {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }

                    WeeklyPlanRoute(
                        onBackClick = { navController.popBackStack() },
                        onDayClick = openDay,
                        onStartTodayClick = openDay,
                        onRepeatWeekClick = { nextWeekViewModel.repeatWeek(weekNumber) },
                        askBeforeRewritingWeek = { allowed ->
                            askThen(PaywallReason.REWRITE, allowed)
                        },
                        onRegenerateWeekClick = {
                            navController.navigate(Screen.RegeneratingWeek.route)
                        }
                    )
                }

                composable(
                    route = Screen.RoutineDetail.route,
                    arguments = listOf(
                        navArgument(Screen.RoutineDetail.ARG_DAY_NUMBER) { type = NavType.IntType },
                        navArgument(Screen.RoutineDetail.ARG_WEEK_NUMBER) {
                            type = NavType.IntType
                            defaultValue = Screen.RoutineDetail.LATEST_WEEK
                        }
                    )
                ) { entry ->
                    val dayNumber = entry.arguments
                        ?.getInt(Screen.RoutineDetail.ARG_DAY_NUMBER) ?: 1
                    val weekNumber = entry.arguments
                        ?.getInt(Screen.RoutineDetail.ARG_WEEK_NUMBER)
                        ?: Screen.RoutineDetail.LATEST_WEEK
                    val finishEarlyRequested by entry.savedStateHandle
                        .getStateFlow(FINISH_EARLY_REQUEST, false)
                        .collectAsStateWithLifecycle()
                    val howToRequested by entry.savedStateHandle
                        .getStateFlow<String?>(HOW_TO_REQUEST, null)
                        .collectAsStateWithLifecycle()
                    val guideRequested by entry.savedStateHandle
                        .getStateFlow(GUIDE_REQUEST, false)
                        .collectAsStateWithLifecycle()

                    RoutineDetailRoute(
                        onBackClick = { navController.popBackStack() },
                        // The session stays on the stack behind the
                        // congratulations, so back returns to the finished
                        // workout where a mistyped number gets corrected.
                        onDayCompleted = { completed, week ->
                            navController.navigate(
                                Screen.DayCompleted.createRoute(completed, week)
                            )
                        },
                        onWeekCompleted = { completed, week ->
                            navController.navigate(
                                Screen.WeekCompleted.createRoute(week, dayNumber = completed)
                            )
                        },
                        onSessionSaved = { saved ->
                            navController.navigate(
                                Screen.SessionSaved.createRoute(
                                    saved.dayNumber,
                                    saved.performedExercises,
                                    saved.plannedExercises,
                                    saved.weekNumber
                                )
                            )
                        },
                        onAdjust = { reason, exerciseId ->
                            navController.navigate(
                                Screen.Adjust.createRoute(
                                    dayNumber = dayNumber,
                                    weekNumber = weekNumber,
                                    reason = reason,
                                    exerciseId = exerciseId
                                )
                            )
                        },
                        onOpenExercise = { key ->
                            navController.navigate(Screen.WorkoutExercise.createRoute(key))
                        },
                        finishEarlyRequested = finishEarlyRequested,
                        onFinishEarlyHandled = {
                            entry.savedStateHandle[FINISH_EARLY_REQUEST] = false
                        },
                        howToRequested = howToRequested,
                        onHowToHandled = { entry.savedStateHandle[HOW_TO_REQUEST] = null },
                        guideRequested = guideRequested,
                        onGuideHandled = { entry.savedStateHandle[GUIDE_REQUEST] = false }
                    )
                }

                composable(
                    route = Screen.WorkoutExercise.route,
                    arguments = listOf(
                        navArgument(Screen.ExerciseDetail.ARG_EXERCISE_KEY) { type = NavType.StringType }
                    )
                ) {
                    val detail: ExerciseDetailViewModel = hiltViewModel()
                    val state by detail.uiState.collectAsStateWithLifecycle()
                    ExerciseDetailScreen(
                        state = state,
                        allowsChanges = false,
                        onBack = { navController.popBackStack() }
                    )
                }

                adjustGraph(
                    navController = navController,
                    adjustmentGate = adjustmentGate,
                    onAskForPro = { reason -> prompt = reason },
                    onStillChecking = { gateNotice = R.string.pro_still_checking }
                )

                feedbackGraph(navController = navController)

                editWorkoutGraph(navController = navController)

                composable(
                    route = Screen.SessionSaved.route,
                    arguments = listOf(
                        navArgument(Screen.SessionSaved.ARG_DAY_NUMBER) { type = NavType.IntType },
                        navArgument(Screen.SessionSaved.ARG_PERFORMED) {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                        navArgument(Screen.SessionSaved.ARG_PLANNED) {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                        navArgument(Screen.SessionSaved.ARG_WEEK_NUMBER) {
                            type = NavType.IntType
                            defaultValue = Screen.RoutineDetail.LATEST_WEEK
                        }
                    )
                ) { entry ->
                    val dayNumber = entry.arguments
                        ?.getInt(Screen.SessionSaved.ARG_DAY_NUMBER) ?: 1
                    val weekNumber = entry.arguments
                        ?.getInt(Screen.SessionSaved.ARG_WEEK_NUMBER)
                        ?: Screen.RoutineDetail.LATEST_WEEK

                    SessionSavedRoute(
                        performedExercises = entry.arguments
                            ?.getInt(Screen.SessionSaved.ARG_PERFORMED) ?: 0,
                        plannedExercises = entry.arguments
                            ?.getInt(Screen.SessionSaved.ARG_PLANNED) ?: 0,
                        onBackClick = { navController.popBackStack() },
                        onDoneClick = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { inclusive = true }
                            }
                        },
                        onFeedback = { adjustmentId ->
                            navController.navigate(Screen.Feedback.createRoute(adjustmentId))
                        },
                        onLeaveNote = {
                            navController.navigate(
                                Screen.Debrief.createRoute(dayNumber, weekNumber)
                            )
                        }
                    )
                }

                composable(
                    route = Screen.DayCompleted.route,
                    arguments = listOf(
                        navArgument(Screen.DayCompleted.ARG_DAY_NUMBER) { type = NavType.IntType },
                        navArgument(Screen.DayCompleted.ARG_WEEK_NUMBER) {
                            type = NavType.IntType
                            defaultValue = Screen.RoutineDetail.LATEST_WEEK
                        }
                    )
                ) { entry ->
                    val dayNumber = entry.arguments
                        ?.getInt(Screen.DayCompleted.ARG_DAY_NUMBER) ?: 1
                    val weekNumber = entry.arguments
                        ?.getInt(Screen.DayCompleted.ARG_WEEK_NUMBER)
                        ?: Screen.RoutineDetail.LATEST_WEEK

                    DayCompletedRoute(
                        dayNumber = dayNumber,
                        onBackClick = { navController.popBackStack() },
                        onViewProgressClick = {
                            navController.navigate(Screen.WeeklyProgress.route)
                        },
                        onBackToRoutineClick = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { inclusive = true }
                            }
                        },
                        onFeedback = { adjustmentId ->
                            navController.navigate(Screen.Feedback.createRoute(adjustmentId))
                        },
                        onLeaveNote = {
                            navController.navigate(
                                Screen.Debrief.createRoute(dayNumber, weekNumber)
                            )
                        }
                    )
                }

                composable(
                    route = Screen.WeekCompleted.route,
                    arguments = listOf(
                        navArgument(Screen.WeekCompleted.ARG_WEEK_NUMBER) { type = NavType.IntType },
                        navArgument(Screen.WeekCompleted.ARG_DAY_NUMBER) {
                            type = NavType.IntType
                            defaultValue = Screen.WeekCompleted.NO_DAY
                        }
                    )
                ) { entry ->
                    val weekNumber = entry.arguments
                        ?.getInt(Screen.WeekCompleted.ARG_WEEK_NUMBER) ?: 1
                    val dayNumber = entry.arguments
                        ?.getInt(Screen.WeekCompleted.ARG_DAY_NUMBER)
                        ?: Screen.WeekCompleted.NO_DAY

                    WeekCompletedRoute(
                        weekNumber = weekNumber,
                        onBackClick = { navController.popBackStack() },
                        onViewProgressClick = {
                            navController.navigate(Screen.WeeklyProgress.route)
                        },
                        onPreviewNextWeekClick = {
                            askThen(PaywallReason.NEXT_WEEK) { navController.navigate(Screen.GeneratingNextWeek.route) }
                        },
                        onFeedback = { adjustmentId ->
                            navController.navigate(Screen.Feedback.createRoute(adjustmentId))
                        },
                        onLeaveNote = {
                            navController.navigate(
                                Screen.Debrief.createRoute(dayNumber, weekNumber)
                            )
                        }
                    )
                }

                composable(
                    route = Screen.Paywall.route,
                    arguments = listOf(
                        navArgument(Screen.Paywall.ARG_REASON) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    val name = entry.arguments?.getString(Screen.Paywall.ARG_REASON)
                    ProPaywallRoute(
                        reason = PaywallReason.entries.firstOrNull { it.name == name },
                        onClose = { navController.popBackStack() }
                    )
                }

                composable(Screen.Pro.route) {
                    ProRoute(onClose = { navController.popBackStack() })
                }

                composable(
                    route = Screen.Debrief.route,
                    arguments = dayAndWeekArguments(
                        Screen.Debrief.ARG_DAY_NUMBER,
                        Screen.Debrief.ARG_WEEK_NUMBER
                    )
                ) {
                    DebriefRoute(
                        // The note is written, so returning here would offer to
                        // write it again.
                        onSaved = { dayId ->
                            navController.navigate(Screen.NoteSaved.createRoute(dayId)) {
                                popUpTo(Screen.Debrief.route) { inclusive = true }
                            }
                        },
                        onSkip = { navController.popBackStack() },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.NoteSaved.route,
                    arguments = listOf(
                        navArgument(Screen.NoteSaved.ARG_DAY_ID) { type = NavType.LongType }
                    )
                ) {
                    NoteSavedRoute(
                        onViewPreferences = {
                            navController.navigate(Screen.Preferences.route)
                        },
                        onDone = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { inclusive = true }
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Screen.Preferences.route) {
                    PreferencesRoute(
                        onEdit = { id ->
                            navController.navigate(Screen.EditPreference.createRoute(id))
                        },
                        onBack = { navController.popBackStack() },
                        onDone = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(
                    route = Screen.EditPreference.route,
                    arguments = listOf(
                        navArgument(Screen.EditPreference.ARG_ID) { type = NavType.LongType }
                    )
                ) {
                    EditPreferenceRoute(
                        onFinished = { navController.popBackStack() },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Screen.RegeneratingWeek.route) {
                    val nextWeekViewModel: NextWeekViewModel = hiltViewModel()
                    val failure by nextWeekViewModel.failure.collectAsStateWithLifecycle()
                    val weekIsReady by nextWeekViewModel.isReady.collectAsStateWithLifecycle()
                    GeneratingScreen(
                        isReady = weekIsReady,
                        onStart = { nextWeekViewModel.regenerateThisWeek() },
                        onDone = weekBuilt,
                        failure = failure,
                        onRetry = { nextWeekViewModel.regenerateThisWeek() },
                        onGiveUp = leave
                    )
                }

                composable(Screen.GeneratingNextWeek.route) {
                    val nextWeekViewModel: NextWeekViewModel = hiltViewModel()
                    val nextWeekFailure by nextWeekViewModel.failure.collectAsStateWithLifecycle()
                    val weekIsReady by nextWeekViewModel.isReady.collectAsStateWithLifecycle()
                    GeneratingScreen(
                        isReady = weekIsReady,
                        onStart = { nextWeekViewModel.generateNextWeek() },
                        onDone = weekBuilt,
                        failure = nextWeekFailure,
                        onRetry = { nextWeekViewModel.generateNextWeek() },
                        onGiveUp = leave
                    )
                }

                composable(Screen.Home.route) {
                    val nextWeekViewModel: NextWeekViewModel = hiltViewModel()
                    val weekWasRepeated by nextWeekViewModel.isReady
                        .collectAsStateWithLifecycle()

                    // Re-entering home rebuilds this entry and its view model,
                    // so the repeat cannot come round twice.
                    LaunchedEffect(weekWasRepeated) {
                        if (weekWasRepeated) {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }

                    WeeklyPlanRoute(
                        onTrackProgressClick = {
                            navController.navigate(Screen.WeeklyProgress.route)
                        },
                        onDayClick = { day ->
                            navController.navigate(
                                Screen.RoutineDetail.createRoute(day.dayNumber)
                            )
                        },
                        onStartTodayClick = { day ->
                            navController.navigate(
                                Screen.RoutineDetail.createRoute(day.dayNumber)
                            )
                        },
                        onLeavePlanConfirmed = {
                            navController.navigate(Screen.Review.createRoute(fromPlan = true))
                        },
                        askBeforeNewPlan = { allowed ->
                            askThen(PaywallReason.FRESH_PLAN, allowed)
                        },
                        onUpdateProfileClick = {
                            navController.navigate(
                                Screen.Review.createRoute(fromPlan = true, profileOnly = true)
                            )
                        },
                        onOpenProClick = { navController.navigate(Screen.Pro.route) },
                        onStartNextWeekClick = {
                            askThen(PaywallReason.NEXT_WEEK) { navController.navigate(Screen.GeneratingNextWeek.route) }
                        },
                        onRepeatWeekClick = {
                            nextWeekViewModel.repeatWeek()
                        },
                        askBeforeRewritingWeek = { allowed ->
                            askThen(PaywallReason.REWRITE, allowed)
                        },
                        onRegenerateWeekClick = {
                            navController.navigate(Screen.RegeneratingWeek.route)
                        },
                        onCreatePlanClick = {
                            navController.navigate(Screen.Review.createRoute(fromPlan = true))
                        },
                        // No gate: nothing is written for them, so there is
                        // nothing here that Pro sells.
                        onStartOwnWeekClick = { nextWeekViewModel.startOwnWeek() },
                        onAdjustToday = { day, minutes ->
                            navController.navigate(
                                Screen.Adjust.createRoute(
                                    dayNumber = day.dayNumber,
                                    weekNumber = Screen.RoutineDetail.LATEST_WEEK,
                                    reason = DirectReason.LESS_TIME,
                                    minutes = minutes
                                )
                            )
                        },
                        onTrainingPreferencesClick = {
                            navController.navigate(Screen.Preferences.route)
                        },
                        onEditDay = { day ->
                            navController.navigate(
                                Screen.EditWorkout.createRoute(day.dayNumber, day.id)
                            )
                        },
                        onAddWorkout = { dayNumber ->
                            navController.navigate(Screen.EditWorkout.createRoute(dayNumber))
                        },
                        versionName = versionName,
                        buildNumber = buildNumber,
                        appearance = appearance,
                        onAppearanceChange = themePreferences::setAppearance
                    )
                }
            }
        }
    }
}