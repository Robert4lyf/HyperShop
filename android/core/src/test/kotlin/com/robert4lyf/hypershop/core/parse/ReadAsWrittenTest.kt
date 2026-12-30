package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.merge.ApplyResult
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.merge.Merger
import com.robert4lyf.hypershop.core.merge.ShoppingList
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll

/** Lines that were read, or shown, as something else: found by the second bug hunt ([hunt-10]). */
class ReadAsWrittenTest {
    private val merger = Merger()

    private fun list(vararg lines: String): String {
        val parsed = RuleParser().parseLines(lines.toList())
        val inc = merger.incoming(1, 4, 4, UnitLocale.UK, parsed.mapIndexed { i, l -> (i + 1L) to l })
        val l = (merger.apply(ShoppingList(), merger.preview(ShoppingList(), inc, emptyMap()), now = 1) as ApplyResult.Applied).list
        return l.liveItems.joinToString(" | ") { i ->
            Display.row(l, i, i.catalogId?.let { CatalogLoader.default.byId[it] }).main
        }
    }

    private fun check(vararg c: Pair<String, List<String>>) =
        assertAll(c.map { (want, lines) -> { assertEquals(want, list(*lines.toTypedArray()), lines.toString()) } })

    @Test
    fun packsOfTheUsualSize() =
        check(
            "1 bag potatoes" to listOf("1 x 2kg bag potatoes"),
            "1 bag potatoes" to listOf("1 bag potatoes"),
            // What it holds, in brackets before the name.
            "200g spinach" to listOf("1 bag (200g) spinach"),
            "2 passata" to listOf("2 cartons (500g) passata"),
            "1 bottle red wine" to listOf("1 bottle (750ml) red wine"),
            "2 leaves" to listOf("2 leaves (optional)"),
            "2 punnets cherry tomatoes" to listOf("2 x 300g punnets cherry tomatoes"),
            "2 punnets cherry tomatoes" to listOf("1 x 300g punnet cherry tomatoes", "200g cherry tomatoes"),
        )

    @Test
    fun presenceKeepsItsCount() =
        check(
            "2 bottles red wine" to listOf("2 x 75cl bottles red wine"),
            "2 bottles red wine" to listOf("1.5 litres red wine"),
            "2 bottles soy sauce" to listOf("2 x 150ml bottles soy sauce"),
            "2 packs coriander" to listOf("60g coriander"),
            "3 packs coriander" to listOf("60g coriander", "1 bunch coriander"),
        )

    @Test
    fun orAndBeforeAPrepWord() =
        assertAll(
            listOf(
                "2 tbsp olive oil or melted butter",
                "500g chicken or diced turkey",
                "Rice or mashed potato, for serving",
                "Salt and crushed black pepper",
                "a handful of parsley and chopped mint",
                "1 onion or 2 chopped shallots",
                "2 tbsp olive oil or 25g melted butter",
                "200g ham or 2 cooked chicken breasts",
                "1 onion and 1 chopped carrot",
                "1 onion and 2 crushed garlic cloves",
            ).map {
                {
                    val p = RuleParser().parse(it)
                    assertNotNull(Uncertainty.reason(p), "$it -> ${p.name} (${p.note})")
                }
            },
        )

    @Test
    fun severalOnOneLine() =
        assertAll(
            listOf(
                "1 tsp each dried oregano, basil and thyme",
                "100g each carrots, celery and onion",
                "1 onion, 2 carrots and 2 celery sticks, chopped",
                "100g plain flour, 50g butter, 1 egg",
            ).map {
                {
                    val p = RuleParser().parse(it)
                    assertNotNull(Uncertainty.reason(p), "$it -> ${p.name} (${p.note})")
                }
            },
        )

    @Test
    fun wordsAndSigns() =
        check(
            "2 tins chopped tomatoes" to listOf("2 × 400g tins chopped tomatoes"),
            "1 lemon" to listOf("juice ½ lemon"),
            "1 lemon" to listOf("zest and juice 1 lemon"),
        )

