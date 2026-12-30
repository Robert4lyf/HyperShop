package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Bugs found in review, one test each. */
class RegressionTest {
    private fun g(v: Int) = QtyBase.of(Rational.of(v), QtyUnit.G, UnitLocale.METRIC)

    private fun ml(v: Int) = QtyBase.of(Rational.of(v), QtyUnit.ML, UnitLocale.METRIC)

    private fun neverNegative(
        l: ShoppingList,
        itemId: Long,
    ) {
        for (v in l.uncovered(itemId).parts.values) assertTrue(v >= Rational.ZERO, "uncovered $v")
        for (v in l.covered(itemId).parts.values) assertTrue(v >= Rational.ZERO, "covered $v")
    }

    @Test
    fun aBareNumberKeepsTheItemsCountUnit() {
        val cloves = QtyBase.of(Rational.of(2), QtyUnit.CLOVE, UnitLocale.METRIC)
        var (l, id) = ShoppingList().manualAdd(merger.target("garlic"), cloves, QtyUnit.CLOVE, 1)
        l = l.editQuantity(id, QtyBase.of(Rational.of(3), null, UnitLocale.METRIC), 2)
        assertEquals(QtyBase.of(Rational.of(3), QtyUnit.CLOVE, UnitLocale.METRIC), l.total(id))
        neverNegative(l, id)
    }

    @Test
    fun aCatalogueChangeBumpsEveryLiveItem() {
        val (l, id) = ShoppingList().manualAdd(merger.target("spinach"), g(200), QtyUnit.G, 1)
        val after = l.catalogueChanged()
        assertTrue(after.items.getValue(id).rev > l.items.getValue(id).rev)
        assertTrue(after.listRev > l.listRev)
    }

    @Test
    fun loweringADoneItemKeepsItDone() {
        var (l, id) = ShoppingList().manualAdd(merger.target("spinach"), g(200), QtyUnit.G, 1)
        l = l.tick(id, 2)!!
        l = l.editQuantity(id, g(100), 3)
        assertTrue(l.isDone(id))
        assertEquals(g(100), l.total(id))
        assertEquals(QtyBase.PRESENCE, l.uncovered(id))
        neverNegative(l, id)
    }

    @Test
    fun loweringComesOffWhatIsStillToBuyFirst() {
        var (l, id) = ShoppingList().manualAdd(merger.target("spinach"), g(200), QtyUnit.G, 1)
        l = l.tick(id, 2)!!
        l = l.manualAdd(merger.target("spinach"), g(100), QtyUnit.G, 3).first
        assertFalse(l.isDone(id))
        l = l.editQuantity(id, g(200), 4)
        assertTrue(l.isDone(id), "the 100 g still to buy went, the 200 g bought stays")
        assertEquals(g(200), l.total(id))
        l = l.editQuantity(id, g(50), 5)
        assertTrue(l.isDone(id))
        assertEquals(g(50), l.total(id))
        neverNegative(l, id)
    }

    @Test
    fun anIncreaseIsNotCoveredByAStaleWatchTick() {
        var (l, id) = ShoppingList().manualAdd(merger.target("spinach"), g(200), QtyUnit.G, 1)
        val seen = l.listRev
        l = l.editQuantity(id, g(300), 2)
        val (ticked, r) = l.watchTick(id, seen, 3, installId = 1, seq = 1)
        assertEquals(WatchTickResult.PARTIAL, r)
        assertEquals(g(100), ticked!!.uncovered(id))
        assertEquals(g(200), ticked.covered(id))
    }

