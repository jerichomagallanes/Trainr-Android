package com.jericx.trainr.presentation.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.editing.ownWeek
import com.jericx.trainr.presentation.workout.NextWeekViewModel
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExperienceLevel
import com.jericx.trainr.domain.model.FitnessGoal
import com.jericx.trainr.domain.model.Injury
import com.jericx.trainr.domain.model.Gender
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.model.UserProfile
import com.jericx.trainr.domain.generation.PlanGenerationResult
import com.jericx.trainr.domain.generation.PlanGenerator
import com.jericx.trainr.domain.generation.PlanRequest
import com.jericx.trainr.domain.generation.PlanSkeletonBuilder
import com.jericx.trainr.domain.purchases.ProGate
import com.jericx.trainr.domain.repository.UserRepository
import com.jericx.trainr.presentation.onboarding.util.BodyMetricsConverter
import com.jericx.trainr.presentation.workout.util.WorkoutWeek
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val planGenerator: PlanGenerator,
    private val proGate: ProGate,
    catalog: ExerciseCatalog
) : ViewModel() {

    // Only the kit the catalog actually has movements for reaches the setup
    // screen, so a chip can never lead to an empty week.
    val stockedEquipment: Set<Equipment> = catalog.all.map { it.equipment }.toSet()

    private val skeletons = PlanSkeletonBuilder(catalog)

    // The longest session these answers can actually build, so a length no day
    // of the split can fill is said on the screen that asks for it rather than
    // quietly delivered two thirds of. The longest, because a recovery day is
    // meant to be short and is no sign the answer cannot be met.
    suspend fun longestSessionMinutes(
        equipment: List<Equipment>,
        daysPerWeek: Int,
        duration: Int
    ): Int = withContext(Dispatchers.Default) {
        val profile = _onboardingState.value.userProfile.copy(
            availableEquipment = equipment,
            workoutDaysPerWeek = daysPerWeek,
            workoutDuration = duration
        )
        val week = skeletons.build(PlanRequest(user = profile, weekNumber = 1, startDateMillis = 0L))
        week.days.maxOfOrNull { it.minutes } ?: duration
    }

    private val _onboardingState = MutableStateFlow(OnboardingState())
    val onboardingState: StateFlow<OnboardingState> = _onboardingState.asStateFlow()

    init {
        viewModelScope.launch {
            userRepository.getCurrentUser()?.let { stored ->
                _onboardingState.value = _onboardingState.value.copy(userProfile = stored)
            }
        }
    }

    // What each step has in it before NEXT turns it into an answer. Held
    // outside the state flow so a keystroke does not recompose the graph, and
    // here rather than in saved state: a configuration change or a step popped
    // off the back stack must not lose it, but a process kill must. Saved state
    // would restore a half-filled form onto a profile nobody ever saved.
    var basicInfoEntry: BasicInfoEntry? = null
    var bodyMetricsEntry: BodyMetricsEntry? = null
    var fitnessGoalEntry: FitnessGoalEntry? = null
    var workoutSetupEntry: WorkoutSetupEntry? = null
    var limitationsEntry: LimitationsEntry? = null

    fun updateBasicInfo(firstName: String, age: Int, gender: Gender, experience: ExperienceLevel) {
        basicInfoEntry = null
        _onboardingState.value = _onboardingState.value.copy(
            answeredSteps = answeredWith(OnboardingStep.BASIC_INFO),
            userProfile = _onboardingState.value.userProfile.copy(
                // Stored trimmed, because every greeting in the app reads it back.
                firstName = firstName.trim(),
                age = age,
                gender = gender,
                experienceLevel = experience
            )
        )
    }

    fun updateBodyMetrics(height: Float, weight: Float, units: UnitSystem) {
        bodyMetricsEntry = null
        _onboardingState.value = _onboardingState.value.copy(
            answeredSteps = answeredWith(OnboardingStep.BODY_METRICS),
            userProfile = _onboardingState.value.userProfile.copy(
                height = height,
                weight = weight,
                bodyUnitSystem = units
            )
        )
    }

    fun updateFitnessGoal(goal: FitnessGoal) {
        fitnessGoalEntry = null
        _onboardingState.value = _onboardingState.value.copy(
            answeredSteps = answeredWith(OnboardingStep.GOALS),
            userProfile = _onboardingState.value.userProfile.copy(
                fitnessGoal = goal
            )
        )
    }

    fun updateWorkoutSetup(
        equipment: List<Equipment>,
        liftingUnits: UnitSystem?,
        daysPerWeek: Int,
        duration: Int
    ) {
        workoutSetupEntry = null
        _onboardingState.value = _onboardingState.value.copy(
            answeredSteps = answeredWith(OnboardingStep.SETUP),
            userProfile = _onboardingState.value.userProfile.copy(
                liftingUnitSystem = liftingUnits,
                availableEquipment = equipment,
                workoutDaysPerWeek = daysPerWeek,
                workoutDuration = duration
            )
        )
    }

    fun updateLimitations(injuries: List<Injury>) {
        limitationsEntry = null
        _onboardingState.value = _onboardingState.value.copy(
            answeredSteps = answeredWith(OnboardingStep.LIMITATIONS),
            userProfile = _onboardingState.value.userProfile.copy(injuries = injuries)
        )
    }

    private fun answeredWith(step: OnboardingStep): Set<OnboardingStep> =
        _onboardingState.value.answeredSteps + step

    // Whether the splash has already chosen where this launch opens. It
    // belongs beside the answers rather than in saved state: both are gone
    // once the process is, and a decision that outlived them would restore a
    // half-answered flow onto a profile nobody filled in.
    var startupDecided: Boolean = false

    suspend fun hasCompletedOnboarding(): Boolean = userRepository.hasUsers()

    // Updated in place to leave training history alone: saveUserProfile's
    // REPLACE would cascade every stored week away.
    fun updateProfileOnly(onSuccess: () -> Unit) {
        viewModelScope.launch {
            try {
                userRepository.getCurrentUser()?.let { existing ->
                    userRepository.updateUser(
                        _onboardingState.value.userProfile.copy(id = existing.id)
                    )
                }
                onSuccess()
            } catch (e: Exception) {
            }
        }
    }

    // This view model outlives the screen, so completion has to be reset or a
    // regeneration begins already "complete" and walks past the wait. It is also
    // the single-flight guard: a second tap must not write a second plan.
    private var isWorking = false

    fun saveUserProfile(onSuccess: () -> Unit = {}) {
        if (isWorking) return
        isWorking = true
        viewModelScope.launch {
            try {
                _onboardingState.value = _onboardingState.value.copy(
                    isCompleted = false,
                    generationFailure = null
                )
                val existing = userRepository.getCurrentUser()
                val profile = _onboardingState.value.userProfile
                    .let { if (existing == null) it else it.copy(id = existing.id) }
                // The plan starts today. Anchoring it to the Monday just gone
                // would hand a new user a week of sessions already missed.
                val start = WorkoutWeek.startOfDay()

                // Nothing is written until there is a plan: saving the user
                // first REPLACEs it, cascading every existing week away.
                val result = planGenerator.generate(
                    PlanRequest(
                        user = profile,
                        weekNumber = FIRST_WEEK,
                        startDateMillis = start
                    )
                )

                if (result !is PlanGenerationResult.Generated) {
                    // Keep what they typed, but only for a first profile: an
                    // existing one is already stored and saveUser REPLACEs,
                    // which would cascade a training client's weeks away.
                    if (existing == null) {
                        runCatching { userRepository.saveUser(profile) }
                    }

                    _onboardingState.value = _onboardingState.value.copy(
                        generationFailure = PlanGenerationResult.Failed
                    )
                    return@launch
                }

                userRepository.saveUserWithFirstWeek(profile, result.plan)
                // Charged where the week lands, not on the screen that asked
                // for it: this view model outlives that screen, and backing out
                // of it leaves a week of training behind either way.
                proGate.spend()
                _onboardingState.value = _onboardingState.value.copy(isCompleted = true)
                onSuccess()
            } catch (e: Exception) {
                _onboardingState.value = _onboardingState.value.copy(
                    generationFailure = PlanGenerationResult.Failed
                )
            } finally {
                isWorking = false
            }
        }
    }

    // The profile, and a first week with nothing in it for the client to fill.
    // No week is written for them, so the one the app owes them is not spent:
    // it is still there the day they ask for it.
    fun startWithOwnWeek(onSuccess: () -> Unit) {
        if (isWorking) return
        isWorking = true
        viewModelScope.launch {
            try {
                val existing = userRepository.getCurrentUser()
                val profile = _onboardingState.value.userProfile
                    .let { if (existing == null) it else it.copy(id = existing.id) }
                userRepository.saveUserWithFirstWeek(
                    profile,
                    ownWeek(
                        userId = profile.id,
                        weekNumber = FIRST_WEEK,
                        startDateMillis = WorkoutWeek.startOfDay(),
                        title = NextWeekViewModel.OWN_WEEK_TITLE,
                        nowMillis = System.currentTimeMillis()
                    )
                )
                onSuccess()
            } catch (e: Exception) {
            } finally {
                isWorking = false
            }
        }
    }

    companion object {
        private const val FIRST_WEEK = 1
    }
}

