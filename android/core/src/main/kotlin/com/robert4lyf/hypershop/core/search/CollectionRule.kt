package com.robert4lyf.hypershop.core.search

/**
 * A collection that fills itself: "chicken, tofu" takes in every recipe with either as an ingredient, matched as the
 * recipe search matches (whole words, plurals folded, the catalogue's other names). Titles don't count, and neither
 * does a stock, broth or gravy made of the thing: a risotto on chicken stock is not a chicken recipe.
 */
object CollectionRule {
    const val MAX_TERMS = 20

    private val SPLIT = Regex("""[,;\n]|\bor\b""", RegexOption.IGNORE_CASE)

    // As [RecipeSearch.words] keeps them: "gravy" is "gravi" there, and was never found.
    private val MADE_OF_IT = setOf("stock", "broth", "gravy", "bouillon").map(RecipeSearch::stem).toSet()

    /** "Chicken, tofu or prawns" → the three; empty when nothing is asked for. */
    fun terms(text: String?): List<String> =
        text.orEmpty().split(SPLIT).map { it.trim() }.filter { RecipeSearch.words(it).isNotEmpty() }
            .distinctBy { RecipeSearch.words(it) }.take(MAX_TERMS)

    /** The first of [ingredients] that answers to one of [terms], as shown; null when none does. */
    fun match(
        ingredients: List<RecipeSearch.Ingredient>,
        terms: List<String>,
    ): String? {
        val wanted = terms.map(RecipeSearch::words)
        return ingredients.firstOrNull { i -> wanted.any { w -> i.nameWords.any { n -> isOne(n, w) } } }?.display
    }

    private fun isOne(
        name: List<String>,
        wanted: List<String>,
    ): Boolean = RecipeSearch.contains(name, wanted) && (name.none { it in MADE_OF_IT } || wanted.any { it in MADE_OF_IT })
}
