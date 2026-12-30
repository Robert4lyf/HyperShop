package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.DisplayPolicy
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import java.util.Locale

/** The units setting (PLAN §3.3). */
enum class UnitsSetting { METRIC, IMPERIAL, AS_WRITTEN }

/** A list row's two lines. */
data class RowText(
    /** What to put in the basket: "2 onions", "700 ml milk", "1 onion + 200 g". */
    val main: String,
    /** Context or the pack note. */
    val sub: String?,
)

/**
 * Display rounding (PLAN §3.3). Rounding never changes what is stored, so a
 * tick always fully covers. Counts round up (produce to the nearest ½); mass
 * and volume use friendly steps; fractions show as ½ ⅓ ¼ ¾.
 */
object Display {
    fun amount(
        q: QtyBase,
        units: UnitsSetting = UnitsSetting.METRIC,
        produce: Boolean = false,
        hint: QtyUnit? = null,
        gramsPerCup: Rational? = null,
        policy: DisplayPolicy? = null,
    ): String? {
        if (q.isPresence) return null
        var parts = shown(q).parts.mapKeys { BaseKey.decode(it.key) }.filterValues { it > Rational.ZERO }
        // A cup of cheese or chicken is bought by weight, where the catalogue
        // knows the density. Spoons stay spoons.
        val solid = policy != null && policy != DisplayPolicy.VOLUME
        val spoons = hint == QtyUnit.TSP || hint == QtyUnit.TBSP
        if (gramsPerCup != null && !spoons && parts.containsKey(BaseKey.VOLUME) && (solid || parts.containsKey(BaseKey.MASS))) {
            // "350g" and "500ml" of a liquid are one amount, in the way a liquid is measured.
            parts = parts.addedUp(if (policy == DisplayPolicy.VOLUME) BaseKey.VOLUME else BaseKey.MASS, gramsPerCup)
        }
        if (parts.isEmpty()) return null
        // A cup of something solid the catalogue has no density for: millilitres of chickpeas
        // would be a conversion nobody shops by, and grams would be a guess. The recipe's cups stay.
        // (Bought by weight or by count; a "presence" item such as wine is shown in ml as before.)
        val weighedOrCounted = policy == DisplayPolicy.MASS || policy == DisplayPolicy.COUNT
        val cupsOfSolid = weighedOrCounted && hint == QtyUnit.CUP && parts.containsKey(BaseKey.VOLUME)
        val order = listOf(Dimension.COUNT, Dimension.MASS, Dimension.VOLUME)
        return parts.entries
            .sortedWith(compareBy({ order.indexOf(it.key.dimension) }, { it.key.countUnit?.ordinal ?: -1 }))
            .joinToString(" + ") { (k, v) ->
                when (k.dimension) {
                    Dimension.COUNT -> count(v, k.countUnit, produce)
                    Dimension.MASS -> mass(v, units, hint)
                    Dimension.VOLUME -> if (cupsOfSolid) solidCups(v) else volume(v, units, hint)
                }
            }
    }

    /** What a row asks you to buy, in the way the thing is bought (W.2): "1 bulb", "2", "1 pot"; [need] the recipes' amount. */
    data class Buy(
        val amount: String,
        val count: Rational,
        val each: Boolean,
        val need: String?,
        /** "1 punnet cherry tomatoes": after a container the name is plural. */
        val pluralName: Boolean = false,
        /** The container when it is the catalogue's word ("tin"), not the recipe's or the shopper's own count of them. */
        val container: String? = null,
    )

