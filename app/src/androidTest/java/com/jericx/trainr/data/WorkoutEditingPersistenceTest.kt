package com.jericx.trainr.data

import androidx.room.withTransaction
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.data.catalog.OwnExerciseShelf
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.data.catalog.AssetExerciseCatalog
import com.jericx.trainr.data.generation.WeekPlanGenerator
import com.jericx.trainr.data.local.TrainrDatabase
import com.jericx.trainr.data.local.UnstuckMapper
import com.jericx.trainr.data.local.UserMapper
import com.jericx.trainr.data.repository.AdjustmentRepositoryImpl
import com.jericx.trainr.data.repository.UserRepositoryImpl
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.editing.ExercisePrefill
import com.jericx.trainr.domain.editing.WorkoutDraft
import com.jericx.trainr.domain.editing.described
import com.jericx.trainr.domain.generation.PlanGenerationResult
import com.jericx.trainr.domain.generation.PlanRequest
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExperienceLevel
import com.jericx.trainr.domain.model.FitnessGoal
import com.jericx.trainr.domain.model.Gender
import com.jericx.trainr.domain.model.PlanOrigin
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.ActualOrigin
import com.jericx.trainr.domain.unstuck.AdjustmentConstraint
import com.jericx.trainr.domain.unstuck.AdjustmentReason
import com.jericx.trainr.domain.unstuck.AdjustmentSnapshot
import com.jericx.trainr.domain.unstuck.ApplyResult
import com.jericx.trainr.domain.unstuck.PolicyDecision
import com.jericx.trainr.domain.unstuck.TimeScope
import com.jericx.trainr.domain.unstuck.UnstuckPolicy
import com.jericx.trainr.presentation.Screen
import com.jericx.trainr.presentation.editing.WorkoutEditorViewModel
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutEditingPersistenceTest {

    private lateinit var db: TrainrDatabase
    private lateinit var catalog: ExerciseCatalog
    private lateinit var workouts: UserRepositoryImpl
    private lateinit var adjustments: AdjustmentRepositoryImpl

    private val user = UserProfile(
        firstName = "Jericho",
        age = 30,
        gender = Gender.MALE,
        weight = 80f,
        fitnessGoal = FitnessGoal.MUSCLE_GAIN,
        experienceLevel = ExperienceLevel.INTERMEDIATE,
        availableEquipment = listOf(Equipment.DUMBBELL, Equipment.BARBELL),
        workoutDaysPerWeek = 3,
        workoutDuration = 40
    )

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, TrainrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalog = AssetExerciseCatalog(context)
        workouts = UserRepositoryImpl(db, db.userDao, UserMapper())
        adjustments = AdjustmentRepositoryImpl(
            db, db.userDao, db.unstuckDao, UnstuckMapper(), UserMapper(), catalog
        )
    }

    @After
    fun tearDown() = db.close()

    private var userId = 0L

    // The sample week's last day: not started, and still to come on the day
    // the week begins.
    private suspend fun seedWeek(): WeeklyWorkoutPlan {
        userId = workouts.saveUser(user)
        workouts.saveWeeklyWorkoutPlan(SampleWorkoutData.weekOne.copy(id = 0, userId = userId))
        return stored()
    }

    private suspend fun stored(week: Int = 1): WeeklyWorkoutPlan =
        checkNotNull(workouts.getWeeklyWorkoutPlan(userId, week))

    private suspend fun reread(dayId: Long): WorkoutDay = checkNotNull(workouts.getWorkoutDay(dayId))

    private fun WeeklyWorkoutPlan.unstarted(): WorkoutDay = workoutDays.last()

    private suspend fun save(draft: WorkoutDraft, day: WorkoutDay, planId: Long): Long =
        workouts.saveEditedDay(
            draft.toDay(day, "Workout").described(user.copy(id = userId), catalog),
            planId,
            NOW
        )

    // The promise the editor rests on: logged work is never touched. A set that
    // was performed keeps its row, its numbers and its id, because the record
    // of today's adjustment and next week's progression both point at it.
    @Test
    fun anEditKeepsEveryRowItDidNotTouchAndEveryNumberThatWasLogged() = runTest {
        val plan = seedWeek()
        val before = plan.unstarted()
        val kept = before.exercises.first()
        val removed = before.exercises[1]
        workouts.updateExerciseSet(
            kept.sets.first().copy(
                actualReps = 9, isCompleted = true, actualOrigin = ActualOrigin.TYPED
            ),
            kept.id
        )
        val day = reread(before.id)
        val added = checkNotNull(
            ExercisePrefill(catalog).exerciseFor("barbell_bench_press", user, emptyList(), NOW)
        )

        val draft = WorkoutDraft.of(day).let { draft ->
            draft.removing(draft.exercises[1].key)
                .addingSet(draft.exercises.first().key)
                .adding(listOf(added))
                .renamed("Mine")
        }
        save(draft, day, plan.id)

        val after = reread(day.id)
        assertThat(after.title).isEqualTo("Mine")
        assertThat(after.exercises.map { it.exerciseKey }).doesNotContain(removed.exerciseKey)
        assertThat(after.exercises.last().exerciseKey).isEqualTo("barbell_bench_press")
        assertThat(after.exercises.last().sets).hasSize(added.sets.size)
        assertThat(after.exerciseCount).isEqualTo(after.exercises.size)

        val same = after.exercises.first()
        assertThat(same.id).isEqualTo(kept.id)
        assertThat(same.sets).hasSize(kept.sets.size + 1)
        assertThat(same.sets.first().id).isEqualTo(kept.sets.first().id)
        assertThat(same.sets.first().actualReps).isEqualTo(9)
        assertThat(same.sets.first().isCompleted).isTrue()
        assertThat(same.sets.take(kept.sets.size).map { it.id })
            .isEqualTo(kept.sets.map { it.id })
        assertThat(after.exercises.map { it.sortOrder })
            .isEqualTo(after.exercises.indices.toList())
    }

    @Test
    fun anEditMakesTheWeekTheClientsAndLeavesItsOtherDaysAlone() = runTest {
        val plan = seedWeek()
        assertThat(plan.origin).isEqualTo(PlanOrigin.GENERATED)
        val day = plan.unstarted()

        save(WorkoutDraft.of(day).renamed("Mine"), day, plan.id)

        val after = stored()
        assertThat(after.origin).isEqualTo(PlanOrigin.CUSTOM)
        assertThat(after.workoutDays.filter { it.id != day.id })
            .isEqualTo(plan.workoutDays.filter { it.id != day.id })
    }

    @Test
    fun aWorkoutAddedToAFreeDayIsStoredWithItsSets() = runTest {
        val plan = seedWeek()
        val bench = checkNotNull(
            ExercisePrefill(catalog).exerciseFor("barbell_bench_press", user, emptyList(), NOW)
        )
        val free = (1..7).first { slot -> plan.workoutDays.none { it.dayNumber == slot } }

        val id = workouts.saveEditedDay(
            WorkoutDraft(dayNumber = free).adding(listOf(bench)).toDay(null, "Chest")
                .described(user.copy(id = userId), catalog),
            plan.id,
            NOW
        )

        val added = reread(id)
        assertThat(added.dayNumber).isEqualTo(free)
        assertThat(added.title).isEqualTo("Chest")
        assertThat(added.exercises.single().sets).hasSize(bench.sets.size)
        assertThat(added.equipment).containsExactly("Barbell")
        assertThat(stored().workoutDays).hasSize(plan.workoutDays.size + 1)
    }

    @Test
    fun deletingAWorkoutTakesItsRowsWithIt() = runTest {
        val plan = seedWeek()
        val day = plan.unstarted()

        workouts.deleteWorkoutDays(listOf(day.id), plan.id, NOW)

        assertThat(workouts.getWorkoutDay(day.id)).isNull()
        assertThat(workouts.getExercisesForWorkoutDay(day.id)).isEmpty()
        assertThat(stored().workoutDays.map { it.id }).doesNotContain(day.id)
        assertThat(stored().origin).isEqualTo(PlanOrigin.CUSTOM)
    }

    // The week after an edited one is built from it as it stands, not from
    // what the app would have written for these answers.
    @Test
    fun theWeekAfterAnEditedOneKeepsItsShapeAndStaysTheClients() = runTest {
        val plan = seedWeek()
        val day = plan.unstarted()
        save(WorkoutDraft.of(day).renamed("Mine"), day, plan.id)
        val edited = stored()

        val result = WeekPlanGenerator(catalog).generate(
            PlanRequest(user.copy(id = userId), 2, checkNotNull(edited.startDateMillis) + WEEK, listOf(edited))
        )
        workouts.saveWeeklyWorkoutPlan((result as PlanGenerationResult.Generated).plan)

        val next = stored(week = 2)
        assertThat(next.origin).isEqualTo(PlanOrigin.CUSTOM)
        assertThat(next.workoutDays.map { it.dayNumber to it.title })
            .isEqualTo(edited.workoutDays.map { it.dayNumber to it.title })
        assertThat(next.workoutDays.map { d -> d.exercises.map { it.exerciseKey to it.sets.size } })
            .isEqualTo(edited.workoutDays.map { d -> d.exercises.map { it.exerciseKey to it.sets.size } })
    }

    @Test
    fun whatWasPerformedIsListedNewestFirstAndNothingElseIs() = runTest {
        val plan = seedWeek()
        val day = plan.unstarted()
        val exercise = day.exercises.first()
        workouts.updateExerciseSet(
            exercise.sets.first().copy(isCompleted = true, actualOrigin = ActualOrigin.CONFIRMED_TARGET),
            exercise.id
        )

        val sessions = workouts.getExerciseSessions(userId, exercise.exerciseKey)

        val newest = sessions.first()
        assertThat(newest.dayId).isEqualTo(day.id)
        assertThat(newest.sets).hasSize(1)
        // Ticked with nothing typed: the prescription is what was logged.
        assertThat(newest.sets.single().reps ?: newest.sets.single().seconds)
            .isEqualTo(exercise.sets.first().targetReps ?: exercise.sets.first().targetSeconds)
        assertThat(workouts.getRecentExerciseKeys(userId, 3).first()).isEqualTo(exercise.exerciseKey)
        assertThat(workouts.getExerciseSessions(userId, "never_trained")).isEmpty()
    }

    // Today's adjustment hides sets. The editor must open on the whole
    // workout, with the adjustment put back, and must actually open.
    @Test
    fun theEditorOpensOnTheWholeWorkoutWhenTodayWasAdjusted() {
        val (day, adjustmentId) = runBlocking {
            val plan = seedWeek()
            val target = plan.unstarted()
            val decision = UnstuckPolicy(catalog).decide(
                AdjustmentSnapshot(target, user.copy(id = userId)),
                AdjustmentConstraint.LessTime(15, TimeScope.WHOLE_SESSION),
                "request-time"
            )
            val applied = adjustments.apply(
                (decision as PolicyDecision.Proposed).proposal,
                target.id,
                AdjustmentReason.LESS_TIME,
                NOW
            ) as ApplyResult.Applied
            reread(target.id) to applied.adjustment.id
        }
        assertThat(day.exercises.flatMap { it.sets }.any { it.omittedBy != null }).isTrue()

        val editor = WorkoutEditorViewModel(
            SavedStateHandle(
                mapOf(
                    Screen.EditWorkout.ARG_DAY_ID to day.id,
                    Screen.EditWorkout.ARG_DAY_NUMBER to day.dayNumber
                )
            ),
            workouts,
            adjustments,
            catalog,
            WallClock { SampleWorkoutData.weekStartMillis }
        )
        val state = runBlocking { withTimeout(10_000) { editor.uiState.first { it.hasLoaded } } }

        assertThat(state.isUnavailable).isFalse()
        assertThat(state.draft.exercises.map { it.exercise.exerciseKey })
            .isEqualTo(day.exercises.filter { it.addedBy == null }.map { it.exerciseKey })
        assertThat(state.draft.exercises.flatMap { it.exercise.sets }.map { it.omittedBy }.distinct())
            .containsExactly(null)
        runBlocking {
            assertThat(adjustments.getActiveAdjustment(day.id)).isNull()
            assertThat(adjustments.getAdjustmentById(adjustmentId)?.undoneAt).isNotNull()
        }
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val WEEK = 7 * 86_400_000L
    }

    // Both are choices about the plan, so both have to still be there when the
    // workout is read back, and again in the week that follows it.
    @Test
    fun aSupersetAndAChosenRestAreStoredAndCarriedIntoNextWeek() = runTest {
        val week = seedWeek()
        val day = week.unstarted()
        val draft = WorkoutDraft.of(day)
        val first = draft.exercises[0]
        val second = draft.exercises[1]

        save(draft.pairing(first.key, second.key).resting(first.key, 75), day, week.id)

        val stored = reread(day.id)
        assertThat(stored.exercises[0].supersetGroup).isNotNull()
        assertThat(stored.exercises[1].supersetGroup).isEqualTo(stored.exercises[0].supersetGroup)
        assertThat(stored.exercises.drop(2).map { it.supersetGroup }.distinct()).containsExactly(null)
        assertThat(stored.exercises[0].restTime).isEqualTo(75)

        val next = (
            WeekPlanGenerator(catalog).generate(
                PlanRequest(user.copy(id = userId), 2, checkNotNull(stored().startDateMillis) + WEEK, listOf(stored()))
            ) as PlanGenerationResult.Generated
            ).plan
        val carried = next.workoutDays.first { it.dayNumber == day.dayNumber }
        assertThat(carried.exercises[0].supersetGroup).isNotNull()
        assertThat(carried.exercises[1].supersetGroup).isEqualTo(carried.exercises[0].supersetGroup)
        assertThat(carried.exercises[0].restTime).isEqualTo(75)
    }

    // A movement of the client's own goes through the same editor and the same
    // rows as any other, and deleting it from their list takes nothing out of
    // the workout that already holds it.
    @Test
    fun aMovementOfTheirOwnIsStoredInAWorkoutAndOutlivesBeingDeleted() = runTest {
        val week = seedWeek()
        val day = week.unstarted()
        val shelf = OwnExerciseShelf(catalog, db.userDao, WallClock { NOW })
        val made = checkNotNull(
            shelf.create(
                OwnExerciseForm(
                    name = "Landmine twist",
                    equipment = Equipment.BARBELL,
                    primary = MuscleGroup.ABDOMINALS,
                    measure = ExerciseMeasure.WEIGHT_AND_REPS
                )
            )
        )
        val added = checkNotNull(
            ExercisePrefill(shelf).exerciseFor(made.key, user.copy(id = userId), emptyList(), NOW)
        )

        workouts.saveEditedDay(
            WorkoutDraft.of(day).adding(listOf(added)).toDay(day, "Workout")
                .described(user.copy(id = userId), shelf),
            week.id,
            NOW
        )
        shelf.delete(made.key)

        val stored = reread(day.id).exercises.last()
        assertThat(stored.exerciseKey).isEqualTo(made.key)
        assertThat(stored.name).isEqualTo("Landmine twist")
        assertThat(stored.sets).hasSize(3)
        assertThat(OwnExerciseShelf(catalog, db.userDao, WallClock { NOW }).own).isEmpty()
        assertThat(OwnExerciseShelf(catalog, db.userDao, WallClock { NOW })[made.key]?.name)
            .isEqualTo("Landmine twist")
    }

    // A new name for one of their own reaches every workout that has it, in
    // the same write as the movement itself; and once a workout has it, how a
    // set of it is counted stays.
    @Test
    fun changingOneOfTheirOwnRenamesItInEveryWorkoutAndKeepsHowItIsCounted() = runTest {
        val week = seedWeek()
        val day = week.unstarted()
        val shelf = OwnExerciseShelf(
            catalog, db.userDao, WallClock { NOW }, inTransaction = { block -> db.withTransaction { block() } }
        )
        val form = OwnExerciseForm(
            name = "Landmine twist",
            equipment = Equipment.BARBELL,
            primary = MuscleGroup.ABDOMINALS,
            measure = ExerciseMeasure.WEIGHT_AND_REPS
        )
        val made = checkNotNull(shelf.create(form))
        assertThat(shelf.isInWorkouts(made.key)).isFalse()
        val added = checkNotNull(
            ExercisePrefill(shelf).exerciseFor(made.key, user.copy(id = userId), emptyList(), NOW)
        )
        workouts.saveEditedDay(
            WorkoutDraft.of(day).adding(listOf(added)).toDay(day, "Workout")
                .described(user.copy(id = userId), shelf),
            week.id,
            NOW
        )
        assertThat(shelf.isInWorkouts(made.key)).isTrue()

        val renamed = shelf.update(made.key, form.copy(name = "Sandbag rotation", primary = MuscleGroup.LOWER_BACK))

        assertThat(renamed?.name).isEqualTo("Sandbag rotation")
        assertThat(reread(day.id).exercises.last().name).isEqualTo("Sandbag rotation")
        assertThat(shelf.update(made.key, form.copy(name = "Sandbag rotation", measure = ExerciseMeasure.REPS)))
            .isNull()
        val fresh = OwnExerciseShelf(catalog, db.userDao, WallClock { NOW })[made.key]
        assertThat(fresh?.name).isEqualTo("Sandbag rotation")
        assertThat(fresh?.primary).isEqualTo(MuscleGroup.LOWER_BACK)
        assertThat(fresh?.measure).isEqualTo(ExerciseMeasure.WEIGHT_AND_REPS)
    }
}
