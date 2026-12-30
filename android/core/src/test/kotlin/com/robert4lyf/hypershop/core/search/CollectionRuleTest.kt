package com.robert4lyf.hypershop.core.search

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CollectionRuleTest {
    private fun ingredients(vararg names: String) = names.map { RecipeSearch.Ingredient(it, listOf(it)) }

    private fun match(
        rule: String,
        vararg names: String,
    ) = CollectionRule.match(ingredients(*names), CollectionRule.terms(rule))

    @Test
    fun theTermsAreWhatIsBetweenTheCommas() {
        assertEquals(listOf("Chicken", "tofu", "king prawns"), CollectionRule.terms(" Chicken, tofu or king prawns,, chicken "))
        assertEquals(emptyList<String>(), CollectionRule.terms(null))
        assertEquals(emptyList<String>(), CollectionRule.terms(" , "))
    }

    @Test
    fun anyOneOfThemIsEnough() {
        assertEquals("chicken thighs", match("tofu, chicken", "onion", "chicken thighs"))
        assertEquals("prawn", match("prawns", "prawn"))
        assertNull(match("tofu", "onion", "chicken thighs"))
        // Whole words: "pea" is not in "peanut".
        assertNull(match("pea", "peanut butter"))
        assertNull(match("", "onion"))
    }

    @Test
    fun aStockMadeOfItDoesNotCountUnlessAskedFor() {
        assertNull(match("chicken", "chicken stock", "arborio rice"))
        assertEquals("chicken breast", match("chicken", "chicken stock", "chicken breast"))
        assertEquals("chicken stock", match("chicken stock", "chicken stock"))
        // [hunt-23] Gravy is made of it too: the word is looked for as the names are kept.
        assertNull(match("chicken", "chicken gravy granules", "arborio rice"))
        assertEquals("chicken gravy granules", match("gravy", "chicken gravy granules"))
    }
}
