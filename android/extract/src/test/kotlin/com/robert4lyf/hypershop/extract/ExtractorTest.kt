package com.robert4lyf.hypershop.extract

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ExtractorTest {
    private val dir = File("../../testdata/pages")

    private fun page(name: String) = Extractor.extract(File(dir, name).readText())

    @org.junit.jupiter.api.Test
    fun nestedRecipePluginGroupsGiveEachLineOnceAndNoMoreThanARecipeHolds() {
        // KNOWN_ISSUES #50: every nested group selected every line below it again, without a limit.
        val items =
            (1..400).joinToString("") {
                "<li class=\"wprm-recipe-ingredient\"><span class=\"wprm-recipe-ingredient-name\">thing $it</span></li>"
            }
        val nested = "<div class=\"wprm-recipe-ingredient-group\">".repeat(20) + "<ul>$items</ul>" + "</div>".repeat(20)
        val page = "<html><body><div class=\"wprm-recipe-ingredients-container\">$nested</div></body></html>"
        val lines = Extractor.extract(page).recipes.single().lines
        assertEquals(lines.size, lines.toSet().size)
        assertTrue(lines.size <= Extractor.MAX_LINES)
        assertEquals("thing 1", lines.first())
    }

    private fun lines(html: String) = Extractor.extract("<html><body>$html</body></html>").recipes.firstOrNull()?.lines

    @Test
    fun theMethodIsNeverTakenForTheIngredients() {
        val typed = "<p><strong>Ingredients</strong></p><p>200 g flour<br>2 eggs</p>"
        val steps = "<ol><li>Mix flour</li><li>Bake</li></ol>"
        val headings =
            listOf("<p><strong>Method</strong></p>", "<div><h2>Method</h2></div>", "<p>Directions:</p>", "<h4>How to make it</h4>")
        for (h in headings) {
            val e = Extractor.extract("<html><body>$typed$h$steps</body></html>")
            assertEquals(Method.PAGE_TEXT, e.method, h)
            assertTrue(e.pageText!!.contains("2 eggs"))
        }
    }

    @Test
    fun everyListUnderTheIngredientsIsRead() {
        val cake = listOf("200 g flour", "2 eggs")
        val icing = "<ul><li>100 g icing sugar</li></ul>"
        val end = "<h2>Method</h2><ol><li>Mix 2 eggs</li></ol>"
        val list = "<ul><li>200 g flour</li><li>2 eggs</li></ul>"
        val both = cake + listOf("For the icing:", "100 g icing sugar")
        assertEquals(both, lines("<h2>Ingredients</h2>$list<h3>For the icing</h3>$icing$end"))
        assertEquals(both, lines("<h3>Ingredients</h3>$list<h3>For the icing</h3>$icing$end"))
        assertEquals(
            listOf("For the cake:") + both,
            lines(
                "<h2>Ingredients</h2><p>For the cake</p>$list<p><b>For the icing:</b></p>$icing<p><b>Method</b></p><ol><li>Mix</li></ol>",
            ),
        )
        assertEquals(both, lines("<div><h2>Ingredients</h2></div><div><div>$list</div><h4>For the icing</h4>$icing</div>$end"))
        val sauce = "<h3>Sauce</h3><ul><li>▢ 100 g butter</li></ul><h4>Garnish</h4><ul><li>parsley</li></ul>"
        // A part may be named without "For", at the same level, or by a list with no amounts; its box to tick is no name.
        assertEquals(
            cake + listOf("Sauce:", "100 g butter", "Garnish:", "parsley"),
            lines("<h3><span>Ingredients</span></h3>$list$sauce$end"),
        )
        assertEquals(cake, lines("<h2>Ingredients</h2>$list<p>Method: mix it all.</p><ul><li>2 trays</li><li>1 bowl</li></ul>"))
        // What comes after them on the page is not theirs.
        val more = "<h3>You may also like</h3><ul><li>Carrot cake</li><li>Scones</li></ul>"
        assertEquals(cake, lines("<h2>Ingredients</h2>$list$more"))
        assertEquals(cake, lines("<h2>Ingredients</h2>$list<h2>Comments</h2><ul><li>5 stars from Ann</li></ul>"))
        assertEquals(cake, lines("<h2>Ingredients</h2>$list<h3>Notes</h3><ul><li>2 days in the fridge</li></ul>"))
        assertNull(lines("<h2>Ingredients</h2><p>flour</p><h2>Shop</h2><ul><li>Aprons</li></ul>"))
    }

    @Test
    fun aYieldOfSpacesIsNoTrap() {
        // Review: a thousand spaces took three seconds, and a page may hold half a million.
        val spaces = " ".repeat(200_000)
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(5)) {
            for (y in listOf("\"yield${spaces}z\"", "[\"yield${spaces}z\"]", "[\"serves$spaces\",\"${"4 x ".repeat(50_000)}\"]")) {
                val e = ld("""{"@type":"Recipe","name":"Soup","recipeIngredient":["1 egg"],"recipeYield":$y}""")
                assertNull(e.recipes.single().servings)
            }
        }
    }

    @Test
    fun whatFollowsTheIngredientsIsNotMoreOfThem() {
        val list = "<ul><li>500 g strong flour</li><li>7 g yeast</li></ul>"
        val bread = listOf("500 g strong flour", "7 g yeast")
        val steps = "<ol><li>Mix the flour and water</li><li>Rest it</li></ol>"
        val numbered = "<ol><li>2 onions, fry</li><li>1 lemon, squeeze</li></ol>"
        val long = "Mix the flour with the yeast and a little warm water, then knead it well for ten minutes."
        val links = "<ul><li><a href=\"/a\">Garlic sauce</a></li><li><a href=\"/b\">Pesto</a></li></ul>"
        for (after in listOf(
            "<h2>Make the dough</h2>$steps", "<h3>Making the sauce</h3>$steps", "<h3>For the sauce</h3>$steps",
            "<h3>Nutrition per serving</h3><ul><li>200 kcal</li><li>12g fat</li></ul>",
            "<p><b>Nutrition (per serving):</b></p><ul><li>200 kcal</li><li>12g fat</li></ul>",
            "<h3>More sauce recipes</h3>$links", "<h3>Which sauce goes best?</h3><ul><li>Pesto</li></ul>",
            "<h3>Pizza dough tips</h3><ul><li>Use a hot oven</li></ul>", links,
            "<p>$long</p><ul><li>Vegan</li><li>Freezable</li><li>1 of your five a day</li></ul>",
            "<p>Method: $long</p><ul><li>2 trays</li><li>1 bowl</li></ul>",
            "<ul class=\"share\"><li>Print</li><li>Save</li></ul>",
            "<div class=\"tags\"><ul><li>Vegetarian</li><li>Nut-free</li></ul></div>",
            "<p><b>Method</b> (serves 4)</p>$numbered",
            "<b>Method</b> Fry it all.$numbered",
            "<b>Method</b> <a href=\"/p\">Print</a>$numbered",
            "<p><b>Notes</b> (for 4)</p>$numbered",
            "<ul><li>10 mins prep</li><li>20 mins cook</li></ul>",
            "<h4>You may also like</h4><ul><li><a href=\"/a\">5-minute mug cake</a></li><li><a href=\"/b\">3 cheese pizza</a></li></ul>",
        )) {
            assertEquals(bread, lines("<h2>Ingredients</h2>$list$after"), after)
        }
    }

    @Test
    fun aLineAboutTheRecipeDoesNotHideItsIngredients() {
        val list = "<ul><li>500 g strong flour</li><li>7 g yeast</li></ul>"
        val bread = listOf("500 g strong flour", "7 g yeast")
        for (between in listOf(
            "<p>Preparation: 10 mins</p>",
            "<p>Notes</p>",
            "<p>Instructions: scroll down</p>",
            "<p><strong>Preparation:</strong> 10 mins</p>",
            "<p>Jump to the <a href=\"#m\">method</a></p>",
            "<p><a href=\"#m\">Method</a></p>",
        )) {
            assertEquals(bread, lines("<h2>Ingredients</h2>$between$list<h2>Method</h2>"), between)
        }
        // Sites that link every ingredient, and a part whose heading points to a note.
        val linked = "<ul><li>2 <a href=\"/o\">onions</a></li><li>1 <a href=\"/l\">lemon</a></li></ul>"
        assertEquals(
            bread + listOf("For the sauce (see note 2):", "2 onions", "1 lemon"),
            lines("<h2>Ingredients</h2>$list<h2>For the sauce (see note 2)</h2>$linked<h2>Method</h2>"),
        )
        val allLinks = "<ul><li><a href=\"/c\">200ml cream</a></li><li><a href=\"/l\">1 lemon</a></li></ul>"
        for (heading in listOf("<h3>For the sauce</h3>", "<div><strong>For the sauce</strong>:</div>")) {
            assertEquals(
                bread + listOf("For the sauce:", "200ml cream", "1 lemon"),
                lines("<h2>Ingredients</h2>$list$heading$allLinks<h2>Method</h2>"),
                heading,
            )
        }
        assertEquals(
            bread + listOf("2 star anise", "salt"),
            lines("<h2>Ingredients</h2>$list<ul class=\"b\"><li>2 star anise</li><li>salt</li></ul><h2>Method</h2>"),
        )
        // Boxes to tick are a form.
        assertEquals(bread, lines("<h2>Ingredients</h2><form>$list</form><h2>Method</h2>"))
        // Two columns are two lists, with nothing between them; amounts or none.
        val second = "<ul><li>olive oil</li><li>salt</li><li>pepper</li></ul>"
        val columns = "<div>$list</div><div>$second</div>"
        assertEquals(bread + listOf("olive oil", "salt", "pepper"), lines("<h2>Ingredients</h2>$columns<h2>Method</h2>"))
    }

    @Test
    fun aDeeplyNestedPageIsReadInGoodTime() {
        val text = "word ".repeat(280_000)
        for (tag in listOf("div", "span", "b")) {
            val page = "<h2>Ingredients</h2>" + "<$tag>".repeat(490) + text + "</$tag>".repeat(490)
            assertTimeoutPreemptively(java.time.Duration.ofSeconds(4)) { lines(page) }
        }
    }

    @Test
    fun aListInsideAListIsReadOnce() {
        val nested = "<ul><li>For the cake<ul><li>200 g flour</li><li>2 eggs</li></ul></li><li><b>1</b> tin</li></ul>"
        val read = listOf("For the cake:", "200 g flour", "2 eggs", "1 tin")
        assertEquals(read, lines("<h2>Ingredients</h2>$nested"))
        assertEquals(read, lines("<div class=\"tasty-recipes-ingredients\">$nested</div>"))
        assertEquals(read, lines("<div class=\"tasty-recipes-ingredients\"><h3>Ingredients</h3>$nested</div>"))
        // Its own words, however they are wrapped.
        val wrapped = "<ul><li><div><span>2 </span>eggs, 1 tbsp each<ul><li>oil</li></ul></div></li></ul>"
        assertEquals(listOf("2 eggs, 1 tbsp each", "oil"), lines("<h2>Ingredients</h2>$wrapped"))
    }

    @Test
    fun stepsAreReadOnceEachInEveryShape() {
        val base = """"@type":"Recipe","name":"Soup","recipeIngredient":["2 onions"]"""

        fun steps(json: String) = ld("{$base,\"recipeInstructions\":$json}").steps

        fun html(s: String) = steps("\"$s\"")
        assertEquals(listOf("Chop.", "Fry."), html("<ol><li><p>Chop.</p></li><li><p>Fry.</p></li></ol>"))
        assertEquals(listOf("Heat the oven.", "Mix the flour."), html("Heat the oven.<p>Mix the flour.</p>"))
        assertEquals(listOf("Heat the oven.", "Mix.", "Bake."), html("Heat the oven.<br>Mix.<br/>Bake."))
        assertEquals(listOf("Sauce:", "Chop well.", "Fry."), html("<h4>Sauce</h4><p>Chop <b>well</b>.</p>Fry."))
        assertEquals(listOf("Cook until <5 min remain."), html("Cook until <5 min remain."))
        val direction = """{"@type":"HowToDirection","text":"Chop."},{"@type":"HowToDirection","text":"Fry."}"""
        assertEquals(
            listOf("Sauce:", "Chop.", "Fry."),
            steps("""[{"@type":"HowToSection","name":"Sauce","itemListElement":[{"@type":"HowToStep","itemListElement":[$direction]}]}]"""),
        )
        assertEquals(
            listOf("Chop.", "Fry."),
            steps(
                """{"@type":"ItemList","itemListElement":[""" +
                    """{"@type":"ListItem","position":1,"item":{"@type":"HowToStep","text":"Chop."}},""" +
                    """{"@type":"ListItem","position":2,"item":{"@type":"HowToStep","text":"Fry."}}]}""",
            ),
        )
        // A section with nothing in it is not a heading over the next one.
        assertEquals(
            listOf("Sauce:", "Chop."),
            steps(
                """[{"@type":"HowToSection","name":"Prep","itemListElement":[]},""" +
                    """{"@type":"HowToSection","name":"Sauce","itemListElement":[{"@type":"HowToStep","text":"Chop."}]}]""",
            ),
        )
        val micro =
            """<div itemscope itemtype="https://schema.org/Recipe"><span itemprop="recipeIngredient">2 onions</span>""" +
                """<div itemprop="recipeInstructions"><ol><li><p>Chop.</p></li><li><p>Fry.</p></li></ol></div></div>"""
        assertEquals(listOf("Chop.", "Fry."), Extractor.extract("<html><body>$micro</body></html>").steps)
    }

    @Test
    fun aSecondRecipesStepsAndServingsAreItsOwn() {
        fun card(
            name: String,
            line: String,
            step: String,
        ) = """<div class="wprm-recipe-container"><h2 class="wprm-recipe-name">$name</h2>""" +
            """<div class="wprm-recipe-ingredients-container"><ul>""" +
            """<li class="wprm-recipe-ingredient"><span class="wprm-recipe-ingredient-name">$line</span></li></ul></div>""" +
            """<div class="wprm-recipe-instruction-text">$step</div></div>"""
        val salsa = """{"@type":"Recipe","name":"Salsa","recipeYield":"8 servings","recipeIngredient":["4 tomatoes"]}"""
        val cards = card("Tacos", "8 tortillas", "Warm the tortillas.") + card("Salsa", "4 tomatoes", "Chop the tomatoes.")
        val e = Extractor.extract("<html><body><script type=\"application/ld+json\">$salsa</script>$cards</body></html>")
        assertEquals(listOf("Warm the tortillas."), e.steps)
        assertEquals("Tacos", e.recipes.single().title)
        assertNull(e.recipes.single().servings)
        assertEquals(2, e.count)
        // Its copy for printing is not another recipe.
        val one = card("Tacos", "8 tortillas", "Warm the tortillas.")
        assertEquals(1, Extractor.extract("<html><body>$one$one</body></html>").count)
        // Nor is the page's data given twice, worded a little differently.
        assertEquals(1, ld("[$salsa,${salsa.replace("4 tom", "4 ripe tom")}]").count)
        assertEquals(2, ld("[$salsa,${salsa.replace("Salsa", "Tacos").replace("4 tom", "8 tom")}]").count)
    }

    @Test
    fun onlyWhatSaysHowManyItServesIsServings() {
        fun of(s: String) = Extractor.servings(JsonPrimitive(s))
        val not =
            listOf("1 loaf", "9x13 inch pan", "1 (9-inch) pie", "1.5 litres", "2 loaves", "One 9-inch cake", "1 x 20cm cake", "3 cups")
        for (s in not) assertNull(of(s), s)
        val said =
            mapOf(
                "4 servings" to 4, "Serves 4 to 6 as a main" to 4, "Serves: 4" to 4, "4-6 people" to 4, "about 4" to 4, "Yield: 8" to 8,
                "4 generous portions" to 4, "24 cookies" to 24, "1 cake (12 slices)" to 12, "12 large muffins" to 12, "4 (8 tacos)" to 4,
                "4 Personen" to 4, "6 personnes" to 6, "Für 4 Personen" to 4, "Feeds 5" to 5, "6 porciones" to 6, "1 serving" to 1,
                "makes 1 loaf, serves 10" to 10, "makes 1 loaf serves 10" to 10, "4–6" to 4, "Makes 6" to 6,
                // The number that is served, not the size of a serving.
                "8 servings (1 cup each)" to 8, "4 servings (2 cups each)" to 4, "6 servings, 12 meatballs" to 6,
                "6 people (3 each)" to 6, "8 6-ounce servings" to 8, "6 portions of 200 g" to 6, "8 (1 cup each)" to 8,
                "1 (9-inch) pie, 8 servings" to 8, "18 5-inch cookies" to 18, "Makes 2 dozen cookies" to 24,
                "Makes about 3 dozen cookies" to 36, "4.0" to 4, "4." to 4, "Serves a family of 4" to 4, "Servings: about 6" to 6,
                "1 pie serving 8" to 8, "1 cake to serve 8" to 8, "1 pizza to feed 4" to 4, "Makes 2 pizzas serving 4" to 4,
                "8 (1-cup) servings" to 8, "16 (2-inch) squares" to 16, "4 (6-ounce) burgers" to 4, "6 1 cup servings" to 6,
                "4 main course servings" to 4, "Serves at least 6" to 6, "Servings: ca. 4" to 4, "Servings – 6" to 6,
                "30 dumplings (6 appetizer servings)" to 6, "24 cookies, 12 generous servings" to 12,
                "2-3 dozen cookies" to 24, "2 to 3 dozen cookies" to 24,
            )
        for ((s, n) in said) assertEquals(n, of(s), s)

        fun either(vararg s: String) = Extractor.servings(kotlinx.serialization.json.JsonArray(s.map { JsonPrimitive(it) }))
        // WP Recipe Maker writes the number and then what it counts.
        assertNull(either("1", "1 loaf"))
        assertEquals(24, either("24", "24 cookies"))
        assertEquals(4, either("4", "1 casserole"))
        assertEquals(8, either("8", "8 servings (1 cup each)"))
        assertEquals(8, either("8", "8 (1-cup) servings"))
        val loaf =
            buildJsonObject {
                put("value", JsonPrimitive(1))
                put("unitText", JsonPrimitive("loaf"))
            }
        assertNull(Extractor.servings(loaf))
    }

    @Test
    fun thePhotoIsTheRecipesOwn() {
        fun image(
            json: String,
            head: String = "",
        ) = Extractor.extract(
            "<html><head>$head<script type=\"application/ld+json\">$json</script></head></html>",
            "https://example.com/r",
        ).image
        val related = """{"@type":"Recipe","name":"Other","image":"https://example.com/other.jpg"}"""
        val main = """{"@type":"Recipe","name":"Main","recipeIngredient":["1 egg"]"""
        val og = "<meta property=\"og:image\" content=\"https://example.com/og.jpg\">"
        assertEquals("https://example.com/main.jpg", image("""[$related,$main,"image":"https://example.com/main.jpg"}]"""))
        assertEquals("https://example.com/og.jpg", image("[$related,$main}]", og))
        // An old address on a page served over https: fetched as the page was, or it is refused.
        assertEquals("https://example.com/main.jpg", image("""$main,"image":"http://example.com/main.jpg"}""", og))
    }

    @org.junit.jupiter.api.Test
    fun theMethodIsReadFromJsonLdInTheShapesSitesUse() {
        val base = """"@type":"Recipe","name":"Soup","recipeIngredient":["2 onions"]"""
        // One string, steps on lines.
        assertEquals(
            listOf("Chop the onions.", "Fry them."),
            ld("""{$base,"recipeInstructions":"Chop the onions.\n\nFry them."}""").steps,
        )
        // Steps, with HTML in one, and a section.
        val shaped =
            ld(
                """{$base,"recipeInstructions":[
                  {"@type":"HowToStep","text":"<p>Chop the <b>onions</b>.</p>"},
                  {"@type":"HowToSection","name":"For the sauce","itemListElement":[{"@type":"HowToStep","text":"Simmer."}]},
                  "Serve."]}""",
            )
        assertEquals(listOf("Chop the onions.", "For the sauce:", "Simmer.", "Serve."), shaped.steps)
        // No more steps, and none longer, than is kept.
        val many = (1..150).joinToString(",") { "\"Step $it ${"x".repeat(3000)}\"" }
        val capped = ld("""{$base,"recipeInstructions":[$many]}""").steps
        assertEquals(Extractor.MAX_STEPS, capped.size)
        assertTrue(capped.all { it.length <= Extractor.MAX_STEP })
    }

    @org.junit.jupiter.api.Test
    fun theMethodIsReadFromARecipePluginsMarkupAndNeverFromPageTextAlone() {
        val plugin =
            Extractor.extract(
                """<html><body><div class="wprm-recipe-ingredients-container"><ul>
                   <li class="wprm-recipe-ingredient"><span class="wprm-recipe-ingredient-name">onion</span></li></ul></div>
                   <div class="wprm-recipe-instruction-group-name">Day one</div>
                   <div class="wprm-recipe-instruction-text">Slice &amp; salt the onion.</div>
                   <div class="wprm-recipe-instruction-text"><span>Leave overnight.</span></div></body></html>""",
            )
        assertEquals(listOf("Day one:", "Slice & salt the onion.", "Leave overnight."), plugin.steps)
        val words = "Some words about onions. ".repeat(20)
        val text = Extractor.extract("<html><body><p>$words</p><ol><li>Do this.</li></ol></body></html>")
        assertTrue(text.steps.isEmpty())
    }

    private fun ld(json: String) = Extractor.extract("<html><head><script type=\"application/ld+json\">$json</script></head></html>")

    @Test
    fun liveFixtures() {
        val expected =
            mapOf(
                "bbcgoodfood-chocolate-cake.html" to Method.JSON_LD,
                "bbcgoodfood-bolognese.html" to Method.JSON_LD,
                "bbcgoodfood-chilli.html" to Method.JSON_LD,
                "nytcooking-cookies.html" to Method.JSON_LD,
                "bonappetit-cookies.html" to Method.JSON_LD,
                "delish-pot-pie.html" to Method.JSON_LD,
                "pioneerwoman-potato-soup.html" to Method.JSON_LD,
                "tasty-pinchofyum-cookies.html" to Method.TASTY,
                "wprm-recipetineats-chasseur.html" to Method.WPRM,
                "wprm-loveandlemons-hummus.html" to Method.WPRM,
                "wprm-skinnytaste-turkey-chili.html" to Method.WPRM,
                "wprm-cookingclassy-noodle-soup.html" to Method.WPRM,
            )
        for ((f, m) in expected) {
            val e = page(f)
            assertEquals(m, e.method, f)
            val r = e.recipes.single()
            assertTrue(r.lines.count { !it.endsWith(":") } >= 5, "$f: ${r.lines}")
            assertNotNull(r.title, f)
            assertTrue(r.lines.none { it.contains('<') || it.contains("&amp;") }, f)
        }
        assertEquals(14, page("bbcgoodfood-chocolate-cake.html").recipes.single().servings)
        assertEquals("200g golden caster sugar", page("bbcgoodfood-chocolate-cake.html").recipes.single().lines.first())
        // WPRM group names become section headers.
        assertTrue(page("wprm-recipetineats-chasseur.html").recipes.single().lines.any { it.endsWith(":") })
    }

    @Test
    fun syntheticFixtures() {
        val micro = page("synthetic/synthetic-microdata.html")
        assertEquals(Method.MICRODATA, micro.method)
        assertEquals(5, micro.recipes.single().lines.size)
        assertEquals(4, micro.recipes.single().servings)
        assertEquals("Red lentil soup", micro.recipes.single().title)
        val blocked = page("synthetic/synthetic-blocked-sallysbaking.html")
        assertEquals(Method.WPRM, blocked.method)
        assertEquals(
            listOf(
                "Cookie dough:",
                "2 1/4 cups all-purpose flour (281g)",
                "1 teaspoon baking soda",
                "To finish:",
                "1 1/4 cups chocolate chips",
            ),
            blocked.recipes.single().lines,
        )
        assertEquals(24, blocked.recipes.single().servings)
        val heading = page("synthetic/synthetic-heading.html")
        assertEquals(Method.HEADING, heading.method)
        assertEquals(4, heading.recipes.single().lines.size)
        val text = page("synthetic/synthetic-text-only.html")
        assertEquals(Method.PAGE_TEXT, text.method)
        assertTrue(text.pageText!!.contains("two cloves of garlic"))
        assertEquals(Method.MANUAL, Extractor.extract("<html><body></body></html>").method)
    }

    // ---- JSON-LD quirks, one test each ---------------------------------------------------

    @Test
    fun graph() =
        assertEquals(
            listOf("1 egg"),
            ld(
                """{"@context":"x","@graph":[{"@type":"WebPage"},{"@type":"Recipe","name":"E","recipeIngredient":["1 egg"]}]}""",
            ).recipes.single().lines,
        )

    @Test
    fun typeAsArray() = assertEquals(1, ld("""{"@type":["Recipe","NewsArticle"],"recipeIngredient":["1 egg"]}""").recipes.size)

    @Test
    fun typeAsSchemaIri() {
        assertEquals(1, ld("""{"@type":"http://schema.org/Recipe","recipeIngredient":["1 egg"]}""").recipes.size)
        assertEquals(1, ld("""{"@type":"https://schema.org/Recipe","recipeIngredient":["1 egg"]}""").recipes.size)
        assertEquals(0, ld("""{"@type":"http://schema.org/NotRecipe","recipeIngredient":["1 egg"]}""").recipes.size)
    }

    @Test
    fun wprmNotesAreSetApartFromTheName() {
        fun li(notes: String) =
            """<li class="wprm-recipe-ingredient"><span class="wprm-recipe-ingredient-amount">500</span>
               <span class="wprm-recipe-ingredient-unit">g</span><span class="wprm-recipe-ingredient-name">chicken</span>
               <span class="wprm-recipe-ingredient-notes">$notes</span></li>"""
        val html =
            """<html><body><div class="wprm-recipe-container"><div class="wprm-recipe-ingredients-container">
               <ul>${li("cut into chunks")}${li(", diced")}${li("(about 2)")}</ul></div></div></body></html>"""
        assertEquals(
            listOf("500 g chicken, cut into chunks", "500 g chicken, diced", "500 g chicken (about 2)"),
            Extractor.extract(html).recipes.single().lines,
        )
    }

    @Test
    fun sectionsInsideIngredientsKeepTheirLines() {
        val json =
            """{"@type":"Recipe","recipeIngredient":[
              {"@type":"HowToSection","name":"For the sauce","itemListElement":["400 g tomatoes",{"@type":"HowToStep","text":"1 onion"}]},
              "2 eggs"]}"""
        assertEquals(listOf("For the sauce:", "400 g tomatoes", "1 onion", "2 eggs"), ld(json).recipes.single().lines)
    }

    @Test
    fun severalRecipesOnOnePage() {
        val e =
            ld(
                """[{"@type":"Recipe","name":"A","recipeIngredient":["1 egg"]},""" +
                    """{"@type":"Recipe","name":"B","recipeIngredient":["2 eggs"]}]""",
            )
        assertEquals(listOf("A", "B"), e.recipes.map { it.title })
        val many = "[" + (1..15).joinToString(",") { """{"@type":"Recipe","recipeIngredient":["$it egg"]}""" } + "]"
        assertEquals(10, ld(many).recipes.size, "at most 10 recipes a page")
    }

    @Test
    fun ingredientsAsOneStringOrTheOldKey() {
        assertEquals(
            listOf("1 egg", "2 tbsp milk"),
            ld("""{"@type":"Recipe","recipeIngredient":"1 egg\n2 tbsp milk"}""").recipes.single().lines,
        )
        assertEquals(listOf("1 egg"), ld("""{"@type":"Recipe","ingredients":["1 egg"]}""").recipes.single().lines)
    }

    @Test
    fun nestedArrays() =
        assertEquals(
            listOf("1 egg", "2 tbsp milk", "salt"),
            ld("""{"@type":"Recipe","recipeIngredient":[["1 egg",["2 tbsp milk"]],"salt"]}""").recipes.single().lines,
        )

    @Test
    fun htmlEntitiesIncludingDoubleEncoded() =
        assertEquals(
            listOf("1 & ½ cups flour", "2 \"large\" eggs", "Crème fraîche"),
            ld(
                """{"@type":"Recipe","recipeIngredient":["1 &amp;amp; &frac12; cups flour",""" +
                    """"2 &quot;large&quot; eggs","Cr&egrave;me fra&#238;che"]}""",
            ).recipes.single().lines,
        )

    @Test
    fun htmlTagsInsideStrings() =
        assertEquals(
            listOf("1 cup flour (sifted)"),
            ld("""{"@type":"Recipe","recipeIngredient":["<strong>1 cup</strong> flour <em>(sifted)</em>"]}""").recipes.single().lines,
        )

    @Test
    fun lenientJson() {
        val sloppy = "{\"@type\":\"Recipe\", // a comment\n \"recipeIngredient\":[\"1 egg\",\"2 tbsp\nmilk\",],}"
        assertEquals(listOf("1 egg", "2 tbsp milk"), ld(sloppy).recipes.single().lines)
    }

    @Test
    fun recipeYieldForms() {
        assertEquals(4, Extractor.servings(JsonPrimitive(4)))
        assertEquals(4, Extractor.servings(JsonPrimitive("4")))
        assertEquals(6, Extractor.servings(JsonPrimitive("6 servings")))
        assertEquals(4, Extractor.servings(JsonPrimitive("Serves 4-6")))
        assertEquals(
            12,
            Extractor.servings(
                buildJsonArray {
                    add(JsonPrimitive("12"))
                    add(JsonPrimitive("12 muffins"))
                },
            ),
        )
        assertEquals(2, Extractor.servings(buildJsonObject { put("value", JsonPrimitive("2")) }))
        assertNull(Extractor.servings(JsonPrimitive("a lot")))
        assertNull(Extractor.servings(JsonPrimitive("0")))
    }

    // ---- limits and hostile input --------------------------------------------------------

    @Test
    fun hostileFixturesDoNotHurt() {
        val t0 = System.nanoTime()
        for (f in listOf(
            "hostile/hostile-deep-array.html",
            "hostile/hostile-50k-ingredients.html",
            "hostile/hostile-oversized-block.html",
        )) {
            val e = page(f)
            assertTrue(e.recipes.all { it.lines.size <= Extractor.MAX_LINES }, f)
        }
        assertTrue((System.nanoTime() - t0) / 1e9 < 5)
        assertTrue(page("hostile/hostile-deep-array.html").recipes.isEmpty(), "nesting over 64 is skipped")
        assertTrue(page("hostile/hostile-oversized-block.html").recipes.isEmpty(), "blocks over 512 KB are skipped")
    }

    @Test
    fun lineCaps() {
        val lines = (1..400).joinToString(",") { "\"$it ${"x".repeat(600)}\"" }
        val r = ld("""{"@type":"Recipe","recipeIngredient":[$lines]}""").recipes.single()
        assertEquals(300, r.lines.size)
        assertTrue(r.lines.all { it.length <= 500 })
    }

    @Test
    fun depthScanIgnoresBracketsInStrings() {
        assertEquals(2, Extractor.depth("""{"a":["[[[[{{{{"]}"""))
    }

    @Test
    fun oneStringOfLinesIsCappedBeforeCleaning() {
        val lines = (1..1000).joinToString("\\n") { "$it egg" }
        val r = ld("""{"@type":"Recipe","recipeIngredient":"$lines"}""").recipes.single()
        assertEquals(300, r.lines.size)
        assertEquals("1 egg", r.lines.first())
    }

    @Test
    fun aFourDigitYieldIsNotReadAsAHundredServings() {
        assertNull(Extractor.servings(JsonPrimitive("1000 ml")))
        assertNull(Extractor.servings(JsonPrimitive("Makes 2500")))
        assertEquals(12, Extractor.servings(JsonPrimitive("Makes 12 muffins")))
    }

    @Test
    fun aBareJsonLdDocumentIsReadLikeAScriptBlock() {
        val json = """{"@type":"Recipe","name":"Eggs","recipeIngredient":["1 egg </script>","2 eggs"]}"""
        val r = Extractor.extract(Extractor.wrapLdJson(json))
        val recipe = r.recipes.single()
        assertEquals(2, recipe.lines.size)
        assertTrue(recipe.lines[0].startsWith("1 egg"))
    }

    @Test
    fun theRecipesOwnPhotoIsFoundAndMadeAbsolute() {
        fun page(
            ld: String,
            head: String = "",
        ) = "<html><head>$head<script type=\"application/ld+json\">$ld</script></head><body></body></html>"
        val lines = "\"recipeIngredient\":[\"2 onions\"]"
        val base = "https://example.com/recipes/chilli"
        // A plain URL, a list, an ImageObject, and a relative one.
        assertEquals(
            "https://cdn.example.com/a.jpg",
            Extractor.extract(page("{\"@type\":\"Recipe\",$lines,\"image\":\"https://cdn.example.com/a.jpg\"}"), base).image,
        )
        assertEquals(
            "https://cdn.example.com/b.jpg",
            Extractor.extract(
                page("{\"@type\":\"Recipe\",$lines,\"image\":[\"https://cdn.example.com/b.jpg\",\"https://cdn.example.com/c.jpg\"]}"),
                base,
            ).image,
        )
        assertEquals(
            "https://cdn.example.com/d.jpg",
            Extractor.extract(
                page("{\"@type\":\"Recipe\",$lines,\"image\":{\"@type\":\"ImageObject\",\"url\":\"https://cdn.example.com/d.jpg\"}}"),
                base,
            ).image,
        )
        assertEquals(
            "https://example.com/img/e.jpg",
            Extractor.extract(page("{\"@type\":\"Recipe\",$lines,\"image\":\"/img/e.jpg\"}"), base).image,
        )
        // No recipe image: the page's share image.
        val og = "<meta property=\"og:image\" content=\"https://example.com/og.jpg\">"
        assertEquals("https://example.com/og.jpg", Extractor.extract(page("{\"@type\":\"Recipe\",$lines}", og), base).image)
        assertEquals(
            "https://example.com/img/lemon%20cake.jpg",
            Extractor.extract(page("{\"@type\":\"Recipe\",$lines,\"image\":\"/img/lemon cake.jpg\"}"), base).image,
        )
        // Never a script, a data: URL or a file.
        for (bad in listOf("javascript:alert(1)", "data:image/png;base64,AAAA", "file:///etc/passwd")) {
            assertNull(Extractor.extract(page("{\"@type\":\"Recipe\",$lines,\"image\":\"$bad\"}"), base).image, bad)
        }
    }

    private fun wprmPage(data: String): String {
        fun li(
            amount: String,
            unit: String,
            name: String,
            notes: String,
        ) = "<li class=\"wprm-recipe-ingredient\"><span class=\"wprm-recipe-ingredient-amount\">$amount</span>" +
            "<span class=\"wprm-recipe-ingredient-unit\">$unit</span><span class=\"wprm-recipe-ingredient-name\">$name</span>" +
            "<span class=\"wprm-recipe-ingredient-notes\">$notes</span></li>"
        return "<html><body><div class=\"wprm-recipe-ingredients-container\"><ul>" +
            li("2", "", "tomatoes", ", diced") + li("40g/ 4 cups", "", "baby rocket", "") + li("1/3", "cup", "dill", "") +
            "</ul></div><script>window.wprm_recipes = $data</script></body></html>"
    }

    @Test
    fun aWprmPagesOwnMetricFigureIsAddedToItsLine() {
        // V.4, from RecipeTin Eats: "2 tomatoes" on the page, "560 g" behind its Metric switch.
        val data =
            """{"recipe-1":{"ingredients":[""" +
                """{"type":"ingredient","amount":"2","unit":"","name":"tomatoes","converted":{"2":{"amount":"560","unit":"g"}}},""" +
                """{"type":"ingredient","amount":"40g/ 4 cups","unit":"","name":"baby rocket",""" +
                """"converted":{"2":{"amount":"40","unit":"g"}}},""" +
                """{"type":"ingredient","amount":"1/3","unit":"cup","name":"dill","converted":null}]}};"""
        val lines = Extractor.extract(wprmPage(data)).recipes.single().lines
        assertEquals("2 (560g) tomatoes, diced", lines[0])
        // A line that already gives grams, and one with no conversion, are left as written.
        assertEquals("40g/ 4 cups baby rocket", lines[1])
        assertEquals("1/3 cup dill", lines[2])
    }

    @Test
    fun aWprmFigureForAnotherLineOrBrokenDataIsIgnored() {
        val other =
            """{"r":{"ingredients":[{"type":"ingredient","amount":"2","unit":"","name":"onions",""" +
                """"converted":{"2":{"amount":"300","unit":"g"}}}]}};"""
        assertEquals("2 tomatoes, diced", Extractor.extract(wprmPage(other)).recipes.single().lines[0])
        assertEquals("2 tomatoes, diced", Extractor.extract(wprmPage("{not json")).recipes.single().lines[0])
        val odd =
            """{"r":{"ingredients":[{"type":"ingredient","amount":"2","unit":"","name":"tomatoes",""" +
                """"converted":{"2":{"amount":"lots","unit":"g"}}}]}};"""
        assertEquals("2 tomatoes, diced", Extractor.extract(wprmPage(odd)).recipes.single().lines[0])
    }

    /** All of them in one string of HTML is a list; a break inside a line of an array is not two lines. */
    @Test
    fun ingredientsGivenAsHtmlAreALineEach() {
        fun of(json: String) = ld("{\"@type\":\"Recipe\",\"name\":\"X\",\"recipeIngredient\":$json}").recipes.single().lines
        val want = listOf("200g plain flour", "2 eggs", "1 lemon")
        assertEquals(want, of("\"<ul><li>200g plain flour</li><li>2 eggs</li><li>1 lemon</li></ul>\""))
        assertEquals(want, of("\"<p>200g plain flour</p><p>2 eggs</p><p>1 lemon</p>\""))
        assertEquals(want, of("\"200g plain flour<br>2 eggs<br/>\\n1 lemon\""))
        assertEquals(want, of("\"&lt;li&gt;200g plain flour&lt;/li&gt;&lt;li&gt;2 eggs&lt;/li&gt;&lt;li&gt;1 lemon&lt;/li&gt;\""))
        assertEquals(want, of("\"200g plain flour\\n2 <b>eggs</b>\\n1 lemon\""))
        assertEquals(listOf("1 onion (finely chopped)", "2 eggs"), of("[\"1 onion<br>(finely chopped)\",\"2 eggs\"]"))
    }

    /** [hunt-23] A line break inside one ingredient of a list is not the end of it: "1 1/2 cups" was a line and "plain flour" the next. */
    @Test
    fun aLineBreakInsideOneIngredientOfAListIsNotTwoIngredients() {
        fun of(json: String) = ld("{\"@type\":\"Recipe\",\"name\":\"X\",\"recipeIngredient\":$json}").recipes.single().lines
        assertEquals(
            listOf("1 1/2 cups plain flour", "1 onion (chopped)"),
            of("[\"1 1/2 cups\\n   plain flour\",\"1 onion\\n(chopped)\"]"),
        )
        assertEquals(
            listOf("For the sauce:", "2 tbsp soy sauce"),
            of("[{\"name\":\"For the sauce\",\"itemListElement\":[\"2 tbsp\\nsoy sauce\"]}]"),
        )
        // All of them in one string are still a line each, alone in a list too.
        assertEquals(listOf("1 egg", "2 tbsp milk"), of("\"1 egg\\n2 tbsp milk\""))
        assertEquals(listOf("1 egg", "2 tbsp milk"), of("[\"1 egg\\n2 tbsp milk\"]"))
    }

    /**
     * [hunt-23] What a page hides inside a word (a soft hyphen, a zero-width space, a byte order mark) is no part of the
     * ingredient's name, and a letter with its accent apart is the letter: "but\u00ADter" was an ingredient nobody knew.
     */
    @Test
    fun charactersNobodySeesAreNoPartOfALine() {
        fun of(vararg lines: String) =
            ld("{\"@type\":\"Recipe\",\"name\":\"X\",\"recipeIngredient\":[${lines.joinToString(",") { "\"$it\"" }}]}")
                .recipes.single().lines
        assertEquals(
            listOf("100 g butter", "2 tbsp olive oil", "1 onion", "200 ml cr\u00e8me fra\u00eeche", "1 lemon"),
            of(
                "100 g but\u00ADter",
                "2 tbsp olive\u200B oil\u200C\u200D\u2060",
                "\uFEFF1 onion",
                "200 ml cre\u0300me frai\u0302che",
                "\u200E1 lemon\u200F",
            ),
        )
        // As an entity too, in a list on the page, in the title and in a step.
        assertEquals(
            listOf("100 g butter", "1 onion"),
            lines("<h2>Ingredients</h2><ul><li>100 g but&shy;ter</li><li>1&#8203; onion</li></ul>"),
        )
        val e =
            ld(
                "{\"@type\":\"Recipe\",\"name\":\"Short\u00ADbread\",\"recipeIngredient\":[\"1 egg\"]," +
                    "\"recipeInstructions\":\"Cream the but\u00ADter\u200B.\"}",
            )
        assertEquals("Shortbread", e.recipes.single().title)
        assertEquals(listOf("Cream the butter."), e.recipes.single().steps)
        // What is seen stays: a fraction, a dash, a non-breaking space as a space.
        assertEquals(listOf("\u00bd tsp salt", "1\u20132 tbsp oil"), of("\u00bd\u00a0tsp salt", "1\u20132 tbsp oil"))
    }

    /** [hunt-23] A page whose own address has a character java.net.URI refuses ("|") still has a photo. */
    @Test
    fun aPageAddressWithAnOddCharacterStillHasItsPhoto() {
        fun image(
            base: String,
            image: String,
        ) = Extractor.extract(
            "<html><head><script type=\"application/ld+json\">" +
                "{\"@type\":\"Recipe\",\"recipeIngredient\":[\"2 onions\"],\"image\":\"$image\"}</script></head></html>",
            base,
        ).image
        assertEquals("https://example.com/img/e.jpg", image("https://example.com/recipes/chilli|con-carne", "/img/e.jpg"))
        assertEquals("https://example.com/recipes/e.jpg", image("https://example.com/recipes/chilli?tags=a|b", "e.jpg"))
        assertEquals(
            "https://cdn.example.com/a.jpg",
            image("https://example.com/recipes/chilli|con-carne", "https://cdn.example.com/a.jpg"),
        )
        assertEquals("https://cdn.example.com/a.jpg", image("https://example.com/r|s", "//cdn.example.com/a.jpg"))
        // Still never anything but a web address, and an old http one of an https page is asked for over https.
        for (bad in listOf("javascript:alert(1)", "data:image/png;base64,AAAA", "file:///etc/passwd")) {
            assertNull(image("https://example.com/recipes/chilli|con-carne", bad), bad)
        }
        assertEquals("https://example.com/main.jpg", image("https://example.com/r|s", "http://example.com/main.jpg"))
        assertEquals("http://example.com:8080/main.jpg", image("https://example.com/r|s", "http://example.com:8080/main.jpg"))
    }

    /** [hunt-23] An empty `recipeIngredient` beside the old `ingredients` key: the ingredients are under the old one. */
    @Test
    fun anEmptyListOfIngredientsDoesNotHideTheOldKey() {
        val old = "\"ingredients\":[\"1 egg\",\"2 tbsp milk\"]"
        for (empty in listOf("[]", "\"\"", "null", "[\"\"]")) {
            assertEquals(
                listOf("1 egg", "2 tbsp milk"),
                ld("{\"@type\":\"Recipe\",\"recipeIngredient\":$empty,$old}").recipes.single().lines,
                empty,
            )
        }
        // The new key still wins when it says anything.
        assertEquals(listOf("3 eggs"), ld("{\"@type\":\"Recipe\",\"recipeIngredient\":[\"3 eggs\"],$old}").recipes.single().lines)
    }
}
