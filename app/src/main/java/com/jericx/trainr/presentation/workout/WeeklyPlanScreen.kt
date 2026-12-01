package com.jericx.trainr.presentation.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jericx.trainr.R
import com.jericx.trainr.data.preferences.AppearanceMode
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.presentation.common.DayChangeEffect
import com.jericx.trainr.presentation.common.components.layout.TrainrTopBar
import androidx.activity.compose.LocalActivity
import com.jericx.trainr.data.ads.Ads
import com.jericx.trainr.presentation.common.components.ads.AdBanner
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.core.TrainrQuietButton
import com.jericx.trainr.presentation.common.components.core.TrainrRadioDot
import com.jericx.trainr.presentation.common.components.core.TrainrTextAction
import androidx.compose.ui.text.style.TextAlign
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.purchases.ProLinks
import com.jericx.trainr.presentation.purchases.openLink
import com.jericx.trainr.presentation.unstuck.TodayAdjustmentKind
import com.jericx.trainr.presentation.workout.components.ReorderableDayList
import com.jericx.trainr.presentation.workout.components.SessionBar
import com.jericx.trainr.presentation.workout.components.StatusChip
import com.jericx.trainr.presentation.workout.components.rememberSessionSeconds
import com.jericx.trainr.presentation.workout.model.StatusTone
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutDateFormatter

@Composable
fun WeeklyPlanRoute(
    onDayClick: (WorkoutDay) -> Unit = {},
    onTrackProgressClick: () -> Unit = {},
    onStartTodayClick: (WorkoutDay) -> Unit = {},
    onLeavePlanConfirmed: () -> Unit = {},
    askBeforeNewPlan: (allowed: () -> Unit) -> Unit = { it() },
    askBeforeRewritingWeek: (allowed: () -> Unit) -> Unit = { it() },
    onUpdateProfileClick: () -> Unit = {},
    onOpenProClick: () -> Unit = {},
    onStartNextWeekClick: () -> Unit = {},
    onRepeatWeekClick: () -> Unit = {},
    onRegenerateWeekClick: () -> Unit = {},
    onCreatePlanClick: () -> Unit = {},
    onStartOwnWeekClick: () -> Unit = {},
    onAdjustToday: (WorkoutDay, Int) -> Unit = { _, _ -> },
    onTrainingPreferencesClick: () -> Unit = {},
    onEditDay: (WorkoutDay) -> Unit = {},
    onAddWorkout: (dayNumber: Int) -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    versionName: String = "",
    buildNumber: Int = 0,
    appearance: AppearanceMode = AppearanceMode.SYSTEM,
    onAppearanceChange: (AppearanceMode) -> Unit = {},
    viewModel: WeeklyPlanViewModel = hiltViewModel(),
    adSlot: AdSlotViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val showAds by adSlot.showAds.collectAsStateWithLifecycle()
    val privacyOptionsRequired by adSlot.privacyOptionsRequired.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val context = LocalContext.current

    // Returning from a routine re-reads the plan, so a day completed there shows
    // here; so does a date change, which is what ends the week.
    DayChangeEffect { viewModel.refresh() }

    WeeklyPlanScreen(
        state = state,
        onDayClick = onDayClick,
        onTrackProgressClick = onTrackProgressClick,
        onStartTodayClick = onStartTodayClick,
        onLeavePlanConfirmed = onLeavePlanConfirmed,
        askBeforeNewPlan = askBeforeNewPlan,
        askBeforeRewritingWeek = askBeforeRewritingWeek,
        onUpdateProfileClick = onUpdateProfileClick,
        onOpenProClick = onOpenProClick,
        onStartNextWeekClick = onStartNextWeekClick,
        onRepeatWeekClick = onRepeatWeekClick,
        onRegenerateWeekClick = onRegenerateWeekClick,
        onCreatePlanClick = onCreatePlanClick,
        onStartOwnWeekClick = onStartOwnWeekClick,
        onAdjustToday = onAdjustToday,
        onTrainingPreferencesClick = onTrainingPreferencesClick,
        versionName = versionName,
        buildNumber = buildNumber,
        onOpenLink = { context.openLink(it) },
        appearance = appearance,
        onAppearanceChange = onAppearanceChange,
        onMoveDay = viewModel::moveDay,
        onEditDay = onEditDay,
        onAddWorkout = onAddWorkout,
        onDuplicateDay = viewModel::duplicateDay,
        onDeleteDay = viewModel::deleteDay,
        onBuildMyOwnWeek = viewModel::buildMyOwnWeek,
        onBackClick = onBackClick,
        showAds = showAds,
        onPrivacyOptionsClick = if (privacyOptionsRequired && activity != null) {
            { adSlot.ads.showPrivacyOptions(activity) }
        } else {
            null
        }
    )
}

