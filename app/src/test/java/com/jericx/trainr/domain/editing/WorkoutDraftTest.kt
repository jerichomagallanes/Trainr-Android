package com.jericx.trainr.domain.editing

import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.unstuck.planned
import com.jericx.trainr.domain.unstuck.testDay
import org.junit.Test

class WorkoutDraftTest {

    private val bench = planned("barbell_bench_press", sets = 3, id = 1, weightKg = 60f)
    private val pushUp = planned("push_up", sets = 3, id = 2, reps = 12)
    private val plank = planned("plank", sets = 2, id = 3, seconds = 45)
    private val squat = planned("barbell_squat", sets = 3, id = 0, weightKg = 100f)

    private val day = testDay(bench, pushUp, plank)
    private val draft = WorkoutDraft.of(day)

    private fun WorkoutDraft.keys() = exercises.map { it.exercise.exerciseKey }
    private fun WorkoutDraft.keyOf(exerciseKey: String) =
        exercises.first { it.exercise.exerciseKey == exerciseKey }.key

    @Test
    fun aMovementIsInAWorkoutOnce() {
        val added = draft.adding(listOf(squat, bench, squat))

        assertThat(added.keys())
            .containsExactly("barbell_bench_press", "push_up", "plank", "barbell_squat").inOrder()
        assertThat(added.exercises.map { it.key }).containsNoDuplicates()
    }

    @Test
    fun aWorkoutStopsTakingMovementsAtItsLimit() {
        val many = (1..30).map { squat.copy(exerciseKey = "movement_$it") }

        val full = WorkoutDraft(dayNumber = 1).adding(many)

        assertThat(full.exercises).hasSize(WorkoutDraft.MAX_EXERCISES)
        assertThat(full.canTakeAnotherExercise).isFalse()
    }

    @Test
    fun aReplacementTakesThePlaceOfWhatItReplaced() {
        val replaced = draft.replacing(draft.keyOf("push_up"), squat)

        assertThat(replaced.keys()).containsExactly("barbell_bench_press", "barbell_squat", "plank").inOrder()
        assertThat(replaced.exercises[1].exercise.id).isEqualTo(0)
    }

    @Test
    fun aMovementAlreadyInTheWorkoutCannotReplaceAnother() {
        assertThat(draft.replacing(draft.keyOf("push_up"), bench)).isEqualTo(draft)
    }

    // Logged work is never touched: the movement it was logged against cannot
    // be swapped or taken away from under it.
    @Test
    fun aMovementWithALoggedSetCanBeNeitherReplacedNorRemoved() {
        val started = WorkoutDraft.of(
            testDay(planned("barbell_bench_press", sets = 3, id = 1, performed = 1), pushUp)
        )
        val key = started.keyOf("barbell_bench_press")

        assertThat(started.exercises.first().isLocked).isTrue()
        assertThat(started.replacing(key, squat)).isEqualTo(started)
        assertThat(started.removing(key)).isEqualTo(started)
        assertThat(started.removing(started.keyOf("push_up")).keys())
            .containsExactly("barbell_bench_press")
    }

    @Test
    fun movingChangesTheOrderAndNothingElse() {
        val moved = draft.moving(from = 2, to = 0)

        assertThat(moved.keys()).containsExactly("plank", "barbell_bench_press", "push_up").inOrder()
        assertThat(draft.moving(from = 0, to = 9)).isEqualTo(draft)
    }

    @Test
    fun aNewSetAsksWhatTheLastOneAsked() {
        val grown = draft.addingSet(draft.keyOf("barbell_bench_press"))

        val sets = grown.exercises.first().exercise.sets
        assertThat(sets).hasSize(4)
        assertThat(sets.last().setNumber).isEqualTo(4)
        assertThat(sets.last().id).isEqualTo(0)
        assertThat(sets.last().targetReps).isEqualTo(8)
        assertThat(sets.last().targetWeightKg).isEqualTo(60f)
    }

