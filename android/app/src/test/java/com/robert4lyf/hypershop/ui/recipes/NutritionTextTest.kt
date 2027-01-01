package com.robert4lyf.hypershop.ui.recipes

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionReference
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
}
