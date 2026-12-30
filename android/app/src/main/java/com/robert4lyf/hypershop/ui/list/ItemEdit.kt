package com.robert4lyf.hypershop.ui.list

import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.QuantityInput
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.di.AppContainer
import java.math.BigDecimal

/**
 * What the item sheet's Save changes. Null means "leave it": [groupChanged] is
 * separate because no category is a choice too.
 */
data class ItemChanges(
    val name: String? = null,
    val amount: String? = null,
    val aisle: AisleCode? = null,
    /** Put it in [aisle] from now on, not only on this list. */
    val alwaysAisle: Boolean = true,
    val groupChanged: Boolean = false,
    val group: String? = null,
    val packChanged: Boolean = false,
    val pack: String? = null,
    /** What the ingredient is sold in ("jar"), from now on. */
    val soldIn: String? = null,
) {
    val isEmpty: Boolean get() =
        name == null && amount == null && aisle == null && !groupChanged && !packChanged && soldIn == null
}

/**
 * [text] typed as the amount of [name], where it gives a size ("2 x 250 g", "250g pack"): what a recipe's line would ask to
 * buy, so 500 g of mince but two chicken breasts. Null when it gives none.
 */
internal fun AppContainer.sizedAmount(
    text: String,
    name: String,
): QtyBase? {
    val p = ruleParser.parse("${text.trim()} $name")
    if (p.altQuantity == null) return null
    return repository.merger.let { it.bought(p, it.catalogEntry(name), UnitLocale.UK) }.takeUnless { it.isPresence }
}