    /**
     * W.2: the amount in the way the catalogue says the thing is bought, or null to show the recipes' own amount
     * as before (bought by weight, a staple, as-written units, or nothing to convert with). Never less than needed:
     * every conversion rounds up to a whole thing.
     *
     * - by the each (onions, lemons): whole ones, from a count, a weight ([CatalogEntry.gramsEach]) or a cup
     *   ([CatalogEntry.gramsPerCup] then weight); half an onion is one onion;
     * - garlic: bulbs, about ten cloves each;
     * - in a container (a jar, pot, bottle, pack of herbs): how many of them, from the pack note's size when it
     *   has one, else one; a non-staple with no amount at all (basil, vodka) is still one.
     */
    fun buy(
        q: QtyBase,
        entry: CatalogEntry?,
        units: UnitsSetting,
        hint: QtyUnit?,
    ): Buy? {
        if (entry == null || units == UnitsSetting.AS_WRITTEN) return null
        val unit = entry.shoppingUnit.trim().lowercase()
        val parts = shown(q).parts.mapKeys { BaseKey.decode(it.key) }.filterValues { it > Rational.ZERO }
        val asWritten = amount(q, units, entry.aisle == AisleCode.PRODUCE, hint, entry.gramsPerCup, entry.displayPolicy)
        if (unit == "bulb") {
            val cloves = parts.entries.filter { it.key.countUnit == QtyUnit.CLOVE }.fold(Rational.ZERO) { a, e -> a + e.value }
            val bulbs = parts[BaseKey.ITEMS] ?: Rational.ZERO
            val weighed = parts[BaseKey.MASS]?.let { g -> entry.gramsEach?.let { g / it } ?: return null } ?: Rational.ZERO
            if (parts.keys.any { it != BaseKey.ITEMS && it != BaseKey.MASS && it.countUnit != QtyUnit.CLOVE }) return null
            val n = roundUp(bulbs + weighed + cloves / Rational.of(CLOVES_A_BULB), Rational.ONE).coerceAtLeastOne()
            return Buy(
                "${fraction(n)} ${if (n > Rational.ONE) "bulbs" else "bulb"}",
                n,
                false,
                asWritten?.takeIf {
                    n != bulbs
                }?.let { "$it in the recipe" },
            )
        }
        if (unit in EACH_UNITS && entry.displayPolicy == DisplayPolicy.COUNT) {
            if (parts.isEmpty()) return null
            var n = Rational.ZERO
            var converted = false
            for ((k, v) in parts) {
                n +=
                    when {
                        k == BaseKey.ITEMS -> v
                        k == BaseKey.MASS ->
                            entry.gramsEach?.let {
                                converted = true
                                v / it
                            } ?: return null
                        // So much juice of a lemon, however it came to be on the row (vinegar swapped for it).
                        k == BaseKey.VOLUME && entry.id in Juice.YIELD -> {
                            converted = true
                            Juice.whole(v, Juice.YIELD.getValue(entry.id))
                        }
                        k == BaseKey.VOLUME -> {
                            val g = entry.gramsPerCup?.let { v * it / Rational.of(240) } ?: return null
                            converted = true
                            entry.gramsEach?.let { g / it } ?: return null
                        }
                        else -> return null // counted in its own unit (sticks, slices): shown as written
                    }
            }
            // A weight is a typical one (an onion is 150 g, give or take): 910 g is six onions, not seven. A count is exact.
            val up = roundUp(n, Rational.ONE)
            val whole =
                (if (converted && up > Rational.ONE && n <= up - Rational.ONE + Rational.of(1, 10)) up - Rational.ONE else up)
                    .coerceAtLeastOne()
            val need = if (converted || whole != n) asWritten?.let { "$it in the recipe" } else null
            return Buy(fraction(whole), whole, true, need)
        }
        // Meat and fish keep their weight (X.3): packs of chicken run from 300 g to a kilo, so "3 packs" says less
        // than "800g" does. A count the recipe gave ("2 chicken breasts") stays as written below anyway.
        if (unit in CONTAINERS && !entry.staple && entry.displayPolicy != DisplayPolicy.MASS && entry.aisle != AisleCode.MEAT_FISH) {
            // Counted in a container already ("1 bunch", "2 tins"): that count, which a presence row would hide.
            val counted = parts.keys.singleOrNull()?.countUnit
            if (counted in COUNTED_CONTAINERS) {
                val n = roundUp(parts.values.single(), Rational.ONE).coerceAtLeastOne()
                val word = if (n > Rational.ONE) pluralOf(counted!!.serial) else counted!!.serial
                return Buy("${fraction(n)} $word", n, false, null, pluralName = true)
            }
            // Counted as things ("2 chicken breasts", sold in packs of no fixed number): as written. Counted things
            // mixed with a measure ("2 + 1 cup" spring onions) are weighed together, below, when each has a weight.
            // So is "2 splashes" of soy sauce; "2" or "2 bottles" of it are bottles.
            if (parts.keys == setOf(BaseKey.ITEMS) && (!isBottled(entry) || OTHER in q.parts)) return null
            // "1 splash" of milk beside "500ml", or "4 sheets" of pastry beside "320g": not that many packs, and how much
            // it is was not said.
            if (vague(q) && isPackOf(BaseKey.ITEMS, entry)) return null
            // Packs of it beside a measure ("1 tin" and "300g", "1" and "350g" of passata): so many packs, and what
            // the measure fills on top.
            val packed = parts.filterKeys { isPackOf(it, entry) }
            val loose = parts - packed.keys
            val whole = packed.values.fold(Rational.ZERO) { a, v -> a + v }
            // A jar of a spice, a bunch of a herb: shown by name alone when one will do. More than one whole pack asked
            // for is said, whatever little is asked beside it: "2 bunches" and a tablespoon were "coriander", and one was bought.
            val named = entry.displayPolicy == DisplayPolicy.PRESENCE && !isBottled(entry)
            if (loose.keys.any { it.dimension == Dimension.COUNT && it != BaseKey.ITEMS }) {
                if (!named || whole <= Rational.ONE) return null
                val n = wholePacks(whole, Rational.ZERO)
                return Buy("${fraction(n)} ${pluralOf(unit)}", n, false, null, true, unit)
            }
            if (packed.isNotEmpty()) {
                if (isBottled(entry) && isLittle(loose, entry)) {
                    val n = wholePacks(whole, Rational.ZERO)
                    return Buy("${fraction(n)} ${if (n > Rational.ONE) pluralOf(unit) else unit}", n, false, null, true, unit)
                }
                // A bottle of no known size (vodka): as many as were asked for, and what else is needed said beside them.
                val unsized = isBottled(entry) && entry.packNote?.let(::packSize) == null
                val fill = if (loose.isEmpty()) null else fill(loose, entry) ?: if (unsized) null else return null
                // A teaspoon on top of a jar of cumin is not a second jar, nor on top of a sachet of yeast a second pack.
                val little = named && (fill == null || fill.packs <= Rational.ONE)
                if (little && whole <= Rational.ONE) return null
                val n =
                    if (little) {
                        wholePacks(
                            whole,
                            Rational.ZERO,
                        )
                    } else {
                        wholePacks(whole + (fill?.packs ?: Rational.ZERO), fill?.slack ?: Rational.ZERO)
                    }
                val also = if (loose.isEmpty()) null else needed(loose, fill, entry, units, hint)
                val need = also?.let { "${fraction(whole)} ${if (whole > Rational.ONE) pluralOf(unit) else unit} + $it needed" }
                return Buy("${fraction(n)} ${if (n > Rational.ONE) pluralOf(unit) else unit}", n, false, need, true, unit)
            }
            // A presence item (herbs, spirits, a paste) is one of whatever it comes in when the amount cannot be
            // counted: the catalogue's word that a recipe's use rarely needs more, with the amount on the sub-line.
            // Only while the pack's size is unknown: with one known, an amount that may not fit it (two cups of
            // honey against a 454 g jar, no density to say) stays as written rather than "1 jar" (review C.25).
            val sized = entry.packNote?.let(::packSize) != null
            val fallback = if (entry.displayPolicy == DisplayPolicy.PRESENCE && !sized) Rational.ONE else null
            // Nothing said ("basil, to serve"): one. An amount is counted in the pack's own dimension, a cup weighed
            // (or a weight measured) with the catalogue's density. Without one, only "one pack" is safe to say, and
            // only when the amount fits it even at an extreme density ("60ml yoghurt" in a 500 g pot); otherwise a
            // count could come out short ("700ml passata" against a 500 g carton) and the row stays as written.
            val fill = if (parts.isEmpty()) null else fill(parts, entry)
            val n =
                when {
                    parts.isEmpty() -> Rational.ONE
                    fill != null -> wholePacks(fill.packs, fill.slack)
                    else -> fallback ?: return null
                }
            val word = if (n > Rational.ONE) pluralOf(unit) else unit
            val need = if (fill == null) asWritten else needed(parts, fill, entry, units, hint)
            return Buy("${fraction(n)} $word", n, false, need?.let { "$it needed" }, pluralName = true, container = unit)
        }
        return null
    }

