package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.asDisplayText
import com.jericx.trainr.domain.unstuck.SessionEstimate
import com.jericx.trainr.domain.unstuck.TimeScope

// A day is stored with its length, its exercise count and its kit beside it,
// so a card can be drawn without reading the exercises. The generator fills
// those from its own output; a day shaped by hand has to be given the same
// three by the same arithmetic, or the card describes a workout that is no
// longer the one inside it.
fun WorkoutDay.described(user: UserProfile, catalog: ExerciseCatalog): WorkoutDay {
    val timed = exercises.map { exercise ->
        exercise.copy(
            setCount = exercise.sets.size,
            durationMinutes = SessionEstimate.exerciseMinutes(
                exercise,
                user,
                TimeScope.WHOLE_SESSION,
                catalog,
                SessionEstimate.restsBetweenSets(this, exercise)
            ) ?: 0
        )
    }
    val day = copy(exercises = timed)
    return day.copy(
        duration = SessionEstimate.minutes(day, user, TimeScope.WHOLE_SESSION, catalog),
        exerciseCount = timed.size,
        equipment = timed
            .mapNotNull { catalog[it.exerciseKey]?.equipment }
            .filterNot { it == Equipment.NONE }
            .distinct()
            .map { it.asDisplayText() }
    )
}
