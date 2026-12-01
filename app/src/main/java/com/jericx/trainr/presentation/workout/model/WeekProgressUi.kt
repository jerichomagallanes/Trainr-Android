package com.jericx.trainr.presentation.workout.model

import kotlin.math.roundToInt

data class WeekProgressUi(
    val weekNumber: Int,
    val completedDays: Int,
    val totalDays: Int,
    val status: WeekStatus,
    val startDateMillis: Long,
    val endDateMillis: Long,
    val planId: Long = 0,
    // What the week's sessions took, added up from the ones that were timed to
    // an end. Null when none was, which is every week trained before sessions
    // were timed: no figure is better than a nought.
    val trainedMinutes: Int? = null
) {
    val hasTraining: Boolean get() = completedDays > 0

    val completionPercentage: Int
        get() = if (totalDays == 0) 0 else (completedDays * 100.0 / totalDays).roundToInt()
}
