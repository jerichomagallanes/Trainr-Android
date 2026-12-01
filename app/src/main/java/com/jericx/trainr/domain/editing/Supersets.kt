package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.model.WorkoutExercise

// Which movements are done back to back, as a screen shows it: lettered in the
// order the supersets come in the workout, A first. A movement whose partners
// are all gone, cut from today or removed, is on its own again and gets no
// letter, so a label never points at something that is not there.
object Supersets {

    // One entry per exercise, in the same order: the index of its superset's
    // letter, or null when it is not in one.
    fun letters(groups: List<Int?>): List<Int?> {
        val sizes = groups.filterNotNull().groupingBy { it }.eachCount()
        val order = groups.filterNotNull().filter { (sizes[it] ?: 0) > 1 }.distinct()
        return groups.map { group -> group?.let(order::indexOf)?.takeIf { it >= 0 } }
    }

    fun lettersOf(exercises: List<WorkoutExercise>): List<Int?> =
        letters(exercises.map { it.supersetGroup })

    fun letter(index: Int): String = ('A' + index % ALPHABET).toString()

    private const val ALPHABET = 26
}