    /** Whether [q] holds a count in a unit word the app has no name for beside another amount (see [shown]). */
    private fun vague(q: QtyBase): Boolean =
        (q.parts[OTHER] ?: Rational.ZERO) > Rational.ZERO && q.parts.any { (k, v) -> k != OTHER && v > Rational.ZERO }

    /**
     * Whether a bare "1" of [entry] is one of its packs: a liquid's ("1 passata"), which nobody counts any other way, or
     * that of a thing whose one is the pack (a halloumi, a tofu), or a bottle ("2 bottles soy sauce").
     */
    fun oneIsAPack(entry: CatalogEntry): Boolean =
        entry.displayPolicy == DisplayPolicy.VOLUME || isBottled(entry) ||
            entry.gramsEach != null && entry.packNote?.let(::packSize) == entry.gramsEach to BaseKey.MASS

    /** Soy sauce, wine, vanilla: a bottle of it, whatever a recipe's spoons come to. */
    fun isBottled(entry: CatalogEntry): Boolean =
        entry.displayPolicy == DisplayPolicy.PRESENCE && entry.shoppingUnit.trim().lowercase() == "bottle"

    /** Nothing, three tablespoons or a fifth of a bottle: out of the one that is bought anyway, not a reason for another. */
    private fun isLittle(
        loose: Map<BaseKey, Rational>,
        entry: CatalogEntry,
    ): Boolean =
        loose.keys.all { it.isMeasure() } && loose.values.fold(Rational.ZERO) { a, v -> a + v } <= SPOONFUL ||
            fill(loose, entry)?.let { it.packs <= Rational.of(1, 5) } == true

