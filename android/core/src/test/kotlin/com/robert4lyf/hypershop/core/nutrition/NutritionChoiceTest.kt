package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [4E-3] What is said of an "A or B" line is said of the side that was chosen, and of no other: a label's figures, a
 * weight, a food, "count it". Each side here has an amount of its own, so that taking the wrong one shows in the sum.
 */
class NutritionChoiceTest {
    private val parser = RuleParser()
    private val calc = NutritionCalculator()

    private fun x(s: String) = Exact.parseCell(s)!!

    private fun estimate(
        text: String,
        edit: (LineEdit) -> LineEdit = { it },
    ): LineNutrition {
        val lines = parser.parseLines(listOf(text))
        val key = RecipeIdentity.keys(lines, UnitLocale.METRIC).single()
        val said = edit(LineEdit(key.hash, key.nth, key.of))
        val edits = NutritionEdits(lines = listOfNotNull(said.takeUnless { it.isEmpty }))
        assertNull(edits.problem())
        // As it is kept, and as it comes back.
        return calc.estimate(lines, UnitLocale.METRIC, 4, NutritionEdits.decode(edits.encode())!!).lines.single()
    }

    private fun kcal(l: LineNutrition) = ((l.outcome as Outcome.Counted).shares.getValue(Nutrient.ENERGY) as Share.Known).amount

    private fun gap(l: LineNutrition) = (l.outcome as Outcome.Unresolved).why

    private val per100 = LabelEdit(LabelBasis.PER_100G, "300", "10")
    private val perPortion = LabelEdit(LabelBasis.PER_PORTION, "90", "3", portions = "2")

    /** 200 g of one or 50 g of the other, neither in any table; and the same line the other way round. */
    private val line = "200g zorb paste or 50g quix paste"
    private val turned = "50g quix paste or 200g zorb paste"

    @Test
    fun aLabelPer100gIsOfTheChosenSidesOwnWeight() {
        for (text in listOf(line, turned)) {
            val zorb = estimate(text) { it.copy(option = "200g zorb paste", label = per100) }
            assertEquals(listOf(x("600"), x("200")), listOf(kcal(zorb), (zorb.outcome as Outcome.Counted).grams), text)
            assertEquals("200g zorb paste", zorb.option?.text)
            val quix = estimate(text) { it.copy(option = "50g quix paste", label = per100) }
            assertEquals(listOf(x("150"), x("50")), listOf(kcal(quix), (quix.outcome as Outcome.Counted).grams), text)
            assertEquals(x("50"), quix.writtenGrams)
            assertEquals("50g quix paste", quix.option?.text)
            // A weight of your own is the weight, whichever side; and a label per portion never reads the line's.
            val own = estimate(text) { it.copy(option = "50g quix paste", label = per100, grams = "80") }
            assertEquals(x("240"), kcal(own), text)
            assertEquals(x("180"), kcal(estimate(text) { it.copy(option = "50g quix paste", label = perPortion) }), text)
        }
    }

    @Test
    fun aLabelWithNoSideChosenNeverTakesTheFirstSidesWeight() {
        for (text in listOf(line, turned)) {
            val l = estimate(text) { it.copy(label = per100) }
            assertEquals(Gap.ALTERNATIVE, gap(l), text)
            assertEquals(2, (l.outcome as Outcome.Unresolved).choices.size)
            assertNull(l.writtenGrams)
            // Nothing in these depends on which side it was: kept before there was a choice to make, they stand.
            assertEquals(x("240"), kcal(estimate(text) { it.copy(label = per100, grams = "80") }), text)
            assertEquals(x("180"), kcal(estimate(text) { it.copy(label = perPortion) }), text)
        }
        // One weight for both sides is no doubt about the weight.
        assertEquals(x("600"), kcal(estimate("200g zorb or quix paste") { it.copy(label = per100) }))
    }

    @Test
    fun aFoodChosenBeforeThereWasAChoiceStandsOnlyWhereTheWeightIsNotInDoubt() {
        assertEquals(Gap.ALTERNATIVE, gap(estimate(line) { it.copy(food = "miso") }))
        assertEquals(x("158.4"), kcal(estimate(line) { it.copy(food = "miso", grams = "80") }))
        assertEquals(x("396"), kcal(estimate("200g zorb or quix paste") { it.copy(food = "miso") }))
    }

