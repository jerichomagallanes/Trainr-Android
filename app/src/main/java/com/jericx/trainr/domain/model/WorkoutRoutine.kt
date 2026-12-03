package com.jericx.trainr.domain.model

import com.jericx.trainr.domain.unstuck.ActualOrigin

data class WeeklyWorkoutPlan(
    val id: Long = 0,
    val userId: Long,
    val weekNumber: Int,
    val title: String,
    // Midnight UTC on the calendar date the week begins, not local midnight: a
    // week's dates are the plan's and must not move with the phone. A day's
    // date is this plus dayNumber - 1 days.
    val startDateMillis: Long? = null,
    val workoutDays: List<WorkoutDay>,
    val origin: PlanOrigin = PlanOrigin.GENERATED,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// Who shaped the week, which decides what the week after it is. A week the app
// wrote is rebuilt around the client's answers and keeps its movements only
// while each still has a place. A week the client changed by hand is theirs:
// the next one keeps every workout, movement and set count exactly as they
// left it and only moves the numbers.
enum class PlanOrigin {
    GENERATED,
    CUSTOM
}

data class WeekOutline(
    val id: Long,
    val weekNumber: Int,
    val startDateMillis: Long?,
    val days: List<DayOutline>
)

data class DayOutline(val id: Long, val dayNumber: Int)

data class WorkoutDay(
    val id: Long = 0,
    val dayNumber: Int,
    val title: String,
    val status: WorkoutStatus = WorkoutStatus.NOT_STARTED,
    val duration: Int,
    val exerciseCount: Int,
    val equipment: List<String>,
    val exercises: List<WorkoutExercise> = emptyList(),
    val completedAt: Long? = null,
    // When the first thing was done on the day, on the wall clock: with
    // completedAt, how long the session took. Null until something is done,
    // and again once everything done has been taken back.
    val startedAt: Long? = null
) {
    // A ticked set is work performed, whether or not its exercise was finished.
    val hasPerformedWork: Boolean
        get() = exercises.any { exercise ->
            !exercise.isOmittedToday &&
                (exercise.isCompleted || exercise.sets.any { it.isCompleted })
        }

    // Finishing early closes the day whatever was logged, so the status alone
    // would count a session nobody performed as a day of training.
    val countsAsCompleted: Boolean
        get() = status == WorkoutStatus.COMPLETED && hasPerformedWork
}

data class WorkoutExercise(
    val id: Long = 0,
    // Canonical slug (goblet_squat) that history is matched on. The display
    // name may vary between weeks and locales; this must not.
    val exerciseKey: String = "",
    val name: String,
    val measure: ExerciseMeasure = ExerciseMeasure.REPS,
    val sets: List<ExerciseSet> = emptyList(),
    val setCount: Int? = null,
    val reps: String? = null,
    val duration: String? = null,
    // Independent: ten minutes of "5 sets of 1 minute" is not five minutes, so
    // neither can be derived from the other.
    val durationMinutes: Int = 0,
    val restTime: Int? = null,
    val equipment: List<String> = emptyList(),
    val videoTutorialUrl: String? = null,
    val isCompleted: Boolean = false,
    val notes: String = "",
    val sortOrder: Int = 0,
    val addedBy: Long? = null,
    // The reps the client typed for this movement, kept apart from the targets
    // because those climb a rep before the load moves: without it, the week
    // the load goes up has no way to know which number to come back to.
    val pinnedReps: Int? = null,
    // Movements that share a number are done back to back, one set of each,
    // with the rest taken after the last of them. Only the sharing means
    // anything: the number itself is never shown.
    val supersetGroup: Int? = null
) {
    val isOmittedToday: Boolean get() = sets.isNotEmpty() && sets.all { it.omittedBy != null }
}

data class ExerciseSet(
    val id: Long = 0,
    val setNumber: Int,
    val targetReps: Int? = null,
    val targetWeightKg: Float? = null,
    val targetSeconds: Int? = null,
    val actualReps: Int? = null,
    val actualWeightKg: Float? = null,
    val actualSeconds: Int? = null,
    val isCompleted: Boolean = false,
    val actualOrigin: ActualOrigin = ActualOrigin.NONE,
    val omittedBy: Long? = null
)

enum class ExerciseMeasure {
    WEIGHT_AND_REPS,
    REPS,
    DURATION
}

enum class WorkoutStatus {
    NOT_STARTED,
    IN_PROGRESS,
    COMPLETED;

    companion object {
        fun derived(performed: Int, planned: Int): WorkoutStatus = when (performed) {
            0 -> NOT_STARTED
            planned -> COMPLETED
            else -> IN_PROGRESS
        }
    }
}
