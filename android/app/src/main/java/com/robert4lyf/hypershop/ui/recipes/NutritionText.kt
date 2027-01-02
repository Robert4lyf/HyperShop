package com.robert4lyf.hypershop.ui.recipes

import com.robert4lyf.hypershop.core.nutrition.Caveat
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Food
import com.robert4lyf.hypershop.core.nutrition.FoodSource
import com.robert4lyf.hypershop.core.nutrition.FoodState
import com.robert4lyf.hypershop.core.nutrition.Gap
import com.robert4lyf.hypershop.core.nutrition.LineNutrition
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.Portion
import com.robert4lyf.hypershop.core.nutrition.PortionsFrom
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Share
import com.robert4lyf.hypershop.core.nutrition.Skip
import com.robert4lyf.hypershop.core.nutrition.Totals
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.nutrition.UsualKind
import java.util.Locale

/** What a saved recipe's nutrition card says. Numbers are rounded here, for reading, and nowhere before. */
internal data class NutritionSummary(
    /** "Nutrition per portion", or "…for the whole recipe" while nobody has said how many it makes. */
    val title: String,
    /**
     * "About 476 kcal · 37 g protein" when everything is in it; "Partial estimate: …" while a line is still to review or
     * a food has no figure; "Estimated so far: …" while lines the app left out are not agreed; null with nothing known.
     */
    val figures: String?,
    /** The same for a screen reader, with the units as words and what is still to do. */
    val spoken: String,
    /** Ingredients that are gaps: "Review N ingredients". */
    val review: Int,
    /** Lines left out by the app and not agreed to: "N left out". */
    val omitted: Int,
    val needsPortions: Boolean,
    /** Fat, carbohydrate and fibre, each with what is known of it. */
    val details: List<Pair<String, String>>,
    /** "The recipe serves 4", "You make 6 portions". */
    val basis: String,
    /** "Left out: 3 seasonings, 1 optional", or null. */
    val leftOut: String?,
    /** "Not eaten: 1 · Nothing in it: 2", or null. */
    val settled: String?,
    /** "2 amounts estimated from the recipe", or null. */
    val estimated: String?,
)

internal object NutritionText {
    /** Under the details: where the figures are from (the licence asks for it), and what they are not. */
    const val SOURCE =
        "Food values: CoFID 2021, Public Health England (Open Government Licence); where it has none, USDA FoodData Central. " +
            "Typical weights: USDA FoodData Central and UK government food surveys (Open Government Licence). " +
            "An estimate, not a measurement."
    const val NOT_YET = "Not worked out yet"

    fun kcal(e: Exact): String = String.format(Locale.UK, "%,d kcal", e.rounded().toBigInteger())

    /** Whole grams from 10 up, a decimal place below: "37 g", "8.7 g", "0 g". */
    fun grams(e: Exact): String = "${number(e)} g"

    fun number(e: Exact): String =
        if (e >= TEN) {
            e.rounded().toPlainString()
        } else {
            e.rounded(
                1,
            ).stripTrailingZeros().toPlainString().let { if (it == "0.0") "0" else it }
        }

    /** "248", "12.5": a weight as it is typed back into a field. */
    fun plain(e: Exact): String = e.decimalText() ?: e.rounded(1).stripTrailingZeros().toPlainString()