    /**
     * Whether a count of [key] is a count of the catalogue's own packs of [entry]: "1 tin" of what is sold in tins, and a
     * bare "1" where that is one ([oneIsAPack]; [Merger.bought] makes a bare 1 of "1 carton passata").
     */
    private fun isPackOf(
        key: BaseKey,
        entry: CatalogEntry,
    ): Boolean =
        when (key.countUnit) {
            null -> key == BaseKey.ITEMS && oneIsAPack(entry)
            QtyUnit.PACKET -> entry.shoppingUnit.trim().lowercase() == "pack"
            // A bunch of a herb is what the shop packs.
            QtyUnit.BUNCH ->
                entry.shoppingUnit.trim().lowercase().let { it == "bunch" || it == "pack" && entry.isHerb() }
            in COUNTED_CONTAINERS -> entry.shoppingUnit.trim().lowercase() == key.countUnit?.serial
            else -> false
        }

    /**
     * How many whole ones, or whole packs, [q] takes, even of what its row shows by weight (a bag of spinach). Null when
     * the amount or the pack's size doesn't say: nothing is claimed from a guess.
     */
    fun whole(
        q: QtyBase,
        entry: CatalogEntry,
    ): Rational? {
        val parts = shown(q).parts.mapKeys { BaseKey.decode(it.key) }.filterValues { it > Rational.ZERO }
        if (parts.isEmpty()) return null
        if (entry.shoppingUnit.trim().lowercase() in EACH_UNITS) return buy(q, entry, UnitsSetting.METRIC, null)?.count
        if ((q.parts[OTHER] ?: Rational.ZERO) > Rational.ZERO) return null
        val packed = parts.filterKeys { isPackOf(it, entry) }
        val loose = parts - packed.keys
        val within = packed.isNotEmpty() && isBottled(entry) && isLittle(loose, entry)
        val fill = if (loose.isEmpty() || within) null else fill(loose, entry) ?: return null
        val packs = packed.values.fold(fill?.packs ?: Rational.ZERO) { a, v -> a + v }
        return wholePacks(packs, fill?.slack ?: Rational.ZERO)
    }

    /** An amount against a pack's size: the packs it fills, not rounded; the amount in the pack's own unit; how far over is still that many. */
    private class Fill(
        val packs: Rational,
        val total: Rational,
        val key: BaseKey,
        val slack: Rational,
    )

    /** [packs] as whole ones: up, unless no more than [slack] of one over. */
    private fun wholePacks(
        packs: Rational,
        slack: Rational,
    ): Rational {
        val n = roundUp(packs, Rational.ONE)
        return (if (n > Rational.ONE && packs <= n - Rational.ONE + slack) n - Rational.ONE else n).coerceAtLeastOne()
    }

    /** What [parts] come to beside packs: one amount in the pack's own unit when a weight and a volume were added up, else as it was given. */
    private fun needed(
        parts: Map<BaseKey, Rational>,
        fill: Fill?,
        entry: CatalogEntry,
        units: UnitsSetting,
        hint: QtyUnit?,
    ): String? {
        val produce = entry.aisle == AisleCode.PRODUCE
        val addedUp = fill != null && entry.gramsPerCup != null && parts.keys == setOf(BaseKey.MASS, BaseKey.VOLUME)
        return if (addedUp) {
            amount(QtyBase(mapOf(fill!!.key.encode() to fill.total)), units, produce)
        } else {
            amount(QtyBase(parts.mapKeys { it.key.encode() }), units, produce, hint, entry.gramsPerCup, entry.displayPolicy)
        }
    }

    /** How many packs [parts] fill; null when that cannot be said without risking too few. */
    private fun fill(
        parts: Map<BaseKey, Rational>,
        entry: CatalogEntry,
    ): Fill? {
        val (base, key) = entry.packNote?.let(::packSize) ?: return null
        val perCup = entry.gramsPerCup
        var total = Rational.ZERO
        var converted = Rational.ZERO
        var guessed = false
        for ((k, v) in parts) {
            total +=
                when {
                    k == key -> v
                    key == BaseKey.MASS && k == BaseKey.ITEMS && entry.gramsEach != null -> v * entry.gramsEach
                    perCup != null && k.isMeasure() -> measured(k, v, key, perCup).also { if (k != key) converted += it }
                    // Heavier than honey (1.4 g/ml), lighter than flour (0.5): the worst either way.
                    key == BaseKey.MASS && k == BaseKey.VOLUME -> v * Rational.of(3, 2).also { guessed = true }
                    key == BaseKey.VOLUME && k == BaseKey.MASS -> v * Rational.of(2).also { guessed = true }
                    else -> return null
                }
        }
        if (guessed && total > base) return null
        val slack =
            when {
                // A herb, spice or paste measured by the cup is not exact to the gram: half a cup of parsley (31 g in a
                // 250 ml cup) is one 30 g pack, not two. Anything else is counted strictly (X.5).
                entry.displayPolicy == DisplayPolicy.PRESENCE -> Rational.of(1, 10)
                // Nor is a liquid's weight: 500 ml of passata (521 g) is the 500 g carton, not two, and a litre two, not
                // three. A twentieth of what was converted, and of nothing else: 510 g is two, whatever is added to it.
                entry.displayPolicy == DisplayPolicy.VOLUME || entry.shoppingUnit.trim().lowercase() == "tin" ->
                    converted / base * Rational.of(1, 20)
                else -> Rational.ZERO
            }
        return Fill(total / base, total, key, slack)
    }

