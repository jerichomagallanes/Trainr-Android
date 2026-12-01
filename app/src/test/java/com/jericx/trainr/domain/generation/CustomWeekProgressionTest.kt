package com.jericx.trainr.domain.generation

import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.FitnessGoal
import com.jericx.trainr.domain.model.PlanOrigin
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.unstuck.planned
import com.jericx.trainr.domain.unstuck.testCatalog
import com.jericx.trainr.domain.unstuck.testUser
import org.junit.Test

class CustomWeekProgressionTest {

    private val progression = CustomWeekProgression(testCatalog)

    // Muscle gain, intermediate: a compound's own window is 6-10.
    private val lifter = testUser()

    private fun week(number: Int, vararg days: WorkoutDay) = WeeklyWorkoutPlan(
        id = number.toLong(), userId = 7, weekNumber = number, title = "My split",
        startDateMillis = (number - 1) * WEEK, workoutDays = days.toList(), origin = PlanOrigin.CUSTOM
    )

    private fun day(number: Int, title: String, vararg exercises: WorkoutExercise) = WorkoutDay(
        id = number * 10L, dayNumber = number, title = title, duration = 0,
        exerciseCount = exercises.size, equipment = emptyList(), exercises = exercises.toList()
    )

    private fun lift(key: String, sets: Int, reps: Int, kg: Float?, id: Long = 1, pinned: Int? = null) =
        planned(key, sets, id, reps = reps, weightKg = kg).copy(pinnedReps = pinned)

    private fun WorkoutExercise.done(kg: Float? = null) = copy(
        isCompleted = true,
        sets = sets.map {
            it.copy(
                actualReps = it.targetReps, actualWeightKg = kg ?: it.targetWeightKg,
                actualSeconds = it.targetSeconds, isCompleted = true
            )
        }
    )

    private fun WorkoutDay.finished() =
        copy(status = WorkoutStatus.COMPLETED, exercises = exercises.map { it.done() })

    private fun nextAfter(vararg newestFirst: WeeklyWorkoutPlan, user: UserProfile = lifter): WeeklyWorkoutPlan {
        val latest = newestFirst.first()
        return progression.next(
            latest,
            PlanRequest(user, latest.weekNumber + 1, latest.weekNumber * WEEK, newestFirst.toList())
        )
    }

    private fun WeeklyWorkoutPlan.only() = workoutDays.single().exercises.single()

    // The promise the editor makes: what you change stays changed.
    @Test
    fun everyWorkoutMovementAndSetCountComesBackAsTheClientLeftIt() {
        val built = week(
            1,
            day(
                2, "Push",
                lift("barbell_bench_press", sets = 5, reps = 8, kg = 60f, id = 1),
                lift("push_up", sets = 2, reps = 15, kg = null, id = 2),
                planned("plank", sets = 4, id = 3, seconds = 45)
            ).finished(),
            day(5, "Legs", lift("barbell_squat", sets = 6, reps = 6, kg = 100f, id = 4)).finished()
        )

        val next = nextAfter(built)

        assertThat(next.origin).isEqualTo(PlanOrigin.CUSTOM)
        assertThat(next.weekNumber).isEqualTo(2)
        assertThat(next.workoutDays.map { it.dayNumber to it.title })
            .containsExactly(2 to "Push", 5 to "Legs").inOrder()
        assertThat(next.workoutDays.map { day -> day.exercises.map { it.exerciseKey to it.sets.size } })
            .containsExactly(
                listOf("barbell_bench_press" to 5, "push_up" to 2, "plank" to 4),
                listOf("barbell_squat" to 6)
            ).inOrder()
    }

    @Test
    fun theNewWeekHoldsNothingThatWasLogged() {
        val next = nextAfter(week(1, day(1, "Push", lift("barbell_bench_press", 3, 8, 60f)).finished()))

        val day = next.workoutDays.single()
        assertThat(day.id).isEqualTo(0)
        assertThat(day.status).isEqualTo(WorkoutStatus.NOT_STARTED)
        assertThat(day.exercises.single().isCompleted).isFalse()
        day.exercises.single().sets.forEach {
            assertThat(it.id).isEqualTo(0)
            assertThat(it.isCompleted).isFalse()
            assertThat(it.actualReps).isNull()
            assertThat(it.actualWeightKg).isNull()
        }
    }

    // What Pro sells, for a week nobody at Trainr wrote: it still gets harder.
    @Test
    fun aMovementTrainedInFullMovesOn() {
        val next = nextAfter(week(1, day(1, "Push", lift("barbell_bench_press", 3, 8, 60f)).finished()))

        next.only().sets.forEach {
            assertThat(it.targetReps).isEqualTo(9)
            assertThat(it.targetWeightKg).isEqualTo(60f)
        }
    }

    // Five reps is below every window general fitness has. Left to the goal,
    // the first week it progressed would put the movement on eights.
    @Test
    fun repsTheClientChoseAreWhereTheLoadComesBackTo() {
        val generalist = testUser(goal = FitnessGoal.GENERAL_FITNESS)
        val first = week(1, day(1, "Push", lift("barbell_bench_press", 3, 5, 60f, pinned = 5)).finished())

        val second = nextAfter(first, user = generalist)
        assertThat(second.only().sets.map { it.targetReps }.distinct()).containsExactly(6)
        assertThat(second.only().pinnedReps).isEqualTo(5)

        val trained = second.copy(
            id = 2, workoutDays = second.workoutDays.map { it.copy(id = 20).finished() }
        )
        val third = nextAfter(trained, first, user = generalist)

        assertThat(third.only().sets.map { it.targetReps }.distinct()).containsExactly(5)
        assertThat(third.only().sets.first().targetWeightKg).isGreaterThan(60f)
    }

