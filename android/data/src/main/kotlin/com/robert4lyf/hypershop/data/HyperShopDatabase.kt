package com.robert4lyf.hypershop.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.AisleCode

@Database(
    version = 25,
    exportSchema = true,
    entities = [
        MetaEntity::class, ItemEntity::class, ItemAliasEntity::class, RecipeEntity::class, RecipeLineEntity::class,
        RecipeUseEntity::class, TickEntity::class, ContributionEntity::class, LineDecisionEntity::class,
        ImportJobEntity::class, AisleEntity::class, StoreProfileEntity::class, AisleOrderEntity::class,
        CategoryOverrideEntity::class, StapleEntity::class, ClaudeUsageEntity::class, DeletedItemEntity::class,
        WatchInstallEntity::class, WatchOpResultEntity::class, PlannedMealEntity::class, TripEntity::class,
        TripItemEntity::class, RegularEntity::class, RecipeNoteEntity::class,
        ShelfRankEntity::class, PendingLibraryEditEntity::class, StorePackEntity::class,
        RecipeCollectionEntity::class, CollectionRecipeEntity::class, FreezerEntryEntity::class,
        NutritionUsualEntity::class, MealLogEntity::class,
        HealthSharingEntity::class, HealthLedgerEntity::class, CookedBatchEntity::class,
    ],
)
abstract class HyperShopDatabase : RoomDatabase() {
    abstract fun dao(): ListDao

    companion object {
        const val NAME = "hypershop.db"

        /** The live-key unique index: a partial index Room's annotations can't express. */
        private const val LIVE_KEY_INDEX =
            "CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL"

        /**
         * Every migration starts by dropping the live-key index. It isn't in Room's
         * schema, and Room checks the tables after a migration, so an install that
         * has been opened at the old version (onOpen made the index) would fail the
         * check on Item with it still there. [CALLBACK]'s onOpen makes it again
         * after the check (KNOWN_ISSUES #9). The RecipeUse triggers aren't checked.
         */
        private abstract class LiveKeyMigration(
            from: Int,
            to: Int,
        ) : Migration(from, to) {
            final override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_Item_mergeKey_live")
                migrateTables(db)
            }

            abstract fun migrateTables(db: SupportSQLiteDatabase)
        }

