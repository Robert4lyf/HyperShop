package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** W.2: a row in the way the thing is bought, never less than the recipes need, and the recipes' amount beside it. */
class DisplayBuyTest {
    private val cat = CatalogLoader.default

    private fun row(
        vararg lines: String,
        key: String,
        units: UnitsSetting = UnitsSetting.METRIC,
    ): RowText {
        val l = add(ShoppingList(), lines.toList()).first
        val item = l.itemByKey("cat:$key")!!
        return Display.row(l, item, cat.byId[item.catalogId], units)
    }

    @Test
    fun garlicIsBoughtInBulbs() {
        assertEquals(RowText("1 bulb garlic", "3 cloves in the recipe"), row("3 garlic cloves", key = "garlic"))
        assertEquals(RowText("2 bulbs garlic", "14 cloves in the recipe"), row("8 garlic cloves", "6 cloves garlic", key = "garlic"))
        assertEquals("1 bulb garlic", row("1 garlic bulb", key = "garlic").main)
    }

    @Test
    fun halfAnOnionIsOneAndAWeightIsCounted() {
        assertEquals(RowText("1 onion", "½ in the recipe"), row("½ onion", key = "onion"))
        // 450 g at a UK onion (150 g, Waitrose's typical weight): three, never fewer than needed.
        assertEquals(RowText("3 onions", "450g in the recipe"), row("450g onions", key = "onion"))
        assertEquals(RowText("2 onions", null), row("2 onions", key = "onion"))
        // A typical weight is not exact: 910 g is six onions, not seven (review C.31); 470 g is still four.
        assertEquals(RowText("6 onions", "910g in the recipe"), row("910g onions", key = "onion"))
        assertEquals(RowText("4 onions", "470g in the recipe"), row("470g onions", key = "onion"))
    }

    @Test
    fun aCountedPresenceItemIsNotThatManyPacksAndAnUnsureAmountIsNotOne() {
        // Review C.24: the review's brief agrees with the list row, which says "basil", not "10 packs basil".
        val basil = add(ShoppingList(), listOf("10 basil leaves")).first
        val b = basil.itemByKey("cat:basil")!!
        assertEquals("basil", Display.row(basil, b, cat.byId["basil"]).main)
        assertEquals(null to "basil", Display.brief(basil.total(b.id), cat.byId["basil"], "basil"))
        val weighed = add(ShoppingList(), listOf("30g basil")).first
        assertEquals("1 pack" to "basil", Display.brief(weighed.total(weighed.itemByKey("cat:basil")!!.id), cat.byId["basil"], "basil"))
        // Review C.25: two cups of honey (about 680 g) do not fit a 454 g jar; without a density nothing is said.
        assertEquals(RowText("honey", "454g jar"), row("2 cups honey", key = "honey"))
        val honey = add(ShoppingList(), listOf("2 cups honey")).first
        assertEquals(null to "honey", Display.brief(honey.total(honey.itemByKey("cat:honey")!!.id), cat.byId["honey"], "honey"))
        // A spoonful still fits: one jar.
        assertEquals("1 jar honey", row("2 tbsp honey", key = "honey").main)
    }

    @Test
    fun aPotIsCountedFromItsSizeWithTheNeedBesideIt() {
        assertEquals(RowText("1 pot double cream", "150ml needed"), row("150ml double cream", key = "double_cream"))
        assertEquals(RowText("2 pots double cream", "500ml needed"), row("500ml double cream", key = "double_cream"))
    }

    @Test
    fun aPackSizedInAnotherDimensionIsNeverGuessedShort() {
        // W.5 review: a 320 g pack may not hold "300ml" without a density, so the row stays as written.
        assertEquals("300ml puff pastry", row("300ml puff pastry", key = "puff_pastry").main)
        // Passata has a cup weight now (250 g), so both are counted.
        assertEquals(RowText("2 cartons passata", "700ml needed"), row("700ml passata", key = "passata"))
        assertEquals(RowText("2 cartons passata", "700g needed"), row("700g passata", key = "passata"))
        // Weighed with its cup weight (24 g, X.5): four cups is four 30 g packs.
        assertEquals("4 packs basil", row("4 cups basil leaves", key = "basil").main)
    }

