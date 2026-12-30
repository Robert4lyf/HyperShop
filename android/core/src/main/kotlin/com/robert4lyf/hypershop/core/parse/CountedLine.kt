package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational

/**
 * What a recipe's line counts, and the sizes it says, so that packs can be counted by what they hold (`Merger.bought`).
 * "2 x 400g tins tomatoes" counts tins, and 400 g is what each holds. "8 rashers (200g) bacon" counts rashers, and nothing
 * says the 200 g is of each.
 */
internal class CountedLine private constructor(
    /**
     * How many the line itself says ("2 tins (800g)"; the most of "2-3"), or null. An amount typed over it since is
     * another number: what the line says of all of them is of these.
     */
    val count: Rational?,
    /** The word after the count ("tins", "rashers"); null when the line has none. */
    val counted: String?,
    /** The size written between the count and that word: what each one holds. */
    val sized: Size?,
    /** "2 x 250g": [sized] is of each, where "4 large (800g) tomatoes" may be of them all. */
    val times: Boolean,
    /** Every size of what is counted: [sized], one before a container ("800g tins"), or by itself in brackets or commas. */
    val sizes: List<Size>,
    /** "Drained", of anything in the line: a size after it may be of what is left. */
    val saysDrained: Boolean,
) {
    /** "800g"; of "800g/28oz" the first. */
    data class Size(
        val amount: Rational,
        val unit: QtyUnit,
        /** "800g each", "each 800g", "800g per tin". */
        val each: Boolean,
        /** "400g tin": a container's, though perhaps not of what is counted: "9 sheets lasagne (250g pack)". */
        val container: Boolean,
        /** "(2 x 150g)": how many of the size, after the count itself. */
        val of: Rational?,
        /** "240g drained": less than the tin says it holds. */
        val drained: Boolean,
    )

    /** What is counted is something food is sold in. */
    val countsContainers: Boolean get() = counted != null && singular(counted) in CONTAINERS

    /** What is counted is a [container] ("carton"), said in one or more. */
    fun counts(container: String): Boolean = counted != null && singular(counted) == container

    private class Reader(
        private val toks: List<Token>,
    ) {
        fun kind(i: Int): Kind? = toks.getOrNull(i)?.kind

        fun word(i: Int): String? = toks.getOrNull(i)?.takeIf { it.kind == Kind.WORD }?.text?.lowercase()

        fun isTimes(i: Int) = word(i) == "x" || toks.getOrNull(i)?.text == "×"

        /** The size at [i] and the token after it: "800g", "14-ounce", "1½ lb", "1lb 2oz", "800g/28oz", "75cl". */
        fun measure(i: Int): Triple<Rational, QtyUnit, Int>? {
            var amount = toks.getOrNull(i)?.value ?: return null
            var j = i + 1
            if (kind(j) == Kind.NUM && amount.isWhole && toks[j].value!! < Rational.ONE) amount += toks[j++].value!!
            if (kind(j) == Kind.DASH) j++
            val part = Lexicon.metricParts[word(j)]?.takeIf { word(j)?.endsWith("l") == true || "lit" in word(j).orEmpty() }
            val unit =
                when {
                    part != null -> QtyUnit.ML
                    word(j) == "fl" -> QtyUnit.FL_OZ.also { j += if (kind(j + 1) == Kind.PERIOD) 2 else 1 }
                    else -> Lexicon.units[word(j)]?.takeIf { it in UNITS } ?: return null
                }
            j++
            if (kind(j) == Kind.PERIOD) j++
            if (unit == QtyUnit.LB && kind(j) == Kind.NUM) {
                measure(
                    j,
                )?.takeIf { it.second == QtyUnit.OZ }?.let { return Triple(amount * Rational.of(16) + it.first, it.second, it.third) }
            }
            if (kind(j) == Kind.SLASH) measure(j + 1)?.let { j = it.third }
            return Triple(if (part != null) amount * part else amount, unit, j)
        }

        /** The size at [i], with what is said of it on either side, and whether it stands by itself. */
        fun size(i: Int): Triple<Size, Int, Boolean>? {
            val (amount, unit, end) = measure(i) ?: return null
            var each = false
            var drained = false
            var b = i - 1
            val of = if (isTimes(b)) toks.getOrNull(b - 1)?.value?.takeIf { it > Rational.ZERO } else null
            if (of != null) b -= 2
            while (kind(b) == Kind.PERIOD || kind(b) == Kind.COLON || word(b) in BESIDE) {
                each = each || word(b) == "each"
                drained = drained || word(b) == "drained"
                b--
            }
            var a = end
            val container = word(a)?.let { singular(it) in CONTAINERS } == true
            if (container) a++
            while (kind(a) == Kind.COMMA && word(a + 1) in BESIDE || word(a) in BESIDE) {
                each = each || word(a) == "each" || word(a) == "per"
                drained = drained || word(a) == "drained"
                a += if (word(a) == "per") 2 else 1
            }
            val alone = (b < 0 || kind(b) in EDGES) && (a >= toks.size || kind(a) in EDGES)
            return Triple(Size(amount, unit, each, container, of, drained), end, alone)
        }

        /** How many, what is counted from [from] on, and the token of the size said before it, or -1. */
        private fun head(from: Int): Triple<Rational?, String?, Int> {
            var i = from
            var sizedAt = -1
            while (i < toks.size && word(i) in BESIDE) i++
            var count = Lexicon.numberWords[word(i)]
            if (kind(i) == Kind.NUM && measure(i) == null) {
                // "1", "1 ½", "2-3"
                count = toks[i++].value
                if (kind(i) == Kind.NUM && measure(i) == null) count = toks[i++].value?.let { count?.plus(it) }
                val range = kind(i) == Kind.DASH || word(i) == "to" || word(i) == "or"
                if (range && kind(i + 1) == Kind.NUM && measure(i + 1) == null) {
                    count = toks[i + 1].value
                    i += 2
                }
            }
            while (i < toks.size) {
                val at = if (kind(i) == Kind.LPAREN) i + 1 else i
                val end = if (sizedAt < 0) measure(at)?.third else null
                val w = word(i)
                when {
                    end != null -> {
                        sizedAt = at
                        i = end
                    }
                    kind(i) == Kind.NUM || kind(i) == Kind.LPAREN -> return Triple(count, null, sizedAt)
                    w == null || isTimes(i) || w in Lexicon.numberWords || w in Lexicon.qualifiers || w in BESIDE || w in FILLERS -> i++
                    else -> return Triple(count, w, sizedAt)
                }
            }
            return Triple(count, null, sizedAt)
        }

        fun line(): CountedLine {
            var (count, counted, sizedAt) = head(0)
            // "Chopped tomatoes, 2 x 800g tins", "For the sauce: 2 x 800g tins tomatoes": the count comes later.
            val led = kind(0) == Kind.NUM || word(0) in Lexicon.numberWords || word(0) in BESIDE
            if (!led && counted?.let { singular(it) in CONTAINERS } != true) {
                var depth = 0
                val first =
                    toks.indices.firstOrNull {
                        if (kind(it) == Kind.LPAREN) {
                            depth++
                        } else if (kind(it) == Kind.RPAREN) {
                            depth--
                        }
                        depth == 0 && kind(it) == Kind.NUM
                    }
                first?.let(::head)?.takeIf { it.second != null }?.let {
                    count = it.first
                    counted = it.second
                    sizedAt = it.third
                }
            }
            val sized = if (sizedAt < 0) null else size(sizedAt)?.first?.copy(of = null)
            // "2 tins tomatoes, plus a 500g carton passata": from there it is about something else.
            val other = toks.indices.firstOrNull { word(it) in JOINS } ?: toks.size
            val more =
                toks.indices.filter { it != sizedAt && kind(it) == Kind.NUM }.mapNotNull { at ->
                    size(at)?.takeIf { it.third || it.first.container && at < other }?.first
                }
            return CountedLine(
                count?.takeIf {
                    it > Rational.ZERO
                },
                counted,
                sized,
                sizedAt > 0 && isTimes(sizedAt - 1),
                listOfNotNull(sized) + more,
                toks.indices.any { word(it) == "drained" },
            )
        }
    }

    companion object {
        /** What a container's size is said in: not spoons or cups, which say what it gives. */
        val UNITS = setOf(QtyUnit.G, QtyUnit.KG, QtyUnit.OZ, QtyUnit.LB, QtyUnit.ML, QtyUnit.L, QtyUnit.FL_OZ, QtyUnit.PINT, QtyUnit.QUART)

        private val CONTAINERS =
            setOf(
                "tin", "can", "jar", "pack", "packet", "package", "sachet", "envelope", "bottle", "carton", "pot", "tub", "block",
                "bag", "box", "tube", "pouch", "punnet", "tray", "net",
            )

        /** Words that go with a size, on either side of it. */
        private val BESIDE =
            setOf("each", "per", "about", "approx", "approximately", "around", "roughly", "net", "weight", "drained", "when")
        private val FILLERS = setOf("size", "sized", "of", "quality", "couple")
        private val JOINS = setOf("plus", "and", "or")
        private val EDGES = setOf(Kind.LPAREN, Kind.RPAREN, Kind.COMMA, Kind.SEMI, Kind.DASH)

        private fun singular(word: String): String =
            when {
                word.endsWith("xes") || word.endsWith("ches") -> word.dropLast(2)
                else -> word.removeSuffix("s")
            }

        fun of(raw: String): CountedLine = Reader(Tokeniser.tokenise(raw.take(Tokeniser.MAX_LINE))).line()
    }
}
