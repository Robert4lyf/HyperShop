package com.robert4lyf.hypershop.core.health

import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.Nutrient

/*
 * Stage 4C: a logged meal as a Health Connect nutrition record (docs/design/health-connect.md). Pure: nothing here
 * knows the SDK. What a reader may rely on is docs/health-connect-contract.md, and this file is where it is decided.
 */

/** The constants a reader of these records goes by. Changing one is a new contract, and a new [VERSION]. */
object HealthContract {
    const val VERSION = 1

    /** Every record's `clientRecordId` starts with this; the meal's own id follows. */
    const val ID_PREFIX = "hypershop.meal.$VERSION."

    /** A record ends when the meal was eaten and starts this long before: an interval has to have a length. */
    const val INTERVAL_MILLIS = 60_000L

    /** What Health Connect takes of energy (kcal) and of any mass (grams): `NutritionRecord`'s documented range. */
    val MAX = Exact.of(100_000)

    /**
     * The data origins these records are under: the release build's package, and the debug build's, which is what an
     * APK built with `assembleDebug` (Obtainium's) installs as. Each build reads, writes and deletes only under its
     * own. A reader takes both, and a meal's id once: a backup carried from one build to the other has the same ids.
     */
    val ORIGINS = listOf("com.robert4lyf.hypershop", "com.robert4lyf.hypershop.debug")

    private const val VERSION_BITS = 20
    private const val MAX_STAMP = (1L shl 42) - 1
    private const val MAX_MEAL_VERSION = (1 shl VERSION_BITS) - 1

    /**
     * A meal's id as contract 1 has it: a UUID in its canonical form, lower case, 36 characters. It is the only form
     * the meal log has ever made (`UUID.randomUUID().toString()`), so no other is allowed for: a meal whose id is
     * anything else is not shared, and a record whose id does not end in one is not one of these.
     */
    private val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun isMealId(id: String): Boolean = UUID.matches(id)

    /** The record id of the meal [mealId], or null when that is not an id a record can have. */
    fun clientRecordId(mealId: String): String? = mealId.takeIf(::isMealId)?.let { ID_PREFIX + it }

    /** The meal a record is of, or null for an id that is not exactly the prefix and a meal's id. */
    fun mealId(clientRecordId: String?): String? =
        clientRecordId?.takeIf { it.startsWith(ID_PREFIX) }?.removePrefix(ID_PREFIX)?.takeIf(::isMealId)

    /**
     * The `clientRecordVersion` a meal's record has of itself: when the meal last changed, then its own version. On one
     * phone it only goes up (a meal's `updatedAt` never goes back and its version always goes up), and a later edit
     * is also later after a restore or a reinstall, where the meal's own version alone may have started again lower.
     */
    fun naturalVersion(
        updatedAt: Long,
        version: Int,
    ): Long = (updatedAt.coerceIn(0, MAX_STAMP) shl VERSION_BITS) or version.coerceIn(0, MAX_MEAL_VERSION).toLong()
}

/**
 * One nutrition record as it is written. A figure is what was eaten at that meal, exactly, or null: not known, or
 * known only in part. Null is never nought and nought is never null.
 */
data class HealthRecord(
    val clientRecordId: String,
    val version: Long,
    /** When it was eaten, epoch milliseconds, on a whole minute. The record ends here. */
    val endMillis: Long,
    /** The wall clock's offset from UTC where and when it was eaten; the record's start and end offset both. */
    val offsetSeconds: Int,
    val energyKcal: Exact? = null,
    val proteinG: Exact? = null,
    val carbohydrateG: Exact? = null,
    val fatG: Exact? = null,
    val fibreG: Exact? = null,
) {
    val startMillis: Long get() = endMillis - HealthContract.INTERVAL_MILLIS

    val figures: List<Exact?> get() = listOf(energyKcal, proteinG, carbohydrateG, fatG, fibreG)
}

/** A logged meal, as much of it as sharing reads: what one portion held, how many, when, and which change this is. */
data class SharedMeal(
    val id: String,
    val version: Int,
    val updatedAt: Long,
    val deleted: Boolean,
    val at: EatenAt,
    val portions: Exact,
    val snapshot: MealSnapshot,
)

/** Why a meal, as it is, has no record. */
enum class NoRecord {
    /** Deleted from the log (or undone). */
    DELETED,

    /** Nothing about it is complete and known. */
    NO_FIGURES,

    /** A figure is past what Health Connect takes. It is not cut down to fit. */
    OUT_OF_RANGE,

    /** Its time has not come (the clock was put back since it was logged). It waits. */
    NOT_YET,

    /** The row is not one the app could have written. */
    UNREADABLE,

    /** Its id is not a UUID, so there is no record id for it under the contract. The app never makes one. */
    BAD_ID,
}

/** What Health Connect should hold of a meal as it is now. */
sealed interface Wanted {
    /** This record, whose [HealthRecord.version] is the meal's own ([HealthContract.naturalVersion]). */
    data class Record(
        val record: HealthRecord,
    ) : Wanted

    data class Nothing(
        val why: NoRecord,
        /** For [NoRecord.NOT_YET]: when its time comes. */
        val until: Long = 0,
    ) : Wanted
}

object HealthMapper {
    /**
     * What is shared of one nutrient of [meal]: the portion's figure times the portions, exactly, when that figure is
     * complete and a real amount. A partial estimate, one with lines left out unagreed, a trace and nothing known are
     * all null: each would be a guess or a false nought in a field that has no way to say so.
     */
    fun shared(
        meal: SharedMeal,
        n: Nutrient,
    ): Exact? {
        val f = meal.snapshot[n]
        if (f.coverage != Coverage.COMPLETE || f.trace) return null
        return f.value?.let { it * meal.portions }
    }

    /** What Health Connect should hold of [meal] at [nowMillis]; [meal] null is a row that could not be read. */
    fun wanted(
        meal: SharedMeal?,
        nowMillis: Long,
    ): Wanted {
        if (meal == null) return Wanted.Nothing(NoRecord.UNREADABLE)
        val id = HealthContract.clientRecordId(meal.id) ?: return Wanted.Nothing(NoRecord.BAD_ID)
        if (meal.deleted) return Wanted.Nothing(NoRecord.DELETED)
        val record =
            HealthRecord(
                clientRecordId = id,
                version = HealthContract.naturalVersion(meal.updatedAt, meal.version),
                endMillis = meal.at.instant.toEpochMilli(),
                offsetSeconds = meal.at.offsetSeconds,
                energyKcal = shared(meal, Nutrient.ENERGY),
                proteinG = shared(meal, Nutrient.PROTEIN),
                carbohydrateG = shared(meal, Nutrient.CARBOHYDRATE),
                fatG = shared(meal, Nutrient.FAT),
                fibreG = shared(meal, Nutrient.FIBRE),
            )
        val known = record.figures.filterNotNull()
        return when {
            known.isEmpty() -> Wanted.Nothing(NoRecord.NO_FIGURES)
            known.any { it > HealthContract.MAX || it < Exact.ZERO } -> Wanted.Nothing(NoRecord.OUT_OF_RANGE)
            record.endMillis > nowMillis -> Wanted.Nothing(NoRecord.NOT_YET, until = record.endMillis)
            else -> Wanted.Record(record)
        }
    }
}
