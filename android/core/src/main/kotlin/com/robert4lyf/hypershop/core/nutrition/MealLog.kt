package com.robert4lyf.hypershop.core.nutrition

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/*
 * Stage 4B: what was eaten (docs/design/meal-log.md). Pure: what one logged meal holds and how a day of them adds up.
 * Nothing here reads a recipe, the list, the plan or the freezer; a snapshot is made once from an estimate and is then
 * only ever read.
 */

/** What a logged meal was: a saved recipe's portion, a portion out of the freezer, or something else by name. */
enum class MealKind { RECIPE, FROZEN, OTHER }

/** Where a logged portion's figures came from. */
enum class FigureSource {
    /** Worked out from the saved recipe as it stood when the meal was logged, or when the batch it is of was begun. */
    RECIPE,

    /** The freezer batch's own figures, taken when it was frozen. */
    BATCH,

    /** Typed by you. */
    TYPED,

    /** Nobody knows: nothing was worked out and nothing typed. */
    NONE,
}

/** Why a logged meal has no figures at all, where there is a reason to give. */
enum class NoFigures {
    /** The recipe doesn't say how many portions it makes, so nobody can say what one holds. */
    NO_PORTIONS,

    /** Frozen before batches were recorded: what that batch held was never written down. */
    OLD_BATCH,

    /** Not a saved recipe (a freezer line typed by hand, or a recipe since deleted). */
    NOT_A_RECIPE,
}

/**
 * One nutrient of one portion, as it was known when the meal was logged. [amount] is a plain decimal of at most four
 * places ([Exact.parseDecimal] reads it back), or null when nothing is known: never a nought standing in for that.
 * [coverage] is how much of the recipe the figure speaks for ([Coverage]); [trace] that all that is known of it is a
 * trace (then [amount] is "0", and it is shown as a trace).
 */
@Serializable
data class LoggedFigure(
    val amount: String? = null,
    val coverage: Coverage = Coverage.NONE,
    val trace: Boolean = false,
) {
    val value: Exact? get() = amount?.let(Exact::parseDecimal)

    fun problem(): String? =
        when {
            (amount == null) != (coverage == Coverage.NONE) -> "A figure that is both known and not"
            amount == null -> "A trace of nothing".takeIf { trace }
            amount.length > MAX_TEXT -> "A figure too long"
            value?.let { it <= MAX } != true -> "A figure that isn't one"
            trace && value?.isZero != true -> "A trace with an amount"
            else -> null
        }

    companion object {
        /** Past anything in one portion of anything: 100,000 kcal or grams. */
        val MAX = Exact.of(100_000)
        private const val MAX_TEXT = 16

        /** As a snapshot keeps it: four decimal places, and no more digits than that needs. */
        fun text(e: Exact): String = e.rounded(PLACES).stripTrailingZeros().toPlainString()

        private const val PLACES = 4
    }
}

/**
 * What one portion of a logged meal holds, frozen when it was logged (or, for a freezer batch, when it was frozen).
 * It is never worked out again: an edited recipe, a corrected ingredient, something remembered since, a new food table
 * or the recipe's deletion change nothing here. [figures] has every [Nutrient], each known or not.
 *
 * [calc] is the version of the rules a snapshot was made by. [recipe] and [reference] say which recipe text
 * ([RecipeIdentity.recipeHash]) and which food table it was; [portionsMade] how many portions the batch was divided by
 * and [portionsFrom] who said so. None of them is read back to compute anything: they are provenance.
 */
