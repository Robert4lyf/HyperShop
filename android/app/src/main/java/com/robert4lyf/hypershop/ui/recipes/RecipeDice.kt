package com.robert4lyf.hypershop.ui.recipes

import kotlin.random.Random

/**
 * "Pick for me": one saved recipe at random, from those offered. Ones you rated highly come up more often, and ones
 * that went on the list lately less often. Only the screen's: nothing is stored, planned or bought until "Yes", which
 * is the card's own Add to list.
 */
object RecipeDice {
    /** Put on the list within this long: "lately". */
    const val LATELY_MS = 14L * 24 * 60 * 60 * 1000

    /** How often a recipe comes up, against the others: by its stars (unrated as 3★), a third as often if lately. */
    fun weight(
        f: RecipeFacts,
        now: Long,
    ): Int {
        val stars =
            when (f.rating) {
                5 -> 8
                4 -> 5
                null, 3 -> 3
                2 -> 2
                else -> 1
            }
        val lately = f.lastAddedToList?.let { now - it < LATELY_MS } ?: false
        return if (lately) stars else stars * 3
    }

    /**
     * A key from [candidates], none of [passed]; null when every one has been passed over. The same [random] and the
     * same recipes give the same pick, in whatever order they are shown.
     */
    fun pick(
        candidates: List<RecipeFacts>,
        passed: Set<String>,
        now: Long,
        random: Random,
    ): String? {
        val left = candidates.filter { it.key !in passed }.distinctBy { it.key }.sortedBy { it.key }
        if (left.isEmpty()) return null
        var r = random.nextInt(left.sumOf { weight(it, now) })
        for (f in left) {
            r -= weight(f, now)
            if (r < 0) return f.key
        }
        return left.last().key
    }
}

/** The dice on the Recipes tab: the recipe offered (null: none left to offer) and those passed over so far. */
data class DiceRoll(
    val key: String?,
    val passed: Set<String> = emptySet(),
)
