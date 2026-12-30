package com.robert4lyf.hypershop.extract

import com.robert4lyf.hypershop.core.parse.Unseen
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.jsoup.select.NodeFilter

/** Which extractor found the lines (PLAN §3.1, in this order). */
enum class Method { WPRM, TASTY, JSON_LD, MICRODATA, HEADING, PAGE_TEXT, MANUAL }

data class ExtractedRecipe(
    val title: String?,
    val servings: Int?,
    /** Ingredient lines; section headers appear as "Header:" lines (spec R8). */
    val lines: List<String>,
    val method: Method,
    /** The method's steps as the page's own data gives them (JSON-LD `recipeInstructions`); see [Extraction.steps]. */
    val steps: List<String> = emptyList(),
    /** Its photo, as its own data gives it (not made absolute yet); see [Extraction.image]. */
    val image: String? = null,
)

data class Extraction(
    val pageTitle: String?,
    val recipes: List<ExtractedRecipe>,
    /** Trimmed page text, for Claude when no structured data was found. */
    val pageText: String?,
    val method: Method,
    /** The recipe's own photo, absolute https (or http) URL: JSON-LD `image`, microdata, then `og:image`. */
    val image: String? = null,
    /**
     * How the recipe is made, a step a line, section headings as "Heading:" lines: the page's own text, cleaned, for
     * the app to keep and show. From JSON-LD, else the recipe plugin's or microdata's markup; empty when the page
     * has none of those. At most [Extractor.MAX_STEPS] steps of [Extractor.MAX_STEP] characters.
     */
    val steps: List<String> = emptyList(),
    /** How many recipes the page holds: only the first is read, and the review says so. */
    val count: Int = recipes.size,
)

/**
 * Finds ingredient lines in a page (PLAN §3.1): WPRM/Tasty plugin markup,
 * JSON-LD `Recipe`, microdata, the block under an "Ingredients" heading, then
 * the page text for Claude, then "Select lines manually".
 *
 * Limits: each JSON-LD block ≤ 512 KB and nesting ≤ 64; ≤ 10 recipes a page,
 * ≤ 300 lines a recipe, ≤ 500 characters a line. Running out of memory or
 * stack while parsing ends in [Method.MANUAL].
 */
object Extractor {
    const val MAX_BLOCK = 512 * 1024
    private val METRIC_UNITS = setOf("g", "kg", "ml", "l")
    private val PLAIN_NUMBER = Regex("""\d{1,6}(\.\d{1,3})?""")
    private val OWN_METRIC = Regex("""\d\s*(g|kg|ml|l)\b""", RegexOption.IGNORE_CASE)
    const val MAX_DEPTH = 64
    const val MAX_RECIPES = 10
    const val MAX_LINES = 300
    const val MAX_LINE = 500
    const val MAX_PAGE_TEXT = 30_000
    const val MAX_IMAGE_URL = 2_000
    const val MAX_STEPS = 100
    const val MAX_STEP = 2_000
    private const val MAX_STEP_DEPTH = 8

    private val json =
        Json {
            isLenient = true
            ignoreUnknownKeys = true
            @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
            allowTrailingComma = true

            @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
            allowComments = true
        }

    /**
     * A document served as `application/ld+json` (which the fetcher allows), as
     * the HTML [extract] reads: one script block. A `</script>` inside a JSON
     * string would end the block early, so it is escaped as JSON allows.
     */
    fun wrapLdJson(json: String): String {
        val safe = json.replace("</", "<\\/")
        return "<html><head><script type=\"application/ld+json\">$safe</script></head></html>"
    }

    fun extract(
        html: String,
        baseUrl: String = "",
    ): Extraction =
        try {
            extractUnsafe(html, baseUrl)
        } catch (e: OutOfMemoryError) {
            Extraction(null, emptyList(), null, Method.MANUAL)
        } catch (e: StackOverflowError) {
            Extraction(null, emptyList(), null, Method.MANUAL)
        }

    private fun extractUnsafe(
        html: String,
        baseUrl: String,
    ): Extraction {
        val doc = Jsoup.parse(html, baseUrl)
        val (found, card) = extractFrom(doc)
        val recipe = found.recipes.firstOrNull()
        // Only for a page a recipe was found on: page text alone has no steps to tell from the rest.
        val steps = if (recipe == null) emptyList() else recipe.steps.ifEmpty { markupSteps(card) }
        return found.copy(image = pageImage(doc, recipe), steps = steps)
    }

    /** What was found, and the part of the page it is in: a page can hold several recipes, each with a method of its own. */
    private fun extractFrom(doc: Document): Pair<Extraction, Element> {
        val pageTitle =
            doc.selectFirst("meta[property=og:title]")?.attr("content")?.let { clean(it) }?.ifEmpty { null }
                ?: clean(doc.title()).ifEmpty { null }
        val ld = jsonLd(doc)
        for (plugin in listOf(PluginCard.WPRM, PluginCard.TASTY)) {
            val box = doc.selectFirst(plugin.ingredients) ?: continue
            val found = (if (plugin == PluginCard.WPRM) wprm(doc) else tasty(doc)) ?: continue
            val card = box.closest(plugin.card) ?: doc
            val name = card.selectFirst(plugin.title)?.text()?.let { clean(it) }?.ifEmpty { null }
            // A card and its copy for printing are one recipe.
            val cards = doc.select(plugin.ingredients).distinctBy { it.closest(plugin.card) ?: it }.distinctBy { it.text() }.size
            val several = cards > 1
            // The page's data for this card, not for another on the same page.
            val named = ld.firstOrNull { it.title != null && it.title.equals(name, ignoreCase = true) }
            val own = named ?: ld.firstOrNull().takeIf { !several }
            val recipe =
                found.copy(
                    title = own?.title ?: name.takeIf { several } ?: pageTitle,
                    servings = own?.servings,
                    steps = own?.steps.orEmpty(),
                    image = own?.image,
                )
            return Extraction(pageTitle, listOf(recipe), null, recipe.method, count = cards) to card
        }
        if (ld.isNotEmpty()) {
            return Extraction(
                pageTitle, ld, null, Method.JSON_LD,
                count =
                    ld.distinctBy {
                        it.title?.lowercase() ?: it.lines
                    }.distinctBy { it.lines }.size,
            ) to doc
        }
        microdata(doc)?.let { (recipe, scope) ->
            return Extraction(pageTitle, listOf(recipe.copy(title = recipe.title ?: pageTitle)), null, Method.MICRODATA) to scope
        }
        heading(doc)?.let { return Extraction(pageTitle, listOf(it.copy(title = pageTitle)), null, Method.HEADING) to doc }
        val text = pageText(doc)
        return if (text.isNullOrBlank()) {
            Extraction(pageTitle, emptyList(), null, Method.MANUAL)
        } else {
            Extraction(pageTitle, emptyList(), text, Method.PAGE_TEXT)
        } to doc
    }

