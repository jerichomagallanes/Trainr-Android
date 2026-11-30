package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.ExerciseRole
import com.jericx.trainr.domain.catalog.InjuryGuard
import com.jericx.trainr.domain.catalog.MovementPattern
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.role
import com.jericx.trainr.domain.generation.ExerciseHistory
import com.jericx.trainr.domain.generation.ProgressionEngine
import com.jericx.trainr.domain.generation.ProgressionRequest
import com.jericx.trainr.domain.generation.SessionBudget
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutExercise

// What a movement added by hand starts with. The engine that writes a week
// answers, so a movement the client has trained arrives one step on from where
// they left it, and one they have not arrives as the same estimate a written
// week would open with. An empty row would ask them for a number the app
// already has a better guess at than they do.
class ExercisePrefill(private val catalog: ExerciseCatalog) {

    fun exerciseFor(
        key: String,
        user: UserProfile,
        // Every stored week, in any order.
        history: List<WeeklyWorkoutPlan>,
        nowMillis: Long,
        // Replacing a movement keeps the shape it sat in.
        sets: Int? = null,
        restSeconds: Int? = null
    ): WorkoutExercise? {
        val movement = catalog[key] ?: return null
        val target = ProgressionEngine.next(
            ProgressionRequest(
                user = user,
                exercise = movement,
                history = ExerciseHistory.from(history, key),
                sets = sets ?: openingSets(movement),
                nowMillis = nowMillis,
                cautioned = InjuryGuard.cautionsFor(movement, user.injuries).isNotEmpty()
            )
        )
        // The engine may answer with fewer sets than it was asked for, after a
        // month away for one. The count here is the client's to choose, so it
        // is the one they are given and the engine only fills it.
        val asked = sets ?: target.sets.size
        val filled = (1..asked).map { number ->
            (target.sets.getOrNull(number - 1) ?: target.sets.last()).copy(setNumber = number)
        }.map { set ->
            // A first weight is estimated from what is known about a movement,
            // and about one of the client's own nothing is: the weight is left
            // for them to write, and next week follows what they lifted.
            if (movement.isOwn && target.isEstimate) set.copy(targetWeightKg = null) else set
        }
        return WorkoutExercise(
            exerciseKey = movement.key,
            name = movement.name,
            measure = movement.measure,
            sets = filled,
            setCount = filled.size,
            restTime = restSeconds ?: SessionBudget.restSeconds(user.fitnessGoal, movement.role)
        )
    }

    // A block of conditioning or a stretch is done once; everything counted,
    // and a hold, is done three times, which is where every goal's own table
    // puts a movement that is neither first nor last in the session.
    private fun openingSets(movement: CatalogExercise): Int {
        val isOneBlock = movement.role == ExerciseRole.TIMED &&
            (movement.primary == MuscleGroup.CARDIO ||
                movement.pattern == MovementPattern.CONDITIONING ||
                movement.pattern == MovementPattern.MOBILITY)
        return if (isOneBlock) 1 else OPENING_SETS
    }

    private companion object {
        const val OPENING_SETS = 3
    }
}
