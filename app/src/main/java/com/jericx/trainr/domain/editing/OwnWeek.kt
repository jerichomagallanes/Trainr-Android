package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.model.PlanOrigin
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan

// A week with nothing in it yet, for a client who would rather fill it than
// be handed one. It is theirs from the start, so the week after it keeps
// whatever they put in.
fun ownWeek(
    userId: Long,
    weekNumber: Int,
    startDateMillis: Long,
    title: String,
    nowMillis: Long
) = WeeklyWorkoutPlan(
    userId = userId,
    weekNumber = weekNumber,
    title = title,
    startDateMillis = startDateMillis,
    workoutDays = emptyList(),
    origin = PlanOrigin.CUSTOM,
    createdAt = nowMillis,
    updatedAt = nowMillis
)
