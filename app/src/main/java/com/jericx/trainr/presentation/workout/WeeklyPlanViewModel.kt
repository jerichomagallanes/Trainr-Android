package com.jericx.trainr.presentation.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.editing.described
import com.jericx.trainr.domain.editing.unlogged
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.AdjustmentReason
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.PreferenceKind
import com.jericx.trainr.domain.unstuck.SessionOutcome
import com.jericx.trainr.domain.unstuck.TrainingPreference
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.unstuck.TodayAdjustmentKind
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import com.jericx.trainr.presentation.workout.model.derivedEquipment
import com.jericx.trainr.presentation.workout.model.derivedExerciseCount
import com.jericx.trainr.presentation.workout.model.remainingMinutes
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.presentation.workout.util.isReadyForTheNextWeek
import com.jericx.trainr.presentation.workout.util.weekStartDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.TimeZone
import javax.inject.Inject

data class WeeklyPlanDay(
    val day: WorkoutDay,
    val dateMillis: Long,
    val isToday: Boolean = false,
    val isPast: Boolean = false,
    val finishKind: FinishKind? = null,
    val isAdjusted: Boolean = false,
    // Derived from the sets that remain, with the same estimate the session
    // header shows: the stored columns describe the plan as generated.
    val minutes: Int = day.duration,
    val exerciseCount: Int = day.exerciseCount,
    val equipment: List<String> = day.equipment
) {
    // Derived, not stored: a session moved to a later day stops being missed
    // on its own, with no flag to correct. A day holding work that was logged
    // was not missed, whether or not it was ever closed.
    val isMissed: Boolean get() = isUnfinishedAndPast && !day.hasPerformedWork

    val isPartlyDone: Boolean get() = isUnfinishedAndPast && day.hasPerformedWork

    private val isUnfinishedAndPast: Boolean
        get() = isPast && day.status != WorkoutStatus.COMPLETED

    val isFrozen: Boolean get() = isPast || day.status == WorkoutStatus.COMPLETED

    // How long the session took, once it is finished and was timed: what the
    // card shows in place of the length the plan gave it.
    val tookMinutes: Int?
        get() = SessionClockUi.of(day.startedAt, day.completedAt)?.tookMinutes

    // Logged work is never touched, so a workout that holds any cannot be
    // taken away; a finished or past one is a record and cannot be reshaped.
    val canBeDeleted: Boolean get() = !isFrozen && !day.hasPerformedWork
}

// A day of the week with no workout on it yet and still to come: where one
// can be added or copied to.
data class FreeDay(val dayNumber: Int, val dateMillis: Long)

data class WeeklyPlanUiState(
    val plan: WeeklyWorkoutPlan = SampleWorkoutData.weekOne,
    val days: List<WeeklyPlanDay> = emptyList(),
    val weekStartMillis: Long = SampleWorkoutData.weekStartMillis,
    val weekEndMillis: Long = SampleWorkoutData.weekEndMillis,
    val weekHasEnded: Boolean = false,
    // Keeps an empty plan and a plan not read yet from being mistaken for one another.
    val hasLoaded: Boolean = false,
    val hasPlan: Boolean = false,
    // A property of the week itself, not of the door it was opened through.
    val isCurrentWeek: Boolean = false,
    // Dates running out counts as finished, so a missed day cannot strand the plan.
    val canStartNextWeek: Boolean = false,
    val canAddWeek: Boolean = false,
    val todayAdjustment: TodayAdjustmentKind? = null,
    val todayPreference: TrainingPreference? = null,
    val hasMemory: Boolean = false,
    // Empty for any week but the one being trained: an older week is a record.
    val freeDays: List<FreeDay> = emptyList()
) {
    // What "Build my own week" would take away: every workout nothing was
    // logged in. Whatever was trained stays, whenever it was.
    val untrainedDays: List<WeeklyPlanDay> get() = days.filterNot { it.day.hasPerformedWork }

    // Never a completed day, so nothing finished can be offered as the next
    // session; null once the week is done, which leads to the next week. A day
    // that has passed is offered only while the week is still running: once its
    // dates have run out that day is a record and cannot be trained.
    val nextWorkout: WeeklyPlanDay?
        get() {
            val upcoming = days.firstOrNull { !it.isPast && !it.day.countsAsCompleted }
            if (upcoming != null || weekHasEnded) return upcoming
            return days.firstOrNull { !it.day.countsAsCompleted }
        }

    val nextWorkoutIsToday: Boolean get() = nextWorkout?.isToday == true

    // The session under way, if there is one: begun and not finished, in a
    // week that can still be trained. The newest, should two be open at once.
    // Whether it has stood too long to count is the clock's to say, since
    // that changes as the screen is looked at.
    val liveSession: WeeklyPlanDay?
        get() = days.takeUnless { weekHasEnded }
            ?.filter { it.day.startedAt != null && it.day.completedAt == null }
            ?.maxByOrNull { it.day.startedAt ?: 0L }
}