    @Test
    fun aMovementStopsTakingSetsAtItsLimit() {
        val key = draft.keyOf("push_up")
        val full = (1..20).fold(draft) { grown, _ -> grown.addingSet(key) }

        assertThat(full.exercises[1].exercise.sets).hasSize(WorkoutDraft.MAX_SETS)
    }

    @Test
    fun removingASetClosesTheGapInTheNumbers() {
        val shrunk = draft.removingSet(draft.keyOf("push_up"), setNumber = 2)

        assertThat(shrunk.exercises[1].exercise.sets.map { it.setNumber }).containsExactly(1, 2).inOrder()
    }

    @Test
    fun theLastSetAndALoggedSetBothStay() {
        val single = WorkoutDraft.of(testDay(planned("push_up", sets = 1, id = 1)))
        assertThat(single.removingSet(single.exercises.single().key, 1)).isEqualTo(single)

        val started = WorkoutDraft.of(testDay(planned("push_up", sets = 3, id = 1, performed = 1)))
        assertThat(started.removingSet(started.exercises.single().key, 1)).isEqualTo(started)
        assertThat(
            started.removingSet(started.exercises.single().key, 3).exercises.single().exercise.sets
        ).hasSize(2)
    }

    @Test
    fun aLoggedSetsTargetsAreNotRewritten() {
        val started = WorkoutDraft.of(
            testDay(planned("barbell_bench_press", sets = 2, id = 1, performed = 1, weightKg = 60f))
        )
        val key = started.exercises.single().key

        assertThat(started.retargeting(key, setNumber = 1, reps = 5, weightKg = 80f)).isEqualTo(started)
        val later = started.retargeting(key, setNumber = 2, reps = 5, weightKg = 80f)
        assertThat(later.exercises.single().exercise.sets[1].targetWeightKg).isEqualTo(80f)
    }

    @Test
    fun aSetKeepsOnlyTheTargetsItsMeasureHas() {
        val timed = draft.retargeting(draft.keyOf("plank"), 1, reps = 9, weightKg = 9f, seconds = 60)

        val set = timed.exercises[2].exercise.sets.first()
        assertThat(set.targetSeconds).isEqualTo(60)
        assertThat(set.targetReps).isNull()
        assertThat(set.targetWeightKg).isNull()
    }

    // Reps the client typed are the ones the load comes back to; a weight
    // alone says nothing about reps.
    @Test
    fun repsAreTheClientsOnceTheyTypeThemForEverySet() {
        val key = draft.keyOf("barbell_bench_press")
        val weightOnly = draft.retargeting(key, 1, reps = 8, weightKg = 70f)
        assertThat(weightOnly.toDay(day, "Workout").exercises.first().pinnedReps).isNull()

        val fives = (1..3).fold(draft) { edited, set -> edited.retargeting(key, set, reps = 5, weightKg = 80f) }
        assertThat(fives.toDay(day, "Workout").exercises.first().pinnedReps).isEqualTo(5)

        val pyramid = fives.retargeting(key, 3, reps = 3, weightKg = 90f)
        assertThat(pyramid.toDay(day, "Workout").exercises.first().pinnedReps).isNull()
    }

    @Test
    fun aNumberAlreadyChosenSurvivesAnEditThatDoesNotTouchReps() {
        val pinned = WorkoutDraft.of(testDay(bench.copy(pinnedReps = 5)))

        val grown = pinned.addingSet(pinned.exercises.single().key)

        assertThat(grown.toDay(null, "Workout").exercises.single().pinnedReps).isEqualTo(5)
    }

