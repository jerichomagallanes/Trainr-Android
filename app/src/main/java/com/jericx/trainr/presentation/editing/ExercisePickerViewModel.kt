package com.jericx.trainr.presentation.editing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.editing.ExerciseLibrary
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PickerExercise(
    val key: String,
    val name: String,
    val primary: MuscleGroup,
    val equipment: Equipment,
    // One the client made themselves.
    val isOwn: Boolean = false,
    // Already in the workout being edited, so it cannot be added a second time.
    val isInWorkout: Boolean = false,
    val isSelected: Boolean = false
)

data class ExercisePickerUiState(
    // The list is not drawn until what goes above it is known. Drawn first and
    // filled in after, it stays where it was and the suggestions arrive off
    // the top of the screen, which is the same as not offering them.
    val hasLoaded: Boolean = false,
    val query: String = "",
    val equipment: Set<Equipment> = emptySet(),
    val muscles: Set<MuscleGroup> = emptySet(),
    // Replacing one movement, as opposed to adding any number of them.
    val isReplacing: Boolean = false,
    val suggested: List<PickerExercise> = emptyList(),
    val recent: List<PickerExercise> = emptyList(),
    val yours: List<PickerExercise> = emptyList(),
    val results: List<PickerExercise> = emptyList(),
    // In the order they were ticked, which is the order they join the workout.
    val selected: List<String> = emptyList(),
    // How many more the workout can take.
    val room: Int = WorkoutDraft.MAX_EXERCISES
) {
    // Searching or filtering is asking a question, and the shortcuts above
    // the list are not an answer to it.
    val isNarrowed: Boolean get() = query.isNotBlank() || equipment.isNotEmpty() || muscles.isNotEmpty()
}

@HiltViewModel
class ExercisePickerViewModel @Inject constructor(
    private val userRepository: UserRepository,
    catalog: ExerciseCatalog
) : ViewModel() {

    private val catalog: ExerciseCatalog = catalog
    private val library = ExerciseLibrary(catalog)

    private val _uiState = MutableStateFlow(ExercisePickerUiState())
    val uiState: StateFlow<ExercisePickerUiState> = _uiState.asStateFlow()

    private var user: UserProfile? = null
    private var inWorkout: Set<String> = emptySet()
    private var replacing: String? = null
    private var recentKeys: List<String> = emptyList()
    private var isConfigured = false

    // What the editor is holding, which only it knows: the picker is opened on
    // a draft that has not been saved anywhere.
    fun configure(inWorkout: Set<String>, replacing: String?, room: Int) {
        if (isConfigured) return
        isConfigured = true
        this.inWorkout = inWorkout
        this.replacing = replacing
        _uiState.value = _uiState.value.copy(isReplacing = replacing != null, room = room)
        viewModelScope.launch {
            user = userRepository.getCurrentUser()
            recentKeys = user?.let { userRepository.getRecentExerciseKeys(it.id, RECENT) }.orEmpty()
            publish()
        }
    }

    fun search(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
        if (_uiState.value.hasLoaded) publish()
    }

    fun filter(equipment: Set<Equipment>, muscles: Set<MuscleGroup>) {
        _uiState.value = _uiState.value.copy(equipment = equipment, muscles = muscles)
        if (_uiState.value.hasLoaded) publish()
    }

    // What the sheet's button promises before anything is applied.
    fun countFor(equipment: Set<Equipment>, muscles: Set<MuscleGroup>): Int =
        library.matching(_uiState.value.query, equipment, muscles).size

    fun toggle(exerciseKey: String) {
        val state = _uiState.value
        if (exerciseKey in inWorkout) return
        val selected = when {
            exerciseKey in state.selected -> state.selected - exerciseKey
            state.selected.size >= state.room -> state.selected
            else -> state.selected + exerciseKey
        }
        _uiState.value = state.copy(selected = selected)
        if (state.hasLoaded) publish()
    }

    // One they have just made. Adding, it arrives ticked: they made it to use
    // it, and what was ticked before it is still ticked.
    fun created(exerciseKey: String) {
        val state = _uiState.value
        val ticked = !state.isReplacing && exerciseKey !in state.selected &&
            state.selected.size < state.room
        _uiState.value = state.copy(
            selected = if (ticked) state.selected + exerciseKey else state.selected
        )
        if (state.hasLoaded) publish()
    }

    // One of theirs has been deleted, so it is no longer there to tick, or
    // changed, so it is listed as it now is.
    fun refresh() {
        val state = _uiState.value
        val offered = (catalog.own + catalog.all).map { it.key }.toSet()
        _uiState.value = state.copy(selected = state.selected.filter { it in offered })
        if (state.hasLoaded) publish()
    }

    private fun publish() {
        val state = _uiState.value
        val profile = user
        val target = replacing
        _uiState.value = state.copy(
            hasLoaded = true,
            suggested = if (target == null || profile == null) {
                emptyList()
            } else {
                library.alternativesTo(
                    key = target,
                    owned = profile.availableEquipment.toSet(),
                    injuries = profile.injuries,
                    taken = inWorkout
                ).map { it.row(state) }
            },
            recent = recentKeys
                .filterNot { it == target }
                .mapNotNull { catalog[it] }
                .map { it.row(state) },
            yours = catalog.own.filterNot { it.key == target }.map { it.row(state) },
            results = library.matching(state.query, state.equipment, state.muscles)
                .map { it.row(state) }
        )
    }

    private fun CatalogExercise.row(state: ExercisePickerUiState) = PickerExercise(
        key = key,
        name = name,
        primary = primary,
        equipment = equipment,
        isOwn = isOwn,
        // The movement being replaced is in the workout too, and picking it
        // again would be replacing it with itself.
        isInWorkout = key in inWorkout,
        isSelected = key in state.selected
    )

    private companion object {
        const val RECENT = 8
    }
}
