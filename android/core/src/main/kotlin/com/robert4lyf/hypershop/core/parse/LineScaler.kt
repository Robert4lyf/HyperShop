package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.CatalogKey
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import java.util.Locale

/** A recipe's line at another size. [asWritten]: it has an amount, and that was left as the recipe wrote it. */
data class ScaledLine(
    val text: String,
    val asWritten: Boolean = false,
)

/**
 * A recipe's own words with the amounts in them made bigger or smaller: "200g red lentils" for twice as many is "400g
 * red lentils". Sizes are not amounts: "1 x 400g tin" is "2 x 400g tins", and "cut into 2cm cubes" stays.
 *
 * A wrong amount spoils a dinner, so nothing is guessed: the line written is read back by [RuleParser], and unless that
 * finds exactly the old amount times the factor, the line stays as written and says so ([ScaledLine.asWritten]). The
 * lines the list never scales ("oil, for frying") stay too.
 */
class LineScaler(
    private val parser: RuleParser = RuleParser(),
    catalog: Catalog = CatalogLoader.default,
) {
    private val normaliser = Normaliser(catalog)

    fun scale(
        raw: String,
        by: Rational,
    ): ScaledLine {
        if (by == Rational.ONE) return ScaledLine(raw)
        val was = parser.parse(raw)
        val toks = Tokeniser.tokenise(raw)
        if (was.quantity == null && toks.none { it.kind == Kind.NUM }) return ScaledLine(raw)
        val asWritten = ScaledLine(raw, asWritten = true)
        if (was.noScale || raw.length > Tokeniser.MAX_LINE) return asWritten
        val line = Line(raw, toks, was, by)
        val edits = line.amounts() ?: return asWritten
        if (overlap(edits)) return asWritten
        if (!line.oneOfASize && !agrees(was, parser.parse(write(raw, edits) { it.exact }), by)) return asWritten
        val all = edits + line.plurals(edits)
        return if (overlap(all)) asWritten else ScaledLine(write(raw, all) { it.shown })
    }

    /** [now] is [was] times [by], and still the same thing. An alternative amount is a size that stayed, or grew too. */
    private fun agrees(
        was: ParsedIngredient,
        now: ParsedIngredient,
        by: Rational,
    ): Boolean =
        now.quantity == was.quantity?.times(by) &&
            now.quantityMax == was.quantityMax?.times(by) &&
            now.unit == was.unit &&
            now.altUnit == was.altUnit &&
            (now.altQuantity == was.altQuantity || now.altQuantity == was.altQuantity?.times(by)) &&
            CatalogKey.of(now.name) == CatalogKey.of(was.name)

    /** Two readings of the same words ("half a- 1 sprig"): a line this odd is left alone. */
    private fun overlap(edits: List<Edit>): Boolean = edits.sortedBy { it.start }.zipWithNext().any { (a, b) -> b.start < a.end }

    private fun write(
        raw: String,
        edits: List<Edit>,
        text: (Edit) -> String,
    ): String {
        val sb = StringBuilder()
        var at = 0
        for (e in edits.sortedBy { it.start }) {
            sb.append(raw, at, e.start).append(text(e))
            at = e.end
        }
        return sb.append(raw, at, raw.length).toString()
    }

    /** Characters [start] until [end] rewritten: [exact] to read back, [shown] rounded as a cook would say it. */
    private class Edit(
        val start: Int,
        val end: Int,
        val exact: String,
        val shown: String,
        /** The token after the amount, and the amount before and after, for the plural of what follows; -1 when none does. */
        val next: Int = -1,
        val from: Rational = Rational.ONE,
        val to: Rational = Rational.ONE,
        val container: Boolean = false,
    )

    private inner class Line(
        private val raw: String,
        private val toks: List<Token>,
        private val was: ParsedIngredient,
        private val by: Rational,
    ) {
        /** "400g tin tomatoes", "5cm piece of ginger": one of it, said without the 1; "2 x " goes in front. */
        var oneOfASize = false
            private set

        private val edits = ArrayList<Edit>()

        /** Every amount in the line, rewritten; null when some number in it is not plainly an amount or plainly a size. */
        fun amounts(): List<Edit>? {
            var i = 0
            var size = false // the number after "2 x"
            while (i < toks.size) {
                val word = word(i)
                if (word != null) {
                    // "sliced in half", "half and half"
                    if (word == "half" && (word(i - 1) == "in" || word(i - 1) == "and" || word(i + 1) == "and" && word(i + 2) == "half")) {
                        i++
                        continue
                    }
                    if (word in Lexicon.numberWords && word != "a" && word != "an" || atStart(i) && was.quantity != null && isArticle(i)) {
                        i = wordAmount(i) ?: return null
                        size = isTimes(i) && kind(i + 1) == Kind.NUM // "two x 150g fillets"
                    } else {
                        i++
                    }
                    continue
                }
                if (toks[i].kind != Kind.NUM) {
                    i++
                    continue
                }
                val n = number(i)
                val role = if (size) Role.SIZE else role(i, n)
                // "4 x 115g/4oz chicken breasts": the size of one, in ounces too.
                val again = size && otherMeasure(n.next)
                size = again
                when (role) {
                    Role.SIZE -> Unit
                    Role.ONE_OF_A_SIZE -> {
                        oneOfASize = true
                        val at = toks[i].start
                        edits += Edit(at, at, "", "${cook(by)} x ", i, Rational.ONE, by, container = true)
                    }
                    Role.UNKNOWN -> return null
                    Role.AMOUNT -> {
                        add(n, i)
                        size = isTimes(n.next) && kind(n.next + 1) == Kind.NUM
                    }
                }
                i = n.next
            }
            // "Pinch of salt": the 1 is not written.
            if (edits.isEmpty() && was.quantity == Rational.ONE && toks.isNotEmpty() && unitAt(0) != null) {
                val first = toks[0]
                val rest = first.text.drop(1)
                val lower = first.text.take(1).lowercase()
                edits += Edit(first.start, first.start + 1, "${exact(by)} $lower", "${cook(by)} $lower", -1)
                form(first.text.lowercase(), by > Rational.ONE)?.let { edits += Edit(first.start + 1, first.end, rest, it.drop(1)) }
            }
            // A size with a count of its own words ("400g tin … plus 2 tbsp"): the reading back can't vouch for it.
            return edits.takeIf { it.isNotEmpty() && (!oneOfASize || it.size == 1) }
        }

        private fun add(
            n: Num,
            at: Int,
        ) {
            val unit = unitAt(n.next)?.first
            val container = isCountedPack(n.next) || unit in Lexicon.containers
            for ((k, part) in n.parts.withIndex()) {
                val last = k == n.parts.lastIndex
                edits +=
                    Edit(
                        toks[part.first].start,
                        toks[part.last].end,
                        exact(part.value * by),
                        if (part.decimal) decimal(part.value.toDouble() * by.toDouble(), 2) else shown(part.value * by, unit),
                        if (last && toks[at].kind == Kind.NUM) n.next else -1,
                        part.value,
                        part.value * by,
                        container,
                    )
            }
        }

        // ---- what a number is ------------------------------------------------------------

        private fun role(
            i: Int,
            n: Num,
        ): Role {
            val next = n.next
            // "14-ounce can"
            val at = if (kind(next) == Kind.DASH && kind(next + 1) == Kind.WORD) next + 1 else next
            val after = word(at)
            val before = word(i - 1)
            val sign = toks.getOrNull(next)?.text
            if (sign == "%" || sign == "°" || sign == "º" || after in TIMES || after == "spice" || toks[i].text == "00") return Role.SIZE
            // "lukewarm water (about 40C)": nobody writes twenty cups as "20C".
            if (after in DEGREES && n.parts.last().value >= Rational.of(20)) return Role.SIZE
            // "a sheet of pastry (about 35 x 23cm)"
            // (but "2 x 5cm pieces ginger" is two of them)
            if (edits.isNotEmpty() && isTimes(next) && kind(next + 1) == Kind.NUM) {
                val past = number(next + 1).next
                if (isLength(past) && (isArticle(i - 1) || word(past + 1)?.removeSuffix("s") !in PIECES)) return Role.SIZE
            }
            val length = isLength(at)
            val unit = unitAt(at)
            val small = after in Lexicon.metricParts
            val measured = small || unit != null && unit.first.dimension != Dimension.COUNT
            val past = if (length || small) at + 1 else at + (unit?.second ?: 0)
            val pack = isPack(if (kind(past) == Kind.PERIOD) past + 1 else past) || measured && packAfter(past)
            if (length || measured && pack) {
                return when {
                    edits.isNotEmpty() -> Role.SIZE
                    // "5cm piece of ginger", "400g tin tomatoes"
                    atStart(i) && (pack || word(past) in PIECES || word(past + 1) in PIECES) -> Role.ONE_OF_A_SIZE
                    else -> Role.UNKNOWN
                }
            }
            if (before == "into" || before in NOT_AMOUNTS && !measured) return if (edits.isEmpty()) Role.UNKNOWN else Role.SIZE
            // "300g spaghetti, 75g per person"
            if (word(past) == "per") return if (edits.isEmpty()) Role.UNKNOWN else Role.SIZE
            // "2 steaks, each about 200g": the size of one.
            if (measured && edits.isNotEmpty() && word((i - 1 downTo 0).firstOrNull { !isAbout(it) } ?: -1) == "each") return Role.SIZE
            if (edits.isNotEmpty()) {
                // "4 thighs (250g/8oz each)" is the size of one; "plus 1 tsp each salt and pepper" is not, nor "from a 2 lb chicken".
                val clause = (past until toks.size).takeWhile { kind(it) !in CLAUSE_ENDS }
                clause.firstOrNull { word(it) == "each" }?.let { return if (kind(it + 1) == Kind.WORD) Role.UNKNOWN else Role.SIZE }
                if (isArticle(i - 1)) return Role.UNKNOWN
            }
            val open = openBracket(i)
            if (open >= 0) {
                // "(Note 1)", "(Notes 3 and 4)"
                if ((open until i).any { word(it) in NOTES }) return Role.SIZE
                val close = (i until toks.size).firstOrNull { kind(it) == Kind.RPAREN } ?: return Role.UNKNOWN
                val total = (open..close).any { word(it) == "total" }
                // "4 (6-oz.) fillets": the size of one. "3 (about 500g) courgettes" could be either.
                if (measured && open > 0 && edits.any { it.next == open }) return if (i == open + 1 && !total) Role.SIZE else Role.UNKNOWN
                return when {
                    // "(about 3)", "(1 medium)", "(from 1 lemon)", but not "(2)"
                    unit == null && before !in BEFORE_AMOUNT && after !in Lexicon.qualifiers -> Role.UNKNOWN
                    // "1 (400g) tin", "1 tin (400g) tomatoes": the size of the one. After several ("2 tins (800g)") it may
                    // be what they all hold, which is how the list reads it: halved to "1 tin (800g)" it would say a tin
                    // holds the whole recipe's weight. Not vouched for, so the line stays as written.
                    !total && measured && edits.isNotEmpty() && (isPack(close + 1) || edits.any { it.container }) ->
                        if (edits.all { it.from == Rational.ONE }) Role.SIZE else Role.UNKNOWN
                    edits.isEmpty() && !atStart(open) -> Role.AMOUNT // "Butter (200g)"
                    edits.isEmpty() -> Role.UNKNOWN
                    else -> Role.AMOUNT
                }
            }
            return when {
                unit != null || after in Lexicon.otherUnits || atStart(i) -> Role.AMOUNT
                before in BEFORE_AMOUNT || toks.getOrNull(i - 1)?.text in SIGNS -> Role.AMOUNT
                next == toks.size && edits.isEmpty() -> Role.AMOUNT // "Eggs 2"
                else -> Role.UNKNOWN
            }
        }

        /** Nothing before token [i] but a bullet or "about". */
        private fun atStart(i: Int): Boolean = (0 until i).all { kind(it) != Kind.NUM && (word(it) ?: return@all true) in ABOUT }

        private fun isAbout(i: Int) = kind(i) == Kind.PERIOD || word(i) in ABOUT || word(i) in WEIGHING

        /** "cm", "inch", a double quote, and "in" where it touches its number ("1in cubes", never "1 in the pan"). */
        private fun isLength(at: Int): Boolean =
            word(at) in Lexicon.lengths || toks.getOrNull(at)?.text in QUOTES ||
                word(at) == "in" && kind(at - 1) == Kind.NUM && toks[at].start == toks[at - 1].end

        /** "400g/14oz tin", "500g/1lb 2oz pack": a container after a size said in more than one measure; [from] is past the first. */
        private fun packAfter(from: Int): Boolean {
            var j = from
            while (true) {
                if (kind(j) == Kind.PERIOD) j++
                if (j > from && isPack(j)) return true
                if (kind(j) == Kind.SLASH) j++
                if (kind(j) != Kind.NUM) return false
                val next = number(j).next
                val (unit, words) = unitAt(next) ?: return false
                if (unit.dimension == Dimension.COUNT) return false
                j = next + words
            }
        }

        /** After a size's number, its unit and then the same size in another measure: "g/4oz", "lb 2oz". */
        private fun otherMeasure(at: Int): Boolean {
            var j = if (kind(at) == Kind.DASH) at + 1 else at
            j += unitAt(j)?.second ?: return false
            if (kind(j) == Kind.PERIOD) j++
            if (kind(j) == Kind.SLASH) j++
            return kind(j) == Kind.NUM && unitAt(number(j).next)?.first?.dimension.let { it != null && it != Dimension.COUNT }
        }

        private fun openBracket(i: Int): Int {
            val open = (i - 1 downTo 0).firstOrNull { kind(it) == Kind.LPAREN || kind(it) == Kind.RPAREN } ?: return -1
            return if (kind(open) == Kind.LPAREN) open else -1
        }

        private fun isPack(at: Int): Boolean = unitAt(at)?.first in Lexicon.containers || word(at)?.removeSuffix("s") in PACKS

        /** As [isPack], straight after a count: "6 sheets filo pastry (about 270g)" are six leaves of one pack. */
        private fun isCountedPack(at: Int): Boolean = isPack(at) && word(at)?.removeSuffix("s") != "sheet"

        private fun isTimes(at: Int) = word(at) == "x" || toks.getOrNull(at)?.text == "×"

        private fun isArticle(i: Int) = word(i) == "a" || word(i) == "an"

        // ---- numbers -----------------------------------------------------------------------

        /** One number of an amount, as tokens [first] to [last]. */
        private inner class Part(
            val value: Rational,
            val first: Int,
            val last: Int,
        ) {
            /** Written "1.2": it stays a decimal. */
            val decimal get() = unitAt(last + 1)?.first !in METRIC && toks[last].text.any { it == '.' || it == ',' }
        }

        /** "2", "1 1/2", "1-2": its numbers, and the token after them. */
        private inner class Num(
            val parts: List<Part>,
            val next: Int,
        )

        private fun number(i: Int): Num {
            val a = part(i)
            val sep = a.last + 1
            if ((kind(sep) == Kind.DASH || word(sep) == "to") && kind(sep + 1) == Kind.NUM) {
                val b = part(sep + 1)
                if (b.value > a.value) return Num(listOf(a, b), b.last + 1)
            }
            return Num(listOf(a), sep)
        }

        private fun part(i: Int): Part {
            val v = toks[i].value!!
            val next = toks.getOrNull(i + 1)
            if (next?.kind == Kind.NUM && v.isWhole && next.value!! < Rational.ONE) return Part(v + next.value, i, i + 1)
            val far = toks.getOrNull(i + 2)
            // "1-1/2" is one and a half.
            if (next?.kind == Kind.DASH && far?.kind == Kind.NUM && v.isWhole && far.value!! < Rational.ONE && '.' !in far.text) {
                return Part(v + far.value, i, i + 2)
            }
            return Part(v, i, i)
        }

        /** "two onions", "half a lemon", "a pinch": only at the start of a line; the token after it, or null. */
        private fun wordAmount(i: Int): Int? {
            // "1 dozen eggs": the 1 has been scaled.
            if (word(i) == "dozen" && kind(i - 1) == Kind.NUM) return i + 1
            if (!atStart(i) || edits.isNotEmpty()) return null
            var next = i + 1
            if (word(i) == "half" && isArticle(next)) next++
            val v = Lexicon.numberWords.getValue(word(i)!!)
            if (v != was.quantity) return null
            val now = v * by
            val times = if (kind(next) == Kind.NUM) " x" else ""
            edits +=
                Edit(
                    toks[i].start, toks[next - 1].end, exact(now), shown(now, unitAt(next)?.first) + times, next, v, now,
                    container = isCountedPack(next),
                )
            return next
        }

        // ---- plurals -----------------------------------------------------------------------

        /** "1 onion" is "2 onions", "2 tins" halved is "1 tin": the word after an amount that passes one. */
        fun plurals(edits: List<Edit>): List<Edit> =
            edits.filter { it.next >= 0 && (it.from > Rational.ONE) != (it.to > Rational.ONE) }.mapNotNull { e ->
                val many = e.to > Rational.ONE
                unitAfter(e.next, many) ?: when {
                    e === edits.first() -> if (was.unit == null) thing(e.next, many) else null
                    unitAt(e.next) == null -> laterThing(e.next, many)
                    else -> null
                }
            }

        private fun unitAfter(
            from: Int,
            many: Boolean,
        ): Edit? {
            // "1 (14.5-oz) can"
            var i = if (kind(from) == Kind.LPAREN) (from until toks.size).firstOrNull { kind(it) == Kind.RPAREN }?.plus(1) ?: from else from
            var sized = false // past the 28 of "1 28-ounce can"
            while (i < toks.size) {
                val w = word(i)
                if (w != null) {
                    val measure = w in Lexicon.lengths || unitAt(i)?.first?.dimension.let { it != null && it != Dimension.COUNT }
                    if (!(sized && measure)) form(w, many)?.let { return Edit(toks[i].start, toks[i].end, toks[i].text, it) }
                    if (w != "x" && w !in Lexicon.qualifiers && !(sized && measure)) break
                } else if (kind(i) == Kind.NUM) {
                    sized = true
                } else if (kind(i) != Kind.DASH && toks[i].text != "×" && !(sized && kind(i) == Kind.SLASH)) {
                    break
                }
                i++
            }
            // "1 garlic clove", "1 salmon fillet", "1 cardamom pod"
            val end = (i until toks.size).firstOrNull { kind(it) != Kind.WORD || word(it) in ENDS } ?: toks.size
            val last =
                (i until end).lastOrNull { unitAt(it)?.first in Lexicon.trailingUnits || word(it) in Lexicon.otherUnits } ?: return null
            return form(word(last)!!, many)?.let { Edit(toks[last].start, toks[last].end, toks[last].text, it) }
        }

        /** The catalogue's own plural of the thing, where the line says it in the other form. */
        private fun thing(
            from: Int,
            many: Boolean,
        ): Edit? {
            val e = normaliser.entry(was.name) ?: return null
            return turned(e, from, many)
        }

        /** "plus 1 egg yolk", "from 1 lemon": the thing a later amount counts, where the catalogue knows it. */
        private fun laterThing(
            from: Int,
            many: Boolean,
        ): Edit? {
            val at = (from until toks.size).firstOrNull { word(it) !in Lexicon.qualifiers } ?: return null
            val words = (at until minOf(at + LONGEST_NAME, toks.size)).takeWhile { kind(it) == Kind.WORD }
            for (n in words.size downTo 1) {
                // "1 egg yolk" is not an egg.
                val after = word(at + n)
                if (after != null && after !in ENDS && after !in Lexicon.prep) continue
                val said = words.take(n).joinToString(" ") { toks[it].text }
                val e = normaliser.entry(said) ?: continue
                if (CatalogKey.of(said) == CatalogKey.of(if (many) e.name else e.plural)) return turned(e, at, many)
            }
            return null
        }

        private fun turned(
            e: CatalogEntry,
            from: Int,
            many: Boolean,
        ): Edit? {
            val (has, wants) = if (many) e.name to e.plural else e.plural to e.name
            if (has.equals(wants, ignoreCase = true) || from >= toks.size) return null
            val at = Regex("(?i)(?<![\\p{L}-])" + Regex.escape(has) + "(?![\\p{L}-])").find(raw, toks[from].start)?.range ?: return null
            if (edits.any { it.start > toks[from].start && it.start < at.first }) return null
            val same = has.commonPrefixWith(wants, ignoreCase = true).length
            return Edit(at.first + same, at.last + 1, raw.substring(at.first + same, at.last + 1), wants.drop(same))
        }

        // ---- tokens -----------------------------------------------------------------------

        private fun kind(i: Int): Kind? = toks.getOrNull(i)?.kind

        private fun word(i: Int): String? = toks.getOrNull(i)?.takeIf { it.kind == Kind.WORD }?.text?.lowercase()

        private fun unitAt(i: Int): Pair<QtyUnit, Int>? = parser.unitAt(toks, i)
    }

    private enum class Role {
        AMOUNT,

        /** A size, a time, a cut: stays. */
        SIZE,

        /** The size of the one thing the line is about. */
        ONE_OF_A_SIZE,
        UNKNOWN,
    }

    private companion object {
        val CLAUSE_ENDS = setOf(Kind.COMMA, Kind.SEMI, Kind.LPAREN, Kind.RPAREN)
        val TIMES = setOf("min", "mins", "minute", "minutes", "hour", "hours", "hr", "hrs", "second", "seconds", "sec", "secs", "degrees")
        val ABOUT =
            setOf("about", "approx", "approximately", "around", "roughly", "scant", "generous", "heaped", "rounded", "level", "good")

        /** Before a number that is not an amount of this line: "cut in 4", "serves 4". */
        val NOT_AMOUNTS = setOf("in", "per", "serves", "for", "type", "no", "number", "at", "over")
        val BEFORE_AMOUNT = ABOUT + setOf("of", "or", "and", "plus", "extra", "another", "with", "from", "x", "juice", "zest")
        val NOTES = setOf("note", "notes")
        val DEGREES = setOf("c", "f", "celsius", "fahrenheit", "centigrade")
        val WEIGHING = setOf("weighing", "of")
        val QUOTES = setOf("\"", "”")
        val SIGNS = setOf("+", "&", "/", "⁄")
        val PIECES = setOf("piece", "pieces", "knob", "thumb", "stick", "length", "chunk", "slice", "strip", "root")

        /** Where a line stops being about the thing the first amount counts. */
        val ENDS = setOf("and", "or", "plus", "for", "with", "from", "to", "in", "into", "cut")

        /** What a size can be the size of, besides [Lexicon.containers]; without their "s". */
        val PACKS =
            setOf(
                "bag", "bottle", "loaf", "punnet", "carton", "tub", "pot", "block", "bar", "ball", "slab", "tray", "sheet", "pouch", "box",
            )

        val METRIC = setOf(QtyUnit.G, QtyUnit.ML, QtyUnit.KG, QtyUnit.L)

        val ABBREVIATED = setOf("tsp", "tbsp", "tbs", "tbl", "pkg", "ltr", "lb", "pt", "qt", "ml", "gm")

        /** "cup" → "cups" and back, for the unit words the parser knows in both forms. */
        val FORMS: Map<String, Pair<String, String>> =
            buildMap {
                val words = Lexicon.units.keys + Lexicon.otherUnits
                for (one in words - ABBREVIATED) {
                    val many =
                        when {
                            one == "leaf" -> "leaves"
                            one == "loaf" -> "loaves"
                            listOf("ch", "sh", "x", "s").any { one.endsWith(it) } -> one + "es"
                            else -> one + "s"
                        }
                    if (one.length > 2 && many in words) {
                        put(one, one to many)
                        put(many, one to many)
                    }
                }
            }

        fun form(
            word: String,
            many: Boolean,
        ): String? = FORMS[word]?.let { (one, more) -> if (many) more else one }?.takeIf { it != word }

        /** To read back: "2⅔", one token where there is a character for it, else "2 5/7". */
        fun exact(r: Rational): String {
            val whole = r.num / r.den
            val rest = r.num % r.den
            val glyph = (GLYPHS + EIGHTHS).firstOrNull { it.first == Rational.of(rest, r.den) }?.second
            return when {
                rest == 0L -> "$whole"
                glyph != null -> if (whole == 0L) glyph else "$whole$glyph"
                whole == 0L -> "$rest/${r.den}"
                else -> "$whole $rest/${r.den}"
            }
        }

        /** As a cook would weigh or count it: grams and millilitres whole, kilos to 10 g, the rest in kitchen fractions. */
        fun shown(
            r: Rational,
            unit: QtyUnit?,
        ): String =
            when (unit) {
                QtyUnit.G, QtyUnit.ML -> decimal(r.toDouble(), if (r < Rational.of(10)) 1 else 0)
                QtyUnit.KG, QtyUnit.L -> decimal(r.toDouble(), 2)
                else -> cook(r)
            }

        private fun decimal(
            v: Double,
            places: Int,
        ): String = String.format(Locale.ROOT, "%.${places}f", v).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }

        private val GLYPHS =
            listOf(
                Rational.ZERO to "",
                Rational.of(1, 8) to "⅛",
                Rational.of(1, 4) to "¼",
                Rational.of(1, 3) to "⅓",
                Rational.of(1, 2) to "½",
                Rational.of(2, 3) to "⅔",
                Rational.of(3, 4) to "¾",
            )

        private val EIGHTHS = listOf(Rational.of(3, 8) to "⅜", Rational.of(5, 8) to "⅝", Rational.of(7, 8) to "⅞")

        /** The nearest kitchen fraction when it is within one part in twenty; else a decimal, never a rounder lie. */
        fun cook(r: Rational): String {
            val v = r.toDouble()
            val whole = Math.floor(v).toLong()
            EIGHTHS.firstOrNull { it.first == r - Rational.of(whole) }?.let { return if (whole == 0L) it.second else "$whole${it.second}" }
            val candidates =
                GLYPHS.map { (f, g) -> whole + f.toDouble() to (if (whole == 0L) g else "$whole$g") } + (whole + 1.0 to "${whole + 1}")
            val (near, text) = candidates.filter { it.second.isNotEmpty() }.minBy { Math.abs(it.first - v) }
            return if (Math.abs(near - v) <= v * CLOSE) text else decimal(v, if (v < 1) 2 else 1)
        }

        const val CLOSE = 0.05

        /** Words in the longest name looked for after a later amount. */
        const val LONGEST_NAME = 3
    }
}
