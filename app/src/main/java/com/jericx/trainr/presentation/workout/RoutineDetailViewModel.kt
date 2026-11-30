package com.jericx.trainr.presentation.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.purchases.AdjustmentAllowance
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.ElapsedClock
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.AdjustmentProposal
import com.jericx.trainr.domain.unstuck.AppliedAdjustment
import com.jericx.trainr.domain.unstuck.ChangeKind
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.UndoResult
import com.jericx.trainr.domain.unstuck.SessionOutcome
import com.jericx.trainr.presentation.workout.model.ExerciseTimerUi
import com.jericx.trainr.presentation.workout.model.RestTimerUi
import com.jericx.trainr.presentation.workout.model.ExerciseUi
import com.jericx.trainr.presentation.workout.model.ExpandedTutorialUi
import com.jericx.trainr.presentation.workout.model.AdjustedBannerUi
import com.jericx.trainr.presentation.workout.model.RoutineUi
import com.jericx.trainr.presentation.workout.model.derivedEquipment
import com.jericx.trainr.presentation.workout.model.measuredSet
import com.jericx.trainr.presentation.workout.model.remainingMinutes
import com.jericx.trainr.presentation.workout.model.visibleExercises
import com.jericx.trainr.presentation.workout.model.toRoutineUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.presentation.workout.util.weekStartDate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RoutineDetailUiState(
    val routine: RoutineUi,
    val equipment: List<String>,
    val dateMillis: Long,
    val timer: ExerciseTimerUi? = null,
    // The pause after a ticked set. Its own state because it is its own thing:
    // nobody starts it, and it never writes anything.
    val rest: RestTimerUi? = null,
    // One at a time: each player is a WebView that lives as long as its section is open.
    val expandedVideo: ExpandedTutorialUi? = null,
    val expandedHowTo: ExpandedTutorialUi? = null,
    val dayNumber: Int = 1,
    val weekNumber: Int = 1,
    val completesTheWeek: Boolean = false,
    // Which units the client reads and writes; storage stays metric.
    val unitSystem: UnitSystem = UnitSystem.Default,
    // False until the stored routine has been read: nothing is drawn before then,
    // and the completion guard must not read the load as finishing the day.
    val isLoaded: Boolean = true,
    val outcome: SessionOutcome? = null,
    val isConfirmingFinishEarly: Boolean = false,
    val saveFailed: Boolean = false,
    val activeAdjustment: AppliedAdjustment? = null,
    val adjustedBanner: AdjustedBannerUi? = null,
    val showAdjustSheet: Boolean = false,
    val isPickingExercise: Boolean = false,
    val scrollToPosition: Int? = null,
    val undoKeptSets: Int? = null,
    // A day in a week that is over is a record: nothing on it may be written.
    val isReadOnly: Boolean = false,
    // The same estimate the plan card and the time presets use; null only
    // without a profile to estimate for, when the header sums the cards.
    val totalMinutes: Int? = null
) {
    val hasRemainingWork: Boolean
        get() = !isReadOnly && outcome?.finishKind != FinishKind.FULL &&
            routine.hasUnperformedWork
}

data class SessionSavedEvent(
    val dayNumber: Int,
    val weekNumber: Int,
    val performedExercises: Int,
    val plannedExercises: Int
)

