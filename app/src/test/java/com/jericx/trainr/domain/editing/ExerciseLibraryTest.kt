package com.jericx.trainr.domain.editing

import com.jericx.trainr.domain.catalog.OwnExercises
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.domain.catalog.InjuryGuard
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.Injury
import com.jericx.trainr.domain.unstuck.testCatalog
import org.junit.Test

class ExerciseLibraryTest {

    private val library = ExerciseLibrary(testCatalog)

    @Test
    fun nothingTypedAndNothingChosenIsTheWholeCatalogInAlphabeticalOrder() {
        val all = library.matching()

        assertThat(all).hasSize(testCatalog.all.size)
        assertThat(all.map { it.name.lowercase() }).isInOrder()
    }

    @Test
    fun everyWordTypedHasToBeInTheNameInAnyOrder() {
        val found = library.matching("press incline")

        assertThat(found).isNotEmpty()
        found.forEach {
            assertThat(it.name.lowercase()).contains("press")
            assertThat(it.name.lowercase()).contains("incline")
        }
        assertThat(library.matching("  SQUAT  ").map { it.key }).contains("barbell_squat")
        assertThat(library.matching("zzzz")).isEmpty()
    }

    @Test
    fun aNameThatStartsWithWhatWasTypedComesFirst() {
        val found = library.matching("plank")

        assertThat(found.first().key).isEqualTo("plank")
        assertThat(found.map { it.key }).contains("side_plank")
    }

    @Test
    fun theFiltersNarrowByKitAndByThePrimeMover() {
        val found = library.matching(
            equipment = setOf(Equipment.DUMBBELL, Equipment.BARBELL),
            muscles = setOf(MuscleGroup.CHEST)
        )

        assertThat(found).isNotEmpty()
        found.forEach {
            assertThat(it.equipment).isAnyOf(Equipment.DUMBBELL, Equipment.BARBELL)
            assertThat(it.primary).isEqualTo(MuscleGroup.CHEST)
        }
    }

    @Test
    fun anAlternativeTrainsTheSameThingWithWhatTheClientOwns() {
        val bench = testCatalog["barbell_bench_press"]!!
        val found = library.alternativesTo(
            "barbell_bench_press",
            owned = setOf(Equipment.DUMBBELL),
            injuries = emptyList(),
            taken = setOf("dumbbell_bench_press")
        )

        assertThat(found).isNotEmpty()
        assertThat(found.size).isAtMost(5)
        assertThat(found.map { it.key }).containsNoneOf("barbell_bench_press", "dumbbell_bench_press")
        found.forEach {
            assertThat(it.equipment).isAnyOf(Equipment.DUMBBELL, Equipment.NONE)
            assertThat(it.primary == bench.primary || it.pattern == bench.pattern).isTrue()
            assertThat(it.measure).isNotEqualTo(ExerciseMeasure.DURATION)
        }
    }

    @Test
    fun aMovementAnInjuryRulesOutIsNeverSuggested() {
        val found = library.alternativesTo(
            "barbell_squat",
            owned = Equipment.entries.toSet(),
            injuries = listOf(Injury.KNEE),
            taken = emptySet()
        )

        found.forEach { assertThat(InjuryGuard.excludes(it, listOf(Injury.KNEE))).isFalse() }
    }

    @Test
    fun aHoldIsOnlyEverSwappedForAnotherHold() {
        val found = library.alternativesTo("plank", Equipment.entries.toSet(), emptyList(), emptySet())

        assertThat(found).isNotEmpty()
        found.forEach { assertThat(it.measure).isEqualTo(ExerciseMeasure.DURATION) }
    }

    @Test
    fun aKeyTheCatalogDoesNotKnowHasNoAlternatives() {
        assertThat(library.alternativesTo("nope", emptySet(), emptyList(), emptySet())).isEmpty()
    }

    // The shipped catalog with one movement of the client's own beside it.
    private val landmine = OwnExercises.entry(
        key = "own_landmine",
        name = "Landmine press",
        equipment = Equipment.BARBELL,
        primary = MuscleGroup.SHOULDERS,
        measure = ExerciseMeasure.WEIGHT_AND_REPS
    )
    private val withTheirs = object : ExerciseCatalog {
        override val all = testCatalog.all
        override val own = listOf(landmine)
        override fun get(key: String) = testCatalog[key] ?: landmine.takeIf { it.key == key }
    }

    @Test
    fun whatTheClientMadeIsFoundAndFilteredLikeEverythingElse() {
        val theirs = ExerciseLibrary(withTheirs)

        assertThat(theirs.matching()).hasSize(testCatalog.all.size + 1)
        assertThat(theirs.matching("landmine press").map { it.key }).contains("own_landmine")
        assertThat(theirs.matching(muscles = setOf(MuscleGroup.SHOULDERS)).map { it.key })
            .contains("own_landmine")
        assertThat(theirs.matching(equipment = setOf(Equipment.DUMBBELL)).map { it.key })
            .doesNotContain("own_landmine")
    }

    // The app only ever suggests what it can vouch for.
    @Test
    fun whatTheClientMadeIsNeverSuggestedAsAReplacement() {
        val suggested = ExerciseLibrary(withTheirs).alternativesTo(
            key = "barbell_overhead_press",
            owned = Equipment.entries.toSet(),
            injuries = emptyList(),
            taken = emptySet()
        )

        assertThat(suggested.map { it.key }).doesNotContain("own_landmine")
    }
}
