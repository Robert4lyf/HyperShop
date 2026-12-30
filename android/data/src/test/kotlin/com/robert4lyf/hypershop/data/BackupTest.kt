package com.robert4lyf.hypershop.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.merge.ShoppingList
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Backup and restore (docs/design/simplify.md phase 4): a round trip, and every way a file is refused. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupTest {
    @get:Rule val r = DbRule()

    private val json = Json { ignoreUnknownKeys = true }

    private fun marker(): EpochMarker =
        EpochMarker(
            File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"),
        )

    /** A list with a recipe (one line at home), a hand-added item, a tick, an override, a staple and a custom aisle order. */
    private suspend fun populate(): BackupData {
        val applied = r.import("2 onions", "Salt, to taste", "200 ml milk")
        r.repo.manualAdd("eggs", QtyBase.of(Rational.of(6), null, UnitLocale.METRIC), null)
        val onion = r.repo.snapshot().itemByKey("cat:onion")!!.id
        r.repo.tick(onion)
        r.repo.moveAisle(onion, AisleCode.FROZEN, always = true)
        r.repo.setStaple("cat:milk", true)
        r.repo.setAisleOrder(AisleCode.entries.reversed())
        r.repo.arrange(com.robert4lyf.hypershop.core.merge.ShelfOrder(mapOf("g:PRODUCE:Herbs" to 0, "i:PRODUCE:Herbs:cat:dill" to 0)))
        r.repo.renameUse(applied.useId, "Sunday soup")
        r.repo.recordUsage("2026-10-20", "claude-haiku-5-5", 100, 50, 0, 0)
        return r.repo.exportBackup()
    }

    @Test
    fun aRoundTripRestoresEveryTableAndStartsANewEpoch() =
        runBlocking {
            val b = populate()
            val before = r.dump()
            val epochBefore = r.repo.listEpoch()
            // Through JSON, as the file would go.
            val text = json.encodeToString(BackupData.serializer(), b)
            val back = json.decodeFromString(BackupData.serializer(), text)
            // A different database, as on a new phone.
            val fresh = DbRule().also { it.open() }
            try {
                val m = marker()
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(back, m))
                assertEquals(before, fresh.dump())
                assertEquals(AisleCode.entries.reversed(), fresh.repo.aisleOrder())
                assertEquals(0, fresh.repo.shelfOrder().ranks["i:PRODUCE:Herbs:cat:dill"])
                assertEquals("Sunday soup", fresh.db.dao().allRecipes().single().title)
                assertEquals(1, fresh.db.dao().usage().single().calls)
                // The list is a new one to the watch: a new epoch, the marker file written to match.
                assertNotEquals(epochBefore, fresh.repo.listEpoch())
                assertEquals(fresh.db.dao().meta()!!.epochMarker, m.read())
                assertFalse(fresh.repo.checkEpoch(m))
                // The restored list keeps working: ticks, totals, the item sheet's sources.
                val l = fresh.repo.snapshot()
                assertTrue(l.isDone(l.itemByKey("cat:onion")!!.id))
                assertEquals(Rational.of(6), l.total(l.itemByKey("cat:egg")!!.id)[com.robert4lyf.hypershop.core.model.BaseKey.ITEMS])
                assertTrue(fresh.repo.untick(l.itemByKey("cat:onion")!!.id))
                assertEquals(1, fresh.repo.usesOnList().count { it.recipeId != null })
            } finally {
                fresh.close()
            }
        }

    @Test
    fun anExportAfterRowsWentForGoodStillRestores() =
        runBlocking {
            // Review A.2. A soft-deleted row hard-deleted by its use's removal left its DeletedItem row; a row
            // merged by "use instead" left an alias whose survivor then went for good at the purge.
            val applied = r.import("2 onions", "1 carrot")
            r.repo.softDelete(r.repo.snapshot().itemByKey("cat:onion")!!.id)
            r.repo.removeUse(applied.useId)
            r.repo.manualAdd("milk", QtyBase.of(Rational.ONE, null, UnitLocale.METRIC), null)
            r.repo.manualAdd("oat milk", QtyBase.of(Rational.ONE, null, UnitLocale.METRIC), null)
            r.repo.swapItem(r.repo.snapshot().itemByKey("cat:oat_milk")!!.id, "milk")
            r.repo.softDelete(r.repo.snapshot().itemByKey("cat:milk")!!.id)
            r.now += ShoppingList.SEVEN_DAYS + 1
            r.repo.purgeDeleted()
            val b = r.repo.exportBackup()
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            val fresh = DbRule().also { it.open() }
            try {
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(b, marker()))
            } finally {
                fresh.close()
            }
        }

    @Test
    fun aPageWithAnEndlessTitleStillBacksUpAndRestores() =
        runBlocking {
            // Review 2026-11-23, E: titles and links were stored as the page gave them, but a backup refuses a recipe
            // whose title or link is over 2,000 characters, so one such page made every later backup unrestorable.
            val stored =
                r.repo.storeRecipe(
                    "https://example.com/" + "a".repeat(3_000), "T".repeat(5_000), 4, UnitLocale.METRIC, "WEB",
                    com.robert4lyf.hypershop.core.model.ParsedBy.RULES, null, false,
                    listOf(com.robert4lyf.hypershop.core.parse.RuleParser().parse("2 onions")),
                )
            r.repo.apply(r.repo.preview(stored, 4, null))
            assertEquals(emptyList<String>(), r.repo.restoreBackup(r.repo.exportBackup(), marker()))
        }

    @Test
    fun amountsTheAppCouldNotShowAndTooManyStoresAreRefused() =
        runBlocking {
            // KNOWN_ISSUES #50: an unknown slot or a number that overflows in a sum passed, restored, then crashed the list.
            val b = populate()
            val c = b.contributions.first()
            val unknownSlot = b.copy(contributions = listOf(c.copy(qtyBase = """{"parts":{"x":"1"}}""")) + b.contributions.drop(1))
            assertTrue(BackupValidator.validate(unknownSlot).any { "unreadable amount" in it })
            val huge = b.copy(contributions = listOf(c.copy(qtyBase = """{"parts":{"mass":"1/4294967296"}}""")) + b.contributions.drop(1))
            assertTrue(BackupValidator.validate(huge).any { "unreadable amount" in it })
            val stores = b.copy(stores = (1L..500L).map { b.stores.first().copy(id = it) })
            assertTrue(BackupValidator.validate(stores).any { it.startsWith("stores:") })
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
        }

    /**
     * [hunt-23] Every word a row holds has a length it cannot pass. These columns had none: a file could carry megabytes
     * in a store's name or a recipe's "source", pass, and be written to the database as it stood.
     */
    @Test
    fun textTooLongForItsColumnIsRefused() =
        runBlocking {
            val pack = StorePackEntity(1, "cat:onion", """{"parts":{"mass":"500"}}""")
            val b = populate().let { it.copy(storePacks = listOf(pack)) }
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            val long = "x".repeat(2_001)

            fun recipes(change: (RecipeEntity) -> RecipeEntity) = b.copy(recipes = b.recipes.map(change))
            val tooLong =
                listOf(
                    "an item's ingredient id" to b.copy(items = b.items.map { it.copy(catalogId = long) }),
                    "a store's name" to b.copy(stores = b.stores.map { it.copy(name = long) }),
                    "a line's heading" to b.copy(lines = b.lines.map { it.copy(section = long) }),
                    "a recipe's library key" to recipes { it.copy(libraryKey = long) },
                    "a recipe's book" to recipes { it.copy(book = long) },
                    "a recipe's page" to recipes { it.copy(page = long) },
                    "a recipe's source" to recipes { it.copy(source = long) },
                    "who read a recipe" to recipes { it.copy(parsedBy = long) },
                    "a recipe's model" to recipes { it.copy(model = long) },
                    "a contribution's unit" to b.copy(contributions = b.contributions.map { it.copy(unitHint = "x".repeat(21)) }),
                    "a staple's source" to b.copy(staples = b.staples.map { it.copy(source = long) }),
                    "an override's source" to b.copy(overrides = b.overrides.map { it.copy(source = long) }),
                    // A real amount, and thirty thousand spaces after it.
                    "a pack size" to b.copy(storePacks = listOf(pack.copy(qty = pack.qty + " ".repeat(30_000)))),
                )
            for ((what, bad) in tooLong) assertTrue(what, BackupValidator.validate(bad).isNotEmpty())
            // The longest the app itself writes still passes.
            val longest =
                b.copy(
                    stores = b.stores.map { it.copy(name = "s".repeat(80)) },
                    recipes =
                        b.recipes.map {
                            it.copy(
                                libraryKey = "k".repeat(ListRepository.MAX_URL),
                                book = "b".repeat(ListRepository.MAX_BOOK),
                                page = "p".repeat(ListRepository.MAX_PAGE),
                            )
                        },
                    lines = b.lines.map { it.copy(section = "h".repeat(100)) },
                )
            assertEquals(emptyList<String>(), BackupValidator.validate(longest))
        }

    @Test
    fun aRestoreReplacesWhatWasThere() =
        runBlocking {
            val b = populate()
            // Meanwhile the phone has moved on: another list entirely.
            r.repo.clearAll()
            r.repo.manualAdd("bananas", QtyBase.of(Rational.of(3), null, UnitLocale.METRIC), null)
            assertEquals(emptyList<String>(), r.repo.restoreBackup(b, marker()))
            val l = r.repo.snapshot()
            assertEquals(null, l.itemByKey("cat:banana"))
            assertEquals(setOf("cat:onion", "cat:milk", "cat:egg"), l.liveItems.map { it.mergeKey }.toSet())
        }

    @Test
    fun aBrokenFileChangesNothing() =
        runBlocking {
            val b = populate()
            val before = r.dump()
            val epoch = r.repo.listEpoch()
            val broken =
                listOf(
                    "a contribution for a missing item" to b.copy(contributions = b.contributions.map { it.copy(itemId = 999) }),
                    "a line for a missing recipe" to b.copy(lines = b.lines.map { it.copy(recipeId = 999) }),
                    "a tick covering nothing" to b.copy(contributions = b.contributions.map { it.copy(coveredBy = 999) }),
                    "a recipe use with no recipe" to b.copy(uses = b.uses.map { it.copy(recipeId = null) }),
                    "an unknown aisle" to b.copy(items = b.items.map { it.copy(aisleCode = "BASEMENT") }),
                    "two live items with one key" to b.copy(items = b.items + b.items.first().copy(id = 777)),
                    "nextId behind the ids" to b.copy(nextId = 1),
                    "an unreadable amount" to b.copy(contributions = b.contributions.map { it.copy(qtyBase = "{not json") }),
                    "an unreadable parse" to b.copy(lines = b.lines.map { it.copy(parsedJson = "[]") }),
                    "a decision for a missing line" to b.copy(decisions = b.decisions.map { it.copy(recipeLineId = 999) }),
                    "two usage rows for one day and model" to b.copy(usage = b.usage + b.usage),
                    "two aisle order rows for one aisle" to b.copy(aisleOrder = b.aisleOrder + b.aisleOrder.first()),
                    "two aliases for one old id" to b.copy(aliases = List(2) { ItemAliasEntity(999, b.items.first().id) }),
                    "too many rows" to
                        b.copy(
                            staples =
                                (1..BackupValidator.MAX_ROWS + 1).map {
                                    StapleEntity("name:s$it", "USER")
                                },
                            items = (1..BackupValidator.MAX_ROWS + 1).map { b.items.first().copy(id = 1000L + it, mergeKey = "name:x$it") },
                        ),
                )
            for ((what, bad) in broken) {
                val problems = r.repo.restoreBackup(bad, marker())
                assertTrue(what, problems.isNotEmpty())
                assertEquals(what, before, r.dump())
                assertEquals(what, epoch, r.repo.listEpoch())
            }
        }

    @Test
    fun aBackupFromBeforeAnAisleExistedStillGetsEveryAisle() =
        runBlocking {
            val b = populate()
            val older =
                b.copy(
                    aisles = b.aisles.filter { it.code != "FREE_FROM" },
                    aisleOrder = b.aisleOrder.filter { it.aisleCode != "FREE_FROM" },
                )
            assertEquals(emptyList<String>(), r.repo.restoreBackup(older, marker()))
            assertEquals(AisleCode.entries.size, r.db.dao().aisles().size)
            assertEquals(AisleCode.FREE_FROM, r.repo.aisleOrder().last())
        }

    @Test
    fun anOlderCatalogueIsReKeyedOnRestore() =
        runBlocking {
            val b = populate()
            assertEquals(emptyList<String>(), r.repo.restoreBackup(b.copy(catalogVersion = "ancient"), marker()))
            assertEquals(r.db.dao().meta()!!.catalogVersion, com.robert4lyf.hypershop.core.catalog.CatalogLoader.default.version)
        }
}
