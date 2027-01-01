package com.robert4lyf.hypershop.core.nutrition

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Stage 4F: the numbers of a batch, each an exact fraction or nothing. */
class CookedBatchTest {
    private fun batch(
        made: Exact,
        eaten: Exact,
        left: Exact = made - eaten,
    ) = CookedBatch("b", "k", 1, made, eaten, left, MealSnapshot.unknown(null), 0)

    @Test
    fun whatIsLeftIsSaidOfWhatItMade() {
        assertEquals("4 of 4 left", BatchPortions.label(batch(Exact.of(4), Exact.ZERO)))
        assertEquals("2½ of 4 left", BatchPortions.label(batch(Exact.of(4), Exact.of(3, 2))))
        assertEquals("1/3 of 4 left", BatchPortions.label(batch(Exact.of(4), Exact.of(11, 3))))
        assertEquals("0 of 4½ left", BatchPortions.label(batch(Exact.of(9, 2), Exact.of(9, 2))))
    }

    @Test
    fun theMostThereCanBeLeftIsWhatWasNotEaten() {
        assertEquals(Exact.of(3), batch(Exact.of(4), Exact.ONE, left = Exact.ONE).most)
        assertEquals(Exact.ZERO, batch(Exact.of(4), Exact.of(4)).most)
    }

    @Test
    fun whatItMadeIsTypedExactlyAndIsNeverNothingOrEndless() {
        assertEquals(Exact.of(4), BatchPortions.made("4"))
        assertEquals(Exact.of(9, 2), BatchPortions.made(" 4 1/2 "))
        assertEquals(Exact.of(99), BatchPortions.made("99"))
        // More than one meal can be: a batch of thirty is a batch.
        assertEquals(Exact.of(30), BatchPortions.made("30"))
        for (bad in listOf("", "0", "0/3", "100", "-1", "four", "1/0", "1/101", "1,5")) assertNull(BatchPortions.made(bad), bad)
    }

    @Test
    fun whatIsLeftMayBeNoneAndIsNeverMoreThanWasMade() {
        assertEquals(Exact.ZERO, BatchPortions.left("0", Exact.of(4)))
        assertEquals(Exact.of(4), BatchPortions.left("4", Exact.of(4)))
        assertEquals(Exact.of(1, 2), BatchPortions.left("0.5", Exact.of(4)))
        for (bad in listOf("", "4.25", "5", "-1", "some")) assertNull(BatchPortions.left(bad, Exact.of(4)), bad)
        assertTrue(NewBatch(Exact.of(4)).sound)
        assertTrue(NewBatch(Exact.of(4), Exact.ZERO).sound)
        assertFalse(NewBatch(Exact.of(4), Exact.of(5)).sound)
        assertFalse(NewBatch(Exact.ZERO).sound)
        assertFalse(NewBatch(Exact.of(100)).sound)
        assertFalse(NewBatch(Exact.of(4), Exact.ZERO - Exact.ONE).sound)
    }

    @Test
    fun whatIsKeptReadsBackAsItWasAndNothingElseReadsAtAll() {
        for (e in listOf(Exact.ZERO, Exact.ONE, Exact.of(3, 2), Exact.of(74, 21), Exact.of(99))) {
            assertEquals(e, BatchPortions.decode(BatchPortions.encode(e)))
        }
        for (bad in listOf(null, "", "2/4", "1.5", "-1", "1/0", "4/1", "04", "1 1/2")) assertNull(BatchPortions.decode(bad), "$bad")
    }

    @Test
    fun whatIsOfferedIsWhatTheRecipeMakesOrThatManyTimesOverAndNeverAGuess() {
        // Nobody has said what it makes: it is asked, even while it is known how many it is being cooked for.
        assertNull(BatchPortions.offer(null, null, null))
        assertNull(BatchPortions.offer(null, 4, 8))
        assertEquals(Exact.of(4), BatchPortions.offer(Exact.of(4), 4, null))
        assertEquals(Exact.of(8), BatchPortions.offer(Exact.of(4), 4, 8))
        assertEquals(Exact.of(3), BatchPortions.offer(Exact.of(6), 4, 2))
        // Serves four, said to make twelve: cooked for four it makes the twelve.
        assertEquals(Exact.of(12), BatchPortions.offer(Exact.of(12), 4, 4))
        // No size to scale from, or more than a batch can be: what the recipe makes.
        assertEquals(Exact.of(6), BatchPortions.offer(Exact.of(6), null, 8))
        assertEquals(Exact.of(40), BatchPortions.offer(Exact.of(40), 2, 20))
    }

    @Test
    fun onlyWholePortionsGoInTheFreezer() {
        assertEquals(2, BatchPortions.whole(Exact.of(5, 2)))
        assertEquals(0, BatchPortions.whole(Exact.of(1, 2)))
        assertEquals(4, BatchPortions.whole(Exact.of(4)))
    }
}
