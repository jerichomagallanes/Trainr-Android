package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.MuscleRegion
import com.jericx.trainr.domain.model.WorkoutExercise

// What a workout is mostly about, in the words people name their own by.
enum class WorkoutFocus { CHEST, BACK, SHOULDERS, ARMS, CORE, LEGS, CARDIO, FULL_BODY }

// A name for a workout nobody named: the one or two things it trains most,
// counted in sets because that is what a session is made of. Offered, never
// imposed; an empty answer leaves the caller to fall back on a plain word.
fun focusOf(exercises: List<WorkoutExercise>, catalog: ExerciseCatalog): List<WorkoutFocus> {
    val sets = linkedMapOf<WorkoutFocus, Int>()
    exercises.forEach { exercise ->
        val focus = catalog[exercise.exerciseKey]?.primary?.focus() ?: return@forEach
        sets[focus] = (sets[focus] ?: 0) + exercise.sets.size.coerceAtLeast(1)
    }
    // Stable, so ties keep the order the client put them in.
    return sets.entries.sortedByDescending { it.value }.take(NAMED).map { it.key }
}

private fun MuscleGroup.focus(): WorkoutFocus? = when (region) {
    MuscleRegion.CHEST -> WorkoutFocus.CHEST
    MuscleRegion.BACK -> WorkoutFocus.BACK
    MuscleRegion.SHOULDERS -> WorkoutFocus.SHOULDERS
    MuscleRegion.ARMS -> WorkoutFocus.ARMS
    MuscleRegion.CORE -> WorkoutFocus.CORE
    MuscleRegion.QUADS, MuscleRegion.HAMSTRINGS, MuscleRegion.HIPS, MuscleRegion.CALVES ->
        WorkoutFocus.LEGS
    MuscleRegion.OTHER -> when (this) {
        MuscleGroup.CARDIO -> WorkoutFocus.CARDIO
        MuscleGroup.FULL_BODY -> WorkoutFocus.FULL_BODY
        else -> null
    }
}

private const val NAMED = 2
