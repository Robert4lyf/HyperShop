package com.robert4lyf.hypershop.data

import androidx.room.withTransaction
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NoFigures
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.PortionCount
import com.robert4lyf.hypershop.core.nutrition.TypedFigures
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** One meal you said you ate, as read back. */
data class LoggedMeal(
    val id: String,
    val kind: MealKind,
    val name: String,
    val at: EatenAt,
    val portions: Exact,
    /** What one portion held, as it was known when the meal was logged. */
    val snapshot: MealSnapshot,
    val libraryKey: String?,
    /** Goes up with every change: what a screen saw, and what a later sync would send. */
    val version: Int,
)

/** What is to be logged. */
sealed interface MealSource {
    /** A portion of a saved recipe, as the recipe stands now. */
    data class Recipe(
        val libraryKey: String,
    ) : MealSource

    /**
     * A portion of one line of the freezer, by that batch's own figures. [asRecipeNow]: a batch frozen before figures
     * were kept, valued by the recipe as saved today because you said so. [takeOut]: that many portions leave the
     * freezer with it, because the review said so; otherwise the freezer is not touched.
     */
    data class Frozen(
        val freezerId: Long,
        val asRecipeNow: Boolean = false,
        val takeOut: Int = 0,
    ) : MealSource

    /** Something that is no recipe: a name, and what you know of a portion of it, which may be nothing. */
    data class Other(
        val name: String,
        val typed: Map<Nutrient, Exact?> = emptyMap(),
    ) : MealSource
}

/** What logging [MealSource] would write, for the review to show before anything is written. */
data class MealPreview(
    val kind: MealKind,
    val name: String,
    val snapshot: MealSnapshot,
    val libraryKey: String? = null,
    /** The freezer line it would be a portion of. */
    val frozen: FrozenFood? = null,
    /** For a batch with no figures of its own whose recipe is still saved: what the recipe as saved today would give. */
    val recipeNow: MealSnapshot? = null,
    /**
     * The freezer line's own batch record, as kept (the moment it was taken included). With the line's id, recipe,
     * name and day it says which batch this is: another batch with the same figures is another batch.
     */
    val batch: String? = null,
) {
    /**
     * This is the very thing [shown] was: the same kind of meal, under the same name, of the same recipe, with the
     * same figures from the same place, and for a freezer line the same line and batch. [stock]: and with as many
     * portions on the line, which matters only when some are to leave it.
     */
    fun isWhatWasShown(
        shown: MealPreview,
        stock: Boolean,
    ): Boolean =
        kind == shown.kind && name == shown.name && libraryKey == shown.libraryKey && snapshot.same(shown.snapshot) &&
            batch == shown.batch && frozen?.copy(portions = 0) == shown.frozen?.copy(portions = 0) &&
            (!stock || frozen?.portions == shown.frozen?.portions)
}

/**
 * A meal to log: [id] was made once by the screen that asks, and [shown] is what its review showed would be written.
 * Nothing is written unless that is still what would be.
 */
data class LogRequest(
    val id: String,
    val source: MealSource,
    val at: EatenAt,
    val portions: Exact,
    val shown: MealPreview,
)

sealed interface LogResult {
    /**
     * Written, once. [frozenWas]: the freezer line as it was, when [takenOut] portions left it with the meal.
     * [epoch]: which list this was ([ListRepository.listEpoch]); a restore makes another, and an Undo is not of it.
     */
    data class Logged(
        val meal: LoggedMeal,
        val frozenWas: FreezerEntryEntity? = null,
        val takenOut: Int = 0,
        val epoch: Long = 0,
    ) : LogResult

    /** A meal with this id is there already (a second tap, a retry): nothing more was written. */
    data object Already : LogResult

    /** What would be written is not what the review showed, or what it was a portion of has gone. Nothing was written. */
    data object Stale : LogResult

    /** It says something impossible. Nothing was written. */
    data object Refused : LogResult
}

/** What became of an Undo of a logged meal. Anything but [UNDONE] changed nothing at all: not the meal, not the freezer. */
enum class UndoResult {
    /** The meal is off the log, and any portions that left the freezer with it are back on their line. */
    UNDONE,

    /** It was undone or deleted already: there is nothing to undo, and nothing to say. */
    ALREADY,

    /** The meal was changed after it was logged: it is not the meal this Undo was of. */
    CHANGED,

    /** The freezer line the portions left is another line now (another recipe's, or another batch's). */
    FREEZER_CHANGED,

    /** The line has no room for them: it was filled meanwhile. */
    NO_ROOM,

    /** A backup was restored since: the log and the freezer are the file's, not the ones this Undo knew. */
    RESTORED,
}

