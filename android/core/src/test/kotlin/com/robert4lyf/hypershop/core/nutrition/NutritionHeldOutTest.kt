package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * What the estimate can say, unaided, about eighteen UK batch-cooking recipes it was not written against
 * (`testdata/eval/nutrition-held-out-2026.json`: real pages gathered in 2026 for the ingredient parser, chosen here by
 * their titles alone and frozen before any food or name was added for Stage 4E; `nutrition-held-out-2026-SOURCES.md`).
 * Each goes through the rule parser and the calculator with no correction and nothing remembered. It counts lines
 * counted, left out and asked about; it says nothing of whether a figure is right. The report goes to
 * build/reports/nutrition-held-out.md, and a copy of it is docs/reports/stage-4e-held-out.md.
 *
 * The numbers are pinned so that a change shows here; they are not a target. Held out until [4E-3], and not since: see
 * [PINNED].
 */
class NutritionHeldOutTest {
    @Test
    fun whatIsCountedLeftOutAndAskedOnRecipesItWasNotWrittenAgainst() {
        val parser = RuleParser()
        val calc = NutritionCalculator()
        val recipes =
            Json.parseToJsonElement(File("../../testdata/eval/nutrition-held-out-2026.json").readText()).jsonArray.map { it.jsonObject }
        val rows = StringBuilder()
        val gaps = HashMap<Gap, Int>()
        val skips = HashMap<Skip, Int>()
        val asked = ArrayList<String>()
        val left = ArrayList<String>()
        var lines = 0
        var counted = 0
        var noGaps = 0
        for (r in recipes) {
            val id = r.getValue("id").jsonPrimitive.content
            val parsed = parser.parseLines(r.getValue("lines").jsonArray.map { it.jsonPrimitive.content })
            val n = calc.estimate(parsed, UnitLocale.METRIC, null)
            lines += n.lines.size
            counted += n.counted.size
            if (n.toReview.isEmpty() && n.counted.isNotEmpty()) noGaps++
            for (l in n.lines) {
                val said = l.line.raw.replace("|", "/").trim()
                when (val o = l.outcome) {
                    is Outcome.Unresolved -> {
                        gaps.merge(o.why, 1, Int::plus)
                        asked += "| $id | $said | ${o.why} |"
                    }
                    is Outcome.NotCounted -> {
                        skips.merge(o.why, 1, Int::plus)
                        if (!o.why.settled) left += "| $id | $said | ${o.why} |"
                    }
                    is Outcome.Counted -> Unit
                }
            }
            val page = r.getValue("url").jsonPrimitive.content.trimEnd('/').substringAfterLast('/')
            val settledHere = n.notCounted.size - n.omitted.size
            rows.append("| $id | ${r.getValue("site").jsonPrimitive.content}: $page | ${n.lines.size} | ${n.counted.size} | ")
            rows.append("${n.omitted.size} | $settledHere | ${n.toReview.size} |\n")
        }
        val omitted = skips.filterKeys { !it.settled }.values.sum()
        val settled = skips.filterKeys { it.settled }.values.sum()
        val report =
            buildString {
                append("# Nutrition coverage on held-out UK batch-cooking recipes\n\n")
                append("Written by `NutritionHeldOutTest`. ${recipes.size} recipes, $lines lines, read by the rule parser, ")
                append(
                    "no corrections, nothing remembered; reference `${calc.estimate(
                        emptyList(),
                        UnitLocale.METRIC,
                        null,
                    ).referenceVersion}`.\n\n",
                )
                append("- Counted: $counted lines\n- Left out and listed, until you say that is right: $omitted lines\n")
                append("- Nothing in it (salt, water): $settled lines\n")
                append("- Asked about: ${gaps.values.sum()} lines\n")
                append("- Recipes with nothing asked: $noGaps of ${recipes.size}\n\n")
                append("| Left out | Lines |\n|---|---|\n")
                for (s in Skip.entries) skips[s]?.let { append("| $s | $it |\n") }
                append("\n| Asked | Lines |\n|---|---|\n")
                for (g in Gap.entries) gaps[g]?.let { append("| $g | $it |\n") }
                append("\n| Recipe | Page | Lines | Counted | Left out | Nothing in it | Asked |\n|---|---|---|---|---|---|---|\n")
                append(rows)
                append("\n## Every line asked about\n\n| Recipe | Line | Why |\n|---|---|---|\n")
                append(asked.joinToString("\n")).append("\n")
                append("\n## Every line left out and listed\n\n| Recipe | Line | Why |\n|---|---|---|\n")
                append(left.joinToString("\n")).append("\n")
            }
        File("build/reports").mkdirs()
        File("build/reports/nutrition-held-out.md").writeText(report)
        assertEquals(18, recipes.size)
        assertEquals(lines, counted + omitted + settled + gaps.values.sum())
        assertEquals(PINNED, listOf(lines, counted, omitted, settled, gaps.values.sum(), noGaps), report.substringBefore("| Left out"))
    }

    private companion object {
        /**
         * Lines, counted, left out, nothing in it, asked, recipes with nothing asked. On the table as it was before Stage
         * 4E (`cofid2021-819969d7bbfb`) the same run gave 203, 87, 45, 0, 71, 0: docs/reports/stage-4e-held-out-before.md.
         * [4E-1] had 105 counted and 59 asked: one of the 105 was a side of an "A or B" line wrongly read as the other
         * side (pearl onions as shallots), found by reading this report and put right in [4E-2]: 104, 39 and 60, the last
         * figures of a set nothing was added for. Since [4E-3] it is not held out: a few common names seen to be asked
         * about here were added (celery sticks, a tin of plum tomatoes, fresh egg lasagne sheets, lardons), and this is a
         * regression count, not a measure of how new recipes would fare.
         */
        val PINNED = listOf(203, 108, 40, 0, 55, 0)
    }
}