    @Test
    fun aChoiceTheLineNoLongerHasTakesNothingWithItToAnotherSide() {
        // As after a new table or a new reading of the line: the side that was chosen is not one of its sides now.
        val gone = "60g quix paste"
        for (said in listOf<(LineEdit) -> LineEdit>(
            { it.copy(option = gone) },
            { it.copy(option = gone, grams = "80", food = "miso") },
            { it.copy(option = gone, grams = "80") },
            { it.copy(option = gone, label = per100) },
            { it.copy(option = gone, label = per100, grams = "80") },
            { it.copy(option = gone, label = perPortion) },
            { it.copy(option = gone, include = true) },
        )) {
            val l = estimate(line, said)
            assertEquals(Gap.ALTERNATIVE, gap(l))
            assertEquals(listOf("200g zorb paste", "50g quix paste"), l.options.map { it.text })
            assertTrue(l.choiceGone)
            assertNull(l.option)
        }
        // Nor where the line has no sides at all any more: asked, not read as if nothing had been chosen.
        for (text in listOf("200g cheddar", "200g linguine or other long pasta", "200g fresh or frozen peas")) {
            val l = estimate(text) { it.copy(option = gone, grams = "80") }
            assertEquals(Gap.ALTERNATIVE, gap(l), text)
            assertTrue(l.choiceGone, text)
        }
        // Left out altogether is of the line, whatever was chosen.
        val out = estimate(line) { it.copy(excluded = true) }
        assertEquals(Skip.EXCLUDED, (out.outcome as Outcome.NotCounted).why)
        assertFalse(out.choiceGone)
    }

    @Test
    fun anOptionalChoiceIsStillOptionalOnceASideIsChosen() {
        val text = "10g butter or 20g olive oil (optional)"
        val sides = estimate(text).options.map { it.text }
        assertEquals(2, sides.size)
        for (i in 0..1) {
            val chosen = estimate(text) { it.copy(option = sides[i]) }
            assertEquals(Skip.OPTIONAL, (chosen.outcome as Outcome.NotCounted).why, sides[i])
            assertEquals(sides[i], chosen.option?.text)
            // Counted when you say so, and then that side's own weight.
            val counted = estimate(text) { it.copy(option = sides[i], include = true) }.outcome as Outcome.Counted
            assertEquals(listOf(x("10"), x("20"))[i], counted.grams)
        }
        // "Count it" with no side chosen: which one?
        assertEquals(Gap.ALTERNATIVE, gap(estimate(text) { it.copy(include = true) }))
    }

    @Test
    fun aChoiceOfSeasoningsIsLeftOutAndNeverCountedAsItsFirst() {
        // Each side has a spoon weight of its own; the first is not taken for being first.
        val either = listOf("1 tsp paprika or 1 tbsp dried oregano", "1 tsp dried thyme or 1 tbsp fresh thyme", "1 tsp paprika or cayenne")
        for (text in either) {
            val l = estimate(text)
            assertEquals(Skip.SEASONING, (l.outcome as Outcome.NotCounted).why, text)
            assertEquals(2, l.options.size, text)
        }
        val paprika = estimate("1 tsp paprika or 1 tbsp dried oregano") { it.copy(option = "1 tsp paprika") }
        assertEquals("spice_paprika", (paprika.outcome as Outcome.Counted).food?.id)
    }

    @Test
    fun choosingASideSettlesWhichAndNoOtherDoubtAboutIt() {
        // A heaped spoon is a doubt of its own, and a tap on the side says nothing about how heaped it was.
        val text = "1 heaped tbsp honey or 2 tbsp golden syrup"
        assertEquals(Gap.CHECK, gap(estimate(text) { it.copy(option = "1 heaped tbsp honey") }))
    }

    @Test
    fun aFirstSideThatIsAFoodByItselfIsStillWhatTheLineSaysItIs() {
        // "Chicken" is a food, and 500 ml of it is not what this line says.
        val stock = estimate("500ml chicken or vegetable stock")
        assertEquals(listOf("500ml chicken stock", "500ml vegetable stock"), stock.options.map { it.text })
        val chosen = estimate("500ml chicken or vegetable stock") { it.copy(option = "500ml chicken stock") }
        assertEquals("chicken_stock", (chosen.outcome as Outcome.Counted).food?.id)
        // Two whole things keep their own names.
        for ((text, sides) in listOf(
            "1 tbsp butter or olive oil" to listOf("1 tbsp butter", "1 tbsp olive oil"),
            "200g tomatoes or tomato puree" to listOf("200g tomatoes", "200g tomato puree"),
            "100g milk or 50g milk chocolate" to listOf("100g milk", "50g milk chocolate"),
        )) {
            assertEquals(sides, estimate(text).options.map { it.text }, text)
        }
    }

    @Test
    fun twoSidesThatAreTheSameThingAreAnOrdinaryLine() {
        val peas = estimate("200g fresh or frozen peas")
        assertTrue(peas.options.isEmpty() && peas.option == null)
        assertEquals(x("200"), peas.writtenGrams)
        assertEquals(x("150"), (estimate("200g fresh or frozen peas") { it.copy(grams = "150") }.outcome as Outcome.Counted).grams)
        assertEquals(x("600"), kcal(estimate("200g fresh or frozen peas") { it.copy(label = per100) }))
    }
}