    @Test
    fun catalogueNames() =
        check(
            "2 green chillies" to listOf("2 green chillies"),
            "400g smoked haddock" to listOf("400g smoked haddock"),
            "50g flaked almonds" to listOf("50g flaked almonds"),
            "50g flaked almonds" to listOf("½ cup sliced almonds"),
            "4 cooking apples" to listOf("4 cooking apples"),
        )

    /** The first thing is what is bought; what follows the comma is said of it. */
    @Test
    fun whatIsSaidOfOneThingIsNotAnother() =
        assertAll(
            listOf(
                "2 lemons, 1 juiced",
                "1 lemon, 1 zested and 1 juiced",
                "4 eggs, 2 separated",
                "100g butter, 50g melted",
                "1 onion, chopped",
                "2 tomatoes, each cut into 8",
                "200g plain flour, plus 50g for dusting",
            ).map { { assertNull(Uncertainty.reason(RuleParser().parse(it)), it) } },
        )

    @Test
    fun theFirstOfTwoIsKept() =
        assertAll(
            listOf(
                "2 tbsp olive oil or melted butter" to "olive oil",
                "500g chicken or diced turkey" to "chicken",
                "Rice or mashed potato, for serving" to "rice",
            ).map { (line, name) -> { assertEquals(name, RuleParser().parse(line).name, line) } },
        )

    @Test
    fun aLengthInTwoMeasuresIsOnePiece() {
        val p = RuleParser().parse("5cm/2in piece ginger, grated")
        assertEquals(Triple(Rational.ONE, null, "ginger"), Triple(p.quantity, p.checkReason, p.name.removePrefix("piece ").trim()))
    }

    /** "1 bag apples" with Claude's unit for a word that is none of the app's: its row would say "1 apple", so it is asked about. */
    @Test
    fun aContainerThatCannotBeCountedIsAskedAbout() {
        fun claude(
            raw: String,
            name: String,
        ) = ClaudeAlignment().align(ParsedIngredient(raw, name, Rational.ONE, null, "1", QtyUnit.OTHER))
        assertNotNull(claude("1 bag apples", "apples").checkReason)
        assertNull(claude("1 bag potatoes", "potatoes").checkReason)
        assertNull(claude("1 pot basil", "basil").checkReason)
    }

    @Test
    fun moreContainers() =
        check(
            "12 eggs" to listOf("2 boxes eggs"),
            "1 bunch coriander" to listOf("1 bunch coriander"),
            "2 bottles red wine" to listOf("1 bottle red wine", "300ml red wine"),
        )

    /** A bare number typed over a line's: so many of the same tins, whatever the line says all of its own weigh. */
    @Test
    fun anotherNumberOfTheSameTins() =
        assertAll(
            listOf(
                Triple("2 tins chopped tomatoes (800g)", 4L, "4 tins chopped tomatoes"),
                Triple("2 tins chopped tomatoes (800g)", 1L, "1 tin chopped tomatoes"),
                Triple("3 tins chopped tomatoes (1.2kg)", 2L, "2 tins chopped tomatoes"),
                Triple("2-3 tins chopped tomatoes (1.2kg)", 5L, "5 tins chopped tomatoes"),
                Triple("two tins chopped tomatoes (800g)", 4L, "4 tins chopped tomatoes"),
                Triple("2 jars passata (1.4kg)", 1L, list("1 jar passata (700g)")),
                Triple("1 tin chopped tomatoes (400g)", 4L, "4 tins chopped tomatoes"),
                Triple("2 (400g) tins chopped tomatoes", 4L, "4 tins chopped tomatoes"),
                Triple("2 x 400g tins chopped tomatoes", 4L, "4 tins chopped tomatoes"),
                Triple("1 x 800g tin chopped tomatoes", 2L, "4 tins chopped tomatoes"),
            ).map { (line, n, want) ->
                {
                    val p = RuleParser().parse(line).copy(quantity = Rational.of(n), quantityMax = null, altQuantity = null, altUnit = null)
                    val inc = merger.incoming(1, 4, 4, UnitLocale.UK, listOf(1L to p))
                    val l =
                        (merger.apply(ShoppingList(), merger.preview(ShoppingList(), inc, emptyMap()), now = 1) as ApplyResult.Applied).list
                    val i = l.liveItems.single()
                    assertEquals(want, Display.row(l, i, CatalogLoader.default.byId[i.catalogId]).main, "$line, $n typed")
                }
            },
        )

