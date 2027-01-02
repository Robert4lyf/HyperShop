package com.robert4lyf.hypershop.core.nutrition

import java.math.BigInteger

/*
 * Stage 4F: one cooking of a saved recipe (docs/design/meal-log.md, "Batches"). Pure: how many portions it made, how
 * many are left, and what one of them holds. A recipe can be cooked again for ever; a batch is eaten once.
 */

/**
 * The [number]th batch of a saved recipe that was said to have been cooked. [made] is what it made and never changes.
 * [eaten] is what the meals logged from it come to, and [left] is [made] less those and less what went another way
 * (frozen, given away): worked out each time, never kept. [snapshot] is what one portion holds, as the recipe stood
 * when the batch was begun.
 */
data class CookedBatch(
    val id: String,
    val libraryKey: String,
    val number: Int,
    val made: Exact,
    val eaten: Exact,
    val left: Exact,
    val snapshot: MealSnapshot,
    val startedAt: Long,
) {
    /** The most that could be left of it: all that was not logged as eaten. */
    val most: Exact get() = maxOf(made - eaten, Exact.ZERO)
}

/** What a new batch is begun with: what it [made], and how much of that is [left] now, before anything more is logged. */
data class NewBatch(
    val made: Exact,
    val left: Exact = made,
) {
    val sound: Boolean get() = BatchPortions.valid(made) && left >= Exact.ZERO && left <= made
}

/** The numbers of a batch: portions made, left and gone, each an exact fraction. */
object BatchPortions {
    /** As many as a recipe is ever written for, or one thing frozen on one day. */
    val MAX = Exact.of(99)
    private val MAX_DEN = BigInteger.valueOf(100)
    private val STORED = Regex("""(\d{1,18})(?:/(\d{1,18}))?""")

    /** What a batch can have made: more than nothing, in parts no finer than a hundredth. */
    fun valid(made: Exact): Boolean = made.isPositive && made <= MAX && made.den <= MAX_DEN

    /** What was typed as made, exactly, or null. */
    fun made(typed: String): Exact? = PortionCount.read(typed)?.takeIf(::valid)

    /** What was typed as left of [made], which may be none of it; null when it is not a number, or is more. */
    fun left(
        typed: String,
        made: Exact,
    ): Exact? = PortionCount.read(typed)?.takeIf { it >= Exact.ZERO && it <= made && it.den <= MAX_DEN }

    /** As it is kept: "3/2", "0"; null for a fraction too fine to keep. */
    fun encode(e: Exact): String? = e.toString().takeIf { decode(it) == e }

    /** What is kept, read back: in lowest terms and not below nothing, or null. */
    fun decode(stored: String?): Exact? {
        val m = stored?.let { STORED.matchEntire(it) } ?: return null
        val den = m.groupValues[2].ifEmpty { "1" }.toLong().takeIf { it > 0 } ?: return null
        return Exact.of(m.groupValues[1].toLong(), den).takeIf { it.toString() == stored }
    }

    /**
     * How many portions to offer as made, or null to ask: what the recipe makes ([portions], as said for its nutrition
     * or by the recipe), scaled when it is cooked for [cookingFor] and written for [written]. Only where the field
     * starts: what it then says when "Log" is tapped is what was made.
     */
    fun offer(
        portions: Exact?,
        written: Int?,
        cookingFor: Int?,
    ): Exact? {
        if (portions == null) return null
        val scaled =
            if (written != null && written > 0 && cookingFor != null && cookingFor > 0) {
                portions * Exact.of(cookingFor.toLong(), written.toLong())
            } else {
                portions
            }
        return scaled.takeIf(::valid) ?: portions.takeIf(::valid)
    }

    /** The whole portions in [left]: what can be put in the freezer. */
    fun whole(left: Exact): Int = (left.num / left.den).toInt()

    /** "3 of 4 left", "½ of 4 left", "0 of 4 left". */
    fun label(b: CookedBatch): String = "${PortionCount.label(b.left)} of ${PortionCount.label(b.made)} left"
}
