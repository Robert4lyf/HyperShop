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
 * [NutritionCalculatorTest] does that. The report goes to build/reports/nutrition-coverage.md, and a copy of it is
 * docs/reports/stage-4a-coverage.md.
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
                                Caveat.PORTION in o.caveats -> "a USDA portion weight"
                                Caveat.DENSITY in o.caveats -> "CoFID's specific gravity"
                                else -> "a weight in the recipe"
                            }
                        how.merge(by, 1, Int::plus)
                        val grams = o.grams?.rounded(1)?.toPlainString()
                        o.portion?.let { typical += "| $id | $said | $grams g | FDC ${it.fdcId}: ${it.wording} |" }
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
                append("# Nutrition coverage on real recipes (Stage 4A)\n\n")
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
                append("\n## Every line counted by a typical weight\n\n| Recipe | Line | Counted as | USDA portion |\n|---|---|---|---|\n")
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
        assertTrue(how.keys.all { it in setOf("a USDA portion weight", "CoFID's specific gravity", "a weight in the recipe") })
    }

    private companion object {
        /** Lines, counted, left out, nothing in it, asked, recipes with nothing asked, recipes complete unaided. */
        val PINNED = listOf(186, 78, 41, 10, 57, 0, 0)
    }
}
