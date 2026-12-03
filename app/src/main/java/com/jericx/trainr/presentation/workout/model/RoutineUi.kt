package com.jericx.trainr.presentation.workout.model

import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.unstuck.ActualOrigin

import kotlin.math.roundToInt

data class RoutineUi(
    val title: String,
    val exercises: List<ExerciseUi>
) {
    val completedCount: Int get() = exercises.count { it.isCompleted }

    val totalMinutes: Int get() = exercises.sumOf { it.minutes }

    val completionPercentage: Int
        get() = if (exercises.isEmpty()) 0 else (completedCount * 100.0 / exercises.size).roundToInt()

    val isComplete: Boolean get() = exercises.isNotEmpty() && completedCount == exercises.size

    val plannedExerciseCount: Int get() = exercises.count { !it.isOmitted }

    val performedExerciseCount: Int get() = exercises.count { !it.isOmitted && it.isPerformed }

    val hasUnperformedWork: Boolean get() = exercises.any { !it.isOmitted && !it.isPerformed }

    // What the stats at the top count. The sets an adjustment omitted are not
    // today's work, so they are neither planned nor done.
    val plannedSetCount: Int get() = plannedSets.size

    val tickedSetCount: Int get() = plannedSets.count { it.isCompleted }

    val untickedSetCount: Int get() = plannedSetCount - tickedSetCount

    // Weight times reps over the ticked sets, in kilograms. Each number is the
    // one logged or, with nothing typed, the one prescribed: ticking an
    // untouched row is saying the prescription was done. A movement timed or
    // counted without a weight lifts nothing to add.
    val volumeKg: Float
        get() = exercises
            .filter { it.measure == ExerciseMeasure.WEIGHT_AND_REPS }
            .flatMap { exercise -> exercise.sets.filter { it.omittedBy == null && it.isCompleted } }
            .sumOf { set ->
                val weight = set.actualWeightKg ?: set.targetWeightKg ?: 0f
                val reps = set.actualReps ?: set.targetReps ?: 0
                (weight * reps).toDouble()
            }
            .toFloat()

    private val plannedSets: List<ExerciseSet>
        get() = exercises.flatMap { exercise -> exercise.sets.filter { it.omittedBy == null } }

    // The rest chosen on the screen, which the next tick of this movement uses.
    fun withRest(position: Int, seconds: Int): RoutineUi = copy(
        exercises = exercises.map {
            if (it.position == position) it.copy(restSeconds = seconds) else it
        }
    )

    fun updateSet(position: Int, set: ExerciseSet): RoutineUi = copy(
        exercises = exercises.map { exercise ->
            if (exercise.position != position) {
                exercise
            } else {
                exercise.copy(
                    sets = exercise.sets.map {
                        if (it.setNumber == set.setNumber) set.withOriginAfter(it) else it
                    }
                ).tickedFromItsSets()
            }
        }
    )

    fun addSet(position: Int): RoutineUi = copy(
        exercises = exercises.map { exercise ->
            if (exercise.position != position) {
                exercise
            } else {
                val last = exercise.sets.lastOrNull()
                val taken = exercise.sets.map { it.setNumber } + exercise.omittedSetNumbers
                exercise.copy(
                    sets = exercise.sets + ExerciseSet(
                        setNumber = (taken.maxOrNull() ?: 0) + 1,
                        targetReps = last?.targetReps,
                        targetWeightKg = last?.targetWeightKg,
                        targetSeconds = last?.targetSeconds
                    )
                ).tickedFromItsSets()
            }
        }
    )

    // Matched by set number, not instance: a reload replaces instances with
    // equal-looking copies, so the row reporting the swipe may hold the old one.
    fun removeSet(position: Int, setNumber: Int): RoutineUi = copy(
        exercises = exercises.map { exercise ->
            if (exercise.position != position) {
                exercise
            } else {
                exercise.copy(
                    sets = exercise.sets
                        .filter { it.setNumber != setNumber }
                        .mapIndexed { index, kept -> kept.copy(setNumber = index + 1) }
                ).tickedFromItsSets()
            }
        }
    )

    fun completeAll(): RoutineUi = copy(
        exercises = exercises.map { it.loggedAsPrescribed() }
    )

    // Clears the actuals only — logging never wrote to the prescription — and
    // leaves hand-added or deleted sets alone, which would be undo instead.
    fun clearProgress(): RoutineUi = copy(
        exercises = exercises.map { exercise ->
            exercise.copy(
                isCompleted = false,
                sets = exercise.sets.map {
                    it.copy(
                        actualReps = null,
                        actualWeightKg = null,
                        actualSeconds = null,
                        isCompleted = false,
                        actualOrigin = ActualOrigin.NONE
                    )
                }
            )
        }
    )

    // The movement to go to straight after a set of a superset: the first
    // other one in it that has not yet done the set of this round. Null when
    // the round is finished, or the movement is not in a superset, and then
    // what follows the set is the rest. Rounds are counted by a set's place
    // among the planned ones, since an adjustment can leave gaps in the numbers.
    fun nextInRound(exercise: ExerciseUi, setNumber: Int): ExerciseUi? {
        val group = exercise.supersetGroup ?: return null
        val round = exercise.sets.indexOfFirst { it.setNumber == setNumber }
        if (round < 0) return null
        return exercises.firstOrNull { other ->
            other.position != exercise.position && other.supersetGroup == group &&
                other.sets.getOrNull(round)?.isCompleted == false
        }
    }

    val hasProgress: Boolean
        get() = exercises.any { exercise ->
            exercise.isCompleted || exercise.sets.any {
                it.isCompleted || it.actualReps != null ||
                    it.actualWeightKg != null || it.actualSeconds != null
            }
        }
}

// An exercise is done when its sets are, applied beside every set edit so the
// two cannot disagree; a blank set logs its prescription below, or PREVIOUS and
// next week's progression read a finished day back as skipped.
private fun ExerciseUi.tickedFromItsSets(): ExerciseUi =
    copy(isCompleted = sets.isNotEmpty() && sets.all { it.isCompleted })

private fun ExerciseUi.loggedAsPrescribed(): ExerciseUi = copy(
    isCompleted = true,
    sets = sets.map {
        it.copy(
            actualReps = it.actualReps ?: it.targetReps,
            actualWeightKg = it.actualWeightKg ?: it.targetWeightKg,
            actualSeconds = it.actualSeconds ?: it.targetSeconds,
            isCompleted = true,
            actualOrigin = if (it.hasActuals) it.actualOrigin else ActualOrigin.CONFIRMED_TARGET
        )
    }
)

private val ExerciseUi.isOmitted: Boolean
    get() = sets.isNotEmpty() && sets.all { it.omittedBy != null }

private val ExerciseUi.isPerformed: Boolean
    get() {
        val planned = sets.filter { it.omittedBy == null }
        return if (planned.isEmpty()) isCompleted else planned.all { it.isCompleted }
    }

private val ExerciseSet.hasActuals: Boolean
    get() = actualReps != null || actualWeightKg != null || actualSeconds != null

private fun ExerciseSet.withOriginAfter(stored: ExerciseSet): ExerciseSet {
    val changed = actualReps != stored.actualReps ||
        actualWeightKg != stored.actualWeightKg ||
        actualSeconds != stored.actualSeconds
    return copy(
        actualOrigin = when {
            !hasActuals -> ActualOrigin.NONE
            changed -> ActualOrigin.TYPED
            else -> stored.actualOrigin
        }
    )
}
