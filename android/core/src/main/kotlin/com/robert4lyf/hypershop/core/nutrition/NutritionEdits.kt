package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.UnitLocale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/**
 * Which line of which recipe a correction is about: what the line says ([hash]), which of the lines that say exactly
 * that ([nth], from 0), and how many of them there were ([of]). A recipe can say "100 g sugar" twice; a correction to
 * the second is not one to the first, and when one of the two is taken out nobody can say which is left, so neither
 * keeps its correction.
 */
data class LineKey(
    val hash: String,
    val nth: Int,
    val of: Int,
)

/**
 * What a saved recipe's lines are known by, for nutrition. A recipe's copies (Edit and Add again make new ones, with
 * new ids) that say the same thing have the same keys; a line whose amount, unit, name, note or section changed has
 * another, and what was corrected about the old one does not follow it.
 */
object RecipeIdentity {
    private const val SEP = "\u001F"

    /** Everything about the line that says what was eaten and how much. Not its place in the recipe, nor how sure the parser was. */
    fun lineHash(
        p: ParsedIngredient,
        locale: UnitLocale,
    ): String =
        sha(
            listOf(
                "line-1",
                locale.name,
                p.raw,
                p.name,
                p.quantity,
                p.quantityMax,
                p.unit?.serial,
                p.altQuantity,
                p.altUnit?.serial,
                p.note,
                p.section,
                p.optional,
            ).joinToString(SEP) { it?.toString() ?: "\u0000" },
        )

    fun keys(
        lines: List<ParsedIngredient>,
        locale: UnitLocale,
    ): List<LineKey> {
        val hashes = lines.map { lineHash(it, locale) }
        val count = hashes.groupingBy { it }.eachCount()
        val seen = HashMap<String, Int>()
        return hashes.map { h -> LineKey(h, seen.merge(h, 1, Int::plus)!! - 1, count.getValue(h)) }
    }

    /** The recipe as a whole: its lines, whatever order they are in. What a confirmed number of portions is of. */
    fun recipeHash(
        lines: List<ParsedIngredient>,
        locale: UnitLocale,
    ): String = sha((listOf("recipe-1") + lines.map { lineHash(it, locale) }.sorted()).joinToString(SEP))

    /**
     * What an agreement to "these are fine to leave out" is an agreement to: these lines exactly, each for the reason it
     * was left out, in this recipe, by this food table. One more line left out, one fewer, another reason, another
     * table: another list, which nobody has agreed to.
     */
    fun omittedHash(
        recipe: String,
        referenceVersion: String,
        left: List<Pair<LineKey, String>>,
    ): String =
        sha(
            (listOf("omitted-1", recipe, referenceVersion) + left.map { (k, why) -> "${k.hash}:${k.nth}:${k.of}:$why" }.sorted())
                .joinToString(SEP),
        )

    internal fun sha(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).take(HASH_BYTES)
            .joinToString("") { "%02x".format(it) }

    const val HASH_BYTES = 16
}

/** What a label's figures are for. */
@Serializable
enum class LabelBasis {
    PER_100G,

    /** Per portion as the label counts them; [LabelEdit.portions] of those went in. */
    PER_PORTION,
}