        /**
         * v2: the recipe library (Recipe.lastAddedAt, Recipe.libraryKey). Recipes already
         * on the list join it, dated by their latest use.
         */
        val MIGRATION_1_2: Migration =
            object : LiveKeyMigration(1, 2) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Recipe ADD COLUMN lastAddedAt INTEGER")
                    db.execSQL("ALTER TABLE Recipe ADD COLUMN libraryKey TEXT")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_Recipe_libraryKey ON Recipe(libraryKey)")
                    db.execSQL("UPDATE Recipe SET libraryKey = COALESCE(url, 'r:' || id)")
                    db.execSQL("UPDATE Recipe SET lastAddedAt = (SELECT MAX(addedAt) FROM RecipeUse WHERE RecipeUse.recipeId = Recipe.id)")
                }
            }

        /** v3: a cookbook recipe's book and page. */
        val MIGRATION_2_3: Migration =
            object : LiveKeyMigration(2, 3) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Recipe ADD COLUMN book TEXT")
                    db.execSQL("ALTER TABLE Recipe ADD COLUMN page TEXT")
                }
            }

        /** v4: a name for "Added by hand" (Meta.manualTitle). */
        val MIGRATION_3_4: Migration =
            object : LiveKeyMigration(3, 4) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Meta ADD COLUMN manualTitle TEXT")
                }
            }

        /**
         * v5 (Release B): the meal plan, shopping history and Buy again preferences.
         * Recipes on the list become this plan's meals, linked to their uses ([PlanSeed]).
         */
        val MIGRATION_4_5: Migration =
            object : LiveKeyMigration(4, 5) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `PlannedMeal` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`weekStart` INTEGER NOT NULL, `libraryKey` TEXT NOT NULL, `servings` INTEGER, `position` INTEGER NOT NULL, " +
                            "`useId` INTEGER, `addedAt` INTEGER NOT NULL, FOREIGN KEY(`useId`) REFERENCES `RecipeUse`(`id`) " +
                            "ON UPDATE NO ACTION ON DELETE SET NULL )",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_PlannedMeal_weekStart` ON `PlannedMeal` (`weekStart`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_PlannedMeal_useId` ON `PlannedMeal` (`useId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_PlannedMeal_libraryKey` ON `PlannedMeal` (`libraryKey`)")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `Trip` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`finishedAt` INTEGER NOT NULL)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `TripItem` (`tripId` INTEGER NOT NULL, `mergeKey` TEXT NOT NULL, " +
                            "`displayName` TEXT NOT NULL, `aisleCode` TEXT NOT NULL, `byHand` INTEGER NOT NULL, `qty` TEXT, " +
                            "`unitHint` TEXT, PRIMARY KEY(`tripId`, `mergeKey`), FOREIGN KEY(`tripId`) REFERENCES `Trip`(`id`) " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_TripItem_mergeKey` ON `TripItem` (`mergeKey`)")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `Regular` (`mergeKey` TEXT NOT NULL, `displayName` TEXT NOT NULL, " +
                            "`pinned` INTEGER NOT NULL, PRIMARY KEY(`mergeKey`))",
                    )
                    PlanSeed.fromUses(db)
                }
            }

        /** v6: a saved recipe's rating, cooking notes and photo ([RecipeNoteEntity]). */
        val MIGRATION_5_6: Migration =
            object : LiveKeyMigration(5, 6) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `RecipeNote` (`libraryKey` TEXT NOT NULL, `rating` INTEGER, `notes` TEXT, " +
                            "`photo` TEXT, `photoUrl` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`libraryKey`))",
                    )
                }
            }

        /** v7: when a recipe's notes and photo were last named by anything ([RecipeNoteEntity.orphanedAt]). */
        val MIGRATION_6_7: Migration =
            object : LiveKeyMigration(6, 7) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `RecipeNote` ADD COLUMN `orphanedAt` INTEGER")
                }
            }

        /** v8: an item set aside as not available on this trip ([ItemEntity.unavailableAt]). */
        val MIGRATION_7_8: Migration =
            object : LiveKeyMigration(7, 8) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `Item` ADD COLUMN `unavailableAt` INTEGER")
                }
            }

        /** v9: the order things are found in within an aisle, as arranged ([ShelfRankEntity]). */
        val MIGRATION_8_9: Migration =
            object : LiveKeyMigration(8, 9) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `ShelfRank` (`key` TEXT NOT NULL, `rank` INTEGER NOT NULL, PRIMARY KEY(`key`))")
                }
            }

        /** v10: "Cooked it" on a meal ([RecipeNoteEntity.timesCooked], [RecipeNoteEntity.lastCookedAt]). */
        val MIGRATION_9_10: Migration =
            object : LiveKeyMigration(9, 10) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `RecipeNote` ADD COLUMN `timesCooked` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `RecipeNote` ADD COLUMN `lastCookedAt` INTEGER")
                }
            }

        /** v11: which planned meal was cooked ([PlannedMealEntity.cookedAt]), so the card can say so. */
        val MIGRATION_10_11: Migration =
            object : LiveKeyMigration(10, 11) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `PlannedMeal` ADD COLUMN `cookedAt` INTEGER")
                }
            }

        /** v12: some of an item at home, from the cupboard check ([ItemEntity.onHand]). */
        val MIGRATION_11_12: Migration =
            object : LiveKeyMigration(11, 12) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `Item` ADD COLUMN `onHand` TEXT")
                }
            }

        /** v13: recoverable compound item edits; no existing user rows change. */
        val MIGRATION_12_13: Migration =
            object : LiveKeyMigration(12, 13) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `PendingLibraryEdit` (`id` TEXT NOT NULL, " +
                            "`payload` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    )
                }
            }

        /** v14: retain the shared shelf arrangement in every existing store; each can now differ. */
        val MIGRATION_13_14: Migration =
            object : LiveKeyMigration(13, 14) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `ShelfRank` RENAME TO `OldShelfRank`")
                    db.execSQL(
                        "CREATE TABLE `ShelfRank` (`key` TEXT NOT NULL, `rank` INTEGER NOT NULL, " +
                            "`storeId` INTEGER NOT NULL DEFAULT 1, PRIMARY KEY(`key`, `storeId`))",
                    )
                    db.execSQL(
                        "INSERT INTO `ShelfRank` (`key`, `rank`, `storeId`) SELECT o.`key`, " +
                            "o.`rank`, s.`id` FROM `OldShelfRank` o CROSS JOIN `StoreProfile` s",
                    )
                    db.execSQL("DROP TABLE `OldShelfRank`")
                }
            }

        /** v15: optional per-store pack preferences, initially empty. */
        val MIGRATION_14_15: Migration =
            object : LiveKeyMigration(14, 15) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `StorePack` (`storeId` INTEGER NOT NULL, `key` " +
                            "TEXT NOT NULL, `qty` TEXT NOT NULL, PRIMARY KEY(`storeId`, `key`))",
                    )
                }
            }

        /** v16: remember which covered amounts came from home, so they are not spent twice. */
        val MIGRATION_15_16: Migration =
            object : LiveKeyMigration(15, 16) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `Contribution` ADD COLUMN `homeUsed` TEXT")
                }
            }

        /** v17: a saved recipe keeps its method ([RecipeNoteEntity.method]). */
        val MIGRATION_16_17: Migration =
            object : LiveKeyMigration(16, 17) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `RecipeNote` ADD COLUMN `method` TEXT")
                }
            }

        /** v18: collections of saved recipes, and which recipes were put in or kept out by hand. */
        val MIGRATION_17_18: Migration =
            object : LiveKeyMigration(17, 18) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `RecipeCollection` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`name` TEXT NOT NULL, `ingredients` TEXT)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `CollectionRecipe` (`collectionId` INTEGER NOT NULL, `libraryKey` TEXT NOT NULL, " +
                            "`included` INTEGER NOT NULL, PRIMARY KEY(`collectionId`, `libraryKey`), " +
                            "FOREIGN KEY(`collectionId`) REFERENCES `RecipeCollection`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_CollectionRecipe_libraryKey` ON `CollectionRecipe` (`libraryKey`)")
                }
            }

        /** v19: what is in the freezer. */
        val MIGRATION_18_19: Migration =
            object : LiveKeyMigration(18, 19) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `FreezerEntry` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`libraryKey` TEXT, `name` TEXT NOT NULL, `portions` INTEGER NOT NULL, `frozenOn` INTEGER NOT NULL)",
                    )
                }
            }

        /** v20: since when a saved recipe is ready to cook ([RecipeNoteEntity.readySince]). */
        val MIGRATION_19_20: Migration =
            object : LiveKeyMigration(19, 20) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `RecipeNote` ADD COLUMN `readySince` INTEGER")
                }
            }

        /** v21: what you said about a saved recipe's nutrition ([RecipeNoteEntity.nutrition]); nothing is there for any yet. */
        val MIGRATION_20_21: Migration =
            object : LiveKeyMigration(20, 21) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `RecipeNote` ADD COLUMN `nutrition` TEXT")
                }
            }

        /**
         * v22: what you asked to be remembered for every recipe's nutrition ([NutritionUsualEntity]). A new table and
         * nothing else: every row there was is as it was, and nothing is remembered for anyone yet.
         */
        val MIGRATION_21_22: Migration =
            object : LiveKeyMigration(21, 22) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `NutritionUsual` (`key` TEXT NOT NULL, `entry` TEXT NOT NULL, " +
                            "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
                    )
                }
            }

        /**
         * v23: the meal log ([MealLogEntity]), and what a freezer batch held when it was frozen
         * ([FreezerEntryEntity.batch]). A new table and a new nullable column: every row there was is as it was, nothing
         * is logged for anyone, and what is already in the freezer has no batch figures, which is the truth about it.
         */
        val MIGRATION_22_23: Migration =
            object : LiveKeyMigration(22, 23) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `MealLog` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                            "`day` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `offsetSeconds` INTEGER NOT NULL, " +
                            "`zone` TEXT NOT NULL, `portions` TEXT NOT NULL, `snapshot` TEXT NOT NULL, `libraryKey` TEXT, " +
                            "`version` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                            "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_MealLog_day` ON `MealLog` (`day`)")
                    db.execSQL("ALTER TABLE `FreezerEntry` ADD COLUMN `batch` TEXT")
                }
            }

        /**
         * v24: sharing meals with Health Connect ([HealthSharingEntity], [HealthLedgerEntity]). Two new tables and
         * nothing else: every row there was is as it was, sharing is off, and no meal is marked to be shared.
         */
        val MIGRATION_23_24: Migration =
            object : LiveKeyMigration(23, 24) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `HealthSharing` (`id` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, " +
                            "`stoppedBy` TEXT, `lastSyncAt` INTEGER, `lastResult` TEXT, `verified` INTEGER, " +
                            "`generation` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `HealthLedger` (`mealId` TEXT NOT NULL, `pending` INTEGER NOT NULL, " +
                            "`insertOnly` INTEGER NOT NULL, `owned` INTEGER NOT NULL, `hc` TEXT NOT NULL, `hcVersion` INTEGER, " +
                            "`hcExport` INTEGER, `hcEnd` INTEGER, `tryOp` TEXT, `tryVersion` INTEGER, `tryExport` INTEGER, " +
                            "`tryEnd` INTEGER, " +
                            "`failures` INTEGER NOT NULL, `retryAt` INTEGER NOT NULL, `error` TEXT, `skipped` TEXT, " +
                            "PRIMARY KEY(`mealId`))",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_HealthLedger_pending` ON `HealthLedger` (`pending`)")
                }
            }

        /**
         * v25: batches of saved recipes ([CookedBatchEntity]), and which one a logged meal is of ([MealLogEntity.batchId]).
         * and which one a freezer line was moved out of ([FreezerEntryEntity.batchId]). A new table and two new nullable
         * columns: every meal and line there was is as it was, and is of no batch, because nobody said which it was of. No
         * recipe has a batch until you begin one.
         */
        val MIGRATION_24_25: Migration =
            object : LiveKeyMigration(24, 25) {
                override fun migrateTables(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `CookedBatch` (`id` TEXT NOT NULL, `libraryKey` TEXT NOT NULL, " +
                            "`number` INTEGER NOT NULL, `made` TEXT NOT NULL, `gone` TEXT NOT NULL, `snapshot` TEXT NOT NULL, " +
                            "`startedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    )
                    db.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_CookedBatch_libraryKey_number` ON `CookedBatch` (`libraryKey`, `number`)",
                    )
                    db.execSQL("ALTER TABLE `MealLog` ADD COLUMN `batchId` TEXT")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_MealLog_batchId` ON `MealLog` (`batchId`)")
                    db.execSQL("ALTER TABLE `FreezerEntry` ADD COLUMN `batchId` TEXT")
                }
            }

        /** Seeds aisles, the store and its aisle order, staples and Meta (PLAN §3.4, §4). */
        val CALLBACK =
            object : Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    // Back after a migration dropped it; a no-op otherwise.
                    db.execSQL(LIVE_KEY_INDEX)
                }

                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(LIVE_KEY_INDEX)
                    for (op in listOf("INSERT", "UPDATE")) {
                        db.execSQL(
                            "CREATE TRIGGER IF NOT EXISTS RecipeUse_kind_check_${op.lowercase()} BEFORE $op ON RecipeUse " +
                                "WHEN NEW.kind <> 'MANUAL' AND NEW.recipeId IS NULL " +
                                "BEGIN SELECT RAISE(ABORT, 'RECIPE use needs a recipeId'); END",
                        )
                    }
                    for ((i, a) in AisleCode.entries.withIndex()) {
                        db.execSQL(
                            "INSERT INTO Aisle(code, name, hidden, defaultOrder) VALUES (?, ?, 0, ?)",
                            arrayOf(a.name, a.displayName, i),
                        )
                    }
                    db.execSQL("INSERT INTO StoreProfile(id, name) VALUES (1, 'My store')")
                    for ((i, a) in AisleCode.entries.withIndex()) {
                        db.execSQL("INSERT INTO AisleOrder(storeId, aisleCode, position) VALUES (1, ?, ?)", arrayOf(a.name, i))
                    }
                    for (e in CatalogLoader.default.entries.filter { it.staple }) {
                        db.execSQL("INSERT INTO Staple(`key`, source) VALUES (?, 'SEED')", arrayOf(e.mergeKey))
                    }
                    db.execSQL(
                        "INSERT INTO Meta(id, listEpoch, listRev, catalogVersion, epochMarker, nextId) VALUES (1, ?, 1, ?, '', 1)",
                        arrayOf(EpochMarker.newEpoch(), CatalogLoader.default.version),
                    )
                }
            }

        fun build(context: Context): HyperShopDatabase =
            Room.databaseBuilder(
                context,
                HyperShopDatabase::class.java,
                NAME,
            ).addCallback(
                CALLBACK,
            ).addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18,
                MIGRATION_18_19,
                MIGRATION_19_20,
                MIGRATION_20_21,
                MIGRATION_21_22,
                MIGRATION_22_23,
                MIGRATION_23_24,
                MIGRATION_24_25,
            )
                .build()

        /**
         * Tests: [queryExecutor] can run Room's background work (invalidation
         * refresh) on the calling thread, so none outlives the test.
         */
        fun inMemory(
            context: Context,
            queryExecutor: java.util.concurrent.Executor? = null,
            /** Every SQL statement as it runs, for tests that count what a change costs. */
            onQuery: ((String) -> Unit)? = null,
        ): HyperShopDatabase =
            Room.inMemoryDatabaseBuilder(context, HyperShopDatabase::class.java)
                .addCallback(CALLBACK)
                .allowMainThreadQueries()
                .apply { queryExecutor?.let { setQueryExecutor(it) } }
                .apply { onQuery?.let { cb -> setQueryCallback({ sql, _ -> cb(sql) }, java.util.concurrent.Executor { it.run() }) } }
                .build()
    }
}
