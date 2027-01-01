package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.parse.RuleParser

/**
 * One way to read a line that gives a choice ("3 tbsp chipotle in adobo or 1 tsp chipotle paste"): what to show for it
 * ([text], the recipe's own words for that side), and the line read as that alone, with its own amount and its own
 * food. The sides are never added together and none is taken without being chosen.
 */
data class LineOption(
    val text: String,
    val line: ParsedIngredient,
)

/**
 * Reads the sides of an "A or B" line from the line's own words. A side with no amount of its own has the other's
 * ("½ chicken stock shot or cube" is half a shot or half a cube); a side that leaves out what both are has it from the
 * other ("shot or cube" of chicken stock, "vegetable or sunflower oil"), and only where that makes a name the table
 * has. What it cannot read as two things it leaves alone: the line is then what it always was.
 */
internal class OptionReader(
    private val reader: LineReader,
    parser: RuleParser? = null,
) {
    private val parser by lazy { parser ?: RuleParser() }

    fun options(p: ParsedIngredient): List<LineOption> {
        val raw = p.raw.trim()
        if (raw.length > MAX_TEXT || !OR.containsMatchIn(raw)) return emptyList()
        // "Long- or short-grain rice" is one thing either way.
        if (HYPHEN_OR.containsMatchIn(raw)) return emptyList()
        val sides = split(raw)
        if (sides.size !in 2..MAX_SIDES) return emptyList()
        val read = sides.map { side(it.text) ?: return emptyList() }
        // "1 or 2 onions" is a range, and the reader has it as one: a side that is only an amount is no side.
        if (read.any { it.words.isEmpty() }) return emptyList()
        val first = read.first()
        for ((i, s) in read.withIndex()) {
            if (i == 0) continue
            val opens = s.words.first().lowercase()
            if (opens in NOT_A_THING) return emptyList()
            // "Linguine or other long pasta", "cod or similar": the recipe names one thing, and that is what it is.
            if (s.amount.isEmpty() && opens in ANOTHER_LIKE_IT) {
                val text = (first.amount + first.words).joinToString(" ")
                return if (read.size == 2 && known(first.amount, first.words)) listOf(LineOption(text, parser.parse(text))) else emptyList()
            }
            // After a comma the line is saying how it was cut ("2 onions, sliced or diced") unless it gives an amount.
            if (sides[i].afterComma && s.amount.isEmpty()) return emptyList()
            // "Sliced or diced": how it comes, not another thing. ("Shot or cube" of stock is, where the table has it.)
            if (s.amount.isEmpty() && reader.saysNothingOfTheFood(s.words) && completed(s, first, first.amount) == null) return emptyList()
        }
        if (reader.saysNothingOfTheFood(first.words) && read.drop(1).all { it.amount.isEmpty() && named(it) == null }) return emptyList()
        val out =
            read.mapIndexed { i, s ->
                val other = if (i == 0) read[1] else first
                val amount = s.amount.ifEmpty { first.amount }
                val whole = if (i == 0 && read[1].amount.isEmpty()) asTheLineWasRead(p, s, other, amount) else null
                val words = whole ?: named(s) ?: completed(s, other, amount) ?: s.words
                val text = (amount + words).joinToString(" ").trim().trimEnd(',', ';').trim()
                LineOption(text, parser.parse(text))
            }
        return if (out.map { it.text.lowercase() }.distinct().size == out.size) out else emptyList()
    }

    private class Side(
        val amount: List<String>,
        val words: List<String>,
    )

    private class Cut(
        val text: String,
        val afterComma: Boolean,
    )

    /** The line at each "or" that is not inside brackets. */
    private fun split(raw: String): List<Cut> {
        val out = ArrayList<Cut>()
        var depth = 0
        var from = 0
        var comma = false
        var startedAfterComma = false
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                ch == '(' || ch == '[' -> depth++
                ch == ')' || ch == ']' -> depth = maxOf(0, depth - 1)
                ch == ',' || ch == ';' -> if (depth == 0) comma = true
                depth == 0 && raw.regionMatches(i, " or ", 0, OR_WORD.length, ignoreCase = true) -> {
                    out += Cut(raw.substring(from, i), startedAfterComma)
                    from = i + OR_WORD.length
                    i = from - 1
                    startedAfterComma = comma
                }
            }
            i++
        }
        out += Cut(raw.substring(from), startedAfterComma)
        return out.map { Cut(it.text.trim().trimEnd(',', ';').trim(), it.afterComma) }
    }

    /** A side as its amount ("3 tbsp", or nothing) and the words after it. */
    private fun side(text: String): Side? {
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        var from = 0
        // The longest start that is only an amount: "1 small" is not, "2 x 400g tins" is.
        for (n in 1..minOf(words.size, MAX_AMOUNT_WORDS)) {
            // Only words an amount is written with: "200g fresh" is an amount and the start of what it is of.
            if (!reader.isAmountWord(words[n - 1])) break
            val probe = parser.parse(words.take(n).joinToString(" ") + " $PROBE")
            if (probe.quantity != null && probe.name == PROBE) from = n
        }
        return Side(words.take(from), words.drop(from))
    }

    private fun known(
        amount: List<String>,
        words: List<String>,
    ): Boolean = reader.match(parser.parse((amount + words).joinToString(" "))) !is FoodMatch.None

    /**
     * "500ml chicken or vegetable stock" is chicken stock, though "chicken" alone is a food: the first side with the
     * other's last words, where that is exactly the name the line itself was read as. Not worked out here.
     */
    private fun asTheLineWasRead(
        p: ParsedIngredient,
        s: Side,
        other: Side,
        amount: List<String>,
    ): List<String>? {
        val name = FoodNames.key(p.name)
        return (1 until other.words.size).map { s.words + other.words.drop(it) }.firstOrNull {
            FoodNames.key(it.joinToString(" ")) == name && known(amount, it)
        }
    }

    /** The side's own words, when they name a food the table has. */
    private fun named(s: Side): List<String>? = s.words.takeIf { known(s.amount, it) }

    /**
     * The side with what it leaves out taken from the other: the other's last words after it ("vegetable" and "oil"),
     * or the other's first words before it ("chicken stock" and "cube"). Only a reading that names a food the table
     * has, and only one in which the side's own words are still what is named: "pearl onions" is not made into the
     * shallots on the other side by borrowing their words. The longest borrowed first.
     */
    private fun completed(
        s: Side,
        other: Side,
        amount: List<String>,
    ): List<String>? {
        for (j in 1 until other.words.size) {
            val words = s.words + other.words.drop(j)
            if (keeps(s, amount, words)) return words
        }
        for (i in other.words.size - 1 downTo 1) {
            val words = other.words.take(i) + s.words
            if (keeps(s, amount, words)) return words
        }
        return null
    }

    /**
     * [words] name a food the table has, and every word of [s] is in the name it was read by or says nothing of the
     * food (a size, a cut): the side is completed, not replaced.
     */
    private fun keeps(
        s: Side,
        amount: List<String>,
        words: List<String>,
    ): Boolean {
        val read = parser.parse((amount + words).joinToString(" "))
        if (reader.match(read) is FoodMatch.None) return false
        val named = FoodNames.words(read.name).map(FoodNames::singular).toSet()
        val own = FoodNames.words(s.words.joinToString(" "))
        return own.all { FoodNames.singular(it) in named || reader.saysNothingOfTheFood(listOf(it)) }
    }

    private companion object {
        const val PROBE = "item"
        const val OR_WORD = " or "
        const val MAX_AMOUNT_WORDS = 8
        const val MAX_SIDES = 3
        const val MAX_TEXT = 300
        val OR = Regex("""\sor\s""", RegexOption.IGNORE_CASE)
        val HYPHEN_OR = Regex("""[a-z]-\s+or\s""", RegexOption.IGNORE_CASE)

        /** "Or to taste", "or more", "or as needed": how much, not another thing. */
        val NOT_A_THING = setOf("to", "more", "less", "as", "enough", "so", "until", "if", "use")

        /** "Or other white fish", "or similar", "or any long pasta": not a second thing, only leave to use one like it. */
        val ANOTHER_LIKE_IT = setOf("other", "another", "similar", "any", "whatever")
    }
}