    /** The first of the two is the one bought. */
    @Test
    fun orWithAnAmountOfItsOwn() =
        check(
            "1 onion" to listOf("1 onion or 2 chopped shallots"),
            "200g ham" to listOf("200g ham or 2 cooked chicken breasts"),
        )

    /** Spoons of what is in a bottle come out of the one bought; another recipe's glass of wine may not. */
    @Test
    fun aSpoonOnTopOfABottleIsNotASecondOne() =
        check(
            "1 bottle vanilla extract" to listOf("1 bottle vanilla extract", "1 tsp vanilla extract"),
            "1 bottle soy sauce" to listOf("1 bottle soy sauce", "3 tbsp soy sauce"),
            "2 bottles soy sauce" to listOf("2 bottles soy sauce", "1 tbsp soy sauce"),
            "2 bottles fish sauce" to listOf("2 bottles fish sauce"),
            "2 bottles red wine" to listOf("1 bottle red wine", "200ml red wine"),
            "soy sauce" to listOf("2 splashes soy sauce"),
            // No size known: as many as were asked for.
            "1 bottle vodka" to listOf("1 bottle vodka", "60ml vodka"),
            "2 bottles vodka" to listOf("2 bottles vodka", "100ml vodka"),
            "2 lemons" to listOf("2 lemon juice"),
            // A little of a big one; and measures, not bottles.
            "1 bottle tomato ketchup" to listOf("1 bottle tomato ketchup", "60ml tomato ketchup"),
            "1 bottle vodka" to listOf("2 x 25ml vodka"),
            "1 bottle red wine" to listOf("2 x 125ml red wine"),
            "2 bottles red wine" to listOf("2 x 75cl bottles red wine"),
        )

    @Test
    fun lemonsHoweverTheyAreSaid() =
        check(
            "1 lemon" to listOf("8 lemon wedges, to serve"),
            "2 lemons" to listOf("12 lemon wedges"),
            "1 lemon" to listOf("1 lemon, cut into 8 wedges"),
            "8 lemons" to listOf("1kg lemons"),
            "4 lemons" to listOf("500g unwaxed lemons (about 4)"),
            "1 lemon" to listOf("40g lemon juice"),
            "3 lemons" to listOf("1 unwaxed lemon", "2 lemons"),
            "3 limes" to listOf("Juice of 2–3 limes"),
            "2 lemons" to listOf("juice of 1-2 lemons"),
            "2 lemons" to listOf("juice of 1 to 2 lemons"),
            "2 lemons" to listOf("juice of 1 1/2 lemons"),
            "2 lemons" to listOf("zest of 2 lemons, juice of 1"),
            "2 lemons" to listOf("juice of 2 lemons - about 6 tbsp"),
            "1 lemon" to listOf("zest of 1 lemon and juice of ½"),
        )

    @Test
    fun wordsBeforeTheNameAreNotIt() =
        check(
            "1 butternut squash" to listOf("500g peeled, diced butternut squash"),
            "200g prawns" to listOf("200g cooked, peeled prawns"),
            "250g frozen spinach" to listOf("150g frozen, chopped spinach", "100g frozen spinach"),
            "1 red chilli" to listOf("1 long, red chilli"),
            "500ml chicken stock" to listOf("500ml hot chicken or vegetable stock"),
            "200g red lentils" to listOf("200g dried red or green lentils"),
            "500g strong white bread flour" to listOf("500g strong white or wholemeal bread flour"),
            "4 chicken breasts" to listOf("4 skinless, boneless chicken breasts"),
            "1 pack thyme" to listOf("a couple of sprigs of thyme"),
            "1 pack mint" to listOf("mint sprigs, to serve"),
            "spinach" to listOf("a couple of handfuls of spinach"),
            "200g spinach" to listOf("150g-200g spinach"),
            "500g pork mince" to listOf("500g - 1lb pork mince"),
            "1 tin chopped tomatoes" to listOf("1 tin - 400g chopped tomatoes"),
        )