    @Test
    fun moreServingsAreNotCoveredByAStaleWatchTick() {
        var (l, useId) = add(ShoppingList(), listOf("2 onions"))
        val id = l.itemByKey("cat:onion")!!.id
        val seen = l.listRev
        l = l.rescaleUse(useId, 8)
        assertEquals(Rational.of(4), l.total(id)[BaseKey.ITEMS])
        // The watch saw 2; the row now asks for 4 and is a new requirement: the stale tick covers none of it
        // (a line is never open twice on a row, so the increase is not split off to be covered apart).
        val (ticked, r) = l.watchTick(id, seen, 3, installId = 1, seq = 1)
        assertEquals(WatchTickResult.PARTIAL, r)
        assertNull(ticked)
        assertEquals(Rational.of(4), l.uncovered(id)[BaseKey.ITEMS])
        // Fewer servings again: the smaller amount, still to buy.
        val back = l.rescaleUse(useId, 4)
        assertEquals(Rational.of(2), back.total(id)[BaseKey.ITEMS])
        assertFalse(back.isDone(id))
    }

    @Test
    fun anEditInheritsWhatWasBoughtForTheUseItReplaces() {
        // KNOWN_ISSUES #20. Bought 2 onions and the carrot; the edit asks for 4 onions, drops the carrot, adds milk.
        var (l, useId) = add(ShoppingList(), listOf("2 onions", "1 carrot", "200 ml milk"))
        val onion = l.itemByKey("cat:onion")!!.id
        val carrot = l.itemByKey("cat:carrot")!!.id
        l = l.tick(onion, 5)!!.tick(carrot, 6)!!
        val (base, removed) = l.removeUseKeeping(useId)
        var (edited, newUse) = add(base, listOf("4 onions", "200 ml milk"))
        edited = edited.inheritPurchases(removed!!, newUse)
        // Onions: 2 bought stay bought, 2 more still needed, on one live row.
        val onionRow = edited.itemByKey("cat:onion")!!.id
        assertEquals(Rational.of(2), edited.covered(onionRow)[BaseKey.ITEMS])
        assertEquals(Rational.of(2), edited.uncovered(onionRow)[BaseKey.ITEMS])
        assertTrue(edited.isPartial(onionRow))
        // The carrot the edit dropped stays bought, with no line.
        val carrotRow = edited.itemByKey("cat:carrot")!!
        assertTrue(edited.isDone(carrotRow.id))
        assertNull(edited.contributionsOf(carrotRow.id).single().recipeLineId)
        assertEquals(newUse, edited.contributionsOf(carrotRow.id).single().useId)
        // Milk is new and still needed; every tick covers something.
        assertFalse(edited.isDone(edited.itemByKey("cat:milk")!!.id))
        val covering = edited.contributions.mapNotNull { it.coveredBy }.toSet()
        assertEquals(covering, edited.ticks.map { it.id }.toSet())
        // Fewer than were bought: the bought amount is the new one, nothing still needed.
        val (base2, removed2) = edited.removeUseKeeping(newUse)
        var (again, use3) = add(base2, listOf("1 onion"))
        again = again.inheritPurchases(removed2!!, use3)
        val row3 = again.itemByKey("cat:onion")!!.id
        assertTrue(again.isDone(row3))
        assertEquals(Rational.of(1), again.covered(row3)[BaseKey.ITEMS])
    }

    @Test
    fun aBareNumberForAnItemCountedInOneUnitIsThatUnit() {
        // KNOWN_ISSUES #50: "3" for a bought "2 cloves" was compared as 3 of something else and refused.
        val (l, _) = add(ShoppingList(), listOf("2 cloves garlic"))
        val garlic = l.liveItems.single().id
        val typed = QtyBase.of(Rational.of(3), null, UnitLocale.METRIC)
        assertEquals(l.total(garlic).parts.keys, l.typedTotal(garlic, typed).parts.keys)
        assertEquals(Rational.of(3), l.typedTotal(garlic, typed).parts.values.single())
    }

