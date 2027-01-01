package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [4E-3] What a tin's label said was left of it drained, remembered because you ticked it: for that food and that size
 * of tin, and only ever offered. Nothing is drained by it unasked, and no other tin is guessed from it.
 */
class NutritionTinTest {
    private val parser = RuleParser()
    private val calc = NutritionCalculator()
    private val ref = NutritionReferenceLoader.default

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private fun one(
        text: String,
        usual: Usual = Usual.NONE,
        grams: String? = null,
        locale: UnitLocale = UnitLocale.METRIC,
    ): LineNutrition {
        val lines = parser.parseLines(listOf(text))
        val key = RecipeIdentity.keys(lines, locale).single()
        val edits = NutritionEdits(lines = listOfNotNull(grams?.let { LineEdit(key.hash, key.nth, key.of, grams = it) }))
        return calc.estimate(lines, locale, 4, edits, usual).lines.single()
    }

    private val beans = ref.food("black_beans_canned_drained")!!
    private val tin = UsualEntry.weight(one("400g can black beans, drained").memory.weight!!, beans, "240")!!
    private val usual = Usual(listOf(tin))

    @Test
    fun itIsOfferedForTheSameFoodAndTinAndNeverUsedByItself() {
        assertNull(tin.problem())
        assertEquals(listOf("tin", "400", "240", "black_beans_canned_drained"), listOf(tin.measure, tin.tin, tin.grams, tin.food))
        // However the line says it was rinsed, and however many: the same tin, offered, and still asked.
        val same = listOf("400g can black beans drained but not rinsed" to "1", "2 x 400g cans black beans drained and rinsed" to "2")
        for ((text, n) in same) {
            val l = one(text, usual)
            assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, (l.outcome as Outcome.Unresolved).why, text)
            assertEquals(tin, l.memory.offeredWeight, text)
            assertNull(l.memory.usedWeight, text)
            assertEquals(x(n), l.memory.weight!!.count, text)
        }
        // Put in and saved it is that recipe's weight: 480 g, as it is, and not drained again.
        val said = one("2 x 400g cans black beans drained and rinsed", usual, grams = "480").outcome as Outcome.Counted
        assertEquals(listOf(x("480"), setOf(Caveat.CORRECTED)), listOf(said.grams, said.caveats))
    }

    @Test
    fun noOtherTinIsGuessedFromIt() {
        for (text in listOf(
            "300g can black beans, drained", "1 tin black beans", "400g can pinto beans, drained", "400g dried black beans",
            "400g can black beans (240g drained weight)", "400g can black beans, drained (optional)", "240g drained black beans",
            "400g can chickpeas, drained", "400g can black beans or kidney beans",
        )) {
            val l = one(text, usual)
            assertNull(l.memory.offeredWeight, text)
            assertEquals(one(text).outcome, l.outcome, text)
        }
        // An American recipe's tins are another region's, as its cups are.
        assertNull(one("400g can black beans, drained", usual, locale = UnitLocale.US).memory.offeredWeight)
        // Where the table has the food's own proportion there is nothing to ask, and nothing to remember.
        assertNull(one("400g can chickpeas, drained").memory.weight)
        assertNull(UsualEntry.weight(one("400g can black beans").memory.weight!!, ref.food("chickpeas_canned_drained")!!, "240"))
    }

    @Test
    fun itIsLearntOnlyFromExactlyWhatWasSaid() {
        val l = one("400g can black beans, drained", grams = "240")
        assertTrue(calc.mayRemember(l, tin))
        assertFalse(calc.mayRemember(one("400g can black beans, drained"), tin))
        assertFalse(calc.mayRemember(one("300g can black beans, drained", grams = "240"), tin))
        // A label's drained weight is some of the tin, and never more than it.
        assertNull(UsualEntry.weight(l.memory.weight!!, beans, "401"))
        assertNotNull(UsualEntry.weight(l.memory.weight!!, beans, "400"))
        val sizes = listOf(null, "0", "x", "9999").map { tin.copy(tin = it) }
        val others = listOf(tin.copy(measure = "each"), tin.copy(state = "RAW"), tin.copy(size = "large"))
        for (bad in sizes + others) assertNotNull(bad.problem(), bad.toString())
    }

    @Test
    fun itIsKeptAsItIsAndWhatWasKeptBeforeReadsAsItDid() {
        assertEquals(tin, UsualEntry.decode(tin.encode()))
        assertEquals(tin.key, UsualEntry.decode(tin.encode())!!.key)
        assertNotEquals(tin.key, tin.copy(tin = "300", grams = "180").key)
        // An entry of before: no tin in its text or its key, and the same bytes when it is kept again.
        val old = UsualEntry.weight(one("2 chicken breasts").memory.weight!!, ref.food("chicken_breast_raw")!!, "150")!!
        assertFalse("tin" in old.encode())
        assertEquals(UsualEntry.weightKey(old.said, old.food, "each", "", emptyList()), old.key)
    }

    @Test
    fun aTableWithAnotherFoodUnderTheIdIsNotOfferedIt() {
        val text = NutritionReferenceLoader::class.java.getResourceAsStream("/nutrition/reference.tsv")!!.bufferedReader().readText()
        val moved = text.replace("U\tblack_beans_canned_drained\t2644285\t", "U\tblack_beans_canned_drained\t1\t")
        assertNotEquals(text, moved)
        val lines = parser.parseLines(listOf("400g can black beans, drained"))
        val later = NutritionCalculator(NutritionReference.parse(moved)).estimate(lines, UnitLocale.METRIC, 4, NutritionEdits.NONE, usual)
        assertNull(later.lines.single().memory.offeredWeight)
    }

    @Test
    fun aFewCommonNamesAreReadForWhatTheyAre() {
        val celery = one("1 celery stick, finely chopped").outcome as Outcome.Counted
        assertEquals(listOf("celery", x("40")), listOf(celery.food!!.id, celery.grams))
        assertEquals(one("2 sticks celery").outcome, one("2 celery sticks").outcome)
        // Plum tomatoes are fresh or tinned; in a tin, they are the tinned ones. Loose, it is still a question.
        assertEquals("canned_tomatoes", (one("1 x 400g tin of plum tomatoes").outcome as Outcome.Counted).food!!.id)
        assertEquals(Gap.WHICH_FOOD, (one("400g plum tomatoes").outcome as Outcome.Unresolved).why)
        assertEquals("fresh_pasta_raw", (one("500g fresh egg lasagne sheets").outcome as Outcome.Counted).food!!.id)
        // Lardons are back bacon or streaky, and a tin of sardines is in something: asked, not guessed.
        assertEquals(Gap.WHICH_FOOD, (one("300g bacon lardons").outcome as Outcome.Unresolved).why)
        assertEquals(Gap.WHICH_FOOD, (one("120g tin sardines").outcome as Outcome.Unresolved).why)
        // A stick of cinnamon is not a spoon of it ground, and has no weight here.
        assertEquals(Skip.SEASONING, (one("1 cinnamon stick").outcome as Outcome.NotCounted).why)
    }
}
