package com.robert4lyf.hypershop.core.nutrition

import java.text.Normalizer

/** What the app can say about a recipe's nutrition. Vitamins and minerals are not in it. */
enum class Nutrient { ENERGY, PROTEIN, FAT, CARBOHYDRATE, FIBRE }

/**
 * One cell of a food table. Only [Amount] is a number: a trace, a figure nobody measured, an empty cell and a cell
 * that doesn't read as a number are each kept as what they are, and none of them is ever a zero.
 */
sealed interface Figure {
    data class Amount(
        val value: Exact,
    ) : Figure

    /** "Tr": there, in an amount too small to state. */
    data object Trace : Figure

    /** "N": there in an amount that matters, and not measured. */
    data object NotKnown : Figure

    /** An empty cell. */
    data object Missing : Figure

    /** A cell that is none of those: a negative number, a bracket, a figure far too large. */
    data class Unreadable(
        val text: String,
    ) : Figure

    companion object {
        /** Nothing per 100 g is above this, in kcal or in grams (sugar's carbohydrate is 105, as monosaccharide). */
        private val MAX = Exact.of(1000)

        fun parse(text: String): Figure {
            val t = text.trim()
            return when {
                t.isEmpty() -> Missing
                t == "Tr" -> Trace
                t == "N" -> NotKnown
                else -> Exact.parseDecimal(t)?.takeIf { it <= MAX }?.let(::Amount) ?: Unreadable(t)
            }
        }
    }
}

/** What a food's figures are for: how it was when it was weighed. A recipe line has to say which, or it is asked. */
enum class FoodState {
    RAW,
    COOKED,
    DRIED,

    /** Tinned, with what it is tinned in. */
    CANNED,

    /** Tinned, the liquid poured away: per 100 g of what is left. */
    CANNED_DRAINED,

    /** Nothing to tell apart: an oil, a flour, a cheese. */
    PLAIN,

    /** Per 100 g as bought, the bone, skin or core weighed with it. */
    WITH_WASTE,
}

/**
 * One row of the composition table, per 100 g of its edible part, as the source gives it. [cofidCode] and [cofidName]
 * are the row in CoFID 2021, both: one code there has two foods. Null for a name with no row (a spice blend), whose
 * figures are all [Figure.Missing].
 */