@Composable
fun WeeklyPlanScreen(
    state: WeeklyPlanUiState,
    modifier: Modifier = Modifier,
    onDayClick: (WorkoutDay) -> Unit = {},
    onTrackProgressClick: () -> Unit = {},
    onStartTodayClick: (WorkoutDay) -> Unit = {},
    onLeavePlanConfirmed: () -> Unit = {},
    // Asked at the tap: a confirmation that threatens to erase everything must
    // never be raised for something that cannot go ahead.
    askBeforeNewPlan: (allowed: () -> Unit) -> Unit = { it() },
    askBeforeRewritingWeek: (allowed: () -> Unit) -> Unit = { it() },
    onUpdateProfileClick: () -> Unit = {},
    onOpenProClick: () -> Unit = {},
    onStartNextWeekClick: () -> Unit = {},
    onRepeatWeekClick: () -> Unit = {},
    onRegenerateWeekClick: () -> Unit = {},
    onCreatePlanClick: () -> Unit = {},
    onStartOwnWeekClick: () -> Unit = {},
    onAdjustToday: (WorkoutDay, Int) -> Unit = { _, _ -> },
    onTrainingPreferencesClick: () -> Unit = {},
    versionName: String = "",
    buildNumber: Int = 0,
    onOpenLink: (String) -> Unit = {},
    appearance: AppearanceMode = AppearanceMode.SYSTEM,
    onAppearanceChange: (AppearanceMode) -> Unit = {},
    onMoveDay: (Int, Int) -> Unit = { _, _ -> },
    onEditDay: (WorkoutDay) -> Unit = {},
    onAddWorkout: (dayNumber: Int) -> Unit = {},
    onDuplicateDay: (dayId: Long, toDayNumber: Int) -> Unit = { _, _ -> },
    onDeleteDay: (dayId: Long) -> Unit = {},
    onBuildMyOwnWeek: () -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    showAds: Boolean = false,
    onPrivacyOptionsClick: (() -> Unit)? = null
) {
    // Any week but the newest is a record: its dates, order and contents are fixed.
    val isBrowsedWeek = state.hasPlan && !state.isCurrentWeek

    // Distinct from isBrowsedWeek: plan-level actions and callbacks exist only on home.
    val isHome = onBackClick == null
    val locale = LocalLocale.current.platformLocale
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showRegenerateDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    // The plan is shaped on home and nowhere else: a week opened from Weekly
    // Progress is a record, whichever week it is.
    val canShapePlan = isHome && state.isCurrentWeek
    var isAddingWorkout by remember { mutableStateOf(false) }
    var showBuildMyOwn by remember { mutableStateOf(false) }
    var dayToDuplicate by remember { mutableStateOf<WeeklyPlanDay?>(null) }
    var dayToDelete by remember { mutableStateOf<WeeklyPlanDay?>(null) }
    var adjustedDayToEdit by remember { mutableStateOf<WeeklyPlanDay?>(null) }

    if (isAddingWorkout) {
        PickDaySheet(
            title = stringResource(R.string.plan_pick_day_add_title),
            freeDays = state.freeDays,
            locale = locale,
            onPick = {
                isAddingWorkout = false
                onAddWorkout(it)
            },
            onDismiss = { isAddingWorkout = false }
        )
    }

    dayToDuplicate?.let { source ->
        PickDaySheet(
            title = stringResource(R.string.plan_pick_day_duplicate_title, source.day.title),
            freeDays = state.freeDays,
            locale = locale,
            onPick = {
                dayToDuplicate = null
                onDuplicateDay(source.day.id, it)
            },
            onDismiss = { dayToDuplicate = null }
        )
    }

    dayToDelete?.let { target ->
        DeleteWorkoutDialog(
            title = target.day.title,
            onConfirm = {
                dayToDelete = null
                onDeleteDay(target.day.id)
            },
            onDismiss = { dayToDelete = null }
        )
    }

    adjustedDayToEdit?.let { target ->
        EditAdjustedWorkoutDialog(
            onConfirm = {
                adjustedDayToEdit = null
                onEditDay(target.day)
            },
            onDismiss = { adjustedDayToEdit = null }
        )
    }

    if (showBuildMyOwn) {
        BuildMyOwnWeekDialog(
            removed = state.untrainedDays.size,
            onConfirm = {
                showBuildMyOwn = false
                onBuildMyOwnWeek()
            },
            onDismiss = { showBuildMyOwn = false }
        )
    }

    if (showRegenerateDialog) {
        RegenerateWeekDialog(
            loggedWorkouts = state.days.count { it.day.countsAsCompleted },
            totalWorkouts = state.days.size,
            onConfirm = {
                showRegenerateDialog = false
                onRegenerateWeekClick()
            },
            onDismiss = { showRegenerateDialog = false }
        )
    }

    if (showLeaveDialog) {
        LeavePlanDialog(
            onConfirm = {
                showLeaveDialog = false
                onLeavePlanConfirmed()
            },
            onDismiss = { showLeaveDialog = false }
        )
    }

    val scrollState = rememberScrollState()

    Column(modifier = modifier.fillMaxSize()) {
        TrainrTopBar(
            onBackClick = onBackClick,
            actions = {
                if (onBackClick == null) {
                    ProfileMenu(
                        versionName = versionName,
                        buildNumber = buildNumber,
                        onOpenLink = onOpenLink,
                        onUpdateProfileClick = onUpdateProfileClick,
                        onOpenProClick = onOpenProClick,
                        onTrainingPreferencesClick = onTrainingPreferencesClick,
                        appearance = appearance,
                        onAppearanceChange = onAppearanceChange,
                        onPrivacyOptionsClick = onPrivacyOptionsClick
                    )
                }
            }
        )

        // Nothing until the read lands: the state's sample defaults would
        // otherwise draw as a real week.
        if (!state.hasLoaded) return@Column

        if (!state.hasPlan) {
            NoPlanYet(
                onCreatePlanClick = onCreatePlanClick,
                onStartOwnWeekClick = onStartOwnWeekClick,
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = Spacing.screen, vertical = Spacing.medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.your_weekly_workout_plan),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.trainrColors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                // Repeating is about this week; building the next one and
                // starting over are plan-level, so they stay on home.
                if (state.hasPlan && (isHome || state.canAddWeek || !isBrowsedWeek)) {
                    Box {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_horiz),
                            contentDescription = stringResource(R.string.plan_options),
                            tint = MaterialTheme.trainrColors.onSurface,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { showMenu = true }
                        )
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            containerColor = MaterialTheme.trainrColors.surfaceRaised,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.trainrColors.raisedEdge
                            )
                        ) {
                            if (isHome && state.canStartNextWeek) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.generate_next_week)) },
                                    onClick = {
                                        showMenu = false
                                        onStartNextWeekClick()
                                    }
                                )
                            }
                            if (state.canAddWeek) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.repeat_this_week)) },
                                    onClick = {
                                        showMenu = false
                                        onRepeatWeekClick()
                                    }
                                )
                            }
                            // A week still being trained can be rewritten;
                            // a finished one offers the next week instead.
                            if (!state.canAddWeek) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.regenerate_week)) },
                                    onClick = {
                                        showMenu = false
                                        askBeforeRewritingWeek {
                                            if (state.days.any { it.day.countsAsCompleted }) {
                                                showRegenerateDialog = true
                                            } else {
                                                onRegenerateWeekClick()
                                            }
                                        }
                                    }
                                )
                            }
                            // Offered while the week is still being trained
                            // and there is something untrained to clear; a
                            // week that is over offers the next one instead.
                            if (canShapePlan && !state.canAddWeek && state.untrainedDays.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.plan_build_own)) },
                                    onClick = {
                                        showMenu = false
                                        showBuildMyOwn = true
                                    }
                                )
                            }
                            // The same words once the week is over, when they
                            // mean the next one: an empty week to fill, with
                            // nothing to clear and so nothing to confirm.
                            if (isHome && state.canAddWeek) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.plan_build_own)) },
                                    onClick = {
                                        showMenu = false
                                        onStartOwnWeekClick()
                                    }
                                )
                            }
                            if (isHome) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.regenerate_plan)) },
                                    onClick = {
                                        showMenu = false
                                        askBeforeNewPlan { showLeaveDialog = true }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_calendar_today),
                    contentDescription = null,
                    tint = MaterialTheme.trainrColors.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.size(Spacing.small))
                Text(
                    text = stringResource(
                        R.string.week_range_format,
                        state.plan.weekNumber,
                        WorkoutDateFormatter.formatWeekRange(
                            startMillis = state.weekStartMillis,
                            endMillis = state.weekEndMillis,
                            locale = locale
                        )
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.trainrColors.onSurface
                )
            }

            if (isHome) {
                val today = state.days.firstOrNull { it.isToday }
                when {
                    state.todayAdjustment != null && today != null -> AdjustedTodayCard(
                        kind = state.todayAdjustment,
                        onViewWorkout = { onDayClick(today.day) }
                    )

                    state.todayPreference != null && today != null -> WeekdayPreferenceCard(
                        weekdayName = WorkoutDateFormatter.formatWeekdayName(
                            state.todayPreference.weekday,
                            locale
                        ),
                        minutes = state.todayPreference.minutes,
                        onReviewShorter = {
                            onAdjustToday(today.day, state.todayPreference.minutes)
                        }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(onClick = onTrackProgressClick)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_moving),
                        contentDescription = null,
                        tint = MaterialTheme.trainrColors.brandStrong,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(Spacing.small))
                    Text(
                        text = stringResource(R.string.track_weekly_progress) + " →",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.trainrColors.brandStrong
                    )
                }
            }

            if (state.days.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
                    Text(
                        text = stringResource(R.string.plan_empty_week_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.trainrColors.onSurface
                    )
                    Text(
                        text = stringResource(R.string.plan_empty_week_message),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.trainrColors.onSurfaceMuted
                    )
                }
            }

            ReorderableDayList(
                days = state.days,
                locale = locale,
                onDayClick = onDayClick,
                canReorder = !isBrowsedWeek,
                onMove = onMoveDay,
                scrollState = scrollState,
                hasMenu = { canShapePlan && (!it.isFrozen || it.canBeCopied(state) || it.canBeDeleted) },
                dayMenu = { planDay, tint ->
                    DayMenu(
                        label = stringResource(R.string.plan_day_options, planDay.day.title),
                        tint = tint,
                        onEdit = {
                            if (planDay.isAdjusted) adjustedDayToEdit = planDay else onEditDay(planDay.day)
                        }.takeUnless { planDay.isFrozen },
                        onDuplicate = { dayToDuplicate = planDay }.takeIf { planDay.canBeCopied(state) },
                        onDelete = { dayToDelete = planDay }.takeIf { planDay.canBeDeleted }
                    )
                }
            )

            if (canShapePlan && state.freeDays.isNotEmpty()) {
                TrainrButton(
                    text = stringResource(R.string.plan_add_workout),
                    onClick = { isAddingWorkout = true },
                    isPrimary = false
                )
            }

            if (isHome && state.hasMemory) {
                TrainrTextAction(
                    text = stringResource(R.string.training_preferences),
                    onClick = onTrainingPreferencesClick
                )
            }
        }

        val next = state.nextWorkout
        // A session already under way comes before the next one to start: the
        // way back into it stands where the start button would.
        val live = state.liveSession.takeUnless { isBrowsedWeek }
        val liveSeconds = rememberSessionSeconds(live?.sessionClock)
        when {
            live != null && liveSeconds != null -> SessionBar(
                title = live.day.title,
                seconds = liveSeconds,
                onResume = { onDayClick(live.day) }
            )

            next != null && !isBrowsedWeek -> TrainrButton(
                text = stringResource(
                    if (state.nextWorkoutIsToday) R.string.start_todays_workout
                    else R.string.start_next_workout
                ),
                onClick = { onStartTodayClick(next.day) },
                modifier = Modifier
                    .padding(horizontal = Spacing.screen, vertical = Spacing.medium)
            )

            isHome && state.canStartNextWeek -> TrainrButton(
                text = stringResource(R.string.generate_next_week),
                onClick = onStartNextWeekClick,
                modifier = Modifier
                    .padding(horizontal = Spacing.screen, vertical = Spacing.medium)
            )
        }

        // The one ad in the app, under the action rather than beside anything
        // that scrolls, and gone the moment Pro is active.
        if (showAds) {
            AdBanner(
                adUnitId = Ads.PLAN_BANNER_UNIT_ID,
                modifier = Modifier.padding(bottom = Spacing.small)
            )
        }
    }
}