    private fun CatalogEntry.isHerb() = aisle == AisleCode.PRODUCE && displayPolicy == DisplayPolicy.PRESENCE

    private fun BaseKey.isMeasure() = this == BaseKey.MASS || this == BaseKey.VOLUME

    /** [v] g or ml ([from]) of something as g or ml ([to]), at [gramsPerCup]. */
    private fun measured(
        from: BaseKey,
        v: Rational,
        to: BaseKey,
        gramsPerCup: Rational,
    ): Rational =
        when {
            from == to -> v
            to == BaseKey.MASS -> v * gramsPerCup / Rational.of(240)
            else -> v * Rational.of(240) / gramsPerCup
        }

    /** The weight and the volume of these as one amount in [key]. */
    private fun Map<BaseKey, Rational>.addedUp(
        key: BaseKey,
        gramsPerCup: Rational,
    ): Map<BaseKey, Rational> {
        val measures = filterKeys { it.isMeasure() }
        val sum = measures.entries.fold(Rational.ZERO) { a, (k, v) -> a + measured(k, v, key, gramsPerCup) }
        return this - measures.keys + (key to sum)
    }

    /**
     * The amount a review or "at home" row shows, matching what its list row will say: the buying unit where
     * [buy] has one ("2" bananas, "1 jar"), else the amount as before. With the name, plural when it is counted.
     */
    fun brief(
        q: QtyBase,
        entry: CatalogEntry?,
        name: String,
        units: UnitsSetting = UnitsSetting.METRIC,
        produce: Boolean = false,
        hint: QtyUnit? = null,
    ): Pair<String?, String> {
        buy(q, entry, units, hint)?.let { b ->
            val plural = entry != null && (b.pluralName || b.each && b.count > Rational.ONE)
            return b.amount to (if (plural) entry!!.plural else name)
        }
        if (entry?.displayPolicy == DisplayPolicy.PRESENCE && units != UnitsSetting.AS_WRITTEN) {
            // Counted things ("10 basil leaves", "2 bay leaves") are not that many packs, and an amount [buy] could not
            // fit into a pack of known size is not one: the list row says the name alone, so does this (review C.24).
            val parts = shown(q).parts.mapKeys { BaseKey.decode(it.key) }.filterValues { it > Rational.ZERO }
            val counted = parts.keys.any { it.dimension == Dimension.COUNT }
            val unsure = parts.isNotEmpty() && entry.packNote?.let(::packSize) != null && fill(parts, entry) == null
            return (if (counted || unsure) null else packs(q, entry.shoppingUnit)) to name
        }
        return amount(q, units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy) to name
    }

    /**
     * [q] as it is shown: a count in a unit word the app has no name for ("other": "1 yolk", "a knob") reads as a
     * bare number, like a plain count, so it is counted with one. Two recipes' eggs are "2 eggs", not "1 + 1 egg".
     * Only the display: what is stored keeps its own slot.
     */
    fun shown(q: QtyBase): QtyBase {
        val other = q.parts[OTHER] ?: return q
        return QtyBase(q.parts - OTHER) + QtyBase(mapOf(BaseKey.ITEMS.encode() to other))
    }

    /**
     * An amount given as [shown] shows it, as it is stored for an item that [had] this: "4" over 2 and a knob is 3 and
     * the knob, so what is bought of either stays bought.
     */
    fun unshown(
        q: QtyBase,
        had: QtyBase,
    ): QtyBase {
        val items = BaseKey.ITEMS.encode()
        val count = q.parts[items] ?: return q
        val other = had.parts[OTHER] ?: return q
        val kept = if (items !in had.parts || count < other) count else other
        val rest = QtyBase(mapOf(items to count - kept)).takeIf { count > kept } ?: QtyBase.PRESENCE
        return QtyBase(q.parts - items + (OTHER to kept)) + rest
    }

    private val OTHER = BaseKey(Dimension.COUNT, QtyUnit.OTHER).encode()

    private fun Rational.coerceAtLeastOne() = if (this < Rational.ONE) Rational.ONE else this

    internal fun pluralOf(word: String) =
        when {
            word == "loaf" -> "loaves"
            listOf("ch", "sh", "x", "s").any { word.endsWith(it) } -> word + "es"
            else -> word + "s"
        }

