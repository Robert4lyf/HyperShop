package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.UnitLocale

/** Why a line is in the estimate with a caveat. None of these stops it being counted. */
enum class Caveat {
    /** "2-3 tbsp": counted at half way. */
    RANGE,

    /** Millilitres turned into grams by CoFID's specific gravity of this food. */
    DENSITY,

    /** So many of it, or a cup or spoon of it, weighed by a typical portion of this food (USDA FoodData Central). */
    PORTION,

    /** A tin's weight turned into what is left drained, by CoFID's edible proportion. */
    DRAINED,

    /** Whole things weighed as they come, turned into what is eaten by CoFID's edible proportion. */
    EDIBLE_PART,

    /** Weighed with its bone, skin or core, against figures for it weighed so. */
    WITH_WASTE,

    /** The recipe's reader said it had guessed the amount. */
    AMOUNT_GUESSED,

    /** The food, the weight, or both are yours. */
    CORRECTED,

    /** From a label you typed, not from the table. */
    LABEL,

    /** The food is one you asked to be remembered for a line that says this ([UsualEntry]). */
    USUAL_FOOD,

    /** Weighed by what you said one of it usually weighs: yours, and not measured for this recipe. */
    USUAL_WEIGHT,
}

/**
 * Why a line is not in the sum. Two of these are settled: you said it isn't eaten, or it holds nothing to count. The
 * rest are left out by the app, for a reason it gives, and stay "left out, not confirmed" until you say that is right:
 * an estimate with one of those in it is not called complete.
 */
enum class Skip(
    val settled: Boolean,
) {
    /** You said it isn't eaten. */
    EXCLUDED(true),

    /** Salt, water: every figure a measured nought, so however much, it adds nothing. */
    NOTHING_IN_IT(true),
    OPTIONAL(false),

    /** "To serve", with no amount. */
    TO_SERVE(false),

    /** A herb, a spice, garlic, with nothing to say what it weighs. */
    SEASONING(false),

    /** A pinch or a dash of anything: too little to weigh. */
    A_PINCH(false),
}

/** Why a line is a gap: until it is answered the estimate is short by it, and says so. */
enum class Gap {
    /** Not a food the table has under that name. */
    UNKNOWN_FOOD,

    /** One of several, and the line doesn't say which: dried or tinned, whole or skimmed. */
    WHICH_FOOD,
    NO_AMOUNT,

    /** So many of it, or spoons of it, and nothing measured says what that weighs. */
    NEEDS_WEIGHT,

    /** Weighed with bone, skin or peel, with no figures for it weighed so. */
    NEEDS_EDIBLE_WEIGHT,

    /** "Butter or oil", "3 tbsp of this or 1 tsp of that": one of two, and nobody has said which. Never both, never a guess. */
    ALTERNATIVE,

    /** The recipe's reader was not sure of the line. */
    CHECK,
}

/** What one line adds of one nutrient. */
sealed interface Share {
    data class Known(
        val amount: Exact,
    ) : Share

    data object Trace : Share

    /** Counted, and its food has no figure for this: the total of this nutrient is short by it. */
    data object Unknown : Share
}

sealed interface Outcome {
    data class Counted(
        /** The table's food, or null for a label. */
        val food: Food?,
        /** Grams of the edible part, or null for a label given per portion. */
        val grams: Exact?,
        val shares: Map<Nutrient, Share>,
        val caveats: Set<Caveat>,
        /** The typical weight it was counted by, when it was ([Caveat.PORTION]). */
        val portion: Portion? = null,
    ) : Outcome

    data class NotCounted(
        val why: Skip,
        /** Settled by what it is, or because you said the lines left out of this recipe are rightly left out. */
        val settled: Boolean = why.settled,
    ) : Outcome

    data class Unresolved(
        val why: Gap,
        /** What it might be, to choose from. */
        val candidates: List<Food> = emptyList(),
        /** The food it is, when that much is known and it is the amount that isn't. */
        val food: Food? = null,
        /** The sides of an "A or B" line, to choose one of ([Gap.ALTERNATIVE]); empty when the line can't be read as sides. */
        val choices: List<LineOption> = emptyList(),
    ) : Outcome
}

data class LineNutrition(
    val index: Int,
    val line: ParsedIngredient,
    val key: LineKey,
    /** What you said about it, when that still applies. */
    val edit: LineEdit?,
    val outcome: Outcome,
    /** What of it could be remembered for other recipes, and what remembered was used for it. */
    val memory: LineMemory = LineMemory.NONE,
    /** The sides of the line, when it is "A or B"; and the one you chose, which is what [outcome] is of. */
    val options: List<LineOption> = emptyList(),
    val option: LineOption? = null,
    /**
     * What the recipe itself says this weighs, of the side you chose where there is a choice: what a label's figures per
     * 100 g go by when you give no weight. Null when it gives none, or when which side it is hasn't been said.
     */
    val writtenGrams: Exact? = null,
    /** The weight on the line is a tin's, and the tin is drained: what is left of it is what a label's figures go by. */
    val tinDrained: Boolean = false,
) {
    /**
     * You chose a side this line no longer has (another reading of it, another table). Nothing that was said with that
     * choice is used: it was of that side, and the line is asked again.
     */
    val choiceGone: Boolean get() = edit?.option != null && !edit.excluded && option == null
}