// A copy needs somewhere to go and something to be a copy of.
private fun WeeklyPlanDay.canBeCopied(state: WeeklyPlanUiState): Boolean =
    state.freeDays.isNotEmpty() && day.exercises.isNotEmpty()

@Composable
private fun AdjustedTodayCard(kind: TodayAdjustmentKind, onViewWorkout: () -> Unit) {
    val colors = MaterialTheme.trainrColors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.outlineControl, MaterialTheme.shapes.medium)
            .padding(Spacing.card)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ready_for_today),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            StatusChip(labelRes = R.string.adjusted, tone = StatusTone.ACTIVE)
        }
        Text(
            text = stringResource(
                when (kind) {
                    TodayAdjustmentKind.SHORTER -> R.string.adjusted_time_card_body
                    TodayAdjustmentKind.ALTERNATIVE -> R.string.adjusted_equipment_card_body
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceMuted,
            modifier = Modifier.padding(top = Spacing.extraSmall)
        )
        TrainrTextAction(
            text = stringResource(R.string.view_todays_workout),
            onClick = onViewWorkout
        )
    }
}

@Composable
private fun WeekdayPreferenceCard(
    weekdayName: String,
    minutes: Int,
    onReviewShorter: () -> Unit
) {
    val colors = MaterialTheme.trainrColors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.outlineControl, MaterialTheme.shapes.medium)
            .padding(Spacing.card)
    ) {
        Text(
            text = stringResource(R.string.weekday_preference_format, weekdayName),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface
        )
        Text(
            text = pluralStringResource(R.plurals.usually_have_minutes_format, minutes, minutes),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceMuted,
            modifier = Modifier.padding(top = Spacing.extraSmall)
        )
        TrainrTextAction(
            text = stringResource(R.string.review_shorter_version),
            onClick = onReviewShorter
        )
    }
}

