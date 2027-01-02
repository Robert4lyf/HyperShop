package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [4E-4] A pack's figures per 100 g are never multiplied by a tin that was drained: what is left of it is asked for. A
 * tin whose contents are all eaten goes by its own weight, and a drained weight the recipe gives is used as it is.
 */
class NutritionTinLabelTest {
    private val parser = RuleParser()
    private val calc = NutritionCalculator()

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private val pack = LabelEdit(LabelBasis.PER_100G, "120", "8")

    private fun one(
        text: String,
        edit: (LineEdit) -> LineEdit = { it.copy(label = pack) },
    ): LineNutrition {
        val lines = parser.parseLines(listOf(text))
        val key = RecipeIdentity.keys(lines, UnitLocale.METRIC).single()
        val edits = NutritionEdits(lines = listOf(edit(LineEdit(key.hash, key.nth, key.of))))
        assertNull(edits.problem())
        return calc.estimate(lines, UnitLocale.METRIC, 4, NutritionEdits.decode(edits.encode())!!).lines.single()
    }

    private fun grams(l: LineNutrition) = (l.outcome as Outcome.Counted).grams

    private fun kcal(l: LineNutrition) = ((l.outcome as Outcome.Counted).shares.getValue(Nutrient.ENERGY) as Share.Known).amount

    private fun asked(l: LineNutrition) = (l.outcome as Outcome.Unresolved).why

    private val beans = "400g can black beans drained but not rinsed"

    @Test
    fun aDrainedTinsLabelIsNotMultipliedByTheWholeTin() {
        // No weight given: not 480 kcal for 400 g, and not a ratio of anything. Asked.
        val l = one(beans)
        assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, asked(l))
        assertNull(l.writtenGrams)
        assertTrue(l.tinDrained)
        // The 240 g off the same label: 288 kcal, as it is and not drained again.
        val said = one(beans) { it.copy(label = pack, grams = "240") }
        assertEquals(listOf(x("240"), x("288")), listOf(grams(said), kcal(said)))
        // Figures per portion never went by the tin.
        assertEquals(x("240"), kcal(one(beans) { it.copy(label = LabelEdit(LabelBasis.PER_PORTION, "120", "8", portions = "2")) }))
    }

    @Test
    fun whicheverWayATinIsDrainedItIsAsked() {
        for (text in listOf(
            "400g can black beans",
            "2 x 400g cans black beans, drained and rinsed",
            "400g canned black beans",
            "400g can chickpeas, drained",
            "400g can chickpeas",
            "400g can zorb beans, drained",
            "240g can zorb beans, drained",
            "1 x 160g can tuna in spring water, drained",
            "700g jar chickpeas, drained",
            "700g jar chickpeas",
            "400g black beans, 240g drained",
            "400g black beans, drained",
        )) {
            val l = one(text)
            assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, asked(l), text)
            assertNull(l.writtenGrams, text)
            assertEquals(x("288"), kcal(one(text) { it.copy(label = pack, grams = "240") }), text)
        }
        // A tin of something the table doesn't know, and nothing said of draining it: nobody can say. A weight is asked.
        val unknown = one("400g can zorb")
        assertEquals(Gap.NEEDS_WEIGHT, asked(unknown))
        assertFalse(unknown.tinDrained)
    }

    @Test
    fun aDrainedWeightTheRecipeGivesIsUsedAsItIs() {
        for (text in listOf(
            "240g drained black beans",
            "400g can black beans (240g drained weight)",
            "400g can black beans (240g drained)",
            "240g drained zorb beans",
        )) {
            val l = one(text)
            assertEquals(listOf(x("240"), x("288")), listOf(grams(l), kcal(l)), text)
            assertEquals(x("240"), l.writtenGrams, text)
        }
    }

    @Test
    fun aTinThatIsAllEatenGoesByItsOwnWeight() {
        for (text in listOf("400g can chopped tomatoes", "1 x 400g tin plum tomatoes", "400g tin baked beans")) {
            assertEquals(listOf(x("400"), x("480")), one(text).let { listOf(grams(it), kcal(it)) }, text)
        }
        // And so does a weight that is no tin's, or a jar of what is not drained.
        assertEquals(x("400"), grams(one("400g zorb paste")))
        assertEquals(x("500"), grams(one("500g jar zorb sauce")))
        assertEquals(x("200"), grams(one("200g chickpeas")))
    }

    @Test
    fun aChosenSideIsHeldToTheSame() {
        val text = "400g can black beans, drained or 300g zorb paste"
        val sides = calc.estimate(parser.parseLines(listOf(text)), UnitLocale.METRIC, 4).lines.single().options.map { it.text }
        assertEquals(2, sides.size)
        assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, asked(one(text) { it.copy(option = sides[0], label = pack) }))
        assertEquals(x("288"), kcal(one(text) { it.copy(option = sides[0], label = pack, grams = "240") }))
        assertEquals(x("360"), kcal(one(text) { it.copy(option = sides[1], label = pack) }))
        // The same 400 g on the outside of both, one drained and one not: with no side chosen, neither is taken.
        assertEquals(Gap.ALTERNATIVE, asked(one("400g can chopped tomatoes or black beans")))
        assertEquals(Gap.ALTERNATIVE, asked(one("400g can black beans or chopped tomatoes")))
    }

    @Test
    fun aDrainedWeightSaidOfAnotherAmountIsNotSaidOfTheLines() {
        // "240g drained" is not what the 400 g is.
        val l = calc.estimate(parser.parseLines(listOf("400g black beans, 240g drained")), UnitLocale.METRIC, 4).lines.single()
        assertTrue((l.outcome as? Outcome.Counted)?.grams != x("400"))
    }
}
