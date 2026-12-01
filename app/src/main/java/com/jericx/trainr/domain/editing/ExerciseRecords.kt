package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.model.ExerciseSession
import com.jericx.trainr.domain.model.PerformedSet
import kotlin.math.min

// The best a client has done at one movement, read off what they logged.
// Every number here was performed; none is a target.
data class ExerciseRecords(
    val heaviest: PerformedSet? = null,
    // The set that implies the highest single, and what that single would be.
    val strongest: PerformedSet? = null,
    val estimatedOneRepMaxKg: Float? = null,
    // The most weight moved in one set: load times reps.
    val biggest: PerformedSet? = null,
    val mostReps: Int? = null,
    val longestSeconds: Int? = null
) {
    val isEmpty: Boolean
        get() = heaviest == null && mostReps == null && longestSeconds == null

    companion object {
        fun from(sessions: List<ExerciseSession>): ExerciseRecords {
            val sets = sessions.flatMap { it.sets }
            val loaded = sets.filter { (it.weightKg ?: 0f) > 0f && (it.reps ?: 0) > 0 }
            val strongest = loaded.maxByOrNull { it.oneRepMaxKg() }
            return ExerciseRecords(
                // At the same load, the set with more reps is the better one.
                heaviest = loaded.maxWithOrNull(compareBy({ it.weightKg }, { it.reps })),
                strongest = strongest,
                estimatedOneRepMaxKg = strongest?.oneRepMaxKg(),
                biggest = loaded.maxByOrNull { it.volumeKg() },
                mostReps = sets.mapNotNull { it.reps }.maxOrNull(),
                longestSeconds = sets.mapNotNull { it.seconds }.maxOrNull()
            )
        }
    }
}

// Epley, clamped where the engine clamps it: past twelve reps a set says more
// about endurance than about a maximum, and the estimate stops being one.
fun PerformedSet.oneRepMaxKg(): Float {
    val load = weightKg ?: return 0f
    val counted = min(reps ?: 0, EPLEY_CEILING_REPS)
    return if (counted <= 1) load else load * (1 + counted / EPLEY_DIVISOR)
}

fun PerformedSet.volumeKg(): Float = (weightKg ?: 0f) * (reps ?: 0)

// One point per session for the chart: the heaviest load where there is one,
// otherwise the most reps, otherwise the longest hold. Oldest first, because
// that is the way a chart is read.
fun List<ExerciseSession>.bestPerSession(): List<Pair<ExerciseSession, Float>> =
    reversed().mapNotNull { session ->
        val sets = session.sets
        val best = sets.mapNotNull { it.weightKg }.filter { it > 0f }.maxOrNull()
            ?: sets.mapNotNull { it.reps }.maxOrNull()?.toFloat()
            ?: sets.mapNotNull { it.seconds }.maxOrNull()?.toFloat()
        best?.let { session to it }
    }

private const val EPLEY_CEILING_REPS = 12
private const val EPLEY_DIVISOR = 30f
