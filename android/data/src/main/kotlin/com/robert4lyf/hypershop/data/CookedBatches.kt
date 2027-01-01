package com.robert4lyf.hypershop.data

import androidx.room.withTransaction
import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.core.nutrition.PortionCount
import com.robert4lyf.hypershop.core.nutrition.sum
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * The batches of saved recipes (docs/design/meal-log.md, "Batches"). Owns [CookedBatchEntity]. One is begun only
 * because you said so: with the first meal logged from it ([MealLog.log]) or by [start]. Opening a recipe, buying,
 * planning, "ready to cook" and "Mark as cooked" begin none, and no date, edit or count ever does.
 */
class CookedBatches(
    private val repo: ListRepository,
) {
    private val db = repo.db
    private val dao = repo.dao

    /** Every batch, with what is left of each now. */
    fun observe(): Flow<List<CookedBatch>> =
        dao.observeCookedBatches().map { rows ->
            rows.groupBy { it.batch }.mapNotNull { (b, meals) -> read(b, meals.mapNotNull { it.eaten }) }
        }

    /** The batch a portion of the recipe [key] is of now: the one begun last, however much of it is left. */
    suspend fun current(key: String): CookedBatch? = db.withTransaction { current(dao, key) }

    /**
     * Another batch of the recipe [key], begun with nothing logged. [was] is the batch the screen showed as the one
     * there is: if that is not so now, or [new] cannot be, nothing is written and the answer is null. What was logged
     * from the batch before stays that batch's.
     */
    suspend fun start(
        key: String,
        was: CookedBatch?,
        new: NewBatch,
    ): CookedBatch? =
        db.withTransaction {
            if (current(dao, key) != was || dao.countCookedBatches() >= MAX_BATCHES) return@withTransaction null
            val row = repo.portionNow(key, FigureSource.RECIPE)?.let { begun(key, was, new, it, repo.clock()) }
            if (row == null) return@withTransaction null
            dao.insertCookedBatch(row)
            of(dao, row.id)
        }

    /** Undo of [start]: [begun] goes, if nothing has been logged, frozen or said of it since. */
    suspend fun undoStart(begun: CookedBatch): Boolean =
        db.withTransaction {
            val untouched = of(dao, begun.id) == begun && dao.countMealsOf(begun.id) == 0
            if (untouched) dao.deleteCookedBatch(begun.id)
            untouched
        }

    /**
     * How much is left of a batch, said by hand: some was given away, thrown out or never written down. Nothing is
     * logged by it, and what it made does not change, so there is never more left than it made less what was logged
     * from it. [shown] is the batch as the screen had it: changed since, nothing is written and the answer is null.
     */
    suspend fun setLeft(
        shown: CookedBatch,
        left: Exact,
    ): CookedBatch? =
        db.withTransaction {
            if (left < Exact.ZERO || of(dao, shown.id) != shown) return@withTransaction null
            if (!takeFrom(dao, shown, shown.left - left)) return@withTransaction null
            of(dao, shown.id)
        }

    companion object {
        /** More than anyone cooks in forty years. */
        const val MAX_BATCHES = 20_000

        internal suspend fun of(
            dao: ListDao,
            id: String,
        ): CookedBatch? = dao.cookedBatch(id)?.let { read(it, dao.eatenOf(it.id)) }

        internal suspend fun current(
            dao: ListDao,
            key: String,
        ): CookedBatch? = dao.lastCookedBatch(key)?.let { read(it, dao.eatenOf(it.id)) }

        /** The row of a batch after [was], begun with [new], a portion of which holds [portion]; null when it cannot be one. */
        internal fun begun(
            key: String,
            was: CookedBatch?,
            new: NewBatch,
            portion: MealSnapshot,
            now: Long,
        ): CookedBatchEntity? {
            if (!new.sound) return null
            val made = BatchPortions.encode(new.made) ?: return null
            val gone = BatchPortions.encode(new.made - new.left) ?: return null
            return CookedBatchEntity(UUID.randomUUID().toString(), key, (was?.number ?: 0) + 1, made, gone, portion.encode(), now)
                .takeIf(::sound)
        }

        /**
         * [n] portions leave [b] without being eaten from it (or come back, below nought). In the caller's transaction,
         * on a batch just read in it. False, and nothing written, when there are not as many or the number is too fine.
         */
        internal suspend fun takeFrom(
            dao: ListDao,
            b: CookedBatch,
            n: Exact,
        ): Boolean {
            val row = dao.cookedBatch(b.id) ?: return false
            val gone = (BatchPortions.decode(row.gone) ?: return false) + n
            if (n > b.left || gone < Exact.ZERO) return false
            dao.updateCookedBatch(row.copy(gone = BatchPortions.encode(gone) ?: return false))
            return true
        }

        private fun read(
            row: CookedBatchEntity,
            eaten: List<String>,
        ): CookedBatch? {
            val made = BatchPortions.decode(row.made) ?: return null
            val gone = BatchPortions.decode(row.gone) ?: return null
            val snapshot = MealSnapshot.decode(row.snapshot) ?: return null
            val logged = eaten.mapNotNull(PortionCount::decode).sum()
            val left = maxOf(made - gone - logged, Exact.ZERO)
            return CookedBatch(row.id, row.libraryKey, row.number, made, logged, left, snapshot, row.startedAt)
        }

        /** A row the app could have written. A backup with one that isn't is refused. */
        fun sound(row: CookedBatchEntity): Boolean {
            val made = BatchPortions.decode(row.made)?.takeIf(BatchPortions::valid) ?: return false
            val gone = BatchPortions.decode(row.gone) ?: return false
            val from = MealSnapshot.decode(row.snapshot)?.source
            return MealLog.ID.matches(row.id) && row.libraryKey.length in 1..ListRepository.MAX_URL && row.number in 1..MAX_BATCHES &&
                gone <= made && (from == FigureSource.RECIPE || from == FigureSource.NONE) && row.startedAt >= 0
        }

        /** No more was logged from [row] and went from it than it made. [eaten]: the portions of its meals not deleted. */
        fun within(
            row: CookedBatchEntity,
            eaten: List<String>,
        ): Boolean {
            val made = BatchPortions.decode(row.made) ?: return false
            val gone = BatchPortions.decode(row.gone) ?: return false
            val portions = eaten.map { PortionCount.decode(it) ?: return false }
            return gone + portions.sum() <= made
        }
    }
}

/** The batch a portion of each recipe is of now, by library key. */
fun List<CookedBatch>.current(): Map<String, CookedBatch> = groupBy { it.libraryKey }.mapValues { (_, b) -> b.maxBy { it.number } }
