package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational

/**
 * "Goes well with": the saved recipes worth cooking in the same week as one, because one shop feeds both. The best reason
 * is a pack that does both ("1 pot of double cream does both": two recipes that each open one would throw half of each
 * away); after that, fresh things both use. What every kitchen has, or what keeps for weeks (onions, eggs, a block of
 * cheddar), is no reason, nor is anything the shopper always has at home.
 */
object GoesWell {
    /** What a recipe takes of one ingredient. */
    data class Use(
        val entry: CatalogEntry,
        val qty: QtyBase,
    )

    /** A saved recipe, by its library key, and what it takes ([Merger.uses]), by catalogue id. */
    data class Recipe(
        val key: String,
        val uses: Map<String, Use>,
    ) {
        /** The same recipe for more or fewer. */
        fun times(scale: Rational): Recipe =
            if (scale == Rational.ONE) this else copy(uses = uses.mapValues { (_, u) -> u.copy(qty = u.qty.times(scale)) })
    }

    /** One that goes well, and why: "1 pot of double cream does both · shares coriander". */
    data class Match(
        val key: String,
        val why: String,
    )

    private const val ONE_PACK = 3
    private const val PART_PACK = 2
    private const val SHARED = 1

    /** One thing bought by the pack, or two of anything fresh: a courgette in common is no reason to cook something. */
    private const val ENOUGH = 2

    /** More packs than this are a coincidence of rounding, not one bought and half used. */
    private val FEW = Rational.of(3)
    private const val NAMED = 3

    /**
     * The best of [others] with [recipe], those in [first] (on the list already) before the rest, then in their own order.
     * [atHome]: the shopper's staples, by merge key.
     */
    fun matches(
        recipe: Recipe,
        others: List<Recipe>,
        atHome: Set<String> = emptySet(),
        first: Set<String> = emptySet(),
        limit: Int = 3,
    ): List<Match> {
        val mine = recipe.uses.filterValues { counts(it.entry, atHome) }
        if (mine.isEmpty()) return emptyList()
        return others.asSequence().filter { it.key != recipe.key }
            .mapNotNull { o ->
                val reasons = mine.values.mapNotNull { u -> o.uses[u.entry.id]?.let { reason(u, it.qty) } }
                if (reasons.sumOf { it.weight } < ENOUGH) null else Triple(o.key, reasons.sumOf { it.weight }, reasons)
            }.sortedWith(compareBy<Triple<String, Int, List<Reason>>> { it.first !in first }.thenByDescending { it.second })
            .take(limit).map { (key, _, reasons) -> Match(key, why(reasons)) }.toList()
    }

    private class Reason(
        val entry: CatalogEntry,
        val weight: Int,
        /** How many whole ones or packs do for both, when that is fewer than the two would buy apart. */
        val packs: Rational? = null,
    )

    private fun reason(
        mine: Use,
        theirs: QtyBase,
    ): Reason? {
        val entry = mine.entry
        // Packs of meat and fish come in every size (as on the list: X.3), so none is said to do for both.
        if (entry.aisle == AisleCode.MEAT_FISH) return Reason(entry, SHARED)
        val a = Display.whole(mine.qty, entry)
        val b = Display.whole(theirs, entry)
        val both = if (a == null || b == null) null else Display.whole(mine.qty + theirs, entry)
        if (both != null && both < a!! + b!! && both <= FEW) return Reason(entry, ONE_PACK, both)
        if (entry.aisle !in FRESH) return null
        // Bought whole (a head of broccoli) there is nothing left over; a pack both need whole is no saving either. Still
        // one thing fewer to find.
        val part = both == null && unit(entry) != "each" && !(wholeOnes(mine.qty, entry) && wholeOnes(theirs, entry))
        return Reason(entry, if (part) PART_PACK else SHARED)
    }

    /** Whether [q] asks for whole ones of what [entry] is sold as: "1 head of broccoli", not "2 sticks" of celery or 4 spring onions. */
    private fun wholeOnes(
        q: QtyBase,
        entry: CatalogEntry,
    ): Boolean =
        !q.isPresence &&
            q.keys.all { it.countUnit in WHOLE || it == BaseKey.ITEMS && unit(entry) !in Display.CONTAINERS }

    /** Fresh and not everyday, or in a tin or carton that does not keep once it is open. */
    private fun counts(
        entry: CatalogEntry,
        atHome: Set<String>,
    ): Boolean = !entry.staple && entry.mergeKey !in atHome && entry.id !in EVERYDAY && (entry.aisle in FRESH || unit(entry) in OPENED)

    private fun why(reasons: List<Reason>): String {
        val best = reasons.sortedByDescending { it.weight }
        val pack = best.firstOrNull { it.packs != null }
        val shared = best.filter { it !== pack }.map { if (unit(it.entry) in NAMED_SINGLY) it.entry.name else it.entry.plural }
        val names =
            when {
                shared.size <= 1 -> shared.firstOrNull()
                shared.size <= NAMED -> shared.dropLast(1).joinToString(", ") + " and " + shared.last()
                else -> shared.take(NAMED - 1).joinToString(", ") + " and ${shared.size - NAMED + 1} more"
            }
        return listOfNotNull(pack?.let(::doesBoth), names?.let { "shares $it" }).joinToString(" · ").replaceFirstChar { it.uppercase() }
    }

    /** "1 pot of double cream does both", "2 courgettes do both". */
    private fun doesBoth(r: Reason): String {
        val n = r.packs!!
        val one = n == Rational.ONE
        val unit = unit(r.entry)
        val thing =
            when (unit) {
                "each" -> if (one) r.entry.name else r.entry.plural
                in NAMED_SINGLY -> "${if (one) unit else Display.pluralOf(unit)} of ${r.entry.name}"
                else -> "${if (one) unit else Display.pluralOf(unit)} of ${r.entry.plural}"
            }
        return "${Display.fraction(n)} $thing ${if (one) "does" else "do"} both"
    }

    private fun unit(entry: CatalogEntry) = entry.shoppingUnit.trim().lowercase()

    private val FRESH = setOf(AisleCode.PRODUCE, AisleCode.DAIRY_EGGS, AisleCode.CHILLED, AisleCode.BAKERY, AisleCode.MEAT_FISH)
    private val OPENED = setOf("tin", "carton")
    private val WHOLE = setOf(QtyUnit.HEAD, QtyUnit.BUNCH, QtyUnit.TIN, QtyUnit.JAR, QtyUnit.PACKET, QtyUnit.OTHER)

    /** "a head of celery", not "of celeries". */
    private val NAMED_SINGLY = setOf("head", "bulb", "piece", "ball", "block")

    private val EVERYDAY =
        setOf(
            "onion", "red_onion", "shallot", "garlic", "ginger", "potato", "sweet_potato", "carrot", "parsnip", "turnip", "swede",
            "celeriac", "butternut_squash", "pumpkin", "lemon", "lime", "egg", "butter", "salted_butter", "milk", "cheddar", "cheese",
            "parmesan", "grana_padano", "pecorino", "lard", "bread", "wholemeal_bread", "breadcrumbs", "panko", "fresh_yeast",
        )
}
