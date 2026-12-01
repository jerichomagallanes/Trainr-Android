package com.jericx.trainr.domain.editing

import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSession
import com.jericx.trainr.domain.model.PerformedSet
import org.junit.Test

class ExerciseRecordsTest {

    private fun session(week: Int, vararg sets: PerformedSet) = ExerciseSession(
        dayId = week.toLong(), title = "Push", weekNumber = week, dayNumber = 1,
        weekStartMillis = null, weekCreatedAt = 0, measure = ExerciseMeasure.WEIGHT_AND_REPS,
        sets = sets.toList()
    )

    private fun set(number: Int, reps: Int? = null, kg: Float? = null, seconds: Int? = null) =
        PerformedSet(number, reps, kg, seconds)

    // Newest first, the order the repository hands them over in.
    private val bench = listOf(
        session(3, set(1, 5, 80f), set(2, 4, 80f)),
        session(2, set(1, 10, 60f), set(2, 12, 60f)),
        session(1, set(1, 8, 50f))
    )

    @Test
    fun theHeaviestSetIsTheHeaviestLoadAndAtThatLoadTheMostReps() {
        assertThat(ExerciseRecords.from(bench).heaviest).isEqualTo(set(1, 5, 80f))
    }

    @Test
    fun theStrongestSetIsTheOneThatImpliesTheBiggestSingle() {
        val records = ExerciseRecords.from(bench)

        assertThat(records.strongest).isEqualTo(set(1, 5, 80f))
        assertThat(records.estimatedOneRepMaxKg).isWithin(0.01f).of(80f * (1 + 5 / 30f))
    }

    @Test
    fun theBiggestSetIsLoadTimesReps() {
        assertThat(ExerciseRecords.from(bench).biggest).isEqualTo(set(2, 12, 60f))
    }

    // Twenty reps says more about endurance than about a maximum.
    @Test
    fun theEstimateStopsCountingRepsAtTwelve() {
        assertThat(set(1, 20, 60f).oneRepMaxKg()).isEqualTo(set(1, 12, 60f).oneRepMaxKg())
        assertThat(set(1, 1, 100f).oneRepMaxKg()).isEqualTo(100f)
    }

    @Test
    fun aBodyweightMovementHasRepsAndATimedOneHasSeconds() {
        val pushUps = ExerciseRecords.from(listOf(session(1, set(1, 12), set(2, 15))))
        assertThat(pushUps.heaviest).isNull()
        assertThat(pushUps.mostReps).isEqualTo(15)

        val planks = ExerciseRecords.from(listOf(session(1, set(1, seconds = 45), set(2, seconds = 60))))
        assertThat(planks.longestSeconds).isEqualTo(60)
    }

    @Test
    fun nothingLoggedIsNothingToShow() {
        assertThat(ExerciseRecords.from(emptyList()).isEmpty).isTrue()
    }

    @Test
    fun theChartReadsOldestFirstWithOnePointASession() {
        assertThat(bench.bestPerSession().map { it.second }).containsExactly(50f, 60f, 80f).inOrder()
        assertThat(
            listOf(session(2, set(1, 15)), session(1, set(1, 12))).bestPerSession().map { it.second }
        ).containsExactly(12f, 15f).inOrder()
    }
}
