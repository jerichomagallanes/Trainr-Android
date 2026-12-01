package com.jericx.trainr.presentation.editing

import com.jericx.trainr.domain.catalog.CatalogExercise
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
    val isSaving: Boolean = false,
    // One of theirs being changed, rather than a new one being made.
    val editingKey: String? = null,
    // Whether a workout already has the one being changed. Null until that is
    // known, and until then how a set is counted is held where it is, so a
    // tap cannot change what turns out not to be changeable.
    val isInWorkouts: Boolean? = null
) {
    val isEditing: Boolean get() = editingKey != null

    val measureIsLocked: Boolean get() = isEditing && isInWorkouts != false

    val canBeSaved: Boolean get() = form.isComplete && !nameIsTaken && !isSaving
}

@HiltViewModel
class OwnExerciseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: OwnExerciseRepository,
    private val catalog: ExerciseCatalog
) : ViewModel() {

    private val editing: CatalogExercise? =
        savedStateHandle.get<String>(Screen.OwnExercise.ARG_EDITING)
            ?.takeIf { it.isNotBlank() }
            ?.let { key -> catalog[key]?.takeIf { it.isOwn } }

    private val _uiState = MutableStateFlow(
        editing?.let { entry ->
            OwnExerciseUiState(form = OwnExerciseForm.of(entry), editingKey = entry.key)
        } ?: OwnExerciseUiState().named(savedStateHandle.get<String>(Screen.OwnExercise.ARG_NAME).orEmpty())
    )
    val uiState: StateFlow<OwnExerciseUiState> = _uiState.asStateFlow()

    // The key of the movement that was made. A channel, not state: the screen
    // leaves once, and a rotation must not make it leave again.
    private val created = Channel<String>(Channel.BUFFERED)
    val createdEvents = created.receiveAsFlow()

    // The key of the one that was changed, on the same terms.
    private val edited = Channel<String>(Channel.BUFFERED)
    val editedEvents = edited.receiveAsFlow()

    init {
        editing?.let { entry ->
            viewModelScope.launch {
                val inUse = repository.isInWorkouts(entry.key)
                _uiState.value = _uiState.value.copy(isInWorkouts = inUse)
            }
        }
    }

    fun name(name: String) {
        _uiState.value = _uiState.value.named(name)
    }

    fun equipment(equipment: Equipment) = change { it.copy(equipment = equipment) }

    fun muscle(muscle: MuscleGroup) = change { it.copy(primary = muscle) }

    fun measure(measure: ExerciseMeasure) {
        if (_uiState.value.measureIsLocked) return
        change { it.copy(measure = measure) }
    }

    fun save() {
        val state = _uiState.value
        if (!state.canBeSaved) return
        _uiState.value = state.copy(isSaving = true)
        viewModelScope.launch {
            val key = state.editingKey
            val saved = if (key == null) repository.create(state.form) else repository.update(key, state.form)
            when {
                saved == null -> _uiState.value = _uiState.value.copy(isSaving = false).named(state.form.name)
                key == null -> created.send(saved.key)
                else -> edited.send(saved.key)
            }
        }
    }

    private fun change(change: (OwnExerciseForm) -> OwnExerciseForm) {
        _uiState.value = _uiState.value.copy(form = change(_uiState.value.form))
    }

    private fun OwnExerciseUiState.named(name: String): OwnExerciseUiState {
        val named = form.named(name)
        return copy(form = named, nameIsTaken = catalog.nameIsTaken(named.cleanName, except = editingKey))
    }
}
