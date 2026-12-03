package com.jericx.trainr.domain.generation

import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.InjuryGuard
import com.jericx.trainr.domain.editing.described
import com.jericx.trainr.domain.editing.unlogged
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.PlanOrigin
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.withoutWeekNumber

// The week after one the client shaped by hand. Its workouts, its movements,
// their order and how many sets each has are the client's and come back
// exactly; the engine is asked only what the numbers should be, one movement
// at a time. No skeleton is built and no limit is checked: those describe a
// week the app would write, and this is not one.
class CustomWeekProgression(private val catalog: ExerciseCatalog) {

    fun next(previous: WeeklyWorkoutPlan, request: PlanRequest): WeeklyWorkoutPlan =
        WeeklyWorkoutPlan(
            userId = request.user.id,
            weekNumber = request.weekNumber,
            title = previous.title.withoutWeekNumber(),
            startDateMillis = request.startDateMillis,
            origin = PlanOrigin.CUSTOM,
            workoutDays = previous.workoutDays.sortedBy { it.dayNumber }.map { day ->
                day.unlogged()
                    .let { copy ->
                        copy.copy(
                            exercises = day.exercises.filter { it.addedBy == null }
                                .mapIndexed { index, exercise ->
                                    progressed(exercise, day, previous, request)
                                        .copy(sortOrder = index)
                                }
                        )
                    }
                    .described(request.user, catalog)
            }
        )

    private fun progressed(
        exercise: WorkoutExercise,
        day: WorkoutDay,
        previous: WeeklyWorkoutPlan,
        request: PlanRequest
    ): WorkoutExercise {
        val carried = exercise.unlogged()
        val movement = catalog[exercise.exerciseKey] ?: return carried
        // Logged in another measure than the catalog gives it today, the
        // engine would be answering about a different exercise.
        if (movement.measure != exercise.measure) return carried
        // A pyramid is a decision about each set, and one number for all of
        // them would undo it.
        if (!exercise.asksTheSameOfEverySet()) return carried
        val line = lineOf(exercise, day, previous, request)
        // Nothing performed means nothing to judge, and the targets are the
        // client's latest word on what they want to try: reaching past them
        // for an older session would quietly discard an edit they made and
        // never got to train.
        if (!line.first().wasTrained(exercise.exerciseKey)) return carried

        val target = ProgressionEngine.next(
            ProgressionRequest(
                user = request.user,
                exercise = movement,
                history = ExerciseHistory.from(
                    line.map { it.anchoredOnWhatWasLifted() },
                    exercise.exerciseKey
                ),
                sets = exercise.sets.size,
                nowMillis = request.startDateMillis + (day.dayNumber - 1) * DAY_MILLIS,
                cautioned = InjuryGuard.cautionsFor(movement, request.user.injuries).isNotEmpty(),
                repWindow = exercise.pinnedReps?.let { windowFrom(it, request, movement) }
            )
        )
        // The engine answers with fewer sets after a month away. How many sets
        // a movement has here is the client's, so the count stands and only
        // what each set asks for is taken from the answer.
        return carried.copy(
            sets = carried.sets.mapIndexed { index, set ->
                val asked = target.sets.getOrNull(index) ?: target.sets.last()
                set.copy(
                    targetReps = asked.targetReps,
                    targetWeightKg = asked.targetWeightKg,
                    targetSeconds = asked.targetSeconds
                )
            }
        )
    }

    // The client's number is where the window opens, and it is as wide as the
    // goal's own, so the climb before the load moves is the one they would
    // have had on a written week.
    private fun windowFrom(pinned: Int, request: PlanRequest, movement: CatalogExercise): IntRange {
        val goal = RepWindow.forExercise(request.user, movement)
        return pinned..(pinned + (goal.last - goal.first))
    }

    // The weeks this movement is read from, the one just trained first. A
    // movement trained twice a week the same way has one history, and each
    // session is a rung on it. Trained twice a week differently, a heavy day
    // and a light one, each day is its own line: read together, the light
    // day's numbers would be what the heavy day progressed from.
    private fun lineOf(
        exercise: WorkoutExercise,
        day: WorkoutDay,
        previous: WeeklyWorkoutPlan,
        request: PlanRequest
    ): List<WeeklyWorkoutPlan> {
        val weeks = (listOf(previous) + request.history.filter { it.weekNumber != previous.weekNumber })
        val asked = previous.workoutDays
            .mapNotNull { other -> other.exercises.firstOrNull { it.isTheSameMovementAs(exercise) } }
            .map { it.sets.firstOrNull()?.asked() }
            .distinct()
        if (asked.size <= 1) return weeks
        return weeks.map { week ->
            week.copy(workoutDays = week.workoutDays.filter { it.dayNumber == day.dayNumber })
        }
    }

    private fun WeeklyWorkoutPlan.wasTrained(exerciseKey: String): Boolean =
        workoutDays.any { day ->
            day.exercises.any { exercise ->
                exercise.addedBy == null && exercise.exerciseKey == exerciseKey &&
                    exercise.sets.any { it.isCompleted }
            }
        }

    private fun WorkoutExercise.isTheSameMovementAs(other: WorkoutExercise): Boolean =
        addedBy == null && exerciseKey == other.exerciseKey

    private fun WorkoutExercise.asksTheSameOfEverySet(): Boolean =
        sets.isNotEmpty() && sets.map { it.asked() }.distinct().size == 1

    private fun ExerciseSet.asked(): Triple<Int?, Float?, Int?> =
        Triple(targetReps, targetWeightKg, targetSeconds)

    // A weight left blank in the editor is filled in at the bar. What was
    // lifted is then the only load there is to progress from, and reading the
    // blank as no load at all would send the movement back to an estimate.
    private fun WeeklyWorkoutPlan.anchoredOnWhatWasLifted(): WeeklyWorkoutPlan = copy(
        workoutDays = workoutDays.map { day ->
            day.copy(
                exercises = day.exercises.map { exercise ->
                    if (exercise.measure != ExerciseMeasure.WEIGHT_AND_REPS) {
                        exercise
                    } else {
                        exercise.copy(
                            sets = exercise.sets.map {
                                it.copy(targetWeightKg = it.targetWeightKg ?: it.actualWeightKg)
                            }
                        )
                    }
                }
            )
        }
    )

    private companion object {
        const val DAY_MILLIS = 86_400_000L
    }
}