/** One nutrient over the counted lines. */
data class NutrientTotal(
    val amount: Exact,
    /** Counted lines with no figure for it: [amount] is short by them. */
    val unknown: Int,
    val traces: Int,
    /** Counted lines with a number for it. With none of these and no trace, nothing is known of it at all. */
    val known: Int = 0,
) {
    operator fun div(by: Exact) = copy(amount = amount / by)

    operator fun times(by: Exact) = copy(amount = amount * by)
}

data class Totals(
    val by: Map<Nutrient, NutrientTotal>,
) {
    operator fun get(n: Nutrient): NutrientTotal = by.getValue(n)

    operator fun div(portions: Exact) = copy(by = by.mapValues { it.value / portions })

    operator fun times(factor: Exact) = copy(by = by.mapValues { it.value * factor })
}

/** How much of a nutrient the estimate can speak for. */
enum class Coverage {
    /** No counted line has a figure for it: there is nothing to show, and nought would be a lie. */
    NONE,

    /** Some of it is known, and a line still to review or a food with no figure is not in it. */
    PARTIAL,

    /** Every line is answered; some were left out by the app and nobody has said that is right. */
    SO_FAR,

    /** Everything is counted, settled, or left out with your agreement. */
    COMPLETE,
}

/** Where the number of portions came from. */
enum class PortionsFrom {
    /** You said how many it makes. */
    CONFIRMED,

    /** What the recipe says it serves. */
    RECIPE,

    /** Nobody has said: there is a batch, and no portion. */
    UNKNOWN,
}

/**
 * An estimate of a saved recipe's nutrition, from the recipe as written and the food table. An estimate: of what the
 * ingredients hold, by a table of typical foods; nothing was measured, and cooking changes nothing here.
 */
data class RecipeNutrition(
    val lines: List<LineNutrition>,
    /** The whole recipe as written, over the lines that are counted. */
    val batch: Totals,
    val portions: Exact?,
    val portionsFrom: PortionsFrom,
    /** [RecipeIdentity.recipeHash]: what a confirmed number of portions is tied to. */
    val recipe: String,
    val referenceVersion: String,
    /** Corrections kept for lines the recipe no longer has as they were: not used. */
    val staleEdits: Int,
    /** You said the lines left out of this recipe, exactly these, are rightly left out. */
    val omittedConfirmed: Boolean = false,
    /**
     * What agreeing to the lines left out now would be an agreement to ([RecipeIdentity.omittedHash]); null with none
     * left out. An agreement kept is only one while it says this.
     */
    val omittedToken: String? = null,
    /**
     * What was remembered for every recipe when this was worked out: what a screen that shows this has seen of it, and so
     * what it may expect to find when it asks for one of them to be replaced.
     */
    val remembered: Usual = Usual.NONE,
) {
    val counted: List<LineNutrition> get() = lines.filter { it.outcome is Outcome.Counted }
    val toReview: List<LineNutrition> get() = lines.filter { it.outcome is Outcome.Unresolved }
    val notCounted: List<LineNutrition> get() = lines.filter { it.outcome is Outcome.NotCounted }

    /** Left out by the app and not confirmed by you: listed, and in the way of calling the estimate complete. */
    val omitted: List<LineNutrition> get() = lines.filter { (it.outcome as? Outcome.NotCounted)?.settled == false }

    /** Batch over portions, exactly; null while nobody has said how many portions. */
    val perPortion: Totals? get() = portions?.let { batch / it }

    fun coverage(n: Nutrient): Coverage {
        val t = batch[n]
        return when {
            t.known + t.traces == 0 -> Coverage.NONE
            toReview.isNotEmpty() || t.unknown > 0 -> Coverage.PARTIAL
            omitted.isNotEmpty() -> Coverage.SO_FAR
            else -> Coverage.COMPLETE
        }
    }

    /** Every ingredient is in the figure for [n], settled, or left out with your agreement. */
    fun complete(n: Nutrient): Boolean = coverage(n) == Coverage.COMPLETE

    /** Counted lines whose amount is a reading of the recipe rather than a weight in it. */
    val estimatedAmounts: Int
        get() = counted.count { l -> (l.outcome as Outcome.Counted).caveats.any { it in AMOUNT_CAVEATS } }

    private companion object {
        val AMOUNT_CAVEATS =
            setOf(
                Caveat.RANGE,
                Caveat.DENSITY,
                Caveat.PORTION,
                Caveat.DRAINED,
                Caveat.EDIBLE_PART,
                Caveat.AMOUNT_GUESSED,
                Caveat.USUAL_WEIGHT,
            )
    }
}

/**
 * Works a saved recipe's nutrition out: each line read for its food and its weight ([LineReader]), your corrections
 * laid over that, the figures added up exactly, and the batch divided by the portions it makes.
 *
 * It is given the recipe as saved ([ParsedIngredient]s, the locale they were read in, what it says it serves), what
 * you said about it, and what you asked to be remembered for every recipe ([Usual]), and nothing else. The shopping
 * list is not an input: what was at home, what was bought, what a trip ticked and how many it was put on the list for
 * cannot change a number here.
 *
 * In order: a weight in the recipe, then what you said about this recipe's line, then what you asked to be remembered
 * for a line that says exactly this, then the table's own reading and its typical weights. What is remembered fills
 * in where the reader has no answer or only a typical one; it never overrules the recipe or a correction of yours.
 */