    @Test
    fun aLiquidInThreeKindsOfAmountIsOneCountOfCartons() {
        // From the phone: "1 + 350g + 500ml passata", left to be added up in the shop. 500 + 350 + 521 g is three cartons.
        assertEquals(
            RowText("3 cartons passata", "1 carton + 880g needed"),
            row("1 carton passata", "350g passata", "500ml passata", key = "passata"),
        )
        assertEquals(RowText("2 cartons passata", "1 carton + 350g needed"), row("1 passata", "350g passata", key = "passata"))
        assertEquals(RowText("2 cartons passata", "880g needed"), row("350g passata", "500ml passata", key = "passata"))
        // Sold by the millilitre, so added up in millilitres.
        assertEquals(RowText("2 pots double cream", "460ml needed"), row("200g double cream", "250ml double cream", key = "double_cream"))
        assertEquals(RowText("1 pot greek yogurt", "340g needed"), row("300g greek yogurt", "2 tbsp greek yogurt", key = "greek_yogurt"))
        // No size to count in: one amount all the same.
        assertEquals("850ml chicken stock", row("350g chicken stock", "500ml chicken stock", key = "chicken_stock").main)
    }

    @Test
    fun aLiquidsWeightIsNotExactButNeverLeavesYouMuchShort() {
        // 500 ml is 521 g: the 500 g carton. 550 ml is 573 g: two.
        assertEquals(RowText("1 carton passata", "500ml needed"), row("500ml passata", key = "passata"))
        assertEquals("2 cartons passata", row("550ml passata", key = "passata").main)
        // In the pack's own unit it is exact: 310 ml of cream is two 300 ml pots.
        assertEquals("2 pots double cream", row("310ml double cream", key = "double_cream").main)
    }

    @Test
    fun aTinBesideAWeightIsCountedInTins() {
        assertEquals(
            RowText("2 tins chopped tomatoes", "1 tin + 300g needed"),
            row("1 tin chopped tomatoes", "300g chopped tomatoes", key = "chopped_tomatoes"),
        )
        assertEquals(
            RowText("4 tins coconut milk", "2 tins + 600ml needed"),
            row("2 tins coconut milk", "600ml coconut milk", key = "coconut_milk"),
        )
        // A recipe's "400g tin" of coconut milk is the 400 ml one.
        assertEquals(RowText("1 tin coconut milk", "400g needed"), row("400g coconut milk", key = "coconut_milk"))
        assertEquals(RowText("2 packs halloumi", "1 pack + 200g needed"), row("1 halloumi", "200g halloumi", key = "halloumi"))
        assertEquals("2 tins chickpeas", row("1 chickpeas", "240g chickpeas", key = "chickpeas").main)
    }

    @Test
    fun aCountThatMayNotBeItsPacksStaysAsWritten() {
        // A jar of unknown size is not a 500 g carton, six sheets are not six boxes, and cartons of no size hold no known amount.
        assertEquals("1 jar + 350g passata", row("1 jar passata", "350g passata", key = "passata").main)
        assertEquals("6 + 250g lasagne sheets", row("6 lasagne sheets", "250g lasagne sheets", key = "lasagne_sheets").main)
        assertEquals("1 + 500ml chicken stock", row("1 carton chicken stock", "500ml chicken stock", key = "chicken_stock").main)
        // On its own a count is the count it was.
        assertEquals(RowText("1 passata", "500g carton"), row("1 carton passata", key = "passata"))
        assertEquals("2 tins chopped tomatoes", row("2 tins chopped tomatoes", key = "chopped_tomatoes").main)
        // "As written" never counts packs, though a weight and a volume are still one amount.
        val asWritten = row("1 passata", "350g passata", "500ml passata", key = "passata", units = UnitsSetting.AS_WRITTEN)
        assertEquals(RowText("1 + 840ml passata", "500g carton"), asWritten)
    }