@Composable
private fun ProfileMenu(
    versionName: String,
    buildNumber: Int,
    onOpenLink: (String) -> Unit,
    onUpdateProfileClick: () -> Unit,
    onOpenProClick: () -> Unit,
    onTrainingPreferencesClick: () -> Unit,
    appearance: AppearanceMode,
    onAppearanceChange: (AppearanceMode) -> Unit,
    onPrivacyOptionsClick: (() -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }

    if (showAbout) {
        AboutDialog(
            versionName = versionName,
            buildNumber = buildNumber,
            onOpenLink = onOpenLink,
            onDismiss = { showAbout = false }
        )
    }

    if (showAppearance) {
        AppearanceDialog(
            appearance = appearance,
            onSelect = onAppearanceChange,
            onDismiss = { showAppearance = false }
        )
    }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = stringResource(R.string.profile_and_app),
                tint = MaterialTheme.trainrColors.onSurface
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.trainrColors.surfaceRaised,
            border = BorderStroke(1.dp, MaterialTheme.trainrColors.raisedEdge)
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.update_profile)) },
                onClick = {
                    expanded = false
                    onUpdateProfileClick()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.pro_name)) },
                onClick = {
                    expanded = false
                    onOpenProClick()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.training_preferences)) },
                onClick = {
                    expanded = false
                    onTrainingPreferencesClick()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.appearance)) },
                onClick = {
                    expanded = false
                    showAppearance = true
                }
            )
            // Only where consent law gives people something to change: Google
            // reports whether this region does, and the item follows it.
            if (onPrivacyOptionsClick != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ads_privacy_options)) },
                    onClick = {
                        expanded = false
                        onPrivacyOptionsClick()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.about_the_app)) },
                onClick = {
                    expanded = false
                    showAbout = true
                }
            )
        }
    }
}

