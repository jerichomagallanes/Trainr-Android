package com.jericx.trainr.presentation.editing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.catalog.OwnExerciseRepository
import com.jericx.trainr.domain.catalog.nameIsTaken
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.presentation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OwnExerciseUiState(
    val form: OwnExerciseForm = OwnExerciseForm(),
    // Another movement already answers to this name.
    val nameIsTaken: Boolean = false,
    val isSaving: Boolean = false
) {
    val canBeSaved: Boolean get() = form.isComplete && !nameIsTaken && !isSaving
}

@HiltViewModel
class OwnExerciseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: OwnExerciseRepository,
    private val catalog: ExerciseCatalog
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OwnExerciseUiState().named(savedStateHandle.get<String>(Screen.OwnExercise.ARG_NAME).orEmpty())
    )
    val uiState: StateFlow<OwnExerciseUiState> = _uiState.asStateFlow()

    // The key of the movement that was made. A channel, not state: the screen
    // leaves once, and a rotation must not make it leave again.
    private val created = Channel<String>(Channel.BUFFERED)
    val createdEvents = created.receiveAsFlow()

    fun name(name: String) {
        _uiState.value = _uiState.value.named(name)
    }

    fun equipment(equipment: Equipment) = change { it.copy(equipment = equipment) }

    fun muscle(muscle: MuscleGroup) = change { it.copy(primary = muscle) }

    fun measure(measure: ExerciseMeasure) = change { it.copy(measure = measure) }

    fun save() {
        val state = _uiState.value
        if (!state.canBeSaved) return
        _uiState.value = state.copy(isSaving = true)
        viewModelScope.launch {
            val made = repository.create(state.form)
            if (made == null) {
                _uiState.value = _uiState.value.copy(isSaving = false).named(state.form.name)
            } else {
                created.send(made.key)
            }
        }
    }

    private fun change(change: (OwnExerciseForm) -> OwnExerciseForm) {
        _uiState.value = _uiState.value.copy(form = change(_uiState.value.form))
    }

    private fun OwnExerciseUiState.named(name: String): OwnExerciseUiState {
        val named = form.named(name)
        return copy(form = named, nameIsTaken = catalog.nameIsTaken(named.cleanName))
    }
}
