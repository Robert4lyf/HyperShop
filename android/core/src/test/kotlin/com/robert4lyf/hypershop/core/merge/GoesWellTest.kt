package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** "Goes well with": one shop for two recipes, and nothing claimed that the list would not then say. */
class GoesWellTest {
    private fun recipe(
        key: String,
        vararg lines: String,
    ) = GoesWell.Recipe(key, merger.uses(lines.map { parser.parse(it) }, UnitLocale.METRIC))

    private fun why(
        a: List<String>,
        b: List<String>,
    ) = GoesWell.matches(recipe("a", *a.toTypedArray()), listOf(recipe("b", *b.toTypedArray()))).singleOrNull()?.why

    @Test
    fun aPackThatDoesBothIsTheReason() {
        assertEquals("1 pot of double cream does both", why(listOf("150ml double cream"), listOf("100ml double cream")))
        assertEquals("1 tin of coconut milk does both", why(listOf("200ml coconut milk"), listOf("200ml coconut milk")))
        // Shown on the list by weight, bought by the bag all the same.
        assertEquals("1 bag of spinach does both", why(listOf("100g spinach"), listOf("150g spinach")))
        assertEquals("1 punnet of cherry tomatoes does both", why(listOf("150g cherry tomatoes"), listOf("100g cherry tomatoes")))
        assertEquals("1 cucumber does both", why(listOf("½ cucumber"), listOf("½ cucumber")))
        assertEquals("1 head of cauliflower does both", why(listOf("½ cauliflower"), listOf("½ cauliflower")))
        assertEquals("3 pots of double cream do both", why(listOf("450ml double cream"), listOf("450ml double cream")))
    }

    @Test
    fun aPackBothNeedWholeOrThatWouldNotStretchIsNotClaimed() {
        // Two pots either way: shared, but one thing in common that saves nothing is not enough.
        assertEquals(null, why(listOf("300ml double cream"), listOf("300ml double cream")))
        assertEquals(null, why(listOf("200ml double cream"), listOf("200ml double cream")))
        assertEquals(null, why(listOf("1 tin chopped tomatoes"), listOf("1 tin chopped tomatoes")))
        assertEquals(null, why(listOf("1 courgette"), listOf("1 courgette")))
        // How much of the pack goes is not said, so it is only shared.
        assertEquals("Shares coriander", why(listOf("Fresh coriander, to serve"), listOf("30g coriander")))
        assertEquals("Shares celery", why(listOf("2 sticks celery"), listOf("3 sticks celery")))
        // A whole one each leaves nothing over (bug hunt, December).
        assertEquals(null, why(listOf("1 head broccoli"), listOf("1 head broccoli")))
        assertEquals(null, why(listOf("1 fennel bulb"), listOf("1 fennel bulb")))
    }

    @Test
    fun freshThingsInCommonAreNamedBestReasonFirst() {
        assertEquals(
            "1 pot of double cream does both · shares coriander and courgettes",
            why(
                listOf("2 courgettes", "Coriander, to serve", "100ml double cream", "2 onions"),
                listOf("1 courgette", "a handful of coriander", "100ml double cream", "1 onion"),
            ),
        )
        assertEquals("Shares courgettes and aubergines", why(listOf("1 courgette", "1 aubergine"), listOf("2 courgettes", "1 aubergine")))
        val greens = listOf("coriander", "mint", "dill", "basil", "parsley").map { "Fresh $it, to serve" }
        assertEquals("Shares coriander, mint and 3 more", why(greens, greens))
    }

    @Test
    fun whatEveryKitchenHasOrWhatKeepsIsNoReason() {
        val everyday = listOf("2 onions", "3 garlic cloves", "2 eggs", "50g butter", "200ml milk", "1 lemon", "2 potatoes", "30g parmesan")
        assertEquals(null, why(everyday, everyday))
        val dry = listOf("200g rice", "2 tbsp soy sauce", "1 tsp ground cumin", "1 tbsp olive oil", "300g penne")
        assertEquals(null, why(dry, dry))
        // Meat alone: two chicken dinners is not a plan. With something fresh beside it, it is one thing fewer to find.
        assertEquals(null, why(listOf("500g chicken breast"), listOf("500g chicken breast")))
        assertEquals(
            "Shares chicken breasts and courgettes",
            why(listOf("500g chicken breast", "1 courgette"), listOf("300g chicken breast", "1 courgette")),
        )
    }

    @Test
    fun yourStaplesAreNoReasonEither() {
        val a = recipe("a", "100ml double cream")
        val b = recipe("b", "100ml double cream")
        assertEquals(1, GoesWell.matches(a, listOf(b)).size)
        assertTrue(GoesWell.matches(a, listOf(b), atHome = setOf("cat:double_cream")).isEmpty())
    }

    @Test
    fun theBestComeFirstAndThoseOnTheListBeforeThem() {
        val a = recipe("a", "100ml double cream", "Coriander, to serve", "1 courgette", "1 aubergine")
        val others =
            listOf(
                recipe("veg", "1 courgette", "1 aubergine"),
                recipe("none", "200g rice"),
                recipe("herb", "Coriander, to serve"),
                recipe("a", "100ml double cream"),
                recipe("both", "100ml double cream", "Coriander, to serve"),
                recipe("cream", "100ml double cream"),
            )
        assertEquals(listOf("both", "cream", "veg"), GoesWell.matches(a, others).map { it.key })
        assertEquals(listOf("herb", "both"), GoesWell.matches(a, others, first = setOf("herb"), limit = 2).map { it.key })
    }

    @Test
    fun aRecipeMadeForMoreNeedsMoreOfThePack() {
        val a = recipe("a", "100ml double cream")
        val b = recipe("b", "100ml double cream")
        assertEquals("1 pot of double cream does both", GoesWell.matches(a, listOf(b)).single().why)
        // For three times as many it takes the pot whole.
        assertTrue(GoesWell.matches(a.times(Rational.of(3)), listOf(b)).isEmpty())
    }

    @Test
    fun aPackSaidToDoBothIsWhatTheListThenSays() {
        // Every claim, against the list with both recipes on it.
        val amounts = listOf("50ml", "100ml", "150ml", "180ml", "250ml", "300ml", "100g", "240g", "310g", "½", "1", "2")
        var compared = 0
        for (id in listOf("double_cream", "greek_yogurt", "passata", "coconut_milk", "cucumber", "courgette", "halloumi", "spring_onion")) {
            val e = com.robert4lyf.hypershop.core.catalog.CatalogLoader.default.byId.getValue(id)
            for (x in amounts) for (y in amounts) {
                val said = why(listOf("$x ${e.name}"), listOf("$y ${e.name}"))?.takeIf { "both" in it } ?: continue
                val l = add(ShoppingList(), listOf("$x ${e.name}", "$y ${e.name}")).first
                val row = Display.row(l, l.itemByKey(e.mergeKey)!!, e).main
                // Counted singly in both recipes, the list keeps the count ("3 spring onions"): no packs to compare.
                if (e.shoppingUnit != "each" && e.shoppingUnit !in row) continue
                compared++
                assertEquals(row.substringBefore(' '), said.substringBefore(' '), "$x + $y ${e.name}: '$said' against '$row'")
            }
        }
        assertTrue(compared > 100, "$compared compared")
    }
}