    @Test
    fun servingsDownAndBackUpAskForNothingAlreadyBought() {
        // Review 2026-11-23, C: 4 onions bought for 4; down to 2 and back to 4 asked for 2 more.
        var (l, useId) = add(ShoppingList(), listOf("4 onions"))
        val onion = l.itemByKey("cat:onion")!!.id
        l = l.tick(onion, 5)!!
        val fewer = l.rescaleUse(useId, 2)
        // Nothing to buy, and the purchase is whole: all 4 are still bought.
        assertTrue(fewer.isDone(onion))
        assertEquals(Rational.of(4), fewer.covered(onion)[BaseKey.ITEMS])
        val back = fewer.rescaleUse(useId, 4)
        assertTrue(back.isDone(onion))
        assertEquals(Rational.of(4), back.covered(onion)[BaseKey.ITEMS])
        assertEquals(0, back.progress(useId).toBuy)
        // Past what was bought, only the difference is asked for.
        val more = fewer.rescaleUse(useId, 6)
        assertEquals(Rational.of(4), more.covered(onion)[BaseKey.ITEMS])
        assertEquals(Rational.of(2), more.uncovered(onion)[BaseKey.ITEMS])
        // Twice down keeps one spare share, not two.
        val least = fewer.rescaleUse(useId, 1)
        assertEquals(Rational.of(4), least.covered(onion)[BaseKey.ITEMS])
        assertEquals(2, least.contributionsOf(onion).size)
        assertEquals(Rational.of(4), least.rescaleUse(useId, 4).covered(onion)[BaseKey.ITEMS])
        assertEquals(1, least.rescaleUse(useId, 4).contributionsOf(onion).size)
    }

    @Test
    fun anEditOverAPurchaseOnTwoRowsCountsBothRowsOnce() {
        // Review finding A.1: 2 bought and finished, 1 extra bought on a live row; the edit keeps "3 onions".
        var (l, useId) = add(ShoppingList(), listOf("2 onions"))
        val onion = l.itemByKey("cat:onion")!!.id
        l = l.tick(onion, 5)!!.finishShopping(10)
        l = l.rescaleUse(useId, 6)
        l = l.tick(l.liveItems.single().id, 11)!!
        val (base, removed) = l.removeUseKeeping(useId)
        var (edited, newUse) = add(base, listOf("3 onions"))
        edited = edited.inheritPurchases(removed!!, newUse)
        // Three bought, three asked for: nothing still needed. The finished row keeps its 2; the extra's
        // row went with the old use, so its 1 sits on the live row the edit made for the onions.
        assertEquals(Rational.of(2), edited.covered(onion)[BaseKey.ITEMS])
        assertEquals(Rational.of(1), edited.covered(edited.itemByKey("cat:onion")!!.id)[BaseKey.ITEMS])
        assertEquals(0, edited.progress(newUse).toBuy)
        assertTrue(edited.liveItems.all { edited.isDone(it.id) })
        // And four asked for: one more, on the live row only.
        val (base2, removed2) = edited.removeUseKeeping(newUse)
        var (again, use3) = add(base2, listOf("4 onions"))
        again = again.inheritPurchases(removed2!!, use3)
        assertEquals(Rational.of(1), again.uncovered(again.itemByKey("cat:onion")!!.id)[BaseKey.ITEMS])
        assertEquals(1, again.progress(use3).toBuy)
    }

    @Test
    fun anEditWithinWhatWasBoughtOnAFinishedTripLeavesNoEmptyRow() {
        // Review finding A.3: 2 bought and finished; the edit keeps "2 onions".
        var (l, useId) = add(ShoppingList(), listOf("2 onions"))
        val onion = l.itemByKey("cat:onion")!!.id
        l = l.tick(onion, 5)!!.finishShopping(10)
        val (base, removed) = l.removeUseKeeping(useId)
        var (edited, newUse) = add(base, listOf("2 onions"))
        edited = edited.inheritPurchases(removed!!, newUse)
        assertTrue(edited.liveItems.all { edited.contributionsOf(it.id).isNotEmpty() }, "no live row with nothing on it")
        assertTrue(edited.liveItems.isEmpty())
        assertEquals(Rational.of(2), edited.covered(onion)[BaseKey.ITEMS])
        assertEquals(0, edited.progress(newUse).toBuy)
        val covering = edited.contributions.mapNotNull { it.coveredBy }.toSet()
        assertEquals(covering, edited.ticks.map { it.id }.toSet())
    }

