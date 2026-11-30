package com.jericx.trainr.domain.catalog

import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure

// A movement as the client describes it: what it is called, what it needs,
// what it trains and how a set of it is counted. Four answers, because those
// are the four the app cannot work without and the only four it can use.
data class OwnExerciseForm(
    val name: String = "",
    val equipment: Equipment? = null,
    val primary: MuscleGroup? = null,
    val measure: ExerciseMeasure? = null
) {
    val cleanName: String get() = name.trim().replace(Whitespace, " ")

    val isComplete: Boolean
        get() = cleanName.isNotEmpty() && equipment != null && primary != null && measure != null

    fun named(name: String): OwnExerciseForm = copy(name = name.take(MAX_NAME_CHARS))

    companion object {
        const val MAX_NAME_CHARS = 40
        private val Whitespace = Regex("\\s+")
    }
}

// Two movements with one name cannot be told apart in a list, whoever wrote
// either of them.
fun ExerciseCatalog.nameIsTaken(name: String): Boolean {
    val wanted = name.trim().lowercase()
    return wanted.isNotEmpty() && (all + own).any { it.name.lowercase() == wanted }
}

object OwnExercises {
    const val KEY_PREFIX = "own_"

    // The pattern is the one thing nobody was asked. Isolation is the answer
    // that claims least: it gives the movement the shorter rest and the higher
    // reps, and never counts it as one of the lifts a week is built around.
    fun entry(
        key: String,
        name: String,
        equipment: Equipment,
        primary: MuscleGroup,
        measure: ExerciseMeasure
    ) = CatalogExercise(
        key = key,
        name = name,
        primary = primary,
        secondary = emptyList(),
        equipment = equipment,
        measure = measure,
        pattern = MovementPattern.ISOLATION,
        staple = false,
        isOwn = true
    )
}

interface OwnExerciseRepository {
    // Null when the form is incomplete or the name is taken.
    suspend fun create(form: OwnExerciseForm): CatalogExercise?

    suspend fun delete(key: String)
}
