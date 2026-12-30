package com.robert4lyf.hypershop.extract

import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import java.time.Duration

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
                "<h3>Special equipment</h3><ul><li>2 x 20cm cake tins</li><li>1 piping bag</li></ul>",
                "<h4>Special equipment</h4><ul><li>2 x 20cm cake tins</li><li>1 piping bag</li></ul>",
                "<h3>Equipment needed</h3><ul><li>2 x 20cm cake tins</li><li>1 piping bag</li></ul>",
                "<h3>You will also need</h3><ul><li>2 x 20cm cake tins</li><li>1 piping bag</li></ul>",
                "<h4>Per serving</h4><ul><li>Energy 350kcal</li><li>Fat 12g</li></ul>",
                "<h4>Contains</h4><ul><li>Milk</li><li>Gluten</li></ul>",
                "<h4>Tags</h4><ul><li>Baking</li><li>British</li></ul>",
                "<h4>Comments</h4><ul><li>Lovely, made it twice</li><li>Too sweet for me</li></ul>",
                "<h3>US measurements</h3><ul><li>1½ cups flour</li><li>4 eggs</li></ul>",
                "<h3>Ingredients for 8</h3><ul><li>400g flour</li><li>8 eggs</li></ul>",
                "<h3>Vegan version</h3><ul><li>200g flour</li><li>200ml oat milk</li></ul>",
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

    /** An icing's butter and sugar are not the cake's over again. */
    @Test
    fun aPartThatSharesIngredientsIsStillAPart() {
        val page =
            "<h2>Ingredients</h2><ul><li>200g butter</li><li>200g caster sugar</li><li>4 eggs</li>" +
                "<li>200g flour</li><li>2 tbsp milk</li></ul>" +
                "<h3>Buttercream</h3><ul><li>140g butter</li><li>280g icing sugar</li><li>1 tbsp milk</li></ul>$method"
        assertEquals(9, Extractor.extract(page, "https://example.com/r").recipes.single().lines.size)
    }

    private fun text(html: String) = Extractor.extract(html, "https://example.com/r").pageText

    @Test
    fun anAmountOverItsNameIsOneLineWithIt() =
        assertAll(
            {
                fun li(
                    a: String,
                    n: String,
                ) = "<li><div>$a</div><div>$n</div></li>"
                val list = li("200g", "flour") + li("200g", "sugar") + li("2", "eggs") + li("2", "lemons")
                assertEquals("Cake:\n200g flour\n200g sugar\n2 eggs\n2 lemons", text("<h1>Cake</h1><ul>$list</ul>"))
            },
            { assertEquals("200g flour\n200 g sugar", text("<ul><li>200g<br>flour</li><li><p>200</p><p>g</p><p>sugar</p></li></ul>")) },
            { assertEquals("flour 200g\neggs 2", text("<ul><li><p>flour</p><p>200g</p></li><li><p>eggs</p><p>2</p></li></ul>")) },
            { assertEquals("2 x 400g tins chopped tomatoes", text("<ul><li><p>2 x 400g tins</p><p>chopped tomatoes</p></li></ul>")) },
            { assertEquals("200g flour\nsifted", text("<ul><li><p>200g</p><p>flour</p><p>sifted</p></li></ul>")) },
            {
                // Several to a row, the name first: whose an amount is isn't said, and is not guessed.
                val cells = listOf("Plain flour", "200g", "Butter", "50g")
                val row = cells.joinToString("") { "<td><p>$it</p></td>" }
                assertEquals(cells.joinToString("\n"), text("<table><tr>$row</tr></table>"))
            },
            // A page laid out in a table: its lines stay lines.
            { assertEquals("200g flour\n2 eggs", text("<table><tr><td>200g flour<br>2 eggs</td></tr></table>")) },
        )

    @Test
    fun aLongParagraphIsReadToItsEnd() {
        val all = "You need " + (1..60).joinToString(", ") { "${it}00g of thing$it" } + " and 1 lemon."
        assertEquals(all, text("<p>$all</p>"))
    }

    /** Nothing to pay Claude to read. */
    @Test
    fun aPageThatSaysNothingHasNoText() =
        assertAll(
            { assertEquals(null, text("<div>Loading…</div>")) },
            { assertEquals(null, text("<div>We use cookies to make this site work.</div><button>Accept all</button>")) },
            { assertEquals("Take a handful of basil and some oil.", text("<div>Take a handful of basil and some oil.</div>")) },
        )

    /** Parts of the recipe, whatever words their headings share with a list that isn't one. */
    @Test
    fun aPartIsReadWhateverItsHeadingSays() =
        assertAll(
            listOf(
                "For the icing you will need:",
                "For the icing you'll need",
                "For 2 toppings",
                "For 500g shortcrust pastry",
                "Filling (metric)",
                "Topping (my version)",
                "To serve (all you need)",
                "Vanilla sponge",
                "Starter",
            ).map { heading ->
                {
                    // The same things as before, in other amounts: a second sponge is not the first over again.
                    val part = "<h3>$heading</h3><ul><li>100g flour</li><li>2 eggs</li></ul>"
                    val after = "<h3>For the drizzle</h3><ul><li>1 lemon</li></ul>"
                    val lines = Extractor.extract("$cake$part$after$method", "https://example.com/r").recipes.single().lines
                    assertEquals(5, lines.count { !it.endsWith(":") }, "$heading: $lines")
                }
            },
        )

    @Test
    fun theOnlyListIsTheIngredientsWhoeverItIsFor() {
        val page = "<h3>Ingredients</h3><h3>For 4 people</h3><ul><li>200g flour</li><li>4 eggs</li></ul>$method"
        assertTrue("200g flour" in Extractor.extract(page, "https://example.com/r").recipes.single().lines)
    }

    @Test
    fun aPageMadeToBeSlowIsNot() {
        val page = "<ul><li>".repeat(300) + "<p>" + "1".repeat(2_000_000) + "q</p><p>flour</p>" + "<p>" + "1g.".repeat(200_000) + "</p>"
        assertTimeoutPreemptively(Duration.ofSeconds(15)) { Extractor.extract(page, "https://example.com/r") }
    }
}
