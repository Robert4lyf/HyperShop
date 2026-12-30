package com.robert4lyf.hypershop.core.model

import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The amount an ingredient is shopped by: the recipe's own metric figure beats a cup conversion. */
class ShopAmountTest {
    private val rp = RuleParser()

    private fun ml(v: Int) = QtyBase.of(Rational.of(v), QtyUnit.ML, UnitLocale.METRIC)

    @Test
    fun aMetricAlternativeWinsOverCups() {
        val p =
            ParsedIngredient(
                "2 cups (500ml) milk",
                "milk",
                Rational.of(2),
                unit = QtyUnit.CUP,
                altQuantity = Rational.of(500),
                altUnit = QtyUnit.ML,
            )
        assertEquals(ml(500), p.shopBase(UnitLocale.US))
        assertEquals(QtyUnit.ML, p.shopUnit)
    }

    @Test
    fun aTrailingMetricAmountLeftInTheNoteCounts() {
        for (line in listOf("2 cups milk (500ml)", "2 cups tomato passata (500ml) (Note 1)")) {
            val p = rp.parse(line)
            assertEquals(ml(500), p.shopBase(UnitLocale.US), line)
        }
    }

    @Test
    fun aThousandsCommaIsNotADecimalPoint() {
        assertEquals(ml(1000), rp.parse("4 cups chicken stock (1,000ml)").shopBase(UnitLocale.US))
        assertEquals(ml(1500), rp.parse("6 cups chicken stock (1,5 l)").shopBase(UnitLocale.US))
    }

    @Test
    fun onlyTheExtraIsNotScaled() {
        for (l in listOf(
            "300g plain flour, plus extra for dusting",
            "25g butter, plus 1 tbsp for greasing",
            "1 tsp salt, plus more to taste",
        )) {
            assertEquals(false, rp.parse(l).noScale, l)
        }
        for (l in listOf("2 tbsp oil, for frying", "1 tsp salt and pepper to taste", "flour, plus extra for dusting")) {
            assertEquals(true, rp.parse(l).noScale, l)
        }
    }

    @Test
    fun rangesScaleTheAlternative() {
        val p =
            ParsedIngredient(
                "1-2 cups (250-500ml) stock",
                "stock",
                Rational.ONE,
                Rational.of(2),
                unit = QtyUnit.CUP,
                altQuantity = Rational.of(250),
                altUnit = QtyUnit.ML,
            )
        assertEquals(ml(500), p.shopBase(UnitLocale.US))
    }

    @Test
    fun gramsBeatSpoonsButMlDoesNot() {
        val butter =
            ParsedIngredient(
                "2 tbsp (30g) butter",
                "butter",
                Rational.of(2),
                unit = QtyUnit.TBSP,
                altQuantity = Rational.of(30),
                altUnit = QtyUnit.G,
            )
        assertEquals(QtyBase.of(Rational.of(30), QtyUnit.G, UnitLocale.US), butter.shopBase(UnitLocale.US))
        assertEquals(QtyUnit.G, butter.shopUnit)
        assertEquals(QtyBase.of(Rational.of(30), QtyUnit.G, UnitLocale.US), rp.parse("2 tbsp butter (30g)").shopBase(UnitLocale.US))
        val oil =
            ParsedIngredient(
                "2 tbsp (30ml) oil",
                "oil",
                Rational.of(2),
                unit = QtyUnit.TBSP,
                altQuantity = Rational.of(30),
                altUnit = QtyUnit.ML,
            )
        assertEquals(QtyBase.of(Rational.of(2), QtyUnit.TBSP, UnitLocale.US), oil.shopBase(UnitLocale.US))
        assertEquals(QtyUnit.TBSP, oil.shopUnit)
        assertEquals(QtyUnit.TBSP, rp.parse("2 tbsp olive oil (30ml)").shopUnit)
    }

    @Test
    fun containersAndMetricAmountsAreUnchanged() {
        val tin = rp.parse("1 (400g) tin chopped tomatoes")
        assertEquals(QtyBase.of(Rational.ONE, QtyUnit.TIN, UnitLocale.METRIC), tin.shopBase(UnitLocale.METRIC))
        val onion = rp.parse("1 onion (about 200 g)")
        assertEquals(QtyBase.of(Rational.ONE, null, UnitLocale.METRIC), onion.shopBase(UnitLocale.METRIC))
        val cheese = rp.parse("1 cup shredded cheddar cheese")
        assertEquals(QtyBase.of(Rational.ONE, QtyUnit.CUP, UnitLocale.US), cheese.shopBase(UnitLocale.US))
    }
}
