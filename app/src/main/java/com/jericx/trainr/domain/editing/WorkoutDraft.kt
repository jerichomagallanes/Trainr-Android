package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.ExerciseSet
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutExercise

// A workout while it is being edited. Nothing here touches storage: the
// editor works on this copy and the stored day changes once, on save, or not
// at all. Every operation that is not allowed returns the draft unchanged, so
// a screen that forgets to hide a control cannot do through it what the rule
// forbids.
data class WorkoutDraft(
    val dayId: Long = 0,
    val dayNumber: Int,
    val title: String = "",
    val exercises: List<DraftExercise> = emptyList(),
    // The next identity to hand out. A movement added in the editor has no row
    // yet and so no id, and two of those must still be told apart.
    val nextKey: Int = 0
) {
    val isNew: Boolean get() = dayId == 0L

    // A workout with nothing in it is not a shorter workout, and the plan has
    // its own way to take one away. A set with no reps or no time cannot be
    // saved either: ticking it in the session would log nothing at all, and a
    // set like that is one history cannot count. A weight may be left blank,
    // to be chosen at the bar.
    val canBeSaved: Boolean get() = exercises.isNotEmpty() && isMissingAnAmount.not()

    val isMissingAnAmount: Boolean
        get() = exercises.any { draft ->
            draft.exercise.sets.any { set ->
                !set.isCompleted && when (draft.exercise.measure) {
                    ExerciseMeasure.DURATION -> (set.targetSeconds ?: 0) < 1
                    else -> (set.targetReps ?: 0) < 1
                }
            }
        }

    val canTakeAnotherExercise: Boolean get() = exercises.size < MAX_EXERCISES

    val keysInUse: Set<String> get() = exercises.map { it.exercise.exerciseKey }.toSet()

    fun renamed(title: String): WorkoutDraft = copy(title = title.take(MAX_TITLE_CHARS))

    // A movement is in a workout once. History, last week's numbers and
    // today's adjustment all find a movement by its key, and two of the same
    // in one day would leave each of them guessing which was meant.
    fun adding(added: List<WorkoutExercise>): WorkoutDraft {
        val room = MAX_EXERCISES - exercises.size
        val fresh = added
            .distinctBy { it.exerciseKey }
            .filterNot { it.exerciseKey in keysInUse }
            .take(room.coerceAtLeast(0))
        return copy(
            exercises = exercises + fresh.mapIndexed { index, exercise ->
                DraftExercise(key = nextKey + index, exercise = exercise.copy(id = 0))
            },
            nextKey = nextKey + fresh.size
        )
    }

    // The new movement takes the old one's place and its own numbers: the two
    // do not share a load, so nothing of the old one's targets is carried.
    fun replacing(key: Int, with: WorkoutExercise): WorkoutDraft {
        val target = exercises.firstOrNull { it.key == key } ?: return this
        if (target.isLocked) return this
        if (with.exerciseKey != target.exercise.exerciseKey && with.exerciseKey in keysInUse) return this
        // The place it takes includes the superset it stood in.
        val placed = with.copy(id = 0, supersetGroup = target.exercise.supersetGroup)
        return copy(
            exercises = exercises.map {
                if (it.key == key) DraftExercise(key = nextKey, exercise = placed) else it
            },
            nextKey = nextKey + 1
        )
    }

    fun removing(key: Int): WorkoutDraft {
        val target = exercises.firstOrNull { it.key == key } ?: return this
        if (target.isLocked) return this
        return copy(exercises = exercises - target).withoutLoneSupersets()
    }

    // Zero is a choice, not a blank: no countdown between this movement's sets.
    fun resting(key: Int, seconds: Int): WorkoutDraft = changing(key) { draft ->
        draft.copy(exercise = draft.exercise.copy(restTime = seconds.coerceIn(0, MAX_REST_SECONDS)))
    }

    // Done back to back with the movement chosen. Joining one that is already
    // in a superset joins that superset. Whichever of the two is joining moves
    // to sit beside the other, because a superset reads as one block and a
    // pair at opposite ends of the workout would not.
    fun pairing(key: Int, with: Int): WorkoutDraft {
        val joining = exercises.firstOrNull { it.key == key } ?: return this
        val partner = exercises.firstOrNull { it.key == with } ?: return this
        if (key == with) return this
        val existing = partner.exercise.supersetGroup
        if (existing != null && existing == joining.exercise.supersetGroup) return this

        val group = existing ?: ((exercises.mapNotNull { it.exercise.supersetGroup }.maxOrNull() ?: 0) + 1)
        val tagged = { draft: DraftExercise ->
            draft.copy(exercise = draft.exercise.copy(supersetGroup = group))
        }
        // Joining an existing superset, the newcomer goes to its end. Starting
        // one, the movement that was chosen comes to the one it was chosen for.
        val (staying, moving) = if (existing != null) partner to joining else joining to partner
        val rest = exercises.filterNot { it.key == moving.key }
            .map { if (it.key == staying.key) tagged(it) else it }
        val after = rest.indexOfLast {
            it.key == staying.key || (existing != null && it.exercise.supersetGroup == existing)
        }
        return copy(
            exercises = rest.toMutableList().apply { add(after + 1, tagged(moving)) }
        ).withoutLoneSupersets()
    }

    fun unpairing(key: Int): WorkoutDraft = changing(key) { draft ->
        draft.copy(exercise = draft.exercise.copy(supersetGroup = null))
    }.withoutLoneSupersets()

    // A superset of one is not a superset.
    private fun withoutLoneSupersets(): WorkoutDraft {
        val sizes = exercises.mapNotNull { it.exercise.supersetGroup }.groupingBy { it }.eachCount()
        return copy(
            exercises = exercises.map { draft ->
                val group = draft.exercise.supersetGroup
                if (group != null && (sizes[group] ?: 0) < 2) {
                    draft.copy(exercise = draft.exercise.copy(supersetGroup = null))
                } else {
                    draft
                }
            }
        )
    }

    fun moving(from: Int, to: Int): WorkoutDraft {
        if (from == to || from !in exercises.indices || to !in exercises.indices) return this
        return copy(exercises = exercises.toMutableList().apply { add(to, removeAt(from)) })
    }

    // The new set asks what the last one asked, which is what anyone adding a
    // set means by it.
    fun addingSet(key: Int): WorkoutDraft = changing(key) { draft ->
        val sets = draft.exercise.sets
        if (sets.size >= MAX_SETS) return@changing draft
        val last = sets.lastOrNull()
        draft.copy(
            exercise = draft.exercise.copy(
                sets = sets + ExerciseSet(
                    setNumber = (sets.maxOfOrNull { it.setNumber } ?: 0) + 1,
                    targetReps = last?.targetReps,
                    targetWeightKg = last?.targetWeightKg,
                    targetSeconds = last?.targetSeconds
                )
            )
        )
    }

    // A set that was performed is a record and stays; so does the last one,
    // because a movement with no sets is a movement to remove, not to empty.
    fun removingSet(key: Int, setNumber: Int): WorkoutDraft = changing(key) { draft ->
        val sets = draft.exercise.sets
        val target = sets.firstOrNull { it.setNumber == setNumber } ?: return@changing draft
        if (target.isCompleted || sets.size == 1) return@changing draft
        draft.copy(
            exercise = draft.exercise.copy(
                sets = (sets - target).mapIndexed { index, kept -> kept.copy(setNumber = index + 1) }
            )
        )
    }

    // Only what a set asks for is changed here. What was done is the session's
    // to write, and a performed set's targets are what it was judged against.
    fun retargeting(
        key: Int,
        setNumber: Int,
        reps: Int? = null,
        weightKg: Float? = null,
        seconds: Int? = null
    ): WorkoutDraft = changing(key) { draft ->
        val exercise = draft.exercise
        val target = exercise.sets.firstOrNull { it.setNumber == setNumber }
        if (target == null || target.isCompleted) return@changing draft
        val asked = when (exercise.measure) {
            ExerciseMeasure.WEIGHT_AND_REPS -> target.copy(targetReps = reps, targetWeightKg = weightKg)
            ExerciseMeasure.REPS -> target.copy(targetReps = reps)
            ExerciseMeasure.DURATION -> target.copy(targetSeconds = seconds)
        }
        draft.copy(
            exercise = exercise.copy(
                sets = exercise.sets.map { if (it.setNumber == setNumber) asked else it }
            ),
            repsWereTyped = draft.repsWereTyped || asked.targetReps != target.targetReps
        )
    }

    // The day to store. Everything the editor does not own (when it was
    // finished, whether it was started) is the stored day's and is kept.
    fun toDay(stored: WorkoutDay?, fallbackTitle: String): WorkoutDay {
        val named = title.trim().ifBlank { fallbackTitle }
        val edited = exercises.mapIndexed { index, draft -> draft.toExercise(index) }
        return stored?.copy(title = named, exercises = edited)
            ?: WorkoutDay(
                dayNumber = dayNumber,
                title = named,
                duration = 0,
                exerciseCount = edited.size,
                equipment = emptyList(),
                exercises = edited
            )
    }

    // One of the client's own movements, changed from its page, as this draft
    // should now hold it: under its new name wherever it stands and, where how
    // a set of it is counted changed and nothing of it is logged, with sets
    // made again for the new answer. It keeps its place, its superset and its
    // rest. What a set should ask for comes from the client's history, so the
    // new sets are the caller's to make; null keeps the old ones.
    fun refreshedFrom(entry: CatalogExercise, rebuilt: (WorkoutExercise) -> WorkoutExercise?): WorkoutDraft =
        copy(
            exercises = exercises.map { draft ->
                val exercise = draft.exercise
                if (exercise.exerciseKey != entry.key) return@map draft
                val renamed = exercise.copy(name = entry.name)
                if (exercise.measure == entry.measure || draft.isLocked) return@map draft.copy(exercise = renamed)
                val fresh = rebuilt(renamed) ?: return@map draft.copy(exercise = renamed)
                draft.copy(
                    exercise = fresh.copy(
                        id = exercise.id,
                        name = entry.name,
                        sortOrder = exercise.sortOrder,
                        supersetGroup = exercise.supersetGroup,
                        restTime = exercise.restTime,
                        pinnedReps = null
                    ),
                    repsWereTyped = false
                )
            }
        )

    private fun changing(key: Int, change: (DraftExercise) -> DraftExercise): WorkoutDraft =
        copy(exercises = exercises.map { if (it.key == key) change(it) else it })

    companion object {
        // Bounds, not tastes: past these a session is no longer one session.
        const val MAX_EXERCISES = 20
        const val MAX_SETS = 10
        const val MAX_TITLE_CHARS = 40
        const val MAX_REST_SECONDS = 600

        fun of(day: WorkoutDay): WorkoutDraft = WorkoutDraft(
            dayId = day.id,
            dayNumber = day.dayNumber,
            title = day.title,
            exercises = day.exercises.mapIndexed { index, exercise -> DraftExercise(index, exercise) },
            nextKey = day.exercises.size
        )
    }
}

data class DraftExercise(
    // Identity inside the editor only; never stored.
    val key: Int,
    val exercise: WorkoutExercise,
    val repsWereTyped: Boolean = false
) {
    // A set already logged is a record of something that happened. The
    // movement it belongs to can gain sets but cannot be swapped or removed
    // from under it.
    val isLocked: Boolean get() = exercise.sets.any { it.isCompleted }

    fun toExercise(position: Int): WorkoutExercise = exercise.copy(
        sortOrder = position,
        setCount = exercise.sets.size,
        // An exercise is done when its sets are, so one that has just gained a
        // set is not.
        isCompleted = exercise.isCompleted && exercise.sets.all { it.isCompleted },
        pinnedReps = pinnedReps()
    )

    // Reps the client typed are theirs to keep, but only when they asked the
    // same of every set: a pyramid has no one number to come back to.
    private fun pinnedReps(): Int? {
        if (!repsWereTyped) return exercise.pinnedReps
        if (exercise.measure == ExerciseMeasure.DURATION) return null
        return exercise.sets.map { it.targetReps }.distinct().singleOrNull()
    }
}