    @Test
    fun theStoredDayKeepsEverythingTheEditorDoesNotOwn() {
        val stored = day.copy(status = WorkoutStatus.IN_PROGRESS, completedAt = 5L)

        val saved = draft.renamed("  Push day  ").moving(0, 2).toDay(stored, "Workout")

        assertThat(saved.id).isEqualTo(stored.id)
        assertThat(saved.status).isEqualTo(WorkoutStatus.IN_PROGRESS)
        assertThat(saved.title).isEqualTo("Push day")
        assertThat(saved.exercises.map { it.id }).containsExactly(2L, 3L, 1L).inOrder()
        assertThat(saved.exercises.map { it.sortOrder }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun aWorkoutNobodyNamedTakesTheNameItIsOffered() {
        val built = WorkoutDraft(dayNumber = 3).adding(listOf(squat)).toDay(null, "Legs")

        assertThat(built.id).isEqualTo(0)
        assertThat(built.dayNumber).isEqualTo(3)
        assertThat(built.title).isEqualTo("Legs")
    }

    @Test
    fun aFinishedMovementThatGainsASetIsNoLongerFinished() {
        val finished = planned("push_up", sets = 2, id = 1, performed = 2).copy(isCompleted = true)
        val started = WorkoutDraft.of(testDay(finished))

        val grown = started.addingSet(started.exercises.single().key)

        assertThat(started.toDay(null, "Workout").exercises.single().isCompleted).isTrue()
        assertThat(grown.toDay(null, "Workout").exercises.single().isCompleted).isFalse()
    }

    @Test
    fun anEmptyWorkoutCannotBeSaved() {
        assertThat(WorkoutDraft(dayNumber = 1).canBeSaved).isFalse()
        assertThat(draft.canBeSaved).isTrue()
    }

    @Test
    fun restIsWhatWasChosenAndZeroMeansNone() {
        val key = draft.keyOf("push_up")

        assertThat(draft.resting(key, 75).exercises[1].exercise.restTime).isEqualTo(75)
        assertThat(draft.resting(key, 0).exercises[1].exercise.restTime).isEqualTo(0)
        assertThat(draft.resting(key, 9_999).exercises[1].exercise.restTime)
            .isEqualTo(WorkoutDraft.MAX_REST_SECONDS)
    }

    private fun WorkoutDraft.groups() = exercises.map { it.exercise.supersetGroup }

    // The movement that was chosen comes to sit under the one it was chosen for.
    @Test
    fun aSupersetPutsTheTwoMovementsTogether() {
        val paired = draft.pairing(draft.keyOf("barbell_bench_press"), draft.keyOf("plank"))

        assertThat(paired.keys()).containsExactly("barbell_bench_press", "plank", "push_up").inOrder()
        assertThat(paired.groups()).containsExactly(1, 1, null).inOrder()
    }

    @Test
    fun joiningAMovementAlreadyInASupersetJoinsThatSuperset() {
        val four = draft.adding(listOf(squat))
        val pair = four.pairing(four.keyOf("push_up"), four.keyOf("plank"))

        val three = pair.pairing(pair.keyOf("barbell_squat"), pair.keyOf("push_up"))

        assertThat(three.keys())
            .containsExactly("barbell_bench_press", "push_up", "plank", "barbell_squat").inOrder()
        assertThat(three.groups()).containsExactly(null, 1, 1, 1).inOrder()
    }

    @Test
    fun aSupersetOfOneIsNotASuperset() {
        val paired = draft.pairing(draft.keyOf("barbell_bench_press"), draft.keyOf("plank"))

        assertThat(paired.unpairing(paired.keyOf("plank")).groups()).containsExactly(null, null, null)
        assertThat(paired.removing(paired.keyOf("plank")).groups()).containsExactly(null, null)
    }

    @Test
    fun aReplacementStandsInTheSupersetOfWhatItReplaced() {
        val paired = draft.pairing(draft.keyOf("barbell_bench_press"), draft.keyOf("plank"))

        val replaced = paired.replacing(paired.keyOf("plank"), squat)

        assertThat(replaced.keys()).containsExactly("barbell_bench_press", "barbell_squat", "push_up").inOrder()
        assertThat(replaced.groups()).containsExactly(1, 1, null).inOrder()
    }

    @Test
    fun aMovementCannotBeSupersetWithItself() {
        val key = draft.keyOf("plank")

        assertThat(draft.pairing(key, key)).isEqualTo(draft)
    }
}
