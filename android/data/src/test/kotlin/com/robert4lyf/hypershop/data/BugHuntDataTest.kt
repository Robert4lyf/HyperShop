package com.robert4lyf.hypershop.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogEntry
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.catalog.DisplayPolicy
import com.robert4lyf.hypershop.core.merge.ShelfOrder
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** December 2026's adversarial review of the data layer: each case is one that went wrong. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BugHuntDataTest {
    @get:Rule val r = DbRule()

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    private val one = QtyBase.of(Rational.ONE, null, UnitLocale.METRIC)

    private val zorblax =
        CatalogEntry(
            "user_zorblax", "zorblax", "zorblaxes", emptyList(), AisleCode.PRODUCE, false, "", DisplayPolicy.COUNT, null, null,
        )

    private fun catalog(
        version: String,
        vararg own: CatalogEntry,
    ) = Catalog(version, CatalogLoader.default.entries + own)

    /** The same data under another catalogue, as after an app update or an edit in the ingredient library. */
    private fun under(c: Catalog) = ListRepository(r.db, c, clock = { r.now })

    @Test
    fun arrangingASecondStoreBeforeOrderingItsAislesStillBacksUpAndRestores() =
        runBlocking {
            r.repo.manualAdd("milk", one, null)
            val order = ShelfOrder(mapOf("g:PRODUCE:Herbs" to 0, "i:PRODUCE:Herbs:cat:dill" to 0))
            r.repo.arrange(order, storeId = 2)
            assertEquals(listOf(1L, 2L), r.repo.storeProfiles().map { it.id })
            val b = r.repo.exportBackup()
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            // As a file written before the store got its row: the arrangement is dropped, the rest restores.
            val old = b.copy(stores = b.stores.filter { it.id == 1L }, aisleOrder = b.aisleOrder.filter { it.storeId == 1L })
            assertTrue(BackupValidator.validate(old).isNotEmpty())
            assertEquals(emptyList<String>(), r.repo.restoreBackup(old, marker()))
            assertEquals(setOf("cat:milk"), r.repo.snapshot().liveItems.map { it.mergeKey }.toSet())
        }

    @Test
    fun aSavedRecipeIsNeverDiscardedAsAPreview() =
        runBlocking {
            r.save("Dal", "2 onions")
            val saved = r.db.dao().allRecipes().single().id
            // What a review left open across a restore did: its id was the restored recipe's by then.
            r.repo.discardRecipe(saved)
            assertNotNull(r.db.dao().recipe(saved))
            val preview =
                r.repo.storeRecipe(
                    null, "Soup", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, listOf(RuleParser().parse("1 onion")),
                )
            r.repo.discardRecipe(preview.recipe.id)
            assertNull(r.db.dao().recipe(preview.recipe.id))
        }

    @Test
    fun anItemOfADeletedIngredientGoesBackToItsNameAndIsFoundAgain() =
        runBlocking {
            val mine = under(catalog("with", zorblax))
            mine.rekeyIfCatalogChanged()
            val id = mine.manualAdd("zorblax", one, null)
            assertEquals("cat:user_zorblax", mine.snapshot().items.getValue(id).mergeKey)
            val without = under(catalog("without"))
            assertTrue(without.rekeyIfCatalogChanged())
            assertEquals("name:zorblax", without.snapshot().items.getValue(id).mergeKey)
            // Asked for again it is the same row, not a second one.
            assertEquals(id, without.manualAdd("zorblax", one, null))
            assertEquals(1, without.snapshot().liveItems.size)
        }

    @Test
    fun buyAgainAndAlwaysAtHomeFollowANameTheCatalogueLearns() =
        runBlocking {
            r.repo.manualAdd("zorblax", one, null)
            r.repo.tick(r.repo.snapshot().liveItems.single().id)
            r.repo.finish()
            r.db.dao().putRegular(RegularEntity("name:zorblax", "zorblax", pinned = true))
            r.repo.setStaple("name:zorblax", true)
            // Nothing on the list has the name: it is only remembered.
            assertTrue(r.repo.snapshot().liveItems.isEmpty())
            assertTrue(under(catalog("with", zorblax)).rekeyIfCatalogChanged())
            assertEquals(listOf("cat:user_zorblax"), r.db.dao().regulars().map { it.mergeKey })
            assertEquals(listOf("cat:user_zorblax"), r.db.dao().tripKeys().map { it.mergeKey })
            assertTrue(r.db.dao().staples().any { it.key == "cat:user_zorblax" && it.source == "USER" })
            assertTrue(r.db.dao().staples().none { it.key == "name:zorblax" })
            // One already kept under the new key stands.
            r.db.dao().putRegular(RegularEntity("cat:user_zorblax", "zorblax", pinned = false))
            r.db.dao().putRegular(RegularEntity("name:zorblax", "zorblax", pinned = true))
            under(catalog("again", zorblax)).rekeyIfCatalogChanged()
            assertEquals(listOf(false), r.db.dao().regulars().map { it.pinned })
        }

    @Test
    fun aRestoreDoesNotHandARecipesNumberToAnother() =
        runBlocking {
            r.repo.manualAdd("milk", one, null)
            assertNotNull(r.repo.putInFreezer("Chilli", 4, java.time.LocalDate.ofEpochDay(0), "r:57"))
            val b = r.repo.exportBackup()
            val fresh = DbRule().also { it.open() }
            try {
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(b, marker()))
                val next =
                    fresh.repo.storeRecipe(
                        null, "Soup", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, listOf(RuleParser().parse("1 onion")),
                    )
                assertTrue("${next.recipe.id}", next.recipe.id > 57)
            } finally {
                fresh.close()
            }
        }

    @Test
    fun anItemMergedTwiceStillAnswersToItsFirstNumber() =
        runBlocking {
            val a = r.repo.manualAdd("oat milk", one, null)
            r.repo.manualAdd("almond milk", one, null)
            r.repo.swapItem(a, "almond milk")
            val first = r.repo.snapshot().liveItems.single()
            r.repo.manualAdd("milk", one, null)
            r.repo.swapItem(first.id, "milk")
            val l = r.repo.snapshot()
            assertEquals("cat:milk", l.liveItems.single().mergeKey)
            // The watch may still hold either row.
            assertEquals(l.liveItems.single().id, l.resolve(a)?.id)
            assertEquals(l.liveItems.single().id, l.resolve(first.id)?.id)
        }
}
