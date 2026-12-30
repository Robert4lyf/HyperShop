package com.robert4lyf.hypershop.extract

import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll

/** Ingredients a page has that were left behind: found by the second bug hunt ([hunt-10]). */
class WholePageTest {
    private val cake = "<h3>Ingredients</h3><ul><li>200g flour</li><li>4 eggs</li></ul>"
    private val method = "<h3>Method</h3><ol><li>Mix.</li></ol>"

    private fun has(
        line: String,
        html: String,
    ) = Extractor.extract(html, "https://example.com/r").let { e ->
        assertTrue(
            line in
                e.recipes.flatMap {
                    it.lines
                } || line in e.pageText.orEmpty(),
            "$html\n${e.method} ${e.recipes.map { it.lines }} ${e.pageText}",
        )
    }

    @Test
    fun everyPartOfTheRecipe() =
        assertAll(
            { has("400g icing sugar", "$cake<h3>Buttercream</h3><ul><li>200g butter</li><li>400g icing sugar</li></ul>$method") },
            { has("200g yogurt", "$cake<h3>Raita</h3><ul><li>200g yogurt</li><li>½ cucumber</li></ul>$method") },
            { has("200g rocket", "$cake<h3>Ingredients for the salad</h3><ul><li>200g rocket</li><li>½ cucumber</li></ul>$method") },
            { has("sour cream", "$cake<h4>Fixings</h4><ul><li>lettuce</li><li>sour cream</li></ul>$method") },
        )

    @Test
    fun ingredientsThatAreNotAList() =
        assertAll(
            { has("200g flour", "<h2>Ingredients</h2><div><div>200g flour</div><div>4 eggs</div></div><h2>Method</h2><p>Mix.</p>") },
            { has("200g flour", "<h1>Cake</h1><div><b>Ingredients</b><br>200g flour<br>4 eggs<br><br><b>Method</b><br>Mix.</div>") },
            { has("flour", "<h2>Ingredients</h2><table><tr><td>200g</td><td>flour</td></tr></table><h2>Method</h2><p>Mix.</p>") },
        )

    @Test
    fun servesInTheBracket() = assertEquals(6, Extractor.servings(JsonPrimitive("Makes 12 (serves 6)")))

    /** What a page lists beside its ingredients is not one of them, method to come or not. */
    @Test
    fun notWhatElseThePageLists() =
        assertAll(
            listOf(
                "<h3>You may also like</h3><ul><li>Carrot cake</li></ul>",
                "<h3>Popular recipes</h3><ul><li><a href='/x'>5 minute cake</a></li></ul>",
                "<h3>Variations</h3><ul><li>2 tbsp cocoa powder makes it chocolate</li></ul>",
                "<h2>Latest</h2><ul><li>Gingerbread, 12 December</li><li>Soup, 1 January</li></ul>",
                "<h2>Archives</h2><ul><li>2024 (12)</li><li>2023 (40)</li></ul>",
                "<h2>Macros</h2><ul><li>200 calories</li><li>12g fat</li><li>30g protein</li></ul>",
                "<h2>Timings</h2><ul><li>10 mins prep</li><li>20 mins cook</li></ul>",
                "<h4>Allergens</h4><ul><li>Milk</li><li>Wheat</li></ul>",
                "<h2>Carrot cake</h2><h3>Ingredients</h3><ul><li>3 carrots</li></ul>",
            ).map { aside ->
                {
                    val lines =
                        Extractor.extract(
                            "<html><body>$cake$aside$method</body></html>",
                            "https://example.com/r",
                        ).recipes.first().lines
                    assertEquals(listOf("200g flour", "4 eggs"), lines, aside)
                }
            },
        )

    /** The page's own text, as Claude is sent it: each line once, a table's row together. */
    @Test
    fun aTableIsReadARowAtATime() {
        val page = "<h1>Cake</h1><table><tr><td>200g</td><td>flour</td></tr><tr><td>4</td><td>eggs</td></tr></table><p>Mix it all.</p>"
        assertEquals("Cake:\n200g flour\n4 eggs\nMix it all.", Extractor.extract(page, "https://example.com/r").pageText)
    }

    @Test
    fun aPageOfDeepNestingIsStillRead() {
        val page = "<div>".repeat(20_000) + "2 eggs" + "</div>".repeat(20_000)
        assertTrue(Extractor.extract(page, "https://example.com/r").pageText.orEmpty().contains("2 eggs"))
    }
}