    /**
     * A pack note's size: "1 × 300 ml pot" is 300 ml, "1 × 1,000 g bag" a kilo; null when it gives none. Never nought: a
     * note is typed by hand, and amounts are divided by it, at start-up too.
     */
    fun packSize(note: String): Pair<Rational, BaseKey>? {
        val m = PACK_SIZE.find(note) ?: return null
        // "1,000 g" is a kilo, but "1,500 kg" a kilo and a half.
        val small = m.groupValues[2].lowercase().let { it == "g" || it == "ml" }
        val said = m.groupValues[1].let { if (small && THOUSANDS.matches(it)) it.replace(",", "") else it.replace(',', '.') }
        val v = said.toDoubleOrNull()?.let { Rational.fromDouble(it) }?.takeIf { it > Rational.ZERO } ?: return null
        return when (m.groupValues[2].lowercase()) {
            "g" -> v to BaseKey.MASS
            "kg" -> v * Rational.of(1000) to BaseKey.MASS
            "ml" -> unrounded(note, v) to BaseKey.VOLUME
            "l" -> unrounded(note, v * Rational.of(1000)) to BaseKey.VOLUME
            else -> null
        }
    }

    /** "4 pint (2.27 l)" is 2,272 ml: at the label's rounding, four pints of milk were two bottles. */
    private fun unrounded(
        note: String,
        ml: Rational,
    ): Rational {
        val pints = PINTS.find(note)?.groupValues?.get(1)?.toLongOrNull() ?: return ml
        val exact = Rational.of(pints) * QtyUnit.PINT.baseFactor(UnitLocale.UK)!!
        return if (kotlin.math.abs(exact.toDouble() - ml.toDouble()) <= ml.toDouble() / 100) exact else ml
    }

    private const val CLOVES_A_BULB = 10L
    private val EACH_UNITS = setOf("each", "head", "piece", "loaf", "ball")

    /** What a thing can be sold in, as the item sheet offers them. */
    val CONTAINERS = listOf("tin", "jar", "bottle", "tube", "pot", "tub", "carton", "pack", "bag", "box", "punnet", "bunch")

    /** The container a pack note names ("1 × 90 g jar" is a jar), or null. */
    fun containerIn(note: String): String? = WORD.findAll(note.lowercase()).map { it.value }.firstOrNull { it in CONTAINERS }

    private val WORD = Regex("[a-z]+")
    private val SPOONFUL = Rational.of(45)
    private val COUNTED_CONTAINERS = setOf(QtyUnit.BUNCH, QtyUnit.TIN, QtyUnit.JAR, QtyUnit.PACKET, QtyUnit.SPRIG)
    private val PACK_SIZE = Regex("""(?<![\d.,])(\d{1,3}(?:,\d{3})+|\d{1,9}(?:[.,]\d{1,6})?)\s*(kg|g|ml|l)\b""", RegexOption.IGNORE_CASE)
    private val PINTS = Regex("""\b(\d{1,2})[ -]?pints?\b""", RegexOption.IGNORE_CASE)
    private val THOUSANDS = Regex("""[1-9]\d{0,2}(?:,\d{3})+""")

    /** The row text for an item: main line "<amount> <name>", sub-line the pack note or "2 already bought". */
    fun row(
        list: ShoppingList,
        item: ListItem,
        entry: CatalogEntry?,
        units: UnitsSetting = UnitsSetting.METRIC,
    ): RowText {
        val done = list.isDone(item.id)
        val qty = if (done) list.purchased(item.id) else list.toBuy(item.id)
        val shownQty = shown(qty)
        val produce = item.aisle == AisleCode.PRODUCE
        val hint = hintOf(list.contributionsOf(item.id).map { it.unitHint })
        val bought = buy(qty, entry, units, hint)
        val presence = entry?.displayPolicy == DisplayPolicy.PRESENCE && units != UnitsSetting.AS_WRITTEN
        val amount = if (presence) null else amount(shownQty, units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy)
        val itemsOnly = shownQty.keys.singleOrNull() == BaseKey.ITEMS
        // A name of its own (renamed on its sheet): the row says it as given, not the catalogue's plural.
        val ownName = entry != null && !item.displayName.equals(entry.name, ignoreCase = true)
        val name =
            when {
                ownName -> item.displayName
                bought != null && entry != null && (bought.pluralName || bought.each && bought.count > Rational.ONE) -> entry.plural
                bought != null -> item.displayName
                itemsOnly && entry != null && (shownQty[BaseKey.ITEMS] > Rational.ONE) -> entry.plural
                else -> item.displayName
            }
        val partial = !done && list.isPartial(item.id)
        val more = if (partial) " more" else ""
        val main =
            when {
                bought != null -> "${bought.amount}$more $name"
                amount == null -> name
                itemsOnly -> "${amount.substringBefore(' ')}$more $name"
                else -> "$amount$more $name"
            }
        val sub =
            when {
                bought?.need != null && !partial -> bought.need
                partial ->
                    amount(
                        list.purchased(item.id),
                        units,
                        produce,
                        hint,
                        entry?.gramsPerCup,
                        entry?.displayPolicy,
                    )?.let { "$it already bought" }
                // Y.19: what the cupboard check said is at home, which is why the amount is less than the recipes'.
                !done && item.onHand != null ->
                    amount(item.onHand, units, produce, hint, entry?.gramsPerCup, entry?.displayPolicy)?.let { "$it at home" }
                // "400g tin", not "1 × 400 g tin": beside "2 tins" the one read as the count (UX review 16).
                else -> entry?.packNote?.let { compactUnits(it.removePrefix("1 × ")) }
            }
        return RowText(main, sub)
    }

