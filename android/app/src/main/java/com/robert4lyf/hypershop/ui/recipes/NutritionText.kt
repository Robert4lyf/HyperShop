package com.robert4lyf.hypershop.ui.recipes

import com.robert4lyf.hypershop.core.nutrition.Caveat
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Gap
import com.robert4lyf.hypershop.core.nutrition.LineNutrition
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.PortionsFrom
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Share
import com.robert4lyf.hypershop.core.nutrition.Skip
import com.robert4lyf.hypershop.core.nutrition.Totals
import java.util.Locale

/** What a saved recipe's nutrition card says. Numbers are rounded here, for reading, and nowhere before. */
internal data class NutritionSummary(
    /** "Nutrition per portion", or "…for the whole recipe" while nobody has said how many it makes. */
    val title: String,
    /** "About 477 kcal · 37 g protein"; "At least …" while something isn't counted; null with nothing counted at all. */
    val figures: String?,
    /** The same for a screen reader, with the units as words and what is still to do. */
    val spoken: String,
    /** Ingredients that are gaps: "Review N ingredients". */
    val review: Int,
    val needsPortions: Boolean,
    /** Fat, carbohydrate and fibre, each with what is known of it. */
    val details: List<Pair<String, String>>,
    /** "The recipe serves 4", "You make 6 portions". */
    val basis: String,
    /** "Not counted: 3 seasonings, 1 optional", or null. */
    val leftOut: String?,
    /** "2 amounts estimated from the recipe", or null. */
    val estimated: String?,
)

internal object NutritionText {
    /** Under the details: where the figures are from (the licence asks for it), and what they are not. */
    const val SOURCE = "Food values: CoFID 2021, Public Health England (Open Government Licence). An estimate, not a measurement."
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
        val any = n.counted.isNotEmpty()

        fun word(nutrient: Nutrient) = if (n.complete(nutrient) && !(nutrient == Nutrient.FIBRE && of.fibreAtLeast)) "About" else "At least"
        val energy = word(Nutrient.ENERGY)
        val protein = word(Nutrient.PROTEIN)
        val figures =
            if (!any) {
                null
            } else if (energy == protein) {
                "$energy ${kcal(of[Nutrient.ENERGY].amount)} · ${grams(of[Nutrient.PROTEIN].amount)} protein"
            } else {
                "$energy ${kcal(of[Nutrient.ENERGY].amount)} · ${protein.lowercase()} ${grams(of[Nutrient.PROTEIN].amount)} protein"
            }
        val review = n.toReview.size
        val what = if (portion != null) "per portion" else "for the whole recipe"
        val spoken =
            buildString {
                append("Estimated nutrition $what: ")
                if (!any) {
                    append(NOT_YET.lowercase())
                } else {
                    append("${energy.lowercase()} ${of[Nutrient.ENERGY].amount.rounded().toBigInteger()} kilocalories, ")
                    append("${protein.lowercase()} ${number(of[Nutrient.PROTEIN].amount)} grams of protein")
                }
                append(".")
                if (review > 0) append(" ${ingredients(review)} to review.")
                if (portion == null) append(" Portions not set.")
            }
        return NutritionSummary(
            title = "Nutrition $what",
            figures = figures,
            spoken = spoken,
            review = review,
            needsPortions = portion == null,
            details =
                if (!any) {
                    emptyList()
                } else {
                    listOf(Nutrient.FAT to "Fat", Nutrient.CARBOHYDRATE to "Carbohydrate", Nutrient.FIBRE to "Fibre").map {
                            (nutrient, name) ->
                        name to detail(n, of, nutrient, word(nutrient))
                    }
                },
            basis =
                when (n.portionsFrom) {
                    PortionsFrom.CONFIRMED -> "You make ${portions(n.portions!!)}"
                    PortionsFrom.RECIPE -> "The recipe serves ${number(n.portions!!)}"
                    PortionsFrom.UNKNOWN -> "Portions not set"
                },
            leftOut = leftOut(n),
            estimated =
                n.estimatedAmounts.takeIf {
                    it > 0
                }?.let { if (it == 1) "1 amount estimated from the recipe" else "$it amounts estimated from the recipe" },
        )
    }

    fun ingredients(n: Int) = if (n == 1) "1 ingredient" else "$n ingredients"

    fun portions(e: Exact) = number(e).let { if (it == "1") "1 portion" else "$it portions" }

    /** No counted food has a figure for it: not known, rather than "at least 0 g". */
    private fun detail(
        n: RecipeNutrition,
        of: Totals,
        nutrient: Nutrient,
        word: String,
    ): String = if (of[nutrient].unknown == n.counted.size) "Not known" else "$word ${grams(of[nutrient].amount)}"

    private fun leftOut(n: RecipeNutrition): String? {
        val by = n.notCounted.groupingBy { (it.outcome as Outcome.NotCounted).why }.eachCount()

        fun count(vararg why: Skip) = why.sumOf { by[it] ?: 0 }
        val parts =
            listOfNotNull(
                count(Skip.SEASONING, Skip.A_PINCH).takeIf { it > 0 }?.let { if (it == 1) "1 seasoning" else "$it seasonings" },
                count(Skip.OPTIONAL).takeIf { it > 0 }?.let { "$it optional" },
                count(Skip.TO_SERVE).takeIf { it > 0 }?.let { "$it to serve" },
                count(Skip.EXCLUDED).takeIf { it > 0 }?.let { "$it left out by you" },
            )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Not counted: ")
    }

    /** One line of the review: what it was counted as, why it wasn't, or what it needs. */
    fun status(l: LineNutrition): String =
        when (val o = l.outcome) {
            is Outcome.Counted ->
                listOfNotNull(
                    o.food?.label ?: "From the label",
                    o.grams?.let { "${plain(it)} g" },
                    when (val e = o.shares.getValue(Nutrient.ENERGY)) {
                        is Share.Known -> kcal(e.amount)
                        Share.Trace -> "a trace"
                        Share.Unknown -> "kcal not known"
                    },
                    caveats(o.caveats),
                ).joinToString(" · ")
            is Outcome.NotCounted -> skip(o.why)
            is Outcome.Unresolved -> gap(o.why)
        }

    private fun caveats(c: Set<Caveat>): String? =
        listOfNotNull(
            "middle of the range".takeIf { Caveat.RANGE in c },
            "by its density".takeIf { Caveat.DENSITY in c },
            "drained".takeIf { Caveat.DRAINED in c },
            "edible part".takeIf { Caveat.EDIBLE_PART in c },
            "weighed whole".takeIf { Caveat.WITH_WASTE in c },
            "amount guessed".takeIf { Caveat.AMOUNT_GUESSED in c },
            "yours".takeIf { Caveat.CORRECTED in c && Caveat.LABEL !in c },
        ).takeIf { it.isNotEmpty() }?.joinToString(", ")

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
            Skip.EXCLUDED -> "Left out by you"
            Skip.OPTIONAL -> "Optional: not counted"
            Skip.TO_SERVE -> "To serve: not counted"
            Skip.SEASONING -> "Seasoning: not counted unless weighed"
            Skip.NOTHING_IN_IT -> "Adds nothing"
            Skip.A_PINCH -> "A pinch: not counted"
        }

    private val TEN = Exact.of(10)
}
