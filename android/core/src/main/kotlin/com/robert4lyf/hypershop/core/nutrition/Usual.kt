package com.robert4lyf.hypershop.core.nutrition

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What a line says its food is, as the reader takes it: its name word for word (case, accents and plurals aside, and
 * its size aside, which belongs to a weight), every other word on the line that is not known to say nothing of the
 * food ([marks]: "cooked", "tinned", "smoked", "mini", and any word the reader has never seen), and whose cups and
 * eggs it counts in ([region]). Two lines are the same to what you asked to be remembered only when all three are
 * equal: nothing is matched nearly.
 */
data class Said(
    val region: String,
    val name: String,
    val marks: List<String>,
)

/**
 * A line a food could be remembered for: the reader by itself does not know which food it names. [doubt]: something
 * about the line is not certain (the reader flagged it), so nothing is learnt from it, and what is remembered for what
 * it says is only ever offered.
 */
data class FoodScope(
    val said: Said,
    val doubt: Boolean,
) {
    val learnable: Boolean get() = !doubt
}

/**
 * A line the weight of one of something could be remembered for: so many of a thing, or cups or spoons of it, with
 * nothing in the recipe saying what they weigh. [measure] is the unit as written ("each" for none), [size] the size
 * the line gives or empty, [prep] how it was cut or packed when it is measured by volume (a cup chopped is not a cup
 * whole), and [count] how many the line says.
 */
data class WeightScope(
    val said: Said,
    val measure: String,
    val size: String,
    val prep: List<String>,
    val count: Exact,
    /** The reader flagged the line, or the recipe gives a weight of its own that could not be used: offered, never applied. */
    val doubt: Boolean,
    /** A range, or an amount the reader guessed: applied half way and marked, as a typical weight is, but not learnt from. */
    val uncertain: Boolean,
    /** Grams on the outside of the tin the line counts ("400"), for what is left of one drained; null for anything else. */
    val tin: String? = null,
) {
    val learnable: Boolean get() = !doubt && !uncertain
}

@Serializable
enum class UsualKind {
    /** "milk" is whole milk. */
    FOOD,

    /** One medium egg is 58 g. */
    WEIGHT,
}

/**
 * One thing you asked to be remembered for other recipes: which food a name means, or what one of something weighs.
 * Never learnt by itself: only from a correction you ticked "Remember for other recipes" on, and shown for what it is
 * before it was kept. It holds no result, no recipe and nothing of the shopping list.
 *
 * It applies to a line that says exactly what the line it was made on said ([region], [name], [marks]; for a weight
 * also the same [food], [measure], [size] and [prep]), and to no other.
 */
