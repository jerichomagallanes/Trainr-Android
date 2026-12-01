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
import com.jericx.trainr.presentation.workout.model.ExerciseTimerUi
import com.jericx.trainr.presentation.workout.model.RestTimerUi
import com.jericx.trainr.presentation.workout.model.SessionClockUi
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
    // How long the session has taken so far, or took. Null before anything is
    // done, and on a record of a day nobody finished.
    val session: SessionClockUi? = null,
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
        val readOnly = WorkoutWeek.hasEnded(weekStart, wallClock.nowMillis())
        _uiState.update {
            it.copy(
                unitSystem = units,
                routine = routine,
                timer = timer,
                rest = rest,
                session = sessionOf(day, readOnly),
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
        if (nowCompleted) {
            clearTimerOf(position)
            beginSession()
        } else {
            endSessionIfNothingIsDone()
        }
        persistExerciseCompleted(position, nowCompleted)
    }

    fun updateSet(position: Int, set: ExerciseSet) {
        if (isReadOnly) return
        val wasTicked = tickOf(position, set.setNumber)
        val ticking = set.isCompleted && wasTicked == false
        write(position, if (ticking) set.withTheTimeItWasHeldFor(position) else set, wasTicked)
    }

    private fun write(position: Int, set: ExerciseSet, wasTicked: Boolean?) {
        val was = completionOf(position)
        if (set.isCompleted != wasTicked) reopen()
        _uiState.update { it.copy(routine = it.routine.updateSet(position, set)) }
        reconcileCompletion(position, was)
        when {
            set.isCompleted && wasTicked == false -> {
                // Ticking the set being held is the end of the hold.
                clearTimerOf(position, set.setNumber)
                beginSession()
                restAfter(position, set.setNumber)
            }
            !set.isCompleted && wasTicked == true -> {
                takeBackRestOf(position, set.setNumber)
                endSessionIfNothingIsDone()
            }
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
        beginSession()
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
                finishedAt = wallClock.nowMillis(),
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

    // One timer at a time: starting an exercise replaces whatever was running.
    //
    // A timer times one hold: the next set of a movement measured in time. A
    // set that says how long is counted down for as long as it asks; one that
    // does not is counted up until it is stopped, and what it was held for is
    // what gets logged. A movement counted in reps has nothing to time. The
    // pause between its sets is the rest's to count, and a second clock
    // running over the same minutes would only be one more thing to read.
    fun startTimer(exercise: ExerciseUi) {
        if (isReadOnly) return
        val hold = exercise.measuredSet ?: return
        val seconds = hold.targetSeconds?.takeIf { it > 0 }
        cancelTick()
        // Starting a movement's own countdown is starting the movement, and
        // the rest before it is over.
        cancelRest()
        beginSession()
        val now = clock.elapsedMillis()
        val timer = if (seconds == null) {
            ExerciseTimerUi.countingUp(exercise.position, exercise.exerciseId, hold.setNumber, now)
        } else {
            ExerciseTimerUi.running(
                position = exercise.position,
                exerciseId = exercise.exerciseId,
                setNumber = hold.setNumber,
                totalSeconds = seconds,
                nowMillis = now
            )
        }
        _uiState.update { it.copy(timer = timer) }
        ring(timer)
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
        val resumed = timer.resumed(clock.elapsedMillis())
        _uiState.update { state -> state.copy(timer = resumed) }
        ring(resumed)
        tickJob = viewModelScope.launch { tick() }
    }

    // Stopping a countdown is giving it up: nothing was measured to its end.
    // Stopping a hold that was being counted up is the measurement itself, so
    // what it was held for is written to its set.
    fun stopTimer() {
        cancelTick()
        logTheOpenHold()
        _uiState.update { it.copy(timer = null) }
        endSessionIfNothingIsDone()
    }

    private fun logTheOpenHold() {
        val timer = _uiState.value.timer?.takeIf { it.countsUp } ?: return
        val held = timer.elapsed(clock.elapsedMillis())
        if (held <= 0) return
        _uiState.update {
            it.copy(routine = it.routine.logMeasuredSeconds(timer.position, timer.setNumber, held))
        }
        viewModelScope.launch { persistFilledSets(listOf(timer.position)) }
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

    fun extendRest() {
        val extended = _uiState.value.rest?.extended(REST_STEP_SECONDS, clock.elapsedMillis()) ?: return
        _uiState.update { it.copy(rest = extended) }
        timerAlarm.setFor(Countdown.REST, extended.endsAtMillis)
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

    // The countdowns belong to this screen, so their alarms leave with it.
    override fun onCleared() {
        if (_uiState.value.rest != null) timerAlarm.cancel(Countdown.REST)
        if (_uiState.value.timer?.isRunning == true) timerAlarm.cancel(Countdown.HOLD)
        super.onCleared()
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

    // Whatever stops the count calls its alarm off with it: a hold that is
    // paused, stopped or replaced is not one the lock screen should end. Only
    // running out leaves the alarm alone, because that alarm is ringing.
    private fun cancelTick() {
        tickJob?.cancel()
        tickJob = null
        timerAlarm.cancel(Countdown.HOLD)
    }

    // The screen stops counting when the phone sleeps, so the end of the hold
    // is handed to the system as well, for the lock screen to say.
    private fun ring(timer: ExerciseTimerUi) {
        timer.endsAtMillis?.let { timerAlarm.setFor(Countdown.HOLD, it) }
    }

    // Ticking a set while its hold is still being counted up is stopping the
    // watch: what it read is what was held, unless a time was typed instead.
    private fun ExerciseSet.withTheTimeItWasHeldFor(position: Int): ExerciseSet {
        val timer = _uiState.value.timer?.takeIf {
            it.countsUp && it.position == position && it.setNumber == setNumber
        }
        if (timer == null || actualSeconds != null) return this
        logTheOpenHold()
        val held = _uiState.value.routine.exercises.firstOrNull { it.position == position }
            ?.sets?.firstOrNull { it.setNumber == setNumber } ?: return this
        return copy(actualSeconds = held.actualSeconds, actualOrigin = held.actualOrigin)
    }

    // Hiding a control must not leave what it controls running. With a set
    // named, only the countdown of that set goes: a hold under way is not
    // ended by ticking a set done before it.
    private fun clearTimerOf(position: Int, setNumber: Int? = null) {
        val timer = _uiState.value.timer ?: return
        if (timer.position != position) return
        if (setNumber != null && timer.setNumber != setNumber) return
        cancelTick()
        _uiState.update { it.copy(timer = null) }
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
        if (day.startedAt == null || _uiState.value.timer != null) return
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
            val now = clock.elapsedMillis()
            val advanced = timer.advanced(now)

            if (timer.countsUp) {
                // Nothing ends an open hold but the person; the count only
                // gives up on one left running for an hour.
                _uiState.update { it.copy(timer = if (advanced.hasRunItsCourse) advanced.paused(now) else advanced) }
                if (advanced.hasRunItsCourse) return
                delay(TICK_MILLIS)
                continue
            }

            if (advanced.remainingSeconds <= 0) {
                // A phone that slept through the end has been told on its lock
                // screen: the hold is logged, and nothing rings a second time.
                val late = timer.endsAtMillis?.let { now - it >= END_HEARD_WITHIN_MILLIS } == true
                finish(timer, announced = !late)
                return
            }
            _uiState.update { it.copy(timer = advanced) }
            delay(TICK_MILLIS)
        }
    }

    // Running out ends the countdown and says so. It ticks nothing and never
    // writes a rep or a weight; the one number it may leave is the time it
    // measured, on a set that is itself a span of time.
    private suspend fun finish(timer: ExerciseTimerUi, announced: Boolean) {
        _uiState.update {
            it.copy(
                routine = it.routine.logMeasuredSeconds(
                    timer.position, timer.setNumber, timer.totalSeconds
                ),
                timer = timer.finished()
            )
        }
        persistFilledSets(listOf(timer.position))
        if (announced) _timerFinished.emit(Unit)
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