// Applied as it is tapped, so the dialog itself previews the choice.
@Composable
private fun AppearanceDialog(
    appearance: AppearanceMode,
    onSelect: (AppearanceMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.appearance)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                AppearanceOption(
                    icon = painterResource(R.drawable.ic_phone_android),
                    text = stringResource(R.string.appearance_system),
                    selected = appearance == AppearanceMode.SYSTEM,
                    onClick = { onSelect(AppearanceMode.SYSTEM) }
                )
                AppearanceOption(
                    icon = painterResource(R.drawable.ic_light_mode),
                    text = stringResource(R.string.appearance_light),
                    selected = appearance == AppearanceMode.LIGHT,
                    onClick = { onSelect(AppearanceMode.LIGHT) }
                )
                AppearanceOption(
                    icon = painterResource(R.drawable.ic_dark_mode),
                    text = stringResource(R.string.appearance_dark),
                    selected = appearance == AppearanceMode.DARK,
                    onClick = { onSelect(AppearanceMode.DARK) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close), color = MaterialTheme.trainrColors.brandStrong)
            }
        }
    )
}

@Composable
private fun AppearanceOption(
    icon: Painter,
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.trainrColors

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(ComponentHeight.Option),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.surfaceSelected else colors.surfaceCard,
        border = BorderStroke(1.dp, colors.outlineControl)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = if (selected) colors.onSurfaceSelected else colors.brand
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) colors.onSurfaceSelected else colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            TrainrRadioDot(selected = selected)
        }
    }
}