    @Test
    fun anIngredientTheEditDroppedStaysBoughtThroughAServingsChange() {
        // Review finding A.4: the carrot was bought, the edit dropped it; more servings must not put it back.
        var (l, useId) = add(ShoppingList(), listOf("2 onions", "1 carrot"))
        val carrot = l.itemByKey("cat:carrot")!!.id
        l = l.tick(carrot, 5)!!
        val (base, removed) = l.removeUseKeeping(useId)
        var (edited, newUse) = add(base, listOf("2 onions"))
        edited = edited.inheritPurchases(removed!!, newUse)
        val more = edited.rescaleUse(newUse, 8)
        val row = more.itemByKey("cat:carrot")!!.id
        assertTrue(more.isDone(row))
        assertEquals(Rational.of(1), more.covered(row)[BaseKey.ITEMS])
        assertEquals(Rational.of(4), more.uncovered(more.itemByKey("cat:onion")!!.id)[BaseKey.ITEMS])
    }

    private fun edited(
        l: ShoppingList,
        useId: Long,
        vararg lines: String,
        servings: Int = 4,
    ): Pair<ShoppingList, Long> {
        val (base, removed) = l.removeUseKeeping(useId)
        val (next, use) = add(base, lines.toList(), servings)
        return next.inheritPurchases(removed!!, use) to use
    }

    /** Butter for the cake and for the icing, all bought: for six and back to four asks for nothing more. */
    @Test
    fun anEditSharesAPurchaseOverTheLinesItWasFor() {
        val lines = arrayOf("200g butter", "100g butter")
        val (l, use) = add(ShoppingList(), lines.toList())
        val row = l.liveItems.single().id
        val bought = l.tick(row, 5)!!
        val (six, use6) = edited(bought, use, *lines, servings = 6)
        val id = six.liveItems.single().id
        assertEquals(mapOf("mass" to Rational.of(300)), six.covered(id).parts)
        assertEquals(mapOf("mass" to Rational.of(150)), six.uncovered(id).parts)
        val four = six.rescaleUse(use6, 4)
        assertTrue(four.isDone(id))
        assertEquals(mapOf("mass" to Rational.of(300)), four.total(id).parts)
        assertEquals(mapOf("mass" to Rational.of(300)), four.rescaleUse(use6, 8).uncovered(id).parts)
        // One tick for all of it, as before.
        assertEquals(1, six.ticks.size)
        assertEquals(mapOf("mass" to Rational.of(450)), six.untick(id)!!.uncovered(id).parts)
    }

    /** Four onions on one trip and four on the next, then an edit for four again: for six the eight bought are plenty. */
    @Test
    fun anEditBelowWhatTwoTripsBoughtDoesNotAskForMoreOfItLater() {
        val (l, use) = add(ShoppingList(), listOf("4 onions"))
        val first = l.tick(l.liveItems.single().id, 5)!!.finishShopping(10).rescaleUse(use, 8)
        val both = first.tick(first.liveItems.single().id, 11)!!
        val (four, next) = edited(both, use, "4 onions")
        val id = four.liveItems.single().id
        assertTrue(four.isDone(id))
        assertEquals(0, four.rescaleUse(next, 6).progress(next).toBuy)
        assertEquals(Rational.of(2), four.rescaleUse(next, 10).uncovered(id)[BaseKey.ITEMS])
    }