@HiltViewModel
class RoutineDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val adjustmentRepository: AdjustmentRepository,
    private val allowance: AdjustmentAllowance,
    private val catalog: ExerciseCatalog,
    private val clock: ElapsedClock,
    private val wallClock: WallClock
) : ViewModel() {

    private val requestedDayNumber: Int =
        savedStateHandle[Screen.RoutineDetail.ARG_DAY_NUMBER]
            ?: SampleWorkoutData.DEFAULT_DAY_NUMBER

    // A day opened from an earlier week must load that week's routine, not the
    // same weekday of the newest one.
    private val requestedWeekNumber: Int? =
        savedStateHandle.get<Int>(Screen.RoutineDetail.ARG_WEEK_NUMBER)?.takeIf { it > 0 }

    private val _uiState = MutableStateFlow(
        RoutineDetailUiState(
            routine = RoutineUi(title = "", exercises = emptyList()),
            equipment = emptyList(),
            dateMillis = 0L,
            dayNumber = requestedDayNumber,
            isLoaded = false
        )
    )
    val uiState: StateFlow<RoutineDetailUiState> = _uiState.asStateFlow()

    // Fires once per save and is never rebuilt from stored state, so a screen
    // restored after process death does not navigate a second time.
    private val _savedEvents = Channel<SessionSavedEvent>(Channel.BUFFERED)
    val savedEvents: Flow<SessionSavedEvent> = _savedEvents.receiveAsFlow()

    // The end of a countdown is the only thing the screen has to announce, and
    // a screen that was away for it has nothing to catch up on.
    private val _timerFinished = MutableSharedFlow<Unit>()
    val timerFinished: SharedFlow<Unit> = _timerFinished.asSharedFlow()

    private val _restFinished = MutableSharedFlow<Unit>()
    val restFinished: SharedFlow<Unit> = _restFinished.asSharedFlow()

    private var tickJob: Job? = null
    private var restJob: Job? = null
    private var finishJob: Job? = null

    // Null until the stored day is read, so nothing persists rows that do not exist.
    private var storedDay: WorkoutDay? = null
    private var weeklyPlanId = 0L

    init {
        refresh()
    }

    // Re-reads the stored day without losing what the screen is doing: the
    // timer, the open tutorial and the scroll request all survive. The date is
    // read again with it, so a screen left open past the end of its week stops
    // being writable rather than keeping the answer it loaded with.
    fun refresh() {
        viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val user = userRepository.getCurrentUser()
        val units = user?.weightUnits ?: UnitSystem.Default
        val plan = user?.let { profile ->
            val plans = userRepository.getWeeklyWorkoutPlans(profile.id).first()
            if (requestedWeekNumber == null) {
                plans.maxByOrNull { it.weekNumber }
            } else {
                plans.firstOrNull { it.weekNumber == requestedWeekNumber }
            }
        }
        val index = plan?.workoutDays
            ?.indexOfFirst { it.dayNumber == requestedDayNumber } ?: -1

        if (plan == null || index < 0) {
            _uiState.update { it.copy(isLoaded = true, unitSystem = units) }
            return
        }

        val day = plan.workoutDays[index]
        storedDay = day
        weeklyPlanId = plan.id
        // History stops at this day's own completion, so a finished day
        // reviewed later still shows what "previous" meant at the time.
        val before = day.completedAt ?: Long.MAX_VALUE
        val previousByKey = day.exercises
            .filter { it.exerciseKey.isNotBlank() }
            .associate {
                it.exerciseKey to userRepository.getPreviousSets(
                    plan.userId, it.exerciseKey, day.id, before
                )
            }
            .filterValues { sets -> sets.isNotEmpty() }
        val adjustment = adjustmentRepository.getActiveAdjustment(day.id)
        val weekStart = plan.weekStartDate()

        val routine = day.toRoutineUi(previousByKey, catalog, user?.injuries.orEmpty(), user)
        val timer = survivingTimer(routine)
        val rest = survivingRest(routine)
        _uiState.update {
            it.copy(
                unitSystem = units,
                routine = routine,
                timer = timer,
                rest = rest,
                expandedVideo = surviving(it.expandedVideo, routine),
                expandedHowTo = surviving(it.expandedHowTo, routine),
                equipment = day.derivedEquipment(catalog),
                totalMinutes = user?.let { profile -> day.remainingMinutes(profile, catalog) },
                dateMillis = WorkoutWeek.dateOfDay(weekStart, day.dayNumber),
                dayNumber = index + 1,
                weekNumber = plan.weekNumber,
                completesTheWeek = completesTheWeek(plan.workoutDays, index + 1),
                outcome = adjustmentRepository.getOutcome(day.id),
                activeAdjustment = adjustment,
                adjustedBanner = adjustment?.let { applied -> bannerFor(applied.proposal, day) },
                // The note belongs to one undo, not to whatever the day shows next.
                undoKeptSets = null,
                isReadOnly = WorkoutWeek.hasEnded(weekStart, wallClock.nowMillis()),
                isLoaded = true
            )
        }
    }

    private val isReadOnly: Boolean get() = _uiState.value.isReadOnly

    fun openAdjustSheet() {
        if (isReadOnly) return
        _uiState.update { it.copy(showAdjustSheet = true, isPickingExercise = false) }
    }

    // A note asking how a movement is done has already answered the sheet's
    // first question, so it opens on the exercises.
    fun openExercisePicker() {
        if (isReadOnly) return
        _uiState.update { it.copy(showAdjustSheet = true, isPickingExercise = true) }
    }

    fun dismissAdjustSheet() {
        _uiState.update { it.copy(showAdjustSheet = false, isPickingExercise = false) }
    }

    // "Show me how" is the existing tutorial on the card, not a new screen.
    fun showHowTo(position: Int) {
        val exercise = _uiState.value.routine.exercises
            .firstOrNull { it.position == position } ?: return
        val hasSteps = exercise.steps.isNotEmpty()
        val opened = ExpandedTutorialUi(position, exercise.exerciseId)
        _uiState.update {
            it.copy(
                showAdjustSheet = false,
                isPickingExercise = false,
                expandedHowTo = if (hasSteps) opened else it.expandedHowTo,
                expandedVideo = if (hasSteps) it.expandedVideo else opened,
                scrollToPosition = position
            )
        }
    }

    // The key, not the position: a replaced exercise is a new row whose place
    // in the day only the stored plan knows.
    fun showHowToFor(exerciseKey: String) {
        val index = storedDay?.visibleExercises?.indexOfFirst { it.exerciseKey == exerciseKey }
        if (index == null || index < 0) return
        showHowTo(index + 1)
    }

    fun scrolled() {
        _uiState.update { it.copy(scrollToPosition = null) }
    }

    fun undoAdjustment() {
        if (isReadOnly) return
        val adjustment = _uiState.value.activeAdjustment ?: return

        viewModelScope.launch {
            val result = adjustmentRepository.undo(adjustment.id, System.currentTimeMillis())
            if (result is UndoResult.Restored) allowance.restore(adjustment.proposal.proposalId)
            val kept = (result as? UndoResult.Restored)?.keptPerformedSubstituteSets ?: 0
            read()
            if (result is UndoResult.Restored) reopen()
            _uiState.update { it.copy(undoKeptSets = kept.takeIf { count -> count > 0 }) }
        }
    }

    private fun bannerFor(proposal: AdjustmentProposal, day: WorkoutDay): AdjustedBannerUi {
        val replaced = proposal.changes.firstOrNull { it.kind == ChangeKind.REPLACE_UNPERFORMED }
        if (replaced != null) {
            return AdjustedBannerUi(
                messageRes = R.string.adjusted_replaced_banner_format,
                fromName = day.nameOf(replaced.before.catalogKey),
                toName = replaced.after?.catalogKey?.let { day.nameOf(it) }.orEmpty()
            )
        }
        // The review orders its regions the same way, and one day cannot be
        // described twice in two orders.
        val regions = proposal.changes
            .mapNotNull { catalog[it.before.catalogKey]?.primary?.region }
            .distinct()
            .sorted()
        val omitted = proposal.changes.any { it.kind == ChangeKind.OMIT_UNPERFORMED }
        return if (omitted || regions.isEmpty()) {
            AdjustedBannerUi(messageRes = R.string.adjusted_reduced_banner)
        } else {
            AdjustedBannerUi(
                messageRes = R.string.adjusted_time_banner_format,
                regions = regions
            )
        }
    }

    private fun WorkoutDay.nameOf(catalogKey: String): String =
        exercises.firstOrNull { it.exerciseKey == catalogKey }?.name
            ?: catalog[catalogKey]?.name.orEmpty()

    fun toggleExercise(position: Int) {
        if (isReadOnly) return
        reopen()
        val routine = _uiState.value.routine.toggleCompleted(position)
        val nowCompleted = routine.exercises.any { it.position == position && it.isCompleted }

        _uiState.update { it.copy(routine = routine) }
        if (nowCompleted) clearTimerOf(position)
        persistExerciseCompleted(position, nowCompleted)
    }

    fun updateSet(position: Int, set: ExerciseSet) {
        if (isReadOnly) return
        val was = completionOf(position)
        val wasTicked = tickOf(position, set.setNumber)
        if (set.isCompleted != wasTicked) reopen()
        _uiState.update { it.copy(routine = it.routine.updateSet(position, set)) }
        reconcileCompletion(position, was)
        when {
            set.isCompleted && wasTicked == false -> restAfter(position, set.setNumber)
            !set.isCompleted && wasTicked == true -> takeBackRestOf(position, set.setNumber)
        }

        val exercise = storedExerciseAt(position) ?: return
        // The state holds the origin-stamped copy; the row only knows the numbers.
        val stamped = _uiState.value.routine.exercises.firstOrNull { it.position == position }
            ?.sets?.firstOrNull { it.setNumber == set.setNumber } ?: return
        if (stamped.id == 0L) return
        viewModelScope.launch { userRepository.updateExerciseSet(stamped, exercise.id) }
    }

    fun addSet(position: Int) {
        if (isReadOnly) return
        reopen()
        val was = completionOf(position)
        _uiState.update { it.copy(routine = it.routine.addSet(position)) }
        reconcileCompletion(position, was)

        val exercise = storedExerciseAt(position) ?: return
        val added = _uiState.value.routine.exercises
            .first { it.position == position }.sets.last()
        viewModelScope.launch {
            val id = userRepository.addExerciseSet(added, exercise.id)
            // Patch only the id: the user may already be typing into the row.
            _uiState.update { state ->
                val current = state.routine.exercises.first { it.position == position }
                    .sets.first { it.setNumber == added.setNumber }
                state.copy(routine = state.routine.updateSet(position, current.copy(id = id)))
            }
        }
    }

    // Deletion is keyed by set number, not instance: the row that reports the
    // swipe may hold a set from before a reload replaced every instance.
    fun deleteSet(position: Int, setNumber: Int) {
        if (isReadOnly) return
        val sets = _uiState.value.routine.exercises
            .firstOrNull { it.position == position }?.sets ?: return
        val set = sets.firstOrNull { it.setNumber == setNumber } ?: return

        reopen()
        val was = completionOf(position)
        _uiState.update { it.copy(routine = it.routine.removeSet(position, setNumber)) }
        reconcileCompletion(position, was)

        val exercise = storedExerciseAt(position) ?: return
        if (set.id == 0L) return
        viewModelScope.launch {
            userRepository.deleteExerciseSet(set.id)
            // The renumbered rows are written back, so order survives a reload.
            _uiState.value.routine.exercises.first { it.position == position }
                .sets.filter { it.id != 0L }
                .forEach { userRepository.updateExerciseSet(it, exercise.id) }
        }
    }

    fun completeRoutine() {
        if (isReadOnly) return
        cancelTick()
        cancelRest()
        reopen()
        _uiState.update { it.copy(routine = it.routine.completeAll(), timer = null) }

        val day = storedDay ?: return
        val completed = day.copy(
            exercises = day.exercises.map {
                if (it.isOmittedToday) it else it.copy(isCompleted = true)
            }
        )
        storedDay = completed
        viewModelScope.launch {
            completed.visibleExercises.forEach { userRepository.updateWorkoutExercise(it, day.id) }
            persistFilledSets(_uiState.value.routine.exercises.map { it.position })
            persistDayStatus()
            val planned = plannedSetCount()
            val outcome = SessionOutcome(
                workoutDayId = day.id,
                finishKind = FinishKind.FULL,
                finishedAt = System.currentTimeMillis(),
                performedSetCount = planned,
                plannedSetCount = planned
            )
            adjustmentRepository.saveOutcome(outcome)
            _uiState.update { it.copy(outcome = outcome) }
        }
    }

    fun askToFinishEarly() {
        if (isReadOnly) return
        _uiState.update { it.copy(isConfirmingFinishEarly = true, saveFailed = false) }
    }

    fun keepTraining() {
        _uiState.update { it.copy(isConfirmingFinishEarly = false, saveFailed = false) }
    }

    // Saves what was logged and nothing more: no set is filled and no exercise
    // is ticked, so the record reads back as the work actually done.
    fun finishEarly() {
        if (isReadOnly || finishJob?.isActive == true) return
        cancelTick()
        cancelRest()
        _uiState.update { it.copy(timer = null) }

        val day = storedDay ?: return
        finishJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sets = _uiState.value.routine.exercises.flatMap { it.sets }
            val finished = day.copy(
                status = WorkoutStatus.COMPLETED,
                completedAt = day.completedAt ?: now
            )
            val outcome = SessionOutcome(
                workoutDayId = day.id,
                finishKind = FinishKind.PARTIAL,
                finishedAt = now,
                performedSetCount = sets.count { it.isCompleted },
                plannedSetCount = sets.count { it.omittedBy == null }
            )
            val saved = runCatching {
                userRepository.updateWorkoutDay(finished, weeklyPlanId)
                adjustmentRepository.saveOutcome(outcome)
            }
            if (saved.isFailure) {
                // Two writes, no transaction: put the day back so home does not
                // show a completed chip for a session that was never saved.
                runCatching { userRepository.updateWorkoutDay(day, weeklyPlanId) }
                _uiState.update { it.copy(saveFailed = true) }
                return@launch
            }

            storedDay = finished
            _uiState.update {
                it.copy(outcome = outcome, isConfirmingFinishEarly = false, saveFailed = false)
            }
            val routine = _uiState.value.routine
            _savedEvents.send(
                SessionSavedEvent(
                    dayNumber = _uiState.value.dayNumber,
                    weekNumber = _uiState.value.weekNumber,
                    performedExercises = routine.performedExerciseCount,
                    plannedExercises = routine.plannedExerciseCount
                )
            )
        }
    }

    fun retryFinishEarly() = finishEarly()

    // Clears the ticks and the logged numbers; the prescribed targets were
    // never overwritten, so they need no restoring.
    fun clearProgress() {
        if (isReadOnly) return
        cancelTick()
        cancelRest()
        reopen(anyOutcome = true)
        _uiState.update { it.copy(routine = it.routine.clearProgress(), timer = null) }

        val day = storedDay ?: return
        val cleared = day.copy(exercises = day.exercises.map { it.copy(isCompleted = false) })
        storedDay = cleared
        viewModelScope.launch {
            cleared.exercises.forEach { userRepository.updateWorkoutExercise(it, day.id) }
            persistFilledSets(_uiState.value.routine.exercises.map { it.position })
            persistDayStatus()
            if (adjustmentRepository.withdrawUndoneSubstitutes(day.id) > 0) read()
        }
    }

    // One timer at a time: starting an exercise replaces whatever was running.
    fun startTimer(exercise: ExerciseUi) {
        if (isReadOnly) return
        cancelTick()
        // Starting a movement's own countdown is starting the movement, and
        // the rest before it is over.
        cancelRest()
        // A held set is timed by its own span: the minutes on the card are the
        // whole block rounded up, and the countdown's length is what gets logged.
        val countdown = exercise.measuredSet?.targetSeconds
            ?: (exercise.minutes * SECONDS_PER_MINUTE)
        _uiState.update {
            it.copy(
                timer = ExerciseTimerUi.running(
                    position = exercise.position,
                    exerciseId = exercise.exerciseId,
                    totalSeconds = countdown,
                    nowMillis = clock.elapsedMillis()
                )
            )
        }
        tickJob = viewModelScope.launch { tick() }
    }

    fun pauseTimer() {
        cancelTick()
        _uiState.update { state -> state.copy(timer = state.timer?.paused(clock.elapsedMillis())) }
    }

    fun resumeTimer() {
        val timer = _uiState.value.timer ?: return
        if (timer.isFinished) return

        cancelTick()
        _uiState.update { state -> state.copy(timer = timer.resumed(clock.elapsedMillis())) }
        tickJob = viewModelScope.launch { tick() }
    }

    fun stopTimer() {
        cancelTick()
        _uiState.update { it.copy(timer = null) }
    }

    fun resetTimer() {
        cancelTick()
        _uiState.update { state -> state.copy(timer = state.timer?.reset()) }
    }

    // Nobody presses start on a rest: ticking a set is saying it is over, so
    // the countdown begins there. It does not begin when the tick ended the
    // session, when the movement has no rest, or when the set was one half of
    // a superset round and the other half is still to do. Then the screen
    // moves to that movement instead, because that is what comes next.
    private fun restAfter(position: Int, setNumber: Int) {
        val routine = _uiState.value.routine
        val exercise = routine.exercises.firstOrNull { it.position == position } ?: return
        cancelRest()
        if (!routine.hasUnperformedWork) return

        val next = routine.nextInRound(exercise, setNumber)
        if (next != null) {
            _uiState.update { it.copy(scrollToPosition = next.position) }
            return
        }
        if (exercise.restSeconds <= 0) return
        _uiState.update {
            it.copy(
                rest = RestTimerUi.started(
                    exerciseId = exercise.exerciseId,
                    setNumber = setNumber,
                    seconds = exercise.restSeconds,
                    nowMillis = clock.elapsedMillis()
                )
            )
        }
        restJob = viewModelScope.launch { restTick() }
    }

    // Un-ticking the set that started a rest takes the rest back with it.
    private fun takeBackRestOf(position: Int, setNumber: Int) {
        val rest = _uiState.value.rest ?: return
        val exercise = _uiState.value.routine.exercises.firstOrNull { it.position == position }
        if (exercise?.exerciseId == rest.exerciseId && rest.setNumber == setNumber) cancelRest()
    }

    fun skipRest() = cancelRest()

    fun extendRest() {
        _uiState.update { state ->
            state.copy(rest = state.rest?.extended(REST_STEP_SECONDS, clock.elapsedMillis()))
        }
    }

    private fun cancelRest() {
        restJob?.cancel()
        restJob = null
        _uiState.update { it.copy(rest = null) }
    }

    private suspend fun restTick() {
        while (true) {
            val rest = _uiState.value.rest ?: return
            val advanced = rest.advanced(clock.elapsedMillis())
            if (advanced.remainingSeconds <= 0) {
                _uiState.update { it.copy(rest = null) }
                _restFinished.emit(Unit)
                return
            }
            _uiState.update { it.copy(rest = advanced) }
            delay(TICK_MILLIS)
        }
    }

    // A rest outlives a reload, but not the movement it followed: an
    // adjustment can take that movement out of today.
    private fun survivingRest(routine: RoutineUi): RestTimerUi? {
        val rest = _uiState.value.rest ?: return null
        if (routine.exercises.any { it.exerciseId == rest.exerciseId }) return rest
        restJob?.cancel()
        restJob = null
        return null
    }

    fun toggleVideo(position: Int) {
        _uiState.update { it.copy(expandedVideo = it.toggled(it.expandedVideo, position)) }
    }

    // Kept apart from the video: collapsing the section should not also lose
    // the player someone left open inside it.
    fun toggleHowTo(position: Int) {
        _uiState.update { it.copy(expandedHowTo = it.toggled(it.expandedHowTo, position)) }
    }

    private fun RoutineDetailUiState.toggled(
        open: ExpandedTutorialUi?,
        position: Int
    ): ExpandedTutorialUi? {
        val exercise = routine.exercises.firstOrNull { it.position == position } ?: return null
        val opening = ExpandedTutorialUi(position, exercise.exerciseId)
        return opening.takeIf { it != open }
    }

    private fun cancelTick() {
        tickJob?.cancel()
        tickJob = null
    }

    // Hiding a control must not leave what it controls running.
    private fun clearTimerOf(position: Int) {
        if (_uiState.value.timer?.position != position) return
        cancelTick()
        _uiState.update { it.copy(timer = null) }
    }

    // Nobody may be shown the form for a movement that has left their session:
    // an adjustment, or undoing one, can leave another exercise where a
    // tutorial was opened, and the player may not stay behind on the old one.
    private fun surviving(open: ExpandedTutorialUi?, routine: RoutineUi): ExpandedTutorialUi? =
        open?.takeIf { tutorial ->
            routine.exercises.any {
                it.position == tutorial.position && it.exerciseId == tutorial.exerciseId
            }
        }

    // The timer outlives a reload, but only on its own exercise: an adjustment
    // can leave a different movement where it was started, and a hold must
    // never be logged against a set nobody did.
    private fun survivingTimer(routine: RoutineUi): ExerciseTimerUi? {
        val timer = _uiState.value.timer ?: return null
        val standing = routine.exercises.firstOrNull { it.position == timer.position }
        if (standing?.exerciseId == timer.exerciseId) return timer
        cancelTick()
        return null
    }

    private suspend fun tick() {
        while (true) {
            val timer = _uiState.value.timer ?: return
            val advanced = timer.advanced(clock.elapsedMillis())

            if (advanced.remainingSeconds <= 0) {
                finish(timer)
                return
            }
            _uiState.update { it.copy(timer = advanced) }
            delay(TICK_MILLIS)
        }
    }

    // Running out ends the countdown and says so. It ticks nothing and never
    // writes a rep or a weight; the one number it may leave is the time it
    // measured, on a set that is itself a span of time.
    private suspend fun finish(timer: ExerciseTimerUi) {
        _uiState.update {
            it.copy(
                routine = it.routine.logMeasuredSeconds(timer.position, timer.totalSeconds),
                timer = timer.finished()
            )
        }
        persistFilledSets(listOf(timer.position))
        _timerFinished.emit(Unit)
    }

    private fun completionOf(position: Int): Boolean? =
        _uiState.value.routine.exercises.firstOrNull { it.position == position }?.isCompleted

    private fun tickOf(position: Int, setNumber: Int): Boolean? =
        _uiState.value.routine.exercises.firstOrNull { it.position == position }
            ?.sets?.firstOrNull { it.setNumber == setNumber }?.isCompleted

    // A corrected number is not new work, so it leaves the day closed; starting
    // over is, and takes the full outcome with it.
    private fun reopen(anyOutcome: Boolean = false) {
        val day = storedDay ?: return
        val kind = _uiState.value.outcome?.finishKind ?: return
        if (!anyOutcome && kind != FinishKind.PARTIAL) return
        storedDay = day.copy(completedAt = null)
        _uiState.update { it.copy(outcome = null) }
        viewModelScope.launch {
            adjustmentRepository.deleteOutcome(day.id)
            persistDayStatus()
        }
    }

    private fun reconcileCompletion(position: Int, was: Boolean?) {
        val now = completionOf(position) ?: return
        if (now == was) return
        if (now) clearTimerOf(position)
        persistExerciseCompleted(position, now)
    }

    // A card's position counts the exercises still in today's session; the
    // stored day also holds the ones an adjustment omitted, so the two lists
    // index differently and only the visible one may be counted from.
    private fun storedIndexAt(position: Int): Int {
        val day = storedDay ?: return -1
        val target = day.visibleExercises.getOrNull(position - 1) ?: return -1
        return day.exercises.indexOfFirst { it === target }
    }

    private fun storedExerciseAt(position: Int): WorkoutExercise? =
        storedDay?.exercises?.getOrNull(storedIndexAt(position))

    private fun persistExerciseCompleted(position: Int, completed: Boolean) {
        val day = storedDay ?: return
        val storedIndex = storedIndexAt(position)
        val exercise = storedExerciseAt(position)?.copy(isCompleted = completed) ?: return

        storedDay = day.copy(
            exercises = day.exercises.mapIndexed { index, e ->
                if (index == storedIndex) exercise else e
            }
        )
        viewModelScope.launch {
            userRepository.updateWorkoutExercise(exercise, day.id)
            // Un-ticking clears the marks on the sets, which must reach the record too.
            persistFilledSets(listOf(position))
            persistDayStatus()
        }
    }

    // Completing writes the prescription onto sets never filled in, so the day
    // reads back the same way for the PREVIOUS column and next week's progression.
    private suspend fun persistFilledSets(positions: List<Int>) {
        var day = storedDay ?: return
        positions.forEach { position ->
            val storedIndex = storedIndexAt(position)
            val stored = day.exercises.getOrNull(storedIndex) ?: return@forEach
            val logged = _uiState.value.routine.exercises
                .firstOrNull { it.position == position }?.sets.orEmpty()
            val before = stored.sets.associateBy { it.id }

            logged
                .filter { it.id != 0L && before[it.id] != it }
                .forEach { userRepository.updateExerciseSet(it, stored.id) }

            day = day.copy(
                exercises = day.exercises.mapIndexed { index, exercise ->
                    if (index != storedIndex) {
                        exercise
                    } else {
                        // The omitted rows are not on screen and must survive:
                        // undo puts them back.
                        exercise.copy(
                            sets = (exercise.sets.filter { it.omittedBy != null } + logged)
                                .sortedBy { it.setNumber }
                        )
                    }
                }
            )
        }
        storedDay = day
    }

    private fun plannedSetCount(): Int =
        _uiState.value.routine.exercises.flatMap { it.sets }.count { it.omittedBy == null }

    private suspend fun persistDayStatus() {
        val day = storedDay ?: return
        if (_uiState.value.outcome?.finishKind == FinishKind.PARTIAL) return
        val visible = day.visibleExercises
        val status = WorkoutStatus.derived(visible.count { it.isCompleted }, visible.size)
        val updated = day.copy(
            status = status,
            completedAt = if (status == WorkoutStatus.COMPLETED) {
                day.completedAt ?: System.currentTimeMillis()
            } else {
                null
            }
        )

        storedDay = updated
        userRepository.updateWorkoutDay(updated, weeklyPlanId)
    }

    companion object {
        private const val TICK_MILLIS = 1000L
        const val REST_STEP_SECONDS = 15
        private const val SECONDS_PER_MINUTE = 60
        private const val FIRST_WEEK = 1

        fun sampleState(dayNumber: Int = SampleWorkoutData.DEFAULT_DAY_NUMBER): RoutineDetailUiState {
            val days = SampleWorkoutData.weekOne.workoutDays
            val index = days.indexOfFirst { it.dayNumber == dayNumber }.coerceAtLeast(0)
            val day = days[index]

            return RoutineDetailUiState(
                routine = day.toRoutineUi(catalog = SampleWorkoutData.catalog),
                equipment = day.equipment,
                dateMillis = SampleWorkoutData.dateOf(day.dayNumber),
                // "Day 2", not day 3: the design counts workout days, not weekdays.
                dayNumber = index + 1,
                weekNumber = SampleWorkoutData.weekOne.weekNumber,
                completesTheWeek = completesTheWeek(days, index + 1)
            )
        }

        fun completesTheWeek(days: List<WorkoutDay>, dayNumber: Int): Boolean =
            days.filterIndexed { index, _ -> index != dayNumber - 1 }
                .all { it.countsAsCompleted }
    }
}
