package com.jericx.trainr.domain.catalog

import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure

// One movement, described well enough that the app can decide whether a client
// can perform it and what it trains, rather than asking a model to assert both.
data class CatalogExercise(
    val key: String,
    val name: String,
    val primary: MuscleGroup,
    // A movement can assist several; Around The World names three.
    val secondary: List<MuscleGroup>,
    val equipment: Equipment,
    val measure: ExerciseMeasure,
    val pattern: MovementPattern,
    val staple: Boolean,
    // Reps are performed on one side and repeated on the other, so the set
    // costs twice the time. A walking lunge alternates inside the set and is
    // not one of these.
    val unilateral: Boolean = false,
    // One dumbbell rather than a pair. weightKg is always the one bell in the
    // hand, so this is what says whether a seed for the whole load is halved.
    val oneHanded: Boolean = false,
    // One line for the card and the how-to behind a tap, both owned by the
    // catalog so a form cue can never be generated. Empty where the movement
    // is an activity with no technique to describe.
    val summary: String = "",
    val steps: List<String> = emptyList(),
    // Described by the client rather than shipped with the app. Nothing is
    // known about it beyond what they said, so nothing is guessed for it: no
    // starting weight, no technique, no video.
    val isOwn: Boolean = false
) {
    // Bodyweight needs nothing, so it is available to everyone.
    fun isAvailableWith(owned: Set<Equipment>): Boolean =
        equipment == Equipment.NONE || equipment in owned
}

interface ExerciseCatalog {
    // What ships with the app. A written week and a substitute are drawn from
    // here and nowhere else.
    val all: List<CatalogExercise>

    // What the client made themselves, offered only where they choose a
    // movement by hand. The app never puts one in a workout on its own.
    val own: List<CatalogExercise> get() = emptyList()

    // Answers for both, and for a movement of theirs they have since deleted:
    // a week that still holds it has to go on knowing what it is.
    operator fun get(key: String): CatalogExercise?

    fun availableWith(owned: Set<Equipment>): List<CatalogExercise> =
        all.filter { it.isAvailableWith(owned) }
}

class InMemoryExerciseCatalog(override val all: List<CatalogExercise>) : ExerciseCatalog {

    private val byKey = all.associateBy { it.key }

    override fun get(key: String): CatalogExercise? = byKey[key]
}

// What a movement is for, which decides its rep window, its rest and where it
// sits in a session. Derived rather than stored, so the catalog has one fewer
// field to keep true.
enum class ExerciseRole { COMPOUND, ISOLATION, TIMED }

// The measure settles it before the pattern gets a say: a clean is tagged
// CONDITIONING and is still a loaded multi-joint lift, and prescribing it in
// seconds would be nonsense.
val CatalogExercise.role: ExerciseRole
    get() = when {
        measure == ExerciseMeasure.DURATION -> ExerciseRole.TIMED
        pattern == MovementPattern.ISOLATION || pattern == MovementPattern.CORE ->
            ExerciseRole.ISOLATION
        else -> ExerciseRole.COMPOUND
    }

// Whether a load can be prescribed at all. It follows the measure, not the
// equipment: an assisted pull-up is on a machine and still has no weight to
// choose.
val CatalogExercise.isLoadable: Boolean
    get() = measure == ExerciseMeasure.WEIGHT_AND_REPS

// Legs tolerate a bigger weekly jump than arms do, which is the only reason
// the distinction is drawn here.
val CatalogExercise.isLowerBody: Boolean
    get() = primary.region in setOf(
        MuscleRegion.QUADS, MuscleRegion.HAMSTRINGS, MuscleRegion.HIPS, MuscleRegion.CALVES
    )
