package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.catalog.DisplayPolicy
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.CountedLine
import com.robert4lyf.hypershop.core.parse.Normaliser
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln

/** PARTIAL is no longer written (it was "I have some"); kept so stored decisions still read. */
enum class LineStatus { ADDED, IN_STOCK, PARTIAL, EXCLUDED }

data class IncomingLine(
    val recipeLineId: Long,
    val parsed: ParsedIngredient,
    val target: NewItem,
    /** As the recipe's line has it: "a squeeze of lemon" bought as one lemon is still one for twice as many. */
    val noScale: Boolean = parsed.noScale,
)

data class Incoming(
    val recipeId: Long?,
    val servingsOriginal: Int?,
    val servings: Int?,
    val locale: UnitLocale,
    val lines: List<IncomingLine>,
) {
    /** servings / servingsOriginal, or 1 when either is unknown. */
    val scale: Rational
        get() =
            if (servings != null && servingsOriginal != null && servings > 0 && servingsOriginal > 0) {
                Rational.of(servings.toLong(), servingsOriginal.toLong())
            } else {
                Rational.ONE
            }
}

/** The review screen's choice for one row (one mergeKey). */
data class RowDecision(
    val inStock: Boolean = false,
    val excluded: Boolean = false,
)

data class PreviewContribution(
    val recipeLineId: Long,
    val mergeKey: String,
    val qty: QtyBase,
    val noScale: Boolean,
    val unitHint: QtyUnit?,
)

/** One review row: what this recipe adds to one item, and what the list will then hold. */
data class PreviewRow(
    val target: NewItem,
    val existing: ListItem?,
    val lineIds: List<Long>,
    val adding: QtyBase,
    val onListAfter: QtyBase,
    val decision: RowDecision,
    /** The units the list's own contributions to [existing] were written in: with this recipe's, what its row will show. */
    val listHints: List<QtyUnit?> = emptyList(),
)

data class Preview(
    val incoming: Incoming,
    val rows: List<PreviewRow>,
    val contributions: List<PreviewContribution>,
    val lineStatus: Map<Long, LineStatus>,
    /**
     * The id and rev of every item shown (null: not on the list yet), re-checked
     * on confirm. The id matters: a deleted and re-added item can carry the same rev.
     */
    val shownRevs: Map<String, Pair<Long, Long>?>,
)

sealed interface ApplyResult {
    data class Applied(
        val list: ShoppingList,
        val useId: Long,
        val added: Int,
    ) : ApplyResult

    /** Something shown changed: "List changed — review updated". */
    data object Stale : ApplyResult
}

/**
 * Review-before-adding maths (PLAN §3.1, §3.3). [preview] is pure and is what
 * the review screen shows; [apply] re-checks the revs shown and writes.
 */
