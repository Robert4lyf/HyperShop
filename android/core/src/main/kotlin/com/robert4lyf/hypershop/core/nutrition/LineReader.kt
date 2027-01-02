package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale

/** Which food a line names. */
internal sealed interface FoodMatch {
    data class One(
        val food: Food,
    ) : FoodMatch

    /** It could be any of these, and the line doesn't say: dried or tinned, lean or not. Empty: none in the table fits. */
    data class Choice(
        val foods: List<Food>,
    ) : FoodMatch

    /** Weighed with its bone, skin or peel, and the table has no figures for it weighed so. */
    data class WithWaste(
        val foods: List<Food>,
    ) : FoodMatch

    data object None : FoodMatch
}

/** How much a line says, before any food turns it into grams. */
internal sealed interface Amount {
    data class Grams(
        val grams: Exact,
        val range: Boolean = false,
        /** The line says this is what was left once drained. */
        val drained: Boolean = false,
        /** The weight of whole things as they come ("1 squash (about 800g)"): peel, core and all. */
        val asBought: Boolean = false,
    ) : Amount

    data class Millilitres(
        val ml: Exact,
        val range: Boolean = false,
        /** The measure the recipe used, when it was a cup or a spoon: a portion weight for that same measure fits best. */
        val measure: Measure = Measure.ML,
    ) : Amount

    /** So many of something ([unit] null), or of a count unit, with nothing in the recipe saying what they weigh. */
    data class Count(
        val n: Exact,
        val unit: QtyUnit?,
        val range: Boolean = false,
    ) : Amount

    data object NotGiven : Amount

    /** An amount no recipe has: more than [LineEdit.MAX_GRAMS]. */
    data object Absurd : Amount
}

/**
 * Reads one saved line for nutrition: which food, and how much the recipe itself says. It looks at the line and at
 * nothing else: not the shopping catalogue (which merges what is bought together, lemon juice with lemons), not a pack
 * or tin size the recipe doesn't state, not what one of anything weighs. What it can't read from the line it says it
 * can't.
 */