@Serializable
data class MealSnapshot(
    val calc: Int = CALC,
    val source: FigureSource,
    val figures: Map<Nutrient, LoggedFigure>,
    val unknown: NoFigures? = null,
    val recipe: String? = null,
    val reference: String? = null,
    val portionsMade: String? = null,
    val portionsFrom: PortionsFrom? = null,
    /** When the figures were worked out or typed, epoch milliseconds. */
    val takenAt: Long = 0,
) {
    operator fun get(n: Nutrient): LoggedFigure = figures[n] ?: LoggedFigure()

    /** Something is known of at least one nutrient. */
    val any: Boolean get() = figures.values.any { it.amount != null }

    /** The same figures from the same place, whenever they were taken. */
    fun same(o: MealSnapshot?): Boolean = o != null && copy(takenAt = 0) == o.copy(takenAt = 0)

    fun problem(): String? =
        when {
            calc !in 1..CALC -> "A version this app doesn't know"
            figures.keys != Nutrient.entries.toSet() -> "Not every nutrient"
            figures.values.firstNotNullOfOrNull { it.problem() } != null -> figures.values.firstNotNullOf { it.problem() }
            (source == FigureSource.NONE) == any -> "Figures from nowhere, or a source with none"
            source == FigureSource.TYPED && figures.values.any { it.amount != null && (it.coverage != Coverage.COMPLETE || it.trace) } ->
                "A typed figure that isn't whole"
            unknown != null && any -> "Unknown, with figures"
            (recipe?.length ?: 0) > MAX_HASH || (reference?.length ?: 0) > MAX_HASH -> "Provenance too long"
            portionsMade != null && Exact.parseDecimal(portionsMade)?.isPositive != true -> "Portions that aren't"
            takenAt < 0 -> "A time before time"
            else -> null
        }

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        /** The rules snapshots are made by now. Bumped when what a figure means changes; old snapshots stay as made. */
        const val CALC = 1
        const val MAX_JSON = 2_000
        private const val MAX_HASH = 100
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Nothing known of any nutrient. */
        fun unknown(
            why: NoFigures?,
            takenAt: Long = 0,
            recipe: String? = null,
            reference: String? = null,
        ) = MealSnapshot(
            source = FigureSource.NONE,
            figures = Nutrient.entries.associateWith { LoggedFigure() },
            unknown = why,
            recipe = recipe,
            reference = reference,
            takenAt = takenAt,
        )

        /**
         * One portion of [n] as it stands. With no portions said there is a batch and no portion: nothing is divided
         * by a guess, and the snapshot says nothing is known and why. A figure is kept with its [Coverage], so a
         * partial estimate stays marked partial for good.
         */
        fun of(
            n: RecipeNutrition,
            source: FigureSource,
            takenAt: Long,
        ): MealSnapshot {
            val per = n.perPortion ?: return unknown(NoFigures.NO_PORTIONS, takenAt, n.recipe, n.referenceVersion)
            val figures =
                Nutrient.entries.associateWith { nutrient ->
                    val t = per[nutrient]
                    when (val c = n.coverage(nutrient)) {
                        Coverage.NONE -> LoggedFigure()
                        else -> LoggedFigure(LoggedFigure.text(t.amount), c, trace = t.known == 0)
                    }
                }
            if (figures.values.none { it.amount != null }) return unknown(null, takenAt, n.recipe, n.referenceVersion)
            return MealSnapshot(
                source = source,
                figures = figures,
                recipe = n.recipe,
                reference = n.referenceVersion,
                portionsMade = n.portions?.let(LoggedFigure::text),
                portionsFrom = n.portionsFrom,
                takenAt = takenAt,
            )
        }

        /** What was typed for one portion: each nutrient a number, or left empty, which is not known and not nought. */
        fun typed(
            values: Map<Nutrient, Exact?>,
            takenAt: Long,
        ): MealSnapshot {
            val figures =
                Nutrient.entries.associateWith { n ->
                    values[n]?.let { LoggedFigure(LoggedFigure.text(it), Coverage.COMPLETE) } ?: LoggedFigure()
                }
            if (figures.values.none { it.amount != null }) return unknown(null, takenAt)
            return MealSnapshot(source = FigureSource.TYPED, figures = figures, takenAt = takenAt)
        }

        /** What is kept, read back; null when it isn't a snapshot or says something impossible. */
        fun decode(text: String?): MealSnapshot? {
            if (text.isNullOrBlank() || text.length > MAX_JSON) return null
            return runCatching { JSON.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.problem() == null }
        }
    }
}

/** What may be typed for one portion of something that is no recipe: at most this much, and never less than nought. */
object TypedFigures {
    val MAX_KCAL = Exact.of(10_000)
    val MAX_GRAMS = Exact.of(2_000)

