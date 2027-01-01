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

    /** "Butter or oil": one of two. */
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
    ) : Outcome
}

data class LineNutrition(
    val index: Int,
    val line: ParsedIngredient,
    val key: LineKey,
    /** What you said about it, when that still applies. */
    val edit: LineEdit?,
    val outcome: Outcome,
)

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
            setOf(Caveat.RANGE, Caveat.DENSITY, Caveat.PORTION, Caveat.DRAINED, Caveat.EDIBLE_PART, Caveat.AMOUNT_GUESSED)
    }
}

/**
 * Works a saved recipe's nutrition out: each line read for its food and its weight ([LineReader]), your corrections
 * laid over that, the figures added up exactly, and the batch divided by the portions it makes.
 *
 * It is given the recipe as saved ([ParsedIngredient]s, the locale they were read in, what it says it serves) and
 * what you said about it, and nothing else. The shopping list is not an input: what was at home, what was bought,
 * what a trip ticked and how many it was put on the list for cannot change a number here.
 */
class NutritionCalculator(
    private val ref: NutritionReference = NutritionReferenceLoader.default,
) {
    private val reader = LineReader(ref)

    fun estimate(
        lines: List<ParsedIngredient>,
        locale: UnitLocale,
        /** What the recipe says it serves ([servingsOriginal]); null when it doesn't. There is no default. */
        servings: Int?,
        edits: NutritionEdits = NutritionEdits.NONE,
    ): RecipeNutrition {
        val keys = RecipeIdentity.keys(lines, locale)
        // Only what was said about a line that still says the same, among as many like it as there were.
        val valid = edits.lines.filter { it.problem() == null }
        val byKey = valid.associateBy { it.key }
        val recipe = RecipeIdentity.recipeHash(lines, locale)
        val read = lines.mapIndexed { i, p -> byKey[keys[i]].let { e -> LineNutrition(i, p, keys[i], e, outcome(p, locale, e)) } }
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
        )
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

    private fun outcome(
        p: ParsedIngredient,
        locale: UnitLocale,
        edit: LineEdit?,
    ): Outcome {
        if (edit?.excluded == true) return Outcome.NotCounted(Skip.EXCLUDED)
        edit?.label?.let { return labelled(p, locale, edit, it) }
        val asked = edit != null
        if (!asked) {
            if (p.optional) return Outcome.NotCounted(Skip.OPTIONAL)
            if (p.garnish && p.quantity == null) return Outcome.NotCounted(Skip.TO_SERVE)
        }
        val match = edit?.food?.let { id -> ref.food(id)?.let(FoodMatch::One) ?: FoodMatch.Choice(emptyList()) } ?: reader.match(p)
        val corrected = edit?.food != null || edit?.grams != null
        val amount = edit?.gramsValue?.let { Amount.Grams(it) } ?: reader.amount(p, locale)
        val size = reader.size(p)
        // Weighed with its bone, and you gave the weight without: it is the food the line would otherwise mean.
        val food =
            (match as? FoodMatch.One)?.food
                ?: (match as? FoodMatch.WithWaste)?.takeIf { edit?.grams != null }?.foods?.singleOrNull { it.isDefault }
        // A herb or a spice with nothing to say what it weighs is left out, and said to be: a doubt about which spice,
        // or about a spoon of it, is not worth a question. With a typical weight for it (a garlic clove) it is counted.
        // One the recipe weighs is not here at all: it goes on like any other line, so that a doubt about it is asked
        // ("10g paprika or cayenne"), a weight that can't be used is asked, and what is counted says how.
        if (!asked && seasoning(match) && amount !is Amount.Grams) {
            val typical = food?.takeUnless { p.check }?.let { grams(p, it, amount, size, locale, weighedByYou = false) }
            return typical?.let { counted(it.copy(caveats = it.caveats + setOfNotNull(Caveat.AMOUNT_GUESSED.takeIf { p.estimated }))) }
                ?: Outcome.NotCounted(Skip.SEASONING)
        }
        if (food?.addsNothing == true && amount !is Amount.Grams) return Outcome.NotCounted(Skip.NOTHING_IN_IT)
        if (!asked && (p.unit == QtyUnit.PINCH || p.unit == QtyUnit.DASH)) return Outcome.NotCounted(Skip.A_PINCH)
        // What the reader wasn't sure of stays a question until you say what it is or what it weighs.
        if (p.check && !corrected && !(juiceOfTheFruit(p) && food?.concept?.endsWith("_juice") == true)) {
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
            grams(p, food, amount, size, locale, weighedByYou = edit?.grams != null)
                ?: return Outcome.Unresolved(if (needsEdible(food, amount)) Gap.NEEDS_EDIBLE_WEIGHT else Gap.NEEDS_WEIGHT, food = food)
        val more = setOfNotNull(Caveat.CORRECTED.takeIf { corrected }, Caveat.AMOUNT_GUESSED.takeIf { p.estimated && edit?.grams == null })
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
    ): Weighed? =
        when (amount) {
            is Amount.Millilitres -> {
                val range = setOfNotNull(Caveat.RANGE.takeIf { amount.range })
                food.density?.let { Weighed(food, amount.ml * it, range + Caveat.DENSITY) }
                    ?: volumePortion(food, amount.measure)?.let { Weighed(food, byVolume(amount, it, locale), range + Caveat.PORTION, it) }
            }
            is Amount.Count -> {
                val range = setOfNotNull(Caveat.RANGE.takeIf { amount.range })
                // Already the edible part: no edible proportion is taken off it again.
                countPortion(food, amount.unit, size, locale)?.let { Weighed(food, amount.n * it.gramsEach, range + Caveat.PORTION, it) }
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
        food: Food,
        measure: Measure,
    ): Portion? {
        val by = ref.portions(food.id).filter { it.measure.ml != null }.associateBy { it.measure }
        return by[measure] ?: VOLUME_ORDER.firstNotNullOfOrNull { by[it] }
    }

    /**
     * What one of this food weighs. A size the line gives must be a size the source has: "2 large carrots" is never
     * weighed as medium ones. With no size, one of no stated size, else a medium one. An egg's sizes are US grades, and
     * are only for a recipe read as American.
     */
    private fun countPortion(
        food: Food,
        unit: QtyUnit?,
        size: String?,
        locale: UnitLocale,
    ): Portion? {
        val measure =
            when (unit) {
                null -> Measure.EACH
                QtyUnit.CLOVE -> Measure.CLOVE
                QtyUnit.STALK, QtyUnit.STICK -> Measure.STALK
                else -> return null
            }
        val of = ref.portions(food.id).filter { it.measure == measure && (!it.usOnly || locale == UnitLocale.US) }
        if (size != null) return of.firstOrNull { it.size == size }
        return of.firstOrNull { it.size.isEmpty() } ?: of.firstOrNull { it.size == "medium" }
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
                        edit.gramsValue ?: (reader.amount(p, locale) as? Amount.Grams)?.takeIf { !it.asBought }?.grams
                            ?: return Outcome.Unresolved(Gap.NEEDS_WEIGHT)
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
