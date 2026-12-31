package com.robert4lyf.hypershop.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robert4lyf.hypershop.core.model.QtyBase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** "Ready to cook": the recipes everything has been bought for, until they are cooked. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReadyToCookTest {
    @get:Rule val r = DbRule()

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    private val planner by lazy { Planner(r.repo) }

    private suspend fun onList(
        title: String,
        vararg lines: String,
    ): String = r.save(title, *lines).also { checkNotNull(planner.addToList(it)) }

    private suspend fun buy(vararg keys: String) {
        val l = r.repo.snapshot()
        for (k in keys) r.repo.tick(l.itemByKey("cat:$k")!!.id)
        r.now += 1000
    }

    private suspend fun ready() = r.db.dao().recipeNotes().filter { it.readySince != null }.map { it.libraryKey }.toSet()

    @Test
    fun aFinishedShopMarksTheRecipesWithNothingLeftToBuy() =
        runBlocking {
            val stew = onList("Stew", "2 onions", "3 carrots")
            val soup = onList("Soup", "1 onion", "2 leeks")
            r.repo.manualAdd("milk", QtyBase.PRESENCE, null)
            buy("onion", "carrot", "milk")
            assertEquals("not until the shop is finished", emptySet<String>(), ready())
            val first = r.repo.finish()
            assertEquals(1, first.ready)
            assertEquals(setOf(stew), ready())
            r.repo.undoFinish(first)
            assertEquals(emptySet<String>(), ready())
            assertEquals(1, r.repo.finish().ready)
            // The leeks on another trip: the soup is ready then, and the stew keeps the day it was.
            val since = r.repo.recipeNote(stew)!!.readySince
            buy("leek")
            val second = r.repo.finish()
            assertEquals(1, second.ready)
            assertEquals(setOf(stew, soup), ready())
            assertEquals(since, r.repo.recipeNote(stew)!!.readySince)
            r.repo.undoFinish(second)
            assertEquals(setOf(stew), ready())
        }

    @Test
    fun takingTheRestOffMakesReadyWhatWaitedForNothingElse() =
        runBlocking {
            val stew = onList("Stew", "2 onions", "3 carrots")
            // Nothing of this one was bought: taken off, it isn't ready.
            onList("Soup", "2 leeks")
            buy("onion")
            val finished = r.repo.finish()
            assertEquals(0, finished.ready)
            val (gone, ready) = r.repo.takeOffLeft(finished)
            assertEquals(1, ready)
            assertEquals(setOf(stew), ready())
            r.repo.undoRemoveUnbought(gone!!)
            r.repo.undoFinish(finished)
            assertEquals(emptySet<String>(), ready())
            assertEquals(3, r.repo.snapshot().liveItems.size)
        }

    @Test
    fun cookedClearsItAndUndoBringsItBack() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            r.repo.setRating(stew, 4)
            buy("onion")
            r.repo.finish()
            val since = r.repo.recipeNote(stew)!!.readySince
            r.now += 5000
            val before = r.repo.markCooked(stew)!!
            assertEquals(emptySet<String>(), ready())
            // The second of two taps changes nothing: the first one's Undo still brings it back.
            assertNull(r.repo.markCooked(stew))
            r.repo.undoCooked(stew, before)
            assertEquals(since, r.repo.recipeNote(stew)!!.readySince)
            assertNull(r.repo.recipeNote(stew)!!.lastCookedAt)
            assertEquals(4, r.repo.recipeNote(stew)!!.rating)
        }

    /** Marked by hand and cooked before the shop was finished: finishing it doesn't bring it back. Shopped for again, it does. */
    @Test
    fun cookedBeforeTheShopIsFinishedStaysCooked() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            buy("onion")
            r.repo.markReady(stew)
            assertEquals(setOf(stew), ready())
            r.now += 1000
            r.repo.markCooked(stew)
            r.now += 1000
            assertEquals(0, r.repo.finish().ready)
            assertEquals(emptySet<String>(), ready())
            r.now += 1000
            checkNotNull(planner.addToList(stew))
            buy("onion")
            assertEquals(1, r.repo.finish().ready)
            assertEquals(setOf(stew), ready())
        }

    /** The other half of it is swiped away between shops, or cleared with the rest: nothing is left to buy for it. */
    @Test
    fun theRestTakenOffAfterTheShopMakesItReadyToo() =
        runBlocking {
            val stew = onList("Stew", "2 onions", "3 carrots")
            onList("Soup", "2 leeks")
            buy("onion")
            r.repo.finish()
            assertEquals(emptySet<String>(), ready())
            val carrots = r.repo.snapshot().itemByKey("cat:carrot")!!.id
            r.now += 1000
            val swiped = r.repo.removeUnbought(carrots)!!
            assertEquals(setOf(stew), ready())
            r.now += 1000
            assertTrue(r.repo.undoRemoveUnbought(swiped))
            assertEquals(emptySet<String>(), ready())
            for (off in listOf<suspend () -> Long>({ r.repo.softDelete(carrots) }, { r.repo.clearAll() })) {
                r.now += 1000
                val stamp = off()
                assertEquals(setOf(stew), ready())
                r.now += 1000
                r.repo.undoDelete(stamp)
                assertEquals(emptySet<String>(), ready())
            }
        }

    /** Bought before the app had the mark, and long eaten: buying or taking off something else doesn't bring them up. */
    @Test
    fun whatWasBoughtBeforeThereWasAMarkIsLeftAlone() =
        runBlocking {
            onList("Stew", "2 onions", "3 carrots")
            buy("onion", "carrot")
            r.repo.finish()
            r.db.openHelper.writableDatabase.execSQL("DELETE FROM RecipeNote")
            r.now += 1000
            val milk = r.repo.manualAdd("milk", QtyBase.PRESENCE, null)
            r.repo.removeUnbought(milk)
            assertEquals(emptySet<String>(), ready())
            r.repo.manualAdd("milk", QtyBase.PRESENCE, null)
            buy("milk")
            assertEquals(0, r.repo.finish().ready)
            assertEquals(emptySet<String>(), ready())
        }

    /** Ticked and not finished, then the list cleared to start again, or the row deleted: nothing was bought for it yet. */
    @Test
    fun clearingTheListInTheShopIsNotFinishingIt() =
        runBlocking {
            onList("Stew", "2 onions", "3 carrots")
            buy("onion")
            r.repo.undoDelete(r.repo.clearAll().also { assertEquals(emptySet<String>(), ready()) })
            r.repo.softDelete(r.repo.snapshot().itemByKey("cat:onion")!!.id)
            assertEquals(emptySet<String>(), ready())
        }

    /** [hunt-23] Added, one thing of it ticked while "Undo" showed, and undone: it is off the list, and Finish doesn't call it ready. */
    @Test
    fun anAddUndoneAfterATickIsNotReadyToCook() =
        runBlocking {
            val stew = r.save("Stew", "2 onions", "3 carrots")
            val added = planner.addToList(stew) as com.robert4lyf.hypershop.core.merge.ApplyResult.Applied
            buy("onion")
            planner.takeBack(added.useId)
            assertEquals(emptyList<Long>(), r.repo.usesOnList().map { it.useId })
            assertEquals(0, r.repo.finish().ready)
            assertEquals(emptySet<String>(), ready())
        }

    /** [hunt-23] The same in the shop with the ticked row wanted by another recipe too: "Clear all" and a swipe are not Finish. */
    @Test
    fun clearingWithATickedRowPartlyBoughtIsNotFinishingEither() =
        runBlocking {
            onList("Stew", "2 onions", "3 carrots")
            buy("onion")
            onList("Soup", "1 onion", "2 leeks")
            r.repo.removeUnbought(r.repo.snapshot().itemByKey("cat:carrot")!!.id)
            assertEquals(emptySet<String>(), ready())
            r.repo.clearAll()
            assertEquals(emptySet<String>(), ready())
        }

    /** Made without the carrots that weren't to be had: buying them next week isn't that stew again. */
    @Test
    fun cookedWithoutTheLastThingStaysCooked() =
        runBlocking {
            val stew = onList("Stew", "2 onions", "3 carrots")
            buy("onion")
            r.repo.finish()
            r.repo.markReady(stew)
            r.now += 1000
            r.repo.markCooked(stew)
            r.now += 1000
            buy("carrot")
            assertEquals(0, r.repo.finish().ready)
            assertEquals(emptySet<String>(), ready())
        }

    /** Mid-shop it is finishing that says so. */
    @Test
    fun theRestTakenOffInTheShopWaitsForFinish() =
        runBlocking {
            val stew = onList("Stew", "2 onions", "3 carrots")
            buy("onion")
            r.repo.removeUnbought(r.repo.snapshot().itemByKey("cat:carrot")!!.id)
            assertEquals(emptySet<String>(), ready())
            assertEquals(1, r.repo.finish().ready)
            assertEquals(setOf(stew), ready())
        }

    /** Finish on a trip that bought nothing for the stew, "Remove them" after it: the stew waits for nothing either. */
    @Test
    fun whatALaterShopTakesOffCountsForAnEarlierOne() =
        runBlocking {
            val stew = onList("Stew", "2 onions", "3 carrots")
            buy("onion")
            r.repo.finish()
            r.now += 1000
            r.repo.manualAdd("milk", QtyBase.PRESENCE, null)
            buy("milk")
            val second = r.repo.finish()
            assertEquals(0, second.ready)
            assertEquals(1, r.repo.takeOffLeft(second).second)
            assertEquals(setOf(stew), ready())
        }

    /** Its onions share a row with another recipe's that are still to buy: the row stays, and the stew is ready. */
    @Test
    fun aRowSharedWithSomethingStillToBuyDoesNotHoldItBack() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            buy("onion")
            onList("Soup", "1 onion", "2 leeks")
            buy("leek")
            assertEquals(1, r.repo.finish().ready)
            assertEquals(setOf(stew), ready())
        }

    /** On next week's list before last week's is cooked: cooking that doesn't stop the next shop making it ready. */
    @Test
    fun cookedWithTheNextOneAlreadyOnTheList() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            buy("onion")
            r.repo.finish()
            r.now += 1000
            checkNotNull(planner.addToList(stew))
            r.now += 1000
            r.repo.markCooked(stew)
            r.now += 1000
            buy("onion")
            assertEquals(1, r.repo.finish().ready)
            assertEquals(setOf(stew), ready())
        }

    /** Deleted from Recipes and saved again weeks later, it isn't ready from before; Undo of the delete keeps it ready. */
    @Test
    fun deletingTheRecipeClearsIt() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            r.repo.setRating(stew, 4)
            r.repo.markReady(stew)
            val removed = r.repo.removeFromLibrary(stew)!!
            assertEquals(emptySet<String>(), ready())
            r.repo.restoreToLibrary(removed)
            assertEquals(setOf(stew), ready())
            r.repo.removeFromLibrary(stew)
            r.save("Stew", "2 onions")
            assertEquals(emptySet<String>(), ready())
            assertEquals(4, r.repo.recipeNote(stew)!!.rating)
        }

    @Test
    fun aRecipeDeletedFromTheLibraryIsNotMarked() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            r.repo.removeFromLibrary(stew)
            buy("onion")
            assertEquals(0, r.repo.finish().ready)
        }

    @Test
    fun itGoesThroughABackup() =
        runBlocking {
            val stew = onList("Stew", "2 onions")
            r.repo.markReady(stew)
            val b = r.repo.exportBackup()
            val fresh = DbRule().also { it.open() }
            try {
                val marker =
                    EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "ready-marker"))
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(b, marker))
                assertEquals(r.repo.recipeNote(stew)!!.readySince, fresh.repo.recipeNote(stew)!!.readySince)
            } finally {
                fresh.close()
            }
        }

    @Test
    fun v20AddsItAndKeepsTheNotes() {
        helper.createDatabase("ready.db", 19).apply {
            execSQL("INSERT INTO RecipeNote (libraryKey, rating, updatedAt, timesCooked) VALUES ('k', 5, 1, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("ready.db", 20, true, HyperShopDatabase.MIGRATION_19_20)
        val c = db.query("SELECT rating, readySince FROM RecipeNote")
        assertTrue(c.moveToFirst())
        assertEquals(5, c.getInt(0))
        assertTrue(c.isNull(1))
        c.close()
        db.close()
    }
}
