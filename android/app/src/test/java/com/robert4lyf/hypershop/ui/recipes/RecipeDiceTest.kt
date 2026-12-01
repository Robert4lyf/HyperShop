package com.robert4lyf.hypershop.ui.recipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** "Pick for me": what the dice can offer, and how often. */
class RecipeDiceTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1000L

    private fun r(
        key: String,
        rating: Int? = null,
        lastAdded: Long? = null,
    ) = RecipeFacts(key, key, 0, rating, if (lastAdded == null) 0 else 1, lastAdded)

    private val rows = listOf(r("dal"), r("chilli", rating = 5), r("pie", rating = 1), r("soup", lastAdded = now - day))

    @Test
    fun eachRecipeOnceThenNothing() {
        val random = Random(7)
        val passed = mutableSetOf<String>()
        repeat(rows.size) {
            val k = RecipeDice.pick(rows, passed, now, random)!!
            assertTrue(k !in passed)
            passed += k
        }
        assertEquals(rows.map { it.key }.toSet(), passed)
        assertNull(RecipeDice.pick(rows, passed, now, random))
        assertNull(RecipeDice.pick(emptyList(), emptySet(), now, random))
    }

    @Test
    fun theOrderShownDoesNotChangeThePick() =
        repeat(20) { seed ->
            assertEquals(
                RecipeDice.pick(rows, emptySet(), now, Random(seed)),
                RecipeDice.pick(rows.reversed(), emptySet(), now, Random(seed)),
            )
        }

    @Test
    fun starsCountAndLatelyCountsAgainst() {
        assertEquals(24, RecipeDice.weight(r("a", rating = 5), now))
        assertEquals(15, RecipeDice.weight(r("a", rating = 4), now))
        assertEquals(9, RecipeDice.weight(r("a"), now))
        assertEquals(9, RecipeDice.weight(r("a", rating = 3), now))
        assertEquals(3, RecipeDice.weight(r("a", rating = 1), now))
        // On the list in the last two weeks: a third as often; longer ago, as if never.
        assertEquals(3, RecipeDice.weight(r("a", lastAdded = now - 13 * day), now))
        assertEquals(9, RecipeDice.weight(r("a", lastAdded = now - 15 * day), now))
    }

    @Test
    fun aFiveStarComesUpMoreOftenThanAOneStar() {
        val random = Random(42)
        val counts = (1..9_000).groupingBy { RecipeDice.pick(rows, emptySet(), now, random)!! }.eachCount()
        // Weights 24 : 9 : 3 : 3 out of 39.
        assertTrue(counts.toString(), counts.getValue("chilli") > 2 * counts.getValue("dal"))
        assertTrue(counts.toString(), counts.getValue("dal") > 2 * counts.getValue("pie"))
        assertTrue(counts.toString(), counts.getValue("pie") > 0 && counts.getValue("soup") > 0)
    }
}