// Cannot be read off the profile: every enum field starts on a real value, so
// an untouched profile looks exactly like an answered one.
enum class OnboardingStep {
    BASIC_INFO,
    BODY_METRICS,
    GOALS,
    SETUP,
    LIMITATIONS
}

// What each step currently has typed or chosen in it. Text rather than numbers
// where a field is typed: a part-typed "5" is not an age or a height yet, and
// "touched" is what decides whether a blank one is already an error.
data class BasicInfoEntry(
    val firstName: String,
    val age: String,
    val gender: Gender?,
    val experience: ExperienceLevel?,
    val nameTouched: Boolean = false,
    val ageTouched: Boolean = false
)

// The swaps carry the measurements behind the shown text, which the index is
// read from.
data class BodyMetricsEntry(
    val height: String,
    val weight: String,
    val useMetric: Boolean,
    val heightSwap: BodyMetricsConverter.UnitSwap = BodyMetricsConverter.UnitSwap(),
    val weightSwap: BodyMetricsConverter.UnitSwap = BodyMetricsConverter.UnitSwap()
)

data class FitnessGoalEntry(val goal: FitnessGoal?)

data class WorkoutSetupEntry(
    val equipment: Set<Equipment>,
    val liftingUnits: UnitSystem?,
    val daysPerWeek: Int?,
    val duration: Int?
)

data class LimitationsEntry(
    val injuries: Set<Injury>,
    val noneSelected: Boolean
)

data class OnboardingState(
    val userProfile: UserProfile = UserProfile(),
    val answeredSteps: Set<OnboardingStep> = emptySet(),
    val isCompleted: Boolean = false,
    val generationFailure: PlanGenerationResult? = null
)