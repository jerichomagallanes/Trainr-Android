package com.jericx.trainr.domain.unstuck

import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.role
import com.jericx.trainr.domain.generation.RepWindow
import com.jericx.trainr.domain.generation.SessionBudget
import com.jericx.trainr.domain.generation.SessionMinutes
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise

// The same arithmetic the generator budgeted the day with, read back off the
// stored day. A second estimator would let a plan be built that this one calls
// too long.
object SessionEstimate {

    fun minutes(
        day: WorkoutDay,
        user: UserProfile,
        scope: TimeScope,
        catalog: ExerciseCatalog
    ): Int = SessionMinutes.forDay(
        day.exercises.mapNotNull {
            exerciseMinutes(it, user, scope, catalog, restsBetweenSets(day, it))
        }
    )

    // Null when nothing is left to count, so the day's transitions skip it too.
    fun exerciseMinutes(
        exercise: WorkoutExercise,
        user: UserProfile,
        scope: TimeScope,
        catalog: ExerciseCatalog,
        restsBetweenSets: Boolean = true
    ): Int? {
        val counted = exercise.counted(scope)
        if (counted.isEmpty()) return null
        val entry = catalog[exercise.exerciseKey]
        return SessionMinutes.forExercise(
            measure = exercise.measure,
            perSet = counted.map { it.seconds(exercise.measure, user, entry) },
            restSeconds = if (restsBetweenSets) restSeconds(exercise, user, catalog) else 0,
            unilateral = entry?.unilateral == true
        )
    }

    // What the countdown between this movement's sets runs for. Zero is the
    // client's own answer; a movement stored before rest could be chosen has
    // none, and gets what the plan would have budgeted.
    fun restSeconds(exercise: WorkoutExercise, user: UserProfile, catalog: ExerciseCatalog): Int =
        exercise.restTime ?: restFor(user, catalog[exercise.exerciseKey])

    // In a superset the rest comes once a round, after the last movement, so
    // the ones before it are counted without any.
    fun restsBetweenSets(day: WorkoutDay, exercise: WorkoutExercise): Boolean {
        val group = exercise.supersetGroup ?: return true
        val round = day.exercises.filter { it.supersetGroup == group && !it.isOmittedToday }
        return round.size < 2 || round.last() == exercise
    }

    private fun WorkoutExercise.counted(scope: TimeScope): List<ExerciseSet> =
        sets.filter { it.omittedBy == null && (scope == TimeScope.WHOLE_SESSION || !it.isCompleted) }

    private fun ExerciseSet.seconds(
        measure: ExerciseMeasure,
        user: UserProfile,
        entry: CatalogExercise?
    ): Int = if (measure == ExerciseMeasure.DURATION) {
        targetSeconds ?: 0
    } else {
        targetReps ?: entry?.let { RepWindow.forExercise(user, it).first } ?: 0
    }

    private fun restFor(user: UserProfile, entry: CatalogExercise?): Int =
        entry?.let { SessionBudget.restSeconds(user.fitnessGoal, it.role) }
            ?: SessionBudget.restSeconds(user.fitnessGoal)
}