val WeeklyPlanDay.sessionClock: SessionClockUi?
    get() = SessionClockUi.of(day.startedAt, day.completedAt)

@HiltViewModel
class WeeklyPlanViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val adjustmentRepository: AdjustmentRepository,
    private val catalog: ExerciseCatalog,
    private val wallClock: WallClock
) : ViewModel() {

    // Absent on home, which shows the newest week; set when opened from Weekly Progress.
    private val requestedWeekNumber: Int? =
        savedStateHandle.get<Int>(Screen.WeekPlan.ARG_WEEK_NUMBER)?.takeIf { it > 0 }

    private val _uiState = MutableStateFlow(WeeklyPlanUiState())
    val uiState: StateFlow<WeeklyPlanUiState> = _uiState.asStateFlow()

    private var outcomes: Map<Long, SessionOutcome> = emptyMap()
    private var adjustedDayIds: Set<Long> = emptySet()
    private var user: UserProfile? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val profile = userRepository.getCurrentUser()
            user = profile
            val newest = profile?.let { userRepository.getLatestWeeklyWorkoutPlan(it.id) }
            // Two weeks at most, and usually the same one twice: hydrating every
            // week stored made opening the screen cost more with every week trained.
            val stored = when {
                profile == null -> null
                requestedWeekNumber == null || requestedWeekNumber == newest?.weekNumber -> newest
                else -> userRepository.getWeeklyWorkoutPlan(profile.id, requestedWeekNumber)
            }

            _uiState.value = if (stored == null) {
                WeeklyPlanUiState(hasLoaded = true, hasPlan = false)
            } else {
                val dayIds = stored.workoutDays.map { it.id }
                outcomes = adjustmentRepository.getOutcomes(dayIds).associateBy { it.workoutDayId }
                adjustedDayIds = adjustmentRepository.getActiveAdjustments(dayIds)
                    .map { it.workoutDayId }
                    .toSet()
                stateFor(
                    plan = stored,
                    isCurrentWeek = stored.weekNumber == newest?.weekNumber,
                    // Read off the newest week, not the one being looked at: an old
                    // week is always finished and says nothing about the plan.
                    canAddWeek = newest?.isReadyForTheNextWeek() ?: false,
                    outcomes = outcomes,
                    adjustedDayIds = adjustedDayIds,
                    user = user,
                    catalog = catalog
                ).withMemory(user)
            }
        }
    }

    // Only ever about today, and only while today is still to be trained: a
    // card about a session that is over has nothing to offer.
    private suspend fun WeeklyPlanUiState.withMemory(
        profile: UserProfile?
    ): WeeklyPlanUiState {
        if (profile == null || !isCurrentWeek) return this

        val hasMemory = adjustmentRepository.getPreferences(profile.id).isNotEmpty() ||
            adjustmentRepository.getNotes(profile.id).isNotEmpty()
        val today = days.firstOrNull { it.isToday && !it.isFrozen && outcomes[it.day.id] == null }
            ?: return copy(hasMemory = hasMemory)

        val adjustment = when (adjustmentRepository.getActiveAdjustment(today.day.id)?.reason) {
            AdjustmentReason.LESS_TIME -> TodayAdjustmentKind.SHORTER
            AdjustmentReason.EQUIPMENT_UNAVAILABLE -> TodayAdjustmentKind.ALTERNATIVE
            null -> null
        }

        return copy(
            hasMemory = hasMemory,
            todayAdjustment = adjustment,
            todayPreference = if (adjustment == null) {
                adjustmentRepository.getPreference(
                    userId = profile.id,
                    kind = PreferenceKind.TIME_LIMIT,
                    weekday = WorkoutWeek.isoWeekdayOf(today.dateMillis)
                )
            } else {
                null
            }
        )
    }

    // Sessions swap; the weekday slots themselves never move.
    fun moveDay(from: Int, to: Int) {
        val state = _uiState.value
        if (!state.hasPlan) return

        val plan = state.plan
        val reordered = reorderedDays(plan.workoutDays, from, to)
        if (reordered == plan.workoutDays) return

        _uiState.value = stateFor(
            plan = plan.copy(workoutDays = reordered.sortedBy { it.dayNumber }),
            canAddWeek = state.canAddWeek,
            isCurrentWeek = state.isCurrentWeek,
            outcomes = outcomes,
            adjustedDayIds = adjustedDayIds,
            user = user,
            catalog = catalog
        ).copy(hasMemory = state.hasMemory)

        viewModelScope.launch {
            val before = plan.workoutDays.associateBy { it.id }
            reordered
                .filter { before[it.id]?.dayNumber != it.dayNumber }
                .forEach { userRepository.updateWorkoutDay(it, plan.id) }
            // The cards describe the session sitting in today's slot, which the
            // drag may have changed.
            _uiState.value = _uiState.value.withMemory(user)
        }
    }

    fun deleteDay(dayId: Long) {
        val state = _uiState.value
        val target = state.days.firstOrNull { it.day.id == dayId } ?: return
        if (!state.isCurrentWeek || !target.canBeDeleted) return
        viewModelScope.launch {
            userRepository.deleteWorkoutDays(listOf(dayId), state.plan.id, wallClock.nowMillis())
            refresh()
        }
    }

    // The same workout on another day, with nothing of how the first one went.
    fun duplicateDay(dayId: Long, toDayNumber: Int) {
        val state = _uiState.value
        val profile = user ?: return
        val source = state.plan.workoutDays.firstOrNull { it.id == dayId } ?: return
        if (state.freeDays.none { it.dayNumber == toDayNumber }) return
        viewModelScope.launch {
            userRepository.saveEditedDay(
                source.unlogged().copy(dayNumber = toDayNumber).described(profile, catalog),
                state.plan.id,
                wallClock.nowMillis()
            )
            refresh()
        }
    }

    // Leaves the week holding only what was trained, for the client to fill.
    fun buildMyOwnWeek() {
        val state = _uiState.value
        if (!state.isCurrentWeek) return
        val untrained = state.untrainedDays.map { it.day.id }
        if (untrained.isEmpty()) return
        viewModelScope.launch {
            userRepository.deleteWorkoutDays(untrained, state.plan.id, wallClock.nowMillis())
            refresh()
        }
    }

    companion object {
        private const val LAST_ISO_DAY = 7

        // A finished session stays put, and nothing may be dragged across it.
        fun reorderedDays(days: List<WorkoutDay>, from: Int, to: Int): List<WorkoutDay> {
            if (from == to || from !in days.indices || to !in days.indices) return days
            val crossed = if (from < to) from..to else to..from
            if (crossed.any { days[it].status == WorkoutStatus.COMPLETED }) return days

            val slots = days.map { it.dayNumber }
            val moved = days.toMutableList().apply { add(to, removeAt(from)) }
            return moved.mapIndexed { index, day -> day.copy(dayNumber = slots[index]) }
        }

        fun stateFor(
            plan: WeeklyWorkoutPlan,
            isCurrentWeek: Boolean = true,
            // A fact about the newest week, whatever week is being read: appending
            // while one is still being trained would move home onto the copy.
            canAddWeek: Boolean? = null,
            nowMillis: Long = System.currentTimeMillis(),
            outcomes: Map<Long, SessionOutcome> = emptyMap(),
            adjustedDayIds: Set<Long> = emptySet(),
            user: UserProfile? = null,
            catalog: ExerciseCatalog? = null,
            zone: TimeZone = TimeZone.getDefault()
        ): WeeklyPlanUiState {
            val start = plan.weekStartDate(zone)
            val readyForTheNext = plan.isReadyForTheNextWeek(nowMillis, zone)

            val today = WorkoutWeek.startOfDay(nowMillis, zone)
            val taken = plan.workoutDays.map { it.dayNumber }.toSet()

            return WeeklyPlanUiState(
                plan = plan,
                days = plan.workoutDays.map {
                    val date = WorkoutWeek.dateOfDay(start, it.dayNumber)
                    WeeklyPlanDay(
                        day = it,
                        dateMillis = date,
                        isToday = date == today,
                        isPast = date < today,
                        finishKind = outcomes[it.id]?.finishKind,
                        isAdjusted = it.id in adjustedDayIds,
                        minutes = if (user != null && catalog != null) {
                            it.remainingMinutes(user, catalog)
                        } else {
                            it.duration
                        },
                        exerciseCount = it.derivedExerciseCount(),
                        equipment = catalog?.let { entries -> it.derivedEquipment(entries) }
                            ?: it.equipment
                    )
                },
                weekStartMillis = start,
                weekEndMillis = WorkoutWeek.dateOfDay(start, LAST_ISO_DAY),
                weekHasEnded = WorkoutWeek.hasEnded(start, nowMillis, zone),
                hasLoaded = true,
                hasPlan = true,
                isCurrentWeek = isCurrentWeek,
                canStartNextWeek = readyForTheNext,
                canAddWeek = canAddWeek ?: readyForTheNext,
                freeDays = if (!isCurrentWeek) {
                    emptyList()
                } else {
                    (1..LAST_ISO_DAY)
                        .filterNot { it in taken }
                        .map { FreeDay(it, WorkoutWeek.dateOfDay(start, it)) }
                        .filter { it.dateMillis >= today }
                }
            )
        }
    }
}
