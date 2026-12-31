package com.robert4lyf.hypershop.core.search

import com.robert4lyf.hypershop.core.catalog.CatalogKey

/**
 * "Search your recipes": what you have in ("mushrooms", "spinach") or fancy
 * ("mushroom"). A term matches a recipe's title or any of its ingredients,
 * as whole words with plurals folded, so "mushroom" finds chestnut, oyster and
 * wild mushrooms but "pea" doesn't find "peanut". The term still being typed
 * ([typing]) is the exception: its last word matches the start of a word, so
 * "saus" finds sausages before the word is finished. Recipes using every term
 * come first, then those using more of them; otherwise the library's own order stays.
 */
object RecipeSearch {
    /** One ingredient: how to show it, and every name it answers to (its line's and the catalogue's). */
    data class Ingredient(
        val display: String,
        val names: List<String>,
    ) {
        /** [names] as words, made once: normalising them was most of each search's time. */
        internal val nameWords by lazy(LazyThreadSafetyMode.PUBLICATION) { names.map(::words) }
    }

    data class Recipe(
        val id: Long,
        val title: String,
        val ingredients: List<Ingredient>,
    ) {
        internal val titleWords by lazy(LazyThreadSafetyMode.PUBLICATION) { words(title) }
    }

    data class Hit(
        val id: Long,
        /** How many of the terms it matches. */
        val matched: Int,
        /** The ingredients that matched, as shown. */
        val uses: List<String>,
        /** A term matched the title (and perhaps no ingredient). */
        val inTitle: Boolean,
    )

    fun search(
        recipes: List<Recipe>,
        terms: List<String>,
        /** The last of [terms] is still being typed. */
        typing: Boolean = false,
    ): List<Hit> {
        val partial = if (typing) terms.lastOrNull()?.let(::words)?.takeIf { it.isNotEmpty() } else null
        val queries = terms.map(::words).filter { it.isNotEmpty() }.distinct()
        if (queries.isEmpty()) return emptyList()
        return recipes
            .mapNotNull { r ->
                val title = r.titleWords
                val names = r.ingredients.map { i -> i to i.nameWords }
                var matched = 0
                var inTitle = false
                val uses = LinkedHashSet<String>()
                for (q in queries) {
                    val prefix = q == partial
                    val byIngredient = names.filter { (_, ns) -> ns.any { contains(it, q, prefix) } }.map { it.first.display }
                    val byTitle = contains(title, q, prefix)
                    if (byIngredient.isNotEmpty() || byTitle) matched++
                    uses += byIngredient
                    inTitle = inTitle || byTitle
                }
                if (matched == 0) null else Hit(r.id, matched, uses.toList(), inTitle)
            }.sortedByDescending { it.matched } // stable: ties keep the library's order
    }

    /** The catalogue's one-word names, as [words] keeps them: what [namesOf] takes for an ingredient of its own. */
    fun knownNames(names: Iterable<String>): Set<String> = names.map(::words).filter { it.size == 1 }.map { it.single() }.toSet()

    /**
     * Every name an ingredient answers to: its [line]'s own words, the catalogue's [name] and [plural], and the catalogue's
     * other names for it. Not one of those that holds another ingredient's name ([known]) that isn't in its own: "banana
     * shallot" would have "banana" find every shallot, and "orange pepper" every pepper.
     */
    fun namesOf(
        line: String,
        name: String?,
        plural: String?,
        synonyms: List<String>,
        known: Set<String>,
    ): List<String> {
        val own = listOf(line) + listOfNotNull(name, plural)
        val mine = own.flatMap(::words).toSet()
        return own + synonyms.filter { s -> words(s).none { it in known && it !in mine } }
    }

    /** Lower case, accents folded, plurals folded, split into words. */
    fun words(s: String): List<String> = CatalogKey.of(s).split(' ', '-', '\'').filter { it.isNotEmpty() }.map(::stem)

    /** [q] as consecutive words of [text]; with [prefix], its last word may be the start of one. */
    internal fun contains(
        text: List<String>,
        q: List<String>,
        prefix: Boolean = false,
    ): Boolean {
        if (q.size > text.size) return false
        val last = q.lastIndex
        for (i in 0..text.size - q.size) {
            val hit =
                q.indices.all { j ->
                    val w = text[i + j]
                    // "tomatoe", on the way to "tomatoes": one letter past the word as it is kept, and still it.
                    if (prefix && j == last) w.startsWith(q[j]) || w == q[j] || (w.length > 3 && q[j] == w + "e") else w == q[j]
                }
            if (hit) return true
        }
        return false
    }

    /**
     * tomatoes → tomato, peaches → peach, onions → onion; "cress", "hummus" stay. Berry and berries are both "berri", and
     * cookie and cookies "cooki": the word as far as every spelling, and a word half typed, agree on it.
     */
    fun stem(w: String): String =
        when {
            w.length > 4 && w.endsWith("ies") -> w.dropLast(2)
            w.length > 4 && w.endsWith("ie") -> w.dropLast(1)
            // turkeys → turkey → turkei, as "turkey" is kept: the s-rule alone left "turkey", which found nothing.
            w.length > 4 && w.endsWith("ys") -> stem(w.dropLast(1))
            w.length > 3 && w.endsWith("y") -> w.dropLast(1) + "i"
            w.length > 4 && w.endsWith("oes") -> w.dropLast(2)
            w.length > 4 && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") || w.endsWith("sses")) -> w.dropLast(2)
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") -> w.dropLast(1)
            else -> w
        }
}