@Composable
private fun AboutDialog(
    versionName: String,
    buildNumber: Int,
    onOpenLink: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.about_the_app)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                Text(text = stringResource(R.string.app_version_format, versionName, buildNumber))
                Text(text = stringResource(R.string.app_about_message))
                // Must stay reachable: onboarding shows it only once.
                Text(text = stringResource(R.string.health_disclaimer))
                // The only way in for anyone who never opens the paywall.
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                    Text(
                        text = stringResource(R.string.pro_terms),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.trainrColors.brandStrong,
                        modifier = Modifier.clickable { onOpenLink(ProLinks.TERMS) }
                    )
                    Text(
                        text = stringResource(R.string.pro_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.trainrColors.brandStrong,
                        modifier = Modifier.clickable { onOpenLink(ProLinks.PRIVACY) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close), color = MaterialTheme.trainrColors.brandStrong)
            }
        }
    )
}

@Composable
private fun NoPlanYet(
    onCreatePlanClick: () -> Unit,
    onStartOwnWeekClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screen),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.no_plan_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.trainrColors.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.size(Spacing.small))

        Text(
            text = stringResource(R.string.no_plan_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.trainrColors.onSurfaceMuted,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.size(Spacing.sectionGap))

        TrainrButton(
            text = stringResource(R.string.create_my_plan),
            onClick = onCreatePlanClick,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.size(Spacing.small))

        TrainrQuietButton(
            text = stringResource(R.string.plan_build_own),
            onClick = onStartOwnWeekClick
        )
    }
}

@Composable
private fun RegenerateWeekDialog(
    loggedWorkouts: Int,
    totalWorkouts: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.regenerate_week_title)) },
        text = {
            Text(
                text = pluralStringResource(
                    R.plurals.regenerate_week_message_trained,
                    loggedWorkouts,
                    loggedWorkouts,
                    totalWorkouts
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.regenerate_week_confirm),
                    color = MaterialTheme.trainrColors.dangerInk
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel), color = MaterialTheme.trainrColors.onSurface)
            }
        }
    )
}

@Composable
private fun LeavePlanDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.leave_plan_title)) },
        text = { Text(text = stringResource(R.string.leave_plan_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(R.string.leave_plan_confirm), color = MaterialTheme.trainrColors.brandStrong)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel), color = MaterialTheme.trainrColors.onSurface)
            }
        }
    )
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun WeeklyPlanScreenPreview() {
    TrainrTheme {
        WeeklyPlanScreen(
            state = WeeklyPlanViewModel.stateFor(SampleWorkoutData.weekOne).copy(canAddWeek = false)
        )
    }
}
