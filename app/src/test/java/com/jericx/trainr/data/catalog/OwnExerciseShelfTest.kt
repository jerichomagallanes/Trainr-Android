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
    // How many workout rows have each key, standing in for the workouts table.
    private val inWorkouts = mutableMapOf<String, Int>()
    private val renamed = mutableListOf<Pair<String, String>>()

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
        coEvery { dao.updateCustomExercise(any(), any(), any(), any(), any()) } answers {
            val key = arg<String>(0)
            val index = rows.indexOfFirst { it.exerciseKey == key && it.retiredAt == null }
            if (index < 0) {
                0
            } else {
                rows[index] = rows[index].copy(
                    name = arg(1), equipment = arg(2), primaryMuscle = arg(3), measure = arg(4)
                )
                1
            }
        }
        coEvery { dao.renameWorkoutExercises(any(), any()) } answers {
            renamed += firstArg<String>() to secondArg<String>()
        }
        coEvery { dao.countWorkoutExercisesWith(any()) } answers { inWorkouts[firstArg()] ?: 0 }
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

    // MARK: changing one of theirs

    // The key is what every workout and every logged set know it by, so it
    // stays; everything the client answered can change.
    @Test
    fun aChangedMovementKeepsItsKeyAndIsListedAsItNowIs() = runTest {
        val shelf = shelf()
        shelf.create(landmine)

        val changed = shelf.update(
            "own_1",
            landmine.copy(name = "Sandbag shouldering", equipment = Equipment.DUMBBELL, primary = MuscleGroup.LATS)
        )

        assertThat(changed?.key).isEqualTo("own_1")
        assertThat(shelf.own.map { it.name }).containsExactly("Sandbag shouldering")
        assertThat(shelf["own_1"]?.equipment).isEqualTo(Equipment.DUMBBELL)
        assertThat(shelf["own_1"]?.primary).isEqualTo(MuscleGroup.LATS)
        // And a shelf that has never seen it reads it back the same.
        assertThat(shelf()["own_1"]?.name).isEqualTo("Sandbag shouldering")
    }

    // It is the same movement, so every workout that has it, logged or not,
    // takes the name the client now gives it.
    @Test
    fun aNewNameReachesEveryWorkoutThatHasIt() = runTest {
        val shelf = shelf()
        shelf.create(landmine)

        shelf.update("own_1", landmine.copy(name = "  Sandbag   shouldering "))

        assertThat(renamed).containsExactly("own_1" to "Sandbag shouldering")
    }

    @Test
    fun itsOwnNameDoesNotStandInItsWayButAnotherMovementsDoes() = runTest {
        val shelf = shelf()
        shelf.create(landmine)
        shelf.create(landmine.copy(name = "Sandbag toss"))

        assertThat(shelf.update("own_1", landmine.copy(name = "landmine PRESS"))?.name)
            .isEqualTo("landmine PRESS")
        assertThat(shelf.update("own_1", landmine.copy(name = "Sandbag toss"))).isNull()
        assertThat(shelf.update("own_1", landmine.copy(name = testCatalog.all.first().name))).isNull()
        assertThat(shelf["own_1"]?.name).isEqualTo("landmine PRESS")
    }

    // The sets already written, and anything logged, are in the shape it was
    // made with, so that answer stays once a workout has it.
    @Test
    fun howASetIsCountedCanChangeOnlyWhileNoWorkoutHasIt() = runTest {
        val shelf = shelf()
        shelf.create(landmine)
        assertThat(shelf.isInWorkouts("own_1")).isFalse()

        assertThat(shelf.update("own_1", landmine.copy(measure = ExerciseMeasure.REPS))?.measure)
            .isEqualTo(ExerciseMeasure.REPS)

        inWorkouts["own_1"] = 2
        assertThat(shelf.isInWorkouts("own_1")).isTrue()
        assertThat(shelf.update("own_1", landmine.copy(measure = ExerciseMeasure.DURATION))).isNull()
        assertThat(shelf["own_1"]?.measure).isEqualTo(ExerciseMeasure.REPS)
        // Everything else still changes.
        assertThat(shelf.update("own_1", landmine.copy(name = "Sandbag carry", measure = ExerciseMeasure.REPS)))
            .isNotNull()
    }

    @Test
    fun aDeletedMovementOrAnUnfinishedFormChangesNothing() = runTest {
        val shelf = shelf()
        shelf.create(landmine)

        assertThat(shelf.update("own_1", landmine.copy(equipment = null))).isNull()
        assertThat(shelf.update("barbell_squat", landmine)).isNull()
        shelf.delete("own_1")
        assertThat(shelf.update("own_1", landmine.copy(name = "Sandbag shouldering"))).isNull()

        assertThat(shelf["own_1"]?.name).isEqualTo("Landmine press")
        assertThat(renamed).isEmpty()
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
