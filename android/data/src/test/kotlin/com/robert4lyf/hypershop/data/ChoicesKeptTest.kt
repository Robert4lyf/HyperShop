package com.robert4lyf.hypershop.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.merge.ShelfOrder
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What was chosen for an ingredient (its aisle, shelf place, usual pack) outlives a catalogue change and a one-off swap. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ChoicesKeptTest {
    @get:Rule val r = DbRule()

    private val one = QtyBase.of(Rational.ONE, null, UnitLocale.METRIC)
    private val halfKilo = QtyBase.of(Rational.of(500), QtyUnit.G, UnitLocale.METRIC)

    private fun zorblax(group: String? = null) =
        CatalogLoader.default.byId["shallot"]!!.copy(
            id = "user_zorblax",
            name = "zorblax",
            plural = "zorblaxes",
            synonyms = emptyList(),
            shoppingUnit = "",
            packNote = null,
            group = group,
        )

    private fun under(vararg own: CatalogEntry) =
        ListRepository(r.db, Catalog("v${own.size}", CatalogLoader.default.entries + own), clock = { r.now })

    private suspend fun chooseAndBuy(repo: ListRepository) {
        val id = repo.manualAdd("zorblax", one, null)
        repo.moveAisle(id, AisleCode.FROZEN, always = true)
        val key = repo.snapshot().items.getValue(id).mergeKey
        repo.arrange(ShelfOrder(mapOf("i:FROZEN::$key" to 3)))
        repo.editItem(id, repo.snapshot().items.getValue(id).rev, null, null, null, false, packChanged = true, pack = halfKilo)
        repo.tick(id)
        repo.finish()
    }

    @Test
    fun choicesFollowANameTheCatalogueLearns() =
        runBlocking {
            chooseAndBuy(r.repo)
            val next = under(zorblax())
            next.rekeyIfCatalogChanged()
            val again = next.manualAdd("zorblax", one, null)
            assertEquals(AisleCode.FROZEN, next.snapshot().items.getValue(again).aisle)
            assertEquals(halfKilo, next.packPreference(1, "cat:user_zorblax"))
            assertEquals(mapOf("i:FROZEN::cat:user_zorblax" to 3), next.shelfOrder().ranks)
        }

    @Test
    fun asTheyDoForOneOnTheList() =
        runBlocking {
            chooseAndBuy(r.repo)
            r.repo.manualAdd("zorblax", one, null)
            val next = under(zorblax())
            next.rekeyIfCatalogChanged()
            assertEquals(mapOf("cat:user_zorblax" to AisleCode.FROZEN), next.overrides())
            assertEquals(halfKilo, next.packPreference(1, "cat:user_zorblax"))
        }

    @Test
    fun anAisleChosenOutlivesDeletingTheIngredient() =
        runBlocking {
            val mine = under(zorblax())
            mine.rekeyIfCatalogChanged()
            chooseAndBuy(mine)
            val without = under()
            without.rekeyIfCatalogChanged()
            val again = without.manualAdd("zorblax", one, null)
            assertEquals(AisleCode.FROZEN, without.snapshot().items.getValue(again).aisle)
        }

    /** Another ingredient's own choice stands over the one that arrives. */
    @Test
    fun aChoiceAlreadyThereWins() =
        runBlocking {
            chooseAndBuy(r.repo)
            r.db.dao().putOverride(CategoryOverrideEntity("cat:user_zorblax", "BAKERY", "USER"))
            val next = under(zorblax())
            next.rekeyIfCatalogChanged()
            assertEquals(mapOf("cat:user_zorblax" to AisleCode.BAKERY), next.overrides())
        }

    /** Always having a bottle of lemon juice in is not having lemons in, nor is where it stood where lemons are. */
    @Test
    fun whatWasSaidOfABottleOfLemonJuiceIsNotSaidOfLemons() =
        runBlocking {
            val base = CatalogLoader.default
            val juice =
                base.byId["lime_juice"]!!.copy(id = "lemon_juice", name = "lemon juice", plural = "lemon juice", synonyms = emptyList())
            val fruit = base.byId["lemon"]!!.let { l -> l.copy(synonyms = l.synonyms.filterNot { "juice" in it }) }
            val old = ListRepository(r.db, Catalog("old", base.entries.filter { it.id != "lemon" } + fruit + juice), clock = { r.now })
            old.rekeyIfCatalogChanged()
            val bottle = old.manualAdd("lemon juice", one, null)
            assertEquals("cat:lemon_juice", old.snapshot().items.getValue(bottle).mergeKey)
            old.moveAisle(bottle, AisleCode.OILS_VINEGARS, always = true)
            old.setStaple("cat:lemon_juice", true)
            old.arrange(ShelfOrder(mapOf("i:OILS_VINEGARS::cat:lemon_juice" to 3)))
            r.repo.rekeyIfCatalogChanged()
            val now = r.repo.snapshot().liveItems.single()
            assertEquals(listOf("cat:lemon", "lemon", AisleCode.PRODUCE), listOf(now.mergeKey, now.displayName, now.aisle))
            assertTrue(r.repo.overrides().isEmpty())
            assertTrue(r.db.dao().staples().none { "lemon" in it.key })
        }

    private suspend fun order() = r.repo.inWalkingOrder(r.repo.snapshot().liveItems).map { it.displayName }

    @Test
    fun aSwapForThisTimeLeavesTheItemItsPlace() =
        runBlocking {
            val veg = listOf("onions", "carrots", "leeks", "potatoes")
            for (n in veg) r.repo.manualAdd(n, one, null)
            r.repo.arrange(
                ShelfOrder(
                    listOf("onion", "potato", "leek", "carrot").withIndex().associate {
                            (i, k) ->
                        "i:PRODUCE:Vegetables:cat:$k" to i
                    },
                ),
            )
            r.repo.swapItem(r.repo.snapshot().itemByKey("cat:onion")!!.id, "red onion")
            // A.6: what it became stands where it stood.
            assertEquals(listOf("red onion", "potato", "leek", "carrot"), order())
            r.repo.finish()
            for (n in veg) r.repo.manualAdd(n, one, null)
            assertEquals(listOf("onion", "potato", "leek", "carrot"), order().filter { it != "red onion" })
        }

    @Test
    fun aSwapIntoAnotherAisleLeavesThePlaceAndThePack() =
        runBlocking {
            val id = r.repo.manualAdd("butter", halfKilo, QtyUnit.G)
            val butter = r.repo.snapshot().items.getValue(id)
            val slot = "i:${butter.aisle.name}:${CatalogLoader.default.byId["butter"]!!.group.orEmpty()}:cat:butter"
            r.repo.arrange(ShelfOrder(mapOf(slot to 5)))
            r.repo.editItem(
                id,
                r.repo.snapshot().items.getValue(id).rev,
                null,
                null,
                null,
                false,
                packChanged = true,
                pack = QtyBase.of(Rational.of(250), QtyUnit.G, UnitLocale.METRIC),
            )
            r.repo.swapItem(id, "margarine")
            val now = r.repo.snapshot().liveItems.single()
            assertTrue(now.aisle != butter.aisle)
            assertEquals(5, r.repo.shelfOrder().ranks[slot])
            assertNull(r.repo.packPreference(1, now.mergeKey))
            assertNotNull(r.repo.packPreference(1, "cat:butter"))
        }
}