    @Test
    fun aContainerOfAnotherSizeIsWhatItHolds() {
        // Bug hunt, December: a 700 g bottle was one 500 g carton, so the row said to buy 200 g too little.
        assertEquals(RowText("3 cartons passata", "1.2kg needed"), row("1 (700g) bottle passata", "500g passata", key = "passata"))
        assertEquals(
            RowText("3 pots double cream", "750ml needed"),
            row("1 x 600ml pot double cream", "150ml double cream", key = "double_cream"),
        )
        assertEquals(RowText("2 tins chopped tomatoes", "800g needed"), row("1 x 800g tin chopped tomatoes", key = "chopped_tomatoes"))
        assertEquals("4 tins chopped tomatoes", row("2 x 800g tins chopped tomatoes", key = "chopped_tomatoes").main)
        assertEquals(
            "3 tins chopped tomatoes",
            row("1 (28 oz) can crushed tomatoes", "300g chopped tomatoes", key = "chopped_tomatoes").main,
        )
        // The catalogue's own size, near enough, is one of them; "2 tins (800g)" is what both hold.
        for (same in listOf("2 x 400g tins chopped tomatoes", "2 (14 oz) cans chopped tomatoes", "2 tins (800g) chopped tomatoes")) {
            assertEquals(RowText("2 tins chopped tomatoes", "400g tin"), row(same, key = "chopped_tomatoes"), same)
        }
        assertEquals(
            "2 tins chopped tomatoes",
            row("1 x 390g carton chopped tomatoes", "1 tin chopped tomatoes", key = "chopped_tomatoes").main,
        )
        // Two small ones are one: a sachet of yeast is not the pack of eight.
        assertEquals("1 pack", row("1 x 7g sachet fast-action dried yeast", "1 tsp fast-action dried yeast", key = "yeast").main.take(6))
    }

    @Test
    fun aWordTheAppHasNoUnitForIsNeverThatManyPacks() {
        // Bug hunt, December: "1 splash" and "500ml" of milk were two bottles, "4 sheets" and "320g" of pastry five packs.
        assertEquals("1 + 500ml milk", row("1 splash milk", "500ml milk", key = "milk").main)
        assertEquals("4 + 320g puff pastry", row("4 sheets puff pastry", "320g puff pastry", key = "puff_pastry").main)
        assertEquals("12 + 100g tofu", row("12 cubes tofu", "100g tofu", key = "tofu").main)
        // One said to be what it is sold in is one.
        assertEquals(RowText("2 packs tofu", "1 pack + 100g needed"), row("1 tofu", "100g tofu", key = "tofu"))
        // A teaspoon beside a jar of a spice is not a second jar.
        assertEquals("ground cumin", row("1 jar ground cumin", "1 tsp ground cumin", key = "cumin").main)
    }

    /** [hunt-23] Two bunches and a spoonful more are two bunches: the row said "coriander", and one was bought. */
    @Test
    fun wholePacksOfAHerbAreCountedWhateverElseIsAsked() {
        assertTrue(row("2 bunches coriander", "1 tbsp chopped coriander", key = "coriander").main.startsWith("2 "))
        assertTrue(row("1 bunch parsley", "1 pack parsley", key = "parsley").main.startsWith("2 "))
        assertTrue(row("2 bunches parsley", "3 sprigs parsley", key = "parsley").main.startsWith("2 "))
        // One and a little is still not said to be two, nor one.
        assertEquals("coriander", row("1 bunch coriander", "1 tbsp chopped coriander", key = "coriander").main)
        assertEquals("ground cumin", row("1 jar ground cumin", "1 tsp ground cumin", key = "cumin").main)
    }

