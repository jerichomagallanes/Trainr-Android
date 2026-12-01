package com.jericx.trainr.domain.unstuck

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SessionEstimateTest {

    private val user = testUser()

    @Test
    fun remainingScopeCountsOnlyUnperformedWork() {
        val day = testDay(
            planned("barbell_bench_press", sets = 4, id = 1, performed = 2)
        )

        val whole = SessionEstimate.minutes(day, user, TimeScope.WHOLE_SESSION, testCatalog)
        val remaining = SessionEstimate.minutes(day, user, TimeScope.REMAINING, testCatalog)

        assertThat(remaining).isLessThan(whole)
        assertThat(remaining).isEqualTo(
            SessionEstimate.minutes(
                testDay(planned("barbell_bench_press", sets = 2, id = 1)),
                user,
                TimeScope.WHOLE_SESSION,
                testCatalog
            )
        )
    }

    @Test
    fun anExerciseWithNothingLeftCostsNothingAndNoTransition() {
        val one = testDay(planned("barbell_bench_press", sets = 3, id = 1))
        val plusFinished = testDay(
            planned("barbell_bench_press", sets = 3, id = 1),
            planned("dumbbell_bicep_curl", sets = 3, id = 2, performed = 3)
        )

        assertThat(SessionEstimate.minutes(plusFinished, user, TimeScope.REMAINING, testCatalog))
            .isEqualTo(SessionEstimate.minutes(one, user, TimeScope.REMAINING, testCatalog))
    }

    @Test
    fun omittedSetsAreNotPlannedWork() {
        val whole = testDay(planned("dumbbell_bicep_curl", sets = 4, id = 1))
        val partlyOmitted = testDay(planned("dumbbell_bicep_curl", sets = 4, id = 1, omitted = 2))

        assertThat(SessionEstimate.minutes(partlyOmitted, user, TimeScope.WHOLE_SESSION, testCatalog))
            .isLessThan(SessionEstimate.minutes(whole, user, TimeScope.WHOLE_SESSION, testCatalog))
    }

    // Two movements done back to back share one rest a round, so the pair
    // takes less time than the same two done one after the other.
    @Test
    fun aSupersetIsCountedWithOneRestARound() {
        val bench = planned("barbell_bench_press", sets = 3, id = 1, rest = 120)
        val row = planned("barbell_bent_over_row", sets = 3, id = 2, rest = 120)
        val apart = testDay(bench, row)
        val together = testDay(bench.copy(supersetGroup = 1), row.copy(supersetGroup = 1))

        val saved = SessionEstimate.minutes(apart, user, TimeScope.WHOLE_SESSION, testCatalog) -
            SessionEstimate.minutes(together, user, TimeScope.WHOLE_SESSION, testCatalog)

        assertThat(saved).isEqualTo(4)
        assertThat(SessionEstimate.restsBetweenSets(together, together.exercises[0])).isFalse()
        assertThat(SessionEstimate.restsBetweenSets(together, together.exercises[1])).isTrue()
    }

    @Test
    fun aRestTheClientTurnedOffIsNotReplacedByTheDefault() {
        val bench = planned("barbell_bench_press", sets = 3, id = 1, rest = 0)

        assertThat(SessionEstimate.restSeconds(bench, user, testCatalog)).isEqualTo(0)
        assertThat(SessionEstimate.restSeconds(bench.copy(restTime = null), user, testCatalog))
            .isGreaterThan(0)
    }
}