/** The amount field's text: a total the parser reads back, and its unit swapped by a chip. */
object ItemEdit {
    /**
     * The usual pack as typed: its size when it says one ("400 g", "1kg bag", "400g tin"; "2 x 400 g" is both of them), else
     * an amount ("6"). Null for neither ("1 loaf").
     */
    fun pack(text: String): QtyBase? {
        // Read whole first, with or without what it comes in: "1/2 kg bag" ends like "2 kg" to a reader of packs.
        val said = QuantityInput.parse(text)
        for (q in listOf(said, QuantityInput.parse(text.trim().replace(LAST_WORD, "")))) {
            if (q?.parts?.keys?.all { BaseKey.decode(it).dimension != Dimension.COUNT } == true) return q
        }
        // "100-150 g" is no one size.
        if (NOT_ONE_NUMBER.containsMatchIn(text)) return null
        val (size, key) = Display.packSize(text) ?: return said
        val many = SO_MANY.find(text)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 } ?: 1
        return QtyBase(mapOf(key.encode() to size * Rational.of(many)))
    }

    private val LAST_WORD = Regex("""\s+\p{L}+$""")
    private val NOT_ONE_NUMBER = Regex("""[\d½¼¾⅓⅔]\s*(?:[-–/⁄]|to\b)\s*[\d½¼¾⅓⅔]|\d\s*[½¼¾⅓⅔]""")
    private val SO_MANY = Regex("""^\s*(\d{1,2})\s*[x×]\s*\d""", RegexOption.IGNORE_CASE)

    /** The unit chips under the amount; "each" is a plain count. */
    val UNITS = listOf(EACH, "g", "kg", "ml", "l", "tin", "jar", "packet", "bunch")

    const val EACH = "each"

    private val amount = Regex("""^\s*(\d[\d.,/\s½¼¾⅓⅔]*?)\s*([^\d\s.,/½¼¾⅓⅔].*)?$""")

    /**
     * Step AC: an item holding amounts in two kinds of unit ("2 + 200 g") is edited by the one it is bought by: a count
     * first, else a weight, else a volume. The first is that part; the second is the rest, which an edit leaves alone.
     */
    fun buyBy(total: QtyBase): Pair<QtyBase, QtyBase> {
        if (total.parts.size <= 1) return total to QtyBase.PRESENCE
        val order = listOf(Dimension.COUNT, Dimension.MASS, Dimension.VOLUME)
        val key = total.parts.keys.minBy { order.indexOf(BaseKey.decode(it).dimension) }
        return QtyBase(mapOf(key to total.parts.getValue(key))) to QtyBase(total.parts - key)
    }

    /**
     * The total as text to edit ("400 g", "1.5 kg", "2 tin", "3"), or blank when it is not one amount: the form passes
     * it [buyBy]'s first part, so an item with an amount never opens on an empty field.
     */
    fun text(total: QtyBase): String {
        val (k, v) = total.parts.entries.singleOrNull() ?: return ""
        val key = BaseKey.decode(k)
        val big = v >= Rational.of(1000)
        return when (key.dimension) {
            Dimension.MASS -> if (big) "${number(v / Rational.of(1000))} kg" else "${number(v)} g"
            Dimension.VOLUME -> if (big) "${number(v / Rational.of(1000))} l" else "${number(v)} ml"
            Dimension.COUNT -> key.countUnit?.let { "${number(v)} ${it.serial}" } ?: number(v)
        }
    }

    /** Exact conversion only. Null asks the user to enter an amount in the new measure. */
    fun withUnit(
        text: String,
        unit: String,
    ): String? {
        val parsed = RuleParser().parse(text.trim() + " x")
        val q = parsed.quantity ?: return null
        val old = parsed.base(UnitLocale.UK)
        val new = RuleParser().parse(if (unit == EACH) "1 x" else "1 $unit x").base(UnitLocale.UK)
        if (old.keys != new.keys || old.isPresence || new.isPresence) return null
        val value = q * (parsed.unit?.baseFactor(UnitLocale.UK) ?: Rational.ONE) / new.parts.values.single()
        return if (unit == EACH) number(value) else "${number(value)} $unit"
    }

    /**
     * The unit chips shown before "More units": the current unit, the ones it converts to exactly, and a plain
     * count. With no recognised unit, a count, grams and millilitres. In [UNITS] order.
     */
    fun commonUnits(current: String?): List<String> {
        val family =
            when (current) {
                "g", "kg" -> setOf("g", "kg")
                "ml", "l" -> setOf("ml", "l")
                null, EACH -> setOf("g", "ml")
                else -> setOf(current)
            }
        return UNITS.filter { it == EACH || it in family }
    }

    /** What the incompatible-unit dialog's amount field reads as: the new amount text, or why it can't be used. */
    data class Proposal(
        val text: String?,
        val error: String?,
    )

    private val number = Regex("""^[\d\s.,/½¼¾⅓⅔]+$""")

    /**
     * An amount typed for [unit] when no conversion exists: a positive number ("2", "1.5", "1/3", "1 ½") that the
     * list reads back as one amount. The number is kept as typed, so fractions stay exact.
     */
    fun propose(
        typed: String,
        unit: String,
    ): Proposal {
        val n = typed.trim()
        if (n.isEmpty()) return Proposal(null, "Enter the amount in $unit")
        if (n.startsWith("-") || n.startsWith("−")) return Proposal(null, "Enter an amount above zero")
        if (!number.matches(n) || n.none { it.isDigit() || it in "½¼¾⅓⅔" }) {
            return Proposal(null, "Enter a number, like 2, 1.5 or 1/2")
        }
        val text = if (unit == EACH) n else "$n $unit"
        val q = RuleParser().parse("$n x").quantity
        if (q != null && q.isZero) return Proposal(null, "Enter an amount above zero")
        if (q == null || QuantityInput.parse(text) == null) return Proposal(null, "Enter a number, like 2, 1.5 or 1/2")
        return Proposal(text, null)
    }

    /** The chip [text]'s unit matches, so the chip shows selected; null when none does. */
    fun unitOf(text: String): String? {
        val m = amount.find(text) ?: return null
        val word = m.groupValues[2].trim().lowercase()
        if (word.isEmpty()) return EACH
        return UNITS.firstOrNull { word == it || word == it + "s" || (it == "bunch" && word == "bunches") }
    }

    private fun number(r: Rational): String =
        if (r.isWhole) {
            r.toString()
        } else {
            runCatching {
                BigDecimal(r.num).divide(BigDecimal(r.den)).stripTrailingZeros().toPlainString()
            }.getOrElse { r.toString() }
        }
}
