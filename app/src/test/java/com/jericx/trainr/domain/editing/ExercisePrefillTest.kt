package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExercises
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.unstuck.planned
import com.jericx.trainr.domain.unstuck.testCatalog
import com.jericx.trainr.domain.unstuck.testDay
import com.jericx.trainr.domain.unstuck.testUser
import org.junit.Test

class ExercisePrefillTest {

    private val prefill = ExercisePrefill(testCatalog)
    private val lifter = testUser()

    @Test
    fun aMovementNeverTrainedArrivesWithNumbersAlreadyInIt() {
        val bench = prefill.exerciseFor("barbell_bench_press", lifter, emptyList(), nowMillis = 0)!!

        assertThat(bench.name).isEqualTo("Bench Press (Barbell)")
        assertThat(bench.measure).isEqualTo(ExerciseMeasure.WEIGHT_AND_REPS)
        assertThat(bench.sets).hasSize(3)
        assertThat(bench.restTime).isNotNull()
        bench.sets.forEach {
            assertThat(it.targetReps).isEqualTo(6)
            assertThat(it.targetWeightKg).isAtLeast(20f)
        }
    }

    // The point of asking the engine rather than leaving the row empty.
    @Test
    fun aMovementTrainedBeforeArrivesOneStepOnFromWhereItWasLeft() {
        val done = planned("barbell_bench_press", sets = 3, id = 1, performed = 3, weightKg = 60f)
        val history = WeeklyWorkoutPlan(
            id = 1, userId = 0, weekNumber = 1, title = "Week", startDateMillis = 0,
            workoutDays = listOf(testDay(done).copy(status = WorkoutStatus.COMPLETED))
        )

        val bench = prefill.exerciseFor("barbell_bench_press", lifter, listOf(history), nowMillis = WEEK)!!

        assertThat(bench.sets.first().targetWeightKg).isEqualTo(60f)
        assertThat(bench.sets.first().targetReps).isEqualTo(9)
    }

    @Test
    fun aReplacementKeepsTheShapeItWasGiven() {
        val squat = prefill.exerciseFor(
            "barbell_squat", lifter, emptyList(), nowMillis = 0, sets = 5, restSeconds = 200
        )!!

        assertThat(squat.sets.map { it.setNumber }).containsExactly(1, 2, 3, 4, 5).inOrder()
        assertThat(squat.restTime).isEqualTo(200)
    }

    @Test
    fun aRunIsOneBlockAndAHoldIsThreeSets() {
        val run = prefill.exerciseFor("running", lifter, emptyList(), nowMillis = 0)!!
        val plank = prefill.exerciseFor("plank", lifter, emptyList(), nowMillis = 0)!!

        assertThat(run.sets).hasSize(1)
        assertThat(run.sets.single().targetSeconds).isGreaterThan(0)
        assertThat(plank.sets).hasSize(3)
        assertThat(plank.sets.first().targetReps).isNull()
    }

    @Test
    fun aKeyTheCatalogDoesNotKnowIsNotAnExercise() {
        assertThat(prefill.exerciseFor("nope", lifter, emptyList(), nowMillis = 0)).isNull()
    }

    private companion object {
        const val WEEK = 7 * 86_400_000L
    }

    // The shipped catalog with one movement of the client's own beside it.
    private val landmine = OwnExercises.entry(
        key = "own_landmine",
        name = "Landmine press",
        equipment = Equipment.BARBELL,
        primary = MuscleGroup.SHOULDERS,
        measure = ExerciseMeasure.WEIGHT_AND_REPS
    )
    private val withTheirs = object : ExerciseCatalog {
        override val all = testCatalog.all
        override val own = listOf(landmine)
        override fun get(key: String) = testCatalog[key] ?: landmine.takeIf { it.key == key }
    }

    // Nothing is known about it that a starting weight could be worked out
    // from, so none is invented: the reps are offered and the weight is theirs.
    @Test
    fun aMovementOfTheirOwnArrivesWithRepsAndNoGuessedWeight() {
        val added = ExercisePrefill(withTheirs).exerciseFor("own_landmine", lifter, emptyList(), nowMillis = 0)!!

        assertThat(added.name).isEqualTo("Landmine press")
        assertThat(added.sets).hasSize(3)
        added.sets.forEach {
            assertThat(it.targetReps).isAtLeast(1)
            assertThat(it.targetWeightKg).isNull()
        }
        assertThat(WorkoutDraft(dayNumber = 1).adding(listOf(added)).canBeSaved).isTrue()
    }
}