internal class LineReader(
    private val ref: NutritionReference,
) {
    fun match(p: ParsedIngredient): FoodMatch {
        // "Extra large eggs" are eggs for finding the food ("extra" can be left in the name with "large" gone to the
        // note); [size] reads the size from the line itself.
        val sized = "large" in FoodNames.words(p.name + " " + p.note.orEmpty())
        val nameWords = FoodNames.words(p.name).filterNot { sized && it == "extra" }
        val said = FoodNames.words(p.raw) + FoodNames.words(p.note.orEmpty())
        val all = " " + FoodNames.key(said) + " "
        // The zest is not the fruit: "zest of 1 lemon", read as a lemon with "zest" for its note.
        val noted = FoodNames.words(p.note.orEmpty())
        val aPart = noted.firstOrNull() in PARTS || PART_OF.containsMatchIn(p.raw.lowercase())
        if (aPart && PARTS.none { it in nameWords }) return FoodMatch.None
        val full = FoodNames.key(nameWords)
        val bare = FoodNames.key(nameWords.filter { it !in STATE_WORDS && it !in DESCRIPTORS })
        val juice = ("juice" in said || "juiced" in said) && "juice" !in nameWords
        val qualifiers =
            QUALIFIERS.filter { " $it " in all }.let {
                    found ->
                found.filter { q -> found.none { it != q && " $q " in " $it " } }
            }
        val pctFat = PER_CENT_FAT.containsMatchIn(all)

        // The name as the table has it, with what the line says about it: "lean" may be in the note, or half of
        // "extra lean" may ("extra beef mince", lean). Last, the name with those words out of it: the table's plain one.
        val plain = FoodNames.key(FoodNames.words(bare).filter { w -> qualifiers.none { w in it.split(' ') } })
        var key: String? = null
        var unanswered = pctFat
        for (base in listOf(full, bare, plain).distinct()) {
            if (base.isEmpty()) continue
            val named = if (juice) "$base juice" else base
            val open = qualifiers.filter { " $it " !in " $named " }
            val with =
                open.firstNotNullOfOrNull {
                        q ->
                    listOf("$q $named", "$named $q").firstOrNull { ref.concepts(it).isNotEmpty() }?.let { it to q }
                }
            if (with != null) {
                key = with.first
                unanswered = unanswered || open.any { it != with.second }
                break
            }
            if (ref.concepts(named).isNotEmpty()) {
                key = named
                // "Light olive oil": the table has olive oil, and not that one.
                unanswered = unanswered || open.isNotEmpty()
                break
            }
        }
        if (key == null) return FoodMatch.None
        val concepts = ref.concepts(key)
        val keyWords = key.split(' ')
        val words = (nameWords + FoodNames.words(p.note.orEmpty())).map(FoodNames::singular).filter { it !in keyWords }
        val state =
            State(
                cooked = COOKED.any { it in words },
                canned = p.unit == QtyUnit.TIN || CANNED.any { it in words },
                drained = "drained" in words,
                dried = DRIED.any { it in words },
                raw = RAW.any { it in words },
                waste = WASTE.any { " $it " in all } && WASTE.none { " $it " in " $key " },
            )
        val picked = concepts.map { pick(ref.variants(it), state) }
        // "1 x 400g tin of plum tomatoes": of the foods the name can mean, the only one that comes in a tin.
        val tinned = picked.filter { it is FoodMatch.One && it.food.state in TINNED }.takeIf { state.canned }?.singleOrNull()
        val one = picked.singleOrNull() ?: tinned
        return when {
            one is FoodMatch.One && unanswered -> FoodMatch.Choice(ref.variants(one.food.concept))
            one != null -> one
            picked.any { it is FoodMatch.WithWaste } -> FoodMatch.WithWaste(concepts.flatMap(ref::variants))
            else ->
                FoodMatch.Choice(
                    picked.flatMap {
                        when (it) {
                            is FoodMatch.One -> listOf(it.food)
                            is FoodMatch.Choice -> it.foods
                            else -> emptyList()
                        }
                    },
                )
        }
    }

    private data class State(
        val cooked: Boolean,
        val canned: Boolean,
        val drained: Boolean,
        val dried: Boolean,
        val raw: Boolean,
        val waste: Boolean,
    )

    /** The one of a concept's foods the line means, by the state it says; a question when it doesn't say and it matters. */
    private fun pick(
        variants: List<Food>,
        s: State,
    ): FoodMatch {
        fun the(vararg states: FoodState) = variants.firstOrNull { it.state in states }
        val default = variants.firstOrNull { it.isDefault }
        val found =
            when {
                s.waste -> the(FoodState.WITH_WASTE) ?: return FoodMatch.WithWaste(variants)
                s.cooked -> the(FoodState.COOKED)
                s.canned || s.drained -> the(FoodState.CANNED_DRAINED, FoodState.CANNED)
                s.dried -> the(FoodState.DRIED)
                s.raw -> the(FoodState.RAW, FoodState.DRIED)
                else -> default
            }
        // A food with one state to be in (an oil) is that, whatever word came with it ("tinned coconut milk").
        return (found ?: default?.takeIf { it.state == FoodState.PLAIN })?.let(FoodMatch::One) ?: FoodMatch.Choice(variants)
    }

    /** What the line says of how much, in grams or millilitres, if it says. */
    fun amount(
        p: ParsedIngredient,
        locale: UnitLocale,
    ): Amount {
        val q = p.quantity?.takeIf { it > Rational.ZERO } ?: return Amount.NotGiven
        val max = p.quantityMax?.takeIf { it > q }
        // A range is not its upper end: that is what to buy. Half way, and it is said to be an estimate.
        val middle = if (max == null) Exact.of(q) else (Exact.of(q) + Exact.of(max)) / TWO
        val range = max != null
        val unit = p.unit
        val inNote = noteAmount(p.note)

        fun of(
            amount: Exact,
            u: QtyUnit,
            drained: Boolean = false,
            asBought: Boolean = false,
        ): Amount {
            val base = amount * Exact.of(u.baseFactor(locale) ?: return Amount.Count(middle, unit, range))
            if (base > LineEdit.MAX_GRAMS) return Amount.Absurd
            if (u.dimension == Dimension.MASS) return Amount.Grams(base, range, drained, asBought)
            val measure =
                when (u) {
                    QtyUnit.CUP -> Measure.CUP
                    QtyUnit.TBSP -> Measure.TBSP
                    QtyUnit.TSP -> Measure.TSP
                    else -> Measure.ML
                }
            return Amount.Millilitres(base, range, measure)
        }
        if (unit != null && unit.dimension != Dimension.COUNT) {
            // "2 cups (500ml)", "2 tbsp (30g)": the recipe's own metric figure is what was measured. Once, not as well.
            p.metricAlt?.let { (alt, altUnit) -> return of(Exact.of(alt) * middle / Exact.of(q), altUnit) }
            // "240g drained black beans"; not the 400 g of "400g black beans, 240g drained".
            val said = DRAINED_WEIGHT.find(p.raw.lowercase())?.let { Exact.parseDecimal(it.groupValues[1]) }
            val drained = (inNote?.drained == true && inNote.unit == null) || (said != null && said == Exact.of(q))
            return of(middle, unit, drained = drained)
        }
        // So many of something. "2 x 400g tins": the recipe says what each holds.
        val each =
            p.altQuantity?.takeIf { it > Rational.ZERO }?.let {
                    a ->
                p.altUnit?.takeIf { it.dimension != Dimension.COUNT }?.let { a to it }
            }
        // "2 chicken breasts (about 300g)": each, or both? Only when the line says, or there is one of it.
        val noted =
            inNote?.unit?.let { u ->
                when {
                    inNote.each -> inNote.value * middle to u
                    inNote.total || (q == Rational.ONE && !range) -> inNote.value to u
                    else -> null
                }
            }
        if (noted != null && inNote.drained) return of(noted.first, noted.second, drained = true)
        if (each != null && unit in CONTAINERS) return of(Exact.of(each.first) * middle, each.second)
        // "2 x 150g chicken breasts": the recipe says what each weighs, as it comes.
        if (each != null && unit == null) return of(Exact.of(each.first) * middle, each.second, asBought = true)
        // Whole things with their weight: as they come, not as they are eaten.
        if (noted != null) return of(noted.first, noted.second, asBought = unit == null)
        return Amount.Count(middle, unit, range)
    }

    private data class NoteAmount(
        val value: Exact,
        val unit: QtyUnit?,
        val each: Boolean,
        val total: Boolean,
        val drained: Boolean,
    )

    /** A weight in a line's note: "about 300g", "150g each", "600g total", "480g drained weight"; or only "drained weight". */
    private fun noteAmount(note: String?): NoteAmount? {
        val text = note?.lowercase() ?: return null
        val m = IN_NOTE.find(text)
        val drained = "drained weight" in text
        if (m == null) return if (drained) NoteAmount(Exact.ZERO, null, each = false, total = false, drained = true) else null
        val value = Exact.parseDecimal(m.groupValues[1]) ?: return null
        val unit = QtyUnit.fromSerial(m.groupValues[2]) ?: return null
        val after = m.groupValues[3]
        // "(240g drained weight)", or "(240g drained)" and no more.
        val isDrained = drained || text.substring(m.range.last + 1).trimStart().startsWith("drained")
        return NoteAmount(
            value,
            unit,
            each = after == "each",
            total = after.endsWith("total") || after == "altogether",
            drained = isDrained,
        )
    }

    /**
     * The size the line gives the thing ("2 large onions"), or null. "Extra large" before "large"; a size is only ever
     * matched to a portion of exactly that size.
     */
    fun size(p: ParsedIngredient): String? {
        val words = FoodNames.words(p.name + " " + p.note.orEmpty())
        if ("extra" in words && "large" in words && "lean" !in words) return "extra large"
        return SIZES.firstOrNull { it in words }
    }

    /**
     * What the line says its food is, for what you asked to be remembered ([Said]): the name as read, and every other
     * word on the line that is not known to say nothing about the food (its amount and unit, its size, how it was cut,
     * "the", "of"). Known the wrong way round on purpose: a word this reader has never seen ("mini", "oat", "smoked",
     * "skin") is part of what the line says, and a line with it is another line. Null for a line with no name to go
     * by, or too much on it to be sure of.
     */
    fun said(
        p: ParsedIngredient,
        locale: UnitLocale,
    ): Said? {
        val name = FoodNames.key(FoodNames.words(p.name).filterNot { it in SIZE_WORDS })
        if (name.isEmpty() || name.length > MAX_NAME) return null
        val named = name.split(' ').toSet()
        val rest =
            (FoodNames.words(p.raw) + FoodNames.words(p.note.orEmpty()))
                .filterNot { AMOUNT.matches(it) || it in SIZE_WORDS || it in UNIT_WORDS }
                .map(FoodNames::singular)
                .filterNot { it in named || it in SAYS_NOTHING || it in UNIT_WORDS }
        val marks = (rest + listOfNotNull("tinned".takeIf { p.unit == QtyUnit.TIN })).distinct().sorted()
        if (marks.size > MAX_MARKS) return null
        return Said(if (locale == UnitLocale.US) UsualEntry.US else UsualEntry.METRIC, name, marks)
    }

    /** How a thing measured by the cup or spoon was cut or packed, as far as the line says: a cup chopped is not a cup whole. */
    fun prep(p: ParsedIngredient): List<String> =
        (FoodNames.words(p.raw) + FoodNames.words(p.note.orEmpty())).map(FoodNames::singular).filter {
            it in CUT || it in PACKED
        }.distinct().sorted()

    /** The line's words after its own amount ("2", "1 1/2", "half a dozen"), which is in the line as parsed. */
    private fun afterTheAmount(p: ParsedIngredient): List<String> {
        val words = FoodNames.words(p.raw)
        val amount = FoodNames.words(p.quantityText.orEmpty())
        if (amount.isNotEmpty() && words.take(amount.size) == amount) return words.drop(amount.size)
        // Not said the way it was read (a line Claude read): whatever amount the line opens with.
        return words.dropWhile { AMOUNT.matches(it) || it in NUMBER_WORDS || it == "a" || it == "an" || it == "half" }
    }

    /** Said of a whole thing that was cut up ("cut into 8 wedges", "cut in half"): the words before [i] say so. */
    private fun ofTheWhole(
        words: List<String>,
        i: Int,
    ) = words.subList(maxOf(0, i - CUT_REACH), i).any { it == "into" || it == "in" }

    /**
     * The line counts parts of a thing, not whole ones: "2 chicken breasts (halves)", "4 pieces". How many whole ones
     * that is, nobody can say from the line. Not "2 onions, cut into wedges" (whole ones, cut), not a part that is the
     * line's own unit ("3 slices"), and not a part in the food's own name ("chicken pieces" is what it is called).
     */
    fun countsParts(p: ParsedIngredient): Boolean {
        val named = FoodNames.words(p.name).map(FoodNames::singular).toSet()
        val words = afterTheAmount(p) + FoodNames.words(p.note.orEmpty())
        return words.indices.any { i ->
            val w = FoodNames.singular(words[i])
            w in PARTS_OF_ONE && w !in named && w != p.unit?.serial && !ofTheWhole(words, i)
        }
    }

    /**
     * The line has another amount on it besides its own: "2 onions (3 if small)", "2 eggs plus 1". Which is meant is
     * a doubt. Not the number of pieces a whole thing is cut into, a footnote's number, or a weight (that is
     * [saysAWeight]'s).
     */
    fun saysAnotherAmount(p: ParsedIngredient): Boolean {
        val words = afterTheAmount(p) + FoodNames.words(p.note.orEmpty())
        return words.indices.any { i ->
            (words[i].all(Char::isDigit) || words[i] in NUMBER_WORDS) && !ofTheWhole(words, i) && words.getOrNull(i - 1) !in FOOTNOTE
        }
    }

    /** A word an amount is written with: a number, a fraction, a unit, "x", "a". Not a size and not a thing. */
    fun isAmountWord(word: String): Boolean {
        val w = word.lowercase().trim('(', ')', ',', '.')
        return w.isNotEmpty() && (w.any { it.isDigit() || it in FRACTIONS } || w in UNIT_WORDS || w in NUMBER_WORDS || w in AMOUNT_JOINS)
    }

    /** "1 celery stick": the line counts sticks by the thing's own name, where "1 stick celery" has them for its unit. */
    fun namesAStick(p: ParsedIngredient): Boolean =
        FoodNames.words(p.name).let { it.size > 1 && FoodNames.singular(it.last()) in setOf("stick", "stalk") }

    /** Words that are all about how a thing comes or was cut, none of them a thing: "sliced", "fresh", "frozen". */
    fun saysNothingOfTheFood(words: List<String>): Boolean =
        FoodNames.words(words.joinToString(" ")).all {
            val w = FoodNames.singular(it)
            it in SAYS_NOTHING || w in SAYS_NOTHING || it in DESCRIPTORS || it in STATE_WORDS || it in SIZE_WORDS
        }

    /**
     * What the line says of the form a spoon of a spice was in: a spoon of ground pepper is not a spoon of
     * peppercorns, and a weight for one is not used for the other ([PortionForm]).
     */
    fun allows(
        p: ParsedIngredient,
        form: PortionForm,
    ): Boolean {
        val words = (FoodNames.words(p.raw) + FoodNames.words(p.name) + FoodNames.words(p.note.orEmpty())).map(FoodNames::singular)
        val ground = GROUND.any { it in words }
        return when (form) {
            PortionForm.ANY -> true
            PortionForm.GROUND -> ground
            PortionForm.WHOLE -> !ground && WHOLE.any { it in words }
            PortionForm.LEAVES -> !ground
        }
    }

    /** The line says it is weighed or counted with its bone, skin, shell or peel. */
    fun withWaste(p: ParsedIngredient): Boolean {
        val all = " " + FoodNames.key(FoodNames.words(p.raw) + FoodNames.words(p.note.orEmpty())) + " "
        return WASTE.any { " $it " in all }
    }

    /** The recipe gives a weight or a volume of its own beside a count or a cup, used or not: "2 chicken breasts (about 300g)". */
    fun saysAWeight(p: ParsedIngredient): Boolean =
        noteAmount(p.note)?.unit != null || p.metricAlt != null ||
            (p.altQuantity != null && p.altUnit?.dimension != Dimension.COUNT) || WEIGHT_SAID.containsMatchIn(p.raw.lowercase())

    /** The line says something was drained: of a tin's weight, that the tin is not what was eaten. */
    fun saysDrained(p: ParsedIngredient): Boolean = "drained" in FoodNames.words(p.raw) + FoodNames.words(p.note.orEmpty())

    /** Whether a weight on [p] is of a tin with its liquid, for a food whose figures are for it drained. */
    fun weighedInTheTin(p: ParsedIngredient): Boolean {
        val words = FoodNames.words(p.raw) + FoodNames.words(p.note.orEmpty())
        return p.unit == QtyUnit.TIN || CANNED.any { it in words } || "drained" in words
    }

    private companion object {
        val TWO = Exact.of(2)
        val COOKED = setOf("cooked", "leftover", "precooked")
        val CANNED = setOf("tinned", "canned")
        val DRIED = setOf("dried", "dry")
        val RAW = setOf("raw", "uncooked")
        const val FRACTIONS = "½⅓⅔¼¾⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞"
        val AMOUNT_JOINS = setOf("x", "×", "a", "an", "half", "of", "to", "-", "–", "and")
        val GROUND = setOf("ground", "powder", "powdered")
        val WHOLE = setOf("whole", "seed", "peppercorn")

        /** A weight with "drained" straight after it is a weight of what was drained: "240g drained chickpeas". */
        val DRAINED_WEIGHT = Regex("""(\d+(?:\.\d+)?)\s*(?:g|kg|oz|lb|lbs|grams?|ounces?|pounds?)\s+(?:of\s+)?(?:well[- ])?drained\b""")
        val TINNED = setOf(FoodState.CANNED, FoodState.CANNED_DRAINED)
        val STATE_WORDS = COOKED + CANNED + DRIED + RAW + setOf("drained", "frozen")
        val PARTS = setOf("zest", "rind", "peel", "zested")
        val PART_OF = Regex("""\b(?:zest|rind|peel)\s+(?:of|from)\b""")
        val CONTAINERS = setOf(QtyUnit.TIN, QtyUnit.JAR, QtyUnit.PACKET)
        val SIZES = listOf("small", "medium", "large")
        const val MAX_NAME = 80

        const val MAX_MARKS = 12

        /** How far back "into" or "in" may be from a part for it to be a cut of the whole: "cut into 8 bite-sized pieces". */
        const val CUT_REACH = 4
        val NUMBER_WORDS = setOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "dozen")
        val FOOTNOTE = setOf("note", "notes", "tip", "step")

        /** A part of one thing. So many of these are not so many of the thing. */
        val PARTS_OF_ONE =
            setOf(
                "half", "halve", "quarter", "third", "wedge", "segment", "chunk", "strip", "ring", "cube", "piece", "slice", "bite",
                "portion", "section", "part",
            )

        /** A size is not part of a food's name: it is matched on its own, for a weight ([size]). */
        val SIZE_WORDS = setOf("small", "medium", "large", "extra", "sized", "size")

        /** A number, or a number and its unit run together ("300g", "75cm"). "5%" is not one: that is said of the food. */
        val AMOUNT = Regex("""\d+[a-z]{0,3}""")

        /** How an amount is written. What the unit was is in the line as parsed; its word says nothing of the food. */
        val UNIT_WORDS =
            setOf(
                "g", "gram", "grams", "kg", "kilo", "kilos", "kilogram", "kilograms", "oz", "ounce", "ounces", "lb", "lbs", "pound",
                "pounds", "ml", "millilitre", "millilitres", "milliliter", "milliliters", "l", "litre", "litres", "liter", "liters",
                "tsp", "tsps", "teaspoon", "teaspoons", "tbsp", "tbsps", "tbs", "tablespoon", "tablespoons", "cup", "cups", "clove",
                "cloves", "stalk", "stalks", "stick", "sticks", "slice", "slices", "fillet", "fillets", "head", "heads", "bunch",
                "bunches", "sprig", "sprigs", "piece", "pieces", "cm", "mm", "inch", "inches", "tin", "tins", "can", "cans", "jar",
                "jars", "packet", "packets", "pack", "packs",
            )

        /** How something was cut or handled. One of it weighs the same; a cup of it does not ([prep]). */
        val CUT =
            setOf(
                "chopped", "diced", "sliced", "grated", "shredded", "crushed", "cubed", "halved", "quartered", "finely", "roughly",
                "coarsely", "thinly", "thickly", "lightly", "freshly", "beaten", "whisked", "peeled", "trimmed", "cut", "torn", "crumbled",
                "sifted", "melted", "softened", "divided", "rinsed", "washed", "deseeded", "seeded", "chunk", "strip", "ring",
                "wedge", "bite", "half", "halve", "quarter", "cube", "julienned", "slivered", "shaved", "snipped", "picked", "patted",
            )

        /** How a cup or a spoon was filled. */
        val PACKED = setOf("packed", "heaped", "heaping", "rounded", "level", "scant", "generous", "loosely", "firmly")

        /** Words that say nothing about which food it is or what one of it weighs. Everything not here is taken to. */
        val SAYS_NOTHING =
            CUT + PACKED +
                setOf(
                    "a", "an", "the", "of", "and", "for", "to", "into", "in", "on", "at", "with", "from", "by", "as", "their", "its",
                    "it", "your", "you", "each", "plus", "more", "about", "approx", "approximately", "around", "note", "see", "recipe",
                    "below", "above", "room", "temperature", "hot", "cold", "warm", "chilled", "lukewarm", "taste", "needed", "if",
                    "preferred", "desired", "then", "well", "very", "until", "just", "good", "quality",
                ) +
                // An amount in words is an amount: what it came to is in the line as parsed.
                NUMBER_WORDS

        /** Any weight or volume written on the line, whatever it is of. */
        val WEIGHT_SAID = Regex("""\d\s*(?:g|kg|oz|lb|lbs|ml|l|gram|grams|ounce|ounces|pound|pounds)\b""")

        /** Said of a food without making it another food. Anything not here stays in the name, and an unknown name is unknown. */
        val DESCRIPTORS =
            setOf(
                "fresh", "freshly", "large", "small", "medium", "big", "ripe", "organic", "skinless", "boneless", "chopped", "finely",
                "roughly", "diced", "sliced", "grated", "peeled", "trimmed", "halved", "quartered", "cubed", "crushed", "shredded",
                "fillet", "fillets", "hot", "cold", "warm", "boiling", "lukewarm", "free", "range", "british", "good", "quality", "ground",
                "grinding", "juiced", "beaten", "sifted", "melted", "softened", "sized",
            )

        /** Words that make it a different food. One the table has no name with is a question, never dropped. */
        val QUALIFIERS =
            listOf(
                "extra lean", "lean", "reduced fat", "low fat", "half fat", "fat free", "full fat", "light", "lighter", "skimmed",
                "semi skimmed", "smoked", "unsmoked", "wholemeal", "wholewheat", "wholegrain", "brown", "salted", "unsalted",
                "sweetened", "unsweetened", "in brine", "in oil", "in sunflower oil", "in olive oil", "in spring water", "in water",
                "in syrup", "in juice", "in tomato sauce", "reduced salt", "low salt", "reduced sugar", "low sugar", "sugar free",
            )
        val PER_CENT_FAT = Regex("""\d+ ?% (?:fat|less fat)""")
        val WASTE =
            listOf(
                "bone in", "on the bone", "with bone", "with bones", "unpeeled", "skin on", "with skin", "with skins", "shell on",
                "in shell", "in their shell", "with stone", "with core", "with peel",
            )
        val IN_NOTE =
            Regex("""(?:^|[\s(,])(\d{1,6}(?:\.\d{1,3})?)\s*(g|kg|ml|l)\b\.?\s*(each|in total|total|altogether)?""")
    }
}
