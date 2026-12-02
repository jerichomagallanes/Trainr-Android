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
import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.domain.time.TimerAlarm
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.AdjustmentProposal
import com.jericx.trainr.domain.unstuck.AppliedAdjustment
import com.jericx.trainr.domain.unstuck.ChangeKind
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.domain.unstuck.UndoResult
import com.jericx.trainr.domain.unstuck.SessionOutcome
import com.jericx.trainr.presentation.workout.model.RestTimerUi
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import com.jericx.trainr.presentation.workout.model.AdjustedBannerUi
import com.jericx.trainr.presentation.workout.model.RoutineUi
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
    // The pause after a ticked set: the only countdown a workout has. Nobody
    // starts it, and it never writes anything.
    val rest: RestTimerUi? = null,
    // How long the session has taken so far, or took. Null before anything is
    // done, and on a record of a day nobody finished.
    val session: SessionClockUi? = null,
    val dayNumber: Int = 1,
    val weekNumber: Int = 1,
    val completesTheWeek: Boolean = false,
    // Which units the client reads and writes; storage stays metric.
    val unitSystem: UnitSystem = UnitSystem.Default,
    // False until the stored routine has been read: nothing is drawn before then,
    // and the completion guard must not read the load as finishing the day.
    val isLoaded: Boolean = true,
    val outcome: SessionOutcome? = null,
    // Finish was pressed with sets still unticked, and the screen is asking
    // what to do with them.
    val isConfirmingFinish: Boolean = false,
    val saveFailed: Boolean = false,
    val activeAdjustment: AppliedAdjustment? = null,
    val adjustedBanner: AdjustedBannerUi? = null,
    val showAdjustSheet: Boolean = false,
    val isPickingExercise: Boolean = false,
    val scrollToPosition: Int? = null,
    val undoKeptSets: Int? = null,
    // A day in a week that is over is a record: nothing on it may be written.
    val isReadOnly: Boolean = false
) {
    val hasRemainingWork: Boolean
        get() = !isReadOnly && outcome?.finishKind != FinishKind.FULL &&
            routine.hasUnperformedWork

    val isFinishedEarly: Boolean get() = outcome?.finishKind == FinishKind.PARTIAL

    // Finishing is for a day still open: one with every set ticked has already
    // finished itself.
    val canFinish: Boolean get() = isLoaded && !isReadOnly && !routine.isComplete

    // Saving only what was ticked is offered even with nothing ticked: stopping
    // for today because something hurts saves the day as it stands, skipped
    // sets and all. A day already saved that way has nothing more to save.
    val canSaveTicked: Boolean get() = !isFinishedEarly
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
    private val wallClock: WallClock,
    private val timerAlarm: TimerAlarm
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
            dayNumber = requestedDayNumber,
            isLoaded = false
        )
    )
    val uiState: StateFlow<RoutineDetailUiState> = _uiState.asStateFlow()

    // Fires once per save and is never rebuilt from stored state, so a screen
    // restored after process death does not navigate a second time.
    private val _savedEvents = Channel<SessionSavedEvent>(Channel.BUFFERED)
    val savedEvents: Flow<SessionSavedEvent> = _savedEvents.receiveAsFlow()

    // The end of a rest is the only thing the screen has to announce, and a
    // screen that was away for it has nothing to catch up on.
    private val _restFinished = MutableSharedFlow<Unit>()
    val restFinished: SharedFlow<Unit> = _restFinished.asSharedFlow()

    // A movement's own page, by its catalog key: tapping its name, choosing how
    // to perform it, or a note asking how it is done all open it.
    private val _exerciseRequests = Channel<String>(Channel.BUFFERED)
    val exerciseRequests: Flow<String> = _exerciseRequests.receiveAsFlow()

    private var restJob: Job? = null
    private var finishJob: Job? = null

    // Null until the stored day is read, so nothing persists rows that do not exist.
    // The session clock is read off it, so the two cannot disagree.
    private var storedDay: WorkoutDay? = null
        set(value) {
            field = value
            _uiState.update { it.copy(session = value?.let { day -> sessionOf(day, it.isReadOnly) }) }
        }
    private var weeklyPlanId = 0L

    init {
        refresh()
    }

    // Re-reads the stored day without losing what the screen is doing: the rest
    // and the scroll request survive. The date is read again with it, so a
    // screen left open past the end of its week stops being writable rather
    // than keeping the answer it loaded with.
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
        val rest = survivingRest(routine)
        val readOnly = WorkoutWeek.hasEnded(weekStart, wallClock.nowMillis())
        _uiState.update {
            it.copy(
                unitSystem = units,
                routine = routine,
                rest = rest,
                session = sessionOf(day, readOnly),
                dayNumber = index + 1,
                weekNumber = plan.weekNumber,
                completesTheWeek = completesTheWeek(plan.workoutDays, index + 1),
                outcome = adjustmentRepository.getOutcome(day.id),
                activeAdjustment = adjustment,
                adjustedBanner = adjustment?.let { applied -> bannerFor(applied.proposal, day) },
                // The note belongs to one undo, not to whatever the day shows next.
                undoKeptSets = null,
                isReadOnly = readOnly,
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

    // "Show me how" is the movement's own page, the one its name opens.
    fun showHowTo(position: Int) {
        val exercise = _uiState.value.routine.exercises
            .firstOrNull { it.position == position } ?: return
        _uiState.update { it.copy(showAdjustSheet = false, isPickingExercise = false) }
        if (exercise.exerciseKey.isNotBlank()) _exerciseRequests.trySend(exercise.exerciseKey)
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

    // A timed set is ticked like any other: it is done, and its rest begins.
    fun updateSet(position: Int, set: ExerciseSet) {
        if (isReadOnly) return
        val wasTicked = tickOf(position, set.setNumber)
        val was = completionOf(position)
        if (set.isCompleted != wasTicked) reopen()
        _uiState.update { it.copy(routine = it.routine.updateSet(position, set)) }
        reconcileCompletion(position, was)
        when {
            set.isCompleted && wasTicked == false -> {
                beginSession()
                restAfter(position, set.setNumber)
            }
            !set.isCompleted && wasTicked == true -> {
                takeBackRestOf(position, set.setNumber)
                endSessionIfNothingIsDone()
            }
        }

        // Written through the stored copy, which starting over compares against.
        // Written around it, the copy kept the sets as they were read, so a few
        // ticked sets looked already clear and stayed ticked on the record.
        viewModelScope.launch { persistFilledSets(listOf(position)) }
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

    // The rest chosen here is the one the editor writes: the stored exercise's
    // own, which then stands in place of the rest the plan worked out.
    fun setRest(position: Int, seconds: Int) {
        if (isReadOnly) return
        _uiState.update { it.copy(routine = it.routine.withRest(position, seconds)) }
        val day = storedDay ?: return
        val storedIndex = storedIndexAt(position)
        val exercise = storedExerciseAt(position)?.copy(restTime = seconds) ?: return
        storedDay = day.copy(
            exercises = day.exercises.mapIndexed { index, e -> if (index == storedIndex) exercise else e }
        )
        viewModelScope.launch { userRepository.updateWorkoutExercise(exercise, day.id) }
    }

    // Logs every unticked set at its prescription and saves the whole day.
    fun completeRoutine() {
        if (isReadOnly) return
        cancelRest()
        reopen()
        beginSession()
        _uiState.update { it.copy(routine = it.routine.completeAll(), isConfirmingFinish = false) }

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
                finishedAt = wallClock.nowMillis(),
                performedSetCount = planned,
                plannedSetCount = planned
            )
            adjustmentRepository.saveOutcome(outcome)
            _uiState.update { it.copy(outcome = outcome) }
        }
    }

    // Finish asks only while there is something to ask about: with every set
    // ticked the day has finished itself.
    fun askToFinish() {
        if (!_uiState.value.canFinish) return
        _uiState.update { it.copy(isConfirmingFinish = true, saveFailed = false) }
    }

    fun keepTraining() {
        _uiState.update { it.copy(isConfirmingFinish = false, saveFailed = false) }
    }

    // Saves what was logged and nothing more: no set is filled and no exercise
    // is ticked, so the record reads back as the work actually done.
    fun finishEarly() {
        if (isReadOnly || finishJob?.isActive == true) return
        cancelRest()
        _uiState.update { it.copy(isConfirmingFinish = false) }

        val day = storedDay ?: return
        finishJob = viewModelScope.launch {
            val now = wallClock.nowMillis()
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
            _uiState.update { it.copy(outcome = outcome, saveFailed = false) }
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

    // Clears the ticks and the logged numbers; the prescribed targets were
    // never overwritten, so they need no restoring.
    fun clearProgress() {
        if (isReadOnly) return
        cancelRest()
        reopen(anyOutcome = true)
        _uiState.update { it.copy(routine = it.routine.clearProgress()) }

        val day = storedDay ?: return
        // Starting over is not having started: the session clock goes with the ticks.
        val cleared = day.copy(
            startedAt = null,
            exercises = day.exercises.map { it.copy(isCompleted = false) }
        )
        storedDay = cleared
        viewModelScope.launch {
            cleared.exercises.forEach { userRepository.updateWorkoutExercise(it, day.id) }
            persistFilledSets(_uiState.value.routine.exercises.map { it.position })
            persistDayStatus()
            if (adjustmentRepository.withdrawUndoneSubstitutes(day.id) > 0) read()
        }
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
        val rest = RestTimerUi.started(
            exerciseId = exercise.exerciseId,
            setNumber = setNumber,
            seconds = exercise.restSeconds,
            nowMillis = clock.elapsedMillis()
        )
        _uiState.update { it.copy(rest = rest) }
        timerAlarm.setFor(Countdown.REST, rest.endsAtMillis)
        restJob = viewModelScope.launch { restTick() }
    }

    // Un-ticking the set that started a rest takes the rest back with it.
    private fun takeBackRestOf(position: Int, setNumber: Int) {
        val rest = _uiState.value.rest ?: return
        val exercise = _uiState.value.routine.exercises.firstOrNull { it.position == position }
        if (exercise?.exerciseId == rest.exerciseId && rest.setNumber == setNumber) cancelRest()
    }

    fun skipRest() = cancelRest()

    fun extendRest() = moveRestEnd(REST_STEP_SECONDS)

    // Taking time off never runs a rest backwards: one shortened to nothing is
    // over, quietly, as if skipped. Nobody needs telling that a rest they just
    // ended has ended.
    fun shortenRest() = moveRestEnd(-REST_STEP_SECONDS)

    private fun moveRestEnd(seconds: Int) {
        val moved = _uiState.value.rest?.extended(seconds, clock.elapsedMillis()) ?: return
        if (moved.remainingSeconds <= 0) {
            cancelRest()
            return
        }
        _uiState.update { it.copy(rest = moved) }
        timerAlarm.setFor(Countdown.REST, moved.endsAtMillis)
    }

    // The alarm goes with the rest it was set for. With no rest running there
    // is nothing to call off, and a rest that ran out by itself is not called
    // off either: the alarm for it is ringing, or about to.
    private fun cancelRest() {
        restJob?.cancel()
        restJob = null
        if (_uiState.value.rest == null) return
        _uiState.update { it.copy(rest = null) }
        timerAlarm.cancel(Countdown.REST)
    }

    private suspend fun restTick() {
        while (true) {
            val rest = _uiState.value.rest ?: return
            val now = clock.elapsedMillis()
            val advanced = rest.advanced(now)
            if (advanced.remainingSeconds <= 0) {
                _uiState.update { it.copy(rest = null) }
                // A phone that slept through the end comes back to a bar that
                // has gone, not to an alarm for something long over. The lock
                // screen said it when it happened.
                if (now - rest.endsAtMillis < END_HEARD_WITHIN_MILLIS) _restFinished.emit(Unit)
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
        timerAlarm.cancel(Countdown.REST)
        return null
    }

    // The rest belongs to this screen, so its alarm leaves with it.
    override fun onCleared() {
        if (_uiState.value.rest != null) timerAlarm.cancel(Countdown.REST)
        super.onCleared()
    }

    // The clock starts with the first thing done and is not restarted by the
    // second. A start left standing from long ago is the exception: that
    // session is over, and what is done now begins another.
    private fun beginSession() {
        val day = storedDay ?: return
        val now = wallClock.nowMillis()
        val standing = day.startedAt
        if (standing != null && now - standing in 0 until SessionClockUi.STALE_AFTER_MILLIS) return
        storedDay = day.copy(startedAt = now)
        if (day.id == 0L) return
        viewModelScope.launch { userRepository.setSessionStart(day.id, now) }
    }

    // Taking back the only thing done is not having started.
    private fun endSessionIfNothingIsDone() {
        val day = storedDay ?: return
        if (day.startedAt == null) return
        val somethingIsDone = _uiState.value.routine.exercises.any { exercise ->
            exercise.isCompleted || exercise.sets.any { it.isCompleted }
        }
        if (somethingIsDone) return
        storedDay = day.copy(startedAt = null)
        if (day.id == 0L) return
        viewModelScope.launch { userRepository.setSessionStart(day.id, null) }
    }

    // A record keeps the time it took. Only a day still open is being timed.
    private fun sessionOf(day: WorkoutDay, readOnly: Boolean): SessionClockUi? {
        val startedAt = day.startedAt ?: return null
        val endedAt = day.completedAt
        return if (endedAt == null && readOnly) null else SessionClockUi(startedAt, endedAt)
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
    // The stored copy is settled before the first write suspends: settled after,
    // a save still under way could put back an older copy over a later tick.
    private suspend fun persistFilledSets(positions: List<Int>) {
        var day = storedDay ?: return
        val writes = mutableListOf<Pair<ExerciseSet, Long>>()
        positions.forEach { position ->
            val storedIndex = storedIndexAt(position)
            val stored = day.exercises.getOrNull(storedIndex) ?: return@forEach
            val logged = _uiState.value.routine.exercises
                .firstOrNull { it.position == position }?.sets.orEmpty()
            val before = stored.sets.associateBy { it.id }

            writes += logged
                .filter { it.id != 0L && before[it.id] != it }
                .map { it to stored.id }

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
        writes.forEach { (set, exerciseId) -> userRepository.updateExerciseSet(set, exerciseId) }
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
                day.completedAt ?: wallClock.nowMillis()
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
        private const val END_HEARD_WITHIN_MILLIS = 3_000L

        fun sampleState(dayNumber: Int = SampleWorkoutData.DEFAULT_DAY_NUMBER): RoutineDetailUiState {
            val days = SampleWorkoutData.weekOne.workoutDays
            val index = days.indexOfFirst { it.dayNumber == dayNumber }.coerceAtLeast(0)
            val day = days[index]

            return RoutineDetailUiState(
                routine = day.toRoutineUi(catalog = SampleWorkoutData.catalog),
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
