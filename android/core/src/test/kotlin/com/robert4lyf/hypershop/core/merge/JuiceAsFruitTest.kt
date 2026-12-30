package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** V.2: lemon and lime juice in a recipe go on the list as the fruit, whatever the recipe says it comes in. */
class JuiceAsFruitTest {
    private fun row(line: String) = recipe(listOf(line)).lines.single()

    private fun added(lines: List<String>): Map<String, Rational> {
        val (l, _) = add(ShoppingList(), lines)
        return l.liveItems.associate { it.mergeKey to l.total(it.id)[BaseKey.ITEMS] }
    }

    @Test
    fun aSpoonOfJuiceIsOneFruit() {
        val lime = row("2 tbsp lime juice")
        assertEquals("lime", lime.parsed.name)
        assertEquals(Rational.ONE, lime.parsed.quantity)
        assertEquals(null, lime.parsed.unit)
        assertEquals("cat:lime", lime.target.mergeKey)
        assertEquals("for 2 tbsp juice", lime.parsed.note)
        assertEquals("lemon", row("3 tbsp lemon juice").parsed.name)
        assertEquals(Rational.ONE, row("3 tbsp lemon juice").parsed.quantity)
    }

    @Test
    fun moreJuiceIsMoreFruitRoundedUp() {
        // A lemon gives about 3 tbsp, a lime about 2.
        assertEquals(Rational.of(2), row("4 tbsp lemon juice").parsed.quantity)
        assertEquals(Rational.of(4), row("100ml lime juice").parsed.quantity)
        assertEquals(Rational.of(2), row("1/4 cup lime juice").parsed.quantity)
    }

    @Test
    fun juiceWithNoAmountIsOneFruitAndJoinsTheFruitRow() {
        assertEquals(Rational.ONE, row("lemon juice, to taste").parsed.quantity)
        // The juice and a whole lemon from the same recipe are one row.
        assertEquals(Rational.of(2), added(listOf("1 lemon, zested", "2 tbsp lemon juice"))["cat:lemon"])
    }

    @Test
    fun forMorePeopleTheJuiceIsScaledBeforeItIsRounded() {
        fun lemons(
            line: String,
            servings: Int,
        ): Rational {
            val (l, _) = add(ShoppingList(), listOf(line), servings)
            return l.total(l.liveItems.single().id)[BaseKey.ITEMS]
        }
        // 1 tbsp for four is 60 ml for sixteen: two lemons, not one for each four people.
        assertEquals(Rational.of(2), lemons("1 tbsp lemon juice", 16))
        assertEquals(Rational.ONE, lemons("1 tbsp lemon juice", 4))
        assertEquals(Rational.ONE, lemons("2 tbsp lemon juice", 2))
        for (some in listOf("squeeze of lemon juice", "1 squeeze lemon juice", "a good squeeze of lemon juice", "a dash of lemon juice")) {
            assertEquals(Rational.ONE, lemons(some, 16), some)
        }
        assertEquals(Rational.of(8), lemons("juice of 2 lemons", 16))
    }

    @Test
    fun changingTheServingsOnTheListRoundsTheJuiceAfresh() {
        val p = parser.parse("1 tbsp lemon juice")

        fun lemons(l: ShoppingList) = l.total(l.liveItems.single().id)[BaseKey.ITEMS]
        val (l, use) = add(ShoppingList(), listOf("1 tbsp lemon juice"), 4)

        fun ShoppingList.serve(n: Int) = rescaleUse(use, n) { _, s -> merger.fruitFor(p, UnitLocale.METRIC, Rational.of(s.toLong(), 4)) }
        val sixteen = l.serve(16)
        assertEquals(Rational.of(2), lemons(sixteen))
        assertEquals(Rational.ONE, lemons(sixteen.serve(4)))
        // Bought, then more people: only the lemon still missing.
        val id = l.liveItems.single().id
        assertEquals(Rational.ONE, l.tick(id, 5)!!.serve(16).uncovered(id)[BaseKey.ITEMS])
        // Changed by hand to three: that is no longer the juice's amount, and doubles as any other.
        val typed = l.copy(contributions = l.contributions.map { it.copy(qty = it.qty.times(Rational.of(3))) })
        assertEquals(Rational.of(6), lemons(typed.serve(8)))
    }

    @Test
    fun soIsLimeJuice() {
        val lines =
            mapOf("2 tbsp bottled lime juice" to 1, "1 bottle lime juice" to 9, "2 lime juice" to 2, "lime juice from concentrate" to 1)
        for ((line, n) in lines) assertEquals(mapOf("cat:lime" to Rational.of(n.toLong())), added(listOf(line)), line)
    }

    @Test
    fun lemonJuiceIsAFreshLemonsWhateverTheRecipeSays() {
        val lines =
            mapOf(
                "bottled lemon juice" to 1,
                "1 tbsp lemon juice (from a bottle)" to 1,
                "100ml bottled lemon juice" to 3,
                "2 tbsp lemon juice from concentrate" to 1,
                "1 tbsp Jif lemon juice" to 1,
                "1 lemon juice" to 1,
                "2 lemon juice" to 2,
                "1 squeeze of bottled lemon juice" to 1,
                // What a bottle holds, in lemons.
                "1 bottle lemon juice" to 6,
                "1 small bottle (100ml) lemon juice" to 3,
                "2 x 90ml bottles lemon juice" to 4,
                "2 sachets lemon juice" to 1,
            )
        for ((line, n) in lines) assertEquals(mapOf("cat:lemon" to Rational.of(n.toLong())), added(listOf(line)), line)
    }

    @Test
    fun fruitAlreadyCountedIsLeftAlone() {
        // "Juice of 2 lemons" is already counted as lemons.
        val l = row("juice of 2 lemons")
        assertEquals("cat:lemon", l.target.mergeKey)
        assertEquals(Rational.of(2), l.parsed.quantity)
        // Wedges to serve, no amount: not turned into "1 lemon".
        assertEquals(null, row("lemon wedges, to serve").parsed.quantity)
    }

    /** "2 tbsp white wine vinegar" swapped for lemon juice on the list is a lemon, and back again is still 2 tbsp. */
    @Test
    fun spoonsOnALemonRowReadAsLemons() {
        val vinegar = merger.target("white wine vinegar")
        val tbsp = QtyBase.of(Rational.of(2), QtyUnit.TBSP, UnitLocale.UK)
        val l = ShoppingList().manualAdd(vinegar, tbsp, QtyUnit.TBSP, 1).first
        val lemon = l.swapItem(l.liveItems.single().id, merger.target("lemon juice"))!!
        val item = lemon.liveItems.single()
        assertEquals("1 lemon", Display.row(lemon, item, CatalogLoader.default.byId["lemon"]).main)
        assertEquals(tbsp, lemon.total(item.id))
    }
}
