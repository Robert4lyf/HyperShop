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
    /** A herb, a spice, garlic: left out unless something says what it weighs (docs/design/nutrition.md). */
    val seasoning: Boolean,
    val energyKcal: Figure,
    val protein: Figure,
    val fat: Figure,
    /** CoFID's own cell: available carbohydrate as monosaccharide equivalents. Not a weight: see [carbohydrate]. */
    val carbohydrateMonosaccharide: Figure,
    /** CoFID's starch, as monosaccharide equivalents: what [carbohydrate] is worked out with. */
    val starchMonosaccharide: Figure,
    /** CoFID's total sugars, as monosaccharide equivalents. Kept for the record; not used in a sum. */
    val totalSugarsMonosaccharide: Figure,
    val fibreAoac: Figure,
    val fibreNsp: Figure,
    /** CoFID's edible proportion: of a tin, what is left when it is drained. */
    val edibleProportion: Figure,
    val specificGravity: Figure,
) {
    /** Grams in a millilitre, when CoFID gives this food a specific gravity. Never a guess. */
    val density: Exact? get() = (specificGravity as? Figure.Amount)?.value?.takeIf { it.isPositive }

    /**
     * Carbohydrate by weight, as a label has it, worked out from CoFID's monosaccharide equivalents by the factors its
     * user guide gives (page 16): starch divided by 1.10, and the rest of the total by 1.05. The guide leaves glucose
     * and fructose as they are; dividing them by 1.05 with the rest understates them by up to a twentieth, so that one
     * rule covers every food. Approximate, and only where the cells allow it: with no starch figure nobody can say
     * which factor the total wants, and it is not known.
     */
    val carbohydrate: Figure
        get() {
            val total = (carbohydrateMonosaccharide as? Figure.Amount)?.value ?: return carbohydrateMonosaccharide
            if (total.isZero) return carbohydrateMonosaccharide
            val starch =
                when (val s = starchMonosaccharide) {
                    is Figure.Amount -> s.value
                    Figure.Trace -> Exact.ZERO
                    else -> return Figure.NotKnown
                }
            // A starch figure above the total it is part of: the cells disagree by more than their rounding.
            if (starch > total + ROUNDING) return Figure.NotKnown
            val of = if (starch > total) total else starch
            return Figure.Amount(of / STARCH_FACTOR + (total - of) / TOTAL_FACTOR)
        }

    /**
     * Fibre by the AOAC method, as a label has it. CoFID's older NSP figure leaves out resistant starch and lignin and
     * is not the same thing: a food with only that has no fibre figure here, unless it is nought by NSP too (meat).
     */
    val fibre: Figure
        get() =
            when {
                fibreAoac is Figure.Amount || fibreAoac is Figure.Trace -> fibreAoac
                (fibreNsp as? Figure.Amount)?.value?.isZero == true -> fibreNsp
                fibreAoac is Figure.Missing && fibreNsp is Figure.Missing -> Figure.Missing
                else -> Figure.NotKnown
            }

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

    private companion object {
        val STARCH_FACTOR = Exact.of(110, 100)
        val TOTAL_FACTOR = Exact.of(105, 100)
        val ROUNDING = Exact.of(1, 2)
    }
}

/** What a portion weight is of: one of something, or a household measure of it. */
enum class Measure(
    /** Millilitres in one, for the measures of volume: US customary, as FoodData Central's cups and spoons are. */
    val ml: Exact?,
) {
    EACH(null),
    CLOVE(null),
    STALK(null),
    CUP(Exact.of(2_365_882_365, 10_000_000)),
    TBSP(Exact.of(2_365_882_365, 160_000_000)),
    TSP(Exact.of(2_365_882_365, 480_000_000)),
    ML(Exact.ONE),
}

/**
 * What one of a food, or a measure of it, weighs: a portion of USDA FoodData Central, by its ids, for a food that is
 * the same food in the same state as the CoFID row. Grams of the edible part already: nothing is taken off again.
 */
data class Portion(
    val foodId: String,
    val measure: Measure,
    /** "small", "medium", "large", "extra large", or empty for one of no stated size. */
    val size: String,
    /** A US grade (an egg's): only for a recipe read as American. */
    val usOnly: Boolean,
    /** How many of the measure [grams] is for: 1, or 100 for millilitres. */
    val amount: Exact,
    val grams: Exact,
    val fdcId: String,
    val fdcDataset: String,
    val fdcPortionId: String,
    val fdcDescription: String,
    /** As FoodData Central words it: "medium (2-1/2\" dia)". */
    val wording: String,
) {
    val gramsEach: Exact get() = grams / amount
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
    val portions: List<Portion> = emptyList(),
    val portionSource: String = "",
) {
    private val byId = foods.associateBy { it.id }
    private val byConcept = foods.groupBy { it.concept }
    private val portionsOf = portions.groupBy { it.foodId }

    /** The portion weights there are for a food; none for most. */
    fun portions(foodId: String): List<Portion> = portionsOf[foodId].orEmpty()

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
        private const val PORTION_FIELDS = 13

        /** Parses the generated `reference.tsv` (tools/nutrition/build_reference.py). */
        fun parse(text: String): NutritionReference {
            val head = HashMap<String, String>()
            val foods = ArrayList<Food>()
            val names = LinkedHashMap<String, List<String>>()
            val portions = ArrayList<Portion>()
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
                                carbohydrateMonosaccharide = Figure.parse(f[11]),
                                starchMonosaccharide = Figure.parse(f[12]),
                                totalSugarsMonosaccharide = Figure.parse(f[13]),
                                fibreAoac = Figure.parse(f[14]),
                                fibreNsp = Figure.parse(f[15]),
                                edibleProportion = Figure.parse(f[16]),
                                specificGravity = Figure.parse(f[17]),
                            )
                    }
                    f[0] == "P" -> {
                        require(f.size == PORTION_FIELDS) { "reference.tsv: expected $PORTION_FIELDS fields, got ${f.size}: $line" }
                        val amount = requireNotNull(Exact.parseDecimal(f[5])?.takeIf { it.isPositive }) { line }
                        val grams = requireNotNull(Exact.parseDecimal(f[6])?.takeIf { it.isPositive }) { line }
                        portions +=
                            Portion(
                                foodId = f[1],
                                measure = Measure.valueOf(f[2].uppercase()),
                                size = f[3],
                                usOnly = f[4] == "US",
                                amount = amount,
                                grams = grams,
                                fdcId = f[7],
                                fdcDataset = f[8],
                                fdcPortionId = f[9],
                                fdcDescription = f[10],
                                // SR Legacy has no unit of its own ("undetermined"): its wording is the portion.
                                wording = listOf(f[11].replace("undetermined", ""), f[12]).filter(String::isNotEmpty).joinToString(" "),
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
            require(portions.all { p -> foods.any { it.id == p.foodId } }) { "reference.tsv: a portion of no food" }
            return NutritionReference(
                version,
                head["edition"].orEmpty(),
                head["source"].orEmpty(),
                foods,
                names,
                portions,
                head["portion_source"].orEmpty(),
            )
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
