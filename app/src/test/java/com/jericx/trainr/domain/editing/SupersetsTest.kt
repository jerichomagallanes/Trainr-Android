package com.jericx.trainr.domain.editing

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SupersetsTest {

    @Test
    fun supersetsAreLetteredInTheOrderTheyComeInTheWorkout() {
        assertThat(Supersets.letters(listOf(7, null, 3, 7, 3)))
            .containsExactly(0, null, 1, 0, 1).inOrder()
        assertThat(Supersets.letter(0)).isEqualTo("A")
        assertThat(Supersets.letter(1)).isEqualTo("B")
    }

    // The rest of it was removed, or cut from today: one movement is not a pair.
    @Test
    fun aMovementWhosePartnersAreGoneGetsNoLetter() {
        assertThat(Supersets.letters(listOf(1, null, 2, 2))).containsExactly(null, null, 0, 0).inOrder()
        assertThat(Supersets.letters(emptyList())).isEmpty()
    }
}