/** Figures typed from a pack's label, as text ("12.5"), so that what was typed is what is kept. */
@Serializable
data class LabelEdit(
    val per: LabelBasis,
    val kcal: String,
    val protein: String,
    val fat: String? = null,
    val carbohydrate: String? = null,
    val fibre: String? = null,
    /** With [LabelBasis.PER_PORTION]: how many of the label's portions went into the recipe. */
    val portions: String? = null,
) {
    fun figure(n: Nutrient): Exact? =
        when (n) {
            Nutrient.ENERGY -> kcal
            Nutrient.PROTEIN -> protein
            Nutrient.FAT -> fat
            Nutrient.CARBOHYDRATE -> carbohydrate
            Nutrient.FIBRE -> fibre
        }?.let(Exact::parseDecimal)

    /** Why these can't be a label's figures, or null. Bounds, not nutrition advice: they catch a slipped digit. */
    fun problem(): String? {
        val given = listOfNotNull(kcal, protein, fat, carbohydrate, fibre)
        if (given.any { Exact.parseDecimal(it) == null }) return "A figure isn't a number"
        val e = figure(Nutrient.ENERGY)!!
        val p = figure(Nutrient.PROTEIN)!!
        val f = figure(Nutrient.FAT)
        val c = figure(Nutrient.CARBOHYDRATE)
        val fi = figure(Nutrient.FIBRE)
        val grams = listOfNotNull(p, f, c, fi)
        when (per) {
            LabelBasis.PER_100G -> {
                if (portions != null) return "Portions go with figures per portion"
                if (e > MAX_KCAL_100G) return "More than 900 kcal in 100 g"
                if (grams.sum() > MAX_G_100G) return "More than 100 g in 100 g"
            }
            LabelBasis.PER_PORTION -> {
                val n = portions?.let(Exact::parseDecimal) ?: return "How many portions went in?"
                if (!n.isPositive || n > MAX_PORTIONS) return "Portions out of range"
                if (e > MAX_KCAL_PORTION || grams.any { it > MAX_G_PORTION }) return "Too much for one portion"
            }
        }
        if (f != null && c != null) {
            // Energy is very nearly 4, 9 and 4 kcal a gram of protein, fat and carbohydrate (2 of fibre): half of that, or
            // far more than that with every gram left taken as alcohol, is a figure in the wrong box.
            val atwater = FOUR * p + NINE * f + FOUR * c
            if (e < atwater / TWO - SLACK) return "Too few kcal for that protein, fat and carbohydrate"
            if (per == LabelBasis.PER_100G) {
                val rest = (Exact.HUNDRED - grams.sum()).let { if (it.isPositive) it else Exact.ZERO }
                val most = atwater + TWO * (fi ?: Exact.ZERO) + SEVEN * rest + SLACK
                if (e > most) return "Too many kcal for that protein, fat and carbohydrate"
            }
        }
        return null
    }

    private companion object {
        val MAX_KCAL_100G = Exact.of(900)
        val MAX_G_100G = Exact.of(100)
        val MAX_KCAL_PORTION = Exact.of(5000)
        val MAX_G_PORTION = Exact.of(1000)
        val MAX_PORTIONS = Exact.of(100)
        val TWO = Exact.of(2)
        val FOUR = Exact.of(4)
        val SEVEN = Exact.of(7)
        val NINE = Exact.of(9)
        val SLACK = Exact.of(10)
    }
}

/**
 * What you said about one line, for nutrition only. It changes neither the recipe nor anything on the list.
 * [line], [nth] and [of] are its [LineKey]: said of a line that no longer says the same, it is not used.
 */
@Serializable
data class LineEdit(
    val line: String,
    val nth: Int = 0,
    val of: Int = 1,
    /** Not eaten: taken out, left on the plate, only there to cook with. */
    val excluded: Boolean = false,
    /** Count it although it is optional, to serve, or a seasoning. */
    val include: Boolean = false,
    /** The food it is ([Food.id]), where the app didn't know or chose another. */
    val food: String? = null,
    /** How much of it was eaten, in grams of the edible part ("248"). */
    val grams: String? = null,
    val label: LabelEdit? = null,
    /**
     * Which side of an "A or B" line it is: the side's own words as the page showed them ([LineOption.text]). It
     * stands only while the line still reads as having exactly that side; the amount and the food are then that
     * side's own, never the other's and never both.
     */
    val option: String? = null,
) {
    val key: LineKey get() = LineKey(line, nth, of)

    /** Something was said of what it is or what it weighs, or that it is to be counted: more than choosing a side. */
    val answers: Boolean get() = include || food != null || grams != null

    val gramsValue: Exact? get() = grams?.let(Exact::parseDecimal)

    /** Says nothing: the same as no correction. */
    val isEmpty: Boolean get() = !excluded && !include && food == null && grams == null && label == null && option == null

    fun problem(): String? =
        when {
            !HASH.matches(line) -> "A line that isn't one"
            of !in 1..MAX_LINES || nth !in 0 until of -> "A line that isn't one"
            (food?.length ?: 0) > MAX_ID -> "A food that isn't one"
            option != null && (option.isBlank() || option.length > MAX_OPTION) -> "A choice that isn't one"
            option != null && label != null -> "A label, and one of two"
            grams != null && (gramsValue == null || !gramsValue!!.isPositive || gramsValue!! > MAX_GRAMS) -> "A weight out of range"
            excluded && (include || food != null || grams != null || label != null) -> "Left out, and counted"
            label != null && food != null -> "A label, and a food from the table"
            else -> label?.problem()
        }

    /** As text, for a screen to hold on to exactly what it showed ([decode] reads it back). */
    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val HASH = Regex("[0-9a-f]{${RecipeIdentity.HASH_BYTES * 2}}")
        private const val MAX_ID = 100
        private const val MAX_OPTION = 300
        private val JSON = Json { ignoreUnknownKeys = true }

        fun decode(text: String?): LineEdit? = text?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() }

        /** As many lines as a recipe is kept with. */
        const val MAX_LINES = 300

        /** 100 kg: past any line of any recipe. */
        val MAX_GRAMS = Exact.of(100_000)
    }
}