    fun summary(n: RecipeNutrition): NutritionSummary {
        val portion = n.perPortion
        val of = portion ?: n.batch
        val energy = n.coverage(Nutrient.ENERGY)
        val protein = n.coverage(Nutrient.PROTEIN)

        // A figure nobody has is said to be not known, and one that is only traces is a trace. Neither is ever a nought.
        fun traceOnly(nutrient: Nutrient) = of[nutrient].known == 0

        val shown =
            listOf(
                when {
                    energy == Coverage.NONE -> "energy not known"
                    traceOnly(Nutrient.ENERGY) -> "a trace of energy"
                    else -> kcal(of[Nutrient.ENERGY].amount)
                },
                when {
                    protein == Coverage.NONE -> "protein not known"
                    traceOnly(Nutrient.PROTEIN) -> "a trace of protein"
                    else -> "${grams(of[Nutrient.PROTEIN].amount)} protein"
                },
            )
        val worst = minOf(energy, protein)
        val prefix =
            when (worst) {
                Coverage.NONE, Coverage.PARTIAL -> "Partial estimate: "
                Coverage.SO_FAR -> "Estimated so far: "
                Coverage.COMPLETE -> "About "
            }
        // Something is known of it, if only its fat: then that is shown, and what isn't known is said not to be.
        val any = Nutrient.entries.any { n.coverage(it) != Coverage.NONE }
        val figures = if (any) prefix + shown.joinToString(" · ") else null
        val review = n.toReview.size
        val omitted = n.omitted.size
        val what = if (portion != null) "per portion" else "for the whole recipe"
        val spoken =
            buildString {
                append("Estimated nutrition $what: ")
                if (!any) {
                    append(NOT_YET.lowercase())
                } else {
                    append(prefix.trim().trimEnd(':').lowercase()).append(if (worst == Coverage.COMPLETE) " " else ", ")
                    append(
                        when {
                            energy == Coverage.NONE -> "energy not known"
                            traceOnly(Nutrient.ENERGY) -> "a trace of energy"
                            else -> "${of[Nutrient.ENERGY].amount.rounded().toBigInteger()} kilocalories"
                        },
                    )
                    append(", ")
                    append(
                        when {
                            protein == Coverage.NONE -> "protein not known"
                            traceOnly(Nutrient.PROTEIN) -> "a trace of protein"
                            else -> "${number(of[Nutrient.PROTEIN].amount)} grams of protein"
                        },
                    )
                }
                append(".")
                if (review > 0) append(" ${ingredients(review)} to review.")
                if (omitted > 0) append(" $omitted left out.")
                if (portion == null) append(" Portions not set.")
            }
        return NutritionSummary(
            title = "Nutrition $what",
            figures = figures,
            spoken = spoken,
            review = review,
            omitted = omitted,
            needsPortions = portion == null,
            details =
                if (!any) {
                    emptyList()
                } else {
                    listOf(Nutrient.FAT to "Fat", Nutrient.CARBOHYDRATE to "Carbohydrate", Nutrient.FIBRE to "Fibre").map {
                            (nutrient, name) ->
                        name to detail(n, of, nutrient)
                    }
                },
            basis =
                when (n.portionsFrom) {
                    PortionsFrom.CONFIRMED -> "You make ${portions(n.portions!!)}"
                    PortionsFrom.RECIPE -> "The recipe serves ${number(n.portions!!)}"
                    PortionsFrom.UNKNOWN -> "Portions not set"
                },
            leftOut = leftOut(n),
            settled = settled(n),
            estimated =
                n.estimatedAmounts.takeIf {
                    it > 0
                }?.let { if (it == 1) "1 amount estimated from the recipe" else "$it amounts estimated from the recipe" },
        )
    }

    fun ingredients(n: Int) = if (n == 1) "1 ingredient" else "$n ingredients"

    fun portions(e: Exact) = number(e).let { if (it == "1") "1 portion" else "$it portions" }

    /** What is known of one nutrient: nothing, only a trace, some of it, all of it but what was left out, or all of it. */
    private fun detail(
        n: RecipeNutrition,
        of: Totals,
        nutrient: Nutrient,
    ): String {
        val t = of[nutrient]
        val weight = if (t.known == 0 && t.traces > 0) "a trace" else grams(t.amount)
        return when (n.coverage(nutrient)) {
            Coverage.NONE -> "Not known"
            Coverage.PARTIAL -> "$weight, partial"
            Coverage.SO_FAR -> "$weight so far"
            Coverage.COMPLETE -> if (t.known == 0) "A trace" else "About $weight"
        }
    }

    private fun counts(n: RecipeNutrition) = n.notCounted.groupingBy { (it.outcome as Outcome.NotCounted).why }.eachCount()

    /** What the app left out, by kind; "agreed" once you have said that is right. */
    private fun leftOut(n: RecipeNutrition): String? {
        val by = counts(n)
        val seasonings = (by[Skip.SEASONING] ?: 0) + (by[Skip.A_PINCH] ?: 0)
        val parts =
            listOfNotNull(
                seasonings.takeIf { it > 0 }?.let { if (it == 1) "1 seasoning" else "$it seasonings" },
                by[Skip.OPTIONAL]?.let { "$it optional" },
                by[Skip.TO_SERVE]?.let { "$it to serve" },
            )
        if (parts.isEmpty()) return null
        return parts.joinToString(", ", prefix = "Left out: ") + if (n.omittedConfirmed) " (agreed)" else ""
    }

