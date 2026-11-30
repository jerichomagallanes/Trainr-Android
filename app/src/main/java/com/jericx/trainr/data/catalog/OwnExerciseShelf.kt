package com.jericx.trainr.data.catalog

import com.jericx.trainr.data.local.CustomExerciseEntity
import com.jericx.trainr.data.local.UserDao
import com.jericx.trainr.domain.catalog.CatalogExercise
import com.jericx.trainr.domain.catalog.ExerciseCatalog
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.catalog.OwnExerciseForm
import com.jericx.trainr.domain.catalog.OwnExerciseRepository
import com.jericx.trainr.domain.catalog.OwnExercises
import com.jericx.trainr.domain.catalog.nameIsTaken
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.time.WallClock
import java.util.UUID
import kotlinx.coroutines.runBlocking

// The shipped catalog with the client's own movements beside it. A catalog is
// read where nothing can wait for storage, so theirs are held in memory: read
// once, on first use, and replaced whenever one is written.
class OwnExerciseShelf(
    private val shipped: ExerciseCatalog,
    private val dao: UserDao,
    private val clock: WallClock,
    private val newKey: () -> String = {
        OwnExercises.KEY_PREFIX + UUID.randomUUID().toString().replace("-", "")
    }
) : ExerciseCatalog, OwnExerciseRepository {

    private class Shelf(rows: List<CustomExerciseEntity>) {
        val byKey: Map<String, CatalogExercise> =
            rows.mapNotNull { it.toEntry() }.associateBy { it.key }
        val listed: List<CatalogExercise> =
            rows.filter { it.retiredAt == null }.mapNotNull { byKey[it.exerciseKey] }
    }

    @Volatile
    private var shelf: Shelf? = null

    private fun shelf(): Shelf = shelf ?: runBlocking { read() }

    private suspend fun read(): Shelf = Shelf(dao.getCustomExercises()).also { shelf = it }

    // Asked for at launch so the first screen that needs a movement finds the
    // shelf already read.
    suspend fun warm() {
        read()
    }

    override val all: List<CatalogExercise> get() = shipped.all

    override val own: List<CatalogExercise> get() = shelf().listed

    override fun get(key: String): CatalogExercise? = shipped[key] ?: shelf().byKey[key]

    override suspend fun create(form: OwnExerciseForm): CatalogExercise? {
        val entry = form.entry(newKey()) ?: return null
        if (nameIsTaken(entry.name)) return null
        dao.insertCustomExercise(
            CustomExerciseEntity(
                exerciseKey = entry.key,
                name = entry.name,
                equipment = entry.equipment.name,
                primaryMuscle = entry.primary.name,
                measure = entry.measure.name,
                createdAt = clock.nowMillis()
            )
        )
        read()
        return entry
    }

    override suspend fun delete(key: String) {
        dao.retireCustomExercise(key, clock.nowMillis())
        read()
    }

    private fun OwnExerciseForm.entry(key: String): CatalogExercise? {
        if (!isComplete) return null
        return OwnExercises.entry(
            key = key,
            name = cleanName,
            equipment = equipment ?: return null,
            primary = primary ?: return null,
            measure = measure ?: return null
        )
    }
}

// A row this build cannot read is a movement it cannot describe, and is left
// out rather than guessed at.
private fun CustomExerciseEntity.toEntry(): CatalogExercise? {
    val kit = Equipment.entries.firstOrNull { it.name == equipment } ?: return null
    val muscle = MuscleGroup.entries.firstOrNull { it.name == primaryMuscle } ?: return null
    val counted = ExerciseMeasure.entries.firstOrNull { it.name == measure } ?: return null
    return OwnExercises.entry(exerciseKey, name, kit, muscle, counted)
}
