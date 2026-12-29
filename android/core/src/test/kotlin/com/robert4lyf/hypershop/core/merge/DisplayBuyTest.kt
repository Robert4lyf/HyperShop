package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import org.junit.jupiter.api.Assertions.assertEquals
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
        // W.5 review: a 500 g carton cannot hold "700ml" without a density, so the row stays as written.
        assertEquals("700ml passata", row("700ml passata", key = "passata").main)
        assertEquals(RowText("2 cartons passata", "700g needed"), row("700g passata", key = "passata"))
        // Weighed with its cup weight (24 g, X.5): four cups is four 30 g packs.
        assertEquals("4 packs basil", row("4 cups basil leaves", key = "basil").main)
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
    fun aPackNoteSaysWhatItComesIn() {
        assertEquals("jar", Display.containerIn("1 × 90 g Jar"))
        assertEquals("bottle", Display.containerIn("1 × 680 g squeezy bottle"))
        assertEquals(null, Display.containerIn("1 × 225 g ring"))
    }
}
