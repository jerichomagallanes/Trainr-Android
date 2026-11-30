package com.jericx.trainr.data.catalog

import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.data.local.CustomExerciseEntity
import com.jericx.trainr.data.local.UserDao
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.catalog.role
import com.jericx.trainr.domain.catalog.ExerciseRole
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.time.WallClock
import com.jericx.trainr.domain.unstuck.testCatalog
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class OwnExerciseShelfTest {

    private val rows = mutableListOf<CustomExerciseEntity>()
    private val dao = mockk<UserDao>(relaxed = true)
    private var made = 0

    @Before
    fun setUp() {
        coEvery { dao.getCustomExercises() } answers { rows.sortedBy { it.name.lowercase() } }
        coEvery { dao.insertCustomExercise(any()) } answers {
            rows += firstArg<CustomExerciseEntity>().copy(id = rows.size + 1L)
            rows.size.toLong()
        }
        coEvery { dao.retireCustomExercise(any(), any()) } answers {
            val key = firstArg<String>()
            rows.replaceAll { if (it.exerciseKey == key) it.copy(retiredAt = secondArg()) else it }
        }
    }

    private fun shelf() = OwnExerciseShelf(testCatalog, dao, WallClock { 1_000L }) { "own_${++made}" }

    private val landmine = OwnExerciseForm(
        name = "  Landmine   press ",
        equipment = Equipment.BARBELL,
        primary = MuscleGroup.SHOULDERS,
        measure = ExerciseMeasure.WEIGHT_AND_REPS
    )

    @Test
    fun aMovementTheClientMadeIsListedAsTheirsAndKnownByItsKey() = runTest {
        val shelf = shelf()

        val made = shelf.create(landmine)!!

        assertThat(made.name).isEqualTo("Landmine press")
        assertThat(made.isOwn).isTrue()
        assertThat(shelf.own.map { it.key }).containsExactly("own_1")
        assertThat(shelf["own_1"]?.primary).isEqualTo(MuscleGroup.SHOULDERS)
        assertThat(shelf["own_1"]?.role).isEqualTo(ExerciseRole.ISOLATION)
    }

    // A written week and a substitute are drawn from what ships, so nothing
    // the client made can turn up in a workout they did not put it in.
    @Test
    fun whatShipsWithTheAppIsNeverJoinedByWhatTheClientMade() = runTest {
        val shelf = shelf()

        shelf.create(landmine)

        assertThat(shelf.all).isEqualTo(testCatalog.all)
        assertThat(shelf["barbell_squat"]).isEqualTo(testCatalog["barbell_squat"])
    }

    @Test
    fun twoMovementsCannotShareAName() = runTest {
        val shelf = shelf()
        shelf.create(landmine)

        assertThat(shelf.create(landmine.copy(name = "LANDMINE PRESS"))).isNull()
        assertThat(shelf.create(landmine.copy(name = testCatalog["barbell_squat"]!!.name))).isNull()
        assertThat(shelf.own).hasSize(1)
    }

    @Test
    fun anUnfinishedFormMakesNothing() = runTest {
        val shelf = shelf()

        assertThat(shelf.create(landmine.copy(name = "   "))).isNull()
        assertThat(shelf.create(landmine.copy(equipment = null))).isNull()
        assertThat(shelf.create(landmine.copy(primary = null))).isNull()
        assertThat(shelf.create(landmine.copy(measure = null))).isNull()
        assertThat(rows).isEmpty()
    }

    // A week that still holds it has to go on knowing what it is.
    @Test
    fun aDeletedMovementLeavesTheListButIsStillKnown() = runTest {
        val shelf = shelf()
        shelf.create(landmine)

        shelf.delete("own_1")

        assertThat(shelf.own).isEmpty()
        assertThat(shelf["own_1"]?.name).isEqualTo("Landmine press")
    }

    @Test
    fun whatWasStoredIsReadBackByAShelfThatHasNeverSeenIt() = runTest {
        shelf().create(landmine)

        val later = shelf()

        assertThat(later.own.map { it.name }).containsExactly("Landmine press")
    }

    // The file is allowed to hold what this build does not understand.
    @Test
    fun aRowThisBuildCannotReadIsLeftOut() = runTest {
        rows += CustomExerciseEntity(
            id = 9, exerciseKey = "own_x", name = "Mystery", equipment = "TRAMPOLINE",
            primaryMuscle = "CHEST", measure = "REPS", createdAt = 0
        )

        assertThat(shelf().own).isEmpty()
        assertThat(shelf()["own_x"]).isNull()
    }
}
