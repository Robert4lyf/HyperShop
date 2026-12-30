package com.robert4lyf.hypershop.core.search

import com.robert4lyf.hypershop.core.search.RecipeSearch.Ingredient
import com.robert4lyf.hypershop.core.search.RecipeSearch.Recipe
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecipeSearchTest {
    private fun ing(vararg names: String) = Ingredient(names.first(), names.toList())

    private val risotto =
        Recipe(
            1,
            "Mushroom risotto",
            listOf(ing("chestnut mushroom", "chestnut mushrooms", "cremini"), ing("risotto rice"), ing("parmesan")),
        )
    private val stroganoff =
        Recipe(2, "Beef stroganoff", listOf(ing("beef"), ing("oyster mushrooms", "oyster mushroom"), ing("soured cream")))
    private val curry = Recipe(3, "Spinach and chickpea curry", listOf(ing("spinach", "baby spinach"), ing("chickpeas"), ing("onion")))
    private val satay = Recipe(4, "Satay noodles", listOf(ing("peanut butter"), ing("egg noodles")))
    private val all = listOf(risotto, stroganoff, curry, satay)

    @Test
    fun anIngredientFindsEveryDishWithIt() {
        val hits = RecipeSearch.search(all, listOf("mushroom"))
        assertEquals(listOf(1L, 2L), hits.map { it.id })
        assertEquals(listOf("chestnut mushroom"), hits[0].uses)
        assertTrue(hits[0].inTitle)
        assertEquals(listOf("oyster mushrooms"), hits[1].uses)
    }

    @Test
    fun wholeWordsOnlyAndPluralsFolded() {
        assertEquals(emptyList<Long>(), RecipeSearch.search(all, listOf("pea")).map { it.id })
        assertEquals(listOf(3L), RecipeSearch.search(all, listOf("Chickpea")).map { it.id })
        assertEquals(listOf(3L), RecipeSearch.search(all, listOf("onions")).map { it.id })
        assertEquals("tomato", RecipeSearch.stem("tomatoes"))
        assertEquals(RecipeSearch.stem("berry"), RecipeSearch.stem("berries"))
        assertEquals(RecipeSearch.stem("cookie"), RecipeSearch.stem("cookies"))
        assertEquals("chilli", RecipeSearch.stem("chillies"))
        assertEquals("hummus", RecipeSearch.stem("hummus"))
    }

    @Test
    fun severalThingsYouHaveRankRecipesUsingMoreOfThemFirst() {
        val hits = RecipeSearch.search(all, listOf("onion", "spinach", "mushrooms"))
        assertEquals(3L, hits.first().id)
        assertEquals(2, hits.first().matched)
        assertEquals(listOf(3L, 1L, 2L), hits.map { it.id })
    }

    @Test
    fun aDishByItsTitle() {
        val hits = RecipeSearch.search(all, listOf("curry"))
        assertEquals(listOf(3L), hits.map { it.id })
        assertTrue(hits.single().uses.isEmpty())
        assertTrue(hits.single().inTitle)
        assertEquals(emptyList<RecipeSearch.Hit>(), RecipeSearch.search(all, listOf(" ")))
    }

    @Test
    fun theWordBeingTypedMatchesWordStarts() {
        // Half a word finds the dish while typing, in the title or an ingredient.
        assertEquals(listOf(1L, 2L), RecipeSearch.search(all, listOf("mush"), typing = true).map { it.id })
        assertEquals(listOf(4L), RecipeSearch.search(all, listOf("noo"), typing = true).map { it.id })
        assertEquals(listOf(2L), RecipeSearch.search(all, listOf("soured cr"), typing = true).map { it.id })
        // A finished term (a chip) is still whole words: "pea" is not "peanut".
        assertEquals(emptyList<Long>(), RecipeSearch.search(all, listOf("mush")).map { it.id })
        assertEquals(listOf(3L), RecipeSearch.search(all, listOf("chickpea", "spin"), typing = true).map { it.id })
        assertEquals(emptyList<Long>(), RecipeSearch.search(all, listOf("pea", "zzz"), typing = true).map { it.id })
    }

    /** [hunt-23] "Banana shallot" is another word for a shallot, and a shallot is not a banana: "banana" found every shallot recipe. */
    @Test
    fun anotherNameForItIsNotAnotherIngredientsName() {
        val cat = com.robert4lyf.hypershop.core.catalog.CatalogLoader.default
        val known = RecipeSearch.knownNames(cat.entries.flatMap { listOf(it.name, it.plural) })

        fun of(
            id: String,
            line: String = cat.byId.getValue(id).name,
        ) = cat.byId.getValue(id).let { Ingredient(it.name, RecipeSearch.namesOf(line, it.name, it.plural, it.synonyms, known)) }
        val recipes =
            listOf(
                Recipe(1, "Tart", listOf(of("shallot"))),
                Recipe(2, "Stir fry", listOf(of("bell_pepper"))),
                Recipe(3, "Bread", listOf(of("garlic", "garlic cloves"))),
                Recipe(4, "Risotto", listOf(of("chestnut_mushroom"))),
            )

        fun found(q: String) = RecipeSearch.search(recipes, listOf(q)).map { it.id }
        assertEquals(emptyList<Long>(), found("banana"))
        assertEquals(emptyList<Long>(), found("orange"))
        assertEquals(listOf(1L), found("shallots"))
        assertEquals(listOf(2L), found("peppers"))
        // The line's own words always answer, and a name that is nobody else's.
        assertEquals(listOf(3L), found("garlic cloves"))
        assertEquals(listOf(4L), found("cremini"))
        assertEquals(listOf(4L), found("mushrooms"))
    }

    @Test
    fun aDishStaysFoundToTheLastLetterTyped() {
        val baking =
            listOf("Chocolate Chip Cookies", "Fudgy Brownies", "Cherry Pie", "Blackberry Curry").mapIndexed {
                    i,
                    t,
                ->
                RecipeSearch.Recipe(i + 1L, t, emptyList())
            }
        for ((word, id) in listOf("cookies" to 1L, "brownies" to 2L, "pie" to 3L, "curries" to 4L, "blackberries" to 4L, "cherry" to 3L)) {
            for (n in 2..word.length) {
                val typed = word.take(n)
                assertTrue(RecipeSearch.search(baking, listOf(typed), typing = true).any { it.id == id }, typed)
            }
        }
        for (w in listOf("cookie", "cookies")) assertEquals(listOf(1L), RecipeSearch.search(baking, listOf(w)).map { it.id })
        // [hunt-23] "tomatoe" on the way to "tomatoes", and a plural in -eys.
        val more =
            listOf("Roast Tomatoes", "Peach Cobbler", "Roast turkey", "Radish salad")
                .mapIndexed { i, t -> RecipeSearch.Recipe(i + 1L, t, emptyList()) }
        for ((word, id) in listOf("tomatoes" to 1L, "peaches" to 2L, "turkeys" to 3L, "radishes" to 4L)) {
            for (n in 2..word.length) {
                val typed = word.take(n)
                assertTrue(RecipeSearch.search(more, listOf(typed), typing = true).any { it.id == id }, typed)
            }
            assertEquals(listOf(id), RecipeSearch.search(more, listOf(word)).map { it.id }, word)
        }
    }
}