@Serializable
data class UsualEntry(
    val v: Int = VERSION,
    val kind: UsualKind,
    /** [US] for a recipe read as American (its cups, its egg grades); [METRIC] for any other. */
    val region: String,
    val name: String,
    val marks: List<String> = emptyList(),
    /** The food it is ([Food.id]). */
    val food: String,
    /** What the table called that food then, to show it by; nothing is matched on it. */
    val foodName: String = "",
    /**
     * The row ([Food.row]: CoFID's code, or "fdc:" and a FoodData Central id) and the state the food had then: a later
     * table with another food under the same id is not it.
     */
    val cofid: String? = null,
    val state: String,
    val measure: String? = null,
    val size: String? = null,
    val prep: List<String> = emptyList(),
    /** What one weighs, in grams of the edible part ("58"). */
    val grams: String? = null,
    /**
     * With [measure] [TIN]: the size of the tin in grams as a recipe gives it ("400"), [grams] being what its label said
     * was in it drained. For that food and that size; offered to a recipe that has the same, never used by itself.
     */
    val tin: String? = null,
) {
    val said: Said get() = Said(region, name, marks)

    val gramsValue: Exact? get() = grams?.let(Exact::parseDecimal)

    /** What it is known by: everything a line must say for it to apply. Not what it says of it (the food, the grams). */
    val key: String
        get() =
            when (kind) {
                UsualKind.FOOD -> foodKey(said)
                UsualKind.WEIGHT -> tin?.let { tinKey(region, food, it) } ?: weightKey(said, food, measure.orEmpty(), size.orEmpty(), prep)
            }

    /** Still the food it was made for, in the table as it is now. */
    fun isOf(f: Food): Boolean = f.id == food && f.row == cofid && f.state.name == state

    /** Why this can't be kept, or null. A backup with one that can't is refused; the app never writes one. */
    fun problem(): String? =
        when {
            v != VERSION -> "A version this app doesn't know"
            region != US && region != METRIC -> "A region that isn't one"
            !NAME.matches(name) || FoodNames.key(name) != name -> "A name that isn't one"
            marks.size > MAX_WORDS || marks != marks.distinct().sorted() || marks.any { !WORD.matches(it) } -> "Marks that aren't"
            !ID.matches(food) -> "A food that isn't one"
            foodName.length > MAX_LABEL || (cofid?.length ?: 0) > MAX_CODE -> "A food that isn't one"
            FoodState.entries.none { it.name == state } -> "A state that isn't one"
            kind == UsualKind.FOOD ->
                "A food with a weight".takeIf { measure != null || size != null || prep.isNotEmpty() || grams != null || tin != null }
            (measure == TIN) != (tin != null) -> "A tin with no size"
            tin != null -> tinProblem()
            measure !in MEASURES -> "A measure that isn't one"
            size !in SIZES -> "A size that isn't one"
            prep.size > MAX_WORDS || prep != prep.distinct().sorted() || prep.any { !WORD.matches(it) } -> "A cut that isn't one"
            // One of something weighs what it weighs however it is cut: only a cup or a spoon of it is another matter.
            prep.isNotEmpty() && measure !in VOLUMES -> "A cut that isn't one"
            state == FoodState.WITH_WASTE.name -> "A weight with its bone"
            gramsValue?.let { it.isPositive && it <= MAX_EACH } != true -> "A weight out of range"
            else -> null
        }

    /** What is left of a tin drained is some of it, and a tin is known by its food and size alone. */
    private fun tinProblem(): String? {
        val holds = tin?.let(Exact::parseDecimal)?.takeIf { it.isPositive && it <= MAX_EACH } ?: return "A tin of no size"
        val more = marks.isNotEmpty() || prep.isNotEmpty() || !size.isNullOrEmpty()
        return when {
            more || state != FoodState.CANNED_DRAINED.name -> "A tin that isn't one"
            gramsValue?.let { it.isPositive && it <= holds } != true -> "More than the tin holds"
            else -> null
        }
    }

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        const val VERSION = 1

        /** The one measure that is a pack: what its label says is left of it drained, for a tin of a size the recipe gives. */
        const val TIN = "tin"
        const val US = "us"
        const val METRIC = "metric"

        /** As many as are kept: far more than anyone's usual foods, far fewer than would slow a recipe's page. */
        const val MAX_ENTRIES = 500

        /** Longer than any entry the app writes; a backup's text is not read past it. */
        const val MAX_JSON = 2_000

        /** 5 kg: past one of anything a recipe counts. */
        val MAX_EACH = Exact.of(5_000)
        const val EACH = "each"
        val VOLUMES = setOf("cup", "tbsp", "tsp")

        /** Counted things a weight is remembered for. Not a tin, a jar or a packet: what a pack holds is the shop's, not yours. */
        val MEASURES = setOf(EACH, "clove", "stalk", "stick", "slice", "fillet", "head", "bunch", "sprig", "piece") + VOLUMES
        val SIZES = setOf("", "small", "medium", "large", "extra large")
        private const val MAX_WORDS = 12
        private const val MAX_LABEL = 200
        private const val MAX_CODE = 20
        private val NAME = Regex("[a-z0-9%]+(?: [a-z0-9%]+){0,11}")
        private val WORD = Regex("[a-z0-9%]{1,40}")
        private val ID = Regex("[a-z0-9_]{1,100}")
        private val JSON = Json { ignoreUnknownKeys = true }
        private const val SEP = "\u001F"

        fun foodKey(said: Said): String =
            RecipeIdentity.sha(
                (listOf("usual-food-1", said.region, said.name) + said.marks).joinToString(SEP),
            )

        fun weightKey(
            said: Said,
            food: String,
            measure: String,
            size: String,
            prep: List<String>,
        ): String =
            RecipeIdentity.sha(
                (listOf("usual-weight-1", said.region, said.name, food, measure, size, "marks") + said.marks + "prep" + prep)
                    .joinToString(SEP),
            )

        /** By the food and the size of the tin, and nothing else the line says: how it was rinsed is not what was in it. */
        fun tinKey(
            region: String,
            food: String,
            tin: String,
        ): String = RecipeIdentity.sha(listOf("usual-tin-1", region, food, tin).joinToString(SEP))

        fun tinName(food: Food): String = FoodNames.key(food.id.replace('_', ' '))

        /** Its figures are for it drained, and the table has no proportion to drain a tin of it by. */
        fun tinned(food: Food): Boolean = food.state == FoodState.CANNED_DRAINED && food.edibleProportion !is Figure.Amount

        /** "[scope]'s name is [food]", to be remembered; null for a line nothing is learnt from. */
        fun food(
            scope: FoodScope,
            food: Food,
        ): UsualEntry? =
            UsualEntry(
                kind = UsualKind.FOOD,
                region = scope.said.region,
                name = scope.said.name,
                marks = scope.said.marks,
                food = food.id,
                foodName = food.label.take(MAX_LABEL),
                cofid = food.row,
                state = food.state.name,
            ).takeIf { scope.learnable && it.problem() == null }

        /**
         * "One of [scope]'s, being [food], weighs [gramsEach]", to be remembered; null for a line nothing is learnt from,
         * a food whose weight is not kept (a seasoning, salt and water, anything weighed with its bone) or a weight
         * that can't be one.
         */
        fun weight(
            scope: WeightScope,
            food: Food,
            gramsEach: String,
        ): UsualEntry? =
            UsualEntry(
                kind = UsualKind.WEIGHT,
                region = scope.said.region,
                name = scope.said.name,
                marks = scope.said.marks,
                food = food.id,
                foodName = food.label.take(MAX_LABEL),
                cofid = food.row,
                state = food.state.name,
                measure = scope.measure,
                size = scope.size,
                prep = scope.prep,
                grams = gramsEach.trim(),
                tin = scope.tin,
            ).takeIf { scope.learnable && weighable(food) && (scope.tin == null || tinned(food)) && it.problem() == null }

        /**
         * A food one of which can have a usual weight. Not a seasoning (left out unless the recipe weighs it), not
         * salt or water, not anything whose figures are for it weighed with its bone or peel.
         */
        fun weighable(food: Food): Boolean = !food.seasoning && !food.addsNothing && food.state != FoodState.WITH_WASTE

        /** What is kept, read back; null when it isn't this or says something impossible. */
        fun decode(text: String?): UsualEntry? {
            if (text.isNullOrBlank() || text.length > MAX_JSON) return null
            return runCatching { JSON.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.problem() == null }
        }
    }
}