    /** [hunt-23] The same, made for exactly the eight bought: no row is left with nothing on it, and nothing is to buy. */
    @Test
    fun servingsThatUseUpWhatAnEditSetAsideLeaveNoEmptyRow() {
        val (l, use) = add(ShoppingList(), listOf("4 onions"))
        val first = l.tick(l.liveItems.single().id, 5)!!.finishShopping(10).rescaleUse(use, 8)
        val both = first.tick(first.liveItems.single().id, 11)!!
        val (four, next) = edited(both, use, "4 onions")
        for (n in listOf(8, 7, 9, 12)) {
            val eight = four.rescaleUse(next, n)
            assertTrue(eight.liveItems.all { eight.contributionsOf(it.id).isNotEmpty() }, "an empty row for $n")
            assertEquals(eight.contributions.mapNotNull { it.coveredBy }.toSet(), eight.ticks.map { it.id }.toSet(), "ticks for $n")
            val (bought, open) = eight.contributions.partition { it.coveredBy != null }
            assertEquals(Rational.of(8), bought.map { it.qty[BaseKey.ITEMS] }.reduce { a, b -> a + b })
            assertEquals(maxOf(0, n - 8), open.sumOf { it.qty[BaseKey.ITEMS].toDouble() }.toInt())
            // And back to four: still nothing to buy, and all eight still bought.
            val back = eight.rescaleUse(next, 4)
            assertEquals(0, back.progress(next).toBuy, "to buy after $n and back")
            assertTrue(back.liveItems.all { back.contributionsOf(it.id).isNotEmpty() }, "an empty row after $n and back")
        }
    }

    /** [hunt-23] Bought by the piece, then the line edited to a weight: the two bought are still two, and the weight is asked for. */
    @Test
    fun anEditToAnotherUnitKeepsWhatWasBoughtAndAsksForTheNewAmount() {
        val (l, use) = add(ShoppingList(), listOf("2 onions"))
        val (e, next) = edited(l.tick(l.liveItems.single().id, 5)!!, use, "600g onions")
        val id = e.itemByKey("cat:onion")!!.id
        assertEquals(Rational.of(2), e.covered(id)[BaseKey.ITEMS])
        assertEquals(mapOf("mass" to Rational.of(600)), e.uncovered(id).parts)
        assertEquals(mapOf("mass" to Rational.of(1200)), e.rescaleUse(next, 8).uncovered(id).parts)
    }

    /** Amounts that are no round number, a different one on every edit, stay exact. */
    @Test
    fun aPurchaseSharedOverAndOverStaysExact() {
        val sizes = listOf("1 cup milk", "500 ml milk", "2/3 cup milk", "3 tbsp milk", "1 pint milk", "7 fl oz milk", "1/3 cup milk")
        val (first, u) = add(ShoppingList(), listOf("1 cup milk", "2/3 cup milk", "1 tbsp milk"))
        var l = first.tick(first.liveItems.single().id, 5)!!
        var use = u
        val had = l.covered(l.liveItems.single().id).parts.values.single()
        for (n in 0 until 60) {
            val lines = arrayOf(sizes[n % 7], sizes[(n * 3 + 1) % 7], sizes[(n * 5 + 2) % 7], "1 litre milk")
            val (e, next) = edited(l, use, *lines, servings = 5 + n % 9)
            use = next
            l = e.rescaleUse(use, 6 + n % 7).rescaleUse(use, 5 + n % 9)
            val id = l.liveItems.single().id
            assertEquals(had, l.covered(id).parts.values.single(), "after $n")
            assertEquals(l.contributionsOf(id).fold(QtyBase.PRESENCE) { a, c -> a + c.qty }, l.total(id))
        }
    }

    /** "Butter, for greasing" first and bought with the rest: more servings still want more butter after an edit. */
    @Test
    fun anEditDoesNotMakeAPurchaseOneThatNeverScales() {
        val lines = arrayOf("butter, for greasing", "100g butter")
        val (l, use) = add(ShoppingList(), lines.toList())
        val (e, next) = edited(l.tick(l.liveItems.single().id, 5)!!, use, *lines)
        val id = e.liveItems.single().id
        assertTrue(e.isDone(id))
        assertEquals(mapOf("mass" to Rational.of(100)), e.rescaleUse(next, 8).uncovered(id).parts)
    }

