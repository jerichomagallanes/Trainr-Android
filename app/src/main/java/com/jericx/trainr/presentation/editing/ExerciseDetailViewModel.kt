package com.jericx.trainr.presentation.editing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.OwnExerciseRepository
import com.jericx.trainr.domain.catalog.InjuryGuard
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.editing.ExerciseRecords
import com.jericx.trainr.domain.editing.bestPerSession
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSession
import com.jericx.trainr.domain.model.Injury
import com.jericx.trainr.domain.model.PerformedSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.workout.model.ExerciseVideoCatalog
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoggedSessionUi(
    val dayId: Long,
    val title: String,
    val dateMillis: Long,
    val sets: List<PerformedSet>
)

data class ChartPoint(val dateMillis: Long, val value: Float)

data class ExerciseDetailUiState(
    val hasLoaded: Boolean = false,
    // One the client made: there is no technique to show for it.
    val isOwn: Boolean = false,
    // One of theirs still on their list, so still theirs to change or delete.
    val canChange: Boolean = false,
    val name: String = "",
    val equipment: Equipment = Equipment.NONE,
    val measure: ExerciseMeasure = ExerciseMeasure.REPS,
    val primary: MuscleGroup? = null,
    val secondary: List<MuscleGroup> = emptyList(),
    val summary: String = "",
    val steps: List<String> = emptyList(),
    val videoUrl: String? = null,
    val cautions: List<Injury> = emptyList(),
    val units: UnitSystem = UnitSystem.Default,
    // Newest first.
    val sessions: List<LoggedSessionUi> = emptyList(),
    val records: ExerciseRecords = ExerciseRecords(),
    // Oldest first, one point a session.
    val chart: List<ChartPoint> = emptyList()
)

@HiltViewModel
class ExerciseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val catalog: ExerciseCatalog,
    private val ownExercises: OwnExerciseRepository
) : ViewModel() {

    val exerciseKey: String =
        savedStateHandle.get<String>(Screen.ExerciseDetail.ARG_EXERCISE_KEY).orEmpty()

    private val _uiState = MutableStateFlow(ExerciseDetailUiState())
    val uiState: StateFlow<ExerciseDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    // Read again after one of theirs was changed, so the page shows it as it
    // now is.
    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val user = userRepository.getCurrentUser()
        val movement = catalog[exerciseKey]
        val sessions = user?.let { userRepository.getExerciseSessions(it.id, exerciseKey) }.orEmpty()
        _uiState.value = ExerciseDetailUiState(
            hasLoaded = true,
            isOwn = movement?.isOwn == true,
            canChange = movement?.isOwn == true && catalog.own.any { it.key == exerciseKey },
            name = movement?.name.orEmpty(),
            equipment = movement?.equipment ?: Equipment.NONE,
            measure = movement?.measure ?: ExerciseMeasure.REPS,
            primary = movement?.primary,
            secondary = movement?.secondary.orEmpty(),
            summary = movement?.summary.orEmpty(),
            steps = movement?.steps.orEmpty(),
            videoUrl = ExerciseVideoCatalog.urlFor(exerciseKey),
            cautions = movement?.let { InjuryGuard.cautionsFor(it, user?.injuries.orEmpty()) }
                .orEmpty(),
            units = user?.weightUnits ?: UnitSystem.Default,
            sessions = sessions.map { it.listed() },
            records = ExerciseRecords.from(sessions),
            chart = sessions.bestPerSession().map { (session, best) ->
                ChartPoint(session.dateMillis(), best)
            }
        )
    }

    // A channel, not state: the screen leaves once.
    private val deleted = Channel<Unit>(Channel.BUFFERED)
    val deletedEvents = deleted.receiveAsFlow()

    fun delete() {
        if (!_uiState.value.canChange) return
        viewModelScope.launch {
            ownExercises.delete(exerciseKey)
            deleted.send(Unit)
        }
    }

    private fun ExerciseSession.listed() = LoggedSessionUi(
        dayId = dayId,
        title = title,
        dateMillis = dateMillis(),
        sets = sets
    )

    // The day's date as every other screen works it out: the week's anchor
    // plus the slot, with the day the week was made standing in for an anchor
    // a plan stored before anchors existed does not have.
    private fun ExerciseSession.dateMillis(): Long = WorkoutWeek.dateOfDay(
        weekStartMillis ?: WorkoutWeek.startOfDay(weekCreatedAt),
        dayNumber
    )
}
