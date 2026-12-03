package com.jericx.trainr.presentation.workout.model

import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.Injury

data class ExerciseUi(
    val position: Int,
    val exerciseId: Long = 0,
    // The catalog's key for the movement, which its detail page is opened by.
    val exerciseKey: String = "",
    val name: String,
    val description: String,
    val minutes: Int,
    val measure: ExerciseMeasure = ExerciseMeasure.REPS,
    val sets: List<ExerciseSet> = emptyList(),
    // Today's adjustment hides these rows but storage still holds them, so
    // their numbers are taken and a new set may not reuse one.
    val omittedSetNumbers: List<Int> = emptyList(),
    // Sets from the last completed day with this movement, matched on exerciseKey.
    val previousSets: List<ExerciseSet> = emptyList(),
    val videoUrl: String? = null,
    // What the movement trains and how to perform it, both owned by the
    // catalog rather than stored with the week.
    val primaryMuscle: String = "",
    val secondaryMuscles: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    // Every injury the client declared that this movement asks care with.
    val cautions: List<Injury> = emptyList(),
    val isCompleted: Boolean = false,
    // How long the countdown between this movement's sets runs. Zero is none.
    val restSeconds: Int = 0,
    // Movements that share a group are a superset; the letter is what the
    // card calls it, and is null once the rest of the superset is not in
    // today's session.
    val supersetGroup: Int? = null,
    val supersetLetter: Int? = null
) {
    // A weight never lifted before is the app's guess from the profile, and
    // the card says so.
    val isEstimated: Boolean
        get() = measure == ExerciseMeasure.WEIGHT_AND_REPS && previousSets.isEmpty() &&
            sets.any { it.targetWeightKg != null }
}