    /** [hunt-23] How warm it is is not what it is; and a name the catalogue has with "in" or "for" in it is read whole. */
    @Test
    fun warmthAndNamesWithInOrFor() {
        check(
            "600ml vegetable stock" to listOf("600ml hot vegetable stock"),
            "500ml chicken stock" to listOf("500ml boiling chicken stock"),
            "1 bottle milk" to listOf("300ml lukewarm milk"),
            "1 bottle milk" to listOf("300ml hot milk"),
            "1 lemon" to listOf("juice of ½ a lemon"),
            "1 orange" to listOf("zest of ½ an orange"),
        )
        val water = RuleParser().parse("300ml lukewarm water")
        assertEquals("water", merger.catalogEntry(water.name)?.id)
        assertEquals("water", merger.catalogEntry(RuleParser().parse("200ml tepid water").name)?.id)
        // What is a name stays one.
        for (name in listOf("hot sauce", "hot smoked paprika", "hot chilli powder", "hot dog buns", "hot paprika")) {
            assertEquals(name, RuleParser().parse("2 tbsp $name").name, name)
        }
        assertEquals("peas_fresh", merger.catalogEntry(RuleParser().parse("500g peas in the pod").name)?.id)
        assertEquals("braising_steak", merger.catalogEntry(RuleParser().parse("500g beef for stewing, cubed").name)?.id)
        assertEquals("chilli_crisp", merger.catalogEntry(RuleParser().parse("1 tbsp crispy chilli in oil").name)?.id)
        // "In" and "for" still end any other name.
        assertEquals("butter", RuleParser().parse("butter for greasing").name)
        assertEquals("onion", RuleParser().parse("1 onion in thin slices").name)
    }

    /** What the third hunt's own fixes got wrong. */
    @Test
    fun wordsAndAmountsThatMatterStay() {
        check(
            "500g strong white flour" to listOf("500g strong white or wholemeal flour"),
            "500g gluten-free plain flour" to listOf("500g gluten-free plain or self-raising flour"),
            "200g dried black beans" to listOf("200g dried black or kidney beans"),
            "4 fillets smoked cod" to listOf("4 smoked cod or haddock fillets"),
            "1kg beef mince" to listOf("800g-1kg beef mince"),
            "1kg beef mince" to listOf("800g to 1kg beef mince"),
            "1kg mussels" to listOf("900g - 1kg mussels"),
            "1 packet beef mince" to listOf("500g-600g pack beef mince"),
            "3 tins chopped tomatoes" to listOf("800g-1kg tin chopped tomatoes"),
            "1l vegetable stock" to listOf("500ml-1 litre vegetable stock"),
            "2 lemons" to listOf("zest of 1 lemon and juice of 2"),
            "1 lemon" to listOf("zest of 1 lemon and the juice of 1 lemon"),
            "4 tomatoes" to listOf("4 large (800g) tomatoes"),
        )
        for ((line, second) in listOf(
            "zest of 1 lemon and juice of 2 limes" to "2 limes",
            "zest of 1 orange and juice of 1 lemon" to "1 lemon",
            "juice of 1 lemon and the juice of 1 orange" to "1 orange",
        )) {
            val p = RuleParser().parse(line)
            assertTrue(second in p.name, "$line: ${p.name}")
            assertTrue(p.check, line)
        }
    }

    /** As Claude names them, whose "lemon, 8" would be eight and "spinach, 2" two of nothing. */
    @Test
    fun wedgesAndHandfulsFromClaude() {
        fun read(
            raw: String,
            name: String,
            n: Long,
            unit: QtyUnit?,
        ) = ClaudeAlignment().align(ParsedIngredient(raw = raw, name = name, quantity = Rational.of(n), unit = unit))
        val wedges = read("8 lemon wedges, to serve", "lemon", 8, null)
        assertEquals(Rational.ONE, Merger().juiceAsFruit(wedges, UnitLocale.UK).quantity)
        val spinach = read("2 large handfuls of spinach", "spinach", 2, QtyUnit.OTHER)
        assertTrue(Merger().let { it.bought(spinach, it.catalogEntry("spinach"), UnitLocale.UK) }.isPresence)
    }
}
