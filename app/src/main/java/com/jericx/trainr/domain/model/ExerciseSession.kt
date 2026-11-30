package com.jericx.trainr.domain.model

// One performance of one movement, as the exercise page lists it. It carries
// the week's anchor rather than a date of its own: a day's date is the plan's,
// and is worked out the one way every other screen works it out.
data class ExerciseSession(
    val dayId: Long,
    val title: String,
    val weekNumber: Int,
    val dayNumber: Int,
    val weekStartMillis: Long?,
    val weekCreatedAt: Long,
    val measure: ExerciseMeasure,
    val sets: List<PerformedSet>
)

// What was done, never what was asked: a set nobody ticked is not here.
data class PerformedSet(
    val setNumber: Int,
    val reps: Int? = null,
    val weightKg: Float? = null,
    val seconds: Int? = null
)