    @Test
    fun aWatchTickOnAnItemSetAsideBringsItBack() {
        // Review finding A.5: set aside on the phone, ticked from the wrist against an older snapshot.
        val (l, _) = add(ShoppingList(), listOf("2 onions"))
        val onion = l.itemByKey("cat:onion")!!.id
        val aside = l.markUnavailable(onion, 7)!!
        assertTrue(aside.isUnavailable(onion))
        val (ticked, result) = aside.watchTick(onion, aside.listRev, 8, 1, 1)
        assertEquals(WatchTickResult.OK, result)
        assertTrue(ticked!!.isDone(onion))
        assertFalse(ticked.isUnavailable(onion))
    }

    @Test
    fun anEditAfterAFinishedTripKeepsTheFinishedRowAndPutsOnlyTheExtraOnTheList() {
        var (l, useId) = add(ShoppingList(), listOf("2 onions"))
        val onion = l.itemByKey("cat:onion")!!.id
        l = l.tick(onion, 5)!!.finishShopping(10)
        assertTrue(l.liveItems.isEmpty())
        val (base, removed) = l.removeUseKeeping(useId)
        var (edited, newUse) = add(base, listOf("3 onions"))
        edited = edited.inheritPurchases(removed!!, newUse)
        // The finished row stays finished with its 2; 1 more is on the list.
        assertEquals(10L, edited.items.getValue(onion).deletedAt)
        assertEquals(Rational.of(2), edited.covered(onion)[BaseKey.ITEMS])
        val live = edited.liveItems.single()
        assertEquals(Rational.of(1), edited.uncovered(live.id)[BaseKey.ITEMS])
        assertEquals(UseState.STILL_NEEDED, edited.progress(newUse).state)
    }

    @Test
    fun undoFinishShoppingUnarchivesUses() {
        var (l, useId) = add(ShoppingList(), listOf("2 onions"))
        l = l.tick(l.itemByKey("cat:onion")!!.id, 5)!!
        val stamp = 5 + ShoppingList.SEVEN_DAYS
        val finished = l.finishShopping(stamp)
        assertEquals(stamp, finished.uses.getValue(useId).archivedAt)
        val undone = finished.undoDelete(stamp)
        assertNull(undone.uses.getValue(useId).archivedAt)
        assertEquals(l.uses, undone.uses)
    }

    @Test
    fun zeroLowerBoundRangeDoesNotDivideByZero() {
        val p = parser.parse("0-2 cups (500ml) milk")
        assertEquals(Rational.ZERO, p.quantity)
        assertEquals(Rational.of(2), p.quantityMax)
        assertEquals(ml(500), p.shopBase(UnitLocale.US))
        val inc = merger.incoming(1, 4, 4, UnitLocale.US, listOf(1L to p))
        val preview = merger.preview(ShoppingList(), inc, emptyMap())
        assertEquals(ml(500), preview.rows.single().adding)
    }

    @Test
    fun applyIsStaleWhenTheItemWasDeletedAndReAddedWithTheSameRev() {
        val (l, _) = add(ShoppingList(), listOf("2 onions"))
        val onion = l.itemByKey("cat:onion")!!
        val p = merger.preview(l, recipe(listOf("1 onion")), emptyMap())
        // Delete it and add 5 by hand: a new item, whose rev happens to match.
        var l2 = l.softDelete(onion.id, 9)
        l2 = l2.manualAdd(merger.target("onion"), QtyBase.of(Rational.of(5), null, UnitLocale.METRIC), null, 10).first
        val again = l2.itemByKey("cat:onion")!!
        l2 = l2.copy(items = l2.items + (again.id to again.copy(rev = onion.rev)))
        assertTrue(again.id != onion.id)
        assertEquals(ApplyResult.Stale, merger.apply(l2, p, 11))
    }