    /** Where the recipe plugins put a recipe's card, its name and its ingredients. */
    private enum class PluginCard(
        val card: String,
        val title: String,
        val ingredients: String,
    ) {
        WPRM(".wprm-recipe-container", ".wprm-recipe-name", ".wprm-recipe-ingredients-container"),
        TASTY(".tasty-recipes", ".tasty-recipes-title", ".tasty-recipes-ingredients"),
    }

    // ---- 1. recipe plugins -----------------------------------------------------------

    private fun wprm(doc: Document): ExtractedRecipe? {
        val container = doc.selectFirst(".wprm-recipe-ingredients-container") ?: return null
        val lines = ArrayList<String>()
        val metric = wprmMetric(doc)
        var index = 0
        val groups = container.select(".wprm-recipe-ingredient-group")
        // Each line once, and no more than a recipe can have (KNOWN_ISSUES #50): groups nested in groups each
        // selected every line below them again, so a page built for it cost groups × lines, without limit.
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<org.jsoup.nodes.Element, Boolean>())
        for (g in groups.ifEmpty { listOf(container) }) {
            if (lines.size >= MAX_LINES) break
            g.selectFirst(
                ".wprm-recipe-group-name",
            )?.text()?.let { clean(it) }?.takeIf { it.isNotEmpty() }?.let { lines += "${it.trimEnd(':')}:" }
            for (li in g.select("li.wprm-recipe-ingredient")) {
                if (lines.size >= MAX_LINES) break
                if (!seen.add(li)) continue

                fun part(cls: String) = li.selectFirst(".wprm-recipe-ingredient-$cls")?.text()?.trim()?.ifEmpty { null }
                // V.4: the recipe's own metric figure, from the site's unit switch, when the line has none: written
                // after the amount ("2 (560g) tomatoes"), where the parser reads it as the amount's alternative.
                val own = metric.getOrNull(index++)?.takeIf { (name, _) -> name == part("name")?.let { clean(it).lowercase() } }?.second
                val parts = listOfNotNull(part("amount"), part("unit"), own?.let { "($it)" }, part("name"))
                // A note is set apart from the name ("chicken, cut into chunks"), not glued on
                // ("chicken cut into chunks" would read as a "chicken cut").
                val notes =
                    part("notes")?.let {
                        when {
                            it.startsWith(",") -> it
                            it.startsWith("(") -> " $it"
                            else -> ", $it"
                        }
                    }
                val text = if (parts.isEmpty() && notes == null) li.text() else parts.joinToString(" ") + notes.orEmpty()
                clean(text).takeIf { it.isNotEmpty() }?.let { lines += it }
            }
        }
        return recipe(lines, Method.WPRM)
    }

    /**
     * V.4: WP Recipe Maker's own data for the recipe on the page (`window.wprm_recipes`): per ingredient, in
     * order, its name and the metric amount the site's "Metric" switch shows ("560 g" for "2 tomatoes"), or
     * null. Only an amount in g, kg, ml or l, and only for a line whose own amount has no metric figure in it
     * already. Untrusted like the rest of the page: capped and depth-checked as JSON-LD is, and matched to a
     * line by its name, never by position alone.
     */
    fun wprmMetric(doc: Document): List<Pair<String, String?>> {
        val script = doc.select("script").firstOrNull { "window.wprm_recipes" in it.data() }?.data() ?: return emptyList()
        val start = script.indexOf('{', script.indexOf("window.wprm_recipes")).takeIf { it >= 0 } ?: return emptyList()
        val body = jsonObjectAt(script, start) ?: return emptyList()
        if (body.length > MAX_BLOCK || depth(body) > MAX_DEPTH) return emptyList()
        val recipes = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
        val recipe = recipes.values.firstOrNull() as? JsonObject ?: return emptyList()
        val ingredients = recipe["ingredients"] as? JsonArray ?: return emptyList()
        return ingredients.mapNotNull { it as? JsonObject }.filter { str(it["type"]) != "group" }.take(MAX_LINES).map { ing ->
            val name = str(ing["name"])?.let { clean(it).lowercase() }.orEmpty()
            val own = "${str(ing["amount"]).orEmpty()} ${str(ing["unit"]).orEmpty()}"
            val converted = ((ing["converted"] as? JsonObject)?.get("2") as? JsonObject)
            val amount = str(converted?.get("amount"))?.trim().orEmpty()
            val unit = str(converted?.get("unit"))?.trim()?.lowercase().orEmpty()
            val ok = unit in METRIC_UNITS && amount.matches(PLAIN_NUMBER) && !OWN_METRIC.containsMatchIn(own)
            name to (if (ok) "$amount$unit" else null)
        }
    }

    /** The JSON object starting at [from] in [s], braces matched outside strings; null if it never closes. */
    private fun jsonObjectAt(
        s: String,
        from: Int,
    ): String? {
        var depth = 0
        var inString = false
        var i = from
        val end = minOf(s.length, from + MAX_BLOCK)
        while (i < end) {
            val c = s[i]
            if (inString) {
                if (c == '\\') {
                    i++
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> if (--depth == 0) return s.substring(from, i + 1)
                }
            }
            i++
        }
        return null
    }

    private fun tasty(doc: Document): ExtractedRecipe? {
        val container = doc.selectFirst(".tasty-recipes-ingredients") ?: return null
        val lines = ArrayList<String>()
        for (el in container.select("h3, h4, li")) {
            if (lines.size >= MAX_LINES) break
            if (el.tagName() == "li") {
                itemLine(el)?.let { lines += it }
            } else {
                clean(el.text()).takeIf { it.isNotEmpty() }?.let { lines += "${it.trimEnd(':')}:" }
            }
        }
        return recipe(lines, Method.TASTY)
    }

    /**
     * A list item's own line, without the lists inside it (their items are lines of their own, and were said twice). One
     * that only introduces such a list ("For the cake") is a "Header:" line.
     */
    private fun itemLine(li: Element): String? {
        val own = StringBuilder()
        var inner = false

        fun walk(e: Element) {
            for (n in e.childNodes()) {
                when {
                    n is TextNode -> own.append(n.wholeText)
                    n is Element && n.tagName() in LISTS -> inner = true
                    n is Element && (n.isBlock || n.tagName() == "br") -> {
                        own.append(' ')
                        walk(n)
                        own.append(' ')
                    }
                    n is Element -> walk(n)
                }
            }
        }
        walk(li)
        val t = clean(own.toString()).replace(TICK_BOX, "")
        return when {
            t.isEmpty() -> null
            inner && t.none { it.isDigit() } -> "${t.trimEnd(':')}:"
            else -> t
        }
    }

    /** What a page prints before each ingredient to tick it off. */
    private val TICK_BOX = Regex("""^[\s▢☐□◻▫•·●○]+""")

    // ---- 2. JSON-LD ------------------------------------------------------------------

    fun jsonLd(doc: Document): List<ExtractedRecipe> {
        val out = ArrayList<ExtractedRecipe>()
        for (s in doc.select("script[type=application/ld+json]")) {
            val raw = s.data()
            if (raw.length > MAX_BLOCK || depth(raw) > MAX_DEPTH) continue
            val el = runCatching { json.parseToJsonElement(sanitiseJson(raw)) }.getOrNull() ?: continue
            for (r in findRecipes(el, 0)) {
                if (out.size >= MAX_RECIPES) return out
                val lines = ingredientsOf(r)
                if (lines.isEmpty()) continue
                out +=
                    ExtractedRecipe(
                        title = str(r["name"])?.let { clean(it) }?.ifEmpty { null },
                        servings = servings(r["recipeYield"] ?: r["yield"]),
                        lines = lines.take(MAX_LINES),
                        method = Method.JSON_LD,
                        steps = ArrayList<String>().also { stepsOf(r["recipeInstructions"], 0, it) }.withoutEmptySections(),
                        image = imageOf(r["image"], 0),
                    )
            }
        }
        return out
    }

    private fun findRecipes(
        el: JsonElement,
        d: Int,
    ): List<JsonObject> {
        if (d > MAX_DEPTH) return emptyList()
        return when (el) {
            is JsonArray -> el.flatMap { findRecipes(it, d + 1) }
            is JsonObject -> {
                val type = el["@type"]
                val isRecipe =
                    when (type) {
                        is JsonPrimitive -> isRecipeType(type.contentOrNull)
                        is JsonArray -> type.any { isRecipeType((it as? JsonPrimitive)?.contentOrNull) }
                        else -> false
                    }
                if (isRecipe) {
                    listOf(el)
                } else {
                    listOfNotNull(el["@graph"], el["mainEntity"], el["itemListElement"], el["item"]).flatMap { findRecipes(it, d + 1) }
                }
            }
            else -> emptyList()
        }
    }

    /** "Recipe", "schema:Recipe" or a full schema.org IRI. */
    private fun isRecipeType(t: String?): Boolean = t != null && t.substringAfterLast('/').substringAfterLast(':') == "Recipe"

    /** `recipeIngredient`; where that says nothing (`[]` beside the key older pages use), the old `ingredients`. */
    private fun ingredientsOf(r: JsonObject): List<String> =
        listOfNotNull(r["recipeIngredient"], r["ingredients"]).firstNotNullOfOrNull { v -> linesOf(v).ifEmpty { null } }.orEmpty()

    private fun linesOf(v: JsonElement): List<String> {
        val flat = ArrayList<String>()

        fun walk(
            e: JsonElement,
            d: Int,
            all: Boolean = false,
        ) {
            if (flat.size >= MAX_LINES || d > MAX_DEPTH) return
            when (e) {
                // A list of one string may be every line in it; one of several is a line, whatever is in it.
                is JsonArray -> e.forEach { walk(it, d + 1, all = d == 0 && e.size == 1) }
                // One string holding every line: bounded like the array form, or a 512 KB
                // block of "\n" could queue hundreds of thousands of pieces for cleaning.
                is JsonPrimitive ->
                    e.contentOrNull?.let { s ->
                        // The same as a list in HTML. Only where it is all of them: in an array, "1 onion<br>(chopped)" is one.
                        val html = if (d == 0) unescaped(s) else ""
                        val lines =
                            if (PARTS_LINES.containsMatchIn(
                                    html,
                                )
                            ) {
                                blocksOf(fragment(html), MAX_LINES).asSequence()
                            } else if (d == 0 || all) {
                                s.splitToSequence('\n')
                            } else {
                                // And so is "1 1/2 cups\n plain flour": a break inside one of several is how it was typed.
                                sequenceOf(s)
                            }
                        flat += lines.take(MAX_LINES - flat.size)
                    }
                is JsonObject -> {
                    // A section ("For the sauce") holds its lines in itemListElement; its name is a
                    // "Header:" line (R8), as for WPRM and Tasty.
                    val items = e["itemListElement"]
                    if (items != null) {
                        str(e["name"])?.let { clean(it).trimEnd(':').trim() }?.takeIf { it.isNotEmpty() }?.let { flat += "$it:" }
                        walk(items, d + 1)
                    } else {
                        str(e["text"] ?: e["name"])?.let { flat += it }
                    }
                }
                else -> Unit
            }
        }
        walk(v, 0)
        return flat.take(MAX_LINES).map { clean(it) }.filter { it.isNotEmpty() }
    }

    /**
     * recipeYield: 4, "4", "4 servings", "Serves 4-6", ["4", "4 servings"], "12 muffins". Only what says how many it is
     * for: "1 loaf" or a "9x13 inch pan" read as "Serves 1" and "Serves 9" scaled every amount wrongly from there. Null
     * is asked about on the review.
     */
    fun servings(e: JsonElement?): Int? =
        when (e) {
            null, is JsonNull -> null
            is JsonPrimitive -> e.contentOrNull?.let { servingsIn(it) }
            is JsonArray -> {
                val said = e.flatMap { if (it is JsonArray) it else listOf(it) }.filter { it !is JsonNull }
                val (bare, words) = said.partition { bareNumber(yieldText(it).orEmpty()) != null }
                // ["1", "1 loaf"]: the words say what the number counts.
                val counted =
                    words.mapNotNull { yieldText(it) }.filter {
                            w ->
                        bare.any { b -> w.trim().startsWith(yieldText(b)!!.trim()) }
                    }
                words.firstNotNullOfOrNull { servings(it) } ?: bare.firstNotNullOfOrNull { servings(it) }.takeIf { counted.isEmpty() }
            }
            is JsonObject -> yieldText(e)?.let { servingsIn(it) }
        }

    /** Cleaned and cut short first: the patterns below are for a phrase, and take their time over a page of spaces. */
    private fun yieldText(e: JsonElement): String? =
        when (e) {
            is JsonPrimitive -> e.contentOrNull
            is JsonObject -> str(e["value"])?.let { v -> listOfNotNull(v, str(e["unitText"])).joinToString(" ") }
            else -> null
        }?.let { clean(it.take(MAX_LINE)).take(MAX_YIELD) }

    private fun servingsIn(s: String): Int? {
        val t = clean(s.take(MAX_LINE)).take(MAX_YIELD).lowercase()
        // "8 servings (1 cup each)", "makes 1 loaf, serves 10": whichever is said first.
        val said = listOfNotNull(SERVES_NUMBER.find(t), NUMBER_SERVED.find(t)).minByOrNull { it.range.first }
        // "Makes 12 (serves 6)": twelve of them, for six.
        COUNT_FOR.find(t)?.let { m -> m.groupValues[1].toIntOrNull()?.takeIf { it in 1..100 }?.let { return it } }
        val dozens = DOZENS.find(t)?.groupValues?.get(1)?.toIntOrNull()?.let { it * 12 }
        val n =
            bareNumber(t)
                ?: said?.groupValues?.get(1)?.toIntOrNull()
                ?: dozens
                // "12 muffins", "1 cake (12 slices)": pieces, one or so each. Not "2 loaves", nor "2 cups".
                ?: PIECES.findAll(t).firstOrNull { it.groupValues[2] !in NOT_PIECES }?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 1 }
        return n?.takeIf { it in 1..100 }
    }

    /** "4", "4.0", "4-6", "about 4", "Yield: 4", "4 (8 tacos)": the number and nothing it counts. */
    private fun bareNumber(s: String): Int? = BARE_NUMBER.find(s.trim().lowercase())?.groupValues?.get(1)?.toIntOrNull()

    private const val MAX_YIELD = 100
    private const val NUMBER = """(?<![\d.,/×x-])(\d{1,4})(?![\d/×x]|[.,]\d|-[a-z]|\s?(?:g|kg|ml|cm|oz|inch)\b)"""
    private const val NUMBER_WHOLE = """(\d{1,4})(?:\.0*)?(?![\d/×x]|[.,]\d)"""
    private const val TO_NUMBER = """(?:\s*(?:-|–|—|to|or|/)\s*\d+)?"""
    private const val ABOUT = """(?:(?:about|approx\.?|approximately|around|up to|at least|circa|ca\.?|~) ?)?"""

    /** "8 6-ounce servings", "16 (2-inch) squares": the size of one, between the number and what it counts. */
    private const val OF_A_SIZE = """(?:\([^)]*\) ?|\d+(?:\.\d+)?[- ]?(?:inch|in|cm|ounces?|oz|g|ml|cups?)\.? )?"""
    private const val EATERS =
        """(?:serv|feed|people|persons?|personnes?|person[ae]|portion|porzion|porci|racion|convive|guest|diner|adult|pax)"""
    private val BARE_NUMBER =
        Regex("""^(?:(?:recipe )?yields?|makes|quantity)? ?:? ?$ABOUT$NUMBER_WHOLE$TO_NUMBER ?(?:\([^)]*\)?)?;?$""")
    private val COUNT_FOR = Regex("""^(?:makes ?:? ?)?$ABOUT\d{1,4} ?\((?:serves|feeds) ?:? ?$ABOUT$NUMBER$TO_NUMBER\)""")
    private val SERVES_NUMBER = Regex("""\b$EATERS[a-z]*\b ?[:=–—-]? ?(?:a (?:family|crowd|party) of )?$ABOUT$NUMBER""")
    private const val NOT_SERVING_N = """(?!(?:serv(?:es?|ings?)|feed[a-z]*)\b ?:? ?$ABOUT\d)"""

    /** "4 main course servings"; not "1 cake to serve 8" or "2 pizzas serving 4", where the number served comes after. */
    private val NUMBER_SERVED =
        Regex("""$NUMBER$TO_NUMBER\+? ?$OF_A_SIZE(?:$EATERS|(?:[a-z-]+ ){1,2}$NOT_SERVING_N$EATERS)""")
    private val DOZENS = Regex("""$NUMBER$TO_NUMBER dozen\b""")
    private val PIECES = Regex("""$NUMBER$TO_NUMBER\+? $OF_A_SIZE(?:[a-z-]+ ){0,2}?([a-z]+s)\b""")

    /** Plurals that aren't a piece each: whole bakes to cut up, containers, and measures. */
    private val NOT_PIECES =
        setOf(
            "loaves", "cakes", "pies", "tarts", "quiches", "batches", "trays", "tins", "pans", "dishes", "jars", "bottles", "bowls",
            "layers",
            "dozens", "units", "cups", "litres", "liters", "pints", "quarts", "gallons", "ounces", "pounds", "lbs", "grams", "kilos", "mls",
            "inches", "tbsps", "tsps", "tablespoons", "teaspoons", "minutes", "mins", "hours", "hrs", "days", "calories", "kcals",
        )

    private fun str(e: JsonElement?): String? = (e as? JsonPrimitive)?.contentOrNull

    /** Nesting depth outside strings, in one pass. */
    fun depth(s: String): Int {
        var d = 0
        var max = 0
        var inStr = false
        var esc = false
        for (c in s) {
            if (inStr) {
                if (esc) {
                    esc = false
                } else if (c == '\\') {
                    esc = true
                } else if (c == '"') {
                    inStr = false
                }
                continue
            }
            when (c) {
                '"' -> inStr = true
                '[', '{' -> {
                    d++
                    if (d > max) max = d
                }
                ']', '}' -> d--
            }
        }
        return max
    }

    /** Lenient JSON: raw control characters inside strings (common in the wild) become spaces. */
    fun sanitiseJson(s: String): String {
        val sb = StringBuilder(s.length)
        var inStr = false
        var esc = false
        for (c in s) {
            if (inStr) {
                when {
                    esc -> esc = false
                    c == '\\' -> esc = true
                    c == '"' -> inStr = false
                    c < ' ' -> {
                        sb.append(' ')
                        continue
                    }
                }
            } else if (c == '"') {
                inStr = true
            }
            sb.append(c)
        }
        return sb.toString()
    }

    // ---- the recipe's photo -----------------------------------------------------------

    /** The image the page declares for [recipe] itself; the page's general share image when it declares none. */
    private fun pageImage(
        doc: Document,
        recipe: ExtractedRecipe?,
    ): String? {
        val candidates = ArrayList<String>()
        recipe?.image?.let { candidates += it }
        doc.select("[itemscope][itemtype~=(?i)schema.org/Recipe] [itemprop=image]").firstOrNull()?.let {
            candidates += it.attr("content").ifBlank { it.attr("src") }.ifBlank { it.attr("href") }
        }
        doc.selectFirst("meta[property=og:image]")?.attr("content")?.let { candidates += it }
        return candidates.firstNotNullOfOrNull { absolute(doc, it) }
    }

    /** schema.org `image`: a URL, an ImageObject (`url`/`contentUrl`), or a list of either. */
    private fun imageOf(
        e: JsonElement?,
        d: Int,
    ): String? =
        when {
            d > 3 || e == null -> null
            e is JsonPrimitive -> e.contentOrNull
            e is JsonArray -> e.firstNotNullOfOrNull { imageOf(it, d + 1) }
            e is JsonObject -> imageOf(e["url"] ?: e["contentUrl"], d + 1)
            else -> null
        }

    /** [url] made absolute against the page (a relative one needs the page's address), http(s) only. */
    private fun absolute(
        doc: Document,
        url: String,
    ): String? {
        // "lemon cake.jpg": browsers fetch it.
        val t = url.trim().replace(" ", "%20")
        if (t.isEmpty() || t.length > MAX_IMAGE_URL) return null
        // Read as the fetcher reads an address, which is as browsers do: java.net.URI refuses a "|" in the page's own
        // address, and the photo went with it. Anything but http(s) is no address to this.
        val base = doc.location().ifEmpty { null }
        val abs = (if (base == null) t.toHttpUrlOrNull() else base.toHttpUrlOrNull()?.resolve(t)) ?: return null
        // A page on https with an old http address for its photo: http is refused when it is fetched.
        val upgraded = doc.location().startsWith("https://") && !abs.isHttps && abs.port == HTTP_PORT
        return (if (upgraded) abs.newBuilder().scheme("https").build() else abs).toString()
    }

    private const val HTTP_PORT = 80

    // ---- 3. microdata, 4. heading, 5. page text ----------------------------------------

    private fun microdata(doc: Document): Pair<ExtractedRecipe, Element>? {
        val scope = doc.select("[itemscope][itemtype~=(?i)schema.org/Recipe]").firstOrNull() ?: return null
        val lines = scope.select("[itemprop=recipeIngredient], [itemprop=ingredients]").map { clean(it.text()) }.filter { it.isNotEmpty() }
        val title = scope.selectFirst("[itemprop=name]")?.text()?.let { clean(it) }
        val yieldText = scope.selectFirst("[itemprop=recipeYield]")?.let { it.attr("content").ifBlank { it.text() } }
        return recipe(lines, Method.MICRODATA)
            ?.copy(title = title, servings = yieldText?.let { servings(JsonPrimitive(it)) })
            ?.let { it to scope }
    }

    /**
     * The lists under an "Ingredients" heading, in the order of the page: all of them ("For the icing" is a list of its
     * own, under a heading of its own, kept as a "Header:" line), up to the method or a heading that ends the section.
     * None before the method: null, so the page's text is read instead of the steps as the ingredients.
     */
    private fun heading(doc: Document): ExtractedRecipe? {
        val all = doc.body()?.allElements ?: return null
        val at =
            all.indexOfFirst { el ->
                el.tagName() in HEADED &&
                    (if (levelOf(el) != null) startOf(el) else el.ownText().trim()).lowercase().let {
                        it.startsWith("ingredients") && it.length <= 40
                    }
            }
        if (at < 0) return null
        val level = levelOf(all[at])
        val lines = ArrayList<String>()
        var part: String? = null
        var inside = false // [part] is under a smaller heading than the ingredients' own: a part of them, whatever it is called.
        var beside: Element? = null // The list before, with nothing said since: this may be its second column.
        var i = at + all[at].allElements.size
        var looked = 0
        while (i < all.size && lines.size < MAX_LINES && looked++ < MAX_LOOKED) {
            val el = all[i]
            val tag = el.tagName()
            if (tag in ASIDE) {
                i += el.allElements.size
                continue
            }
            if (tag in LISTS) {
                val list = el.select("li").mapNotNull { itemLine(it) }
                if (list.isNotEmpty()) {
                    // The first is the ingredients whatever they look like; one after it has to look like more of them.
                    val within = inside && part?.lowercase()?.let { NOT_A_PART.containsMatchIn(it) } == false && methodAfter(all, i)
                    if (lines.isNotEmpty() && !looksLikeIngredients(el, list, part, beside, within)) break
                    part?.let { lines += "$it:" }
                    lines += list
                    beside = el
                }
                part = null
                i += el.allElements.size
                continue
            }
            val own = levelOf(el)
            val said = if (tag in HEADED) startOf(el) else clean(el.ownText().take(MAX_LINE))
            val t = said.takeIf { it.length <= MAX_HEADING }.orEmpty().trimEnd(':').trim()
            val lower = t.lowercase()
            val method = METHOD.matches(lower)
            if (method && (lines.isNotEmpty() || !onTheWay(el, lower))) break
            if (said.isNotEmpty()) beside = null
            if (tag in HEADED) {
                // Before any list these are a line about the recipe ("Preparation: 10 mins", "Notes"), after one its end.
                if (lines.isNotEmpty() && METHOD_FROM_HERE.containsMatchIn(said.lowercase())) break
                if ((lines.isNotEmpty() || own != null) && AFTER_INGREDIENTS.containsMatchIn(lower)) break
                val forPart = namesAPart(lower)
                // Under a heading only in bold, the page's own sections are the big ones.
                if (own != null && own <= (level ?: BIG_HEADING) && !forPart && !anotherPart(all, i, lower, first = lines.isEmpty())) break
                if (t.isNotEmpty() && !method && (own != null || forPart || said.endsWith(":"))) {
                    part = t
                    inside = own != null && level != null && own > level
                }
            }
            i++
        }
        return recipe(lines, Method.HEADING)
    }

    /**
     * Whether the heading at [at] is of a part of the recipe by what is under it, whatever it is called ("Buttercream",
     * "Raita"): a list of mostly amounts, straight after it, with the method still to come.
     */
    private fun anotherPart(
        all: List<Element>,
        at: Int,
        lower: String,
        first: Boolean,
    ): Boolean {
        // Over the only list there is ("For 4 people"), it is these ingredients'.
        if (!first && anotherList(lower)) return false
        // A second recipe's own heading; "Ingredients for the salad" is this one's.
        if (NOT_A_PART.containsMatchIn(lower) || lower.startsWith("ingredients") && " for " !in lower) return false
        var i = at + all[at].allElements.size
        while (i < minOf(all.size, at + MAX_LOOKED)) {
            val el = all[i]
            if (el.tagName() in LISTS) {
                val list = el.select("li").mapNotNull { itemLine(it) }
                return list.isNotEmpty() && !mostlyLinks(el, list) && mostlyAmounts(list) && methodAfter(all, i)
            }
            if (levelOf(el) != null) return false
            i += if (el.tagName() in ASIDE) el.allElements.size else 1
        }
        return false
    }

    /** Whether this recipe's method is still to come after [at]: before any other recipe's ingredients. */
    private fun methodAfter(
        all: List<Element>,
        at: Int,
    ): Boolean {
        var i = at + all[at].allElements.size
        while (i < minOf(all.size, at + MAX_LOOKED)) {
            val el = all[i]
            if (el.tagName() in HEADED) {
                val t = startOf(el).trimEnd(':').trim().lowercase()
                if (METHOD.matches(t) && !onTheWay(el, t) || METHOD_FROM_HERE.containsMatchIn(t)) return true
                if (levelOf(el) != null && t.startsWith("ingredients") && " for " !in t) return false
            }
            i += if (el.tagName() in ASIDE) el.allElements.size else 1
        }
        return false
    }

    /** The first words of [el], without reading all of it. */
    private fun startOf(el: Element): String {
        val sb = StringBuilder()
        el.filter { node, _ ->
            if (node is TextNode) {
                sb.append(node.wholeText.take(MAX_LINE))
            } else if (node.nodeName() == "br") {
                sb.append(' ')
            }
            if (sb.length > MAX_LINE) NodeFilter.FilterResult.STOP else NodeFilter.FilterResult.CONTINUE
        }
        return clean(sb.toString())
    }

    /** The method's name before any ingredient: a link to it ("Jump to the method"), or "**Preparation:** 10 mins". */
    private fun onTheWay(
        el: Element,
        lower: String,
    ): Boolean = el.tagName() == "a" || el.selectFirst("a") != null || lower == "preparation" && !isALine(el)

    /** Whether [el] has its line to itself: a block, or bold or linked words with nothing before or after them on theirs. */
    private fun isALine(el: Element): Boolean {
        var at = el
        while (!at.isBlock) {
            if (!atTheEdge(at) { it.previousSibling() } || !atTheEdge(at) { it.nextSibling() }) return false
            at = at.parent() ?: return true
        }
        return true
    }

    private fun atTheEdge(
        el: Element,
        step: (Node) -> Node?,
    ): Boolean {
        var n = step(el)
        while (n != null) {
            if (n is TextNode && !n.isBlank) return false
            if (n is Element && (n.isBlock || n.tagName() == "br")) return true
            if (n is Element && n.hasText()) return false
            n = step(n)
        }
        return true
    }

    private fun levelOf(el: Element): Int? =
        el.tagName().takeIf { it.length == 2 && it[0] == 'h' && it[1] in '1'..'6' }?.let { it[1] - '0' }

    /**
     * Another list under the ingredients: mostly amounts, named for a [part] of the recipe, or straight after the one before
     * ([beside], null when something is said between them) and either laid out as it is or with an amount in it: a second
     * column, not tags or buttons; or [within] the ingredients' own section. Not steps, which are numbered, nor links to other recipes.
     */
    private fun looksLikeIngredients(
        el: Element,
        list: List<String>,
        part: String?,
        beside: Element?,
        within: Boolean,
    ): Boolean {
        val named = part?.lowercase()?.let { namesAPart(it) } == true
        if (mostlyLinks(el, list) && !named) return false
        if (part?.lowercase()?.let { anotherList(it) } == true) return false
        val amounts = amountsIn(list)
        if (amounts * 2 >= list.size) return true
        if (list.all { NO_AMOUNT.containsMatchIn(it) }) return false
        if (el.tagName() == "ol" || part?.lowercase()?.let { NOT_A_PART.containsMatchIn(it) } == true) return false
        return named || within || beside != null && (amounts > 0 || laidOutAs(el) == laidOutAs(beside))
    }

    /** The whole line is the link: not "2 <a>onions</a>". */
    private fun mostlyLinks(
        el: Element,
        list: List<String>,
    ): Boolean =
        el.select("li").count { li -> li.selectFirst("a")?.let { it.text().length * 10 >= li.text().length * 9 } == true } * 2 >= list.size

    private fun amountsIn(list: List<String>): Int =
        list.count { (it.first().isDigit() || it.first() in "½⅓⅔¼¾⅛⅜⅝⅞") && !NO_AMOUNT.containsMatchIn(it) }

    private fun mostlyAmounts(list: List<String>): Boolean = amountsIn(list) * 2 >= list.size

    private fun laidOutAs(el: Element) = listOf(el.tagName(), el.className(), el.parent()?.tagName(), el.parent()?.className())

    /** "10 mins prep", "200 kcal", "12g fat", "5 stars", "2024 (12)": a number, but nothing to buy. */
    private val NO_AMOUNT =
        Regex(
            """^[\d.,½¼¾ -]+(?:(?:mins?|minutes?|hours?|hrs?|k?cal|calories|kj|stars?(?! anise)|%)(?![a-z])|""" +
                """g (?:of )?(?:saturated |total )?(?:fat|protein|carb(?:ohydrate)?s?|fib(?:re|er)|sugars|saturates)$)|""" +
                """^(?:19|20)\d\d(?: ?\(\d+\))?$""",
            RegexOption.IGNORE_CASE,
        )

    /** "for the icing", "to serve", "sauce chasseur", "garnish": a part of this recipe, not the next thing on the page. */
    private fun namesAPart(heading: String): Boolean {
        // "For the sauce (see note 2)"
        val h = heading.replace(IN_BRACKETS, "").trim()
        return h.length in 1..MAX_HEADING && !NOT_A_PART.containsMatchIn(h) && !anotherList(h) &&
            (FOR_A_PART.containsMatchIn(h) || (h.count { it == ' ' } < 4 && PART.containsMatchIn(h)))
    }

    private val IN_BRACKETS = Regex("""\([^)]*\)""")

    private val FOR_A_PART = Regex("""^for (?!more\b|\d)|^to (?:serve|garnish|finish|decorate|top|assemble)\b""")
    private val PART =
        Regex(
            """\b(?:sauce|dressing|marinade|rub|icing|frosting|glaze|drizzle|filling|stuffing|toppings?|garnish|crust|""" +
                """pastry|dough|batter|base|crumble|syrup|salsa|sponge|starter|poolish|optional|extras)\b""",
        )

    /** "Make the dough", "More sauce recipes", "Which sauce goes best?", "Pizza dough tips". */
    private val NOT_A_PART =
        Regex(
            """^(?:variations?|swaps?|alternatives?|allergens?|allergies|dietary|tools|utensils|share)\b|""" +
                """^(?:mak|prepar|mix|cook|bak|assembl|roll|knead|shap|stor|freez|serv)(?:e|es|ing|ling|ping)?\b|""" +
                """^(?:more|other|which|what|why|how|when|can|about|nutrition|you may|you might|related|similar)\b|""" +
                """\b(?:recipes?|tips?|notes?|ideas|substitut\w*|storage|faqs?|step \d+)\b|\?$""",
        )

    /**
     * "Special equipment", "Per serving", "In cups", "For 8": a list of its own, amounts and all, and none of the shopping.
     * Not "Filling (metric)", nor "For the icing you will need", which are parts of the recipe all the same.
     */
    private fun anotherList(heading: String): Boolean {
        val h = heading.replace(IN_BRACKETS, "").trim()
        if (EQUIPMENT.containsMatchIn(h)) return true
        return ANOTHER_LIST.containsMatchIn(h) && !FOR_A_PART.containsMatchIn(h) && !PART.containsMatchIn(h)
    }

    private val EQUIPMENT = Regex("""\bequipment\b""")
    private val ANOTHER_LIST =
        Regex(
            """^(?:contains|tags?|keywords?|categor(?:y|ies)|comments?|reviews?|ratings?|cuisine|diets?|per|cost)\b|""" +
                """^you(?:['’]ll| will)?(?: also)? need\b|\b(?:reviews|comments|per (?:serving|portion|person))$|""" +
                """\b(?:version|measure(?:ment)?s|conversions?|imperial|metric|us (?:cups|customary))\b|""" +
                """^(?:in )?(?:cups|grams|ounces)$|""" +
                """^(?:ingredients )?(?:for|serves|makes) \d+(?: ?(?:-|–|to) ?\d+)?(?: (?:people|persons?|servings?|portions?|adults))?$""",
        )

    private const val MAX_LOOKED = 600
    private const val MAX_BLOCKS = 3000
    private val CELLS = setOf("td", "th")
    private val ROWS = setOf("li", "tr")

    private const val MAX_IN_A_ROW = 40

    /** "200g", "1 ½ tbsp", "2", "2-3 x 400g tins", or "g" by itself: so much, and of what is not said. */
    private fun isJustAnAmount(block: String): Boolean = block.length <= MAX_AMOUNT && JUST_AN_AMOUNT.matches(block)

    private const val MAX_AMOUNT = 30
    private val JUST_AN_AMOUNT =
        Regex(
            """(?:about |approx\.? )?[\d½⅓⅔¼¾⅛⅜⅝⅞.,/ x×–-]*""" +
                """(?:(?:g|kg|ml|cl|l|oz|lbs?|cups?|tbsps?|tsps?|tablespoons?|teaspoons?|grams?|ounces?|pounds?|litres?|pints?|""" +
                """tins?|cans?|packs?|cloves?|bunch(?:es)?|handfuls?|pinch(?:es)?)\b\.? ?)*""",
            RegexOption.IGNORE_CASE,
        )
    private const val MAX_HEADING = 60
    private const val BIG_HEADING = 3
    private val LISTS = setOf("ul", "ol")
    private val HEADED = setOf("h1", "h2", "h3", "h4", "h5", "h6", "strong", "b", "p")
    private val ASIDE = setOf("nav", "aside", "footer", "script", "style", "noscript")

    /** A heading, or a line of its own, that the method starts at. */
    private val METHOD =
        Regex(
            """(?:the |cooking )?(?:method|directions?|instructions?|preparation|steps?|process)(?: steps?| instructions?)?|""" +
                """how to (?:make|cook|prepare)\b.*|step[- ]by[- ]step\b.*""",
        )

    /** "Method: mix the flour…" in one paragraph, however long. */
    private val METHOD_FROM_HERE = Regex("""^(?:method|directions?|instructions?|preparation) ?:""")

    /** What else the ingredients end at: the notes, the nutrition. */
    private val AFTER_INGREDIENTS =
        Regex(
            """^nutrition|^(?:the |recipe |cook'?s )?(?:equipment|notes?|tips?)""" +
                """(?: (?:notes?|tips?))?$""",
        )

    private fun pageText(doc: Document): String? {
        // Not forms: a page can wrap its ingredients in one, to tick them off or change the servings.
        doc.select("script, style, noscript, nav, footer, header, aside").remove()
        // Every block, not only paragraphs and lists: old pages part their ingredients with <br>, or keep them in a table.
        // Whole ones: a paragraph can hold them all.
        val text =
            doc.body()?.let { blocksOf(it, MAX_BLOCKS, rows = true) }.orEmpty()
                .map { tidy(it) }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
        // "Loading…", or the cookie notice alone: a page that says no amount and next to nothing has no recipe to ask about.
        if (text.length < MIN_PAGE_TEXT && !AN_AMOUNT.containsMatchIn(text)) return null
        return text.take(MAX_PAGE_TEXT).ifBlank { null }
    }

    private const val MIN_PAGE_TEXT = 300
    private val AN_AMOUNT = Regex("""[\d½⅓⅔¼¾⅛⅜⅝⅞]|\b(?:a|an|one|two|three|four|five|six|half) \p{L}+ of\b""", RegexOption.IGNORE_CASE)

    private fun recipe(
        lines: List<String>,
        method: Method,
    ): ExtractedRecipe? =
        // A card's own title is no part of the recipe.
        lines.filter { it.isNotEmpty() }.dropWhile { it.equals("Ingredients:", ignoreCase = true) }.take(MAX_LINES).takeIf {
                ls ->
            ls.any { !it.endsWith(":") }
        }?.let {
            ExtractedRecipe(null, null, it, method)
        }

    // ---- the method ----------------------------------------------------------------------

    /**
     * JSON-LD `recipeInstructions` in the shapes sites use: one string (steps on lines), a list of strings, a list of
     * `HowToStep` (`text`, else `name`), `HowToSection` (`name`, with its steps in `itemListElement`), a step broken
     * into `HowToDirection`s, and a `ListItem` that holds its step in `item`.
     */
    private fun stepsOf(
        e: JsonElement?,
        d: Int,
        out: MutableList<String>,
    ) {
        if (e == null || d > MAX_STEP_DEPTH || out.size >= MAX_STEPS) return
        when (e) {
            is JsonPrimitive -> e.contentOrNull?.let { text -> addSteps(text, out) }
            is JsonArray -> for (x in e) stepsOf(x, d + 1, out)
            is JsonObject -> {
                val before = out.size
                val isStep = str(e["@type"]).orEmpty().endsWith("HowToStep")
                val inner = e["itemListElement"] ?: e["item"]?.takeIf { it is JsonObject || it is JsonArray }
                if (inner != null) {
                    // A step's own name is its first words, or "Step 1"; a section's says which part this is.
                    val name = if (isStep) "" else str(e["name"])?.let { cleanStep(it) }.orEmpty()
                    if (name.isNotEmpty()) out += "${name.trimEnd(':')}:"
                    val started = out.size
                    stepsOf(inner, d + 1, out)
                    if (out.size > started) return
                    while (out.size > before) out.removeAt(out.lastIndex)
                }
                // An empty section's name is no step.
                (str(e["text"]) ?: str(e["name"]).takeIf { inner == null || isStep })?.let { addSteps(it, out) }
            }
        }
    }

    /** Headings with nothing under them ("Sauce:" and then the next one) say nothing. */
    private fun List<String>.withoutEmptySections(): List<String> =
        filterIndexed {
                i,
                s,
            ->
            !s.endsWith(":") || s.length > MAX_HEADING || getOrNull(i + 1)?.let { !it.endsWith(":") || it.length > MAX_HEADING } == true
        }

    /** HTML that was escaped once more on its way into the JSON. */
    private fun unescaped(text: String) = if ('<' !in text && "&lt;" in text) Parser.unescapeEntities(text, false) else text

    private fun fragment(html: String): Element = Jsoup.parseBodyFragment(html).body()

    private val PARTS_LINES = Regex("""<(?:li|br|p|div|tr)\b""", RegexOption.IGNORE_CASE)

    /** One string may hold several steps: on lines, or as HTML. */
    private fun addSteps(
        text: String,
        out: MutableList<String>,
    ) {
        val html = unescaped(text)
        val parts = if ('<' in html) blocksOf(fragment(html)) else html.split('\n')
        for (p in parts) {
            if (out.size >= MAX_STEPS) return
            cleanStep(p).takeIf { it.isNotEmpty() }?.let { out += it }
        }
    }

    /**
     * The text of [root] a block at a time: paragraphs, list items and what `<br>` parts, each once however they are
     * nested, and text loose between them too. A heading is a "Heading:" line. With [rows], an amount that is a block of
     * its own in a list item or a table row ("200g" over "flour") is on one line with what it is an amount of.
     */
    private fun blocksOf(
        root: Element,
        max: Int = MAX_STEPS,
        rows: Boolean = false,
    ): List<String> {
        val out = ArrayList<String>()
        val now = StringBuilder()

        /** The blocks of a row since [from]: amounts each with its own name, where the row says which that is. */
        fun joined(from: Int) {
            if (out.size - from !in 2..MAX_IN_A_ROW) return
            val row = out.subList(from, out.size)
            val amounts = row.map(::isJustAnAmount)
            if (true !in amounts || false !in amounts) return
            val lines =
                if (amounts.count { !it } == 1) {
                    // "200g" over "flour", or "flour" over "200g".
                    listOf(row.joinToString(" "))
                } else if (amounts.first() && !amounts.last()) {
                    // "200g", "flour", "sifted", or two of them side by side: each amount comes before what it is of.
                    val lines = ArrayList<String>()
                    var before = ""
                    for ((i, block) in row.withIndex()) {
                        before += block
                        if (amounts[i]) {
                            before += " "
                        } else {
                            lines += before
                            before = ""
                        }
                    }
                    lines
                } else {
                    return
                }
            row.clear()
            out += lines
        }

        fun end(heading: Boolean = false) {
            val t = now.toString().trim()
            now.clear()
            if (t.isNotEmpty()) out += if (heading) "${t.trimEnd(':')}:" else t
        }

        fun walk(e: Element) {
            if (out.size >= max) return
            for (n in e.childNodes()) {
                if (n is TextNode) {
                    now.append(n.text())
                } else if (n is Element) {
                    if (n.tagName() == "br") {
                        end()
                    } else if (n.tagName() in CELLS) {
                        // "200g" and "flour" side by side are one line.
                        walk(n)
                        now.append(' ')
                    } else if (n.isBlock) {
                        end()
                        val from = out.size
                        walk(n)
                        end(heading = levelOf(n) != null)
                        if (rows && n.tagName() in ROWS) joined(from)
                    } else {
                        walk(n)
                    }
                }
            }
        }
        walk(root)
        end()
        return out
    }

    /** Steps from the recipe plugins' own markup, then microdata, when the page's JSON-LD gave none: [card]'s own. */
    private fun markupSteps(card: Element): List<String> {
        val out = ArrayList<String>()
        val found =
            listOf(
                ".wprm-recipe-instruction-group-name, .wprm-recipe-instruction-text",
                ".tasty-recipes-instructions",
                "[itemprop=recipeInstructions]",
            )
                .firstNotNullOfOrNull { css -> card.select(css).takeIf { it.isNotEmpty() } } ?: return out
        var last: Element? = null
        for (el in found) {
            if (out.size >= MAX_STEPS) break
            // Inside the one before it: its text is there already.
            if (last != null && el.parents().any { it === last }) continue
            last = el
            if (el.hasClass("wprm-recipe-instruction-group-name")) {
                cleanStep(el.text()).takeIf { it.isNotEmpty() }?.let { out += "${it.trimEnd(':')}:" }
            } else if (el.hasClass("wprm-recipe-instruction-text")) {
                cleanStep(el.text()).takeIf { it.isNotEmpty() }?.let { out += it }
            } else {
                blocksOf(el).map { cleanStep(it) }.filter { it.isNotEmpty() }.take(MAX_STEPS - out.size).let { out += it }
            }
        }
        return out.withoutEmptySections()
    }

    /** As [clean], with a step's length: at most [MAX_STEP] characters. */
    private fun cleanStep(s: String): String = tidy(s).take(MAX_STEP)

    /** HTML tags and entities (double-encoded too) out; whitespace collapsed; at most 500 characters. */
    fun clean(s: String): String = tidy(s).take(MAX_LINE)

    private fun tidy(s: String): String {
        var t = s
        repeat(2) {
            if (t.contains('<') || t.contains('&')) t = Jsoup.parseBodyFragment(t).text()
        }
        if (t.contains('&')) t = Parser.unescapeEntities(t, false)
        // "but&shy;ter" is butter: after the entities, so one written as an entity goes too.
        t = Unseen.without(t)
        val sb = StringBuilder()
        var space = false
        for (c in t) {
            if (c.isWhitespace() || c == ' ') {
                space = sb.isNotEmpty()
            } else {
                if (space) sb.append(' ')
                space = false
                sb.append(c)
            }
        }
        return sb.toString()
    }
}
