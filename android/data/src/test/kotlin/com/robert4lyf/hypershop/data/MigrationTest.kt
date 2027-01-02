package com.robert4lyf.hypershop.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * v1 → v2 (the recipe library) and v2 → v3 (book and page), each from an opened
 * install, which has the live-key index that isn't in Room's schema (KNOWN_ISSUES #9).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    @Test
    fun schemaTwelveKeepsTheSharedArrangementAtBothStores() {
        helper.createDatabase(name, 12).apply {
            execSQL("INSERT INTO StoreProfile (id,name) VALUES (1,'Local'),(2,'Weekend')")
            execSQL("INSERT INTO ShelfRank (`key`,rank) VALUES ('g:PRODUCE:Herbs',7)")
            close()
        }
        val db =
            helper.runMigrationsAndValidate(
                name,
                20,
                true,
                HyperShopDatabase.MIGRATION_12_13,
                HyperShopDatabase.MIGRATION_13_14,
                HyperShopDatabase.MIGRATION_14_15,
                HyperShopDatabase.MIGRATION_15_16,
                HyperShopDatabase.MIGRATION_16_17,
                HyperShopDatabase.MIGRATION_17_18,
                HyperShopDatabase.MIGRATION_18_19,
                HyperShopDatabase.MIGRATION_19_20,
            )
        val rows = db.query("SELECT storeId,rank FROM ShelfRank ORDER BY storeId")
        assertTrue(rows.moveToFirst())
        assertEquals(1L, rows.getLong(0))
        assertEquals(7, rows.getInt(1))
        assertTrue(rows.moveToNext())
        assertEquals(2L, rows.getLong(0))
        assertEquals(7, rows.getInt(1))
        rows.close()
        db.close()
    }

    @Test
    fun recipesOnTheListJoinTheLibraryAndTheLiveKeyIndexSurvives() {
        helper.createDatabase(name, 1).apply {
            // As a real v1 install has it: made in onCreate, outside Room's schema.
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL("INSERT INTO Recipe VALUES (1,'https://example.com/chilli','Chilli',4,'METRIC',100,'WEB','RULES',NULL,0)")
            execSQL("INSERT INTO Recipe VALUES (2,NULL,'Soup',2,'METRIC',200,'WEB','RULES',NULL,0)")
            execSQL("INSERT INTO Recipe VALUES (3,NULL,'Never added',2,'METRIC',300,'WEB','RULES',NULL,0)")
            execSQL("INSERT INTO RecipeUse VALUES (10,1,'RECIPE',4,500,NULL)")
            execSQL("INSERT INTO RecipeUse VALUES (11,1,'RECIPE',4,700,NULL)")
            execSQL("INSERT INTO RecipeUse VALUES (12,2,'RECIPE',2,600,800)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 2, true, HyperShopDatabase.MIGRATION_1_2)
        val c = db.query("SELECT id, lastAddedAt, libraryKey FROM Recipe ORDER BY id")
        val rows = ArrayList<Triple<Long, Long?, String?>>()
        while (c.moveToNext()) rows += Triple(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.getString(2))
        c.close()
        assertEquals(Triple(1L, 700L, "https://example.com/chilli"), rows[0])
        assertEquals(Triple(2L, 600L, "r:2"), rows[1])
        assertNull(rows[2].second)
        db.close()
        // Opened by the app: onOpen makes the live-key index again.
        val room =
            Room.databaseBuilder(ApplicationProvider.getApplicationContext(), HyperShopDatabase::class.java, name)
                .addCallback(HyperShopDatabase.CALLBACK)
                .addMigrations(
                    HyperShopDatabase.MIGRATION_1_2,
                    HyperShopDatabase.MIGRATION_2_3,
                    HyperShopDatabase.MIGRATION_3_4,
                    HyperShopDatabase.MIGRATION_4_5,
                    HyperShopDatabase.MIGRATION_5_6,
                    HyperShopDatabase.MIGRATION_6_7,
                    HyperShopDatabase.MIGRATION_7_8,
                    HyperShopDatabase.MIGRATION_8_9,
                    HyperShopDatabase.MIGRATION_9_10,
                    HyperShopDatabase.MIGRATION_10_11,
                    HyperShopDatabase.MIGRATION_11_12,
                    HyperShopDatabase.MIGRATION_12_13,
                    HyperShopDatabase.MIGRATION_13_14,
                    HyperShopDatabase.MIGRATION_14_15,
                    HyperShopDatabase.MIGRATION_15_16,
                    HyperShopDatabase.MIGRATION_16_17,
                    HyperShopDatabase.MIGRATION_17_18,
                    HyperShopDatabase.MIGRATION_18_19,
                    HyperShopDatabase.MIGRATION_19_20,
                    HyperShopDatabase.MIGRATION_20_21,
                    HyperShopDatabase.MIGRATION_21_22,
                    HyperShopDatabase.MIGRATION_22_23,
                    HyperShopDatabase.MIGRATION_23_24,
                    HyperShopDatabase.MIGRATION_24_25,
                )
                .allowMainThreadQueries()
                .build()
        val idx =
            room.openHelper.readableDatabase
                .query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_Item_mergeKey_live'")
        assertTrue(idx.moveToFirst())
        idx.close()
        room.close()
    }

    @Test
    fun anOpenedV2InstallUpgradesWithTheLiveKeyIndexInPlace() {
        helper.createDatabase(name, 2).apply {
            // As a real v2 install has it once opened: onOpen made the index, outside Room's schema.
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL("INSERT INTO Meta VALUES (1, 7, 12, 'old', 'marker', 99)")
            execSQL("INSERT INTO Item VALUES (1,'cat:onion','onion','onion','onion','PRODUCE',0,1,NULL,0)")
            close()
        }
        // Opened by the app: Room runs 2 → 3, then checks Item against its schema.
        val room =
            Room.databaseBuilder(ApplicationProvider.getApplicationContext(), HyperShopDatabase::class.java, name)
                .addCallback(HyperShopDatabase.CALLBACK)
                .addMigrations(
                    HyperShopDatabase.MIGRATION_1_2,
                    HyperShopDatabase.MIGRATION_2_3,
                    HyperShopDatabase.MIGRATION_3_4,
                    HyperShopDatabase.MIGRATION_4_5,
                    HyperShopDatabase.MIGRATION_5_6,
                    HyperShopDatabase.MIGRATION_6_7,
                    HyperShopDatabase.MIGRATION_7_8,
                    HyperShopDatabase.MIGRATION_8_9,
                    HyperShopDatabase.MIGRATION_9_10,
                    HyperShopDatabase.MIGRATION_10_11,
                    HyperShopDatabase.MIGRATION_11_12,
                    HyperShopDatabase.MIGRATION_12_13,
                    HyperShopDatabase.MIGRATION_13_14,
                    HyperShopDatabase.MIGRATION_14_15,
                    HyperShopDatabase.MIGRATION_15_16,
                    HyperShopDatabase.MIGRATION_16_17,
                    HyperShopDatabase.MIGRATION_17_18,
                    HyperShopDatabase.MIGRATION_18_19,
                    HyperShopDatabase.MIGRATION_19_20,
                    HyperShopDatabase.MIGRATION_20_21,
                    HyperShopDatabase.MIGRATION_21_22,
                    HyperShopDatabase.MIGRATION_22_23,
                    HyperShopDatabase.MIGRATION_23_24,
                    HyperShopDatabase.MIGRATION_24_25,
                )
                .allowMainThreadQueries()
                .build()
        val meta = runBlocking { room.dao().meta() }
        assertEquals(MetaEntity(1, 7, 12, "old", "marker", 99), meta)
        assertEquals(1, runBlocking { room.dao().items() }.size)
        val idx =
            room.openHelper.readableDatabase
                .query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_Item_mergeKey_live'")
        assertTrue(idx.moveToFirst())
        idx.close()
        room.close()
    }

    @Test
    fun aCookbookRecipeGetsABookAndPage() {
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO Recipe VALUES (1,NULL,'Soup',2,'METRIC',200,'WEB','CLAUDE',NULL,0,300,'r:1')")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 3, true, HyperShopDatabase.MIGRATION_2_3)
        db.execSQL("UPDATE Recipe SET book = 'Simple', page = '142' WHERE id = 1")
        val c = db.query("SELECT title, libraryKey, book, page FROM Recipe")
        assertTrue(c.moveToFirst())
        assertEquals(listOf("Soup", "r:1", "Simple", "142"), (0..3).map { c.getString(it) })
        c.close()
        db.close()
    }

    @Test
    fun theHandAddedNameStartsUnset() {
        helper.createDatabase(name, 3).apply {
            execSQL("INSERT INTO Meta VALUES (1, 7, 12, 'old', 'marker', 99)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 4, true, HyperShopDatabase.MIGRATION_3_4)
        val c = db.query("SELECT listRev, manualTitle FROM Meta")
        assertTrue(c.moveToFirst())
        assertEquals(12L, c.getLong(0))
        assertTrue(c.isNull(1))
        c.close()
        db.close()
    }

    @Test
    fun recipesOnTheListBecomeMealsPlannedForTheWeekTheyWereAdded() {
        val zone = java.time.ZoneId.systemDefault()

        fun at(
            y: Int,
            m: Int,
            d: Int,
        ) = java.time.LocalDate.of(y, m, d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO Meta VALUES (1, 7, 12, 'old', 'marker', 99, NULL)")
            execSQL(
                "INSERT INTO Recipe VALUES (1,'https://example.com/chilli','Chilli',4,'METRIC',100,'WEB','RULES',NULL,0,1," +
                    "'https://example.com/chilli',NULL,NULL)",
            )
            execSQL("INSERT INTO Recipe VALUES (2,NULL,'Soup',NULL,'METRIC',200,'WEB','RULES',NULL,0,2,'r:2',NULL,NULL)")
            execSQL("INSERT INTO Recipe VALUES (3,NULL,'Old',2,'METRIC',300,'WEB','RULES',NULL,0,3,'r:3',NULL,NULL)")
            // Chilli twice this week (Wednesday and Thursday), soup the week before, an archived one, and the hand-added use.
            execSQL("INSERT INTO RecipeUse VALUES (10,1,'RECIPE',6,${at(2026, 10, 21)},NULL)")
            execSQL("INSERT INTO RecipeUse VALUES (11,1,'RECIPE',4,${at(2026, 10, 22)},NULL)")
            execSQL("INSERT INTO RecipeUse VALUES (12,2,'RECIPE',2,${at(2026, 10, 14)},NULL)")
            execSQL("INSERT INTO RecipeUse VALUES (13,3,'RECIPE',2,${at(2026, 10, 1)},${at(2026, 10, 9)})")
            execSQL("INSERT INTO RecipeUse VALUES (14,NULL,'MANUAL',1,${at(2026, 10, 20)},NULL)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 5, true, HyperShopDatabase.MIGRATION_4_5)
        val c = db.query("SELECT weekStart, libraryKey, servings, position, useId FROM PlannedMeal ORDER BY useId")
        val rows = ArrayList<List<Any?>>()
        while (c.moveToNext()) {
            rows += listOf(c.getLong(0), c.getString(1), if (c.isNull(2)) null else c.getInt(2), c.getInt(3), c.getLong(4))
        }
        c.close()
        val thisWeek = java.time.LocalDate.of(2026, 10, 19).toEpochDay()
        val lastWeek = java.time.LocalDate.of(2026, 10, 12).toEpochDay()
        assertEquals(
            listOf(
                listOf(thisWeek, "https://example.com/chilli", 6, 0, 10L),
                listOf(thisWeek, "https://example.com/chilli", 4, 1, 11L),
                // Soup doesn't say what it serves: no servings to keep.
                listOf(lastWeek, "r:2", null, 0, 12L),
            ),
            rows,
        )
        // Nothing on the list was touched.
        val uses = db.query("SELECT COUNT(*) FROM RecipeUse")
        uses.moveToFirst()
        assertEquals(5, uses.getInt(0))
        uses.close()
        db.close()
    }

    @Test
    fun aNoteKeepsItsStarsAndStartsUncookedAtV10() {
        helper.createDatabase(name, 9).apply {
            execSQL(
                "INSERT INTO RecipeNote (libraryKey, rating, notes, photo, photoUrl, updatedAt, orphanedAt) " +
                    "VALUES ('r:1', 4, 'more chilli', NULL, NULL, 5, NULL)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 10, true, HyperShopDatabase.MIGRATION_9_10)
        val c = db.query("SELECT rating, timesCooked, lastCookedAt FROM RecipeNote WHERE libraryKey = 'r:1'")
        assertTrue(c.moveToFirst())
        assertEquals(4, c.getInt(0))
        assertEquals(0, c.getInt(1))
        assertTrue(c.isNull(2))
        c.close()
        db.close()
    }

    @Test
    fun aV1InstallReachesTheMealLogWithEveryMigrationInOrder() {
        helper.createDatabase(name, 1).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL("INSERT INTO Recipe VALUES (1,'https://example.com/chilli','Chilli',4,'METRIC',100,'WEB','RULES',NULL,0)")
            execSQL("INSERT INTO RecipeUse VALUES (10,1,'RECIPE',4,500,NULL)")
            close()
        }
        val all =
            arrayOf(
                HyperShopDatabase.MIGRATION_1_2,
                HyperShopDatabase.MIGRATION_2_3,
                HyperShopDatabase.MIGRATION_3_4,
                HyperShopDatabase.MIGRATION_4_5,
                HyperShopDatabase.MIGRATION_5_6,
                HyperShopDatabase.MIGRATION_6_7,
                HyperShopDatabase.MIGRATION_7_8,
                HyperShopDatabase.MIGRATION_8_9,
                HyperShopDatabase.MIGRATION_9_10,
                HyperShopDatabase.MIGRATION_10_11,
                HyperShopDatabase.MIGRATION_11_12,
                HyperShopDatabase.MIGRATION_12_13,
                HyperShopDatabase.MIGRATION_13_14,
                HyperShopDatabase.MIGRATION_14_15,
                HyperShopDatabase.MIGRATION_15_16,
                HyperShopDatabase.MIGRATION_16_17,
                HyperShopDatabase.MIGRATION_17_18,
                HyperShopDatabase.MIGRATION_18_19,
                HyperShopDatabase.MIGRATION_19_20,
                HyperShopDatabase.MIGRATION_20_21,
                HyperShopDatabase.MIGRATION_21_22,
                HyperShopDatabase.MIGRATION_22_23,
                HyperShopDatabase.MIGRATION_23_24,
                HyperShopDatabase.MIGRATION_24_25,
            )
        // Room's own check of every table against the exported v25 schema.
        val db = helper.runMigrationsAndValidate(name, 25, true, *all)
        val expected =
            listOf(
                "Recipe" to 1,
                "RecipeUse" to 1,
                "PlannedMeal" to 1,
                "MealLog" to 0,
                "FreezerEntry" to 0,
                "HealthSharing" to 0,
                "HealthLedger" to 0,
                "CookedBatch" to 0,
            )
        for ((table, rows) in expected) {
            db.query("SELECT COUNT(*) FROM $table").use {
                it.moveToFirst()
                assertEquals(table, rows, it.getInt(0))
            }
        }
        db.close()
        // Opened by the app itself, as an upgraded install is: the log can be written and read.
        val room =
            Room.databaseBuilder(ApplicationProvider.getApplicationContext(), HyperShopDatabase::class.java, name)
                .addCallback(HyperShopDatabase.CALLBACK)
                .addMigrations(*all)
                .allowMainThreadQueries()
                .build()
        runBlocking {
            val row = MealLogEntity("meal-0001", "OTHER", "Toast", 20_000, 480, 0, "Europe/London", "1", "{}", createdAt = 1, updatedAt = 1)
            room.dao().insertMealLog(row)
            assertEquals(listOf(row), room.dao().allMealLog())
            assertEquals("https://example.com/chilli", room.dao().allRecipes().single().libraryKey)
        }
        room.close()
    }

    @Test
    fun v23GainsHealthSharingOffWithNothingMarkedAndEveryMealAsItWas() {
        helper.createDatabase(name, 23).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL(
                "INSERT INTO MealLog (id, kind, name, day, minute, offsetSeconds, zone, portions, snapshot, libraryKey, version, " +
                    "createdAt, updatedAt, deletedAt) VALUES ('meal-0001', 'OTHER', 'Toast', 20000, 480, 0, 'Europe/London', " +
                    "'3/2', '{}', NULL, 3, 10, 30, NULL)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 24, true, HyperShopDatabase.MIGRATION_23_24)
        db.query("SELECT id, portions, version, createdAt, updatedAt FROM MealLog").use {
            assertTrue(it.moveToFirst())
            assertEquals(listOf("meal-0001", "3/2", "3", "10", "30"), (0..4).map { i -> it.getString(i) })
            assertFalse(it.moveToNext())
        }
        // Nobody is sharing anything because the app was updated: no row says so, and no meal is marked.
        for (table in listOf("HealthSharing", "HealthLedger")) {
            db.query("SELECT COUNT(*) FROM $table").use {
                it.moveToFirst()
                assertEquals(table, 0, it.getInt(0))
            }
        }
        db.close()
        val room =
            Room.databaseBuilder(ApplicationProvider.getApplicationContext(), HyperShopDatabase::class.java, name)
                .addCallback(HyperShopDatabase.CALLBACK)
                .addMigrations(HyperShopDatabase.MIGRATION_23_24, HyperShopDatabase.MIGRATION_24_25)
                .allowMainThreadQueries()
                .build()
        runBlocking {
            assertNull(room.dao().healthSharing())
            val share = HealthShare(ListRepository(room), FakeHealthStore())
            assertFalse(share.enabled())
            assertEquals(SyncResult.OFF, share.sync())
            // And it can be turned on, on an upgraded install, and mark a meal.
            assertTrue(share.enable())
            room.dao().putHealthLedger(HealthLedgerEntity(mealId = "meal-0001", pending = true))
            assertEquals(1, room.dao().allHealthLedger().size)
        }
        room.close()
    }

    @Test
    fun v24GainsBatchesWithNoneBegunAndEveryMealOfNone() {
        helper.createDatabase(name, 24).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            for ((id, deleted) in listOf("meal-0001" to "NULL", "meal-0002" to "40")) {
                execSQL(
                    "INSERT INTO MealLog (id, kind, name, day, minute, offsetSeconds, zone, portions, snapshot, libraryKey, version, " +
                        "createdAt, updatedAt, deletedAt) VALUES ('$id', 'RECIPE', 'Cake', 20000, 480, 0, 'Europe/London', " +
                        "'3/2', '{\"kept\":1}', 'https://example.com/cake', 3, 10, 30, $deleted)",
                )
            }
            execSQL("INSERT INTO FreezerEntry (id, libraryKey, name, portions, frozenOn, batch) VALUES (7, NULL, 'Stock', 2, 20000, NULL)")
            execSQL(
                "INSERT INTO FreezerEntry (id, libraryKey, name, portions, frozenOn, batch) " +
                    "VALUES (8, 'https://example.com/cake', 'Cake', 3, 20001, '{\"kept\":2}')",
            )
            execSQL("INSERT INTO HealthSharing (id, enabled, generation) VALUES (1, 1, 4)")
            execSQL(
                "INSERT INTO HealthLedger (mealId, pending, insertOnly, owned, hc, failures, retryAt) " +
                    "VALUES ('meal-0001', 0, 0, 1, 'NONE', 0, 0)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 25, true, HyperShopDatabase.MIGRATION_24_25)
        // Nothing is worked out from what was logged before: no batch, and no meal put into one.
        db.query("SELECT COUNT(*) FROM CookedBatch").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
        db.query("SELECT id, portions, snapshot, libraryKey, version, updatedAt, deletedAt, batchId FROM MealLog ORDER BY id").use {
            assertTrue(it.moveToFirst())
            val kept = listOf("meal-0001", "3/2", "{\"kept\":1}", "https://example.com/cake", "3", "30")
            assertEquals(kept, (0..5).map { i -> it.getString(i) })
            assertTrue(it.isNull(6))
            assertTrue(it.isNull(7))
            assertTrue(it.moveToNext())
            assertEquals(40, it.getInt(6))
            assertTrue(it.isNull(7))
            assertFalse(it.moveToNext())
        }
        // Nor is anything in the freezer said to have come out of one.
        db.query("SELECT id, libraryKey, name, portions, frozenOn, batch, batchId FROM FreezerEntry ORDER BY id").use {
            it.moveToFirst()
            assertEquals(listOf("7", null, "Stock", "2", "20000", null, null), (0..6).map { i -> it.getString(i) })
            it.moveToNext()
            val cake = listOf("8", "https://example.com/cake", "Cake", "3", "20001", "{\"kept\":2}", null)
            assertEquals(cake, (0..6).map { i -> it.getString(i) })
            assertFalse(it.moveToNext())
        }
        // Sharing is as it was, and no meal is marked to be sent again.
        db.query("SELECT (SELECT generation FROM HealthSharing), (SELECT SUM(pending) FROM HealthLedger)").use {
            it.moveToFirst()
            assertEquals(listOf(4, 0), (0..1).map { i -> it.getInt(i) })
        }
        db.close()
    }

    @Test
    fun aV1InstallMigratesAllTheWayToTheCurrentSchema() {
        helper.createDatabase(name, 1).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL("INSERT INTO Recipe VALUES (1,'https://example.com/chilli','Chilli',4,'METRIC',100,'WEB','RULES',NULL,0)")
            execSQL("INSERT INTO RecipeUse VALUES (10,1,'RECIPE',4,500,NULL)")
            close()
        }
        val db =
            helper.runMigrationsAndValidate(
                name,
                5,
                true,
                HyperShopDatabase.MIGRATION_1_2,
                HyperShopDatabase.MIGRATION_2_3,
                HyperShopDatabase.MIGRATION_3_4,
                HyperShopDatabase.MIGRATION_4_5,
            )
        val c = db.query("SELECT libraryKey, useId FROM PlannedMeal")
        assertTrue(c.moveToFirst())
        assertEquals("https://example.com/chilli", c.getString(0))
        assertEquals(10L, c.getLong(1))
        c.close()
        db.close()
    }
}