    @Test
    fun withoutAChosenNumberTheGoalsOwnWindowStillDecides() {
        val generalist = testUser(goal = FitnessGoal.GENERAL_FITNESS)
        val first = week(1, day(1, "Push", lift("barbell_bench_press", 3, 5, 60f)).finished())

        assertThat(nextAfter(first, user = generalist).only().sets.first().targetReps).isEqualTo(8)
    }

    @Test
    fun aPyramidIsLeftExactlyAsItWas() {
        val bench = lift("barbell_bench_press", 3, 12, 40f)
        val pyramid = bench.copy(
            sets = listOf(
                bench.sets[0],
                bench.sets[1].copy(targetReps = 10, targetWeightKg = 45f),
                bench.sets[2].copy(targetReps = 8, targetWeightKg = 50f)
            )
        )

        val next = nextAfter(week(1, day(1, "Push", pyramid).finished()))

        assertThat(next.only().sets.map { it.targetReps to it.targetWeightKg })
            .containsExactly(12 to 40f, 10 to 45f, 8 to 50f).inOrder()
    }

    // The newest week is the client's latest word. An older session that was
    // performed must not be what the next week is built from.
    @Test
    fun anEditNeverTrainedIsNotOverruledByAnOlderSession() {
        val trained = week(1, day(1, "Push", lift("barbell_bench_press", 3, 8, 60f)).finished())
        val edited = week(2, day(1, "Push", lift("barbell_bench_press", 5, 5, 80f, pinned = 5)))

        val next = nextAfter(edited, trained)

        assertThat(next.only().sets).hasSize(5)
        next.only().sets.forEach {
            assertThat(it.targetReps).isEqualTo(5)
            assertThat(it.targetWeightKg).isEqualTo(80f)
        }
    }

    @Test
    fun whatTodaysAdjustmentAddedOrCutDoesNotJoinThePlan() {
        val cut = planned("barbell_bench_press", sets = 3, id = 1, omitted = 2, weightKg = 60f)
        val substitute = lift("push_up", 3, 12, null, id = 2).copy(addedBy = 9)

        val next = nextAfter(week(1, day(1, "Push", cut, substitute)))

        assertThat(next.workoutDays.single().exercises.map { it.exerciseKey })
            .containsExactly("barbell_bench_press")
        assertThat(next.only().sets).hasSize(3)
        assertThat(next.only().sets.map { it.omittedBy }.distinct()).containsExactly(null)
    }

    // A weight left blank in the editor is chosen at the bar. That choice is
    // the load, not the profile's estimate of one.
    @Test
    fun aBlankWeightProgressesFromWhatWasLifted() {
        val blank = lift("barbell_bench_press", 3, 8, kg = null).done(kg = 50f)

        val next = nextAfter(week(1, day(1, "Push", blank).copy(status = WorkoutStatus.COMPLETED)))

        assertThat(next.only().sets.first().targetWeightKg).isEqualTo(50f)
        assertThat(next.only().sets.first().targetReps).isEqualTo(9)
    }

    @Test
    fun aHeavyDayAndALightDayEachKeepTheirOwnLine() {
        val built = week(
            1,
            day(1, "Heavy", lift("barbell_bench_press", 5, 5, 80f, id = 1, pinned = 5)).finished(),
            day(4, "Light", lift("barbell_bench_press", 3, 12, 50f, id = 2, pinned = 12)).finished()
        )

        val next = nextAfter(built)

        val heavy = next.workoutDays.first { it.dayNumber == 1 }.exercises.single().sets.first()
        val light = next.workoutDays.first { it.dayNumber == 4 }.exercises.single().sets.first()
        assertThat(heavy.targetWeightKg).isEqualTo(80f)
        assertThat(heavy.targetReps).isEqualTo(6)
        assertThat(light.targetWeightKg).isEqualTo(50f)
        assertThat(light.targetReps).isEqualTo(13)
    }

    @Test
    fun theCardDescribesTheWorkoutInsideIt() {
        val next = nextAfter(
            week(
                1,
                day(
                    1, "Push",
                    lift("barbell_bench_press", 3, 8, 60f, id = 1),
                    lift("push_up", 3, 12, null, id = 2)
                ).finished()
            )
        )

        val day = next.workoutDays.single()
        assertThat(day.exerciseCount).isEqualTo(2)
        assertThat(day.equipment).containsExactly("Barbell")
        assertThat(day.duration).isGreaterThan(0)
        assertThat(day.exercises.map { it.sortOrder }).containsExactly(0, 1).inOrder()
    }

    // A key this build's catalog does not know is a row written by a later
    // one. It is still part of their workout.
    @Test
    fun aMovementTheCatalogDoesNotKnowIsCarriedRatherThanDropped() {
        val unknown = lift("from_a_later_release", 3, 10, 20f).done()

        val next = nextAfter(week(1, day(1, "Push", unknown).copy(status = WorkoutStatus.COMPLETED)))

        assertThat(next.only().exerciseKey).isEqualTo("from_a_later_release")
        assertThat(next.only().sets.map { it.targetReps to it.targetWeightKg }.distinct())
            .containsExactly(10 to 20f)
    }

    private companion object {
        const val WEEK = 7 * 86_400_000L
    }
}
