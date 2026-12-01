package com.jericx.trainr.domain.repository

import com.jericx.trainr.domain.model.ExerciseSession
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeekOutline
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    suspend fun saveUser(user: UserProfile): Long
    suspend fun getCurrentUser(): UserProfile?
    suspend fun updateUser(user: UserProfile)
    suspend fun hasUsers(): Boolean

    suspend fun saveWeeklyWorkoutPlan(plan: WeeklyWorkoutPlan): Long

    // One operation, because saving the user cascades away every week they
    // have trained: written apart, a failure between the two leaves no plan.
    suspend fun saveUserWithFirstWeek(user: UserProfile, firstWeek: WeeklyWorkoutPlan): Long

    // One operation, because a week half replaced is worse than either week:
    // the old one is gone and the new one has days without sets.
    suspend fun replaceWeeklyWorkoutPlan(planId: Long, replacement: WeeklyWorkoutPlan): Long
    fun getWeeklyWorkoutPlans(userId: Long): Flow<List<WeeklyWorkoutPlan>>
    suspend fun getWeeklyWorkoutPlan(userId: Long, weekNumber: Int): WeeklyWorkoutPlan?
    suspend fun getLatestWeeklyWorkoutPlan(userId: Long): WeeklyWorkoutPlan?
    suspend fun updateWeeklyWorkoutPlan(plan: WeeklyWorkoutPlan)
    suspend fun deleteWeeklyWorkoutPlan(planId: Long)
    suspend fun getWeekOutline(userId: Long, weekNumber: Int?): WeekOutline?
    suspend fun getWeekOutlineOf(dayId: Long): WeekOutline?

    suspend fun saveWorkoutDay(day: WorkoutDay, weeklyPlanId: Long): Long
    suspend fun saveWorkoutDays(days: List<WorkoutDay>, weeklyPlanId: Long)
    suspend fun getWorkoutDaysForPlan(weeklyPlanId: Long): List<WorkoutDay>
    suspend fun getWorkoutDay(dayId: Long): WorkoutDay?
    suspend fun updateWorkoutDay(day: WorkoutDay, weeklyPlanId: Long)

    // Only the moment the session began, so a write of the whole day made a
    // moment earlier or later cannot be undone by this one.
    suspend fun setSessionStart(dayId: Long, startedAtMillis: Long?)

    // The day as the client left the editor, written over the day as stored.
    // One operation, because an edit half written is a workout whose movements
    // have lost their sets. Rows the edit kept are updated in place, so a set
    // already logged keeps its numbers and whatever points at it still does;
    // only what the client removed is deleted. The week becomes theirs with it.
    suspend fun saveEditedDay(day: WorkoutDay, weeklyPlanId: Long, editedAtMillis: Long): Long

    // Removing a workout is an edit to the week like any other, so the week
    // becomes the client's in the same write.
    suspend fun deleteWorkoutDays(dayIds: List<Long>, weeklyPlanId: Long, editedAtMillis: Long)

    suspend fun saveWorkoutExercise(exercise: WorkoutExercise, workoutDayId: Long): Long
    suspend fun saveWorkoutExercises(exercises: List<WorkoutExercise>, workoutDayId: Long)
    suspend fun getExercisesForWorkoutDay(workoutDayId: Long): List<WorkoutExercise>
    suspend fun getWorkoutExercise(exerciseId: Long): WorkoutExercise?
    suspend fun updateWorkoutExercise(exercise: WorkoutExercise, workoutDayId: Long)
    suspend fun updateExerciseSet(set: ExerciseSet, workoutExerciseId: Long)
    suspend fun addExerciseSet(set: ExerciseSet, workoutExerciseId: Long): Long
    suspend fun deleteExerciseSet(setId: Long)
    suspend fun getPreviousSets(
        userId: Long,
        exerciseKey: String,
        excludeDayId: Long,
        beforeMillis: Long
    ): List<ExerciseSet>

    // Newest first, and only what was performed.
    suspend fun getExerciseSessions(userId: Long, exerciseKey: String): List<ExerciseSession>
    suspend fun getRecentExerciseKeys(userId: Long, limit: Int): List<String>
}
