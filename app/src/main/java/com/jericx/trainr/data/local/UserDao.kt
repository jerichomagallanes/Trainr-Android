package com.jericx.trainr.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity): Long

    @Query("SELECT * FROM users LIMIT 1")
    suspend fun getCurrentUser(): UserEntity?

    @Update
    suspend fun updateUser(user: UserEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM users LIMIT 1)")
    suspend fun hasUsers(): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeeklyWorkoutPlan(plan: WeeklyWorkoutPlanEntity): Long

    @Query("SELECT * FROM weekly_workout_plans WHERE userId = :userId ORDER BY weekNumber DESC")
    fun getWeeklyWorkoutPlans(userId: Long): Flow<List<WeeklyWorkoutPlanEntity>>

    @Query("SELECT * FROM weekly_workout_plans WHERE userId = :userId AND weekNumber = :weekNumber")
    suspend fun getWeeklyWorkoutPlan(userId: Long, weekNumber: Int): WeeklyWorkoutPlanEntity?

    @Query("SELECT * FROM weekly_workout_plans WHERE userId = :userId ORDER BY weekNumber DESC LIMIT 1")
    suspend fun getLatestWeeklyWorkoutPlan(userId: Long): WeeklyWorkoutPlanEntity?

    @Query(
        """
        SELECT p.* FROM weekly_workout_plans p
        JOIN workout_days wd ON wd.weeklyPlanId = p.id
        WHERE wd.id = :dayId
        """
    )
    suspend fun getWeeklyWorkoutPlanOf(dayId: Long): WeeklyWorkoutPlanEntity?

    @Update
    suspend fun updateWeeklyWorkoutPlan(plan: WeeklyWorkoutPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkoutDay(day: WorkoutDayEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkoutDays(days: List<WorkoutDayEntity>): List<Long>

    @Query("DELETE FROM weekly_workout_plans WHERE id = :planId")
    suspend fun deleteWeeklyWorkoutPlan(planId: Long)

    @Query("SELECT * FROM workout_days WHERE weeklyPlanId = :weeklyPlanId ORDER BY dayNumber")
    suspend fun getWorkoutDaysForPlan(weeklyPlanId: Long): List<WorkoutDayEntity>

    @Query("SELECT * FROM workout_days WHERE id = :dayId")
    suspend fun getWorkoutDayById(dayId: Long): WorkoutDayEntity?

    @Update
    suspend fun updateWorkoutDay(day: WorkoutDayEntity)

    @Query("UPDATE workout_days SET startedAt = :startedAt WHERE id = :dayId")
    suspend fun setWorkoutDayStartedAt(dayId: Long, startedAt: Long?)

    @Query("DELETE FROM workout_days WHERE id IN (:dayIds)")
    suspend fun deleteWorkoutDays(dayIds: List<Long>)

    @Query("UPDATE weekly_workout_plans SET origin = 'CUSTOM', updatedAt = :editedAt WHERE id = :planId")
    suspend fun markPlanCustom(planId: Long, editedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkoutExercise(exercise: WorkoutExerciseEntity): Long

    @Query("SELECT * FROM workout_exercises WHERE workoutDayId = :workoutDayId ORDER BY sortOrder, id")
    suspend fun getExercisesForWorkoutDay(workoutDayId: Long): List<WorkoutExerciseEntity>

    @Query("SELECT * FROM workout_exercises WHERE id = :exerciseId")
    suspend fun getWorkoutExerciseById(exerciseId: Long): WorkoutExerciseEntity?

    @Query("SELECT * FROM workout_exercises WHERE addedBy = :adjustmentId ORDER BY sortOrder, id")
    suspend fun getExercisesAddedBy(adjustmentId: Long): List<WorkoutExerciseEntity>

    @Query("DELETE FROM workout_exercises WHERE id = :id AND addedBy IS NOT NULL")
    suspend fun deleteAddedExercise(id: Long)

    @Update
    suspend fun updateWorkoutExercise(exercise: WorkoutExerciseEntity)

    @Query("DELETE FROM workout_exercises WHERE id = :exerciseId")
    suspend fun deleteWorkoutExercise(exerciseId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExerciseSets(sets: List<ExerciseSetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExerciseSet(set: ExerciseSetEntity): Long

    @Query("SELECT * FROM exercise_sets WHERE workoutExerciseId = :exerciseId ORDER BY setNumber")
    suspend fun getSetsForExercise(exerciseId: Long): List<ExerciseSetEntity>

    @Update
    suspend fun updateExerciseSet(set: ExerciseSetEntity)

    @Query("DELETE FROM exercise_sets WHERE id = :setId")
    suspend fun deleteExerciseSet(setId: Long)

    @Query("DELETE FROM exercise_sets WHERE workoutExerciseId = :exerciseId AND isCompleted = 0")
    suspend fun deleteUnperformedSets(exerciseId: Long)

    @Query("SELECT * FROM exercise_sets WHERE id IN (:setIds)")
    suspend fun getSetsByIds(setIds: List<Long>): List<ExerciseSetEntity>

    @Query("UPDATE exercise_sets SET omittedBy = :adjustmentId WHERE id IN (:setIds) AND isCompleted = 0")
    suspend fun omitSets(setIds: List<Long>, adjustmentId: Long): Int

    @Query("UPDATE exercise_sets SET omittedBy = NULL WHERE omittedBy = :adjustmentId")
    suspend fun restoreOmittedSets(adjustmentId: Long): Int

    // The most recent completed performance of the same movement, matched on
    // exerciseKey because display names drift. The EXISTS guard stops a day
    // finished without logging from shadowing an older day with real numbers.
    @Query(
        """
        SELECT es.* FROM exercise_sets es
        WHERE es.workoutExerciseId = (
            SELECT we.id FROM workout_exercises we
            JOIN workout_days wd ON we.workoutDayId = wd.id
            JOIN weekly_workout_plans p ON wd.weeklyPlanId = p.id
            WHERE p.userId = :userId
              AND we.exerciseKey = :exerciseKey
              AND wd.id != :excludeDayId
              AND wd.status = 'COMPLETED'
              AND wd.completedAt IS NOT NULL
              AND wd.completedAt < :beforeMillis
              AND EXISTS (
                  SELECT 1 FROM exercise_sets logged
                  WHERE logged.workoutExerciseId = we.id
                    AND (logged.actualReps IS NOT NULL OR logged.actualSeconds IS NOT NULL)
              )
            ORDER BY wd.completedAt DESC, wd.id DESC
            LIMIT 1
        )
        ORDER BY es.setNumber
        """
    )
    suspend fun getPreviousExerciseSets(
        userId: Long,
        exerciseKey: String,
        excludeDayId: Long,
        beforeMillis: Long
    ): List<ExerciseSetEntity>

    // Every set of one movement that was actually performed, newest session
    // first. A ticked set with nothing typed logged its prescription, which is
    // the rule progression reads it by, so the target stands in for the number.
    // Omitted sets were never part of the session they were cut from.
    @Query(
        """
        SELECT wd.id AS dayId, wd.title AS dayTitle, wd.dayNumber AS dayNumber,
            p.weekNumber AS weekNumber, p.startDateMillis AS weekStartMillis,
            p.createdAt AS weekCreatedAt, we.measure AS measure, es.setNumber AS setNumber,
            COALESCE(es.actualReps, es.targetReps) AS reps,
            COALESCE(es.actualWeightKg, es.targetWeightKg) AS weightKg,
            COALESCE(es.actualSeconds, es.targetSeconds) AS seconds
        FROM exercise_sets es
        JOIN workout_exercises we ON es.workoutExerciseId = we.id
        JOIN workout_days wd ON we.workoutDayId = wd.id
        JOIN weekly_workout_plans p ON wd.weeklyPlanId = p.id
        WHERE p.userId = :userId
          AND we.exerciseKey = :exerciseKey
          AND es.isCompleted = 1
          AND es.omittedBy IS NULL
        ORDER BY p.weekNumber DESC, wd.dayNumber DESC, we.id, es.setNumber
        """
    )
    suspend fun getPerformedSets(userId: Long, exerciseKey: String): List<PerformedSetRow>

    // The movements trained most recently, each once. Ordered by the week and
    // day they sit in rather than by a clock: a day's date is the plan's.
    @Query(
        """
        SELECT we.exerciseKey FROM workout_exercises we
        JOIN workout_days wd ON we.workoutDayId = wd.id
        JOIN weekly_workout_plans p ON wd.weeklyPlanId = p.id
        WHERE p.userId = :userId
          AND EXISTS (
              SELECT 1 FROM exercise_sets es
              WHERE es.workoutExerciseId = we.id AND es.isCompleted = 1
          )
        GROUP BY we.exerciseKey
        ORDER BY MAX(p.weekNumber * 10 + wd.dayNumber) DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentExerciseKeys(userId: Long, limit: Int): List<String>

    @Insert
    suspend fun insertCustomExercise(exercise: CustomExerciseEntity): Long

    @Query("SELECT * FROM custom_exercises ORDER BY name COLLATE NOCASE, id")
    suspend fun getCustomExercises(): List<CustomExerciseEntity>

    @Query("UPDATE custom_exercises SET retiredAt = :retiredAt WHERE exerciseKey = :key")
    suspend fun retireCustomExercise(key: String, retiredAt: Long)

    // Only one still on the list: a deleted movement is not changed.
    @Query(
        "UPDATE custom_exercises SET name = :name, equipment = :equipment, " +
            "primaryMuscle = :primaryMuscle, measure = :measure " +
            "WHERE exerciseKey = :key AND retiredAt IS NULL"
    )
    suspend fun updateCustomExercise(
        key: String,
        name: String,
        equipment: String,
        primaryMuscle: String,
        measure: String
    ): Int

    @Query("UPDATE workout_exercises SET name = :name WHERE exerciseKey = :key")
    suspend fun renameWorkoutExercises(key: String, name: String)

    @Query("SELECT COUNT(*) FROM workout_exercises WHERE exerciseKey = :key")
    suspend fun countWorkoutExercisesWith(key: String): Int
}

data class PerformedSetRow(
    val dayId: Long,
    val dayTitle: String,
    val dayNumber: Int,
    val weekNumber: Int,
    val weekStartMillis: Long?,
    val weekCreatedAt: Long,
    val measure: String,
    val setNumber: Int,
    val reps: Int?,
    val weightKg: Float?,
    val seconds: Int?
)