    @Test
    fun addingMoreNeverMeansFewerPacks() {
        // Bug hunt, December: 510 g was two cartons, and with a teaspoon more, one.
        assertEquals("2 cartons passata", row("510g passata", key = "passata").main)
        assertEquals("2 cartons passata", row("510g passata", "1 tsp passata", key = "passata").main)
        // And half a litre in two recipes was three, though each alone is one.
        assertEquals(RowText("2 cartons passata", "1l needed"), row("500ml passata", "500ml passata", key = "passata"))
        assertEquals("2 pots soured cream", row("300g sour cream", "300g sour cream", key = "sour_cream").main)
        assertEquals("1 tin chopped tomatoes", row("400ml chopped tomatoes", key = "chopped_tomatoes").main)
        val steps = listOf(0L, 5, 50, 250, 480, 510, 550).map { Rational.of(it) }
        for (e in cat.entries.filter { it.gramsPerCup != null && it.packNote != null }) {
            fun packs(
                g: Rational,
                ml: Rational,
            ) = Display.whole(QtyBase(mapOf("mass" to g, "volume" to ml)), e)
            for (g in steps) {
                for (ml in steps) {
                    val now = packs(g, ml) ?: continue
                    for (more in listOfNotNull(packs(g + Rational.of(5), ml), packs(g, ml + Rational.of(5)))) {
                        assertTrue(more >= now, "${e.id}: $g g + $ml ml is $now, and with 5 more $more")
                    }
                }
            }
        }
    }

    @Test
    fun aPartlyBoughtMixCountsOnlyWhatIsLeft() {
        var l = add(ShoppingList(), listOf("1 carton passata")).first
        val passata = l.itemByKey("cat:passata")!!
        l = l.tick(passata.id, 1)!!
        l = add(l, listOf("350g passata", "500ml passata")).first
        val row = Display.row(l, l.items.getValue(passata.id), cat.byId["passata"])
        assertEquals(RowText("2 cartons more passata", "1 already bought"), row)
    }

    @Test
    fun everyPastaShapeReadsLikePenne() {
        assertEquals(RowText("penne", "1kg bag"), row("penne", key = "penne"))
        assertEquals(RowText("farfalle", "500g bag"), row("farfalle", key = "farfalle"))
        // A weight stays a weight, with the bag's size under it.
        assertEquals(RowText("300g penne", "1kg bag"), row("300g penne", key = "penne"))
        assertEquals(RowText("300g farfalle", "500g bag"), row("300g farfalle", key = "farfalle"))
    }

    @Test
    fun aContainerNamesThePlural() {
        assertEquals("1 punnet cherry tomatoes", row("200g cherry tomatoes", key = "cherry_tomato").main)
        assertEquals("2 sprigs rosemary", row("2 sprigs rosemary", key = "rosemary").main)
    }

    @Test
    fun meatAndFishKeepTheirWeight() {
        // X.3: packs come in too many sizes for a pack count to help.
        assertEquals("800g chicken breast", row("800g chicken breast", key = "chicken_breast").main)
        assertEquals("500g beef mince", row("500g beef mince", key = "beef_mince").main)
    }

    @Test
    fun aWholeBirdIsNotBoughtForAWeight() {
        assertEquals("500g chicken", row("500g chicken", key = "chicken").main)
    }

    @Test
    fun chocolateSpreadIsWeighedAndJamIsAJar() {
        // X.1: Nutella is bought by weight in a jar (a cup is weighed; spoons stay spoons); jam is one jar.
        assertEquals("160g chocolate spread", row("1/2 cup Nutella", key = "chocolate_spread").main)
        assertEquals("200g chocolate spread", row("200g Nutella", key = "chocolate_spread").main)
        assertEquals(RowText("1 jar jam", "2tbsp needed"), row("2 tbsp strawberry jam", key = "jam"))
    }

    @Test
    fun aReviewOrAtHomeRowSaysWhatTheListWill() {
        val l = add(ShoppingList(), listOf("200g bananas")).first
        val item = l.itemByKey("cat:banana")!!
        assertEquals("2" to "bananas", Display.brief(l.total(item.id), cat.byId["banana"], "banana"))
        assertEquals(
            "1 jar" to "jam",
            Display.brief(
                add(ShoppingList(), listOf("2 tbsp jam")).first.let {
                    it.total(it.itemByKey("cat:jam")!!.id)
                },
                cat.byId["jam"],
                "jam",
            ),
        )
    }