class NutritionCalculator(
    private val ref: NutritionReference = NutritionReferenceLoader.default,
) {
    private val reader = LineReader(ref)
    private val optionReader = OptionReader(reader)

    fun estimate(
        lines: List<ParsedIngredient>,
        locale: UnitLocale,
        /** What the recipe says it serves ([servingsOriginal]); null when it doesn't. There is no default. */
        servings: Int?,
        edits: NutritionEdits = NutritionEdits.NONE,
        /** What you asked to be remembered for other recipes. Nothing, unless it is given. */
        usual: Usual = Usual.NONE,
    ): RecipeNutrition {
        val keys = RecipeIdentity.keys(lines, locale)
        // Only what was said about a line that still says the same, among as many like it as there were.
        val valid = edits.lines.filter { it.problem() == null }
        val byKey = valid.associateBy { it.key }
        val recipe = RecipeIdentity.recipeHash(lines, locale)
        // One line of the recipe read as several ingredients ("salt and pepper"): its words are not one ingredient's to split.
        val shared = lines.mapNotNull { it.sourceLine }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val read =
            lines.mapIndexed { i, p ->
                val e = byKey[keys[i]]
                val r = line(p, locale, e, usual, alone = p.sourceLine !in shared)
                LineNutrition(i, p, keys[i], e, r.outcome, r.memory, r.options, r.option, r.writtenGrams, r.tinDrained)
            }
        // An agreement is to the list that was shown: these lines, for these reasons, by this table. Anything else
        // left out since (a correction taken back, a table that reads a line another way) was never agreed to.
        val left = read.mapNotNull { l -> (l.outcome as? Outcome.NotCounted)?.takeIf { !it.settled }?.let { l.key to it.why.name } }
        val token = if (left.isEmpty()) null else RecipeIdentity.omittedHash(recipe, ref.version, left)
        val omittedOk = token != null && edits.agreed == token
        val out =
            read.map {
                    l ->
                (l.outcome as? Outcome.NotCounted)?.takeIf { omittedOk }?.let { l.copy(outcome = it.copy(settled = true)) } ?: l
            }
        val confirmed = edits.portions?.takeIf { it.recipe == recipe }?.value
        val said = servings?.takeIf { it in 1..MAX_SERVINGS }?.let { Exact.of(it.toLong()) }
        return RecipeNutrition(
            lines = out,
            batch = totals(out),
            portions = confirmed ?: said,
            portionsFrom =
                when {
                    confirmed != null -> PortionsFrom.CONFIRMED
                    said != null -> PortionsFrom.RECIPE
                    else -> PortionsFrom.UNKNOWN
                },
            recipe = recipe,
            referenceVersion = ref.version,
            staleEdits = edits.lines.size - out.count { it.edit != null },
            omittedConfirmed = omittedOk,
            omittedToken = token,
            remembered = usual,
        )
    }

    /**
     * Whether [entry] is something [l] lets be remembered, [l] being the line with the correction that is being saved
     * laid over it: exactly the entry this line makes for the food you chose or the weight you gave, and no other. So
     * nothing is remembered of a line that is left out, not eaten, from a label, in doubt, a range, or that gives its
     * own weight; and nothing under a scope the line does not have.
     */
    fun mayRemember(
        l: LineNutrition,
        entry: UsualEntry,
    ): Boolean =
        when (entry.kind) {
            UsualKind.FOOD ->
                l.edit?.food == entry.food &&
                    l.memory.food?.let { scope -> ref.food(entry.food)?.let { UsualEntry.food(scope, it) } } == entry
            UsualKind.WEIGHT -> {
                val food = (l.outcome as? Outcome.Counted)?.food
                food != null && l.edit?.grams != null &&
                    l.memory.weight?.let { scope -> UsualEntry.weight(scope, food, entry.grams.orEmpty()) } == entry
            }
        }

    private fun totals(lines: List<LineNutrition>): Totals {
        val counted = lines.mapNotNull { it.outcome as? Outcome.Counted }
        return Totals(
            Nutrient.entries.associateWith { n ->
                val shares = counted.map { it.shares.getValue(n) }
                NutrientTotal(
                    amount = shares.filterIsInstance<Share.Known>().map { it.amount }.sum(),
                    unknown = shares.count { it is Share.Unknown },
                    traces = shares.count { it is Share.Trace },
                    known = shares.count { it is Share.Known },
                )
            },
        )
    }

    /**
     * What may be remembered of [p] as a food choice: only where this reader has no food for it, or several. Never of
     * a line that is optional, "to serve", a pinch or "A or B": those are decisions about one recipe.
     */
    private fun foodScope(
        p: ParsedIngredient,
        locale: UnitLocale,
        read: FoodMatch,
    ): FoodScope? {
        // Weighed with its bone or peel: a food chosen by name would have that weight counted as meat.
        if (oneRecipeOnly(p) || reader.withWaste(p)) return null
        val open =
            when (read) {
                FoodMatch.None -> true
                is FoodMatch.Choice -> !seasoning(read)
                else -> false
            }
        if (!open) return null
        return reader.said(p, locale)?.let { FoodScope(it, doubt = p.check) }
    }

    /**
     * What may be remembered of [p] as the weight of one: so many of a thing (not tins, jars or packets), or cups or
     * spoons of it, where the recipe gives no weight. Never of a line weighed with its bone or peel.
     */
    private fun weightScope(
        p: ParsedIngredient,
        locale: UnitLocale,
        amount: Amount,
        size: String?,
    ): WeightScope? {
        if (oneRecipeOnly(p)) return null
        val (measure, count, range) =
            when (amount) {
                is Amount.Count -> Triple(amount.unit?.serial ?: UsualEntry.EACH, amount.n, amount.range)
                is Amount.Millilitres -> {
                    val unit = SAME_MEASURE[amount.measure] ?: return null
                    Triple(unit.serial, amount.ml / Exact.of(unit.baseFactor(locale)!!), amount.range)
                }
                else -> return null
            }
        if (measure !in UsualEntry.MEASURES || !count.isPositive) return null
        if (reader.withWaste(p)) return null
        // So many halves or pieces are not so many whole ones, and the line's count is of the parts.
        if (measure !in UsualEntry.VOLUMES && reader.countsParts(p)) return null
        val said = reader.said(p, locale) ?: return null
        return WeightScope(
            said = said,
            measure = measure,
            size = size.orEmpty(),
            prep = if (measure in UsualEntry.VOLUMES) reader.prep(p) else emptyList(),
            count = count,
            doubt = p.check || reader.saysAWeight(p) || reader.saysAnotherAmount(p),
            uncertain = range || p.estimated,
        )
    }

    /**
     * A tin whose size the recipe gives, of a food nothing says the drained part of: what you read off its label may be
     * remembered for that food and that size of tin ([UsualEntry.tin]). Not where the line says its drained weight, and
     * not where the food table has its own proportion: there is nothing to ask there.
     */
    private fun tinScope(
        p: ParsedIngredient,
        locale: UnitLocale,
        amount: Amount,
        food: Food,
    ): WeightScope? {
        if (oneRecipeOnly(p) || p.check || p.unit != QtyUnit.TIN || amount !is Amount.Grams) return null
        if (amount.range || amount.drained || !UsualEntry.tinned(food)) return null
        val n = p.quantity?.let { Exact.of(it) }?.takeIf { it.isPositive } ?: return null
        val size = (amount.grams / n).decimalText() ?: return null
        return WeightScope(
            said = Said(if (locale == UnitLocale.US) UsualEntry.US else UsualEntry.METRIC, UsualEntry.tinName(food), emptyList()),
            measure = UsualEntry.TIN,
            size = "",
            prep = emptyList(),
            count = n,
            doubt = false,
            uncertain = p.estimated,
            tin = size,
        )
    }

    /** Optional, a pinch, "A or B": what is said of such a line is said of this recipe and no other. */
    private fun oneRecipeOnly(p: ParsedIngredient) = p.optional || p.unit == QtyUnit.PINCH || p.unit == QtyUnit.DASH || alternative(p)

    private class Read(
        val outcome: Outcome,
        val memory: LineMemory = LineMemory.NONE,
        val options: List<LineOption> = emptyList(),
        val option: LineOption? = null,
        val writtenGrams: Exact? = null,
        val tinDrained: Boolean = false,
    )

    /**
     * One line, with the choice an "A or B" line gives taken first. Whatever you said of a side you chose (a food, a
     * weight, a label, "count it") is of that side alone: its own amount, its own food. With none chosen the line is a
     * question, unless either side comes to the very same thing. The sides are never added up, the first is never taken
     * for being first, and a choice the line no longer has takes nothing with it to another side.
     */
    private fun line(
        p: ParsedIngredient,
        locale: UnitLocale,
        edit: LineEdit?,
        usual: Usual,
        alone: Boolean,
    ): Read {
        val read = if (alone) optionReader.options(p) else emptyList()
        val sides = read.takeIf { it.size > 1 }.orEmpty()

        fun ask() = Read(Outcome.Unresolved(Gap.ALTERNATIVE, choices = sides), options = sides)

        if (edit?.excluded == true) return Read(Outcome.NotCounted(Skip.EXCLUDED), options = sides)
        if (edit?.option != null) {
            val chosen = sides.firstOrNull { it.text == edit.option } ?: return ask()
            val side = chosen.line.copy(optional = p.optional)
            val outcome =
                when {
                    edit.label != null -> labelled(side, locale, edit, edit.label)
                    // "To serve" is said of the line; the side may not have the words.
                    !edit.answers && p.garnish && side.quantity == null -> Outcome.NotCounted(Skip.TO_SERVE)
                    else -> one(side, locale, edit, Usual.NONE, chosen = true).first
                }
            return Read(
                outcome,
                options = sides,
                option = chosen,
                writtenGrams = writtenGrams(side, locale),
                tinDrained = tinDrained(side, locale),
            )
        }
        if (sides.isEmpty()) {
            // "A or another like it": the one thing the recipe names, read by itself; of this recipe only.
            val only = read.singleOrNull() ?: return whole(p, locale, edit, usual)
            val one = whole(only.line.copy(optional = p.optional), locale, edit, Usual.NONE)
            return Read(one.outcome, writtenGrams = one.writtenGrams, tinDrained = one.tinDrained)
        }
        // A choice that changes nothing is no choice: the same food and weight either way ("fresh or frozen peas").
        val each = sides.map { one(it.line.copy(optional = false), locale, null, Usual.NONE, chosen = false).first }
        val counted = each.map { o -> (o as? Outcome.Counted)?.let { it.food?.id to it.grams } }
        if (null !in counted && counted.distinct().size == 1) {
            val same = whole(sides.first().line.copy(optional = p.optional), locale, edit, Usual.NONE)
            return Read(same.outcome, writtenGrams = same.writtenGrams, tinDrained = same.tinDrained)
        }
        // Said before there was a choice to make. It stands where it doesn't turn on which side was meant: the weight is
        // given, or is the same for both. Where the weight would be the first side's for being first, it is asked.
        val sameWeight = sides.map { reader.amount(it.line, locale) to reader.size(it.line) }.distinct().size == 1
        if (edit?.label != null) {
            val needsNone = edit.label.per == LabelBasis.PER_PORTION || edit.grams != null
            // The same tin on the outside is not the same weight eaten, where one side is drained and the other isn't.
            val sameEaten = sides.map { writtenGrams(it.line, locale) }.distinct().singleOrNull() != null
            return if (needsNone || sameEaten) Read(labelled(sides.first().line, locale, edit, edit.label), options = sides) else ask()
        }
        if (edit?.food != null || edit?.grams != null) {
            return if (edit.grams != null || sameWeight) Read(one(p, locale, edit, usual, chosen = false).first, options = sides) else ask()
        }
        if (edit?.include != true) {
            if (p.optional) return Read(Outcome.NotCounted(Skip.OPTIONAL), options = sides)
            if (p.garnish && p.quantity == null) return Read(Outcome.NotCounted(Skip.TO_SERVE), options = sides)
            // Seasonings either way, and none weighed by the recipe: not worth a question. Left out, listed as a choice
            // nobody made, and never counted as the first of them.
            if (sides.all { seasoning(reader.match(it.line)) && reader.amount(it.line, locale) !is Amount.Grams }) {
                return Read(Outcome.NotCounted(Skip.SEASONING), options = sides)
            }
        }
        if (each.all { (it as? Outcome.NotCounted)?.why == Skip.NOTHING_IN_IT }) return Read(each.first())
        return ask()
    }

    /** A line that is one thing, with what you said of it. */
    private fun whole(
        p: ParsedIngredient,
        locale: UnitLocale,
        edit: LineEdit?,
        usual: Usual,
    ): Read {
        val written = writtenGrams(p, locale)
        val tin = tinDrained(p, locale)
        edit?.label?.let { return Read(labelled(p, locale, edit, it), writtenGrams = written, tinDrained = tin) }
        return one(p, locale, edit, usual, chosen = false).let { Read(it.first, it.second, writtenGrams = written, tinDrained = tin) }
    }

    /**
     * Grams the recipe itself gives for what is eaten of [p], as a label's figures per 100 g go by them. Not the weight of
     * whole things with their waste; and not a tin's, unless the table knows the food for one eaten with all that is in
     * the tin (chopped tomatoes): drained, or of a food nobody knows, the tin is more than was eaten, by who knows how much.
     */
    private fun writtenGrams(
        p: ParsedIngredient,
        locale: UnitLocale,
    ): Exact? {
        val amount = (reader.amount(p, locale) as? Amount.Grams)?.takeIf { !it.asBought } ?: return null
        if (amount.drained) return amount.grams
        if (tinDrained(p, locale) || (reader.weighedInTheTin(p) && reader.match(p) !is FoodMatch.One)) return null
        return amount.grams
    }

    /** The weight on [p] is a tin's or a jar's, and that is drained: the line says so, or the food's figures are for it so. */
    private fun tinDrained(
        p: ParsedIngredient,
        locale: UnitLocale,
    ): Boolean {
        val amount = reader.amount(p, locale) as? Amount.Grams ?: return false
        if (amount.drained) return false
        if (reader.saysDrained(p)) return true
        if (p.unit != QtyUnit.JAR && !reader.weighedInTheTin(p)) return false
        val may =
            when (val match = reader.match(p)) {
                is FoodMatch.One -> listOf(match.food)
                else -> candidates(match)
            }
        return may.any { it.state == FoodState.CANNED_DRAINED }
    }

    private fun one(
        p: ParsedIngredient,
        locale: UnitLocale,
        edit: LineEdit?,
        usual: Usual,
        /** [p] is the side of an "A or B" line that you chose: yours, and of this recipe only. */
        chosen: Boolean,
    ): Pair<Outcome, LineMemory> {
        val asked = edit?.answers == true
        if (!asked) {
            if (p.optional) return Outcome.NotCounted(Skip.OPTIONAL) to LineMemory.NONE
            if (p.garnish && p.quantity == null) return Outcome.NotCounted(Skip.TO_SERVE) to LineMemory.NONE
        }
        val read = reader.match(p)
        val written = reader.amount(p, locale)
        val size = reader.size(p)
        // What you asked to be remembered for a line that says this, if its food is still the food it was.
        val foodScope = foodScope(p, locale, read)
        val knownFood = foodScope?.let { usual.food(it.said) }?.takeIf { e -> ref.food(e.food)?.let(e::isOf) == true && edit?.food == null }
        val usedFood = knownFood?.takeIf { !foodScope.doubt }
        val match =
            edit?.food?.let { id -> ref.food(id)?.let(FoodMatch::One) ?: FoodMatch.Choice(emptyList()) }
                ?: usedFood?.let { FoodMatch.One(ref.food(it.food)!!) }
                ?: read
        val corrected = edit?.food != null || edit?.grams != null || chosen
        val amount = edit?.gramsValue?.let { Amount.Grams(it) } ?: written
        // Weighed with its bone, and you gave the weight without: it is the food the line would otherwise mean.
        val food =
            (match as? FoodMatch.One)?.food
                ?: (match as? FoodMatch.WithWaste)?.takeIf { edit?.grams != null }?.foods?.singleOrNull { it.isDefault }
        val weightScope = weightScope(p, locale, written, size) ?: food?.let { tinScope(p, locale, written, it) }
        val knownWeight = food?.let { f -> weightScope?.let { usual.weight(it, f) } }?.takeIf { edit?.grams == null }
        // What a tin held is that tin's: another recipe's is offered it, to be looked at, and never given it.
        val usedWeight = knownWeight?.takeIf { !weightScope!!.doubt && weightScope.tin == null }
        val usualGrams = usedWeight?.let { weightScope!!.count * it.gramsValue!! }
        val outcome = decide(p, locale, edit, match, food, amount, size, corrected, usedFood != null, usualGrams)
        val weighedAsUsual = (outcome as? Outcome.Counted)?.caveats?.contains(Caveat.USUAL_WEIGHT) == true
        // Nothing is learnt from a line the app leaves out, and nothing remembered is offered for one.
        if (outcome is Outcome.NotCounted && usedFood == null) return outcome to LineMemory.NONE
        return outcome to
            LineMemory(
                food = foodScope,
                weight = weightScope.takeIf { outcome !is Outcome.NotCounted },
                usedFood = usedFood,
                usedWeight = usedWeight.takeIf { weighedAsUsual },
                offeredFood = knownFood.takeIf { usedFood == null && outcome is Outcome.Unresolved },
                offeredWeight = knownWeight.takeIf { usedWeight == null && outcome is Outcome.Unresolved },
            )
    }

    private fun decide(
        p: ParsedIngredient,
        locale: UnitLocale,
        edit: LineEdit?,
        match: FoodMatch,
        food: Food?,
        amount: Amount,
        size: String?,
        corrected: Boolean,
        usualFood: Boolean,
        /** Grams by what you said one of it usually weighs, when that applies to this line. */
        usualGrams: Exact?,
    ): Outcome {
        val asked = edit?.answers == true
        // A herb or a spice with nothing to say what it weighs is left out, and said to be: a doubt about which spice,
        // or about a spoon of it, is not worth a question. With a typical weight for it (a garlic clove) it is counted.
        // One the recipe weighs is not here at all: it goes on like any other line, so that a doubt about it is asked
        // ("10g paprika or cayenne"), a weight that can't be used is asked, and what is counted says how.
        if (!asked && seasoning(match) && amount !is Amount.Grams) {
            val typical = food?.takeUnless { p.check }?.let { grams(p, it, amount, size, locale, weighedByYou = false, usualGrams = null) }
            return typical?.let {
                counted(
                    it.copy(
                        caveats =
                            it.caveats +
                                setOfNotNull(Caveat.AMOUNT_GUESSED.takeIf { p.estimated }, Caveat.USUAL_FOOD.takeIf { usualFood }),
                    ),
                )
            }
                ?: Outcome.NotCounted(Skip.SEASONING)
        }
        if (food?.addsNothing == true && amount !is Amount.Grams) return Outcome.NotCounted(Skip.NOTHING_IN_IT)
        if (!asked && (p.unit == QtyUnit.PINCH || p.unit == QtyUnit.DASH)) return Outcome.NotCounted(Skip.A_PINCH)
        // What the reader wasn't sure of stays a question until you say what it is or what it weighs.
        // Choosing a side of "A or B" says which, and nothing of any other doubt about it.
        if (p.check && edit?.food == null && edit?.grams == null && !(juiceOfTheFruit(p) && food?.concept?.endsWith("_juice") == true)) {
            return Outcome.Unresolved(
                if (alternative(p)) Gap.ALTERNATIVE else Gap.CHECK,
                candidates(match),
                food.takeUnless { alternative(p) },
            )
        }
        when (match) {
            is FoodMatch.None -> return Outcome.Unresolved(Gap.UNKNOWN_FOOD)
            is FoodMatch.Choice -> return Outcome.Unresolved(if (match.foods.isEmpty()) Gap.UNKNOWN_FOOD else Gap.WHICH_FOOD, match.foods)
            is FoodMatch.WithWaste -> if (edit?.grams == null) return Outcome.Unresolved(Gap.NEEDS_EDIBLE_WEIGHT, match.foods)
            is FoodMatch.One -> Unit
        }
        if (food == null) return Outcome.Unresolved(Gap.WHICH_FOOD, candidates(match))
        when (amount) {
            Amount.NotGiven -> return Outcome.Unresolved(Gap.NO_AMOUNT, food = food)
            Amount.Absurd -> return Outcome.Unresolved(Gap.CHECK, food = food)
            else -> Unit
        }
        val weighed =
            grams(p, food, amount, size, locale, weighedByYou = edit?.grams != null, usualGrams = usualGrams)
                ?: return Outcome.Unresolved(if (needsEdible(food, amount)) Gap.NEEDS_EDIBLE_WEIGHT else Gap.NEEDS_WEIGHT, food = food)
        val more =
            setOfNotNull(
                Caveat.CORRECTED.takeIf { corrected },
                Caveat.AMOUNT_GUESSED.takeIf { p.estimated && edit?.grams == null },
                Caveat.USUAL_FOOD.takeIf { usualFood },
            )
        return counted(weighed.copy(caveats = weighed.caveats + more))
    }

    private fun seasoning(match: FoodMatch): Boolean =
        when (match) {
            is FoodMatch.One -> match.food.seasoning
            is FoodMatch.Choice -> match.foods.isNotEmpty() && match.foods.all { it.seasoning }
            is FoodMatch.WithWaste -> match.foods.all { it.seasoning }
            FoodMatch.None -> false
        }

    private fun candidates(match: FoodMatch): List<Food> =
        when (match) {
            is FoodMatch.One -> ref.variants(match.food.concept)
            is FoodMatch.Choice -> match.foods
            is FoodMatch.WithWaste -> match.foods
            FoodMatch.None -> emptyList()
        }

    private fun alternative(p: ParsedIngredient) = p.checkReason.orEmpty().contains(" or ", ignoreCase = true)

    /**
     * "Juice of 1 lemon" is flagged by the parser for the shopping list: the fruit is bought, not the juice. Here the
     * juice is what is eaten, and the line was read as juice: there is nothing left to doubt.
     */
    private fun juiceOfTheFruit(p: ParsedIngredient) = p.checkReason.orEmpty().contains("juice of", ignoreCase = true)

    private data class Weighed(
        val food: Food,
        val grams: Exact,
        val caveats: Set<Caveat>,
        val portion: Portion? = null,
    )

    private fun needsEdible(
        food: Food,
        amount: Amount,
    ) = amount is Amount.Grams && (food.state == FoodState.CANNED_DRAINED || amount.asBought)

    /**
     * The food and the grams of it the figures are for, or null when the recipe doesn't say enough. Every conversion here
     * is by a figure for this food: CoFID's specific gravity or edible proportion, or a FoodData Central portion of the
     * same food. A weight in the recipe always comes first, and nothing is a fallback to a typical food.
     */
    private fun grams(
        p: ParsedIngredient,
        food: Food,
        amount: Amount,
        size: String?,
        locale: UnitLocale,
        weighedByYou: Boolean,
        /**
         * So many times what you said one of it usually weighs: before any typical weight or density, which are nobody's
         * in particular. Already the edible part, like a typical weight, and nothing is taken off it again.
         */
        usualGrams: Exact?,
    ): Weighed? =
        when (amount) {
            is Amount.Millilitres -> {
                val range = setOfNotNull(Caveat.RANGE.takeIf { amount.range })
                usualGrams?.let { Weighed(food, it, range + Caveat.USUAL_WEIGHT) }
                    ?: food.density?.let { Weighed(food, amount.ml * it, range + Caveat.DENSITY) }
                    ?: volumePortion(p, food, amount.measure)?.let {
                        Weighed(food, byVolume(amount, it, locale), range + Caveat.PORTION, it)
                    }
            }
            is Amount.Count -> {
                val range = setOfNotNull(Caveat.RANGE.takeIf { amount.range })
                // Already the edible part: no edible proportion is taken off it again.
                usualGrams?.let { Weighed(food, it, range + Caveat.USUAL_WEIGHT) }
                    ?: countPortion(p, food, amount.unit, size, locale)?.let {
                        Weighed(food, amount.n * it.gramsEach, range + Caveat.PORTION, it)
                    }
            }
            is Amount.Grams -> {
                val range = setOfNotNull(Caveat.RANGE.takeIf { amount.range })
                when {
                    weighedByYou -> Weighed(food, amount.grams, range)
                    food.state == FoodState.WITH_WASTE -> Weighed(food, amount.grams, range + Caveat.WITH_WASTE)
                    // Whole things as they come: against figures for them weighed whole where the table has those.
                    amount.asBought ->
                        ref.variants(food.concept).firstOrNull { it.state == FoodState.WITH_WASTE }
                            ?.let { Weighed(it, amount.grams, range + Caveat.WITH_WASTE) }
                            ?: edible(food)?.let {
                                Weighed(food, amount.grams * it, range + setOfNotNull(Caveat.EDIBLE_PART.takeIf { _ -> it != Exact.ONE }))
                            }
                    food.state == FoodState.CANNED_DRAINED && !amount.drained && reader.weighedInTheTin(p) ->
                        edible(food)?.let { Weighed(food, amount.grams * it, range + Caveat.DRAINED) }
                    else -> Weighed(food, amount.grams, range)
                }
            }
            else -> null
        }

    /**
     * Grams of [amount] by a portion weighed in US cups or spoons. An American recipe's cup is that cup: so many cups,
     * so many times the portion. A metric cup is 250 ml and a metric spoon 15 or 5: those go by their millilitres
     * against the US measure's (236.59, 14.79, 4.93).
     */
    private fun byVolume(
        amount: Amount.Millilitres,
        portion: Portion,
        locale: UnitLocale,
    ): Exact {
        val same = SAME_MEASURE[portion.measure]?.takeIf { locale == UnitLocale.US && amount.measure == portion.measure }
        val measures = same?.baseFactor(locale)?.let { amount.ml / Exact.of(it) } ?: (amount.ml / portion.measure.ml!!)
        return measures * portion.gramsEach
    }

    /** A portion of this food by volume: the measure the recipe used if there is one, else the nearest to it. */
    private fun volumePortion(
        p: ParsedIngredient,
        food: Food,
        measure: Measure,
    ): Portion? {
        // A spoon of a spice is a spoon of it as the source weighed it: ground, whole, or a dried herb's leaves.
        val by = ref.portions(food.id).filter { it.measure.ml != null && reader.allows(p, it.form) }.associateBy { it.measure }
        return by[measure] ?: VOLUME_ORDER.firstNotNullOfOrNull { by[it] }
    }

    /**
     * What one of this food weighs. A size the line gives must be a size the source has: "2 large carrots" is never
     * weighed as medium ones. With no size, one of no stated size, else a medium one. An egg's sizes are US grades, and
     * are only for a recipe read as American.
     */
    private fun countPortion(
        p: ParsedIngredient,
        food: Food,
        unit: QtyUnit?,
        size: String?,
        locale: UnitLocale,
    ): Portion? {
        val measure =
            when (unit) {
                // "1 head of cauliflower" is one cauliflower.
                null, QtyUnit.HEAD -> if (reader.namesAStick(p)) Measure.STALK else Measure.EACH
                QtyUnit.CLOVE -> Measure.CLOVE
                QtyUnit.STALK, QtyUnit.STICK -> Measure.STALK
                else -> return null
            }
        // So many halves or pieces are not so many whole ones.
        if (measure == Measure.EACH && reader.countsParts(p)) return null
        val us = locale == UnitLocale.US
        // An American grade or bird is for an American recipe; what was weighed in UK shops is for any other.
        val of =
            ref.portions(
                food.id,
            ).filter { it.measure == measure && (!it.usOnly || us) && (!it.ukOnly || !us) && reader.allows(p, it.form) }
        if (size != null) return of.firstOrNull { it.size == size }
        // A UK weight given by size is of that size: "2 eggs" doesn't say which, and is not taken for medium ones.
        return of.firstOrNull { it.size.isEmpty() } ?: of.firstOrNull { it.size == "medium" && !it.ukOnly }
    }

    private fun edible(food: Food): Exact? = (food.edibleProportion as? Figure.Amount)?.value?.takeIf { it.isPositive && it <= Exact.ONE }

    private fun counted(w: Weighed): Outcome {
        val shares =
            Nutrient.entries.associateWith { n ->
                when (val f = w.food[n]) {
                    is Figure.Amount -> Share.Known(f.value * w.grams / Exact.HUNDRED)
                    Figure.Trace -> Share.Trace
                    else -> Share.Unknown
                }
            }
        return Outcome.Counted(w.food, w.grams, shares, w.caveats, w.portion)
    }

    /** A line counted by a label you typed: per 100 g of the weight the line gives (or you gave), or per portion. */
    private fun labelled(
        p: ParsedIngredient,
        locale: UnitLocale,
        edit: LineEdit,
        label: LabelEdit,
    ): Outcome {
        val (factor, grams) =
            when (label.per) {
                LabelBasis.PER_PORTION -> (label.portions?.let(Exact::parseDecimal) ?: return Outcome.Unresolved(Gap.NO_AMOUNT)) to null
                LabelBasis.PER_100G -> {
                    val g =
                        edit.gramsValue ?: writtenGrams(p, locale)
                            ?: return Outcome.Unresolved(if (tinDrained(p, locale)) Gap.NEEDS_EDIBLE_WEIGHT else Gap.NEEDS_WEIGHT)
                    g / Exact.HUNDRED to g
                }
            }
        val shares = Nutrient.entries.associateWith { n -> label.figure(n)?.let { Share.Known(it * factor) } ?: Share.Unknown }
        return Outcome.Counted(null, grams, shares, setOf(Caveat.LABEL, Caveat.CORRECTED))
    }

    private companion object {
        /** As many as a recipe can say it serves (the extractors keep 1..100). */
        const val MAX_SERVINGS = 100
        val VOLUME_ORDER = listOf(Measure.ML, Measure.CUP, Measure.TBSP, Measure.TSP)
        val SAME_MEASURE = mapOf(Measure.CUP to QtyUnit.CUP, Measure.TBSP to QtyUnit.TBSP, Measure.TSP to QtyUnit.TSP)
    }
}
