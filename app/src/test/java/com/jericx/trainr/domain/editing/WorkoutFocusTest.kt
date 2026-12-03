package com.jericx.trainr.domain.editing

import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.unstuck.planned
import com.jericx.trainr.domain.unstuck.testCatalog
import org.junit.Test

class WorkoutFocusTest {

    @Test
    fun aWorkoutIsNamedForTheTwoThingsItTrainsMost() {
        val push = listOf(
            planned("barbell_bench_press", sets = 4, id = 1),
            planned("push_up", sets = 3, id = 2),
            planned("plank", sets = 1, id = 3),
            planned("barbell_squat", sets = 2, id = 4)
        )

        assertThat(focusOf(push, testCatalog))
            .containsExactly(WorkoutFocus.CHEST, WorkoutFocus.LEGS).inOrder()
    }

    @Test
    fun aTieKeepsTheOrderTheClientPutThemIn() {
        val even = listOf(
            planned("barbell_squat", sets = 3, id = 1),
            planned("barbell_bench_press", sets = 3, id = 2)
        )

        assertThat(focusOf(even, testCatalog))
            .containsExactly(WorkoutFocus.LEGS, WorkoutFocus.CHEST).inOrder()
    }

    @Test
    fun aRunIsCardioAndNothingIsNothing() {
        assertThat(focusOf(listOf(planned("running", sets = 1, id = 1)), testCatalog))
            .containsExactly(WorkoutFocus.CARDIO)
        assertThat(focusOf(emptyList(), testCatalog)).isEmpty()
    }
}
