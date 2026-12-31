package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.UnitLocale

/** Why a line is in the estimate with a caveat. None of these stops it being counted. */
enum class Caveat {
    /** "2-3 tbsp": counted at half way. */
    RANGE,

    /** Millilitres turned into grams by a measured density of this food. */
    DENSITY,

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

/** Why a line adds nothing to the estimate, and is not a gap in it. */
enum class Skip {
    /** You said it isn't eaten. */
    EXCLUDED,
    OPTIONAL,

    /** "To serve", with no amount. */
    TO_SERVE,

    /** A herb, a spice, garlic: not weighed, so not counted. */
    SEASONING,

    /** Salt, water: however much, it adds nothing. */
    NOTHING_IN_IT,

    /** A pinch or a dash of anything: too little to weigh. */
    A_PINCH,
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
        /** Fibre here is by the older NSP method: at least this much. */
        val fibreIsNsp: Boolean = false,
    ) : Outcome

    data class NotCounted(
        val why: Skip,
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
) {
    operator fun div(by: Exact) = copy(amount = amount / by)

    operator fun times(by: Exact) = copy(amount = amount * by)
}

data class Totals(
    val by: Map<Nutrient, NutrientTotal>,
    /** Some of the fibre is by the NSP method, so the fibre is at least what it says. */
    val fibreAtLeast: Boolean,
) {
    operator fun get(n: Nutrient): NutrientTotal = by.getValue(n)

    operator fun div(portions: Exact) = copy(by = by.mapValues { it.value / portions })

    operator fun times(factor: Exact) = copy(by = by.mapValues { it.value * factor })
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
) {
    val counted: List<LineNutrition> get() = lines.filter { it.outcome is Outcome.Counted }
    val toReview: List<LineNutrition> get() = lines.filter { it.outcome is Outcome.Unresolved }
    val notCounted: List<LineNutrition> get() = lines.filter { it.outcome is Outcome.NotCounted }

    /** Batch over portions, exactly; null while nobody has said how many portions. */
    val perPortion: Totals? get() = portions?.let { batch / it }

    /** Every ingredient that matters is in the figure for [n]: nothing to review, and no counted food without one. */
    fun complete(n: Nutrient): Boolean = toReview.isEmpty() && counted.isNotEmpty() && batch[n].unknown == 0

    /** Counted lines whose amount is a reading of the recipe rather than a weight in it. */
    val estimatedAmounts: Int
        get() = counted.count { l -> (l.outcome as Outcome.Counted).caveats.any { it in AMOUNT_CAVEATS } }

    private companion object {
        val AMOUNT_CAVEATS = setOf(Caveat.RANGE, Caveat.DENSITY, Caveat.DRAINED, Caveat.EDIBLE_PART, Caveat.AMOUNT_GUESSED)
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
        val out = lines.mapIndexed { i, p -> byKey[keys[i]].let { e -> LineNutrition(i, p, keys[i], e, outcome(p, locale, e)) } }
        val recipe = RecipeIdentity.recipeHash(lines, locale)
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
                )
            },
            fibreAtLeast = counted.any { it.fibreIsNsp },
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
        // Weighed with its bone, and you gave the weight without: it is the food the line would otherwise mean.
        val food =
            (match as? FoodMatch.One)?.food
                ?: (match as? FoodMatch.WithWaste)?.takeIf { edit?.grams != null }?.foods?.singleOrNull { it.isDefault }
        // A herb or a spice with no weight to go by is left out, and so is one whose energy nobody measured.
        if (!asked && seasoning(match)) {
            val weighed = food?.takeIf { it.energyKcal is Figure.Amount }?.let { grams(p, it, amount, weighedByYou = false) }
            return weighed?.let { counted(it.first, it.second, it.third) } ?: Outcome.NotCounted(Skip.SEASONING)
        }
        if (food?.addsNothing == true && amount !is Amount.Grams) return Outcome.NotCounted(Skip.NOTHING_IN_IT)
        if (!asked && (p.unit == QtyUnit.PINCH || p.unit == QtyUnit.DASH)) return Outcome.NotCounted(Skip.A_PINCH)
        // What the reader wasn't sure of stays a question until you say what it is or what it weighs.
        if (p.check && !corrected) {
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
        val (used, g, caveats) =
            grams(p, food, amount, weighedByYou = edit?.grams != null)
                ?: return Outcome.Unresolved(if (needsEdible(food, amount)) Gap.NEEDS_EDIBLE_WEIGHT else Gap.NEEDS_WEIGHT, food = food)
        return counted(
            used,
            g,
            caveats +
                setOfNotNull(Caveat.CORRECTED.takeIf { corrected }, Caveat.AMOUNT_GUESSED.takeIf { p.estimated && edit?.grams == null }),
        )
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

    private fun needsEdible(
        food: Food,
        amount: Amount,
    ) = amount is Amount.Grams && (food.state == FoodState.CANNED_DRAINED || amount.asBought)

    /**
     * The food and the grams of it the figures are for, or null when the recipe doesn't say enough. Every conversion here
     * is by a figure measured for this food: its density, its edible proportion. There is no fallback to a typical one.
     */
    private fun grams(
        p: ParsedIngredient,
        food: Food,
        amount: Amount,
        weighedByYou: Boolean,
    ): Triple<Food, Exact, Set<Caveat>>? {
        val range =
            setOfNotNull(Caveat.RANGE.takeIf { (amount as? Amount.Grams)?.range == true || (amount as? Amount.Millilitres)?.range == true })
        return when (amount) {
            is Amount.Millilitres -> food.density?.let { Triple(food, amount.ml * it, range + Caveat.DENSITY) }
            is Amount.Grams ->
                when {
                    weighedByYou -> Triple(food, amount.grams, range)
                    food.state == FoodState.WITH_WASTE -> Triple(food, amount.grams, range + Caveat.WITH_WASTE)
                    // Whole things as they come: against figures for them weighed whole where the table has those.
                    amount.asBought ->
                        ref.variants(food.concept).firstOrNull { it.state == FoodState.WITH_WASTE }
                            ?.let { Triple(it, amount.grams, range + Caveat.WITH_WASTE) }
                            ?: edible(food)?.let {
                                Triple(
                                    food, amount.grams * it,
                                    range +
                                        setOfNotNull(
                                            Caveat.EDIBLE_PART.takeIf {
                                                    _ ->
                                                it != Exact.ONE
                                            },
                                        ),
                                )
                            }
                    food.state == FoodState.CANNED_DRAINED && !amount.drained && reader.weighedInTheTin(p) ->
                        edible(food)?.let { Triple(food, amount.grams * it, range + Caveat.DRAINED) }
                    else -> Triple(food, amount.grams, range)
                }
            else -> null
        }
    }

    private fun edible(food: Food): Exact? = (food.edibleProportion as? Figure.Amount)?.value?.takeIf { it.isPositive && it <= Exact.ONE }

    private fun counted(
        food: Food,
        grams: Exact,
        caveats: Set<Caveat>,
    ): Outcome {
        val shares =
            Nutrient.entries.associateWith { n ->
                when (val f = food[n]) {
                    is Figure.Amount -> Share.Known(f.value * grams / Exact.HUNDRED)
                    Figure.Trace -> Share.Trace
                    else -> Share.Unknown
                }
            }
        return Outcome.Counted(food, grams, shares, caveats, fibreIsNsp = food.fibreIsNsp)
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
    }
}