/** How many portions the recipe really makes, said for nutrition only; of the recipe as it was then ([recipe]). */
@Serializable
data class PortionsEdit(
    val recipe: String,
    val portions: String,
) {
    val value: Exact? get() = Exact.parseDecimal(portions)?.takeIf { it.isPositive && it <= MAX_PORTIONS }

    fun problem(): String? = if (value == null || recipe.length != RecipeIdentity.HASH_BYTES * 2) "Portions out of range" else null

    companion object {
        val MAX_PORTIONS = Exact.of(1000)
    }
}

/**
 * Everything you said about one saved recipe's nutrition, kept with its library entry (`RecipeNote.nutrition`) as
 * JSON. It holds no result: the estimate is worked out again each time from the recipe as saved and the food table.
 */
@Serializable
data class NutritionEdits(
    val v: Int = VERSION,
    val lines: List<LineEdit> = emptyList(),
    val portions: PortionsEdit? = null,
    /**
     * You looked at what the app left out of this recipe (seasonings, optional things, "to serve") and said that is
     * right: the [RecipeIdentity.omittedHash] of exactly the list you were shown. Said once for all of them, and of
     * that list only: a line that comes to be left out later was never agreed to, and the whole list is asked again.
     */
    val agreed: String? = null,
) {
    val isEmpty: Boolean get() = lines.isEmpty() && portions == null && agreed == null

    /** Why this can't be kept, or null. A backup with one that can't is refused; the app never writes one. */
    fun problem(): String? =
        when {
            v != VERSION -> "A version this app doesn't know"
            lines.size > LineEdit.MAX_LINES -> "Too many lines"
            lines.map { it.line to it.nth }.toSet().size != lines.size -> "A line corrected twice"
            agreed != null && !AGREED.matches(agreed) -> "An agreement to no list"
            else -> lines.firstNotNullOfOrNull { it.problem() } ?: portions?.problem()
        }

    fun encode(): String = JSON.encodeToString(serializer(), this)

    /** With [edit] in place of whatever was said about that line; an empty one takes it away. */
    fun with(edit: LineEdit): NutritionEdits =
        copy(lines = lines.filterNot { it.line == edit.line && it.nth == edit.nth } + listOfNotNull(edit.takeUnless { it.isEmpty }))

    fun without(key: LineKey): NutritionEdits = copy(lines = lines.filterNot { it.line == key.hash && it.nth == key.nth })

    companion object {
        const val VERSION = 1

        /** Longer than any recipe's corrections; a backup's text is not read past it. */
        const val MAX_JSON = 100_000
        val NONE = NutritionEdits()
        private val AGREED = Regex("[0-9a-f]{${RecipeIdentity.HASH_BYTES * 2}}")
        private val JSON = Json { ignoreUnknownKeys = true }

        /** What is kept, read back; null when it isn't this or says something impossible. Null or blank is [NONE]. */
        fun decode(text: String?): NutritionEdits? {
            if (text.isNullOrBlank()) return NONE
            if (text.length > MAX_JSON) return null
            return runCatching { JSON.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.problem() == null }
        }
    }
}
