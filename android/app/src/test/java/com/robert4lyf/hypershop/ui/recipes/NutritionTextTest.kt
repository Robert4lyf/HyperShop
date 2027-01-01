package com.robert4lyf.hypershop.ui.recipes

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.NutritionReference
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What the card says where the real food table has no such food to try it on: a made-up table of three foods, per
 * 100 g. "trace": energy a trace, protein not known, fat 5. "fatonly": energy and protein not known, fat 5, fibre 2.
 * "nothing": no figure at all. The wording is what is tested; the figures are made up and are in no shipped table.
 */
class NutritionTextTest {
    private val table =
        NutritionReference.parse(
            listOf(
                "#version\ttest-1",
                "F\ttrace\t\t\ttrace\tplain\tyes\t\tTr\tN\t5.0\t\t\t\t\t\t\t",
                "F\tfatonly\t\t\tfatonly\tplain\tyes\t\tN\tN\t5.0\t\t\t\t2.0\t\t\t",
                "F\tnothing\t\t\tnothing\tplain\tyes\t\t\t\t\t\t\t\t\t\t\t",
                "N\ttracefood\ttrace",
                "N\tfatfood\tfatonly",
                "N\tnofood\tnothing",
            ).joinToString("\n"),
        )
    private val parser = RuleParser()

    private fun summary(vararg lines: String) =
        NutritionCalculator(table).estimate(parser.parseLines(lines.toList()), UnitLocale.METRIC, 4).let { it to NutritionText.summary(it) }

    @Test
    fun energyThatIsOnlyATraceIsATraceAndNotNoughtKilocalories() {
        val (n, s) = summary("100g tracefood")
        assertEquals(Coverage.COMPLETE, n.coverage(Nutrient.ENERGY))
        assertEquals("Partial estimate: a trace of energy · protein not known", s.figures)
        assertFalse("0 kcal" in s.figures!!)
        assertEquals("Estimated nutrition per portion: partial estimate, a trace of energy, protein not known.", s.spoken)
        // 5 g of fat in 100 g, for four.
        assertEquals(listOf("Fat" to "About 1.3 g", "Carbohydrate" to "Not known", "Fibre" to "Not known"), s.details)
    }

    @Test
    fun withNeitherEnergyNorProteinWhatIsKnownIsStillShown() {
        val (n, s) = summary("100g fatfood")
        assertEquals(Coverage.NONE, n.coverage(Nutrient.ENERGY))
        assertEquals(Coverage.NONE, n.coverage(Nutrient.PROTEIN))
        // Not "Not worked out yet": its fat and fibre are worked out, and its energy is said not to be.
        assertEquals("Partial estimate: energy not known · protein not known", s.figures)
        assertEquals(listOf("Fat" to "About 1.3 g", "Carbohydrate" to "Not known", "Fibre" to "About 0.5 g"), s.details)
        assertEquals("Estimated nutrition per portion: partial estimate, energy not known, protein not known.", s.spoken)
    }

    @Test
    fun withNothingKnownAtAllItIsNotWorkedOutAndShowsNoFigure() {
        val (n, s) = summary("100g nofood")
        assertEquals(1, n.counted.size)
        assertNull(s.figures)
        assertEquals(emptyList<Pair<String, String>>(), s.details)
        assertEquals("Estimated nutrition per portion: not worked out yet.", s.spoken)
    }

    @Test
    fun aTraceAmongRealFiguresAddsNothingAndIsNotMentionedInTheHeadline() {
        // 100 g of each: energy a trace and "N"; fat 5 + 5.
        val (_, s) = summary("100g tracefood", "100g fatfood")
        assertEquals("Partial estimate: a trace of energy · protein not known", s.figures)
        assertEquals("About 2.5 g", s.details.first().second)
    }

    /** Stage 4E: whose figures, which side was chosen, and what a tin is asked for. The shipped table, for the wording. */
    @Test
    fun aLineSaysWhoseFiguresWhichSideAndWhatATinNeeds() {
        val calc = NutritionCalculator()
        val recipe =
            parser.parseLines(
                listOf("350g passata", "400g can black beans", "2 potatoes", "1 tbsp vegetable or sunflower oil", "50g tomato puree"),
            )
        val n = calc.estimate(recipe, UnitLocale.METRIC, 4)
        // A food that is not CoFID's says so, where CoFID's own name for something else is close ("Tomato puree").
        assertEquals("Tomato, puree, canned (USDA) · 350 g · 122 kcal", NutritionText.status(n.lines[0]))
        assertEquals("Tomato puree · 50 g · 34 kcal", NutritionText.status(n.lines[4]))
        val passata = (n.lines[0].outcome as Outcome.Counted).food!!
        assertEquals("USDA FoodData Central 2685582. US figures: a UK product may differ.", NutritionText.foodSource(passata))
        assertEquals("CoFID 2021, 13-531", NutritionText.foodSource((n.lines[4].outcome as Outcome.Counted).food!!))
        // A tin is asked for what its label says is in it, drained.
        assertEquals("Needs its drained weight", NutritionText.status(n.lines[1]))
        // A weight measured in UK shops says what was measured, how much of it is eaten, and by whom.
        val potato = (n.lines[2].outcome as Outcome.Counted).portion!!
        assertEquals(
            "UK typical weight: 161.2 g whole, 0.85 of it eaten, 137.02 g. Department of Health, Nutrient analysis of fruit and " +
                "vegetables: sampling report, 2013.",
            NutritionText.source(potato),
        )
        // One of two: asked; chosen, the line says which side it is before anything else.
        assertEquals("One of two: which?", NutritionText.status(n.lines[3]))
        val key = n.lines[3].key
        val chosen =
            NutritionEdits(
                lines = listOf(LineEdit(key.hash, key.nth, key.of, option = "1 tbsp sunflower oil")),
            )
        assertEquals(
            "1 tbsp sunflower oil · Oil, sunflower · 13.8 g · 124 kcal · typical weight, yours",
            NutritionText.status(calc.estimate(recipe, UnitLocale.METRIC, 4, chosen).lines[3]),
        )
        assertFalse("USDA FoodData Central" !in NutritionText.SOURCE || "UK government" !in NutritionText.SOURCE)
    }
}
