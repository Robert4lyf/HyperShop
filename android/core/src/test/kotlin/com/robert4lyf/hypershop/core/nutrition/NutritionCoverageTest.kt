package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * What the estimate can say, unaided, about real recipes: the fifteen of `testdata/eval/basket-2026.json` (pages copied
 * verbatim in October 2026, for another purpose), each through the rule parser and the calculator with no correction.
 * It measures how many lines are counted, left out or asked about, and says nothing of whether a figure is right:
 * [NutritionCalculatorTest] does that. The report goes to build/reports/nutrition-coverage.md. A copy of it as it was at
 * Stage 4A is docs/reports/stage-4a-coverage.md (78 counted, 41 left out, 57 asked); as it is since the wider table of
 * Stage 4E, docs/reports/stage-4e-coverage.md.
 *
 * The numbers are pinned, so that a change to the reader or the table shows here; they are not a target.
 */
class NutritionCoverageTest {
    @Test
    fun whatIsCountedLeftOutAndAskedOnRealRecipes() {
        val parser = RuleParser()
        val calc = NutritionCalculator()
        val recipes = Json.parseToJsonElement(File("../../testdata/eval/basket-2026.json").readText()).jsonArray.map { it.jsonObject }
        val rows = StringBuilder()
        val gaps = HashMap<Gap, Int>()
        val skips = HashMap<Skip, Int>()
        val how = HashMap<String, Int>()
        val asked = ArrayList<String>()
        val typical = ArrayList<String>()
        var lines = 0
        var counted = 0
        var noGaps = 0
        var complete = 0
        for (r in recipes) {
            val id = r.getValue("id").jsonPrimitive.content
            val us = r.getValue("group").jsonPrimitive.content == "us"
            val parsed = parser.parseLines(r.getValue("lines").jsonArray.map { it.jsonPrimitive.content })
            val n = calc.estimate(parsed, if (us) UnitLocale.US else UnitLocale.METRIC, r.getValue("servings").jsonPrimitive.intOrNull)
            lines += n.lines.size
            counted += n.counted.size
            if (n.toReview.isEmpty() && n.counted.isNotEmpty()) noGaps++
            if (n.complete(Nutrient.ENERGY)) complete++
            for (l in n.lines) {
                val said = l.line.raw.replace("|", "/").trim()
                when (val o = l.outcome) {
                    is Outcome.Unresolved -> {
                        gaps.merge(o.why, 1, Int::plus)
                        asked += "| $id | $said | ${o.why} |"
                    }
                    is Outcome.NotCounted -> skips.merge(o.why, 1, Int::plus)
                    is Outcome.Counted -> {
                        val by =
                            when {
                                o.portion?.ukOnly == true -> "a weight measured in UK shops"
                                Caveat.PORTION in o.caveats -> "a USDA portion weight"
                                Caveat.DENSITY in o.caveats -> "CoFID's specific gravity"
                                else -> "a weight in the recipe"
                            }
                        how.merge(by, 1, Int::plus)
                        val grams = o.grams?.rounded(1)?.toPlainString()
                        o.portion?.let {
                            val uk = "UK ${it.ukReport}: ${it.wording}, edible ${it.edibleProportion?.decimalText()}"
                            val by = if (it.ukOnly) uk else "FDC ${it.fdcId}: ${it.wording}"
                            typical += "| $id | $said | $grams g | $by |"
                        }
                    }
                }
            }
            rows.append(
                "| $id | ${r.getValue("source").jsonPrimitive.content} | ${n.lines.size} | ${n.counted.size} | ${n.omitted.size} | " +
                    "${n.notCounted.size - n.omitted.size} | ${n.toReview.size} | ${n.coverage(Nutrient.ENERGY)} |\n",
            )
        }
        val omitted = skips.filterKeys { !it.settled }.values.sum()
        val settled = skips.filterKeys { it.settled }.values.sum()
        val report =
            buildString {
                append("# Nutrition coverage on real recipes (the Stage 4A fifteen)\n\n")
                append("Written by `NutritionCoverageTest`. ${recipes.size} recipes, $lines lines, read by the rule parser, ")
                append("no corrections; ")
                append("reference `${calc.estimate(emptyList(), UnitLocale.METRIC, null).referenceVersion}`.\n\n")
                append("- Counted: $counted lines\n- Left out and listed, until you say that is right: $omitted lines\n")
                append("- Nothing in it (salt, water): $settled lines\n")
                append("- Asked about (\"Review N ingredients\"): ${gaps.values.sum()} lines\n")
                append("- Recipes with nothing asked: $noGaps of ${recipes.size}; ")
                append("of those, complete with nothing left out either: $complete\n\n")
                append("| Counted by | Lines |\n|---|---|\n")
                for ((k, v) in how.toSortedMap()) append("| $k | $v |\n")
                append("\n| Left out | Lines |\n|---|---|\n")
                for (s in Skip.entries) skips[s]?.let { append("| $s | $it |\n") }
                append("\n| Asked | Lines |\n|---|---|\n")
                for (g in Gap.entries) gaps[g]?.let { append("| $g | $it |\n") }
                append("\n| Recipe | Source | Lines | Counted | Left out | Nothing in it | Asked | Energy |\n")
                append("|---|---|---|---|---|---|---|---|\n").append(rows)
                append("\n## Every line counted by a typical weight\n\n")
                append("| Recipe | Line | Counted as | Typical weight |\n|---|---|---|---|\n")
                append(typical.joinToString("\n")).append("\n")
                append("\n## Every line asked about\n\n| Recipe | Line | Why |\n|---|---|---|\n")
                append(asked.joinToString("\n")).append("\n")
            }
        File("build/reports").mkdirs()
        File("build/reports/nutrition-coverage.md").writeText(report)
        assertEquals(15, recipes.size)
        assertEquals(lines, counted + omitted + settled + gaps.values.sum())
        assertEquals(PINNED, listOf(lines, counted, omitted, settled, gaps.values.sum(), noGaps, complete), report)
        // Counted without anything being asked, and never by a weight that is not the recipe's or a cited one.
        assertTrue(
            how.keys.all {
                it in setOf("a USDA portion weight", "a weight measured in UK shops", "CoFID's specific gravity", "a weight in the recipe")
            },
        )
    }

