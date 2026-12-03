package com.jericx.trainr.presentation.editing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.editing.ExercisePrefill
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.domain.editing.WorkoutFocus
import com.jericx.trainr.domain.editing.described
import com.jericx.trainr.domain.editing.focusOf
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.repository.AdjustmentRepository
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.SessionEstimate
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.presentation.workout.util.weekStartDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WorkoutEditorUiState(
    // Nothing is drawn until the read lands: an empty draft would otherwise
    // read as a workout with nothing in it.
    val hasLoaded: Boolean = false,
    // The day is finished, in the past, or gone. There is nothing to edit and
    // the screen leaves rather than show a form that cannot be saved.
    val isUnavailable: Boolean = false,
    val draft: WorkoutDraft = WorkoutDraft(dayNumber = 1),
    val dateMillis: Long = 0L,
    val units: UnitSystem = UnitSystem.Default,
    // What the workout would be called if the client leaves the name empty.
    val focus: List<WorkoutFocus> = emptyList(),
    val minutes: Int = 0,
    val hasChanges: Boolean = false,
    val isSaving: Boolean = false
)

@HiltViewModel
class WorkoutEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val adjustmentRepository: AdjustmentRepository,
    private val catalog: ExerciseCatalog,
    private val wallClock: WallClock
) : ViewModel() {

    private val dayId: Long =
        savedStateHandle.get<Long>(Screen.EditWorkout.ARG_DAY_ID) ?: Screen.EditWorkout.NEW_DAY
    private val dayNumber: Int = savedStateHandle.get<Int>(Screen.EditWorkout.ARG_DAY_NUMBER) ?: 1

    private val prefill = ExercisePrefill(catalog)

    private val _uiState = MutableStateFlow(WorkoutEditorUiState())
    val uiState: StateFlow<WorkoutEditorUiState> = _uiState.asStateFlow()

    // A channel, not state: the screen leaves once, and a rotation must not
    // make it leave again.
    private val saved = Channel<Unit>(Channel.BUFFERED)
    val savedEvents = saved.receiveAsFlow()

    private var user: UserProfile? = null
    private var plan: WeeklyWorkoutPlan? = null
    private var stored: WorkoutDay? = null
    private var original: WorkoutDraft = WorkoutDraft(dayNumber = dayNumber)

    // Read once, and only if a movement is added: every stored week is more
    // than opening the editor to rename a workout should cost.
    private val history = viewModelScope.async(start = CoroutineStart.LAZY) {
        user?.let { userRepository.getWeeklyWorkoutPlans(it.id).first() }.orEmpty()
    }

    init {
        viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val profile = userRepository.getCurrentUser()
        val newest = profile?.let { userRepository.getLatestWeeklyWorkoutPlan(it.id) }
        if (profile == null || newest == null) {
            _uiState.value = WorkoutEditorUiState(hasLoaded = true, isUnavailable = true)
            return
        }
        user = profile

        val day = if (dayId == Screen.EditWorkout.NEW_DAY) null else newest.restored(dayId)
        val slot = day?.dayNumber ?: dayNumber
        val date = WorkoutWeek.dateOfDay(newest.weekStartDate(), slot)
        val isPast = date < WorkoutWeek.startOfDay(wallClock.nowMillis())
        val slotIsTaken = day == null && newest.workoutDays.any { it.dayNumber == slot }
        val missing = dayId != Screen.EditWorkout.NEW_DAY && day == null
        if (missing || isPast || slotIsTaken || day?.status == WorkoutStatus.COMPLETED) {
            _uiState.value = WorkoutEditorUiState(hasLoaded = true, isUnavailable = true)
            return
        }

        plan = newest
        stored = day
        // A movement stored before rest could be chosen has none written down.
        // It is shown what the plan budgeted for it, so the row never reads
        // blank and what is saved is what was on screen.
        original = day?.let { WorkoutDraft.of(it) }?.let { draft ->
            draft.copy(
                exercises = draft.exercises.map {
                    it.copy(
                        exercise = it.exercise.copy(
                            restTime = SessionEstimate.restSeconds(it.exercise, profile, catalog)
                        )
                    )
                }
            )
        } ?: WorkoutDraft(dayNumber = slot)
        _uiState.value = stateFor(original).copy(
            dateMillis = date,
            units = profile.weightUnits
        )
    }

    // Today's adjustment hides sets and stands a substitute in for a movement.
    // Edited as it stands, the plan would be saved with half of it invisible,
    // so the adjustment is put back first and the editor sees the whole day.
    // The plan screen asks before it gets this far; this is the write that
    // makes it true whichever door the editor was opened through.
    private suspend fun WeeklyWorkoutPlan.restored(dayId: Long): WorkoutDay? {
        if (workoutDays.none { it.id == dayId }) return null
        adjustmentRepository.getActiveAdjustment(dayId)?.let {
            adjustmentRepository.undo(it.id, wallClock.nowMillis())
        }
        return userRepository.getWorkoutDay(dayId)
    }

    fun rename(title: String) = edit { it.renamed(title) }

    fun add(exerciseKeys: List<String>) {
        val profile = user ?: return
        viewModelScope.launch {
            val weeks = history.await()
            val now = wallClock.nowMillis()
            edit { draft ->
                draft.adding(
                    exerciseKeys.mapNotNull { prefill.exerciseFor(it, profile, weeks, now) }
                )
            }
        }
    }

    // The replacement keeps how many sets and how long a rest the movement it
    // replaces had, where both are counted in reps. Anything timed takes its
    // own shape instead: a plank's three sets are not three runs.
    fun replace(draftKey: Int, exerciseKey: String) {
        val profile = user ?: return
        val replaced = _uiState.value.draft.exercises.firstOrNull { it.key == draftKey }?.exercise
            ?: return
        val incoming = catalog[exerciseKey] ?: return
        val sameShape = incoming.measure != ExerciseMeasure.DURATION &&
            replaced.measure != ExerciseMeasure.DURATION
        viewModelScope.launch {
            val with = prefill.exerciseFor(
                key = exerciseKey,
                user = profile,
                history = history.await(),
                nowMillis = wallClock.nowMillis(),
                sets = replaced.sets.size.takeIf { sameShape },
                restSeconds = replaced.restTime.takeIf { sameShape }
            ) ?: return@launch
            edit { it.replacing(draftKey, with) }
        }
    }

    // One of their own was changed from its page. The workout is about to be
    // saved over what is stored, so it takes the new name, or it would write
    // the old one back. How a set of it is counted can only have changed for
    // one no saved workout has, which here is one this edit has just added:
    // its sets are made again the way adding it would make them, as many as
    // it had. What was loaded takes the new name too, because a rename made
    // on another page is not a change to this workout to ask about on leaving.
    fun ownExerciseChanged(exerciseKey: String) {
        val entry = catalog[exerciseKey] ?: return
        val profile = user ?: return
        original = original.refreshedFrom(entry) { null }
        viewModelScope.launch {
            val weeks = history.await()
            val now = wallClock.nowMillis()
            edit { draft ->
                draft.refreshedFrom(entry) { stale ->
                    prefill.exerciseFor(
                        key = exerciseKey,
                        user = profile,
                        history = weeks,
                        nowMillis = now,
                        sets = stale.sets.size,
                        restSeconds = stale.restTime
                    )
                }
            }
        }
    }

    fun remove(draftKey: Int) = edit { it.removing(draftKey) }

    fun move(from: Int, to: Int) = edit { it.moving(from, to) }

    fun rest(draftKey: Int, seconds: Int) = edit { it.resting(draftKey, seconds) }

    fun pair(draftKey: Int, withDraftKey: Int) = edit { it.pairing(draftKey, withDraftKey) }

    fun unpair(draftKey: Int) = edit { it.unpairing(draftKey) }

    fun addSet(draftKey: Int) = edit { it.addingSet(draftKey) }

    fun removeSet(draftKey: Int, setNumber: Int) = edit { it.removingSet(draftKey, setNumber) }

    fun retarget(draftKey: Int, set: ExerciseSet) = edit {
        it.retargeting(
            key = draftKey,
            setNumber = set.setNumber,
            reps = set.targetReps,
            weightKg = set.targetWeightKg,
            seconds = set.targetSeconds
        )
    }

    // The name is passed in because it is a string the screen owns: what a
    // workout nobody named is called is a matter of language, not of state.
    fun save(fallbackTitle: String) {
        val state = _uiState.value
        val profile = user ?: return
        val week = plan ?: return
        if (state.isSaving || !state.draft.canBeSaved) return

        _uiState.value = state.copy(isSaving = true)
        viewModelScope.launch {
            val day = state.draft.toDay(stored, fallbackTitle).described(profile, catalog)
            userRepository.saveEditedDay(day, week.id, wallClock.nowMillis())
            saved.send(Unit)
        }
    }

    private fun edit(change: (WorkoutDraft) -> WorkoutDraft) {
        val state = _uiState.value
        if (!state.hasLoaded || state.isUnavailable || state.isSaving) return
        _uiState.value = stateFor(change(state.draft)).copy(
            dateMillis = state.dateMillis,
            units = state.units
        )
    }

    private fun stateFor(draft: WorkoutDraft): WorkoutEditorUiState {
        val profile = user
        val day = draft.toDay(stored, fallbackTitle = "")
        return WorkoutEditorUiState(
            hasLoaded = true,
            draft = draft,
            focus = focusOf(day.exercises, catalog),
            minutes = profile?.let { day.described(it, catalog).duration } ?: 0,
            // Identities are the editor's own and move when a movement is
            // swapped and swapped back; what was changed is what would be saved.
            hasChanges = draft.title != original.title ||
                draft.exercises.map { it.exercise } != original.exercises.map { it.exercise }
        )
    }
}
