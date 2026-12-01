package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.ExerciseRole
import com.jericx.trainr.domain.catalog.InjuryGuard
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.role
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.Injury

// The catalog as someone choosing a movement reads it: by name, by what they
// have, and by what they want to train.
class ExerciseLibrary(private val catalog: ExerciseCatalog) {

    // Every word typed has to be in the name, in any order, so "press incline"
    // finds an incline press. A name that starts with what was typed comes
    // before one that only contains it; after that the list is alphabetical,
    // which is the one order nobody has to learn.
    fun matching(
        query: String = "",
        equipment: Set<Equipment> = emptySet(),
        muscles: Set<MuscleGroup> = emptySet()
    ): List<CatalogExercise> {
        val words = query.trim().lowercase().split(Whitespace).filter { it.isNotEmpty() }
        val typed = words.joinToString(" ")
        return (catalog.own + catalog.all)
            .filter { equipment.isEmpty() || it.equipment in equipment }
            .filter { muscles.isEmpty() || it.primary in muscles }
            .filter { exercise -> words.all { it in exercise.name.lowercase() } }
            .sortedWith(
                compareBy(
                    { if (typed.isNotEmpty() && it.name.lowercase().startsWith(typed)) 0 else 1 },
                    { it.name.lowercase() }
                )
            )
    }

    // What could stand in for a movement in the plan: the same muscle, or the
    // same pattern where both are compound lifts, done with what the client
    // owns and measured the way the original is. The rule today's adjustment
    // picks a substitute by, offered as a short list instead of one answer
    // because here the client is choosing for every week, not for one bad day.
    fun alternativesTo(
        key: String,
        owned: Set<Equipment>,
        injuries: Collection<Injury>,
        taken: Set<String>
    ): List<CatalogExercise> {
        val target = catalog[key] ?: return emptyList()
        return catalog.all
            .filter {
                it.key != target.key && it.key !in taken && it.isAvailableWith(owned) &&
                    !InjuryGuard.excludes(it, injuries) &&
                    it.measure in interchangeable(target.measure) &&
                    (it.primary == target.primary ||
                        (it.pattern == target.pattern && it.role == ExerciseRole.COMPOUND))
            }
            .sortedWith(
                compareBy(
                    { closeness(it, target) },
                    { if (it.measure == target.measure) 0 else 1 },
                    { if (it.staple) 0 else 1 },
                    { -it.secondary.count { muscle -> muscle in target.secondary } },
                    { it.key }
                )
            )
            .take(ALTERNATIVES)
    }

    // A rep target transfers between a loaded and an unloaded movement; a hold
    // measured in seconds does not become one measured in reps.
    private fun interchangeable(measure: ExerciseMeasure): Set<ExerciseMeasure> =
        if (measure == ExerciseMeasure.DURATION) {
            setOf(ExerciseMeasure.DURATION)
        } else {
            setOf(ExerciseMeasure.REPS, ExerciseMeasure.WEIGHT_AND_REPS)
        }

    private fun closeness(candidate: CatalogExercise, target: CatalogExercise): Int = when {
        candidate.primary == target.primary && candidate.pattern == target.pattern -> 0
        candidate.primary == target.primary -> 1
        else -> 2
    }

    private companion object {
        const val ALTERNATIVES = 5
        val Whitespace = Regex("\\s+")
    }
}