    @Test
    fun swappingRenamesOrMergesAndKeepsTheAmounts() {
        val tbsp = QtyBase.of(Rational.ONE, QtyUnit.TBSP, UnitLocale.METRIC)
        var (l, agave) = ShoppingList().manualAdd(merger.target("agave syrup"), tbsp, QtyUnit.TBSP, 1)
        // Not on the list yet: renamed in place, amount kept, rev moved on.
        val swapped = l.swapItem(agave, merger.target("maple syrup"))!!
        assertEquals("cat:maple_syrup", swapped.items.getValue(agave).mergeKey)
        assertEquals(tbsp, swapped.total(agave))
        assertTrue(swapped.items.getValue(agave).rev > l.items.getValue(agave).rev)
        // Already on the list: merged into it, amounts added.
        val (l2, maple) = l.manualAdd(merger.target("maple syrup"), tbsp, QtyUnit.TBSP, 2)
        l = l2.swapItem(agave, merger.target("maple syrup"))!!
        assertNull(l.itemByKey("cat:agave_syrup"))
        assertEquals(tbsp + tbsp, l.total(maple))
        assertEquals(maple, l.aliases[agave])
        assertNull(l.swapItem(maple, merger.target("maple syrup")))
    }

    @Test
    fun alwaysUseInsteadSendsNewLinesToTheReplacement() {
        val catalog = com.robert4lyf.hypershop.core.catalog.CatalogLoader.default.copy()
        val agave = catalog.byId.getValue("agave_syrup")
        catalog.replace("test", catalog.entries.map { if (it.id == agave.id) it.copy(replaceWith = "maple_syrup") else it })
        val m = Merger(catalog)
        assertEquals("cat:maple_syrup", m.target("agave nectar").mergeKey)
        assertEquals("cat:honey", m.target("honey").mergeKey)
    }

    @Test
    fun pastaShapesMushroomsAndFishAreTheirOwnItems() {
        val m = Merger(com.robert4lyf.hypershop.core.catalog.CatalogLoader.default)
        val keys =
            listOf(
                "oyster mushrooms",
                "chestnut mushrooms",
                "wild mushrooms",
                "rigatoni",
                "penne",
                "linguine",
                "spaghetti",
                "haddock",
                "white fish",
            ).map { m.target(it).mergeKey }
        assertEquals(
            listOf(
                "cat:oyster_mushroom",
                "cat:chestnut_mushroom",
                "cat:wild_mushroom",
                "cat:rigatoni",
                "cat:penne",
                "cat:linguine",
                "cat:spaghetti",
                "cat:haddock",
                "cat:white_fish",
            ),
            keys,
        )
    }

    @Test
    fun groupsSortInCatalogueOrderWithinTheirAisle() {
        val c = com.robert4lyf.hypershop.core.catalog.CatalogLoader.default
        val produce = com.robert4lyf.hypershop.core.model.AisleCode.PRODUCE
        val ranks = listOf("Vegetables", "Salad", "Herbs", "Fruit", "Mine", null).map { c.groupRank(produce, it) }
        assertEquals(ranks.sorted(), ranks)
        assertEquals("Herbs", c.byId.getValue("basil").group)
    }

    @Test
    fun lentilsOfDifferentColoursAreDifferentItems() {
        val m = Merger(com.robert4lyf.hypershop.core.catalog.CatalogLoader.default)
        assertEquals("cat:red_lentils", m.target("split red lentils").mergeKey)
        assertEquals("cat:green_lentils", m.target("green lentils").mergeKey)
        assertEquals("cat:puy_lentils", m.target("french lentils").mergeKey)
        assertEquals("cat:black_lentils", m.target("beluga lentils").mergeKey)
        assertEquals("cat:lentils", m.target("lentils").mergeKey)
    }

    @Test
    fun defaultSwapsNameRealIngredients() {
        val ids = com.robert4lyf.hypershop.core.catalog.CatalogLoader.default.byId.keys
        assertEquals(emptySet<String>(), com.robert4lyf.hypershop.core.catalog.DefaultSwaps.ids - ids)
        assertTrue("maple_syrup" in com.robert4lyf.hypershop.core.catalog.CatalogLoader.default.byId.getValue("agave_syrup").swaps)
    }
}