class Merger(
    private val catalog: Catalog = CatalogLoader.default,
    private val normaliser: Normaliser = Normaliser(catalog),
    private val categoriser: Categoriser = Categoriser(catalog, normaliser),
) {
    /** Turns parsed lines into incoming lines with their item identity and aisle. */
    fun incoming(
        recipeId: Long?,
        servingsOriginal: Int?,
        servings: Int?,
        locale: UnitLocale,
        lines: List<Pair<Long, ParsedIngredient>>,
        overrides: Map<String, com.robert4lyf.hypershop.core.model.AisleCode> = emptyMap(),
    ): Incoming {
        val incoming = Incoming(recipeId, servingsOriginal, servings, locale, emptyList())
        return incoming.copy(
            lines =
                lines.map { (id, p) ->
                    val f = juiceAsFruit(oneCountUnit(p), locale, if (p.noScale) Rational.ONE else incoming.scale)
                    IncomingLine(id, f, target(f.name, f.aisleSuggestion, overrides, f.raw), p.noScale)
                },
        )
    }

    /**
     * V.6: a stalk of celery and a stick of celery are the same thing, but two count units, so "2 stalks" and
     * "2 sticks" from two recipes stood side by side on one row. Celery and rhubarb count in sticks, the
     * word a British shopper uses: "2 celery sticks" are two of those, not two whole ones. A stick of butter or
     * cinnamon is something else and is left alone.
     */
    fun oneCountUnit(p: ParsedIngredient): ParsedIngredient {
        val sticks = p.unit == QtyUnit.STALK || p.unit == null && p.quantity != null && NAMED_STICKS.containsMatchIn(p.name)
        if (!sticks || catalogEntry(p.name)?.id !in STICKS) return p
        return p.copy(unit = QtyUnit.STICK, quantityText = null)
    }

    /**
     * V.2: lemon or lime juice in a recipe is bought as the fruit. A lemon
     * gives about 3 tbsp (45 ml) of juice and a lime about 2 tbsp (30 ml); each line rounds up to whole fruit, so
     * "2 tbsp lime juice" is 1 lime. The recipe's own line is unchanged: only what goes on the list is the fruit.
     * A lemon written by the spoon ("2 tbsp lemon") is the same thing. The rounding is of what [scale] times the recipe
     * needs: 1 tbsp for two people is 4 tbsp for eight, two lemons and not four.
     *
     * It is the fresh fruit's whatever the recipe says it comes in, so it is never a bottle: one of those is the fruit that
     * would fill it.
     */
    fun juiceAsFruit(
        p: ParsedIngredient,
        locale: UnitLocale,
        scale: Rational = Rational.ONE,
    ): ParsedIngredient {
        val fruit = catalogEntry(p.name)?.id ?: return p
        val yieldMl = Juice.YIELD[fruit] ?: return p
        val isJuice = p.name.endsWith("juice")
        val q = p.shopBase(locale)
        val liquid = q[BaseKey.VOLUME] + q[BaseKey.MASS] + if (isJuice) inBottles(p, locale) else Rational.ZERO
        val whole = q[BaseKey.ITEMS]
        val last = p.name.substringAfterLast(' ').lowercase()
        // "1kg lemons": whole ones, by weight.
        if (!isJuice && q[BaseKey.VOLUME].isZero && !q[BaseKey.MASS].isZero && last !in Juice.SKIN) return p
        val wedges = last == "wedge" || last == "wedges"
        val n =
            when {
                wedges && !whole.isZero ->
                    (whole * scale / Rational.of(Juice.WEDGES)).let {
                        if (it.isWhole) it else Rational.of(it.toDouble().toLong() + 1)
                    } / scale
                !liquid.isZero -> Juice.whole(liquid * scale, yieldMl) / scale
                !whole.isZero -> if (isJuice) whole else return p // already counted as fruit: "juice of 2 lemons"
                q.isPresence && !isJuice -> return p // "lemon wedges, to serve"
                // "1 squeeze of lemon juice", "lemon juice": one, for however many.
                else -> Rational.ONE / scale
            }
        val part = if (isJuice) "juice" else p.name.substringAfter(' ', "").ifEmpty { "it" }
        val amount =
            p.quantity?.takeIf { whole.isZero }?.let {
                    q ->
                listOfNotNull(p.quantityMax?.let { "$q-$it" } ?: "$q", p.unit?.serial).joinToString(" ")
            }
        val juice = amount?.let { "for $it $part" } ?: "for the $part"
        return p.copy(
            name = fruit,
            quantity = n,
            quantityMax = null,
            quantityText = null,
            unit = null,
            altQuantity = null,
            altUnit = null,
            note = listOfNotNull(juice, p.note).joinToString(", "),
        )
    }

    /** The ml in "2 bottles lemon juice", for what is bought as fruit; none when [p] counts no container. */
    private fun inBottles(
        p: ParsedIngredient,
        locale: UnitLocale,
    ): Rational {
        val line = CountedLine.of(p.raw)
        val n = p.quantityMax ?: p.quantity
        if (n == null || p.unit == null || p.unit !in HOLDERS || p.unit == QtyUnit.OTHER && !line.countsContainers) return Rational.ZERO
        val said = sizeOf(p, line, locale)?.let { QtyBase.of(it.amount, it.unit, locale) }?.let { it[BaseKey.VOLUME] + it[BaseKey.MASS] }
        // A sachet or a squeeze that doesn't say is a little: one fruit.
        val each = said ?: Juice.BOTTLE.takeIf { line.counts("bottle") || line.counts("carton") } ?: Rational.ZERO
        return n * each
    }

    /** How many whole fruit [p]'s juice is at [scale] times the recipe ([juiceAsFruit]); null when it isn't juice bought as fruit. */
    fun fruitFor(
        p: ParsedIngredient,
        locale: UnitLocale,
        scale: Rational,
    ): Rational? = if (p.noScale) null else juiceAsFruit(p, locale, scale).takeIf { it !== p }?.quantity?.times(scale)

    /** [follow] false: [name] itself, though another is "always" used instead (it was asked for by name, to swap to). */
    fun target(
        name: String,
        claudeAisle: com.robert4lyf.hypershop.core.model.AisleCode? = null,
        overrides: Map<String, com.robert4lyf.hypershop.core.model.AisleCode> = emptyMap(),
        raw: String = name,
        follow: Boolean = true,
    ): NewItem {
        val found = normaliser.entry(name)
        // "Always use instead" (ingredient library): the line goes straight to the replacement.
        found?.replaceWith?.takeIf { follow }?.let { catalog.byId[it] }?.let { r ->
            return NewItem(r.mergeKey, r.id, normaliser.normName(r.name), r.name, categoriser.aisle(r.name, overrides, claudeAisle).first)
        }
        val entry = found
        val norm = normaliser.normName(name)
        return NewItem(
            mergeKey = normaliser.mergeKey(name, raw),
            catalogId = entry?.id,
            normName = norm,
            displayName = entry?.name ?: norm,
            aisle = categoriser.aisle(name, overrides, claudeAisle).first,
        )
    }

    /**
     * The catalogue entry [target] would file [name] under (after "Always use instead"),
     * without its key and aisle: the recipe search needs only this, for every line it indexes.
     */
    fun catalogEntry(name: String): CatalogEntry? {
        val found = normaliser.entry(name)
        return found?.replaceWith?.let { catalog.byId[it] } ?: found
    }

    /**
     * What [p] asks to buy of [entry], so that packs can be counted ([Display.buy]):
     * - a container of another size than the catalogue's pack is what it holds: "1 x 800g tin" is 800 g (two 400 g tins),
     *   and a "700g bottle" of passata is not the 500 g carton, so counting it as one would buy too little;
     * - "2 x 250g beef mince" is 500 g of what is sold by weight or volume, and so is "2 x 2kg potatoes", many potatoes each;
     *   "2 x 150g chicken breasts" are two, and "4 x 400g chopped tomatoes" four tins;
     * - one in the catalogue's own container, said with a word that is no unit of the app's ("1 carton passata"), is a
     *   bare 1. Any other such word ("1 splash") stays apart, and is never a pack.
     */
    fun bought(
        p: ParsedIngredient,
        entry: CatalogEntry?,
        locale: UnitLocale,
    ): QtyBase {
        val q = p.shopBase(locale)
        val n = p.quantityMax ?: p.quantity
        if (entry == null || n == null || n <= Rational.ZERO) return q
        if (p.unit == null && Display.isBottled(entry)) {
            // "2 x 25ml vodka" is 50 ml of it, where a bare 2 is bottles.
            val size = sizeOf(p, CountedLine.of(p.raw), locale) ?: return q
            return QtyBase.of(size.amount, size.unit, locale).times(size.of ?: n)
        }
        if (p.unit == null) sizes(p, entry, locale)?.let { return it.times(n) }
        if (p.unit !in HOLDERS) return q
        val line = CountedLine.of(p.raw)
        // Of what is bought by the bag or the pot: "2 handfuls of spinach" is not two spinaches.
        if (p.unit == QtyUnit.OTHER && line.counts("handful")) return QtyBase.PRESENCE
        val held = held(p, n, entry, line, locale)
        if (held != null && held.first !in NEARLY) return held.second.times(n)
        if (p.unit != QtyUnit.OTHER) return q
        val own = entry.shoppingUnit.trim().lowercase()
        val isPack = held != null || own in Display.CONTAINERS && line.counts(own)
        val key =
            when {
                !isPack -> null
                Display.oneIsAPack(entry) -> BaseKey.ITEMS
                else -> HOLDERS.firstOrNull { it != QtyUnit.OTHER && it?.serial == own }?.let { BaseKey(Dimension.COUNT, it) }
            }
        if (key != null) return QtyBase(mapOf(key.encode() to n))
        // One of its packs, though a bare 1 of it is something else ("1 bag potatoes" is not one potato): what it holds.
        val one = if (isPack) held?.second ?: packOf(entry) else null
        return one?.times(n) ?: q
    }

    /** The size [p] counts by, "2 x 250g", when [entry] isn't bought by the piece of that size ([bought]). */
    private fun sizes(
        p: ParsedIngredient,
        entry: CatalogEntry,
        locale: UnitLocale,
    ): QtyBase? {
        val line = CountedLine.of(p.raw)
        val size = line.sized?.takeIf { line.times }?.let { QtyBase.of(it.amount, it.unit, locale) } ?: return null
        val measured = entry.displayPolicy == DisplayPolicy.MASS || entry.displayPolicy == DisplayPolicy.VOLUME
        val holdsMany = entry.gramsEach?.let { size[BaseKey.MASS] >= it * Rational.of(2) } == true
        return size.takeIf { measured || holdsMany }
    }

    /** What one of [entry]'s packs holds: "1 × 2 kg bag", or the six eggs of "1 × box of 6". */
    private fun packOf(entry: CatalogEntry): QtyBase? {
        val note = entry.packNote ?: return null
        val (size, key) =
            Display.packSize(note)
                ?: OF_SO_MANY.find(note)?.let { Rational.of(it.groupValues[1].toLong()) to BaseKey.ITEMS } ?: return null
        return QtyBase(mapOf(key.encode() to size))
    }

    /** What one of the containers [p] counts holds, when it says so: how many of [entry]'s packs that is, and the amount. */
    private fun held(
        p: ParsedIngredient,
        n: Rational,
        entry: CatalogEntry,
        line: CountedLine,
        locale: UnitLocale,
    ): Pair<Rational, QtyBase>? {
        val (pack, key) = entry.packNote?.let(Display::packSize) ?: return null
        // A word that is no unit of the app's may be no container either: "8 rashers (200g) bacon" is 200 g of it, not 8 times.
        val ofEach = line.sized != null || line.sizes.any { it.each }
        if (p.unit == QtyUnit.OTHER && !ofEach && !line.countsContainers) return null
        val size = sizeOf(p, line, locale) ?: return null
        val a = QtyBase.of(size.amount, size.unit, locale)
        val (from, amount) = a.parts.entries.singleOrNull()?.let { BaseKey.decode(it.key) to it.value } ?: return null
        val inPack =
            when {
                from == key -> amount
                entry.gramsPerCup == null -> return null
                key == BaseKey.MASS -> amount * entry.gramsPerCup / Rational.of(240)
                else -> amount * Rational.of(240) / entry.gramsPerCup
            } / pack
        val ofTheContainer = size === line.sized || size.container || size.of != null
        // "2 tins (800g)" with 4 typed over it is still 400 g a tin: what the line says of all of them is of its own two.
        val said = line.count ?: n
        val perOne = said == Rational.ONE || size === line.sized || size.container || size.each
        // Where the line leaves it open, whichever is nearer the pack.
        val can =
            when {
                // "1 pack chicken breasts (2 x 150g)" is all of it; "2 tins (2 x 400g)" says the two again.
                size.of != null -> listOfNotNull(inPack.takeIf { size.of == said }, inPack * size.of, inPack * size.of / said)
                // "2 x 400g tins" says what each holds; "2 tins (800g)" and "½ pack (100g)" may be what all of it does.
                else -> listOfNotNull(inPack, (inPack / said).takeUnless { perOne })
            }
        val one = can.minBy { abs(ln(it.toDouble())) }
        val tins = p.unit == QtyUnit.TIN && Display.containerIn(entry.packNote) == "tin"
        // "3 tins (720g)", "3 tins, drained (240g each)": what is in them, not what a tin holds. Two tins would hold it, but
        // three is what the recipe says.
        if (one < NEARLY.start && !ofTheContainer && (tins || line.saysDrained)) return null
        return one to a.times(one / inPack)
    }

    /** The size to count [p]'s containers by: the one the parser took for the amount beside, or the line's first. */
    private fun sizeOf(
        p: ParsedIngredient,
        line: CountedLine,
        locale: UnitLocale,
    ): CountedLine.Size? {
        fun qty(s: CountedLine.Size) = QtyBase.of(s.amount, s.unit, locale)
        val each = line.sizes.any { it.each }
        val unit = p.altUnit?.takeIf { it in CountedLine.UNITS }
        val amount = p.altQuantity
        val alt =
            if (unit == null || amount == null) {
                null
            } else {
                CountedLine.Size(
                    amount,
                    unit,
                    each,
                    container = false,
                    of = null,
                    drained = false,
                )
            }
        val said = line.sizes.filterNot { qty(it).isPresence }
        val same = alt?.let { a -> said.firstOrNull { qty(it) == qty(a) } }
        // "3 tins (240g drained)" is less than a tin says it holds, so nothing to count tins by.
        return listOfNotNull(same ?: alt?.takeUnless { qty(it).isPresence }).plus(said).firstOrNull { !it.drained }
    }

    /** What a recipe's lines take of each of the catalogue's ingredients, as they would be bought: for [GoesWell]. */
    fun uses(
        lines: List<ParsedIngredient>,
        locale: UnitLocale,
    ): Map<String, GoesWell.Use> {
        val out = LinkedHashMap<String, GoesWell.Use>()
        for (p in lines) {
            val line = juiceAsFruit(oneCountUnit(p), locale)
            val entry = catalogEntry(line.name) ?: continue
            val qty = bought(line, entry, locale)
            out[entry.id] = GoesWell.Use(entry, out[entry.id]?.let { it.qty + qty } ?: qty)
        }
        return out
    }

    /**
     * Pre-ticked "in stock" rows: your staples, and nothing else. An optional or garnish line is not "at home"
     * (X.3): pre-ticking it read as random rows marked at home; the review says "optional" on it instead.
     */
    fun defaultDecisions(
        incoming: Incoming,
        staples: Set<String>,
    ): Map<String, RowDecision> =
        incoming.lines.groupBy { it.target.mergeKey }.mapValues { (key, _) -> RowDecision(inStock = key in staples) }

    fun preview(
        list: ShoppingList,
        incoming: Incoming,
        decisions: Map<String, RowDecision>,
    ): Preview {
        val scale = incoming.scale
        val contributions = ArrayList<PreviewContribution>()
        val status = LinkedHashMap<Long, LineStatus>()
        val rows = ArrayList<PreviewRow>()
        for ((key, lines) in incoming.lines.groupBy { it.target.mergeKey }) {
            val d = decisions[key] ?: RowDecision()
            val existing = list.itemByKey(key)
            var adding = QtyBase.PRESENCE
            for (l in lines) {
                if (d.excluded) {
                    status[l.recipeLineId] = LineStatus.EXCLUDED
                    continue
                }
                if (d.inStock) {
                    status[l.recipeLineId] = LineStatus.IN_STOCK
                    continue
                }
                val noScale = l.noScale
                val entry = l.target.catalogId?.let { catalog.byId[it] }
                val q = bought(l.parsed, entry, incoming.locale).let { if (noScale) it else it.times(scale) }
                status[l.recipeLineId] = LineStatus.ADDED
                contributions += PreviewContribution(l.recipeLineId, key, q, noScale || q.isPresence, l.parsed.shopUnit)
                adding += q
            }
            val onList = (existing?.let { list.total(it.id) } ?: QtyBase.PRESENCE) + adding
            val listHints = existing?.let { e -> list.contributionsOf(e.id).map { it.unitHint } }.orEmpty()
            rows += PreviewRow(lines.first().target, existing, lines.map { it.recipeLineId }, adding, onList, d, listHints)
        }
        val shown = rows.associate { it.target.mergeKey to it.existing?.let { e -> e.id to e.rev } }
        return Preview(incoming, rows, contributions, status, shown)
    }

    /**
     * One transaction: re-check every rev shown, then insert. [kind] MANUAL puts the
     * lines in a hand-added use, with no recipe behind it (an edit of "Added by hand").
     */
    fun apply(
        list: ShoppingList,
        preview: Preview,
        now: Long,
        kind: UseKind = UseKind.RECIPE,
    ): ApplyResult {
        for ((key, shown) in preview.shownRevs) {
            if (list.itemByKey(key)?.let { it.id to it.rev } != shown) return ApplyResult.Stale
        }
        val manual = kind == UseKind.MANUAL
        val use = RecipeUse(list.nextId, preview.incoming.recipeId.takeIf { !manual }, kind, preview.incoming.servings ?: 1, now)
        var l = list.copy(uses = list.uses + (use.id to use), nextId = list.nextId + 1)
        val createdRev = list.listRev + 1
        val touched = HashSet<Long>()
        val targets = preview.rows.associate { it.target.mergeKey to it.target }
        for (pc in preview.contributions) {
            val (l2, itemId) = l.ensureItem(targets.getValue(pc.mergeKey))
            val line = pc.recipeLineId.takeIf { !manual }
            val c = Contribution(l2.nextId, use.id, line, itemId, pc.qty, pc.noScale, createdRev, unitHint = pc.unitHint)
            l = l2.copy(contributions = l2.contributions + c, nextId = l2.nextId + 1)
            touched += itemId
        }
        return ApplyResult.Applied(l.bumped(touched), use.id, touched.size)
    }

    private companion object {
        /** Units that are a container of something, or may be ("a bottle"). */
        val HOLDERS = setOf(QtyUnit.TIN, QtyUnit.JAR, QtyUnit.PACKET, QtyUnit.OTHER)

        /** A pack about the size of the catalogue's is that pack: a 390 g carton, a 14 oz can, 375 g of pastry for the 320. */
        val NEARLY = Rational.of(9, 10)..Rational.of(12, 10)

        /** "1 × box of 6". */
        val OF_SO_MANY = Regex("""\bof (\d{1,3})\b""")

        /** Produce counted in sticks, whichever of "stalk" or "stick" the recipe says. */
        val STICKS = setOf("celery", "rhubarb")
        val NAMED_STICKS = Regex("""\b(?:stick|stalk|rib)s?$""")
    }
}

/** Juice bought as the fruit it is squeezed from ([Merger.juiceAsFruit]). */
internal object Juice {
    /** What a bottle holds when it doesn't say (ml). */
    val BOTTLE = Rational.of(250)

    /** The fruit's catalogue id → the juice one gives (ml). */
    val YIELD = mapOf("lemon" to 45.0, "lime" to 30.0)

    /** "8 lemon wedges" are one lemon. */
    const val WEDGES = 8

    /** Weighed off the fruit, not the fruit weighed: "20g lemon zest" is some of one. */
    val SKIN = setOf("zest", "rind", "peel")

    /** Fruit vary: a line a little over a whole fruit's juice (¼ cup of lime) is still that many fruit. */
    private const val SLACK = 0.15

    /** Whole fruit giving [yieldMl] each for [ml] of juice: one at least. */
    fun whole(
        ml: Rational,
        yieldMl: Double,
    ): Rational = Rational.of(ceil(ml.toDouble() / yieldMl - SLACK).toLong().coerceAtLeast(1))
}