/**
 * One thing to remember, and what the screen that asks saw in its place when it asked: the entry then kept for the
 * same thing ([UsualEntry.key]), or null for none. It is kept only if that is still so: what was remembered meanwhile
 * by another screen is never written over unseen.
 */
data class UsualChange(
    val entry: UsualEntry,
    val was: UsualEntry?,
)

/**
 * Everything you asked to be remembered, as the calculator reads it. An entry that can't be one is not in it, and of
 * two that would apply to the same line neither is: nobody can say which was meant.
 */
data class Usual(
    val entries: List<UsualEntry> = emptyList(),
) {
    private val byKey: Map<String, UsualEntry> by lazy {
        entries.filter { it.problem() == null }.groupBy { it.key }.filterValues { it.size == 1 }.mapValues { it.value.single() }
    }

    val isEmpty: Boolean get() = entries.isEmpty()

    /** What is kept for the same thing as [key] ([UsualEntry.key]), whatever line it is or isn't used on; null for nothing. */
    fun under(key: String): UsualEntry? = byKey[key]

    fun food(said: Said): UsualEntry? = byKey[UsualEntry.foodKey(said)]?.takeIf { it.kind == UsualKind.FOOD }

    fun weight(
        scope: WeightScope,
        food: Food,
    ): UsualEntry? =
        byKey[
            scope.tin?.let { UsualEntry.tinKey(scope.said.region, food.id, it) }
                ?: UsualEntry.weightKey(scope.said, food.id, scope.measure, scope.size, scope.prep),
        ]
            ?.takeIf { it.kind == UsualKind.WEIGHT && it.isOf(food) && UsualEntry.weighable(food) }

    companion object {
        val NONE = Usual()
    }
}

/**
 * What of a line could be remembered, and what remembered was used for it or is offered: worked out with the
 * estimate, for the screen that asks. The scopes are of the line as written, whatever was said about it since.
 */
data class LineMemory(
    val food: FoodScope? = null,
    val weight: WeightScope? = null,
    /** The food it was counted as is one you asked to be remembered for a line that says this. */
    val usedFood: UsualEntry? = null,
    /** It was weighed by a weight you asked to be remembered: yours, usual, and not measured for this recipe. */
    val usedWeight: UsualEntry? = null,
    /** Remembered for what this line says, and not applied because the line is in doubt: to offer. */
    val offeredFood: UsualEntry? = null,
    val offeredWeight: UsualEntry? = null,
) {
    companion object {
        val NONE = LineMemory()
    }
}