/** A change to a logged meal: when, how many portions, and for something typed its name and figures. */
data class MealEdit(
    val at: EatenAt,
    val portions: Exact,
    /** [MealKind.OTHER] only: what it is called and what was typed of a portion now. Null leaves both. */
    val other: MealSource.Other? = null,
)

/**
 * The meal log (docs/design/meal-log.md). Owns [MealLogEntity]. A meal is written only by [log], asked for by the
 * review's own "Log"; nothing of the list, the plan, "ready to cook" or "cooked" is read or written here, and the
 * freezer only where the review said portions leave it. Nothing here moves a rev.
 */
class MealLog(
    private val repo: ListRepository,
) {
    private val db = repo.db
    private val dao = repo.dao

    /** A day's meals, earliest first. A row that can't be read is not shown and is not a reason for the day not to open. */
    fun observe(day: Long): Flow<List<LoggedMeal>> = dao.observeMealLog(day).map { rows -> rows.mapNotNull(::read) }

    suspend fun meal(id: String): LoggedMeal? = dao.mealLog(id)?.takeIf { it.deletedAt == null }?.let(::read)

    /** What logging [source] would write now; null when what it is a portion of is not there. */
    suspend fun preview(source: MealSource): MealPreview? = db.withTransaction { previewNow(source) }

    private suspend fun previewNow(source: MealSource): MealPreview? =
        when (source) {
            is MealSource.Recipe -> {
                val recipe = repo.savedCopy(source.libraryKey)
                val now = repo.portionNow(source.libraryKey, FigureSource.RECIPE)
                if (recipe == null || now == null) {
                    null
                } else {
                    MealPreview(
                        MealKind.RECIPE,
                        named(recipe.title ?: "Recipe"),
                        now,
                        source.libraryKey,
                    )
                }
            }
            is MealSource.Frozen ->
                dao.freezer().firstOrNull { it.id == source.freezerId }?.let { row ->
                    val title = row.libraryKey?.let { repo.savedCopy(it) }?.title
                    val food = repo.frozenFood(row, title)
                    val batch = MealSnapshot.decode(row.batch)
                    // A batch says what it held. One with nothing recorded is not valued by today's recipe unless asked.
                    val now = row.libraryKey?.takeIf { batch == null }?.let { repo.portionNow(it, FigureSource.RECIPE) }?.takeIf { it.any }
                    val none = MealSnapshot.unknown(if (row.libraryKey == null) NoFigures.NOT_A_RECIPE else NoFigures.OLD_BATCH)
                    val snapshot = batch ?: now?.takeIf { source.asRecipeNow } ?: none
                    MealPreview(MealKind.FROZEN, named(food.name), snapshot, row.libraryKey, food, now, row.batch)
                }
            is MealSource.Other ->
                named(source.name).takeIf { it.isNotEmpty() && bounded(source.typed) }?.let {
                    MealPreview(MealKind.OTHER, it, MealSnapshot.typed(source.typed, repo.clock()))
                }
        }

    /**
     * Logs a meal, once. Read, checked and written in one transaction, and everything is checked before anything is
     * written: the id is not there yet; the time has come; what would be written is the very thing the review showed
     * ([MealPreview.isWhatWasShown]: its name, recipe, figures, and for a freezer line the line and batch); portions
     * leave the freezer only as the whole portions eaten, from the stock the review showed. Anything else and nothing
     * is written, the freezer included. Past the last check there are two writes and no way to refuse between them.
     */
    suspend fun log(request: LogRequest): LogResult =
        db.withTransaction {
            val source = request.source
            val takeOut = (source as? MealSource.Frozen)?.takeOut ?: 0
            val possible =
                ID.matches(request.id) && eatable(request.at) && PortionCount.valid(request.portions) &&
                    takeable(takeOut, request.portions)
            if (!possible) return@withTransaction LogResult.Refused
            if (dao.mealLog(request.id) != null) return@withTransaction LogResult.Already
            if (dao.countMealLog() >= MAX_MEALS) return@withTransaction LogResult.Refused
            val unnamed = source is MealSource.Other && (named(source.name).isEmpty() || !bounded(source.typed))
            if (unnamed) return@withTransaction LogResult.Refused
            val preview = previewNow(source) ?: return@withTransaction LogResult.Stale
            if (!preview.isWhatWasShown(request.shown, stock = takeOut > 0)) return@withTransaction LogResult.Stale
            // The line the portions leave, read in this transaction: the one just compared with what was shown.
            val line = if (takeOut > 0) dao.freezer().firstOrNull { it.id == preview.frozen?.id && takeOut <= it.portions } else null
            if (takeOut > 0 && line == null) return@withTransaction LogResult.Stale
            val now = repo.clock()
            val row =
                MealLogEntity(
                    id = request.id,
                    kind = preview.kind.name,
                    name = preview.name,
                    day = request.at.day,
                    minute = request.at.minute,
                    offsetSeconds = request.at.offsetSeconds,
                    zone = request.at.zone,
                    portions = PortionCount.encode(request.portions),
                    snapshot = preview.snapshot.encode(),
                    libraryKey = preview.libraryKey,
                    version = 1,
                    createdAt = now,
                    updatedAt = now,
                )
            if (!sound(row)) return@withTransaction LogResult.Refused
            // Nothing has been changed before this line, and nothing after it refuses: both writes, or (thrown) neither.
            line?.let { repo.setPortions(it.id, it.portions - takeOut) }
            dao.insertMealLog(row)
            HealthShare.changed(dao, row.id, created = true)
            LogResult.Logged(read(row)!!, line, takeOut, repo.listEpoch())
        }

    /** Portions leave the freezer with a meal only as the whole portions eaten: one eaten, one out; never half, never other. */
    private fun takeable(
        takeOut: Int,
        eaten: Exact,
    ): Boolean = takeOut == 0 || (takeOut > 0 && eaten == Exact.of(takeOut.toLong()))

    /**
     * Undo of [log], whole or not at all. The meal goes (its id stays used) and the portions that left the freezer
     * with it go back onto the line they left: the same line and batch, found again, or made again as it was if that
     * was the last of it. Everything is checked before anything is written. If the meal was changed since, the line
     * is another line now, there is no room on it, or a backup was restored in between, nothing is changed and the
     * answer says which. Asked twice, it is done once.
     */
    suspend fun undo(logged: LogResult.Logged): UndoResult =
        db.withTransaction {
            if (repo.listEpoch() != logged.epoch) return@withTransaction UndoResult.RESTORED
            val row = dao.mealLog(logged.meal.id) ?: return@withTransaction UndoResult.ALREADY
            if (row.deletedAt != null) return@withTransaction UndoResult.ALREADY
            if (row.version != logged.meal.version) return@withTransaction UndoResult.CHANGED
            val was = logged.frozenWas
            var back: FreezerEntryEntity? = null
            if (was != null && logged.takenOut > 0) {
                // Whatever was put in or taken out meanwhile stays: only what left with the meal comes back.
                val now = dao.freezer().firstOrNull { it.id == was.id }
                if (now != null && !sameLine(now, was)) return@withTransaction UndoResult.FREEZER_CHANGED
                val portions = (now?.portions ?: 0) + logged.takenOut
                if (portions > ListRepository.MAX_PORTIONS) return@withTransaction UndoResult.NO_ROOM
                back = (now ?: was).copy(portions = portions)
            }
            val at = later(row)
            dao.updateMealLog(row.copy(deletedAt = at, updatedAt = at, version = row.version + 1))
            HealthShare.changed(dao, row.id)
            back?.let { dao.putFreezerEntry(it) }
            UndoResult.UNDONE
        }

    /**
     * The same freezer line, and not another that has its id: the same recipe and the same batch record (which has the
     * moment it was taken). A line with no batch record is known by its name and day, which is all there is of it.
     */
    private fun sameLine(
        a: FreezerEntryEntity,
        b: FreezerEntryEntity,
    ): Boolean =
        a.id == b.id && a.libraryKey == b.libraryKey && a.batch == b.batch &&
            (a.batch != null || (a.name == b.name && a.frozenOn == b.frozenOn))

    /**
     * Changes when a meal was eaten, how many portions, and for something typed its name and figures. What a recipe's
     * or a batch's portion held is not touched: more portions are more of the same figures, exactly. [version] is the
     * meal as the screen showed it; changed or deleted since, nothing is written and the answer is null.
     */
    suspend fun edit(
        id: String,
        version: Int,
        change: MealEdit,
    ): LoggedMeal? =
        db.withTransaction {
            val row = dao.mealLog(id)?.takeIf { it.deletedAt == null && it.version == version } ?: return@withTransaction null
            // Its own time stands, whatever the clock says now; a time it is moved to must have come.
            val kept = change.at == EatenAt(row.day, row.minute, row.offsetSeconds, row.zone)
            if (!(kept || eatable(change.at)) || !PortionCount.valid(change.portions)) return@withTransaction null
            var next =
                row.copy(
                    day = change.at.day,
                    minute = change.at.minute,
                    offsetSeconds = change.at.offsetSeconds,
                    zone = change.at.zone,
                    portions = PortionCount.encode(change.portions),
                )
            val other = change.other
            if (other != null) {
                val name = named(other.name)
                if (row.kind != MealKind.OTHER.name || name.isEmpty() || !bounded(other.typed)) return@withTransaction null
                val typed = MealSnapshot.typed(other.typed, repo.clock())
                // The figures as they were unless another number was typed: saving a page untouched changes nothing.
                val asItWas = MealSnapshot.decode(row.snapshot)?.takeIf { it.same(typed) }
                next = next.copy(name = name, snapshot = (asItWas ?: typed).encode())
            }
            if (next == row) return@withTransaction read(row)
            next = next.copy(version = row.version + 1, updatedAt = later(row))
            if (!sound(next)) return@withTransaction null
            dao.updateMealLog(next)
            HealthShare.changed(dao, next.id)
            read(next)
        }

    /**
     * Deletes a meal as the screen showed it ([version]). Its row stays, marked deleted, so its id is never logged
     * again and a later sync can be told it went. Answers it as deleted, for [restore]; null when it was changed or
     * deleted meanwhile, and nothing is.
     */
    suspend fun delete(
        id: String,
        version: Int,
    ): LoggedMeal? =
        db.withTransaction {
            val row = dao.mealLog(id)?.takeIf { it.deletedAt == null && it.version == version } ?: return@withTransaction null
            val now = later(row)
            val gone = row.copy(deletedAt = now, updatedAt = now, version = row.version + 1)
            dao.updateMealLog(gone)
            HealthShare.changed(dao, gone.id)
            read(gone)
        }

    /** Undo of [delete]: the meal [deleted] is back, as it was, unless something else happened to it since. */
    suspend fun restore(deleted: LoggedMeal): Boolean =
        db.withTransaction {
            val row = dao.mealLog(deleted.id)?.takeIf { it.deletedAt != null && it.version == deleted.version }
            if (row == null) return@withTransaction false
            dao.updateMealLog(row.copy(deletedAt = null, updatedAt = later(row), version = row.version + 1))
            HealthShare.changed(dao, row.id)
            true
        }

    /** Now, and never before the row's last change: a clock put back must not make a row say it changed before it was made. */
    private fun later(row: MealLogEntity): Long = maxOf(repo.clock(), row.updatedAt)

    /** A time something was eaten: a real one, and not still to come, to the minute. This minute has come. */
    private fun eatable(at: EatenAt): Boolean = at.problem() == null && at.instant.toEpochMilli() <= repo.clock()

    private fun bounded(typed: Map<Nutrient, Exact?>): Boolean =
        typed.all { (n, v) ->
            v == null || v <= (if (n == Nutrient.ENERGY) TypedFigures.MAX_KCAL else TypedFigures.MAX_GRAMS)
        }

    companion object {
        /** More than anyone eats in forty years, deleted ones included. */
        const val MAX_MEALS = 50_000
        const val MAX_NAME = 80

        /** The ids the app makes: a UUID. Letters, digits and hyphens only, so one is safe wherever it is later sent. */
        val ID = Regex("[A-Za-z0-9-]{8,64}")

        /** A name as it is kept: trimmed, and no longer than [MAX_NAME]. */
        fun named(name: String): String = name.trim().take(MAX_NAME).trim()

        /** [row] as a meal, or null when it is not one the app could have written. */
        fun read(row: MealLogEntity): LoggedMeal? {
            val kind = MealKind.entries.firstOrNull { it.name == row.kind } ?: return null
            val at = EatenAt(row.day, row.minute, row.offsetSeconds, row.zone).takeIf { it.problem() == null } ?: return null
            val portions = PortionCount.decode(row.portions) ?: return null
            val snapshot = MealSnapshot.decode(row.snapshot) ?: return null
            return LoggedMeal(row.id, kind, row.name, at, portions, snapshot, row.libraryKey, row.version)
        }

        /**
         * A row the app could have written: it reads back, its name and id are what the app makes, its figures came
         * from somewhere its kind can have them from, and its times are in order. A backup with one that isn't is refused.
         */
        fun sound(row: MealLogEntity): Boolean {
            val meal = read(row) ?: return false
            val from =
                when (meal.kind) {
                    MealKind.RECIPE -> setOf(FigureSource.RECIPE, FigureSource.NONE)
                    MealKind.FROZEN -> setOf(FigureSource.BATCH, FigureSource.RECIPE, FigureSource.NONE)
                    MealKind.OTHER -> setOf(FigureSource.TYPED, FigureSource.NONE)
                }
            return ID.matches(row.id) && row.name.isNotBlank() && row.name.length <= MAX_NAME && row.name == named(row.name) &&
                meal.snapshot.source in from &&
                (meal.kind != MealKind.RECIPE || row.libraryKey != null) && (meal.kind != MealKind.OTHER || row.libraryKey == null) &&
                (row.libraryKey == null || row.libraryKey.length in 1..ListRepository.MAX_URL) &&
                row.version in 1..MAX_VERSION && row.createdAt >= 0 && row.updatedAt >= row.createdAt &&
                (row.deletedAt == null || row.deletedAt in row.createdAt..row.updatedAt)
        }

        private const val MAX_VERSION = 1_000_000
    }
}