    @Test
    fun aCupOfHerbsIsWeighedNotMillilitres() {
        // X.5: cups of herbs and pastes are weighed (USDA cup weights), so the pack is counted and "needed" is grams.
        assertEquals(RowText("1 pack coriander", "15g needed"), row("3/4 cup coriander leaves", key = "coriander"))
        assertEquals(RowText("1 pack parsley", "35g needed"), row("1/2 cup chopped parsley", key = "parsley"))
        assertEquals(RowText("2 tubes tomato purée", "370g needed"), row("1 1/3 cups tomato paste", key = "tomato_puree"))
        // Counted and measured together: weighed into bunches.
        assertEquals("2 bunches spring onions", row("2 spring onions", "1 cup sliced spring onions", key = "spring_onion").main)
        // A tin is counted like any container.
        assertEquals(RowText("1 tin chopped tomatoes", "200g needed"), row("200g chopped tomatoes", key = "chopped_tomatoes"))
    }

    @Test
    fun herbsWithNoAmountAreOnePack() {
        assertEquals("1 pack coriander", row("Fresh coriander, to serve", key = "coriander").main)
        // Counted in its own container: as written.
        assertEquals("1 bunch coriander", row("1 bunch coriander", key = "coriander").main)
    }

    @Test
    fun thingsSoldInPacksOfNoFixedNumberStayCounted() {
        assertEquals("2 chicken breasts", row("2 chicken breasts", key = "chicken_breast").main)
    }

    @Test
    fun staplesAndAsWrittenAreUnchanged() {
        assertEquals("salt", row("1 tsp salt", key = "salt").main)
        assertEquals("½ onion", row("½ onion", key = "onion", units = UnitsSetting.AS_WRITTEN).main)
    }

    @Test
    fun aPartlyBoughtRowKeepsItsAlreadyBoughtLine() {
        var l = add(ShoppingList(), listOf("2 onions")).first
        val onion = l.itemByKey("cat:onion")!!
        l = l.tick(onion.id, 1)!!
        l = add(l, listOf("½ onion")).first
        assertEquals(RowText("1 more onion", "2 already bought"), Display.row(l, l.items.getValue(onion.id), cat.byId["onion"]))
    }

    @Test
    fun aPasteInAJarIsNotATinWhateverItWasOnceFiledUnder() {
        // From the phone: "1 tin chipotle paste". The paste was only another word for chipotle in adobo, so its tin stuck.
        assertEquals(RowText("1 jar chipotle paste", "2tsp needed"), row("2 tsp chipotle paste", key = "chipotle_paste"))
        assertEquals(RowText("1 tin chipotle in adobo", "2tbsp needed"), row("2 tbsp chipotle in adobo", key = "chipotle"))
        assertEquals(RowText("1 jar instant coffee", "4tsp needed"), row("4 tsp instant coffee granules", key = "instant_coffee"))
        assertEquals("1 bottle golden syrup", row("2 tbsp golden syrup", key = "golden_syrup").main)
    }

    @Test
    fun whatAThingIsSoldInCanBePutRight() {
        val l = add(ShoppingList(), listOf("200g chopped tomatoes")).first
        val item = l.itemByKey("cat:chopped_tomatoes")!!
        val entry = cat.byId.getValue("chopped_tomatoes")
        val need = l.toBuy(item.id)
        assertEquals("tin", Display.buy(need, entry, UnitsSetting.METRIC, null)?.container)
        val carton = entry.soldIn("carton")
        // The size is kept, so the count is; the note under the row says the same word as the row.
        assertEquals("1 × 400 g carton", carton.packNote)
        assertEquals("1 carton chopped tomatoes", Display.row(l, item, carton).main)
        // Counted by the recipe ("2 tins"), it is the recipe's word: nothing of the catalogue's to put right.
        val tins = add(ShoppingList(), listOf("2 tins chopped tomatoes")).first
        val counted = tins.itemByKey("cat:chopped_tomatoes")!!
        assertEquals("2 tins", Display.buy(tins.toBuy(counted.id), entry, UnitsSetting.METRIC, null)?.amount)
        assertEquals(null, Display.buy(tins.toBuy(counted.id), entry, UnitsSetting.METRIC, null)?.container)
    }