    /** Empty is not known (null in the answer); a number in range is that number; anything else is null for the whole. */
    fun read(typed: Map<Nutrient, String>): Map<Nutrient, Exact?>? {
        val out = HashMap<Nutrient, Exact?>()
        for (n in Nutrient.entries) {
            val text = typed[n]?.trim().orEmpty()
            if (text.isEmpty()) {
                out[n] = null
                continue
            }
            val v = Exact.parseDecimal(text) ?: return null
            if (v > (if (n == Nutrient.ENERGY) MAX_KCAL else MAX_GRAMS)) return null
            out[n] = v
        }
        return out
    }
}

/**
 * How many portions were eaten: an exact fraction, more than none and at most [MAX], in parts no finer than a
 * hundredth. Typed as "1.25", "3/4" or "1 1/2"; kept as "5/4".
 */
object PortionCount {
    val HALF = Exact.of(1, 2)
    val QUICK = listOf(HALF, Exact.ONE, Exact.of(3, 2), Exact.of(2))
    val MAX = Exact.of(20)
    private const val MAX_DEN = 100L
    private val DECIMAL = Regex("""\d{1,2}(?:\.\d{1,2})?""")
    private val FRACTION = Regex("""(\d{1,3})\s*/\s*(\d{1,3})""")
    private val MIXED = Regex("""(\d{1,2})\s+(\d{1,3})\s*/\s*(\d{1,3})""")
    private val STORED = Regex("""(\d{1,4})(?:/(\d{1,3}))?""")

    fun valid(e: Exact): Boolean = e.isPositive && e <= MAX && e.den <= java.math.BigInteger.valueOf(MAX_DEN)

    /** What was typed, exactly, or null: never the nearest thing to it. */
    fun parse(typed: String): Exact? = read(typed)?.takeIf(::valid)

    /** What was typed as a number of portions of any size, nought included: "1.25", "3/4", "1 1/2"; or null. */
    internal fun read(typed: String): Exact? {
        val t = typed.trim()
        return when {
            DECIMAL.matches(t) -> Exact.parseDecimal(t)
            else ->
                FRACTION.matchEntire(t)?.let { m -> over(m.groupValues[1], m.groupValues[2]) }
                    ?: MIXED.matchEntire(t)?.let { m ->
                        over(m.groupValues[2], m.groupValues[3])?.let { Exact.of(m.groupValues[1].toLong()) + it }
                    }
        }
    }

    private fun over(
        num: String,
        den: String,
    ): Exact? = den.toLong().takeIf { it > 0 }?.let { Exact.of(num.toLong(), it) }

    fun encode(e: Exact): String = e.toString()

    /** What is kept, read back: "3/2" or "2", in lowest terms and in range, or null. */
    fun decode(stored: String?): Exact? {
        val m = stored?.let { STORED.matchEntire(it) } ?: return null
        val e = over(m.groupValues[1], m.groupValues[2].ifEmpty { "1" }) ?: return null
        return e.takeIf { valid(it) && encode(it) == stored }
    }

    /** "½", "1", "1½", "0.75", "1 1/3". */
    fun label(e: Exact): String {
        val whole = e.num / e.den
        val rest = e - Exact.of(whole.toLong())
        return if (rest == HALF) (if (whole.signum() == 0) "½" else "$whole½") else typed(e)
    }

    /** As it would be typed, and as [parse] reads back: "1.5", "0.75", "1 1/3". */
    fun typed(e: Exact): String {
        val whole = e.num / e.den
        val rest = e - Exact.of(whole.toLong())
        return when {
            rest.isZero -> "$whole"
            else ->
                e.decimalText()?.takeIf { it.substringAfter('.', "").length <= 2 }
                    ?: listOfNotNull(whole.takeIf { it.signum() > 0 }, rest).joinToString(" ")
        }
    }

    /** "1 portion", "½ portion", "1½ portions". */
    fun portions(e: Exact): String = "${label(e)} ${if (e <= Exact.ONE) "portion" else "portions"}"
}

/**
 * When a meal was eaten, as the clock on the wall said where it was eaten: the local day ([day], an epoch day), the
 * minute of that day, the zone, and the zone's offset from UTC at that moment. The day it is logged under is [day],
 * for good: a phone carried to another zone, or a zone whose rules change, moves no meal to another day. The moment
 * itself ([instant]) follows from these and is not kept beside them, so the two cannot disagree.
 */
