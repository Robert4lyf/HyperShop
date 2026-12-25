package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class AlternativesTest {
    private val parser = RuleParser()
    private val alternatives = Alternatives(parser)

    /** "1 tsp chipotle paste": what a line asks for, as amount, unit and name. */
    private fun said(p: ParsedIngredient): String =
        listOfNotNull(
            p.quantity?.let { q -> "${q.toDouble()}" + (p.quantityMax?.let { "-${it.toDouble()}" } ?: "") },
            p.altQuantity?.let { "(${it.toDouble()} ${p.altUnit?.serial})" },
            p.unit?.serial,
            p.name,
        ).joinToString(" ")

    private fun swapped(line: String) = alternatives.swap(parser.parse(line))

    /** As Claude reads it: A, with "or B" in the note as it was asked to. */
    private fun claude(
        raw: String,
        name: String,
        note: String,
        quantity: Long?,
        unit: QtyUnit?,
    ) = ParsedIngredient(raw = raw, name = name, note = note, quantity = quantity?.let { Rational.of(it) }, unit = unit)

    @Test
    fun theOtherOptionBringsItsOwnAmount() {
        val line = claude("3 tbsp chipotle in adobo or 1 tsp chipotle paste", "chipotle in adobo", "or chipotle paste", 3, QtyUnit.TBSP)
        assertEquals("1.0 tsp chipotle paste", said(alternatives.swap(line)))
        assertEquals("1.0 tsp chipotle paste", said(alternatives.swap(line.copy(note = "or 1 tsp chipotle paste"))))
        assertEquals("chipotle paste", alternatives.nameOf(line.copy(note = "or 1 tsp chipotle paste")))
    }

    @Test
    fun aSecondSwapGoesBack() {
        for (line in listOf(
            "3 tbsp honey or 1 tsp sugar",
            "1 1/2 tbsp honey or 2-3 tsp sugar",
            "1-2 tbsp honey or 2 tsp sugar",
            "1/8 tsp salt or 2 tsp soy sauce",
            "1 onion or 2 shallots, finely chopped",
            "2 x 400g tins chickpeas or 200g dried chickpeas, soaked",
            "4 tablespoons (57g) butter or 1/4 cup (50g) vegetable oil",
            "butter or 2 tbsp oil",
            "1 lemon or lime",
        )) {
            val first = parser.parse(line)
            val there = alternatives.swap(first)
            val back = alternatives.swap(there)
            assertEquals(said(first), said(back), line)
            assertEquals(said(there), said(alternatives.swap(back)), line)
        }
    }

    @Test
    fun oneAmountForBothStays() {
        assertEquals("1.0 lime", said(swapped("1 lemon or lime")))
        assertEquals("4.0 tbsp margarine", said(swapped("4 tablespoons butter or margarine, softened")))
        assertEquals("500.0 g lamb", said(swapped("500g stewing beef or lamb")))
        assertEquals("pepper", said(swapped("salt or pepper")))
    }

    @Test
    fun theOtherSidesOwnWordsAreRead() {
        assertEquals("2.0 shallots", said(swapped("1 onion or 2 shallots, finely chopped")))
        assertEquals("2.0-3.0 tsp sugar", said(swapped("1-2 tbsp honey or 2-3 tsp sugar")))
        assertEquals("2.0 tsp dijon mustard", said(swapped("1 tsp mustard powder (or 2 teaspoons Dijon mustard)")))
        assertEquals("2.0 tbsp plain flour", said(swapped("1 tbsp cornflour, or 2 tbsp plain flour")))
        // The grams beside the cups come from the line, not the note.
        assertEquals("0.25 (50.0 g) cup vegetable oil", said(swapped("4 tablespoons (57g) melted butter or 1/4 cup (50g) vegetable oil")))
        // "1 tsp dried" is dried thyme.
        assertEquals("1.0 tsp dried thyme", said(swapped("1 tbsp fresh thyme leaves or 1 tsp dried")))
    }

    @Test
    fun anAmountTheUserCorrectedComesBackWithTheSwap() {
        val there = swapped("3 tbsp honey or 1 tsp sugar").copy(quantity = Rational.of(2), quantityText = "2")
        val back = alternatives.swap(there)
        assertEquals("3.0 tbsp honey", said(back))
        assertEquals("2.0 tsp sugar", said(alternatives.swap(back)))
    }

    @Test
    fun noChoiceNoSwap() {
        val plain = parser.parse("2 onions, chopped")
        assertNull(alternatives.nameOf(plain))
        assertSame(plain, alternatives.swap(plain))
        // "or to taste" is how much, not another thing.
        assertNull(alternatives.nameOf(claude("1 tsp salt, or to taste", "salt", "or to taste", 1, QtyUnit.TSP)))
    }
}