    @Test
    fun aBracketIsNeverTakenForMoreThanItSays() {
        // Review of the fix above. The way Claude answers for a word that is no unit of the app's.
        fun claude(
            raw: String,
            name: String,
            n: Long,
            grams: Long,
        ) = com.robert4lyf.hypershop.core.model.ParsedIngredient(
            raw,
            name,
            Rational.of(n),
            unit = QtyUnit.OTHER,
            altQuantity = Rational.of(grams),
            altUnit = QtyUnit.G,
        )
        for (p in listOf(
            claude("8 rashers (200g) smoked bacon", "bacon", 8, 200),
            claude("4 handfuls rocket (120g)", "rocket", 4, 120),
            claude("4 sheets lasagne (80g)", "lasagne sheets", 4, 80),
            // The pack's size, not one sheet's.
            claude("9 sheets lasagne (250g pack)", "lasagne sheets", 9, 250),
            claude("8 rashers bacon (1 x 200g pack)", "bacon", 8, 200),
        )) {
            val q = merger.bought(p, merger.catalogEntry(p.name), UnitLocale.METRIC)
            assertEquals(null, q.parts[BaseKey.MASS.encode()], p.raw)
        }

        fun tins(line: String) = row(line, key = if ("chickpeas" in line) "chickpeas" else "chopped_tomatoes").main.substringBefore(" ")
        // What is left once drained is less than the tin says; and a total never makes the tins fewer.
        assertEquals("3", tins("3 tins (240g drained) chickpeas"))
        assertEquals("3", tins("3 tins (720g) chickpeas"))
        assertEquals("1", tins("1 x 400g tin chickpeas, drained and rinsed"))
        assertEquals("3", tins("3 tins chickpeas (240g each, drained)"))
        assertEquals("3", tins("3 tins chickpeas (drained weight 240g)"))
        // But the tin's own size still counts beside it, whichever of the two Claude gives.
        assertEquals("2", tins("1 x 800g tin chickpeas (480g drained)"))
        assertEquals("2", tins("1 x 700g jar chickpeas (500g drained)"))
        val big = claude("1 x 800g carton chickpeas (480g drained)", "chickpeas", 1, 480)
        assertEquals(Rational.of(800), merger.bought(big, cat.byId["chickpeas"], UnitLocale.METRIC).parts[BaseKey.MASS.encode()])
        // "Each" is each, before the name or after it.
        assertEquals("4", tins("2 cans (28 oz each) chopped tomatoes"))
        for (each in listOf("800g each", "each 800g", "800g/28oz each", "2 x 800g", "800g per tin", "800g tins")) {
            assertEquals("4", tins("2 tins chopped tomatoes ($each)"), each)
        }
        assertEquals("2", tins("2 tins chopped tomatoes, plus 800g water"))
        assertEquals("4 cartons passata", row("2 cartons passata (1 litre each)", key = "passata").main)
        // The size before a tin is the tin's, wherever in the line it stands.
        assertEquals("4", tins("about 2 x 800g tins chopped tomatoes"))
        for (raw in listOf(
            "Chopped tomatoes, 2 x 800g tins",
            "For the sauce: 2 x 800g tins tomatoes",
            "A couple of 800g tins of tomatoes",
            "2 good quality 800g tins tomatoes",
            "2 large 800g tins tomatoes",
        )) {
            val p = claude(raw, "chopped tomatoes", 2, 800).copy(unit = QtyUnit.TIN)
            val held = merger.bought(p, cat.byId["chopped_tomatoes"], UnitLocale.METRIC)
            assertEquals(Rational.of(1600), held.parts[BaseKey.MASS.encode()], raw)
        }
        // What is left once drained, whichever side of the bracket says so, or none does.
        for (three in listOf("drained (240g each)", "drained and rinsed (240g each)", "(240g each)")) {
            assertEquals("3", tins("3 tins chickpeas, $three"), three)
        }
        // Half a pack that weighs 100 g is that, not half of 100 g; and all of what is in the bracket is the pack.
        val half = claude("½ pack feta (100g)", "feta", 1, 100).copy(quantity = Rational.of(1, 2), unit = QtyUnit.PACKET)
        val feta = merger.bought(half, merger.catalogEntry("feta"), UnitLocale.METRIC)
        assertTrue(feta.parts.values.single() in setOf(Rational.of(100), Rational.of(1, 2)), feta.toString())
        val breasts = claude("1 pack chicken breasts (2 x 150g)", "chicken breasts", 1, 150).copy(unit = QtyUnit.PACKET)
        val pack = merger.bought(breasts, merger.catalogEntry("chicken breasts"), UnitLocale.METRIC)
        assertTrue(pack.parts[BaseKey.MASS.encode()] != Rational.of(150), pack.toString())
        for (none in listOf("2 x 0g tins chopped tomatoes", "2 tins chopped tomatoes (0g each)", "2 tins (0 oz) chopped tomatoes")) {
            assertEquals("2", tins(none), none)
        }
        // A size before what is counted is each one's, whatever that is.
        val punnet = claude("1 x 250g punnet mushrooms", "mushrooms", 1, 250)
        val mushrooms = merger.bought(punnet, merger.catalogEntry("mushrooms"), UnitLocale.METRIC)
        assertEquals(Rational.of(250), mushrooms.parts[BaseKey.MASS.encode()])
        assertEquals("2", tins("1 tin chopped tomatoes (800g)"))
        assertEquals("2", tins("2 tins chopped tomatoes (800g)"))
        // So many of a size: of what is sold by weight all of them, of what is counted a count, whatever each weighs.
        for ((line, want) in listOf(
            "2 x 250g beef mince" to "mass 500",
            "2 x 2kg potatoes" to "mass 4000",
            "2 x 150g chicken breasts" to "count 2",
            "4 x 400g chopped tomatoes" to "count 4",
            "2 x 190g pesto" to "count 2",
            // In brackets, it is what they all weigh.
            "4 large (800g) tomatoes" to "count 4",
            "3 (350g) carrots" to "count 3",
            "4 (600g) chicken breasts" to "count 4",
        )) {
            val p = RuleParser().parse(line)
            val got = merger.bought(p, merger.catalogEntry(p.name), UnitLocale.METRIC).parts.entries.single()
            assertEquals(want, "${got.key} ${got.value}", line)
        }
        // A pack a little bigger than the catalogue's is still one.
        assertEquals("1 pack", row("375g pack puff pastry", key = "puff_pastry").main.take(6))
    }