data class Food(
    val id: String,
    val cofidCode: String?,
    val cofidName: String?,
    /** What a recipe means by its name, whatever state it is in ("chickpeas"). */
    val concept: String,
    val state: FoodState,
    /** What a line means when it doesn't say the state. */
    val isDefault: Boolean,
    /** A herb, a spice, garlic: not counted unless it is weighed (docs/design/nutrition.md). */
    val seasoning: Boolean,
    val energyKcal: Figure,
    val protein: Figure,
    val fat: Figure,
    /** Available carbohydrate, as monosaccharide equivalents: more than the weight of a starch or sugar. */
    val carbohydrate: Figure,
    val fibreAoac: Figure,
    val fibreNsp: Figure,
    /** CoFID's edible proportion: of a tin, what is left when it is drained. */
    val edibleProportion: Figure,
    val specificGravity: Figure,
    /** g per ml from elsewhere ([densitySource]), where CoFID gives no specific gravity. */
    val densityGPerMl: Exact?,
    val densitySource: String?,
) {
    /** Grams in a millilitre, when a measured figure for this food says: CoFID's own first. Never a guess. */
    val density: Exact? get() = (specificGravity as? Figure.Amount)?.value?.takeIf { it.isPositive } ?: densityGPerMl

    /**
     * Fibre by the AOAC method, as a label has it. Where CoFID has no AOAC figure it may have the older NSP one, which
     * leaves out resistant starch and lignin: that is used, and [fibreIsNsp] says the total is then at least that much.
     */
    val fibre: Figure get() = if (fibreAoac is Figure.Amount || fibreAoac is Figure.Trace || !nspStands) fibreAoac else fibreNsp

    val fibreIsNsp: Boolean get() = fibre !== fibreAoac && (fibreNsp as? Figure.Amount)?.value?.isZero == false

    private val nspStands get() = fibreNsp is Figure.Amount || fibreNsp is Figure.Trace

    operator fun get(n: Nutrient): Figure =
        when (n) {
            Nutrient.ENERGY -> energyKcal
            Nutrient.PROTEIN -> protein
            Nutrient.FAT -> fat
            Nutrient.CARBOHYDRATE -> carbohydrate
            Nutrient.FIBRE -> fibre
        }

    /** Every figure is a measured nothing: salt, water. However much of it there is, it adds nothing. */
    val addsNothing: Boolean get() = Nutrient.entries.all { (this[it] as? Figure.Amount)?.value?.isZero == true }

    /** What to call it where it is chosen: the table's own name, or the name it has here. */
    val label: String get() = cofidName ?: id.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/**
 * The curated food table the estimates are made from (nutrition/SOURCES.md): which foods, what a recipe calls them,
 * and their figures as the source prints them. It is not the shopping catalogue and shares nothing with it: what is
 * bought as one thing ("lemon") can be eaten as two (the fruit, its juice).
 */
class NutritionReference(
    val version: String,
    val edition: String,
    val source: String,
    val foods: List<Food>,
    /** A name's key ([FoodNames.key]) to the concepts it can mean: more than one is a question. */
    private val names: Map<String, List<String>>,
) {
    private val byId = foods.associateBy { it.id }
    private val byConcept = foods.groupBy { it.concept }

    fun food(id: String): Food? = byId[id]

    /** The concepts a name means, by its key; empty when it is no food known here. */
    fun concepts(key: String): List<String> = names[key].orEmpty()

    fun variants(concept: String): List<Food> = byConcept[concept].orEmpty()

    /** Foods to offer for [query], best first: every word of it in the food's own name or in a name for it. */
    fun search(
        query: String,
        limit: Int = 12,
    ): List<Food> {
        val words = FoodNames.key(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val called = HashMap<String, MutableList<String>>()
        for ((name, concepts) in names) for (c in concepts) called.getOrPut(c) { ArrayList() } += name
        return foods.filter { f ->
            val text = (listOf(FoodNames.key(f.label)) + called[f.concept].orEmpty()).joinToString(" ")
            words.all { it in text }
        }.sortedWith(compareBy({ FoodNames.key(it.label).length }, { it.id })).take(limit)
    }

    companion object {
        private const val FOOD_FIELDS = 18

        /** Parses the generated `reference.tsv` (tools/nutrition/build_reference.py). */
        fun parse(text: String): NutritionReference {
            val head = HashMap<String, String>()
            val foods = ArrayList<Food>()
            val names = LinkedHashMap<String, List<String>>()
            for (line in text.lineSequence()) {
                if (line.isBlank()) continue
                val f = line.split('\t')
                when {
                    line.startsWith("#") -> if (f.size == 2) head[f[0].removePrefix("#")] = f[1]
                    f[0] == "F" -> {
                        require(f.size == FOOD_FIELDS) { "reference.tsv: expected $FOOD_FIELDS fields, got ${f.size}: $line" }
                        foods +=
                            Food(
                                id = f[1],
                                cofidCode = f[2].ifEmpty { null },
                                cofidName = f[3].ifEmpty { null },
                                concept = f[4],
                                state = FoodState.valueOf(f[5].uppercase()),
                                isDefault = f[6] == "yes",
                                seasoning = f[7] == "seasoning",
                                energyKcal = Figure.parse(f[8]),
                                protein = Figure.parse(f[9]),
                                fat = Figure.parse(f[10]),
                                carbohydrate = Figure.parse(f[11]),
                                fibreAoac = Figure.parse(f[12]),
                                fibreNsp = Figure.parse(f[13]),
                                edibleProportion = Figure.parse(f[14]),
                                specificGravity = Figure.parse(f[15]),
                                densityGPerMl = f[16].takeIf { it.isNotEmpty() }?.let { requireNotNull(Exact.parseDecimal(it)) { line } },
                                densitySource = f[17].ifEmpty { null },
                            )
                    }
                    f[0] == "N" -> {
                        require(f.size == 3) { "reference.tsv: a name has a name and its foods: $line" }
                        names[FoodNames.key(f[1])] = f[2].split('|')
                    }
                    else -> throw IllegalArgumentException("reference.tsv: unknown line: $line")
                }
            }
            val version = requireNotNull(head["version"]) { "reference.tsv: no #version line" }
            require(foods.map { it.id }.toSet().size == foods.size) { "reference.tsv: duplicate food ids" }
            return NutritionReference(version, head["edition"].orEmpty(), head["source"].orEmpty(), foods, names)
        }
    }
}

/** The bundled reference, parsed on first use. */
object NutritionReferenceLoader {
    val default: NutritionReference by lazy {
        val stream =
            requireNotNull(NutritionReferenceLoader::class.java.getResourceAsStream("/nutrition/reference.tsv")) {
                "nutrition/reference.tsv missing from resources"
            }
        NutritionReference.parse(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }
}

/** How a name is looked up: lower case, no accents, no punctuation, each word in the singular. */
object FoodNames {
    fun words(text: String): List<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace(NOT_WORD, " ")
            .split(' ')
            .filter { it.isNotEmpty() }

    fun key(text: String): String = key(words(text))

    fun key(words: List<String>): String = words.joinToString(" ") { singular(it) }

    /** Not grammar: the same thing done to the table's names and to a recipe's, so that "tomatoes" finds "tomato". */
    fun singular(w: String): String =
        when {
            w.length <= 3 -> w
            w == "leaves" -> "leaf"
            w.endsWith("ies") -> w.dropLast(3) + "y"
            w.endsWith("oes") -> w.dropLast(2)
            w.endsWith("ss") || w.endsWith("us") || w.endsWith("is") -> w
            w.endsWith("s") -> w.dropLast(1)
            else -> w
        }

    private val MARKS = Regex("\\p{Mn}+")
    private val NOT_WORD = Regex("[^a-z0-9%]+")
}
