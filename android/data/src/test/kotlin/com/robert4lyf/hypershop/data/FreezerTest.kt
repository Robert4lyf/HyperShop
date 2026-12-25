package com.robert4lyf.hypershop.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** What is in the freezer: put in, taken out, corrected, undone, migrated and backed up. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FreezerTest {
    @get:Rule val r = DbRule()

    @get:Rule
    val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    private val today = LocalDate.of(2026, 12, 25)

    @Before
    fun up() {
        r.now = today.toEpochDay() * 24 * 60 * 60 * 1000
    }

    private suspend fun all() = r.repo.observeFreezer().first()

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    @Test
    fun portionsGoInOldestFirstAndTheSameDaysShareALine() =
        runBlocking {
            val key = r.save("Chilli", "2 onions")
            val chilli = r.repo.putInFreezer("Chilli", 4, today, key)!!
            val stock = r.repo.putInFreezer(" Chicken stock ", 2, today.minusDays(30))!!
            assertEquals(listOf(stock, chilli), all().map { it.id })
            assertEquals(FrozenFood(stock, "Chicken stock", 2, today.minusDays(30)), all().first())
            // More of it the same day joins it; another day's is a line of its own.
            assertEquals(chilli, r.repo.putInFreezer("Chilli", 2, today, key))
            assertEquals(stock, r.repo.putInFreezer("chicken STOCK", 1, today.minusDays(30)))
            assertNotNull(r.repo.putInFreezer("Chilli", 1, today.minusDays(1), key))
            assertEquals(listOf(3, 1, 6), all().map { it.portions })
            // Undo takes back what that put in, not what was there.
            r.repo.takeBackFrozen(chilli, 2)
            assertEquals(4, all().first { it.id == chilli }.portions)
        }

    @Test
    fun whatMakesNoSenseIsRefused() =
        runBlocking {
            assertNull(r.repo.putInFreezer("  ", 1, today))
            assertNull(r.repo.putInFreezer("Soup", 0, today))
            assertNull(r.repo.putInFreezer("Soup", 100, today))
            assertNull(r.repo.putInFreezer("Soup", 1, today.plusDays(2)))
            val id = r.repo.putInFreezer("Soup", 98, today)!!
            assertNull(r.repo.putInFreezer("Soup", 2, today))
            assertFalse(r.repo.editFrozen(id, " ", 1, today))
            assertFalse(r.repo.editFrozen(id, "Soup", 0, today))
            assertFalse(r.repo.editFrozen(99, "Soup", 1, today))
            assertEquals(listOf(98), all().map { it.portions })
        }

    @Test
    fun theLastPortionOutTakesItOffAndUndoBringsItBack() =
        runBlocking {
            val id = r.repo.putInFreezer("Soup", 2, today)!!
            val was = all()
            r.repo.setPortions(id, 1)
            assertEquals(1, all().single().portions)
            val last = r.repo.setPortions(id, 0)!!
            assertEquals(emptyList<FrozenFood>(), all())
            assertNull(r.repo.setPortions(id, 3))
            r.repo.restoreFrozen(last)
            assertEquals(was.map { it.copy(portions = 1) }, all())
        }

    @Test
    fun itFollowsItsRecipesNameAndOutlivesTheRecipe() =
        runBlocking {
            val key = r.save("Chilli", "2 onions")
            val id = r.repo.putInFreezer("Chilli", 4, today, key)!!
            r.repo.renameLibrary(key, "Beef chilli")
            assertEquals("Beef chilli", all().single().name)
            // Its day corrected; its name is the recipe's.
            assertTrue(r.repo.editFrozen(id, "Something else", 3, today.minusDays(7)))
            assertEquals(FrozenFood(id, "Beef chilli", 3, today.minusDays(7), key), all().single())
            r.repo.removeFromLibrary(key)
            r.repo.retireOrphanNotes(r.now)
            assertEquals(FrozenFood(id, "Beef chilli", 3, today.minusDays(7), key), all().single())
            // Nothing in the freezer is on the shopping list, or at home for it.
            assertEquals(0, r.repo.snapshot().liveItems.size)
        }

    @Test
    fun theFreezerTravelsInABackupAndABadOneIsRefused() =
        runBlocking {
            val key = r.save("Dal", "200 g red lentils")
            r.repo.putInFreezer("Dal", 4, today, key)
            r.repo.putInFreezer("Stock", 1, today.minusDays(3))
            val was = all()
            val b = r.repo.exportBackup()
            for (bad in listOf(
                b.copy(freezer = b.freezer + b.freezer),
                b.copy(freezer = b.freezer.map { it.copy(name = " ") }),
                b.copy(freezer = b.freezer.map { it.copy(portions = 0) }),
                b.copy(freezer = b.freezer.map { it.copy(portions = 100) }),
                b.copy(freezer = b.freezer.map { it.copy(frozenOn = Long.MAX_VALUE) }),
                b.copy(freezer = b.freezer.map { it.copy(libraryKey = "") }),
            )) {
                assertTrue(BackupValidator.validate(bad).isNotEmpty())
            }
            val other = DbRule().also { it.open() }
            other.repo.putInFreezer("Theirs", 1, LocalDate.ofEpochDay(1))
            assertEquals(emptyList<String>(), other.repo.restoreBackup(b, marker()))
            assertEquals(was, other.repo.observeFreezer().first())
            // A file from before the freezer: restores, and has none.
            assertEquals(emptyList<String>(), other.repo.restoreBackup(b.copy(freezer = emptyList()), marker()))
            assertEquals(emptyList<FrozenFood>(), other.repo.observeFreezer().first())
            other.close()
        }

    @Test
    fun v19AddsItAndKeepsTheCollections() {
        helper.createDatabase("freezer.db", 18).apply {
            execSQL("INSERT INTO RecipeCollection (name) VALUES ('Batch cooking')")
            close()
        }
        val db = helper.runMigrationsAndValidate("freezer.db", 19, true, HyperShopDatabase.MIGRATION_18_19)
        db.execSQL("INSERT INTO FreezerEntry (name, portions, frozenOn) VALUES ('Soup', 2, 20000)")
        val c = db.query("SELECT name FROM RecipeCollection")
        assertTrue(c.moveToFirst())
        assertEquals("Batch cooking", c.getString(0))
        c.close()
        db.close()
    }
}