    @Test
    fun aPackNoteTypedByHandNeverDividesByNought() {
        assertEquals(Rational.of(1000) to BaseKey.MASS, Display.packSize("1 x 1,000 g bag"))
        assertEquals(Rational.of(1500) to BaseKey.MASS, Display.packSize("1 x 1,5 kg bag"))
        assertEquals(Rational.of(1500) to BaseKey.MASS, Display.packSize("1 x 1,500 kg bag"))
        assertEquals(Rational.of(250) to BaseKey.MASS, Display.packSize("1 x 0,250 kg bag"))
        assertEquals(Rational.of(2272) to BaseKey.VOLUME, Display.packSize("1 × 4 pint (2.27 l) bottle"))
        assertEquals(Rational.of(473) to BaseKey.VOLUME, Display.packSize("1 pint (473 ml) tub"))
        for (none in listOf("1 x 0 g bag", "1 x 0,000 g bag", "a bag", "1 x 99999999999999999999 kg bag")) {
            assertEquals(null, Display.packSize(none), none)
        }
    }

    @Test
    fun aPackNoteSaysWhatItComesIn() {
        assertEquals("jar", Display.containerIn("1 × 90 g Jar"))
        assertEquals("bottle", Display.containerIn("1 × 680 g squeezy bottle"))
        assertEquals(null, Display.containerIn("1 × 225 g ring"))
    }
}
