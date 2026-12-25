package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogKey
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational

/**
 * The other side of an "A or B" line: what it is, and how much of it. The line keeps A, with "or B" in its note (R4.4).
 * When the recipe gives B an amount of its own ("3 tbsp chipotle in adobo or 1 tsp chipotle paste") the swap takes it,
 * and A's goes into the note, so a second swap goes back. With one amount for both ("1 lemon or lime") it stays.
 */
class Alternatives(
    private val parser: RuleParser = RuleParser(),
    catalog: Catalog = CatalogLoader.default,
) {
    private val normaliser = Normaliser(catalog)

    /** [amount] is a line holding only the amount fields; null when no amount is given. */
    private class Side(
        val name: String,
        val amount: ParsedIngredient?,
    )

    /** B's name alone ("chipotle paste"), or null when the line has no choice. */
    fun nameOf(p: ParsedIngredient): String? = other(p)?.name

    /** The line read as B, with "or A" in its note; [p] itself when it has no choice. */
    fun swap(p: ParsedIngredient): ParsedIngredient {
        val b = other(p) ?: return p
        val metric = p.metricAlt
        // Decided: the line no longer needs checking.
        val named = p.copy(name = b.name.lowercase(), check = false, checkReason = null)
        val own =
            b.amount ?: return named.copy(
                note = "or ${p.name}",
                altQuantity = metric?.first ?: p.altQuantity,
                altUnit = metric?.second ?: p.altUnit,
            )
        return named.copy(
            note = listOfNotNull("or", amountText(p), p.name).joinToString(" "),
            quantity = own.quantity,
            quantityMax = own.quantityMax,
            quantityText = own.quantityText,
            unit = own.unit,
            altQuantity = own.altQuantity,
            altUnit = own.altUnit,
            estimated = false,
        )
    }

    private fun other(p: ParsedIngredient): Side? {
        val said = p.note?.takeIf { it.startsWith("or ") }?.removePrefix("or ") ?: return null
        val noted = side(said)
        val sides = OR.split(p.raw, MAX_SIDES)
        val written = sides.drop(1).mapNotNull(::side)
        val first = side(sides.first())
        val name = (noted ?: written.firstOrNull())?.name ?: return null
        if (name.substringBefore(' ').lowercase() in NOT_A_THING) return null
        val inLine = written.firstOrNull { it.amount != null && same(it.name, name) }?.amount
        val amount =
            when {
                // The line's own words keep the grams beside the cups; an amount corrected since is only in the note.
                noted?.amount != null ->
                    inLine?.takeIf { it.quantity == noted.amount.quantity && it.unit == noted.amount.unit } ?: noted.amount
                inLine != null -> inLine
                // Back to an A the recipe gave no amount ("cooking spray or 1 tbsp oil").
                first != null && first.amount == null && same(first.name, name) && written.any { it.amount != null } -> NONE
                else -> null
            }
        return Side(whole(name, p.name), amount)
    }

    /** "1 tsp dried" after fresh thyme is dried thyme. */
    private fun whole(
        name: String,
        a: String,
    ): String {
        val kind = name.lowercase()
        if (kind !in KINDS) return name
        val thing = normaliser.entry(a)?.name ?: a
        return "$kind ${thing.split(' ').dropWhile { it.lowercase() in KINDS }.joinToString(" ")}".trim()
    }

    /** [text] up to its first comma, as an amount and a name; null when there is no name in it. */
    private fun side(text: String): Side? {
        val words = cut(text.take(MAX_TEXT)).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        var amount: ParsedIngredient? = null
        var from = 0
        // The longest start that is only an amount: "1 small" and "1 small bulb" are, "1 small bulb green" is not.
        for (n in 1..minOf(words.size, MAX_AMOUNT_WORDS)) {
            val read = parser.parse(words.take(n).joinToString(" ") + " $PROBE")
            if (read.quantity != null && read.name == PROBE) {
                amount = read
                from = n
            }
        }
        val name = words.drop(from).joinToString(" ")
        return if (name.isEmpty()) null else Side(name, amount)
    }

    /** Up to the first comma or semicolon outside brackets, or the bracket that closes one opened before [text]. */
    private fun cut(text: String): String {
        var depth = 0
        for ((i, ch) in text.withIndex()) {
            when (ch) {
                '(' -> depth++
                ')' -> if (--depth < 0) return text.take(i)
                ',', ';' -> if (depth == 0 && !(ch == ',' && text.getOrNull(i + 1)?.isDigit() == true)) return text.take(i)
            }
        }
        return text
    }

    private fun same(
        a: String,
        b: String,
    ): Boolean = CatalogKey.of(a) == CatalogKey.of(b) || normaliser.compareKey(a) == normaliser.compareKey(b)

    /** An amount as [side] reads it back: "3 tbsp", "1 1/2-2 cup", "2 x 400 g tin", "1/4 cup (50 g)". Null when there is none. */
    private fun amountText(p: ParsedIngredient): String? {
        val q = p.quantity ?: return null
        if (p.unit == QtyUnit.OTHER) return p.quantityText ?: number(q)
        val n = number(q) + (p.quantityMax?.let { "-" + number(it) } ?: "")
        val unit = p.unit?.word()
        val metric = p.metricAlt
        val alt =
            (metric?.first ?: p.altQuantity)?.let { v ->
                val u = if (metric != null) metric.second else p.altUnit
                listOfNotNull(number(v), u?.word()).joinToString(" ")
            }
        return when {
            alt == null -> listOfNotNull(n, unit).joinToString(" ")
            p.unit in SIZED -> "$n x $alt $unit"
            else -> listOfNotNull(n, unit, "($alt)").joinToString(" ")
        }
    }

    private fun QtyUnit.word() = serial.replace('_', ' ')

    /** Exact: "3", "1/8", "1 1/2". */
    private fun number(r: Rational): String {
        val whole = r.num / r.den
        val rest = r.num % r.den
        return when {
            rest == 0L -> "$whole"
            whole == 0L -> "$rest/${r.den}"
            else -> "$whole $rest/${r.den}"
        }
    }

    private companion object {
        const val PROBE = "item"
        const val MAX_AMOUNT_WORDS = 8
        const val MAX_SIDES = 4
        const val MAX_TEXT = 200
        val OR = Regex("""\bor\b""", RegexOption.IGNORE_CASE)
        val NONE = ParsedIngredient(raw = "", name = "")

        /** "or to taste", "or more", "or as needed": how much, not another thing. */
        val NOT_A_THING = setOf("to", "more", "less", "as", "enough", "so")
        val KINDS = setOf("dried", "fresh", "frozen", "ground", "tinned", "canned")
        val SIZED = setOf(QtyUnit.TIN, QtyUnit.JAR, QtyUnit.PACKET)
    }
}
