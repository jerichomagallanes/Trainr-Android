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

        // The four answers one of theirs was made with, to be changed.
        fun of(entry: CatalogExercise) = OwnExerciseForm(
            name = entry.name,
            equipment = entry.equipment,
            primary = entry.primary,
            measure = entry.measure
        )
        private val Whitespace = Regex("\\s+")
    }
}

// Two movements with one name cannot be told apart in a list, whoever wrote
// either of them. A movement being renamed does not stand in its own way.
fun ExerciseCatalog.nameIsTaken(name: String, except: String? = null): Boolean {
    val wanted = name.trim().lowercase()
    return wanted.isNotEmpty() && (all + own).any { it.key != except && it.name.lowercase() == wanted }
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

    // One of theirs, changed. Its key stays, so every workout and every set
    // logged with it are still its own, and a new name reaches all of them.
    // Null when the form is incomplete, the name is another movement's, the
    // movement is not one of theirs still on the list, or how a set of it is
    // counted would change while a workout has it.
    suspend fun update(key: String, form: OwnExerciseForm): CatalogExercise?

    // Whether any workout, in any week, has it. Once one does, how a set of it
    // is counted stays: the sets already written, and anything logged, are in
    // that shape.
    suspend fun isInWorkouts(key: String): Boolean

    suspend fun delete(key: String)
}
