package com.jericx.trainr.presentation.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.generation.PlanGenerationResult
import com.jericx.trainr.domain.generation.PlanGenerator
import com.jericx.trainr.domain.generation.PlanRequest
import com.jericx.trainr.domain.editing.ownWeek
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.model.WeeklyWorkoutPlan
import com.jericx.trainr.domain.model.withoutWeekNumber
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.purchases.ProGate
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.domain.unstuck.ActualOrigin
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import com.jericx.trainr.presentation.workout.util.isReadyForTheNextWeek
import com.jericx.trainr.presentation.workout.util.weekStartDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

@HiltViewModel
class NextWeekViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val planGenerator: PlanGenerator,
    private val proGate: ProGate
) : ViewModel() {

    private val _failure = MutableStateFlow<PlanGenerationResult?>(null)
    val failure: StateFlow<PlanGenerationResult?> = _failure.asStateFlow()

    // State rather than a callback: a screen rebuilt mid-generation, and a
    // rotation is enough, would never hear that its week had arrived.
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    // A second tap before the first write lands would write a second week.
    private var isWorking = false

    // The same sessions and loads with every log cleared. The copy joins the
    // plan at the end and takes its dates from there, whatever week it came from.
    fun repeatWeek(sourceWeekNumber: Int? = null) {
        if (isWorking) return
        isWorking = true
        _failure.value = null
        viewModelScope.launch {
            try {
                val user = userRepository.getCurrentUser() ?: return@launch
                val plans = userRepository.getWeeklyWorkoutPlans(user.id).first()
                val latest = plans.maxByOrNull { it.weekNumber } ?: return@launch
                if (!latest.isReadyForTheNextWeek()) return@launch
                if (userRepository.getWeeklyWorkoutPlan(user.id, latest.weekNumber + 1) != null) {
                    return@launch
                }
                val source = sourceWeekNumber
                    ?.let { number -> plans.firstOrNull { it.weekNumber == number } }
                    ?: latest

                userRepository.saveWeeklyWorkoutPlan(
                    repeatedWeek(source, latest.weekNumber + 1, startAfter(latest))
                )
                // Deliberately not spent. A copy carries the same movements and
                // the same targets with nothing progressed, so there is nothing
                // new to charge for; what Pro sells is the week that gets harder.
            } finally {
                isWorking = false
                _isReady.value = true
            }
        }
    }

    // An empty week for the client to fill, after the one that is over or as
    // the first when there is none. Nothing is written for them, so nothing is
    // spent: this is the way on that asks for no allowance at all.
    fun startOwnWeek() {
        if (isWorking) return
        isWorking = true
        _failure.value = null
        viewModelScope.launch {
            try {
                val user = userRepository.getCurrentUser() ?: return@launch
                val latest = userRepository.getWeeklyWorkoutPlans(user.id).first()
                    .maxByOrNull { it.weekNumber }
                if (latest != null && !latest.isReadyForTheNextWeek()) return@launch
                val number = (latest?.weekNumber ?: 0) + 1
                if (userRepository.getWeeklyWorkoutPlan(user.id, number) != null) return@launch

                userRepository.saveWeeklyWorkoutPlan(
                    ownWeek(
                        userId = user.id,
                        weekNumber = number,
                        startDateMillis = latest?.let { startAfter(it) } ?: WorkoutWeek.startOfDay(),
                        title = latest?.title?.withoutWeekNumber() ?: OWN_WEEK_TITLE,
                        nowMillis = System.currentTimeMillis()
                    )
                )
            } finally {
                isWorking = false
                _isReady.value = true
            }
        }
    }

    // Written the safe way round: the replacement is built first and the old
    // week goes only once it exists, so a failed generation loses nothing.
    fun regenerateThisWeek() {
        if (isWorking) return
        isWorking = true
        _failure.value = null
        viewModelScope.launch {
            try {
                val user = userRepository.getCurrentUser()
                val plans = user
                    ?.let { userRepository.getWeeklyWorkoutPlans(it.id).first() }
                    .orEmpty()
                val current = plans.maxByOrNull { it.weekNumber }
                if (user == null || current == null || current.isReadyForTheNextWeek()) {
                    _isReady.value = true
                    return@launch
                }

                val result = planGenerator.generate(
                    PlanRequest(
                        user = user,
                        weekNumber = current.weekNumber,
                        startDateMillis = current.weekStartDate(),
                        // The weeks before this one, so a replacement still
                        // progresses from what was actually lifted.
                        history = plans.filter { it.weekNumber < current.weekNumber }
                            .sortedByDescending { it.weekNumber },
                        // New movements are the point of asking again.
                        freshCast = true
                    )
                )

                if (result !is PlanGenerationResult.Generated) {
                    _failure.value = result
                    return@launch
                }

                // The generator has no cancellation point of its own, so the
                // screen can be long gone by the time it answers. Nothing is
                // taken away on behalf of someone who left.
                coroutineContext.ensureActive()
                userRepository.replaceWeeklyWorkoutPlan(current.id, result.plan)
                proGate.spend()
                _isReady.value = true
            } finally {
                isWorking = false
            }
        }
    }

    fun generateNextWeek() {
        if (isWorking) return
        isWorking = true
        _failure.value = null
        viewModelScope.launch {
            try {
                generate()
            } finally {
                isWorking = false
            }
        }
    }

    private suspend fun generate() {
            // Nothing to build on, or the week already exists: either way the
            // client is where they wanted to be.
            val (user, plans) = nextWeekFrom() ?: run {
                _isReady.value = true
                return
            }
            val latest = plans.first()
            val nextNumber = latest.weekNumber + 1
            val start = startAfter(latest)
            val result = planGenerator.generate(
                PlanRequest(
                    user = user,
                    weekNumber = nextNumber,
                    startDateMillis = start,
                    history = plans
                )
            )

            if (result !is PlanGenerationResult.Generated) {
                _failure.value = result
                return
            }

            // The generator has no cancellation point of its own, so the
            // screen can be long gone by the time it answers, and a week
            // nobody waited for is a week nobody can be charged for.
            coroutineContext.ensureActive()
            userRepository.saveWeeklyWorkoutPlan(result.plan)
            proGate.spend()
            _isReady.value = true
    }

    // Null when the week after this one already exists, so revisiting the
    // completion screen cannot stack duplicates.
    // Every stored week, newest first, so the next one can progress from more
    // than the last.
    private suspend fun nextWeekFrom(): Pair<UserProfile, List<WeeklyWorkoutPlan>>? {
        val user = userRepository.getCurrentUser() ?: return null
        val plans = userRepository.getWeeklyWorkoutPlans(user.id).first()
            .sortedByDescending { it.weekNumber }
        val latest = plans.firstOrNull() ?: return null
        // Enforced at the write as well as shown: a screen may forget to ask.
        if (!latest.isReadyForTheNextWeek()) return null
        if (userRepository.getWeeklyWorkoutPlan(user.id, latest.weekNumber + 1) != null) return null
        return user to plans
    }

    // Never overlaps the week it follows and never starts in the past: someone
    // coming back a fortnight late begins today.
    private fun startAfter(previous: WeeklyWorkoutPlan): Long = maxOf(
        WorkoutWeek.dateOfDay(previous.weekStartDate(), DAYS_PER_WEEK + 1),
        WorkoutWeek.startOfDay()
    )

    companion object {
        private const val DAYS_PER_WEEK = 7

        // Never shown: a week is called by its number on every screen. It only
        // has to be something, because a week is stored with a title.
        const val OWN_WEEK_TITLE = "My week"

        private fun repeatedWeek(
            previous: WeeklyWorkoutPlan,
            weekNumber: Int,
            startDateMillis: Long
        ): WeeklyWorkoutPlan {
            val now = System.currentTimeMillis()
            return previous.copy(
                id = 0,
                weekNumber = weekNumber,
                // Plans stored before titles were cleaned still carry a number.
                title = previous.title.withoutWeekNumber(),
                startDateMillis = startDateMillis,
                createdAt = now,
                updatedAt = now,
                workoutDays = previous.workoutDays.map { day ->
                    day.copy(
                        id = 0,
                        status = WorkoutStatus.NOT_STARTED,
                        completedAt = null,
                        startedAt = null,
                        exercises = day.exercises
                            .filter { it.addedBy == null }
                            .mapIndexed { index, exercise ->
                                exercise.copy(
                                    id = 0,
                                    isCompleted = false,
                                    sortOrder = index,
                                    sets = exercise.sets.map {
                                        it.copy(
                                            id = 0,
                                            actualReps = null,
                                            actualWeightKg = null,
                                            actualSeconds = null,
                                            isCompleted = false,
                                            actualOrigin = ActualOrigin.NONE,
                                            omittedBy = null
                                        )
                                    }
                                )
                            }
                    )
                }
            )
        }
    }
}
