package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.catalog.Retired
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.Normaliser
import io.kotest.property.arbitrary.list
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RekeyTest {
    @Test
    fun nameKeyedItemsMoveToTheCatalogueAndMerge() {
        val n = Normaliser()

        // Two items the old catalogue did not know as one: "courgettes" (name-keyed) and "zucchini" (catalogue).
        fun n(k: Int) = QtyBase.of(Rational.of(k), null, UnitLocale.METRIC)
        var l = ShoppingList()
        l = l.manualAdd(NewItem("cat:courgette", "courgette", "courgette", "courgette", AisleCode.PRODUCE), n(1), null, 1).first
        l = l.manualAdd(NewItem("name:zucchini", null, "zucchini", "zucchini", AisleCode.OTHER), n(2), null, 2).first
        l = l.manualAdd(NewItem("name:courgette", null, "courgette", "courgette", AisleCode.OTHER), n(1), null, 3).first
        val survivor = l.itemByKey("cat:courgette")!!
        val loser = l.itemByKey("name:zucchini")!!
        val r = Rekey.rekey(l, n)
        assertEquals(1, r.list.liveItems.size)
        val s = r.list.liveItems.single()
        assertEquals(survivor.id, s.id) // lower id survives
        assertEquals(AisleCode.PRODUCE, s.aisle) // survivor's aisle wins
        assertEquals(Rational.of(4), r.list.total(s.id)[BaseKey.ITEMS])
        assertEquals(survivor.id, r.list.resolve(loser.id)?.id) // ItemAlias
        assertTrue(s.rev > maxOf(survivor.rev, loser.rev))
        assertEquals(mapOf(loser.id to survivor.id), r.merged.filterKeys { it == loser.id })
    }

    @Test
    fun aRowMergedAwayBeforeItsOwnTurnIsPassedOver() {
        // Crashed at every start: the second row is the first one's by the time its own old name is looked at.
        fun g(k: Int) = QtyBase.of(Rational.of(k), QtyUnit.G, UnitLocale.METRIC)
        var l = ShoppingList()
        l = l.manualAdd(NewItem("name:beef", null, "beef", "beef", AisleCode.OTHER), g(100), null, 1).first
        l = l.manualAdd(NewItem("cat:beef", "beef", "stewing beef", "stewing beef", AisleCode.MEAT_FISH), g(200), null, 2).first
        val r = Rekey.rekey(l, Normaliser())
        assertEquals(listOf("cat:beef"), r.list.liveItems.map { it.mergeKey })
        assertEquals(Rational.of(300), r.list.total(r.list.liveItems.single().id)[BaseKey.MASS])
    }

    @Test
    fun aDeletedIngredientsRowJoinsTheCataloguesOwn() {
        fun n(k: Int) = QtyBase.of(Rational.of(k), null, UnitLocale.METRIC)
        var l = ShoppingList()
        l = l.manualAdd(NewItem("cat:courgette", "courgette", "courgette", "courgette", AisleCode.PRODUCE), n(2), null, 1).first
        l = l.manualAdd(NewItem("cat:user_zucchini", "user_zucchini", "zucchini", "zucchini", AisleCode.OTHER), n(1), null, 2).first
        l = l.manualAdd(NewItem("cat:user_zorblax", "user_zorblax", "zorblax", "zorblax", AisleCode.OTHER), n(1), null, 3).first
        val r = Rekey.rekey(l, Normaliser())
        assertEquals(setOf("cat:courgette", "name:zorblax"), r.list.liveItems.map { it.mergeKey }.toSet())
        assertEquals(Rational.of(3), r.list.total(r.list.itemByKey("cat:courgette")!!.id)[BaseKey.ITEMS])
        assertEquals(null, r.list.itemByKey("name:zorblax")!!.catalogId)
        assertEquals(mapOf("cat:user_zucchini" to "cat:courgette", "cat:user_zorblax" to "name:zorblax"), r.renamed)
    }

    @Test
    fun aCatalogueItemWhoseNameMovedFollowsItAndPlainBeefStays() {
        // Before the quality pass, "stewing beef" was a synonym of beef; now it is braising steak.
        fun g(k: Int) = QtyBase.of(Rational.of(k), QtyUnit.G, UnitLocale.METRIC)
        var l = ShoppingList()
        l = l.manualAdd(NewItem("cat:beef", "beef", "stewing beef", "stewing beef", AisleCode.MEAT_FISH), g(500), null, 1).first
        l = l.manualAdd(NewItem("cat:pork", "pork", "pork", "pork", AisleCode.MEAT_FISH), g(300), null, 2).first
        val stewing = l.itemByKey("cat:beef")!!
        val r = Rekey.rekey(l, Normaliser())
        assertEquals("cat:braising_steak", r.list.items.getValue(stewing.id).mergeKey)
        assertEquals("cat:pork", r.list.liveItems.single { it.id != stewing.id }.mergeKey)
        // Not a rename of the key: overrides and staples on cat:beef still belong to plain beef.
        assertTrue(r.renamed.isEmpty())
        // A recipe asking for stewing beef now lands on the same row.
        val again =
            r.list.manualAdd(
                Merger(com.robert4lyf.hypershop.core.catalog.CatalogLoader.default, Normaliser()).target("stewing beef"),
                g(200),
                null,
                3,
            ).first
        assertEquals(2, again.liveItems.size)
    }

    @Test
    fun aRowRenamedToAWordThatNowHasItsOwnEntryGoesThere() {
        // From the phone: "chipotle in adobo" renamed "chipotle paste", then one entry for both, sold in a tin.
        fun tsp(k: Int) = QtyBase.of(Rational.of(k), QtyUnit.TSP, UnitLocale.METRIC)
        val old = NewItem("cat:chipotle", "chipotle", "chipotle in adobo", "chipotle in adobo", AisleCode.WORLD_FOODS)
        val renamed = ShoppingList().manualAdd(old, tsp(2), null, 1).first.let { it.renamed(it.liveItems.single().id, "Chipotle paste")!! }
        val item = Rekey.rekey(renamed, Normaliser()).list.liveItems.single()
        assertEquals("cat:chipotle_paste" to "chipotle paste", item.mergeKey to item.displayName)
        // Not renamed, but the recipe said paste: it moves too, and no longer goes by the old entry's name.
        val said = ShoppingList().manualAdd(old.copy(normName = "chipotle paste"), tsp(2), null, 1).first
        val moved = Rekey.rekey(said, Normaliser()).list.liveItems.single()
        assertEquals("cat:chipotle_paste" to "chipotle paste", moved.mergeKey to moved.displayName)
        // Chipotle in adobo itself stays, whatever else it is called.
        val own = ShoppingList().manualAdd(old, tsp(2), null, 1).first.let { it.renamed(it.liveItems.single().id, "smoky chipotles")!! }
        val kept = Rekey.rekey(own, Normaliser()).list.liveItems.single()
        assertEquals("cat:chipotle" to "smoky chipotles", kept.mergeKey to kept.displayName)
    }

    /** The catalogue no longer has a bottle of lemon juice: what was one is a lemon, in the lemons' aisle. */
    @Test
    fun aBottleOfLemonJuiceOnAnOldListIsLemons() {
        val juice = NewItem("cat:lemon_juice", "lemon_juice", "lemon juice", "lemon juice", AisleCode.DRINKS)

        fun q(
            n: Int,
            unit: QtyUnit?,
        ) = QtyBase.of(Rational.of(n), unit, UnitLocale.METRIC)

        fun rekeyed(vararg old: Pair<NewItem, QtyBase>) =
            Rekey.rekey(old.fold(ShoppingList()) { l, (i, amount) -> l.manualAdd(i, amount, null, 1).first }, Normaliser()).list

        val some = rekeyed(juice to QtyBase.PRESENCE).liveItems.single()
        assertEquals(listOf("cat:lemon", "lemon", "lemon"), listOf(some.mergeKey, some.catalogId, some.displayName))
        assertEquals(AisleCode.PRODUCE, some.aisle)
        for ((amount, lemons) in listOf(QtyBase.PRESENCE to 1, q(1, QtyUnit.OTHER) to 1, q(2, null) to 2, q(100, QtyUnit.ML) to 3)) {
            val l = rekeyed(juice to amount)
            assertEquals(mapOf(BaseKey.ITEMS.encode() to Rational.of(lemons)), l.total(l.liveItems.single().id).parts, "$amount")
        }
        val limes = rekeyed(NewItem("cat:lime_juice", "lime_juice", "lime juice", "lime juice", AisleCode.DRINKS) to q(100, QtyUnit.ML))
        assertEquals("cat:lime" to Rational.of(4), limes.liveItems.single().let { it.mergeKey to limes.total(it.id)[BaseKey.ITEMS] })
        // Beside lemons already there: one row.
        val both = rekeyed(NewItem("cat:lemon", "lemon", "lemon", "lemon", AisleCode.PRODUCE) to q(2, null), juice to QtyBase.PRESENCE)
        assertEquals(Rational.of(3), both.total(both.liveItems.single().id)[BaseKey.ITEMS])
        assertTrue(
            Retired.into.keys.none { it in CatalogLoader.default.byId } && Retired.into.values.all { it in CatalogLoader.default.byId },
        )
    }

    /** Bought and finished as a bottle: more of its recipe is asked for in lemons, and "Can't find it" was said of the bottle. */
    @Test
    fun aFinishedBottleOfLemonJuiceIsLemonsToo() {
        val juice = NewItem("cat:lemon_juice", "lemon_juice", "lemon juice", "lemon juice", AisleCode.DRINKS)
        val tbsp = QtyBase.of(Rational.of(2), QtyUnit.TBSP, UnitLocale.METRIC)
        val l = ShoppingList().manualAdd(juice, tbsp, null, 1).first
        val id = l.liveItems.single().id
        val gone = l.copy(items = l.items.mapValues { (_, i) -> i.copy(deletedAt = 5) })
        val row = Rekey.rekey(gone, Normaliser()).list.items.getValue(id)
        assertEquals(listOf("cat:lemon", "lemon", "lemon", 5L), listOf(row.mergeKey, row.catalogId, row.displayName, row.deletedAt))
        val aside = l.copy(items = l.items.mapValues { (_, i) -> i.copy(unavailableAt = 5) })
        assertEquals(null, Rekey.rekey(aside, Normaliser()).list.items.getValue(id).unavailableAt)
    }
}