    /** One thing a person is imagined to have answered and ticked "Remember for other recipes" on. Not data: a made-up weight. */
    private data class Confirmed(
        val recipe: String,
        val line: String,
        val food: String? = null,
        val each: String? = null,
    )

    private fun basket() = Json.parseToJsonElement(File("../../testdata/eval/basket-2026.json").readText()).jsonArray.map { it.jsonObject }

    /**
     * The same fifteen recipes again, after a small set of answers were ticked "Remember for other recipes"
     * ([CONFIRMED]: explicitly simulated, every weight made up), and a handful of lines written for this test that say
     * the same things in other amounts, or nearly the same things. It counts questions, and says nothing of whether
     * any figure is right. The report goes to build/reports/nutrition-remembered.md; a copy is
     * docs/reports/stage-4a-remembered-coverage.md.
     */
    @Test
    fun theSameRecipesAgainWithASmallSetOfRememberedAnswers() {
        val parser = RuleParser()
        val calc = NutritionCalculator()
        val ref = NutritionReferenceLoader.default
        val recipes =
            basket().map { r ->
                val us = r.getValue("group").jsonPrimitive.content == "us"
                Triple(
                    r.getValue("id").jsonPrimitive.content,
                    parser.parseLines(r.getValue("lines").jsonArray.map { it.jsonPrimitive.content }),
                    if (us) UnitLocale.US else UnitLocale.METRIC,
                )
            }

        fun run(usual: Usual) = recipes.map { (id, lines, locale) -> id to calc.estimate(lines, locale, 4, NutritionEdits.NONE, usual) }
        val unaided = run(Usual.NONE)
        // Each simulated answer is made the way the screen makes it: from the line's own scope, or not at all.
        val seeds = HashMap<Pair<String, Int>, Confirmed>()
        val entries =
            CONFIRMED.map { c ->
                val l =
                    unaided.single { it.first == c.recipe }.second.lines
                        .singleOrNull { it.line.raw.replace('\u00a0', ' ').trim() == c.line }
                        ?: error("${c.recipe} has no line \"${c.line}\"")
                seeds[c.recipe to l.index] = c
                if (c.food != null) {
                    UsualEntry.food(l.memory.food!!, ref.food(c.food)!!)!!
                } else {
                    UsualEntry.weight(l.memory.weight!!, (l.outcome as Outcome.Unresolved).food!!, c.each!!)!!
                }
            }
        assertEquals(entries.size, entries.map { it.key }.toSet().size)
        val usual = Usual(entries)
        val again = run(usual)

        fun tally(all: List<Pair<String, RecipeNutrition>>) =
            listOf(
                all.sumOf { it.second.counted.size },
                all.sumOf { it.second.omitted.size },
                all.sumOf { it.second.notCounted.size - it.second.omitted.size },
                all.sumOf { it.second.toReview.size },
                all.count { it.second.toReview.isEmpty() },
            )
        // Lines answered by something remembered: those it was ticked on (answered once already), and any other.
        val answered =
            again.flatMap {
                    (id, n) ->
                n.lines.filter { it.memory.usedFood != null || it.memory.usedWeight != null }.map { id to it }
            }
        val onSeed = answered.filter { (id, l) -> (id to l.index) in seeds }
        val elsewhere = answered - onSeed.toSet()
        // What is still asked, by whether ticking "Remember" could ever spare the next recipe the same question.
        val residual = LinkedHashMap<String, MutableList<String>>()
        for ((id, n) in again) {
            for (l in n.toReview) {
                val o = l.outcome as Outcome.Unresolved
                val kind =
                    when {
                        o.why == Gap.NEEDS_WEIGHT && l.memory.weight?.learnable == true -> "A weight for one: can be remembered once said"
                        o.why == Gap.WHICH_FOOD && l.memory.food?.learnable == true -> "Which food: can be remembered once chosen"
                        o.why == Gap.UNKNOWN_FOOD ->
                            "A name the table doesn't know: remembered only if it is found in the table, else a label for that recipe"
                        o.why == Gap.ALTERNATIVE -> "One of two: for that recipe only, by design"
                        o.why == Gap.NO_AMOUNT -> "No amount given: for that recipe only, by design"
                        else -> "A range, a doubt, or a weight with its shell: for that recipe only, by design"
                    }
                residual.getOrPut(kind) { ArrayList() } += "| $id | ${l.line.raw.replace("|", "/").trim()} | ${o.why} |"
            }
        }
        // Written for this test: the same things in other amounts, and things that only look the same.
        val same = parser.parseLines(REPEATS)
        val near = parser.parseLines(NEAR_MISSES)
        val sameRun = calc.estimate(same, UnitLocale.METRIC, 4, NutritionEdits.NONE, usual)
        val nearRun = calc.estimate(near, UnitLocale.METRIC, 4, NutritionEdits.NONE, usual)
        val nearAlone = calc.estimate(near, UnitLocale.METRIC, 4)
        val sameAnswered =
            sameRun.lines.count { it.outcome !is Outcome.Unresolved && (it.memory.usedFood != null || it.memory.usedWeight != null) }
        val sameAsked = calc.estimate(same, UnitLocale.METRIC, 4).toReview.size
        val nearTouched = nearRun.lines.indices.count { nearRun.lines[it].outcome != nearAlone.lines[it].outcome }
        val before = tally(unaided)
        val after = tally(again)
        val report =
            buildString {
                append("# Remembered corrections on the same recipes (Stage 4A follow-up)\n\n")
                append("Written by `NutritionCoverageTest`. The fifteen recipes of `stage-4a-coverage.md`, read by the rule parser; ")
                append("reference `${ref.version}`. **Every weight here is made up for the simulation.** It counts questions asked, ")
                append("and says nothing about whether any figure is right.\n\n")
                append("## Unaided, as before\n\n")
                append("Counted ${before[0]}, left out ${before[1]}, nothing in it ${before[2]}, asked ${before[3]}; ")
                append("recipes with nothing asked: ${before[4]} of ${recipes.size}.\n\n")
                append("## ${entries.size} answers simulated as ticked \"Remember for other recipes\"\n\n")
                append("| Recipe | Line it was said on | Remembered as |\n|---|---|---|\n")
                for ((c, e) in CONFIRMED.zip(entries)) {
                    val what =
                        if (e.kind == UsualKind.FOOD) {
                            "\"${e.name}\" is ${e.foodName}"
                        } else {
                            "1 ${listOfNotNull(
                                e.size?.ifEmpty { null },
                                e.measure?.takeIf { it != "each" },
                                e.prep.joinToString(" ").ifEmpty { null },
                                e.name,
                            ).joinToString(" ")} = ${e.grams} g (${e.region})"
                        }
                    append("| ${c.recipe} | ${c.line} | $what |\n")
                }
                append("\n## The same fifteen recipes again\n\n")
                append("Counted ${after[0]}, left out ${after[1]}, nothing in it ${after[2]}, asked ${after[3]}; ")
                append("recipes with nothing asked: ${after[4]} of ${recipes.size}.\n\n")
                append("- Lines answered by something remembered: ${answered.size}\n")
                append("- Of those, the lines the answers were given on: ${onSeed.size}. Each was a question once, answered once; a ")
                append("correction kept for that recipe alone would have answered it there just the same.\n")
                append("- **Repeat questions genuinely avoided in these fifteen: ${elsewhere.size}.** No two of them ask about the ")
                append("same thing said the same way (\"4 eggs beaten\" and \"1 large egg\"; a cup of green onions \"chopped\" and ")
                append("\"finely sliced\"; \"2 tbsp milk\" and milk with a note about dairy-free), and nothing is matched nearly.\n")
                for ((id, l) in elsewhere) append("  - $id: ${l.line.raw.trim()}\n")
                append("\n## Lines written for this test: the same things in other amounts\n\n")
                append("Not real recipes. ${same.size} lines, $sameAsked of them asked about unaided; with the answers above, ")
                append("**$sameAnswered answered without a question**, ${sameRun.toReview.size} still asked.\n\n")
                append("| Line | Unaided | With what is remembered |\n|---|---|---|\n")
                val sameAlone = calc.estimate(same, UnitLocale.METRIC, 4)
                for (i in same.indices) append("| ${REPEATS[i]} | ${said(sameAlone.lines[i])} | ${said(sameRun.lines[i])} |\n")
                append("\n## Lines written for this test: things that only look the same\n\n")
                append("${near.size} lines; **$nearTouched changed by what is remembered**. Each reads exactly as it does unaided.\n\n")
                append("| Line | Reads as | Offered, not applied |\n|---|---|---|\n")
                for (i in near.indices) {
                    val offered = nearRun.lines[i].memory.offeredWeight ?: nearRun.lines[i].memory.offeredFood
                    append("| ${NEAR_MISSES[i]} | ${said(nearRun.lines[i])} | ${if (offered != null) "yes" else ""} |\n")
                }
                append("\n## What is still asked in the fifteen (${after[3]})\n\n")
                for ((kind, lines) in residual) {
                    append("### $kind (${lines.size})\n\n| Recipe | Line | Why |\n|---|---|---|\n")
                    append(lines.joinToString("\n")).append("\n\n")
                }
            }
        File("build/reports").mkdirs()
        File("build/reports/nutrition-remembered.md").writeText(report)
        // Unaided is the pinned run above, whatever is remembered for anyone.
        assertEquals(PINNED.subList(1, 5), before.subList(0, 4), report)
        assertEquals(REMEMBERED, after + listOf(answered.size, onSeed.size, elsewhere.size, sameAsked, sameAnswered, nearTouched), report)
        // Nothing remembered moves a line that is not answered by it: every other line reads as it did.
        for ((a, b) in unaided.zip(again)) {
            for (i in a.second.lines.indices) {
                val l = b.second.lines[i]
                if (l.memory.usedFood == null && l.memory.usedWeight == null) assertEquals(a.second.lines[i].outcome, l.outcome, l.line.raw)
            }
        }
        assertEquals(after[3], residual.values.sumOf { it.size })
    }

    private fun said(l: LineNutrition): String =
        when (val o = l.outcome) {
            is Outcome.Counted ->
                "counted, ${o.grams?.rounded(1)?.stripTrailingZeros()?.toPlainString()} g" +
                    o.caveats.filter {
                        it == Caveat.USUAL_WEIGHT || it == Caveat.USUAL_FOOD
                    }.joinToString("") { ", ${it.name.lowercase().replace('_', ' ')}" }
            is Outcome.NotCounted -> "left out (${o.why})"
            is Outcome.Unresolved -> "asked (${o.why})"
        }

    private companion object {
        /** Lines, counted, left out, nothing in it, asked, recipes with nothing asked, recipes complete unaided. */
        val PINNED = listOf(186, 100, 28, 10, 48, 0, 0)

        /**
         * With [CONFIRMED]: counted, left out, nothing in it, asked, recipes with nothing asked; lines answered by what is
         * remembered, of them the lines it was said on, and any other (a repeat avoided); of [REPEATS], asked unaided and
         * answered; of [NEAR_MISSES], changed.
         */
        val REMEMBERED = listOf(107, 29, 10, 40, 1, 8, 8, 0, 7, 7, 0)

        /** Simulated. A person's own answers would be their own; these only say where an answer would be used. */
        val CONFIRMED =
            listOf(
                Confirmed("bk-01", "2 chicken breasts finely sliced", each = "150"),
                Confirmed("bk-01", "8 tortillas", each = "62"),
                Confirmed("bk-04", "4 eggs beaten", each = "50"),
                Confirmed("bk-04", "2 tbsp milk", food = "whole_milk"),
                Confirmed("bk-07", "1 large egg", each = "58"),
                Confirmed("bk-07", "pepper", food = "black_pepper"),
                Confirmed("bk-14", "1/2 cup chopped green onions", each = "50"),
                Confirmed("bk-15", "1 tablespoon brown sugar (more to taste)", each = "13"),
            )
        val REPEATS =
            listOf(
                "2 eggs",
                "6 eggs, lightly beaten",
                "3 chicken breasts, diced",
                "4 tortillas",
                "300ml milk",
                "1 large egg, beaten",
                "1 tbsp milk",
            )
        val NEAR_MISSES =
            listOf(
                "2 medium eggs", "2 duck eggs", "2 eggs (optional)", "2 eggs or 3 egg whites", "2 cooked chicken breasts",
                "1 cup diced chicken breast", "2 chicken breasts (about 300g)", "2 chicken breast fillets", "500g chicken breast",
                "2 corn tortillas", "125ml oat milk", "125ml milk (dairy-free)", "2 tbsp brown sugar",
            )
    }
}
