package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.unstuck.ActualOrigin

// A workout as it was planned and nothing of how it went: the same movements
// asking the same of every set, with no row of its own yet. What a copy of a
// workout is, whether it lands on another day or in another week.
fun WorkoutDay.unlogged(): WorkoutDay = copy(
    id = 0,
    status = WorkoutStatus.NOT_STARTED,
    completedAt = null,
    startedAt = null,
    // A substitute was for the day it was swapped in on, and the movement it
    // stood in for is still in the plan.
    exercises = exercises.filter { it.addedBy == null }
        .mapIndexed { index, exercise -> exercise.unlogged().copy(sortOrder = index) }
)

fun WorkoutExercise.unlogged(): WorkoutExercise = copy(
    id = 0,
    isCompleted = false,
    sets = sets.mapIndexed { index, set ->
        set.copy(
            id = 0,
            setNumber = index + 1,
            actualReps = null,
            actualWeightKg = null,
            actualSeconds = null,
            isCompleted = false,
            actualOrigin = ActualOrigin.NONE,
            // Cut for one day by that day's adjustment, and back in the plan.
            omittedBy = null
        )
    }
)
