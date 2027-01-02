package com.robert4lyf.hypershop.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ListDao {
    @Upsert
    suspend fun putStore(row: StoreProfileEntity)

    @Query("SELECT * FROM StorePack")
    suspend fun storePacks(): List<StorePackEntity>

    @Upsert
    suspend fun putStorePacks(rows: List<StorePackEntity>)

    @Query("DELETE FROM StorePack WHERE storeId = :storeId AND `key` = :key")
    suspend fun deleteStorePack(
        storeId: Long,
        key: String,
    )

    @Query("DELETE FROM StorePack")
    suspend fun clearStorePacks()

    @Query("SELECT * FROM StoreProfile ORDER BY id")
    fun observeStores(): Flow<List<StoreProfileEntity>>

    @Query("DELETE FROM ShelfRank WHERE storeId = :storeId AND `key` IN (:keys)")
    suspend fun deleteStoreShelfRanks(
        storeId: Long,
        keys: List<String>,
    )

    @Query("DELETE FROM PendingLibraryEdit")
    suspend fun clearPendingLibraryEdits()

    @Upsert
    suspend fun putPendingLibraryEdit(row: PendingLibraryEditEntity)

    @Query("SELECT * FROM PendingLibraryEdit ORDER BY id")
    suspend fun pendingLibraryEdits(): List<PendingLibraryEditEntity>

    @Query("DELETE FROM PendingLibraryEdit WHERE id = :id")
    suspend fun deletePendingLibraryEdit(id: String)

    // ---- Meta -----------------------------------------------------------------
    @Query("SELECT * FROM Meta WHERE id = 1")
    suspend fun meta(): MetaEntity?

    @Query("SELECT * FROM Meta WHERE id = 1")
    fun observeMeta(): Flow<MetaEntity?>

    @Upsert
    suspend fun putMeta(m: MetaEntity)

    // ---- whole list (read inside a transaction) -------------------------------
    @Query("SELECT * FROM Item")
    suspend fun items(): List<ItemEntity>

    @Query("SELECT * FROM RecipeUse")
    suspend fun uses(): List<RecipeUseEntity>

    @Query("SELECT * FROM Contribution ORDER BY id")
    suspend fun contributions(): List<ContributionEntity>

    // In id order: "untick" undoes the most recent tick, the last one in this list.
    @Query("SELECT * FROM Tick ORDER BY id")
    suspend fun ticks(): List<TickEntity>

    @Query("SELECT * FROM ItemAlias")
    suspend fun aliases(): List<ItemAliasEntity>

    @Upsert
    suspend fun upsertItems(rows: List<ItemEntity>)

    @Upsert
    suspend fun upsertUses(rows: List<RecipeUseEntity>)

    @Upsert
    suspend fun upsertTicks(rows: List<TickEntity>)

    @Upsert
    suspend fun upsertContributions(rows: List<ContributionEntity>)

    @Upsert
    suspend fun upsertAliases(rows: List<ItemAliasEntity>)

    @Query("DELETE FROM Contribution WHERE id IN (:ids)")
    suspend fun deleteContributions(ids: List<Long>)

    @Query("DELETE FROM Tick WHERE id IN (:ids)")
    suspend fun deleteTicks(ids: List<Long>)

    @Query("DELETE FROM RecipeUse WHERE id IN (:ids)")
    suspend fun deleteUses(ids: List<Long>)

    @Query("DELETE FROM Item WHERE id IN (:ids)")
    suspend fun deleteItems(ids: List<Long>)

    @Query("DELETE FROM ItemAlias WHERE oldId IN (:ids)")
    suspend fun deleteAliases(ids: List<Long>)

    @Query("DELETE FROM ItemAlias WHERE oldId IN (:ids) OR newId IN (:ids)")
    suspend fun deleteAliasesTouching(ids: List<Long>)

    /** Aliases whose survivor is gone, or whose loser is back as a row of its own: left by versions before Y.2. */
    @Query("DELETE FROM ItemAlias WHERE newId NOT IN (SELECT id FROM Item) OR oldId IN (SELECT id FROM Item)")
    suspend fun deleteDanglingAliases()

    @Query("DELETE FROM DeletedItem WHERE id NOT IN (SELECT id FROM Item)")
    suspend fun deleteDanglingDeleted()

    @Query("DELETE FROM ShelfRank WHERE key IN (:keys)")
    suspend fun deleteShelfRanks(keys: List<String>)

    // ---- recipes --------------------------------------------------------------
    @Insert
    suspend fun insertRecipe(r: RecipeEntity): Long

    @Insert
    suspend fun insertLines(lines: List<RecipeLineEntity>): List<Long>

    @Query("SELECT * FROM Recipe WHERE id = :id")
    suspend fun recipe(id: Long): RecipeEntity?

    @Query("SELECT * FROM Recipe WHERE id IN (:ids)")
    suspend fun recipes(ids: List<Long>): List<RecipeEntity>

    @Query("SELECT * FROM Recipe WHERE url = :url ORDER BY importedAt DESC")
    suspend fun recipesByUrl(url: String): List<RecipeEntity>

    /** The addresses recipes came from, each once. */
    @Query("SELECT DISTINCT url FROM Recipe WHERE url IS NOT NULL")
    suspend fun recipeUrls(): List<String>

    @Query("DELETE FROM Recipe WHERE id = :id")
    suspend fun deleteRecipe(id: Long)

    /** The library: each key's latest copy, the one added longest ago first. */
    @Query(
        "SELECT * FROM Recipe r WHERE r.lastAddedAt IS NOT NULL AND r.id = (" +
            "SELECT r2.id FROM Recipe r2 WHERE r2.libraryKey = r.libraryKey AND r2.lastAddedAt IS NOT NULL " +
            "ORDER BY r2.lastAddedAt DESC, r2.id DESC LIMIT 1) ORDER BY r.lastAddedAt ASC, r.id ASC",
    )
    fun observeLibrary(): Flow<List<RecipeEntity>>

    @Query("SELECT recipeId, COUNT(*) AS n FROM RecipeLine WHERE recipeId IN (:ids) GROUP BY recipeId")
    suspend fun lineCounts(ids: List<Long>): List<LineCount>

    @Query("SELECT * FROM Recipe WHERE libraryKey = :key")
    suspend fun recipesByKey(key: String): List<RecipeEntity>

    @Query("UPDATE Recipe SET servingsOriginal = :servings WHERE id = :id")
    suspend fun setServingsOriginal(
        id: Long,
        servings: Int,
    )

    @Query("SELECT * FROM Recipe WHERE libraryKey IN (:keys)")
    suspend fun recipesByKeys(keys: List<String>): List<RecipeEntity>

    @Query("UPDATE Recipe SET lastAddedAt = :at, libraryKey = COALESCE(libraryKey, url, 'r:' || id) WHERE id = :id")
    suspend fun markAdded(
        id: Long,
        at: Long,
    )

    @Query("UPDATE Recipe SET lastAddedAt = NULL WHERE libraryKey = :key")
    suspend fun forgetKey(key: String)

    /** Undo of [forgetKey], one copy at a time. */
    @Query("UPDATE Recipe SET lastAddedAt = :at WHERE id = :id")
    suspend fun setLastAdded(
        id: Long,
        at: Long,
    )

    /**
     * Forgotten library copies nothing on the list uses: gone at start-up, once Undo is
     * long past. Only copies imported before [before]: a review not yet confirmed (an
     * edit or a re-add stores its copy with a key and no lastAddedAt) has the same shape.
     */
    @Query(
        "DELETE FROM Recipe WHERE lastAddedAt IS NULL AND libraryKey IS NOT NULL AND importedAt < :before " +
            "AND id NOT IN (SELECT recipeId FROM RecipeUse WHERE recipeId IS NOT NULL) " +
            // A meal planned for this week or later still names it: the plan shows it and can add it.
            "AND libraryKey NOT IN (SELECT libraryKey FROM PlannedMeal WHERE weekStart >= :keepWeek)",
    )
    suspend fun deleteForgottenRecipes(
        before: Long,
        keepWeek: Long,
    )

    /**
     * Imports never confirmed: a review stores its copy with no key and discards it on leaving, but a process killed
     * with the review open left the copy for good, in every backup too (KNOWN_ISSUES #50). Never added, never saved
     * (both set the key), on no list, and older than [before].
     */
    @Query(
        "DELETE FROM Recipe WHERE lastAddedAt IS NULL AND libraryKey IS NULL AND importedAt < :before " +
            "AND id NOT IN (SELECT recipeId FROM RecipeUse WHERE recipeId IS NOT NULL)",
    )
    suspend fun deleteUnconfirmedRecipes(before: Long)

    @Query("SELECT COUNT(*) FROM RecipeUse WHERE recipeId = :id")
    suspend fun usesOfRecipe(id: Long): Int

    @Query("SELECT * FROM RecipeLine WHERE recipeId = :recipeId ORDER BY id")
    suspend fun lines(recipeId: Long): List<RecipeLineEntity>

    @Query("SELECT * FROM RecipeLine WHERE recipeId IN (:ids) ORDER BY id")
    suspend fun linesFor(ids: List<Long>): List<RecipeLineEntity>

    @Query("SELECT * FROM RecipeLine WHERE id IN (:ids)")
    suspend fun linesById(ids: List<Long>): List<RecipeLineEntity>

    @Query("UPDATE Recipe SET claudePending = :pending, parsedBy = :parsedBy, model = :model WHERE id = :id")
    suspend fun setParsed(
        id: Long,
        pending: Boolean,
        parsedBy: String,
        model: String?,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDecisions(rows: List<LineDecisionEntity>)

    @Query("SELECT * FROM LineDecision WHERE useId = :useId")
    suspend fun decisions(useId: Long): List<LineDecisionEntity>

    @Query("SELECT * FROM LineDecision WHERE useId IN (:useIds)")
    suspend fun decisionsFor(useIds: List<Long>): List<LineDecisionEntity>

    // ---- aisles, store, overrides, staples ----------------------------------------
    @Query("SELECT * FROM Aisle ORDER BY defaultOrder")
    suspend fun aisles(): List<AisleEntity>

    @Query("SELECT * FROM AisleOrder WHERE storeId = :storeId ORDER BY position")
    suspend fun aisleOrder(storeId: Long = 1): List<AisleOrderEntity>

    @Upsert
    suspend fun putAisleOrder(rows: List<AisleOrderEntity>)

    @Query("SELECT * FROM CategoryOverride")
    suspend fun overrides(): List<CategoryOverrideEntity>

    @Upsert
    suspend fun putOverride(o: CategoryOverrideEntity)

    @Query("DELETE FROM CategoryOverride WHERE `key` = :key")
    suspend fun deleteOverride(key: String)

    @Query("SELECT * FROM Staple")
    suspend fun staples(): List<StapleEntity>

    @Query("SELECT * FROM Staple")
    fun observeStaples(): Flow<List<StapleEntity>>

    @Upsert
    suspend fun putStaple(s: StapleEntity)

    @Query("DELETE FROM Staple WHERE `key` = :key")
    suspend fun deleteStaple(key: String)

    // ---- deleted items --------------------------------------------------------
    @Upsert
    suspend fun putDeleted(rows: List<DeletedItemEntity>)

    @Query("DELETE FROM DeletedItem WHERE id IN (:ids)")
    suspend fun undelete(ids: List<Long>)

    @Query("SELECT id FROM DeletedItem WHERE deletedAt < :before")
    suspend fun deletedBefore(before: Long): List<Long>

    // ---- Claude usage ---------------------------------------------------------
    @Query("SELECT * FROM ClaudeUsage")
    suspend fun usage(): List<ClaudeUsageEntity>

    @Query("SELECT * FROM ClaudeUsage")
    fun observeUsage(): Flow<List<ClaudeUsageEntity>>

    @Query("SELECT * FROM ClaudeUsage WHERE date = :date AND model = :model")
    suspend fun usageRow(
        date: String,
        model: String,
    ): ClaudeUsageEntity?

    @Upsert
    suspend fun putUsage(u: ClaudeUsageEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUsageIfAbsent(u: ClaudeUsageEntity)

    /** One call's tokens, added in a single statement (no read-then-write). */
    @Query(
        "UPDATE ClaudeUsage SET inputTokens = inputTokens + :input, outputTokens = outputTokens + :output, " +
            "cacheWrite = cacheWrite + :cacheWrite, cacheRead = cacheRead + :cacheRead, calls = calls + 1 " +
            "WHERE date = :date AND model = :model",
    )
    suspend fun addUsage(
        date: String,
        model: String,
        input: Long,
        output: Long,
        cacheWrite: Long,
        cacheRead: Long,
    )

    // ---- import jobs ------------------------------------------------------------
    @Insert
    suspend fun insertJob(j: ImportJobEntity): Long

    @Upsert
    suspend fun putJob(j: ImportJobEntity)

    // A DONE job stays done: a late worker run or a second Add can't bring it back.
    @Query("UPDATE ImportJob SET state = :state WHERE id = :id AND state != 'DONE'")
    suspend fun setJobState(
        id: Long,
        state: String,
    )

    // Not over a DONE job. A DISCARDING one takes the result and stays so: an answer that lands after Cancel must not
    // bring the import back, but it has been paid for (and a photo is let go once read), so Undo finds it.
    @Query(
        "UPDATE ImportJob SET state = CASE state WHEN 'DISCARDING' THEN state ELSE :state END, resultJson = :resultJson, " +
            "error = :error WHERE id = :id AND state != 'DONE'",
    )
    suspend fun finishJob(
        id: Long,
        state: String,
        resultJson: String?,
        error: String?,
    )

    /**
     * The worker's finish: lands only while the job is still the worker's (QUEUED or RUNNING), or was cancelled with
     * nothing read yet, which it stays; 0 rows otherwise.
     */
    @Query(
        "UPDATE ImportJob SET state = CASE state WHEN 'DISCARDING' THEN state ELSE :state END, resultJson = :resultJson, " +
            "error = :error WHERE id = :id AND (state IN ('QUEUED', 'RUNNING') OR (state = 'DISCARDING' AND resultJson IS NULL))",
    )
    suspend fun finishRunningJob(
        id: Long,
        state: String,
        resultJson: String?,
        error: String?,
    ): Int

    @Query("SELECT * FROM ImportJob WHERE id = :id")
    suspend fun job(id: Long): ImportJobEntity?

    /**
     * The review screen's edits, kept with the job so leaving and coming back loses nothing. A DONE one too: start-up is
     * done with an edit whose app was closed, though Android opens that review again.
     */
    @Query("UPDATE ImportJob SET resultJson = :resultJson WHERE id = :id")
    suspend fun updateJobResult(
        id: Long,
        resultJson: String,
    )

    /** The review's edits and Claude's answer can land together: each is laid on what the job holds ([change]), in one piece. */
    @Transaction
    suspend fun changeJobResult(
        id: Long,
        change: (String?) -> String,
    ) = updateJobResult(id, change(job(id)?.resultJson))

    /** Re-emitted whenever the row changes: the review screen waits on it rather than polling. */
    @Query("SELECT * FROM ImportJob WHERE id = :id")
    fun observeJob(id: Long): Flow<ImportJobEntity?>

    @Query("SELECT * FROM ImportJob WHERE state = :state ORDER BY createdAt")
    fun observeJobs(state: String): Flow<List<ImportJobEntity>>

    /** By its size alone: a row bigger than the cursor window can't be read, not even to look at its state. */
    @Query("DELETE FROM ImportJob WHERE length(CAST(resultJson AS BLOB)) > :bytes OR length(CAST(inputRefs AS BLOB)) > :bytes")
    suspend fun dropJobsOver(bytes: Int)

    @Query("DELETE FROM ImportJob WHERE state IN ('DONE', 'FAILED') AND createdAt < :before")
    suspend fun deleteFinishedJobsBefore(before: Long)

    /** The worker's claim: only a job still waiting (or interrupted mid-run) is run; 0 rows otherwise. */
    @Query("UPDATE ImportJob SET state = 'RUNNING' WHERE id = :id AND state IN ('QUEUED', 'RUNNING')")
    suspend fun claimJob(id: Long): Int

    // ---- watch ----------------------------------------------------------------
    @Query("SELECT * FROM WatchInstall WHERE installId = :id")
    suspend fun install(id: Int): WatchInstallEntity?

    @Upsert
    suspend fun putInstall(i: WatchInstallEntity)

    @Upsert
    suspend fun putOpResult(r: WatchOpResultEntity)

    @Query("SELECT * FROM WatchOpResult WHERE installId = :id ORDER BY seq")
    suspend fun opResults(id: Int): List<WatchOpResultEntity>

    @Query("DELETE FROM WatchOpResult WHERE installId = :id AND seq <= :upTo")
    suspend fun trimOpResults(
        id: Int,
        upTo: Int,
    )

    @Query("DELETE FROM WatchInstall")
    suspend fun clearInstalls()

    /** The install most recently added (the table has no clock; one watch is the case). */
    @Query("SELECT installId FROM WatchInstall ORDER BY rowid DESC LIMIT 1")
    suspend fun lastInstall(): Int?

    @Query("DELETE FROM WatchOpResult")
    suspend fun clearOpResults()

    /** Every copy of a library entry, so the list and the library show the new name. */
    @Query("UPDATE Recipe SET title = :title WHERE libraryKey = :key OR (libraryKey IS NULL AND (url = :key OR 'r:' || id = :key))")
    suspend fun renameRecipes(
        key: String,
        title: String,
    ): Int

    /** Bumped on every list write; the UI observes it. */
    @Query("SELECT listRev FROM Meta WHERE id = 1")
    fun observeListRev(): Flow<Long?>

    // ---- backup and restore (Backup.kt) ------------------------------------------
    @Query("SELECT * FROM LineDecision")
    suspend fun allDecisions(): List<LineDecisionEntity>

    @Query("SELECT * FROM Recipe")
    suspend fun allRecipes(): List<RecipeEntity>

    @Query("SELECT * FROM RecipeLine ORDER BY id")
    suspend fun allLines(): List<RecipeLineEntity>

    @Query("SELECT * FROM StoreProfile")
    suspend fun stores(): List<StoreProfileEntity>

    @Query("SELECT * FROM AisleOrder")
    suspend fun allAisleOrder(): List<AisleOrderEntity>

    @Query("SELECT * FROM DeletedItem")
    suspend fun allDeleted(): List<DeletedItemEntity>

    @Insert
    suspend fun insertRecipes(rows: List<RecipeEntity>)

    @Insert
    suspend fun insertAisles(rows: List<AisleEntity>)

    @Insert
    suspend fun insertStores(rows: List<StoreProfileEntity>)

    @Insert
    suspend fun insertOverrides(rows: List<CategoryOverrideEntity>)

    @Insert
    suspend fun insertStaples(rows: List<StapleEntity>)

    @Insert
    suspend fun insertUsage(rows: List<ClaudeUsageEntity>)

    /** Children first, then parents: every user-data table, in an order the foreign keys allow. */
    @Query("DELETE FROM LineDecision")
    suspend fun clearDecisions()

    @Query("DELETE FROM Contribution")
    suspend fun clearContributions()

    @Query("DELETE FROM Tick")
    suspend fun clearTicks()

    @Query("DELETE FROM RecipeUse")
    suspend fun clearUses()

    @Query("DELETE FROM RecipeLine")
    suspend fun clearLines()

    @Query("DELETE FROM Recipe")
    suspend fun clearRecipes()

    @Query("DELETE FROM ItemAlias")
    suspend fun clearAliases()

    @Query("DELETE FROM DeletedItem")
    suspend fun clearDeleted()

    @Query("DELETE FROM Item")
    suspend fun clearItems()

    @Query("DELETE FROM AisleOrder")
    suspend fun clearAisleOrder()

    @Query("DELETE FROM StoreProfile")
    suspend fun clearStores()

    @Query("DELETE FROM Aisle")
    suspend fun clearAisles()

    @Query("DELETE FROM CategoryOverride")
    suspend fun clearOverrides()

    @Query("DELETE FROM Staple")
    suspend fun clearStaples()

    @Query("DELETE FROM ClaudeUsage")
    suspend fun clearUsage()

    @Query("DELETE FROM ImportJob")
    suspend fun clearJobs()

    // ---- the meal plan (Release B) -------------------------------------------
    @Query("SELECT * FROM PlannedMeal WHERE weekStart = :week ORDER BY position, id")
    suspend fun plannedMeals(week: Long): List<PlannedMealEntity>

    @Query("SELECT * FROM PlannedMeal")
    suspend fun allPlannedMeals(): List<PlannedMealEntity>

    /**
     * How many meals each saved recipe has been planned as (every week kept), and when the latest was. Since Step Z
     * every Add to list (and every import added to the list) plans one, so this is how often and how lately it went on
     * the list. [KeyUse.servings] is the latest meal's: beside a MAX, SQLite reads a bare column from the row that has it.
     */
    @Query("SELECT libraryKey AS `key`, COUNT(*) AS n, MAX(addedAt) AS lastAt, servings FROM PlannedMeal GROUP BY libraryKey")
    fun observeMealUse(): Flow<List<KeyUse>>

    /** The meal of the saved recipe [key] planned last. */
    @Query("SELECT * FROM PlannedMeal WHERE libraryKey = :key ORDER BY addedAt DESC, id DESC LIMIT 1")
    suspend fun lastPlanned(key: String): PlannedMealEntity?

    @Query("SELECT * FROM PlannedMeal WHERE id = :id")
    suspend fun plannedMeal(id: Long): PlannedMealEntity?

    @Query("SELECT * FROM PlannedMeal WHERE useId = :useId")
    suspend fun mealsOfUse(useId: Long): List<PlannedMealEntity>

    @Query("SELECT * FROM PlannedMeal WHERE libraryKey = :key")
    suspend fun mealsOfRecipe(key: String): List<PlannedMealEntity>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM PlannedMeal WHERE weekStart = :week")
    suspend fun nextMealPosition(week: Long): Int

    @Insert
    suspend fun insertPlannedMeal(m: PlannedMealEntity): Long

    @Upsert
    suspend fun upsertPlannedMeals(rows: List<PlannedMealEntity>)

    @Query("DELETE FROM PlannedMeal WHERE id IN (:ids)")
    suspend fun deletePlannedMeals(ids: List<Long>)

    @Query("UPDATE PlannedMeal SET useId = :useId WHERE id = :id")
    suspend fun linkMeal(
        id: Long,
        useId: Long?,
    )

    @Query("UPDATE PlannedMeal SET servings = :servings WHERE id = :id")
    suspend fun setMealServings(
        id: Long,
        servings: Int?,
    )

    @Query("DELETE FROM PlannedMeal")
    suspend fun clearPlannedMeals()

    // ---- shopping history and Buy again (Release B) ----------------------------
    @Insert
    suspend fun insertTrip(t: TripEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTripItems(rows: List<TripItemEntity>)

    @Query("SELECT * FROM Trip ORDER BY finishedAt DESC, id DESC")
    suspend fun trips(): List<TripEntity>

    @Query("SELECT * FROM TripItem WHERE tripId IN (:ids)")
    suspend fun tripItems(ids: List<Long>): List<TripItemEntity>

    @Query("SELECT * FROM TripItem")
    suspend fun allTripItems(): List<TripItemEntity>

    @Query("SELECT * FROM Trip WHERE finishedAt = :stamp ORDER BY id LIMIT 1")
    suspend fun tripAt(stamp: Long): TripEntity?

    /** Undo of "Finish shopping": the trip it recorded. */
    @Query("DELETE FROM Trip WHERE finishedAt = :stamp")
    suspend fun deleteTripAt(stamp: Long)

    @Query("DELETE FROM Trip WHERE id NOT IN (SELECT id FROM Trip ORDER BY finishedAt DESC, id DESC LIMIT :keep)")
    suspend fun pruneTrips(keep: Int)

    @Query("DELETE FROM Trip")
    suspend fun clearTrips()

    @Query("SELECT COUNT(*) FROM Trip")
    fun observeTripCount(): Flow<Int>

    @Query("SELECT * FROM Regular")
    suspend fun regulars(): List<RegularEntity>

    @Query("SELECT * FROM Regular")
    fun observeRegulars(): Flow<List<RegularEntity>>

    @Upsert
    suspend fun putRegular(r: RegularEntity)

    @Insert
    suspend fun insertRegulars(rows: List<RegularEntity>)

    @Query("DELETE FROM Regular WHERE mergeKey = :key")
    suspend fun deleteRegular(key: String)

    /** A preference already kept under [to] stays; [deleteRegular] then takes what is left under [from]. */
    @Query("UPDATE OR IGNORE Regular SET mergeKey = :to WHERE mergeKey = :from")
    suspend fun renameRegular(
        from: String,
        to: String,
    )

    @Query("SELECT mergeKey, MAX(displayName) AS displayName FROM TripItem GROUP BY mergeKey")
    suspend fun tripKeys(): List<KeyAndName>

    @Query("UPDATE OR IGNORE TripItem SET mergeKey = :to WHERE mergeKey = :from")
    suspend fun renameTripItems(
        from: String,
        to: String,
    )

    @Query("DELETE FROM TripItem WHERE mergeKey = :key")
    suspend fun deleteTripItems(key: String)

    @Query("DELETE FROM Regular")
    suspend fun clearRegulars()

    @Query("SELECT * FROM RecipeNote")
    fun observeRecipeNotes(): Flow<List<RecipeNoteEntity>>

    @Query("SELECT * FROM RecipeNote")
    suspend fun recipeNotes(): List<RecipeNoteEntity>

    @Query("SELECT * FROM RecipeNote WHERE libraryKey = :key")
    suspend fun recipeNote(key: String): RecipeNoteEntity?

    @Upsert
    suspend fun putRecipeNote(n: RecipeNoteEntity)

    /** Undo of a finish, or of what was taken off: what it marked ready to cook is not. */
    @Query("UPDATE RecipeNote SET readySince = NULL WHERE readySince = :stamp")
    suspend fun clearReadyAt(stamp: Long)

    @Insert
    suspend fun insertRecipeNotes(rows: List<RecipeNoteEntity>)

    @Query("DELETE FROM RecipeNote")
    suspend fun clearRecipeNotes()

    // ---- what is remembered for recipe nutrition ----------------------------------
    @Query("SELECT * FROM NutritionUsual ORDER BY `key`")
    fun observeNutritionUsual(): Flow<List<NutritionUsualEntity>>

    @Query("SELECT * FROM NutritionUsual ORDER BY `key`")
    suspend fun nutritionUsual(): List<NutritionUsualEntity>

    @Query("SELECT * FROM NutritionUsual WHERE `key` = :key")
    suspend fun nutritionUsual(key: String): NutritionUsualEntity?

    @Query("SELECT COUNT(*) FROM NutritionUsual")
    suspend fun countNutritionUsual(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putNutritionUsual(e: NutritionUsualEntity)

    @Insert
    suspend fun insertNutritionUsual(rows: List<NutritionUsualEntity>)

    @Query("DELETE FROM NutritionUsual WHERE `key` = :key")
    suspend fun deleteNutritionUsual(key: String)

    @Query("DELETE FROM NutritionUsual")
    suspend fun clearNutritionUsual()

    // ---- the freezer --------------------------------------------------------------
    @Query("SELECT * FROM FreezerEntry ORDER BY frozenOn, id")
    fun observeFreezer(): Flow<List<FreezerEntryEntity>>

    @Query("SELECT * FROM FreezerEntry ORDER BY frozenOn, id")
    suspend fun freezer(): List<FreezerEntryEntity>

    @Upsert
    suspend fun putFreezerEntry(e: FreezerEntryEntity): Long

    @Insert
    suspend fun insertFreezer(rows: List<FreezerEntryEntity>)

    @Query("UPDATE FreezerEntry SET name = :name WHERE libraryKey = :key AND :name != ''")
    suspend fun nameFrozen(
        key: String,
        name: String,
    )

    @Query("DELETE FROM FreezerEntry WHERE id = :id")
    suspend fun deleteFreezerEntry(id: Long)

    @Query("DELETE FROM FreezerEntry")
    suspend fun clearFreezer()

    // ---- the meal log -------------------------------------------------------------------

    /** A day's meals, earliest first; the deleted ones are not in it. */
    @Query("SELECT * FROM MealLog WHERE day = :day AND deletedAt IS NULL ORDER BY minute, createdAt, id")
    fun observeMealLog(day: Long): Flow<List<MealLogEntity>>

    @Query("SELECT * FROM MealLog WHERE id = :id")
    suspend fun mealLog(id: String): MealLogEntity?

    /** Every row, the deleted ones too. */
    @Query("SELECT * FROM MealLog ORDER BY day, minute, createdAt, id")
    suspend fun allMealLog(): List<MealLogEntity>

    @Query("SELECT COUNT(*) FROM MealLog")
    suspend fun countMealLog(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMealLog(e: MealLogEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMealLogs(rows: List<MealLogEntity>)

    @Update
    suspend fun updateMealLog(e: MealLogEntity)

    @Query("DELETE FROM MealLog")
    suspend fun clearMealLog()

    /** The meals eaten on or after [fromDay], the latest first: what "Share earlier meals" may offer. */
    @Query("SELECT * FROM MealLog WHERE deletedAt IS NULL AND day >= :fromDay ORDER BY day DESC, minute DESC, id LIMIT :limit")
    suspend fun mealLogSince(
        fromDay: Long,
        limit: Int,
    ): List<MealLogEntity>

    /** A portion of the saved recipe [key] was logged before there were batches. */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM MealLog WHERE libraryKey = :key AND kind = 'RECIPE' AND batchId IS NULL AND deletedAt IS NULL)",
    )
    suspend fun loggedWithoutBatch(key: String): Boolean

    // ---- batches of saved recipes ---------------------------------------------------------

    /** Both tables in one read, so a batch is never seen without the meal logged with it. */
    @Query(
        "SELECT b.*, m.portions AS eaten FROM CookedBatch b LEFT JOIN MealLog m ON m.batchId = b.id AND m.deletedAt IS NULL " +
            "ORDER BY b.libraryKey, b.number",
    )
    fun observeCookedBatches(): Flow<List<BatchMeal>>

    @Query("SELECT * FROM CookedBatch ORDER BY libraryKey, number")
    suspend fun cookedBatches(): List<CookedBatchEntity>

    @Query("SELECT * FROM CookedBatch WHERE id = :id")
    suspend fun cookedBatch(id: String): CookedBatchEntity?

    @Query("SELECT * FROM CookedBatch WHERE libraryKey = :key ORDER BY number DESC LIMIT 1")
    suspend fun lastCookedBatch(key: String): CookedBatchEntity?

    /** What was eaten of a batch: the portions of each meal logged from it and not deleted. */
    @Query("SELECT portions FROM MealLog WHERE batchId = :id AND deletedAt IS NULL")
    suspend fun eatenOf(id: String): List<String>

    /** Every meal that names a batch, the deleted ones too. */
    @Query("SELECT COUNT(*) FROM MealLog WHERE batchId = :id")
    suspend fun countMealsOf(id: String): Int

    /** Freezer lines moved out of a batch. */
    @Query("SELECT COUNT(*) FROM FreezerEntry WHERE batchId = :id")
    suspend fun countFrozenOf(id: String): Int

    @Query("SELECT COUNT(*) FROM CookedBatch")
    suspend fun countCookedBatches(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCookedBatch(e: CookedBatchEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCookedBatches(rows: List<CookedBatchEntity>)

    @Update
    suspend fun updateCookedBatch(e: CookedBatchEntity)

    @Query("DELETE FROM CookedBatch WHERE id = :id")
    suspend fun deleteCookedBatch(id: String)

    @Query("DELETE FROM CookedBatch")
    suspend fun clearCookedBatches()

    // ---- sharing with Health Connect (docs/design/health-connect.md) ---------------------

    @Query("SELECT * FROM HealthSharing WHERE id = 1")
    suspend fun healthSharing(): HealthSharingEntity?

    @Query("SELECT * FROM HealthSharing WHERE id = 1")
    fun observeHealthSharing(): Flow<HealthSharingEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHealthSharing(e: HealthSharingEntity)

    @Query("SELECT * FROM HealthLedger WHERE mealId = :mealId")
    suspend fun healthLedger(mealId: String): HealthLedgerEntity?

    @Query("SELECT * FROM HealthLedger")
    suspend fun allHealthLedger(): List<HealthLedgerEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHealthLedger(e: HealthLedgerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHealthLedger(e: HealthLedgerEntity)

    /** A change to a meal that has a row: look at it again, now, whatever it was waiting for. */
    @Query("UPDATE HealthLedger SET pending = 1, insertOnly = 0, retryAt = 0 WHERE mealId = :mealId")
    suspend fun markHealthLedger(mealId: String)

    /** Marked meals that may be tried at [now], in the order they were eaten, leaving out [tried]. */
    @Query(
        "SELECT l.* FROM HealthLedger l LEFT JOIN MealLog m ON m.id = l.mealId " +
            "WHERE l.pending = 1 AND l.retryAt <= :now AND l.mealId NOT IN (:tried) " +
            "ORDER BY m.day, m.minute, l.mealId LIMIT :limit",
    )
    suspend fun dueHealthLedger(
        now: Long,
        tried: List<String>,
        limit: Int,
    ): List<HealthLedgerEntity>

    /** Every change to the ledger, as how many meals are marked: what wakes the sync. */
    @Query("SELECT COUNT(*) FROM HealthLedger WHERE pending = 1")
    fun observeHealthPending(): Flow<Int>

    @Query(
        "SELECT COALESCE(SUM(hc = 'PRESENT' AND (skipped IS NULL OR skipped <> 'CONFLICT')), 0) AS shared, " +
            "COALESCE(SUM(pending = 1 AND (skipped IS NULL OR skipped <> 'UNVERIFIED')), 0) AS waiting, " +
            "COALESCE(SUM(pending = 1 AND failures > 0), 0) AS failing, " +
            "COALESCE(SUM(hc = 'REMOVED_OUTSIDE'), 0) AS removedOutside, " +
            "COALESCE(SUM(pending = 0 AND skipped IS NOT NULL AND skipped NOT IN ('CONFLICT', 'UNVERIFIED')), 0) AS notWritten, " +
            "COALESCE(SUM(skipped = 'CONFLICT'), 0) AS conflicts, " +
            "COALESCE(SUM(skipped = 'UNVERIFIED'), 0) AS unverified FROM HealthLedger",
    )
    fun observeHealthCounts(): Flow<HealthCounts>

    /** The records Health Connect holds or may hold, as far as the ledger knows. */
    @Query("SELECT * FROM HealthLedger WHERE hc = 'PRESENT' OR tryOp = 'UPSERT'")
    suspend fun heldHealthLedger(): List<HealthLedgerEntity>

    /** Every mark dropped, and what each was waiting for; what is known of Health Connect stays. */
    @Query("UPDATE HealthLedger SET pending = 0, insertOnly = 0, failures = 0, retryAt = 0, error = NULL")
    suspend fun clearHealthPending()

    /**
     * After a restore: which version of a meal a record is of no longer means anything, and no record is this log's
     * own any more.
     */
    @Query("UPDATE HealthLedger SET hcVersion = NULL, tryVersion = NULL, owned = 0")
    suspend fun forgetHealthVersions()

    /** Reading back has been seen to work: what was waiting for that, and for nothing else, can be tried. */
    @Query("UPDATE HealthLedger SET retryAt = 0 WHERE pending = 1 AND skipped = 'UNVERIFIED' AND retryAt = :never")
    suspend fun releaseUnverifiedHealth(never: Long)

    @Query("DELETE FROM HealthLedger")
    suspend fun clearHealthLedger()

    // ---- collections of saved recipes ------------------------------------------
    @Transaction
    @Query("SELECT * FROM RecipeCollection")
    fun observeCollections(): Flow<List<CollectionWithRecipes>>

    @Query("SELECT * FROM RecipeCollection")
    suspend fun collections(): List<RecipeCollectionEntity>

    @Query("SELECT * FROM CollectionRecipe")
    suspend fun collectionRecipes(): List<CollectionRecipeEntity>

    @Upsert
    suspend fun putCollection(c: RecipeCollectionEntity): Long

    @Insert
    suspend fun insertCollections(rows: List<RecipeCollectionEntity>)

    @Upsert
    suspend fun putCollectionRecipes(rows: List<CollectionRecipeEntity>)

    @Query("DELETE FROM CollectionRecipe WHERE collectionId = :id")
    suspend fun clearCollectionRecipes(id: Long)

    @Query("DELETE FROM CollectionRecipe WHERE collectionId = :id AND libraryKey = :key")
    suspend fun deleteCollectionRecipe(
        id: Long,
        key: String,
    )

    /** Its rows in CollectionRecipe go with it (CASCADE). */
    @Query("DELETE FROM RecipeCollection WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM RecipeCollection")
    suspend fun clearCollections()

    /** Choices about recipes nothing names any more: no stored copy, no planned meal and no note still kept for it. */
    @Query(
        "DELETE FROM CollectionRecipe WHERE libraryKey NOT IN (SELECT COALESCE(libraryKey, url, 'r:' || id) FROM Recipe " +
            "UNION SELECT libraryKey FROM PlannedMeal UNION SELECT libraryKey FROM RecipeNote)",
    )
    suspend fun dropGoneFromCollections()

    @Query("SELECT * FROM ShelfRank")
    suspend fun shelfRanks(): List<ShelfRankEntity>

    @Upsert
    suspend fun putShelfRanks(rows: List<ShelfRankEntity>)

    @Query("DELETE FROM ShelfRank")
    suspend fun clearShelfRanks()

    @Query("SELECT DISTINCT photo FROM RecipeNote WHERE photo IS NOT NULL")
    suspend fun photosInUse(): List<String>

    /** Every library key something still names: a stored copy of the recipe (saved, forgotten but kept, or on the list), or a planned meal. */
    @Query("SELECT COALESCE(libraryKey, url, 'r:' || id) FROM Recipe UNION SELECT libraryKey FROM PlannedMeal")
    suspend fun namedLibraryKeys(): List<String>

    @Query("UPDATE RecipeNote SET orphanedAt = :at WHERE libraryKey = :key")
    suspend fun setNoteOrphanedAt(
        key: String,
        at: Long?,
    )

    @Query("DELETE FROM RecipeNote WHERE libraryKey = :key")
    suspend fun deleteRecipeNote(key: String)
}