    /**
     * "1 × 30 g pack" → "1 × 30g pack": abbreviated units sit right after their
     * number, as amounts are shown; words ("2 cups", "1 pint") keep their space.
     */
    fun compactUnits(text: String): String = COMPACT.replace(text) { "${it.groupValues[1]}${it.groupValues[2]}" }

    private val COMPACT = Regex("""(\d|[½⅓⅔¼¾⅛])\s+(kg|g|ml|l|cl|oz|lb|tsp|tbsp)\b""")

    /**
     * The unit to show an amount in: the one its lines share, or tablespoons when
     * they mix teaspoons and tablespoons ("1 tbsp" + "1 tsp" of maple syrup), so
     * spoons stay spoons rather than becoming 20ml. Null when the lines disagree.
     */
    fun hintOf(units: Iterable<QtyUnit?>): QtyUnit? {
        val u = units.filterNotNull().distinct()
        if (u.size == 1) return u.single()
        // Spoons stay spoons even beside another dimension ("75g" from one recipe,
        // "4 tbsp" from another): the hint only shapes the volume part.
        val volume = u.filter { it.dimension == Dimension.VOLUME }
        return when {
            volume.isNotEmpty() && volume.all { it == QtyUnit.TSP || it == QtyUnit.TBSP } ->
                if (volume.size == 1) volume.single() else QtyUnit.TBSP
            else -> null
        }
    }

    /**
     * An ingredient bought by the pack (herbs, a jar of spice): whatever the recipe
     * asks for, you buy packs. "1 pack", or "2 packs" when the recipes count two;
     * just the number when the catalogue has no pack word ("each").
     */
    fun packs(
        q: QtyBase,
        shoppingUnit: String?,
    ): String {
        val p = shown(q).parts
        val n = p[BaseKey.ITEMS.encode()]?.takeIf { p.size == 1 }?.let { roundUp(it, Rational.ONE) } ?: Rational.ONE
        val word = shoppingUnit?.trim()?.takeIf { it.isNotEmpty() && it != "each" } ?: return fraction(n)
        val plural = if (word.endsWith("ch") || word.endsWith("sh") || word.endsWith("x") || word.endsWith("s")) word + "es" else word + "s"
        return "${fraction(n)} ${if (n > Rational.ONE) plural else word}"
    }

    /** Tablespoons, to the half; what doesn't fit goes in teaspoons: "1½tbsp", "1tbsp + 1tsp", "2tsp". */
    private fun tablespoons(ml: Rational): String {
        val half = Rational.of(15, 2)
        if ((ml / half).den == 1L) return "${fraction(ml / Rational.of(15))}tbsp"
        var whole = Math.floorDiv((ml / Rational.of(15)).num, (ml / Rational.of(15)).den)
        val rest = ml - Rational.of(whole * 15)
        val tsp = roundUp(rest / Rational.of(5), Rational.of(1, 4))
        // Three teaspoons are a tablespoon: 29.25 ml is "2tbsp", not "1tbsp + 3tsp".
        if (tsp >= Rational.of(3)) {
            whole++
            return "${whole}tbsp"
        }
        return if (whole == 0L) "${fraction(tsp)}tsp" else "${whole}tbsp + ${fraction(tsp)}tsp"
    }

    // ---- per dimension ------------------------------------------------------------

    fun count(
        v: Rational,
        unit: QtyUnit?,
        produce: Boolean,
    ): String {
        // Counts round up; produce to the nearest half.
        val r = roundUp(v, if (produce) Rational.of(1, 2) else Rational.ONE)
        val n = fraction(r)
        if (unit == null || unit == QtyUnit.OTHER) return n
        val word = if (r > Rational.ONE) PLURALS[unit] ?: (unit.serial + "s") else unit.serial
        return "$n $word"
    }

    fun mass(
        g: Rational,
        units: UnitsSetting,
        hint: QtyUnit? = null,
    ): String {
        val imperial = units == UnitsSetting.IMPERIAL || (units == UnitsSetting.AS_WRITTEN && (hint == QtyUnit.OZ || hint == QtyUnit.LB))
        if (imperial) {
            val oz = g / QtyUnit.OZ.baseFactor(UnitLocale.US)!!
            val quarter = Rational.of(1, 4)
            // Rounded first, so 450 g reads "1lb" and not "16oz"; and a hair over a quarter of a pound is that quarter
            // (454 g is a pound, not 1¼lb): up to a fiftieth over, less than a quarter of an ounce in a pound.
            val shown = roundUp(oz, quarter)
            if (shown < Rational.of(16)) return "${fraction(shown)}oz"
            val lb = oz / Rational.of(16)
            val up = roundUp(lb, quarter)
            val under = up - quarter
            return "${fraction(if (under >= Rational.ONE && lb <= under * Rational.of(51, 50)) under else up)}lb"
        }
        // Rounded first, so 998 g reads "1kg" and not "1000g".
        val d = g.toDouble().let { if (it >= 100) roundUpD(it, 10.0) else it }
        return when {
            d >= 1000 -> "${trim(roundUpD(d / 1000, 0.1))}kg"
            d >= 100 -> "${trim(roundUpD(d, 10.0))}g"
            d >= 10 -> "${trim(roundUpD(d, 5.0))}g"
            else -> "${trim(roundUpD(d, 1.0))}g"
        }
    }