    /** What is out of the sum for good: not eaten, or with nothing in it to count. */
    private fun settled(n: RecipeNutrition): String? {
        val by = counts(n)
        return listOfNotNull(by[Skip.EXCLUDED]?.let { "Not eaten: $it" }, by[Skip.NOTHING_IN_IT]?.let { "Nothing in it: $it" })
            .takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** One line of the review: the side you chose, if it is "A or B"; then what it was counted as, why it wasn't, or what it needs. */
    fun status(l: LineNutrition): String = listOfNotNull(l.option?.text, outcome(l)).joinToString(" · ")

    private fun outcome(l: LineNutrition): String =
        when (val o = l.outcome) {
            is Outcome.Counted ->
                listOfNotNull(
                    o.food?.let(::named) ?: "From the label",
                    o.grams?.let { "${plain(it)} g" },
                    when (val e = o.shares.getValue(Nutrient.ENERGY)) {
                        is Share.Known -> kcal(e.amount)
                        Share.Trace -> "a trace"
                        Share.Unknown -> "kcal not known"
                    },
                    caveats(o.caveats),
                ).joinToString(" · ")
            // Of two seasonings nobody chose between: not said of either.
            is Outcome.NotCounted ->
                if (o.why == Skip.SEASONING && l.options.size > 1 && l.option == null) "One of two seasonings: left out" else skip(o.why)
            is Outcome.Unresolved -> if (o.why == Gap.NEEDS_EDIBLE_WEIGHT && l.tinDrained) DRAINED else gap(o)
        }

    private fun caveats(c: Set<Caveat>): String? =
        listOfNotNull(
            "middle of the range".takeIf { Caveat.RANGE in c },
            "by its density".takeIf { Caveat.DENSITY in c },
            "typical weight".takeIf { Caveat.PORTION in c },
            "drained".takeIf { Caveat.DRAINED in c },
            "edible part".takeIf { Caveat.EDIBLE_PART in c },
            "weighed whole".takeIf { Caveat.WITH_WASTE in c },
            "amount guessed".takeIf { Caveat.AMOUNT_GUESSED in c },
            "yours".takeIf { Caveat.CORRECTED in c && Caveat.LABEL !in c },
            "your usual food".takeIf { Caveat.USUAL_FOOD in c },
            "your usual weight".takeIf { Caveat.USUAL_WEIGHT in c },
        ).takeIf { it.isNotEmpty() }?.joinToString(", ")

    /** What a remembered entry is about, as a line would say it: "medium egg", "cup chopped green onion", "chicken breast (cooked)". */
    private fun usualThing(e: UsualEntry): String {
        val said = e.name + if (e.marks.isEmpty()) "" else e.marks.joinToString(", ", " (", ")")
        return listOfNotNull(
            e.size?.ifEmpty { null },
            e.measure?.takeIf { it != UsualEntry.EACH },
            e.prep.joinToString(" ").ifEmpty { null },
            said,
        ).joinToString(" ")
    }

    /**
     * Exactly what is remembered, in a line: "1 medium egg = 58 g", "“milk” is Milk, whole, pasteurised, average".
     * The scope it will be used for and no wider; never a recipe's total.
     */
    fun usualTitle(e: UsualEntry): String =
        when (e.kind) {
            UsualKind.WEIGHT -> e.tin?.let { "$it g tin = ${e.grams} g drained" } ?: "1 ${usualThing(e)} = ${e.grams} g"
            UsualKind.FOOD -> "“${usualThing(e)}” is ${e.foodName.ifEmpty { e.food }}"
        }

    /** What it is counted as and where it applies: "Eggs, chicken, whole, raw · edible part · UK and metric recipes". */
    fun usualDetail(e: UsualEntry): String =
        listOfNotNull(
            e.foodName.ifEmpty { e.food }.takeIf { e.kind == UsualKind.WEIGHT },
            "edible part".takeIf { e.kind == UsualKind.WEIGHT && e.tin == null },
            if (e.region == UsualEntry.US) "American recipes" else "UK and metric recipes",
        ).joinToString(" · ")

    /** On the button that puts a remembered weight in: "58 g each", or "240 g a tin". */
    fun usualEach(e: UsualEntry): String = if (e.tin == null) "${e.grams} g each" else "${e.grams} g a tin"

    /** Where it will be used. What a tin held is offered, and each recipe's tin is yours to look at. */
    fun usualScope(e: UsualEntry): String =
        if (e.tin == null) USUAL_SCOPE else "Offered when a saved recipe has this tin. Never used by itself."

    /** Under a line weighed or named by something remembered: whose it is, and that nothing was measured today. */
    fun usualUsed(e: UsualEntry): String =
        when (e.kind) {
            UsualKind.WEIGHT -> "Your usual weight: ${usualTitle(e)}. Not weighed for this recipe."
            UsualKind.FOOD -> "Your usual food: ${usualTitle(e)}."
        }

    /** One of something from the weight typed for so many: "58", "66.7". A third of a gram is not worth keeping. */
    fun each(
        grams: String,
        count: Exact,
    ): String = Exact.parseDecimal(grams)?.takeIf { it.isPositive && count.isPositive }?.let { plain1(it / count) }.orEmpty()

    private fun plain1(e: Exact): String = e.rounded(1).stripTrailingZeros().toPlainString()

    private const val DRAINED = "Needs its drained weight"

    const val USUAL_SCOPE = "Used in every saved recipe that says this, now and later."

    /**
     * Where a typical weight came from, for the line's own page: "USDA: Onions, yellow, raw, 143 g each"; or, measured
     * in UK shops, the report's own line and how much of one it found is eaten.
     */
    fun source(p: Portion): String =
        if (p.ukOnly) {
            "UK typical weight: ${plain(p.wholeGrams!!)} g whole, ${plain(p.edibleProportion!!)} of it eaten, " +
                "${plain(p.grams)} g. ${p.ukCitation}."
        } else {
            "USDA FoodData Central ${p.fdcId}: ${p.fdcDescription}, ${p.wording}, ${plain(p.grams)} g"
        }

    /** A food by its source's own name; marked when the source is not CoFID, whose names a UK reader expects. */
    fun named(f: Food): String = if (f.source == FoodSource.FDC) "${f.label} (USDA)" else f.label

    /** Whose figures a food's are, and which row: "CoFID 2021, 13-531" or "USDA FoodData Central 2685582". Null for a name with no row. */
    fun foodSource(f: Food): String? =
        when {
            f.source == FoodSource.FDC -> "USDA FoodData Central ${f.fdcId}. US figures: a UK product may differ."
            f.cofidCode != null -> "CoFID 2021, ${f.cofidCode}"
            else -> null
        }

    /** What a line still needs. A tin's weight is asked for as the drained weight its label gives. */
    fun gap(o: Outcome.Unresolved): String =
        if (o.why == Gap.NEEDS_EDIBLE_WEIGHT && o.food?.state == FoodState.CANNED_DRAINED) DRAINED else gap(o.why)

    fun gap(g: Gap): String =
        when (g) {
            Gap.UNKNOWN_FOOD -> "Not a food in the table"
            Gap.WHICH_FOOD -> "Which one?"
            Gap.NO_AMOUNT -> "No amount given"
            Gap.NEEDS_WEIGHT -> "Needs a weight"
            Gap.NEEDS_EDIBLE_WEIGHT -> "Needs its weight without bone, skin or peel"
            Gap.ALTERNATIVE -> "One of two: which?"
            Gap.CHECK -> "Check this line"
        }

    fun skip(s: Skip): String =
        when (s) {
            Skip.EXCLUDED -> "Not eaten"
            Skip.NOTHING_IN_IT -> "Nothing in it"
            Skip.OPTIONAL -> "Optional: left out"
            Skip.TO_SERVE -> "To serve: left out"
            Skip.SEASONING -> "Seasoning with no weight: left out"
            Skip.A_PINCH -> "A pinch: left out"
        }

    private val TEN = Exact.of(10)
}