data class EatenAt(
    val day: Long,
    val minute: Int,
    val offsetSeconds: Int,
    val zone: String,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
    val time: LocalTime get() = LocalTime.ofSecondOfDay(minute * 60L)
    val instant: Instant get() = LocalDateTime.of(date, time).toInstant(ZoneOffset.ofTotalSeconds(offsetSeconds))

    fun problem(): String? =
        when {
            day !in 0..MAX_DAY -> "A day that isn't one"
            minute !in 0 until MINUTES_A_DAY -> "A time that isn't one"
            offsetSeconds !in -MAX_OFFSET..MAX_OFFSET -> "An offset that isn't one"
            !ZONE.matches(zone) -> "A zone that isn't one"
            else -> null
        }

    companion object {
        const val MINUTES_A_DAY = 24 * 60

        /** Some way past any day a phone will show. */
        const val MAX_DAY = 100_000L
        private const val MAX_OFFSET = 18 * 60 * 60
        private val ZONE = Regex("""[A-Za-z0-9_+\-/:]{1,64}""")

        /**
         * [time] on [date] in [zone], to the minute. A time the clocks skipped (01:30 on the night they go forward) is
         * the time they showed instead, an hour on; one they showed twice (the night they go back) is the first of the
         * two. Both are java.time's own rules.
         */
        fun of(
            date: LocalDate,
            time: LocalTime,
            zone: ZoneId,
        ): EatenAt = of(ZonedDateTime.of(date, time.truncatedTo(ChronoUnit.MINUTES), zone))

        /** The moment [epochMillis] as [zone]'s clocks showed it, to the minute. */
        fun at(
            epochMillis: Long,
            zone: ZoneId,
        ): EatenAt = of(Instant.ofEpochMilli(epochMillis).atZone(zone).truncatedTo(ChronoUnit.MINUTES))

        private fun of(z: ZonedDateTime) =
            EatenAt(z.toLocalDate().toEpochDay(), z.toLocalTime().toSecondOfDay() / 60, z.offset.totalSeconds, z.zone.id)
    }
}

/** One logged meal, as a day's sum needs it: what a portion held and how many were eaten. */
data class LoggedPortions(
    val snapshot: MealSnapshot,
    val portions: Exact,
) {
    /** What was eaten of [n]: one portion's figure times the portions, exactly; null when nothing is known of it. */
    fun amount(n: Nutrient): Exact? = snapshot[n].value?.let { it * portions }
}

/**
 * One nutrient over a day's logged meals. [amount] is the sum of what is known and of nothing else: [unknown] meals
 * have no figure in it and [partial] ones a figure that is short, so with either it is a sum of what was logged and
 * known, and not the day's intake. It never says a day is complete: nobody has said every meal was logged.
 */
data class DayFigure(
    val amount: Exact,
    /** Meals with a figure in [amount]. */
    val known: Int,
    /** Of those, meals whose figure was a partial estimate or one with lines left out unagreed. */
    val partial: Int,
    /** Meals with no figure for it at all. */
    val unknown: Int,
    /** Of [known], meals where all that is known of it is a trace. */
    val traces: Int,
) {
    /** No meal has a figure: there is nothing to show, and nought would be a lie. */
    val notKnown: Boolean get() = known == 0

    /** Every figure there is is only a trace. */
    val traceOnly: Boolean get() = known > 0 && traces == known

    /** Something logged is missing from it or short in it. */
    val incomplete: Boolean get() = partial > 0 || unknown > 0
}

object DayLog {
    /** Each nutrient over [meals]. With no meals there is nothing to total: the caller says "nothing logged", never 0. */
    fun totals(meals: List<LoggedPortions>): Map<Nutrient, DayFigure> =
        Nutrient.entries.associateWith { n ->
            var amount = Exact.ZERO
            var known = 0
            var partial = 0
            var unknown = 0
            var traces = 0
            for (m in meals) {
                val f = m.snapshot[n]
                val eaten = m.amount(n)
                if (eaten == null) {
                    unknown++
                    continue
                }
                amount += eaten
                known++
                if (f.coverage != Coverage.COMPLETE) partial++
                if (f.trace) traces++
            }
            DayFigure(amount, known, partial, unknown, traces)
        }
}