    private fun cups(ml: Rational): String =
        "${fraction(roundUp(ml / Rational.of(240), Rational.of(1, 4)))} ${if (ml > Rational.of(240)) "cups" else "cup"}"

    /**
     * Cups as the recipe wrote them. A metric cup is 250 ml, 4 % over the US 240, so an amount
     * within 5 % above a quarter cup is that quarter: one metric cup reads "1 cup", not "1¼".
     */
    private fun solidCups(ml: Rational): String {
        val q = ml / Rational.of(240)
        val quarter = Rational.of(1, 4)
        val down = roundUp(q, quarter).let { up -> if (up > q) up - quarter else up }
        val c = if (down > Rational.ZERO && q <= down * Rational.of(105, 100)) down else roundUp(q, quarter)
        return "${fraction(c)} ${if (c > Rational.ONE) "cups" else "cup"}"
    }

    fun volume(
        ml: Rational,
        units: UnitsSetting,
        hint: QtyUnit? = null,
    ): String {
        // Spoons are never converted, whatever the amount.
        if (hint == QtyUnit.TSP) return "${fraction(roundUp(ml / Rational.of(5), Rational.of(1, 4)))}tsp"
        if (hint == QtyUnit.TBSP) return tablespoons(ml)
        val d = ml.toDouble()
        // Small amounts become spoons in imperial, and "as written" unless they were written in ml or l.
        val writtenMetric = hint == QtyUnit.ML || hint == QtyUnit.L
        val spoons = d < 60 && (units == UnitsSetting.IMPERIAL || units == UnitsSetting.AS_WRITTEN && !writtenMetric)
        if (units == UnitsSetting.AS_WRITTEN && hint == QtyUnit.CUP || units == UnitsSetting.IMPERIAL && d >= 60) return cups(ml)
        if (spoons && d < 60) {
            // Under a tablespoon: teaspoons, unless they round up to three (14 ml is "1tbsp", not "3tsp").
            val tsp = roundUp(ml / Rational.of(5), Rational.of(1, 4))
            return if (d < 15 && tsp < Rational.of(3)) {
                "${fraction(tsp)}tsp"
            } else {
                "${fraction(roundUp(ml / Rational.of(15), Rational.of(1, 2)))}tbsp"
            }
        }
        val r = if (d >= 100) roundUpD(d, 10.0) else d
        return when {
            r >= 1000 -> "${trim(roundUpD(r / 1000, 0.1))}l"
            d >= 100 -> "${trim(roundUpD(d, 10.0))}ml"
            d >= 10 -> "${trim(roundUpD(d, 5.0))}ml"
            else -> "${trim(roundUpD(d, 1.0))}ml"
        }
    }

    /** Rounds up to a multiple of [step]. */
    fun roundUp(
        v: Rational,
        step: Rational,
    ): Rational {
        val n = v / step
        val whole = Math.floorDiv(n.num, n.den) + if (n.num % n.den == 0L) 0 else 1
        return Rational.of(whole) * step
    }

    private fun roundUpD(
        v: Double,
        step: Double,
    ): Double = Math.ceil(v / step - 1e-9) * step

    // Locale.ROOT: a German phone would otherwise show "1,1kg" beside "1/2" and the tests' "1.1kg".
    private fun trim(d: Double): String = if (d == Math.floor(d)) d.toLong().toString() else String.format(Locale.ROOT, "%.1f", d)

    /** 2½, ⅓, 1¼, 3. Other fractions fall back to one decimal. */
    fun fraction(r: Rational): String {
        val whole = r.num / r.den
        val frac = r - Rational.of(whole)
        val glyph =
            when (frac) {
                Rational.ZERO -> ""
                Rational.of(1, 2) -> "½"
                Rational.of(1, 3) -> "⅓"
                Rational.of(2, 3) -> "⅔"
                Rational.of(1, 4) -> "¼"
                Rational.of(3, 4) -> "¾"
                else -> return String.format(Locale.ROOT, "%.1f", r.toDouble())
            }
        return if (whole == 0L && glyph.isNotEmpty()) glyph else "$whole$glyph"
    }

    private val PLURALS =
        mapOf(
            QtyUnit.BUNCH to "bunches",
            QtyUnit.PINCH to "pinches",
            QtyUnit.DASH to "dashes",
            QtyUnit.PACKET to "packets",
        )
}
