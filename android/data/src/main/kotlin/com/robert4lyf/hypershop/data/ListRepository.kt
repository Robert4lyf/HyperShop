package com.robert4lyf.hypershop.data

import androidx.room.withTransaction
import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.catalog.Retired
import com.robert4lyf.hypershop.core.merge.ApplyResult
import com.robert4lyf.hypershop.core.merge.Contribution
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.merge.GoesWell
import com.robert4lyf.hypershop.core.merge.LineStatus
import com.robert4lyf.hypershop.core.merge.ListItem
import com.robert4lyf.hypershop.core.merge.Merger
import com.robert4lyf.hypershop.core.merge.NewItem
import com.robert4lyf.hypershop.core.merge.Preview
import com.robert4lyf.hypershop.core.merge.Rekey
import com.robert4lyf.hypershop.core.merge.RemovedUse
import com.robert4lyf.hypershop.core.merge.RowDecision
import com.robert4lyf.hypershop.core.merge.ShelfOrder
import com.robert4lyf.hypershop.core.merge.ShoppingList
import com.robert4lyf.hypershop.core.merge.TickSource
import com.robert4lyf.hypershop.core.merge.UseKind
import com.robert4lyf.hypershop.core.merge.UseProgress
import com.robert4lyf.hypershop.core.merge.UseState
import com.robert4lyf.hypershop.core.merge.WatchTickResult
import com.robert4lyf.hypershop.core.merge.Withdrawn
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Usual
import com.robert4lyf.hypershop.core.nutrition.UsualChange
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.nutrition.UsualKind
import com.robert4lyf.hypershop.core.parse.Normaliser
import com.robert4lyf.hypershop.core.plan.Week
import com.robert4lyf.hypershop.core.sync.OpResult
import com.robert4lyf.hypershop.core.sync.WatchMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** One recipe in the library (the Recipes tab's "Your recipes"). */
data class LibraryRecipe(
    val recipeId: Long,
    val key: String,
    val title: String,
    val url: String?,
    val lines: Int,
    val lastAddedAt: Long,
    val book: String? = null,
    val page: String? = null,
    /** What the recipe is written for, when it says. */
    val servings: Int? = null,
)

/** A saved recipe as its nutrition is worked out from it ([ListRepository.nutritionSource]). */
data class NutritionSource(
    val recipeId: Long,
    val lines: List<ParsedIngredient>,
    val locale: UnitLocale,
    /** What the recipe says it serves, or null. */
    val servings: Int?,
    val edits: NutritionEdits,
    /** What you asked to be remembered for every recipe, read with the rest. */
    val usual: Usual = Usual.NONE,
)

/**
 * What to keep about a saved recipe's nutrition, decided from what is kept now ([ListRepository.changeNutrition]): all
 * that is said about the recipe, and what was ticked "Remember for other recipes" with it.
 */
data class NutritionWrite(
    val edits: NutritionEdits,
    val remember: List<UsualChange> = emptyList(),
)

/** What became of a [NutritionWrite]. Anything but [KEPT] wrote nothing at all. */
enum class NutritionKept {
    KEPT,

    /** What is kept is no longer what the screen that asked had seen: the recipe, the line, or something remembered. */
    STALE,

    /** It says something impossible, the recipe isn't saved, or there is no room. */
    REFUSED,
}

/** A named group of saved recipes: what fills it ([ingredients]: "chicken, tofu"), and what was put in or kept out by hand. */
data class RecipeCollection(
    val id: Long,
    val name: String,
    val ingredients: String? = null,
    /** By library key: true put in, false kept out, absent left to [ingredients]. */
    val chosen: Map<String, Boolean> = emptyMap(),
)

/** Portions of one thing in the freezer, all frozen on [frozenOn]. [libraryKey] is the saved recipe they are, or null. */
data class FrozenFood(
    val id: Long,
    val name: String,
    val portions: Int,
    val frozenOn: LocalDate,
    val libraryKey: String? = null,
    /** The cooked batch they were moved out of; null for what was put in on its own. */
    val batchId: String? = null,
)

/** How many times a saved recipe has gone on the list, when it last did, and for how many (null: it doesn't say). */
data class AddedToList(
    val times: Int,
    val lastAt: Long,
    val servings: Int? = null,
)

/** A hand add ([ListRepository.addByHand]): its item, its contribution, the item's aisle, and whether it was there. */
data class HandAdded(
    val itemId: Long,
    val contributionId: Long,
    val aisle: AisleCode,
    val existed: Boolean,
)

/** What "Edit" on the Recipes tab reopens: see [ListRepository.editSource]. */
data class EditSource(
    val recipe: RecipeEntity,
    val lines: List<ParsedIngredient>,
    val inStockLines: List<Int>,
    val servings: Int,
)

/** A stored import: the recipe and its line ids, in line order. */
data class StoredRecipe(
    val recipe: RecipeEntity,
    val lines: List<Pair<RecipeLineEntity, ParsedIngredient>>,
)

/** A recipe on the list (or the items typed in), for the Recipes tab's "On your list". */
data class UseSummary(
    val useId: Long,
    val recipeId: Long?,
    val title: String,
    val url: String?,
    val servings: Int?,
    /** Its items to buy, bought and taken off ([ShoppingList.progress]): one source for every screen. */
    val progress: UseProgress,
    /** Lines left out as at home on import. */
    val inStockCount: Int,
    /** Its recipe's library entry ([LibraryRecipe.key]), for "On your list" in the library. */
    val libraryKey: String? = null,
    /** "Ottolenghi Simple · p. 142" ([bookRef]). */
    val bookRef: String? = null,
    /**
     * On the shopping list: something of it still to buy, or bought and the shop not finished. After that it is only the
     * week's reminder of what to cook.
     */
    val onList: Boolean = false,
)

/** A use's title and recipe page, for the item sheet's "From" rows. */
data class UseLink(
    val title: String,
    val url: String?,
    /** Its recipe's library entry ([LibraryRecipe.key]), for the recipe's photo. */
    val libraryKey: String? = null,
    /** The recipe says how many it serves (or you did): only then is there a number to show, or to scale by. */
    val serves: Boolean = false,
)

/**
 * What [ListRepository.removeFromList] did: the whole use went, or only its unbought
 * shares, with the use archived (its bought rows kept).
 */
data class ListRemoval(
    val use: UseRemoval? = null,
    val withdrawn: Withdrawn? = null,
    val archived: Long? = null,
    /** What was bought of it, and stayed. Marked not bought since, it went after all, and Undo needs it again. */
    val bought: List<Contribution> = emptyList(),
)

/** What "Remove from list" took off, for Undo: the list rows and the use's review decisions. */
data class UseRemoval(
    val removed: RemovedUse,
    val decisions: List<LineDecisionEntity>,
    /** The planned meals it was the shopping of: Undo links them again. */
    val meals: List<Long> = emptyList(),
)

/** "Finish shopping": the stamp for Undo and how many ticked items went. */
data class Finished(
    val stamp: Long,
    val removed: Int,
    /** The items set aside ("Can't find it") that Finish put back to buy, with when each was set aside: for Undo. */
    val setAside: Map<Long, Long> = emptyMap(),
    /** What it left on the list: how many rows, and their unbought shares, for "Remove" on the question that follows ([ListRepository.takeOffLeft]). */
    val left: Int = 0,
    val leftShares: Set<Long> = emptySet(),
    /** How many recipes became ready to cook. */
    val ready: Int = 0,
)

/** What "Delete recipe" took out of the library, for its Undo: each copy and when it was added, and its "Ready to cook". */
data class RemovedFromLibrary(
    val key: String,
    val copies: List<Pair<Long, Long>>,
    val readySince: Long?,
)

/** What "Mark as cooked" changed on a recipe, for its Undo. */
data class BeforeCooked(
    val readySince: Long?,
    val lastCookedAt: Long?,
)

data class WatchReply(
    val ackedThrough: Int,
    val ackExceptions: List<Pair<Int, OpResult>>,
    val fullSnapshot: Boolean,
)

/** One aisle as the watch sees it, in walking order. */
data class WatchAisle(
    val code: AisleCode,
    val name: String,
    val hidden: Boolean,
)

/** What a watch snapshot is built from, read in one transaction. */
data class WatchListView(
    val list: ShoppingList,
    val aisles: List<WatchAisle>,
    val epoch: Int,
    /** X.9: the order within aisles, so the wrist lists things as the phone does. */
    val shelf: ShelfOrder = ShelfOrder(),
)

/**
 * Every list write goes through here (BangGym's rule): one Room transaction
 * that loads the list, applies a pure [ShoppingList] operation from `:core`,
 * and writes the difference. The UI and the watch bridge share it.
 */
class ListRepository(
    internal val db: HyperShopDatabase,
    internal val catalog: Catalog = CatalogLoader.default,
    internal val clock: () -> Long = System::currentTimeMillis,
    /** Where the shared [list] reads run; lives as long as the repository (the app). */
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    internal val dao = db.dao()
    private val normaliser = Normaliser(catalog)
    val merger = Merger(catalog, normaliser)
    internal val json = Json { ignoreUnknownKeys = true }

    // ---- reading ------------------------------------------------------------------

    suspend fun snapshot(): ShoppingList = db.withTransaction { load() }

    /**
     * The list, re-read once whenever listRev changes and shared by every
     * collector (the list, the Recipes tab, ...), so one change is one load
     * however many screens watch it. Stops 5 s after the last collector goes;
     * a later collector then waits for a fresh read rather than a stale one.
     */
    val list: Flow<ShoppingList> =
        dao.observeListRev()
            .filterNotNull()
            .distinctUntilChanged()
            .map { snapshot() }
            .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0), replay = 1)

    /** The shared [list]. */
    fun observe(): Flow<ShoppingList> = list

    /** Claude usage rows, re-emitted whenever one changes (Settings' spend). */
    fun observeUsage(): Flow<List<ClaudeUsageEntity>> = dao.observeUsage()

    /**
     * The walking order of [storeId] (1 is the store the app starts with; 2 the second store, missing 4 of the
     * review). A store with no order of its own yet walks like store 1.
     */
    fun observeStores(): Flow<List<StoreProfileEntity>> = dao.observeStores()

    suspend fun storeProfiles(): List<StoreProfileEntity> = dao.stores()

    suspend fun renameStore(
        id: Long,
        name: String,
    ) = db.withTransaction {
        require(id in 1L..2L && name.trim().length in 1..80) { "Enter a store name (up to 80 characters)" }
        dao.putStore(StoreProfileEntity(id, name.trim()))
        touchListRev()
        secondStoreCache = null
    }

    suspend fun aisleOrder(storeId: Long = 1): List<AisleCode> {
        val hidden = dao.aisles().filter { it.hidden }.map { it.code }.toSet()
        val rows = dao.aisleOrder(storeId).ifEmpty { dao.aisleOrder(1) }
        return rows.map { AisleCode.valueOf(it.aisleCode) }.filter { it.name !in hidden }
    }

    /** Whether a second store has a walking order of its own. Held once read: a tick must not re-ask (QueryBudgetTest). */
    @Volatile private var secondStoreCache: Boolean? = null

    suspend fun hasSecondStore(): Boolean = secondStoreCache ?: dao.aisleOrder(2).isNotEmpty().also { secondStoreCache = it }

    /**
     * Settings › Aisles: the store's walking order. Bumps listRev, so the list (and the watch) re-read it. A second
     * store gets its StoreProfile row with its first order (the backup carries both).
     */
    suspend fun setAisleOrder(
        order: List<AisleCode>,
        storeId: Long = 1,
    ) = db.withTransaction {
        ensureStore(storeId)
        dao.putAisleOrder(order.mapIndexed { i, a -> AisleOrderEntity(storeId, a.name, i) })
        secondStoreCache = null
        touchListRev()
    }

    /**
     * The second store gets its row with whatever is first kept for it: a walking order, or an arrangement within an
     * aisle. A backup of an arrangement with no store was refused as damaged when it was restored. Inside a transaction.
     */
    private suspend fun ensureStore(storeId: Long) {
        if (storeId != 1L && dao.stores().none { it.id == storeId }) dao.insertStores(listOf(StoreProfileEntity(storeId, "Second store")))
    }

    /** Something the list is drawn from changed outside it (the store to walk): the list and the watch re-read. */
    suspend fun touchListRev() =
        db.withTransaction {
            val meta = dao.meta()!!
            dao.putMeta(meta.copy(listRev = meta.listRev + 1))
        }

    /** The walking order, re-read whenever listRev changes. */
    fun observeAisleOrder(storeId: Long = 1): Flow<List<AisleCode>> =
        dao.observeListRev().filterNotNull().distinctUntilChanged().map { aisleOrder(storeId) }.distinctUntilChanged()

    /**
     * X.9: the arranged order within aisles. Held here once read, so a tick (which
     * re-reads the walking order) reads nothing more for it; [arrange] and a restore
     * are the only writes.
     */
    @Volatile private var shelfCache: Map<Long, ShelfOrder>? = null

    suspend fun shelfOrder(storeId: Long = 1): ShelfOrder {
        val orders =
            shelfCache ?: dao.shelfRanks().groupBy { it.storeId }
                .mapValues { (_, rows) -> ShelfOrder(rows.associate { it.key to it.rank }) }.also { shelfCache = it }
        return orders[storeId] ?: ShelfOrder(emptyMap())
    }

    /** Step AC: [items] in the store's walking order, groups and arranged items included (the list's own order). */
    suspend fun inWalkingOrder(
        items: List<ListItem>,
        storeId: Long = 1,
    ): List<ListItem> {
        val aisles = aisleOrder(storeId)
        return shelfOrder(storeId).walking(
            items,
            aisles,
            { ShelfOrder.Slot(it.aisle, it.catalogId?.let { id -> catalog.byId[id] }?.group, it.mergeKey, it.position) },
            catalog::groupRank,
        )
    }

    /** The walking order and the order within aisles together, re-read whenever listRev changes. */
    fun observeWalkingOrder(storeId: Long = 1): Flow<Pair<List<AisleCode>, ShelfOrder>> =
        dao.observeListRev().filterNotNull().distinctUntilChanged()
            .map { aisleOrder(storeId) to shelfOrder(storeId) }.distinctUntilChanged()

    /**
     * Read-move-write in one transaction (review A.8): two quick taps on the arrows each move from the
     * order the other left, instead of the second overwriting the first. False when [move] had nothing to do.
     */
    suspend fun arrangeWith(
        storeId: Long = 1,
        move: (ShelfOrder) -> ShelfOrder?,
    ): Boolean =
        try {
            db.withTransaction {
                val next = move(shelfOrder(storeId)) ?: return@withTransaction false
                ensureStore(storeId)
                dao.putShelfRanks(next.ranks.map { (k, r) -> ShelfRankEntity(k, r, storeId) })
                shelfCache = shelfCache.orEmpty() + (storeId to next)
                val meta = dao.meta()!!
                dao.putMeta(meta.copy(listRev = meta.listRev + 1))
                true
            }
        } catch (e: Exception) {
            shelfCache = null
            secondStoreCache = null
            throw e
        }

    /** An item's ranks and usual pack follow its key when the catalogue changes it (review A.6). Inside a transaction. */
    private suspend fun renameShelfRanks(
        from: String,
        to: String,
    ) {
        // A newly catalogued custom name keeps its pack preference. Existing destination choices win.
        val packs = dao.storePacks()
        val copied =
            packs.filter { p -> p.key == from && packs.none { it.storeId == p.storeId && it.key == to } }
                .map { it.copy(key = to) }
        if (copied.isNotEmpty()) dao.putStorePacks(copied)
        for (store in dao.stores()) {
            val order = shelfOrder(store.id)
            val next = order.renamed(from, to) ?: continue
            dao.deleteStoreShelfRanks(store.id, order.ranks.keys.filter { it.startsWith("i:") && it.endsWith(":$from") })
            dao.putShelfRanks(next.ranks.map { (k, r) -> ShelfRankEntity(k, r, store.id) })
            shelfCache = shelfCache.orEmpty() + (store.id to next)
        }
    }

    /** A swap: what the item became stands where it stood, and the item keeps its own place for the next time it is wanted. */
    private suspend fun copyShelfRanks(
        from: String,
        to: String,
    ) {
        for (store in dao.stores()) {
            val next = shelfOrder(store.id).copied(from, to) ?: continue
            dao.putShelfRanks(next.ranks.map { (k, r) -> ShelfRankEntity(k, r, store.id) })
            shelfCache = shelfCache.orEmpty() + (store.id to next)
        }
    }

    /** Keeps an arrangement for this trip and the next. Bumps listRev, so the list (and the watch) re-read it. */
    suspend fun arrange(
        order: ShelfOrder,
        storeId: Long = 1,
    ) {
        try {
            db.withTransaction {
                ensureStore(storeId)
                dao.putShelfRanks(order.ranks.map { (k, r) -> ShelfRankEntity(k, r, storeId) })
                shelfCache = shelfCache.orEmpty() + (storeId to order)
                val meta = dao.meta()!!
                dao.putMeta(meta.copy(listRev = meta.listRev + 1))
            }
        } catch (e: Exception) {
            shelfCache = null
            secondStoreCache = null
            throw e
        }
    }

    /** The units setting changed: every live item's text changed, so bump every rev and listRev once. */
    suspend fun unitsChanged() = write { it.unitsChanged() to Unit }

    /** "Always put X in Y" from the review screen. */
    suspend fun setOverride(
        mergeKey: String,
        aisle: AisleCode,
    ) = dao.putOverride(CategoryOverrideEntity(mergeKey, aisle.name, "USER"))

    /** The ingredient's own aisle stands again. */
    suspend fun dropOverride(mergeKey: String) = dao.deleteOverride(mergeKey)

    /** Adds one Claude call to today's usage row, atomically. */
    suspend fun recordUsage(
        date: String,
        model: String,
        inputTokens: Long,
        outputTokens: Long,
        cacheWrite: Long,
        cacheRead: Long,
    ) = db.withTransaction {
        dao.insertUsageIfAbsent(ClaudeUsageEntity(date, model, 0, 0, 0, 0, 0))
        dao.addUsage(date, model, inputTokens, outputTokens, cacheWrite, cacheRead)
    }

    fun observeStaples(): Flow<Set<String>> = dao.observeStaples().map { rows -> rows.map { it.key }.toSet() }

    suspend fun staples(): Set<String> = dao.staples().map { it.key }.toSet()

    suspend fun overrides(): Map<String, AisleCode> = dao.overrides().associate { it.key to AisleCode.valueOf(it.aisleCode) }

    internal suspend fun load(): ShoppingList {
        val meta = requireNotNull(dao.meta()) { "Meta row missing" }
        return ShoppingList(
            items = dao.items().map(Mapping::item).associateBy { it.id },
            uses = dao.uses().map(Mapping::use).associateBy { it.id },
            contributions = dao.contributions().map(Mapping::contribution),
            ticks = dao.ticks().map(Mapping::tick),
            aliases = dao.aliases().associate { it.oldId to it.newId },
            listRev = meta.listRev,
            nextId = meta.nextId,
        )
    }

    /**
     * Writes [new] over [old]: inserts and updates parents first, deletes children first.
     * Items whose mergeKey changed (a re-key) are written last, after the items
     * merged into them are gone: the loser may still hold the new key, and live
     * keys are unique.
     */
    internal suspend fun persist(
        old: ShoppingList,
        new: ShoppingList,
    ) {
        val now = clock()
        // Items gone from the list go first (their ticks and contributions cascade): an
        // edit can drop an item and create another with the same key, and keys are
        // unique among live items.
        val forwarded = ArrayList<ItemAliasEntity>()
        (old.items.keys - new.items.keys).toList().takeIf { it.isNotEmpty() }?.let { gone ->
            // A watch still holding a row merged into one that has now itself been merged is led on to the last of them.
            for (id in old.aliases.filterValues { it in gone }.keys) new.resolve(id)?.let { forwarded += ItemAliasEntity(id, it.id) }
            dao.deleteItems(gone)
            // Nothing may point at a row that is gone for good: its soft-delete stamp and the aliases
            // that led to or from it go with it, or the backup validator refuses the export (review A.2).
            dao.undelete(gone)
            dao.deleteAliasesTouching(gone)
        }
        val changedItems = new.items.values.filter { old.items[it.id] != it }
        val (rekeyed, others) = changedItems.partition { i -> old.items[i.id]?.let { it.mergeKey != i.mergeKey } == true }
        dao.upsertItems(others.map { Mapping.item(it, now) })
        val newlyDeleted = changedItems.filter { it.deletedAt != null && old.items[it.id]?.deletedAt == null }
        dao.putDeleted(newlyDeleted.map { DeletedItemEntity(it.id, it.deletedAt!!) })
        val undeleted = changedItems.filter { it.deletedAt == null && old.items[it.id]?.deletedAt != null }.map { it.id }
        if (undeleted.isNotEmpty()) dao.undelete(undeleted)
        dao.upsertUses(new.uses.values.filter { old.uses[it.id] != it }.map(Mapping::use))
        val oldTicks = old.ticks.associateBy { it.id }
        dao.upsertTicks(new.ticks.filter { oldTicks[it.id] != it }.map(Mapping::tick))
        val oldCs = old.contributions.associateBy { it.id }
        dao.upsertContributions(new.contributions.filter { oldCs[it.id] != it }.map(Mapping::contribution))
        dao.upsertAliases(new.aliases.filter { old.aliases[it.key] != it.value }.map { ItemAliasEntity(it.key, it.value) } + forwarded)

        val newCs = new.contributions.map { it.id }.toSet()
        old.contributions.map { it.id }.filter { it !in newCs }.takeIf { it.isNotEmpty() }?.let { dao.deleteContributions(it) }
        val newTicks = new.ticks.map { it.id }.toSet()
        old.ticks.map { it.id }.filter { it !in newTicks }.takeIf { it.isNotEmpty() }?.let { dao.deleteTicks(it) }
        (old.uses.keys - new.uses.keys).toList().takeIf { it.isNotEmpty() }?.let { dao.deleteUses(it) }
        dao.upsertItems(rekeyed.map { Mapping.item(it, now) })

        val meta = dao.meta()!!
        dao.putMeta(meta.copy(listRev = new.listRev, nextId = new.nextId))
    }

    /** One transaction: load, apply [op], persist. Null from [op] means no change. */
    internal suspend fun <T> write(op: suspend (ShoppingList) -> Pair<ShoppingList, T>?): T? =
        db.withTransaction {
            val old = load()
            val r = op(old) ?: return@withTransaction null
            persist(old, r.first)
            r.second
        }

    // ---- imports (5.2b, 5.2c) ----------------------------------------------------------

    suspend fun storeRecipe(
        url: String?,
        title: String?,
        servings: Int?,
        locale: UnitLocale,
        source: String,
        parsedBy: ParsedBy,
        model: String?,
        claudePending: Boolean,
        lines: List<ParsedIngredient>,
        /** The library entry this is a new copy of (an edit or a re-add); null for a new recipe. */
        libraryKey: String? = null,
        book: String? = null,
        page: String? = null,
    ): StoredRecipe =
        db.withTransaction {
            val r =
                RecipeEntity(
                    0,
                    // As long as a backup accepts (review 2026-11-23, E): a page's own title has no limit, and one
                    // over it made every later backup unrestorable. A link too long to keep is not kept in part.
                    url?.takeIf { it.length <= MAX_TEXT },
                    title?.take(MAX_TEXT),
                    servings,
                    locale.name,
                    clock(),
                    source,
                    parsedBy.name,
                    model,
                    claudePending,
                    libraryKey = libraryKey,
                    book = book?.trim()?.take(MAX_BOOK)?.ifEmpty { null },
                    page = page?.trim()?.take(MAX_PAGE)?.ifEmpty { null },
                )
            val id = dao.insertRecipe(r)
            val rows = lines.map { RecipeLineEntity(0, id, it.section, it.raw, json.encodeToString(ParsedIngredient.serializer(), it)) }
            val ids = dao.insertLines(rows)
            StoredRecipe(r.copy(id = id), rows.zip(ids).zip(lines) { (row, lid), p -> row.copy(id = lid) to p })
        }

    /**
     * Drops a stored recipe that was never confirmed (Cancel, or a re-parse). Never a saved one: a review left open
     * across a restore holds an id that is now another recipe's.
     */
    suspend fun discardRecipe(id: Long) =
        db.withTransaction {
            if (dao.recipe(id)?.lastAddedAt == null && dao.uses().none { it.recipeId == id }) dao.deleteRecipe(id)
        }

    /**
     * "Already on your list — add again?": a use of this page that [usesOnList] would show. [urls] are the ways it is known
     * (as shared, and where a redirect ended): the part after "#" is a place on the page. Only asked, so wrong costs a tap;
     * the library keeps what each was saved under.
     */
    suspend fun alreadyOnList(vararg urls: String): Boolean =
        db.withTransaction {
            val pages = urls.map { it.substringBefore('#') }.toSet()
            val known = dao.recipeUrls().filter { it.substringBefore('#') in pages }
            val recipes = known.flatMap { dao.recipesByUrl(it) }.map { it.id }.toSet()
            if (recipes.isEmpty()) return@withTransaction false
            val l = load()
            val live = l.liveItems.map { it.id }.toSet()
            l.uses.values.any { u ->
                u.recipeId in recipes && u.archivedAt == null && l.contributions.any { it.useId == u.id && it.itemId in live }
            }
        }

    /** The Recipes tab: uses with something on the list, newest first. */
    suspend fun usesOnList(): List<UseSummary> = db.withTransaction { usesOnList(load()) }

    /**
     * [usesOnList] for a list already loaded (from [list]): the recipes and
     * the in-stock decisions come in one query each, not two per use.
     */
    suspend fun usesOnList(l: ShoppingList): List<UseSummary> {
        val live = l.liveItems.map { it.id }.toSet()
        val shown =
            l.uses.values
                .map { u -> u to l.contributionsOfUse(u.id).filter { it.itemId in live } }
                // A recipe stays once its shopping is done (bought, or nothing to buy) as the
                // week's reminder of what to cook, until "Remove from list" or the 7-day archive.
                // Items taken off unbought ("Clear all", deleted by hand) with none bought
                // take the recipe off with them; Undo brings both back. Hand-added items are
                // only shopping, so that card goes with its last item.
                .filter {
                        (u, cs) ->
                    u.archivedAt == null && (cs.isNotEmpty() || (u.kind == UseKind.RECIPE && l.progress(u.id).state in KEPT))
                }
                .sortedByDescending { (u, _) -> u.addedAt }
        if (shown.isEmpty()) return emptyList()
        val manual = manualTitle()
        val recipes = recipesById(shown.mapNotNull { (u, _) -> u.recipeId })
        val inStock =
            shown.map { (u, _) -> u.id }.chunked(MAX_ARGS).flatMap { dao.decisionsFor(it) }
                .filter { it.status == LineStatus.IN_STOCK.name }
                .groupingBy { it.useId }
                .eachCount()
        return shown.map { (u, cs) ->
            val r = u.recipeId?.let { recipes[it] }
            val progress = l.progress(u.id)
            UseSummary(
                useId = u.id,
                recipeId = u.recipeId,
                title = r?.title ?: if (u.kind == UseKind.MANUAL) manual else "Recipe",
                url = r?.url,
                servings = u.servings.takeIf { r?.servingsOriginal != null },
                progress = progress,
                inStockCount = inStock[u.id] ?: 0,
                libraryKey = r?.let { it.libraryKey ?: it.url ?: "r:${it.id}" },
                bookRef = r?.let { bookRef(it.book, it.page) },
                onList = progress.toBuy > 0 || cs.any { l.isDone(it.itemId) },
            )
        }
    }

    /** Title and recipe page of each use in [useIds] (as found in [l]), for the item sheet: one query. */
    suspend fun useLinks(
        l: ShoppingList,
        useIds: Collection<Long>,
    ): Map<Long, UseLink> {
        val recipes = recipesById(useIds.mapNotNull { l.uses[it]?.recipeId })
        val manual = manualTitle()
        return useIds.associateWith { id ->
            val u = l.uses[id]
            val r = u?.recipeId?.let { recipes[it] }
            UseLink(
                r?.title ?: if (u?.kind == UseKind.MANUAL) manual else "Recipe",
                r?.url,
                r?.let { it.libraryKey ?: it.url ?: "r:${it.id}" },
                serves = r?.servingsOriginal != null,
            )
        }
    }

    /** Each line in [ids] as its recipe wrote it ("300g mushrooms, sliced"), for the item sheet: one query per 500. */
    suspend fun rawLines(ids: Collection<Long>): Map<Long, String> =
        ids.distinct().chunked(MAX_ARGS).flatMap { dao.linesById(it) }.associate { it.id to it.raw }

    /** What "Added by hand" is called. */
    suspend fun manualTitle(): String = dao.meta()?.manualTitle ?: MANUAL_TITLE

    /**
     * Renames a use: a recipe's every copy (so the library shows it too), or
     * "Added by hand" itself, where blank goes back to that. Bumps listRev, so
     * the list and the Recipes tab re-read.
     */
    suspend fun renameUse(
        useId: Long,
        title: String,
    ) = db.withTransaction {
        val l = load()
        val use = l.uses[useId] ?: return@withTransaction
        val name = title.trim().take(MAX_TITLE)
        val meta = dao.meta()!!
        if (use.kind == UseKind.MANUAL) {
            dao.putMeta(meta.copy(manualTitle = name.takeIf { it.isNotEmpty() && it != MANUAL_TITLE }, listRev = meta.listRev + 1))
            return@withTransaction
        }
        if (name.isEmpty()) return@withTransaction
        val r = use.recipeId?.let { dao.recipe(it) } ?: return@withTransaction
        dao.renameRecipes(r.libraryKey ?: r.url ?: "r:${r.id}", name)
        dao.putMeta(meta.copy(listRev = meta.listRev + 1))
    }

    /** Renames a library entry, and any copy of it on the list. */
    suspend fun renameLibrary(
        key: String,
        title: String,
    ) = db.withTransaction {
        val name = title.trim().take(MAX_TITLE)
        if (name.isEmpty() || dao.renameRecipes(key, name) == 0) return@withTransaction
        val meta = dao.meta()!!
        dao.putMeta(meta.copy(listRev = meta.listRev + 1))
    }

    private suspend fun recipesById(ids: Collection<Long>): Map<Long, RecipeEntity> =
        ids.distinct().chunked(MAX_ARGS).flatMap { dao.recipes(it) }.associateBy { it.id }

    // ---- the recipe library -------------------------------------------------------------

    /**
     * Ratings, cooking notes and photos, by library entry. They are not the list, so no
     * rev moves; a recipe removed from the library keeps its row, so its Undo (or saving
     * the same page again) brings them back.
     */
    fun observeRecipeNotes(): Flow<Map<String, RecipeNoteEntity>> =
        dao.observeRecipeNotes().map {
                rows ->
            rows.associateBy { it.libraryKey }
        }

    suspend fun recipeNote(key: String): RecipeNoteEntity? = dao.recipeNote(key)

    /** The library entry a stored recipe belongs to, as [observeLibrary] names it. */
    suspend fun libraryKeyOf(recipeId: Long): String? = dao.recipe(recipeId)?.let { it.libraryKey ?: "r:${it.id}" }

    /** Stars out of 5; null (or 0) clears them. */
    suspend fun setRating(
        key: String,
        stars: Int?,
    ) = changeNote(key) { it.copy(rating = stars?.takeIf { s -> s in 1..MAX_STARS }) }

    /** The cook's own notes ("10 min longer", "half the chilli"); blank clears them. */
    suspend fun setCookingNotes(
        key: String,
        notes: String,
    ) = changeNote(key) { it.copy(notes = notes.trim().take(MAX_COOKING_NOTES).ifEmpty { null }) }

    /** The photo shown for the recipe: a file name in the app's photo folder (null for none), and where it came from. */
    suspend fun setRecipePhoto(
        key: String,
        photo: String?,
        fromUrl: String?,
    ) = changeNote(key) { it.copy(photo = photo?.take(MAX_TITLE), photoUrl = fromUrl?.take(MAX_URL)) }

    /**
     * The start-up tidy of ratings, notes and photos whose recipe is gone for good. A recipe removed from the
     * library keeps its copies until nothing uses them (the purge of forgotten copies), and a planned meal keeps
     * naming it, so its note is kept while any of those does. Once nothing does, the note is marked, and kept
     * [keepMs] more: saving the same page again in that time brings its stars, notes and photo back. After that
     * it is deleted, and the photo sweep that follows takes a photo nothing else shows. Never during an
     * interrupted restore (start-up runs this after recovery). The number deleted.
     */
    suspend fun retireOrphanNotes(
        now: Long,
        keepMs: Long = NOTE_KEEP_MS,
    ): Int =
        db.withTransaction {
            val named = dao.namedLibraryKeys().toSet()
            var deleted = 0
            for (n in dao.recipeNotes()) {
                val since = n.orphanedAt
                when {
                    n.libraryKey in named -> if (since != null) dao.setNoteOrphanedAt(n.libraryKey, null)
                    since == null -> dao.setNoteOrphanedAt(n.libraryKey, now)
                    now - since >= keepMs -> {
                        dao.deleteRecipeNote(n.libraryKey)
                        deleted++
                    }
                }
            }
            dao.dropGoneFromCollections()
            deleted
        }

    /** Every photo file a recipe shows: what a sweep of the photo folder must keep. */
    suspend fun photosInUse(): Set<String> = dao.photosInUse().toSet()

    /** The page's photo, remembered so it can be fetched; a photo already chosen is left alone. */
    suspend fun offerRecipePhoto(
        key: String,
        url: String,
    ) = changeNote(key) { if (it.photo == null && it.photoUrl == null) it.copy(photoUrl = url.take(MAX_URL)) else it }

    /**
     * The method a page gave for the recipe, kept with its library entry: the latest import of the page wins (a site
     * corrects its recipes), and an import that found none leaves what is kept alone.
     */
    suspend fun offerRecipeMethod(
        key: String,
        steps: List<String>,
    ) {
        val text = steps.map { it.trim().take(MAX_STEP) }.filter { it.isNotEmpty() }.take(MAX_STEPS).joinToString("\n")
        if (text.isNotEmpty()) changeNote(key) { it.copy(method = text) }
    }

    // ---- nutrition ------------------------------------------------------------------------

    /**
     * What a saved recipe's nutrition is worked out from: its latest copy as it is written (the lines as parsed, the
     * locale they were read in, what it says it serves) and what you said about it. Nothing of the list: not what was
     * at home or bought, not how many it is on the list for. Null when the recipe isn't saved.
     */
    suspend fun nutritionSource(key: String): NutritionSource? =
        db.withTransaction {
            val recipe = savedCopy(key) ?: return@withTransaction null
            val lines = dao.lines(recipe.id).map { json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) }
            // Kept by an older or a damaged row: read as nothing said, never as a reason not to open the recipe.
            val edits = NutritionEdits.decode(dao.recipeNote(key)?.nutrition) ?: NutritionEdits.NONE
            NutritionSource(recipe.id, lines, UnitLocale.valueOf(recipe.unitLocale), recipe.servingsOriginal, edits, usual())
        }

    /**
     * What you said about a saved recipe's nutrition, in place of what was kept; nothing said clears it. It is the
     * library entry's, like its stars: the recipe's lines and everything on the list are left exactly as they were, and
     * no rev moves. False, and nothing written, when it says something impossible or the recipe isn't saved.
     *
     * It puts [edits] in place of whatever is kept, unread: a screen changes what is kept with [changeNutrition].
     */
    suspend fun setNutritionEdits(
        key: String,
        edits: NutritionEdits,
    ): Boolean =
        db.withTransaction {
            if (edits.problem() != null || savedCopy(key) == null) return@withTransaction false
            val text = edits.takeUnless { it.isEmpty }?.encode()
            if (text != null && text.length > NutritionEdits.MAX_JSON) return@withTransaction false
            changeNote(key) { it.copy(nutrition = text) }
            true
        }

    /**
     * A change to what is kept about a saved recipe's nutrition, read, decided and written in one transaction. [change]
     * is given the recipe and everything kept as they are at that moment, and answers what to keep, or null when that is
     * not what the screen asking had seen (the line gone, something else said about it meanwhile). So a correction made
     * on another screen between a screen's look and its save is neither lost nor written over.
     *
     * What is to be remembered with it ([NutritionWrite.remember]) names, for each entry, what the screen saw kept for
     * the same thing, or that it saw nothing: if that is not what is kept now, nothing is written, the correction
     * included. The correction and what is remembered with it are kept together or not at all.
     */
    suspend fun changeNutrition(
        key: String,
        change: (NutritionSource) -> NutritionWrite?,
    ): NutritionKept =
        db.withTransaction {
            val source = nutritionSource(key) ?: return@withTransaction NutritionKept.REFUSED
            val write = change(source) ?: return@withTransaction NutritionKept.STALE
            if (write.edits.problem() != null) return@withTransaction NutritionKept.REFUSED
            val text = write.edits.takeUnless { it.isEmpty }?.encode()
            if (text != null && text.length > NutritionEdits.MAX_JSON) return@withTransaction NutritionKept.REFUSED
            if (write.remember.any { it.was != keptUsual(it.entry.key) }) return@withTransaction NutritionKept.STALE
            if (!canRemember(write.remember.map { it.entry })) return@withTransaction NutritionKept.REFUSED
            changeNote(key) { it.copy(nutrition = text) }
            write.remember.forEach { keepUsual(it.entry) }
            NutritionKept.KEPT
        }

    // ---- nutrition: what is remembered for every recipe -------------------------------------

    /**
     * What you asked to be remembered: which food a name means, what one of something weighs. A row that can't be
     * read, or sits under a key that isn't its own, is not in it: it is never a reason for a recipe not to open.
     */
    fun observeUsual(): Flow<Usual> = dao.observeNutritionUsual().map(::usualOf).distinctUntilChanged()

    suspend fun usual(): Usual = usualOf(dao.nutritionUsual())

    private fun usualOf(rows: List<NutritionUsualEntity>): Usual = Usual(rows.mapNotNull(::soundUsual))

    private fun soundUsual(row: NutritionUsualEntity): UsualEntry? = UsualEntry.decode(row.entry)?.takeIf { it.key == row.key }

    /** Every one of [entries] can be kept: each says something possible, no two are the same thing, and there is room. */
    private suspend fun canRemember(entries: List<UsualEntry>): Boolean {
        if (entries.isEmpty()) return true
        if (entries.any { it.problem() != null || it.encode().length > UsualEntry.MAX_JSON }) return false
        val keys = entries.map { it.key }
        if (keys.toSet().size != keys.size) return false
        return dao.countNutritionUsual() + keys.count { dao.nutritionUsual(it) == null } <= UsualEntry.MAX_ENTRIES
    }

    /** What is kept for the same thing as [key] now; null for nothing, or for a row that is nobody's. */
    private suspend fun keptUsual(key: String): UsualEntry? = dao.nutritionUsual(key)?.let(::soundUsual)

    private suspend fun keepUsual(e: UsualEntry) = dao.putNutritionUsual(NutritionUsualEntity(e.key, e.encode(), clock()))

    /**
     * Remembers [entry] for every recipe, in place of [was]: what the asker saw kept for the same thing, or null for
     * nothing. No recipe is written to and no rev moves: each saved recipe's estimate is worked out again from it the
     * next time it is read. False, and nothing kept, when [was] is not what is kept now, it says something impossible,
     * or there are already as many as are kept.
     */
    suspend fun rememberUsual(
        entry: UsualEntry,
        was: UsualEntry?,
    ): Boolean =
        db.withTransaction {
            if (was != keptUsual(entry.key) || !canRemember(listOf(entry))) return@withTransaction false
            keepUsual(entry)
            true
        }

    /**
     * What one of [was] weighs, changed for every recipe. [was] is the entry as the screen showed it: false, and nothing
     * changed, when that is no longer what is kept (changed or forgotten meanwhile), or the weight can't be one.
     */
    suspend fun changeUsualWeight(
        was: UsualEntry,
        grams: String,
    ): Boolean =
        db.withTransaction {
            val now = was.copy(grams = grams.trim())
            if (was.kind != UsualKind.WEIGHT || now.problem() != null) return@withTransaction false
            if (keptUsual(was.key) != was) return@withTransaction false
            keepUsual(now)
            true
        }

    /**
     * Forgets [was], as the screen showed it: from now on a line that says this is read by the table's own rules again.
     * What was said about any one recipe stays with that recipe. True when it is gone (already gone is gone); false,
     * and nothing forgotten, when what is kept for the same thing is no longer [was].
     */
    suspend fun forgetUsual(was: UsualEntry): Boolean =
        db.withTransaction {
            val row = dao.nutritionUsual(was.key) ?: return@withTransaction true
            if (soundUsual(row) != was) return@withTransaction false
            dao.deleteNutritionUsual(was.key)
            true
        }

    /**
     * Forgets everything remembered, and says what it was, for [restoreUsual]. Recipes' own corrections are not touched.
     * [shown] is the list the asker was looking at: null, and nothing forgotten, when that is not what is kept now, so
     * that nothing goes that was never seen.
     */
    suspend fun forgetAllUsual(shown: List<UsualEntry>): List<UsualEntry>? =
        db.withTransaction {
            val all = usual().entries
            if (all.toSet() != shown.toSet()) return@withTransaction null
            dao.clearNutritionUsual()
            all
        }

    /** Undo of [forgetUsual] and [forgetAllUsual]: each of [entries] back, unless something was remembered for the same thing since. */
    suspend fun restoreUsual(entries: List<UsualEntry>) =
        db.withTransaction {
            for (e in entries) {
                if (dao.nutritionUsual(e.key) == null && canRemember(listOf(e))) keepUsual(e)
            }
        }

    // ---- ready to cook --------------------------------------------------------------------

    /** "Ready to cook" by hand: what it needs is in. False when it was already: it keeps the day it was. */
    suspend fun markReady(key: String): Boolean {
        var marked = false
        changeNote(key) {
            marked = it.readySince == null
            if (marked) it.copy(readySince = clock()) else it
        }
        return marked
    }

    /** Undo of [markReady]. */
    suspend fun unmarkReady(key: String) = changeNote(key) { it.copy(readySince = null) }

    /**
     * "Mark as cooked": no longer ready to cook. The list, the freezer and what "Most used" counts are left alone. Null,
     * and nothing changed, when it wasn't ready: the second of two taps.
     */
    suspend fun markCooked(key: String): BeforeCooked? {
        var before: BeforeCooked? = null
        changeNote(key) {
            if (it.readySince == null) return@changeNote it
            before = BeforeCooked(it.readySince, it.lastCookedAt)
            it.copy(readySince = null, lastCookedAt = clock())
        }
        return before
    }

    /** Undo of [markCooked]. */
    suspend fun undoCooked(
        key: String,
        before: BeforeCooked,
    ) = changeNote(key) { it.copy(readySince = before.readySince, lastCookedAt = before.lastCookedAt) }

    /**
     * Ready to cook from [stamp]: the saved recipes of [useIds] something was bought for, with nothing left to buy on
     * [l], whichever shop each thing came from. One cooked since any of it was bought is not: that was the cooking of it.
     * Only what this shop, or this taking off, is about ([useIds]): what else is bought was cooked, or not, before there
     * was a mark to say so. How many became ready.
     */
    private suspend fun markReady(
        l: ShoppingList,
        useIds: Set<Long>,
        stamp: Long,
    ): Int {
        val ticked = l.ticks.associate { it.id to it.at }
        val bought = HashMap<Long, Long>()
        for (u in useIds.mapNotNull { l.uses[it] }) {
            val recipe = u.recipeId.takeIf { u.kind == UseKind.RECIPE && u.archivedAt == null } ?: continue
            val shares = l.contributionsOfUse(u.id).filter { it.coveredBy != null }
            if (shares.isEmpty() || l.progress(u.id).toBuy > 0) continue
            bought.merge(recipe, shares.minOf { ticked[it.coveredBy] ?: u.addedAt }, ::maxOf)
        }
        val recipes = recipesById(bought.keys)
        val last = HashMap<String, Long>()
        for ((id, at) in bought) recipes[id]?.let { last.merge(it.libraryKey ?: it.url ?: "r:${it.id}", at, ::maxOf) }
        var n = 0
        for ((key, at) in last) {
            if (dao.recipesByKey(key).none { it.lastAddedAt != null }) continue
            val was = dao.recipeNote(key)
            if (was?.readySince != null || (was?.lastCookedAt ?: Long.MIN_VALUE) >= at) continue
            changeNote(key) { it.copy(readySince = stamp) }
            n++
        }
        return n
    }

    /**
     * The uses with something still to buy, and nothing ticked that waits for Finish: that is what says they are ready.
     * Ticked on a row that still wants more for somebody else counts too: it is on the list, bought, and not finished.
     */
    private fun waiting(l: ShoppingList): Set<Long> {
        val live = l.liveItems.map { it.id }.toSet()
        return l.uses.keys.filter { id ->
            l.progress(id).toBuy > 0 && l.contributionsOfUse(id).none { it.coveredBy != null && it.itemId in live }
        }.toSet()
    }

    private suspend fun changeNote(
        key: String,
        f: (RecipeNoteEntity) -> RecipeNoteEntity,
    ) {
        if (key.isEmpty() || key.length > MAX_URL) return
        db.withTransaction {
            val was = dao.recipeNote(key) ?: RecipeNoteEntity(key)
            val now = f(was)
            // Rated, noted or given a photo: something cares about it, whatever the next check finds.
            if (now != was) dao.putRecipeNote(now.copy(updatedAt = clock(), orphanedAt = null))
        }
    }

    // ---- the freezer ----------------------------------------------------------------------

    /** What is in the freezer, frozen longest ago first. It is not the list: no rev moves, and nothing here is stock. */
    fun observeFreezer(): Flow<List<FrozenFood>> =
        combine(dao.observeFreezer(), dao.observeLibrary()) { rows, saved ->
            val titles = saved.associate { (it.libraryKey ?: "r:${it.id}") to it.title }
            rows.map {
                frozenFood(it, titles[it.libraryKey])
            }
        }

    internal fun frozenFood(
        row: FreezerEntryEntity,
        title: String?,
    ) = FrozenFood(row.id, title ?: row.name, row.portions, LocalDate.ofEpochDay(row.frozenOn), row.libraryKey, row.batchId)

    private val nutritionCalculator by lazy { NutritionCalculator() }

    /**
     * What one portion of the saved recipe [key] holds as it stands now, worked out from the recipe as saved and what
     * was said about it ([nutritionSource]) and from nothing else. Null when it isn't saved. Call it in a transaction.
     */
    internal suspend fun portionNow(
        key: String,
        source: FigureSource,
    ): MealSnapshot? = nutritionSource(key)?.let { MealSnapshot.of(estimate(it), source, clock()) }

    internal fun estimate(of: NutritionSource): RecipeNutrition =
        nutritionCalculator.estimate(of.lines, of.locale, of.servings, of.edits, of.usual)

    /** How many the saved recipe [key] was last put on the list for, while that is likely what is being cooked; else null. */
    internal suspend fun cookingFor(key: String): Int? = dao.lastPlanned(key)?.takeIf { clock() - it.addedAt < COOKED_WITHIN_MS }?.servings

    /**
     * [portions] of [name] into the freezer, on their own; more of the same thing frozen on the same day joins it. Null, and
     * nothing written, for a blank name, or when there would be more than [MAX_PORTIONS] of it. No cooked batch is touched,
     * and nothing joins a line that was moved out of one ([CookedBatches.freeze]), whatever its figures.
     */
    suspend fun putInFreezer(
        name: String,
        portions: Int,
        frozenOn: LocalDate,
        libraryKey: String? = null,
    ): Long? =
        db.withTransaction {
            val called = frozenName(name)
            val key = libraryKey?.takeIf { it.length in 1..MAX_URL }
            if (called.isEmpty() || portions < 1 || !freezable(frozenOn)) return@withTransaction null
            // Put in after the batch there is was begun, they are said to be after it, whatever the clock says; and they
            // don't join what went in before it, or nobody could tell how many were since ([MealPreview.frozenLately]).
            val begun = key?.let { CookedBatches.current(dao, it) }?.startedAt
            // A saved recipe's batch keeps what a portion of it holds today: the recipe may be another by the time it is eaten.
            val batch = key?.let { portionNow(it, FigureSource.BATCH) }?.let { it.copy(takenAt = maxOf(it.takenAt, (begun ?: -1) + 1)) }
            val same =
                dao.freezer().firstOrNull {
                    it.batchId == null && it.frozenOn == frozenOn.toEpochDay() && it.libraryKey == key &&
                        (key != null || it.name.equals(called, ignoreCase = true)) &&
                        // One line is one batch: portions with other figures, or with none recorded, are another line.
                        (if (batch == null) it.batch == null else batch.same(MealSnapshot.decode(it.batch))) &&
                        (batch == null || begun == null || CookedBatches.frozenAt(it) > begun)
                }
            val total = portions + (same?.portions ?: 0)
            if (total > MAX_PORTIONS) return@withTransaction null
            val new =
                dao.putFreezerEntry(
                    same?.copy(portions = total) ?: FreezerEntryEntity(0, key, called, total, frozenOn.toEpochDay(), batch?.encode()),
                )
            same?.id ?: new
        }

    /**
     * "− N portions +": how many are left. None left, it goes; answers what was there, for Undo ([restoreFrozen]).
     * Taking a portion out says nothing about it being eaten: nothing is logged.
     */
    suspend fun setPortions(
        id: Long,
        portions: Int,
    ): FreezerReceipt? =
        db.withTransaction {
            val was = dao.freezer().firstOrNull { it.id == id } ?: return@withTransaction null
            if (portions < 1) dao.deleteFreezerEntry(id) else dao.putFreezerEntry(was.copy(portions = portions.coerceAtMost(MAX_PORTIONS)))
            FreezerReceipt(was, was.batchId?.let { dao.cookedBatch(it) }, listEpoch())
        }

    /**
     * Undo of [putInFreezer]: those [portions] out again, whatever was there before them or was taken since. Never out of
     * a line moved out of a cooked batch, nor, when the [epoch] they went in under is given, after a restore.
     */
    suspend fun takeBackFrozen(
        id: Long,
        portions: Int,
        epoch: Long? = null,
    ): UndoResult =
        db.withTransaction {
            if (epoch != null && epoch != listEpoch()) return@withTransaction UndoResult.RESTORED
            val line = dao.freezer().firstOrNull { it.id == id } ?: return@withTransaction UndoResult.ALREADY
            if (line.batchId != null) return@withTransaction UndoResult.FREEZER_CHANGED
            setPortions(id, line.portions - portions)
            UndoResult.UNDONE
        }

    /** What it is called, how many and when it was frozen, corrected. A saved recipe's portions keep the recipe's name. */
    suspend fun editFrozen(
        id: Long,
        name: String,
        portions: Int,
        frozenOn: LocalDate,
    ): Boolean =
        db.withTransaction {
            val was = dao.freezer().firstOrNull { it.id == id } ?: return@withTransaction false
            val called = if (was.libraryKey != null) was.name else name.trim().take(MAX_TITLE).trim()
            if (called.isEmpty() || portions !in 1..MAX_PORTIONS || !freezable(frozenOn)) return@withTransaction false
            dao.putFreezerEntry(was.copy(name = called, portions = portions, frozenOn = frozenOn.toEpochDay()))
            true
        }

    /**
     * Undo of taking the last portion out, or of taking it off the freezer's list: the line again as it was. Not over a
     * line that is there, nor after a restore; and one moved out of a cooked batch only while that batch is as it was
     * then, or its portions could be back in the batch and here too.
     */
    suspend fun restoreFrozen(was: FreezerReceipt): UndoResult =
        db.withTransaction {
            if (was.epoch != listEpoch()) return@withTransaction UndoResult.RESTORED
            if (dao.freezer().any { it.id == was.line.id }) return@withTransaction UndoResult.FREEZER_CHANGED
            if (!sourceStands(was)) return@withTransaction UndoResult.BATCH_CHANGED
            dao.putFreezerEntry(was.line)
            UndoResult.UNDONE
        }

    /** The batch [was] came out of is there and just as it was; of a line that came out of none, there is nothing to say. */
    internal suspend fun sourceStands(was: FreezerReceipt): Boolean {
        val id = was.line.batchId ?: return true
        return was.batch?.id == id && dao.cookedBatch(id) == was.batch
    }

    /** A day something could have been frozen: not to come (a day's grace, for a clock that moved), nor before freezers. */
    internal fun freezable(on: LocalDate): Boolean = on.toEpochDay() in 0..clock() / MS_PER_DAY + 1

    // ---- collections of saved recipes ---------------------------------------------------

    /** Every collection, A–Z. Like the notes, they are not the list: no rev moves. */
    fun observeCollections(): Flow<List<RecipeCollection>> =
        dao.observeCollections().map { rows ->
            rows.map { (c, rs) -> RecipeCollection(c.id, c.name, c.ingredients, rs.associate { it.libraryKey to it.included }) }
                .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
        }

    /**
     * A collection made ([id] null) or changed, with every hand-made choice in it replaced by [chosen]. Null, and
     * nothing written, for a blank name, one another collection has, or a collection deleted meanwhile.
     */
    suspend fun saveCollection(
        id: Long?,
        name: String,
        ingredients: String?,
        chosen: Map<String, Boolean>,
    ): Long? =
        db.withTransaction {
            val called = name.trim().take(MAX_COLLECTION_NAME).trim()
            val all = dao.collections()
            if (called.isEmpty() || all.any { it.id != id && it.name.equals(called, ignoreCase = true) }) return@withTransaction null
            if (id != null && all.none { it.id == id }) return@withTransaction null
            val rule = ingredients?.trim()?.take(MAX_COLLECTION_RULE)?.ifEmpty { null }
            val new = dao.putCollection(RecipeCollectionEntity(id ?: 0, called, rule))
            // An upsert that updated answers -1.
            val saved = id ?: new
            dao.clearCollectionRecipes(saved)
            dao.putCollectionRecipes(
                chosen.filterKeys { it.length in 1..MAX_URL }.map { (key, included) -> CollectionRecipeEntity(saved, key, included) },
            )
            saved
        }

    /** One recipe put in a collection, kept out of it, or (null) left to the collection's ingredients. */
    suspend fun setInCollection(
        id: Long,
        key: String,
        included: Boolean?,
    ) = db.withTransaction {
        if (key.length !in 1..MAX_URL || dao.collections().none { it.id == id }) return@withTransaction
        if (included == null) {
            dao.deleteCollectionRecipe(id, key)
        } else {
            dao.putCollectionRecipes(listOf(CollectionRecipeEntity(id, key, included)))
        }
    }

    /** The collection goes; its recipes stay saved. */
    suspend fun deleteCollection(id: Long) = dao.deleteCollection(id)

    /** Undo of [deleteCollection]: false when its name has been given to another since. */
    suspend fun restoreCollection(c: RecipeCollection): Boolean =
        db.withTransaction {
            if (dao.collections().any { it.id == c.id || it.name.equals(c.name, ignoreCase = true) }) return@withTransaction false
            dao.insertCollections(listOf(RecipeCollectionEntity(c.id, c.name, c.ingredients)))
            dao.putCollectionRecipes(c.chosen.map { (key, included) -> CollectionRecipeEntity(c.id, key, included) })
            true
        }

    /** Step AA: per saved recipe, how many times it has gone on the list and when it last did (see [ListDao.observeMealUse]). */
    fun observeAddedToList(): Flow<Map<String, AddedToList>> =
        dao.observeMealUse().map { rows -> rows.associate { it.key to AddedToList(it.n, it.lastAt, it.servings) } }

    /** Every recipe that has been on the list (its latest copy), the one added longest ago first. */
    fun observeLibrary(): Flow<List<LibraryRecipe>> =
        dao.observeLibrary().map { rows ->
            val counts = rows.map { it.id }.chunked(MAX_ARGS).flatMap { dao.lineCounts(it) }.associate { it.recipeId to it.n }
            rows.map { r ->
                LibraryRecipe(
                    r.id,
                    r.libraryKey ?: "r:${r.id}",
                    r.title ?: "Recipe",
                    r.url,
                    counts[r.id] ?: 0,
                    r.lastAddedAt ?: 0,
                    r.book,
                    r.page,
                    r.servingsOriginal,
                )
            }
        }

    /**
     * "Edit" on a saved recipe: the copy the review stored becomes the library's
     * entry, without touching the list. It keeps its place (a moment after the
     * copy it replaces, not "added today"), and [jobId] is done in the same write.
     * [edit] false: a reviewed import kept without adding it ("Save recipe only").
     */
    suspend fun saveToLibrary(
        recipeId: Long,
        jobId: Long?,
        edit: Boolean = false,
    ) = db.withTransaction {
        val r = dao.recipe(recipeId) ?: return@withTransaction
        val key = r.libraryKey ?: r.url ?: "r:${r.id}"
        val previous = savedCopy(key, except = recipeId)
        dao.markAdded(recipeId, (previous?.lastAddedAt ?: clock()) + 1)
        val serves = r.servingsOriginal
        // Corrected, not rewritten: only with the same amounts is a new number true of the copies already on the list.
        if (edit && serves != null && previous != null && sameAmounts(previous.id, recipeId)) {
            relabel(key, previous.servingsOriginal, serves, like = previous.id)
        }
        addedToLibrary(recipeId, keepTime = true)
        jobId?.let { dao.setJobState(it, "DONE") }
        val meta = dao.meta()!!
        dao.putMeta(meta.copy(listRev = meta.listRev + 1))
    }

    /** The library entry's latest saved copy, or null. */
    internal suspend fun savedCopy(
        key: String,
        except: Long? = null,
    ): RecipeEntity? =
        dao.recipesByKey(key)
            .filter { it.id != except && it.lastAddedAt != null }
            .maxWithOrNull(compareBy<RecipeEntity> { it.lastAddedAt }.thenBy { it.id })

    private suspend fun amounts(recipeId: Long) =
        dao.lines(recipeId).map { json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) }
            .map { Triple(it.quantity, it.quantityMax, it.unit) }

    /**
     * No ingredient the two copies share has another amount: [b] is [a] corrected (a line added or taken out, and how
     * many it serves), not written again for another number. By name and which of that name, so "2 onions" made
     * "1 onion" is another amount whatever else stayed.
     */
    private suspend fun sameAmounts(
        a: Long,
        b: Long,
    ): Boolean {
        suspend fun byName(id: Long): Map<Pair<String, Int>, Triple<Rational?, Rational?, QtyUnit?>> {
            val seen = HashMap<String, Int>()
            return dao.lines(id).map { json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) }.associate { p ->
                val name = p.name.trim().lowercase()
                val nth = seen.merge(name, 1, Int::plus)!!
                (name to nth) to Triple(p.quantity, p.quantityMax, p.unit)
            }
        }
        val one = byName(a)
        val other = byName(b)
        val shared = one.keys.intersect(other.keys)
        return shared.isNotEmpty() && shared.all { one[it] == other[it] }
    }

    /**
     * "Set servings" on a saved recipe: how many it serves as it is written. No amount changes, on the recipe or on the
     * list ([relabel]). False when the recipe is gone.
     */
    suspend fun setRecipeServings(
        key: String,
        servings: Int,
    ): Boolean =
        db.withTransaction {
            if (servings !in 1..MAX_SERVINGS) return@withTransaction false
            val latest = savedCopy(key) ?: return@withTransaction false
            relabel(key, latest.servingsOriginal, servings, like = latest.id)
            val meta = dao.meta()!!
            dao.putMeta(meta.copy(listRev = meta.listRev + 1))
            true
        }

    /** The review's own copy, not kept yet: how many it serves as written, where the recipe doesn't say (or, on an edit, says it wrong). */
    suspend fun withServings(
        stored: StoredRecipe,
        servings: Int,
    ): StoredRecipe {
        dao.setServingsOriginal(stored.recipe.id, servings)
        return stored.copy(recipe = stored.recipe.copy(servingsOriginal = servings))
    }

    /**
     * The recipe serves [to] as written: news about each of its copies with the amounts of [like] that says nothing, or
     * that says [from]. What
     * those put on the list keeps its amounts and is for that many now, so the next "− Serves N +" scales from the truth.
     * Where that is no whole number (3 of a 4 that is really 6) it rounds down (never below 1), so the amounts are enough for
     * the number shown.
     */
    private suspend fun relabel(
        key: String,
        from: Int?,
        to: Int,
        like: Long,
    ) {
        fun now(
            servings: Int,
            said: Int?,
        ) = if (said == null || said <= 0) to else (servings * to / said).coerceIn(1, MAX_SERVINGS)
        val written = amounts(like)
        val copies =
            dao.recipesByKey(key).filter { it.servingsOriginal == null || it.servingsOriginal == from }
                .filter { it.id == like || amounts(it.id) == written || sameAmounts(it.id, like) }.associateBy { it.id }
        for (id in copies.keys) dao.setServingsOriginal(id, to)
        val old = load()
        val uses = old.uses.values.mapNotNull { u -> copies[u.recipeId]?.let { u.id to now(u.servings, it.servingsOriginal) } }.toMap()
        persist(old, uses.entries.fold(old) { l, (id, n) -> l.relabelUse(id, n) })
        for (m in dao.mealsOfRecipe(key)) {
            // A meal whose shopping is over still says what was cooked ("Cooking for N").
            val n = if (m.useId in old.uses) uses[m.useId] else m.servings?.takeIf { from != null }?.let { now(it, from) }
            if (n != null && n != m.servings) dao.setMealServings(m.id, n)
        }
    }

    /**
     * In the transaction that put [recipeId] on the list: it becomes its library
     * entry's latest copy. Older unused copies go, except the one before it, which
     * Undo brings back.
     */
    private suspend fun addedToLibrary(
        recipeId: Long,
        keepTime: Boolean = false,
        /** The list's own copy this is an edit of. */
        editOf: Long? = null,
    ) {
        if (keepTime) {
            prune(recipeId)
            return
        }
        val key = dao.recipe(recipeId)?.let { it.libraryKey ?: it.url ?: "r:${it.id}" }
        val saved = key?.let { savedCopy(it, except = recipeId) }
        // "Delete recipe", and then an edit of the copy still on the list: of this shopping only. Marked as added it
        // put the recipe back in Recipes, stars, notes and all.
        val deleted = saved == null && editOf?.let { dao.recipe(it) }?.let { it.libraryKey != null && it.lastAddedAt == null } == true
        if (deleted) return
        // A recipe saved already keeps its place among them (a moment after the copy before, as [saveToLibrary]): put
        // on the list again it is not saved again, and "Recently saved" and every order's last word go by when it was.
        dao.markAdded(recipeId, correctedSince(recipeId, editOf) ?: saved?.lastAddedAt?.plus(1) ?: clock())
        prune(recipeId)
    }

    /**
     * When [editOf] was saved, if the recipe has been corrected in Recipes since: an edit of the list's older copy
     * ([recipeId]) is then of this shopping only, and stays behind the corrected one. Null otherwise.
     */
    private suspend fun correctedSince(
        recipeId: Long,
        editOf: Long?,
    ): Long? {
        val was = editOf?.let { dao.recipe(it) } ?: return null
        val saved = dao.recipe(recipeId)?.libraryKey?.let { savedCopy(it, except = recipeId) }?.takeIf { it.id != was.id } ?: return null

        suspend fun said(r: RecipeEntity) = listOf(r.title, r.book, r.page) to dao.lines(r.id).map { it.parsedJson }
        return was.lastAddedAt?.takeIf { said(saved) != said(was) }
    }

    /** Older copies of [recipeId]'s entry that nothing on the list uses go, all but one. */
    private suspend fun prune(recipeId: Long) {
        val key = dao.recipe(recipeId)?.libraryKey ?: return
        val older =
            dao.recipesByKey(key)
                .filter { it.id != recipeId && it.lastAddedAt != null }
                .sortedWith(compareByDescending<RecipeEntity> { it.lastAddedAt }.thenByDescending { it.id })
        for (r in older.drop(1)) if (dao.usesOfRecipe(r.id) == 0) dao.deleteRecipe(r.id)
    }

    /**
     * "Remove from your recipes": leaves the library. The copies stay until the
     * start-up purge, so [restoreToLibrary] (Undo) can bring the entry back.
     * Returns what to restore.
     */
    suspend fun removeFromLibrary(key: String): RemovedFromLibrary? =
        db.withTransaction {
            val saved = dao.recipesByKey(key).filter { it.lastAddedAt != null }
            // Gone already (a second tap): nothing to say, and no Undo that would bring nothing back.
            if (saved.isEmpty()) return@withTransaction null
            // Its portions in the freezer stay, under the name it had last.
            saved.maxByOrNull { it.lastAddedAt!! }?.title?.let { dao.nameFrozen(key, it.trim().take(MAX_TITLE)) }
            dao.forgetKey(key)
            // Its stars and notes wait for it, saved again; what was bought for it by then is another matter.
            val note = dao.recipeNote(key)
            if (note?.readySince != null) dao.putRecipeNote(note.copy(readySince = null))
            RemovedFromLibrary(key, saved.map { it.id to it.lastAddedAt!! }, note?.readySince)
        }

    /** Undo of [removeFromLibrary]. */
    suspend fun restoreToLibrary(removed: RemovedFromLibrary) =
        db.withTransaction {
            for ((id, at) in removed.copies) dao.setLastAdded(id, at)
            if (removed.readySince != null) changeNote(removed.key) { it.copy(readySince = removed.readySince) }
        }

    /** The parsed lines of each recipe in [ids] (the recipe search's index): one query per 900. */
    suspend fun ingredientsOf(ids: List<Long>): Map<Long, List<ParsedIngredient>> =
        ids.distinct().chunked(MAX_ARGS).flatMap { dao.linesFor(it) }.groupBy({ it.recipeId }) {
            json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson)
        }

    /** What each recipe takes of the catalogue's ingredients, as it is written: what "Goes well with" compares. */
    suspend fun usesOf(ids: List<Long>): Map<Long, Map<String, GoesWell.Use>> {
        val lines = ingredientsOf(ids)
        val recipes = ids.distinct().chunked(MAX_ARGS).flatMap { dao.recipes(it) }
        return recipes.associate { it.id to merger.uses(lines[it.id].orEmpty(), UnitLocale.valueOf(it.unitLocale)) }
    }

    /** "Add to list" from the library: the recipe and its lines, as stored. */
    suspend fun librarySource(recipeId: Long): Pair<RecipeEntity, List<ParsedIngredient>>? =
        db.withTransaction {
            val recipe = dao.recipe(recipeId) ?: return@withTransaction null
            recipe to dao.lines(recipeId).map { json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) }
        }

    /**
     * "Meals this week": a saved recipe straight on to the list, as "Add to list"
     * and then "Add N items" would put it with nothing changed on the review:
     * staples at home, every other line added, at [servings] (the recipe's own
     * when null). A fresh copy of the recipe is stored, as the review does. The
     * result, or null when the recipe is gone or has no lines.
     */
    suspend fun addSavedRecipe(
        recipeId: Long,
        servings: Int? = null,
        /** Plan it as one of this week's meals too (false: the planner links it itself). */
        plan: Boolean = true,
    ): ApplyResult? {
        val (r, lines) = librarySource(recipeId) ?: return null
        if (lines.isEmpty()) return null
        val stored =
            storeRecipe(
                r.url,
                r.title,
                r.servingsOriginal,
                UnitLocale.valueOf(r.unitLocale),
                r.source,
                runCatching { ParsedBy.valueOf(r.parsedBy) }.getOrDefault(ParsedBy.RULES),
                r.model,
                false,
                lines,
                r.libraryKey ?: r.url ?: "r:${r.id}",
                r.book,
                r.page,
            )
        // The preview reads the list outside apply's transaction: a change in between is Stale, so try again.
        repeat(3) {
            val result = apply(preview(stored, servings ?: r.servingsOriginal), plan = plan)
            if (result is ApplyResult.Applied) return result
        }
        discardRecipe(stored.recipe.id)
        return ApplyResult.Stale
    }

    /**
     * "Edit" on the Recipes tab: the recipe as it went on the list for [useId] —
     * the recipe, its lines in order, the indices of those marked in stock — and
     * the use's servings. A line swiped off the list since ("I have this already") is in stock too: saving the edit
     * would put it back. One bought is not, whether its row is still there or went with a finished trip. Null when the use or recipe is gone.
     */
    suspend fun editSource(useId: Long): EditSource? =
        db.withTransaction {
            val l = load()
            val use = l.uses[useId] ?: return@withTransaction null
            val recipe = use.recipeId?.let { dao.recipe(it) } ?: return@withTransaction null
            val rows = dao.lines(recipe.id)
            val onList =
                l.contributionsOfUse(useId)
                    .filter { it.coveredBy != null || l.items[it.itemId]?.deletedAt == null }
                    .mapNotNull { it.recipeLineId }.toSet()
            val inStock =
                dao.decisions(useId)
                    .filter { it.status == LineStatus.IN_STOCK.name || it.status == LineStatus.ADDED.name && it.recipeLineId !in onList }
                    .map { it.recipeLineId }.toSet()
            EditSource(
                recipe,
                rows.map { json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) },
                rows.indices.filter { rows[it].id in inStock },
                use.servings,
            )
        }

    /** "Show ingredients" on "Added by hand": its items in words ("500 g mince"), in list order; null when [useId] isn't that use. */
    suspend fun manualLines(useId: Long): List<String>? =
        db.withTransaction {
            handItems(load(), useId)?.map { (item, cs) ->
                val total = cs.map { it.qty }.reduce { a, b -> a + b }
                val produce = item.aisle == AisleCode.PRODUCE
                listOfNotNull(Display.amount(total, produce = produce, hint = cs.last().unitHint), item.displayName).joinToString(" ")
            }
        }

    /**
     * "Edit" on "Added by hand": a line per item and kind of amount, each the amount exactly as it is on the list. Read
     * back from [manualLines]' words, a pint of milk was 570 ml, and "2 + 200 g" of onions was two onions.
     */
    suspend fun handLines(useId: Long): List<ParsedIngredient> =
        db.withTransaction {
            handItems(load(), useId).orEmpty()
                .flatMap { (item, cs) -> handLines(item, cs) }
                .mapIndexed { i, p -> p.copy(sourceLine = i) }
        }

    private fun handLines(
        item: ListItem,
        cs: List<Contribution>,
    ): List<ParsedIngredient> {
        val parts = cs.map { it.qty }.reduce { a, b -> a + b }.parts.filterValues { it > Rational.ZERO }
        if (parts.isEmpty()) return listOf(ParsedIngredient(raw = item.displayName, name = item.displayName))
        return parts.map { (k, v) ->
            val key = BaseKey.decode(k)
            // In the unit it was typed in ("2 lb"), when that is a weight or a volume; a count's unit is part of what it is.
            val typed = cs.last { k in it.qty.parts }.unitHint?.takeIf { it.dimension == key.dimension && key.dimension != Dimension.COUNT }
            val unit =
                when (key.dimension) {
                    Dimension.MASS -> typed ?: QtyUnit.G
                    Dimension.VOLUME -> typed ?: QtyUnit.ML
                    Dimension.COUNT -> key.countUnit
                }
            val said = Display.amount(QtyBase(mapOf(k to v)), produce = item.aisle == AisleCode.PRODUCE, hint = unit)
            ParsedIngredient(
                raw = listOfNotNull(said, item.displayName).joinToString(" "),
                name = item.displayName,
                quantity = v / (typed?.baseFactor(UnitLocale.UK) ?: Rational.ONE),
                unit = unit,
            )
        }
    }

    /** What the hand-added use [useId] has on the list, in list order; null when it isn't that use. */
    private fun handItems(
        l: ShoppingList,
        useId: Long,
    ): List<Pair<ListItem, List<Contribution>>>? {
        if (l.uses[useId]?.kind != UseKind.MANUAL) return null
        return l.contributionsOfUse(useId)
            .groupBy { it.itemId }
            .mapNotNull { (itemId, cs) -> l.items[itemId]?.takeIf { it.deletedAt == null }?.let { it to cs } }
            .sortedBy { (item, _) -> item.position }
    }

    /** The list a review shows against: without [replacing], the use an edit replaces. */
    private fun without(
        l: ShoppingList,
        replacing: Long?,
    ): ShoppingList = replacing?.takeIf { it in l.uses }?.let { l.removeUse(it) } ?: l

    suspend fun preview(
        stored: StoredRecipe,
        servings: Int?,
        decisions: Map<String, RowDecision>? = null,
        /** "Just this time" aisle moves from the review screen. */
        extraOverrides: Map<String, AisleCode> = emptyMap(),
        /** The use an edit replaces, left out of the list the preview is against. */
        replacing: Long? = null,
    ): Preview {
        val incoming =
            merger.incoming(
                stored.recipe.id,
                stored.recipe.servingsOriginal,
                servings ?: stored.recipe.servingsOriginal,
                UnitLocale.valueOf(stored.recipe.unitLocale),
                stored.lines.map { (row, p) -> row.id to p },
                overrides() + extraOverrides,
            )
        val d = decisions ?: merger.defaultDecisions(incoming, staples())
        return merger.preview(without(snapshot(), replacing), incoming, d)
    }

    /**
     * "Add N items" on the review screen (Stale → "List changed — review updated"). [jobId], the import being reviewed, is marked done in the same
     * transaction, so a crash can't leave it offered again after the items went on.
     */
    suspend fun apply(
        preview: Preview,
        jobId: Long? = null,
        /** An edit: this use (and its items, ticks and decisions) is replaced by the new one. */
        replacing: Long? = null,
        /** An edit of "Added by hand": the lines go back as hand-added items, with no recipe kept. */
        manual: Boolean = false,
        /**
         * A new recipe on the list is one of this week's meals (Release B): planned and
         * linked in this transaction. An edit keeps the meals of the use it replaces.
         */
        plan: Boolean = true,
    ): ApplyResult =
        db.withTransaction {
            val old = load()
            // Read before the old use goes: its meals' link is cleared with it (SET NULL).
            val replacedMeals = replacing?.let { dao.mealsOfUse(it) }.orEmpty()
            val oldRecipe = replacing?.let { old.uses[it]?.recipeId }
            val kind = if (manual) UseKind.MANUAL else UseKind.RECIPE
            // An edit replaces the use; what was bought for it follows the new one (KNOWN_ISSUES #20).
            val (base, replaced) = replacing?.takeIf { it in old.uses }?.let { old.removeUseKeeping(it) } ?: (old to null)
            val asSwapped = if (replaced == null || manual) preview else keepingSwaps(old, replaced.use.id, preview)
            when (val r = merger.apply(base, asSwapped, clock(), kind)) {
                is ApplyResult.Applied -> {
                    persist(old, stillSetAside(old, replaced?.let { r.list.inheritPurchases(it, r.useId) } ?: r.list))
                    jobId?.let { dao.setJobState(it, "DONE") }
                    if (manual) {
                        // The review's stored copy was only there to be reviewed.
                        preview.incoming.recipeId?.let { id ->
                            db.openHelper.writableDatabase.execSQL("DELETE FROM Recipe WHERE id = ?", arrayOf(id))
                        }
                        return@withTransaction r
                    }
                    dao.putDecisions(preview.lineStatus.map { (line, s) -> LineDecisionEntity(r.useId, line, s.name) })
                    preview.incoming.recipeId?.let { addedToLibrary(it, editOf = oldRecipe) }
                    planApplied(r.useId, preview, replacedMeals, plan && replacing == null)
                    // The edited recipe was stored afresh; the old one goes once nothing uses it.
                    if (oldRecipe != null && oldRecipe != preview.incoming.recipeId && dao.uses().none { it.recipeId == oldRecipe }) {
                        db.openHelper.writableDatabase.execSQL("DELETE FROM Recipe WHERE id = ?", arrayOf(oldRecipe))
                    }
                    r
                }
                ApplyResult.Stale -> r
            }
        }

    /**
     * An edit of [useId], as it is on [old]: what was swapped on the list ("Swap for onion", just this time) is no part of
     * the recipe, whose line still says shallots. A line the edit left alone goes back on the row it was swapped to, so
     * the swap stands, and shallots bought as onions are not asked for again.
     */
    private suspend fun keepingSwaps(
        old: ShoppingList,
        useId: Long,
        preview: Preview,
    ): Preview {
        val use = old.uses.getValue(useId)
        val recipe = use.recipeId?.let { dao.recipe(it) } ?: return preview
        val shares =
            old.contributionsOfUse(useId)
                .filter { it.coveredBy != null || old.items[it.itemId]?.deletedAt == null }
                .groupBy { it.recipeLineId }
        val lines = dao.lines(recipe.id).map { it.id to json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) }
        val locale = UnitLocale.valueOf(recipe.unitLocale)
        val was = merger.incoming(recipe.id, recipe.servingsOriginal, use.servings, locale, lines, overrides()).lines
        // By ingredient: what its lines are filed as now, when that is one other thing.
        val swapped =
            was.filter { it.recipeLineId in shares }.groupBy { it.target.mergeKey }.mapNotNull { (key, ls) ->
                val on = ls.flatMap { shares.getValue(it.recipeLineId) }.map { old.items.getValue(it.itemId) }
                val row = on.last().takeIf { r -> r.mergeKey != key && on.all { it.mergeKey == r.mergeKey } } ?: return@mapNotNull null
                key to (ls.map { it.parsed.raw }.toSet() to NewItem(row.mergeKey, row.catalogId, row.normName, row.displayName, row.aisle))
            }.toMap()
        val same =
            preview.incoming.lines.mapNotNull { l ->
                swapped[l.target.mergeKey]?.takeIf { (raws, _) -> l.parsed.raw in raws }?.let { (_, to) -> l.recipeLineId to to }
            }.toMap()
        if (same.isEmpty()) return preview
        // Before the review's own rows: the recipe's own onions keep the aisle it gave them.
        val rows = preview.rows.mapNotNull { r -> r.lineIds.firstNotNullOfOrNull { same[it] }?.let { r.copy(target = it) } }
        return preview.copy(
            rows = rows + preview.rows,
            contributions = preview.contributions.map { c -> same[c.recipeLineId]?.let { c.copy(mergeKey = it.mergeKey) } ?: c },
        )
    }

    /** An edit takes its rows off and puts them back: what couldn't be found on this trip still can't. */
    private fun stillSetAside(
        old: ShoppingList,
        next: ShoppingList,
    ): ShoppingList =
        old.liveItems.filter { old.isUnavailable(it.id) }.fold(next) { l, was ->
            l.itemByKey(was.mergeKey)?.let { l.markUnavailable(it.id, was.unavailableAt!!) } ?: l
        }

    /**
     * In [apply]'s transaction: the meals of a replaced use follow the new one, at its
     * servings; or a new recipe on the list is planned for this week, linked to its use.
     */
    private suspend fun planApplied(
        useId: Long,
        preview: Preview,
        replacedMeals: List<PlannedMealEntity>,
        planNew: Boolean,
    ) {
        val recipe = preview.incoming.recipeId?.let { dao.recipe(it) } ?: return
        val servings = preview.incoming.servings.takeIf { recipe.servingsOriginal != null }
        for (m in replacedMeals) {
            dao.linkMeal(m.id, useId)
            dao.setMealServings(m.id, servings)
        }
        if (replacedMeals.isNotEmpty() || !planNew) return
        val week = Week.of(clock()).startEpochDay
        val key = recipe.libraryKey ?: recipe.url ?: "r:${recipe.id}"
        // Already planned this week and not on the list (never added, or taken off unbought
        // since): this is that meal going on, not a second one — the planner's own rule.
        val l = load()
        dao.plannedMeals(week).firstOrNull { it.libraryKey == key && it.pendingOn(l) }?.let {
            dao.linkMeal(it.id, useId)
            dao.setMealServings(it.id, servings)
            return
        }
        dao.insertPlannedMeal(
            PlannedMealEntity(
                weekStart = week,
                libraryKey = recipe.libraryKey ?: recipe.url ?: "r:${recipe.id}",
                servings = servings,
                position = dao.nextMealPosition(week),
                useId = useId,
                addedAt = clock(),
            ),
        )
    }

    /**
     * Undo of an import: the use and everything that cascades, and the recipe if nothing
     * else uses it. Something of it bought meanwhile (a tick on the phone or the watch
     * while the snackbar showed) stays bought: then only what is still needed comes off.
     */
    suspend fun undoImport(useId: Long) {
        db.withTransaction {
            val old = load()
            val cs = old.contributionsOfUse(useId)
            if (cs.any { it.coveredBy != null }) {
                val kept = old.withdraw(cs.filter { it.coveredBy == null }.map { it.id }.toSet()) ?: old
                persist(old, shelved(kept, useId))
                return@withTransaction
            }
            val use = old.uses[useId]
            val recipeId = use?.recipeId
            // The meal the import planned goes with it; one planned before the import, which
            // the import went on as, stays planned and is not on the list again.
            val (planned, linked) = dao.mealsOfUse(useId).partition { use == null || it.addedAt >= use.addedAt }
            planned.map { it.id }.takeIf { it.isNotEmpty() }?.let { dao.deletePlannedMeals(it) }
            for (m in linked) dao.linkMeal(m.id, null)
            persist(old, old.removeUse(useId))
            if (recipeId != null && dao.uses().none { it.recipeId == recipeId }) {
                db.openHelper.writableDatabase.execSQL("DELETE FROM Recipe WHERE id = ?", arrayOf(recipeId))
            }
        }
    }

    /**
     * An add undone with something of it bought since: the purchase stays, and the recipe is off the list as "Remove
     * from list" leaves one ([removeFromList]). Left there it stayed "On your list" with nothing to buy, and the next
     * Finish called it ready to cook.
     */
    private fun shelved(
        l: ShoppingList,
        useId: Long,
    ): ShoppingList {
        val use = l.uses[useId]?.takeIf { it.kind == UseKind.RECIPE && it.archivedAt == null } ?: return l
        return l.copy(uses = l.uses + (useId to use.copy(archivedAt = clock())), listRev = l.listRev + 1)
    }

    /** [shelved], for [Planner.takeBack]. */
    internal suspend fun shelve(useId: Long) {
        db.withTransaction {
            val l = load()
            val next = shelved(l, useId)
            if (next !== l) persist(l, next)
        }
    }

    /** "Remove from list": what went, for [restoreUse] (Undo); null when there was no such use. */
    suspend fun removeUse(useId: Long): UseRemoval? =
        db.withTransaction {
            val old = load()
            val (next, removed) = old.removeUseKeeping(useId)
            if (removed == null) return@withTransaction null
            // The use's review decisions cascade with it; Undo wants them back too.
            val decisions = dao.decisions(useId)
            val meals = dao.mealsOfUse(useId).map { it.id }
            persist(old, next)
            UseRemoval(removed, decisions, meals)
        }

    /**
     * "Remove from list" as the Recipes tab offers it: the use and its items when nothing
     * of it was bought. Else a purchase is never undone: only its unbought shares come
     * off, its bought rows stay as they are (the trip records them on Finish shopping),
     * and the use is archived so the recipe leaves the Recipes tab. Null when there was
     * no such use.
     */
    suspend fun removeFromList(useId: Long): ListRemoval? =
        db.withTransaction {
            val l = load()
            val use = l.uses[useId] ?: return@withTransaction null
            val cs = l.contributionsOfUse(useId)
            if (cs.none { it.coveredBy != null }) return@withTransaction removeUse(useId)?.let { ListRemoval(use = it) }
            val w = l.withdrawKeeping(cs.filter { it.coveredBy == null }.map { it.id }.toSet())
            // Off the list already (a second tap): nothing to do, and no Undo to take the place of the first one's.
            if (w == null && use.archivedAt != null) return@withTransaction null
            val kept = w?.first ?: l
            // The hand-added group is never archived: later hand adds go into it, and it would stay hidden.
            val archive = use.kind == com.robert4lyf.hypershop.core.merge.UseKind.RECIPE
            val after = if (archive) use.copy(archivedAt = clock()) else use
            val next = kept.copy(uses = kept.uses + (useId to after), listRev = kept.listRev + 1)
            persist(l, next)
            // Not the spare that fewer servings left of a purchase: the recipe never asked for that.
            val asked = cs.filter { !it.noScale }.mapNotNull { it.recipeLineId }.toSet()
            val bought = cs.filter { it.coveredBy != null && !(it.noScale && it.recipeLineId in asked) }
            ListRemoval(withdrawn = w?.second, archived = if (archive && use.archivedAt == null) useId else null, bought = bought)
        }

    /** Undo of [removeFromList]. False when nothing could come back (see [restoreUse]). */
    suspend fun undoRemoveFromList(r: ListRemoval): Boolean =
        db.withTransaction {
            r.use?.let { return@withTransaction restoreUse(it) }
            val old = load()
            var next = old
            r.archived?.let { id ->
                old.uses[id]?.takeIf { it.archivedAt != null }?.let {
                    next = next.copy(uses = next.uses + (id to it.copy(archivedAt = null)), listRev = next.listRev + 1)
                }
            }
            val w = r.withdrawn ?: Withdrawn(emptyList(), emptyList())
            next.reinstate(w.copy(contributions = w.contributions + r.bought))?.let { next = it }
            if (next === old) return@withTransaction false
            persist(old, next)
            true
        }

    /**
     * Undo of [removeUse]. False when the use was back already, or its recipe copy
     * has gone meanwhile (the start-up purge; a use must have its recipe).
     */
    suspend fun restoreUse(r: UseRemoval): Boolean =
        db.withTransaction {
            val recipeId = r.removed.use.recipeId
            if (recipeId != null && dao.recipe(recipeId) == null) return@withTransaction false
            // Its meal went on the list again meanwhile (Add to the list): bringing this back would need it twice.
            if (r.meals.any { id -> dao.plannedMeal(id)?.useId.let { it != null && it != r.removed.use.id } }) return@withTransaction false
            val old = load()
            var next = old.restoreUse(r.removed) ?: return@withTransaction false
            // An item that came back under a key the catalogue has since moved on from
            // (an ingredient edit) joins the item now at the new key, or takes it.
            for (item in r.removed.items) {
                // Only rows this Undo brought back; a row that stayed is the re-key's business.
                if (item.id in old.items) continue
                val restored = next.items[item.id] ?: continue
                if (restored.normName.isEmpty()) continue
                val target = merger.target(restored.normName, null, overrides())
                if (target.mergeKey != restored.mergeKey) next = next.swapItem(item.id, target) ?: next
            }
            persist(old, next)
            // Only decisions of lines the copy still has: a decision's line is a foreign key.
            val lines = recipeId?.let { id -> dao.lines(id).map { it.id }.toSet() }.orEmpty()
            dao.putDecisions(r.decisions.filter { it.recipeLineId in lines })
            for (id in r.meals) if (dao.plannedMeal(id)?.useId == null) dao.linkMeal(id, r.removed.use.id)
            true
        }

    /** False when the use is gone (removed meanwhile, from another screen or by Undo). */
    suspend fun rescaleUse(
        useId: Long,
        servings: Int,
    ): Boolean = write { l -> if (useId in l.uses) rescaled(l, useId, servings) to true else null } ?: false

    /** [ShoppingList.rescaleUse] with the recipe's own lines, for what it buys as whole fruit. In the caller's transaction. */
    internal suspend fun rescaled(
        l: ShoppingList,
        useId: Long,
        servings: Int,
    ): ShoppingList {
        val recipe = l.uses[useId]?.recipeId?.let { dao.recipe(it) }
        val serves = recipe?.servingsOriginal?.takeIf { it > 0 } ?: return l.rescaleUse(useId, servings)
        val locale = UnitLocale.valueOf(recipe.unitLocale)
        val lines = dao.lines(recipe.id).associate { it.id to json.decodeFromString(ParsedIngredient.serializer(), it.parsedJson) }
        return l.rescaleUse(useId, servings) { line, n ->
            lines[line]?.let { merger.fruitFor(it, locale, Rational.of(n.toLong(), serves.toLong())) }
        }
    }

    suspend fun lineStatuses(useId: Long): Map<Long, LineStatus> =
        dao.decisions(useId).associate {
            it.recipeLineId to LineStatus.valueOf(it.status)
        }

    // ---- ticking and manual changes (5.2b, 5.2c) -----------------------------------------

    suspend fun tick(itemId: Long): Boolean = write { l -> l.tick(itemId, clock(), TickSource.PHONE)?.let { it to true } } ?: false

    /** The sheet's button: bought or not, as it said when it was tapped, whatever the watch did meanwhile. */
    suspend fun setBought(
        itemId: Long,
        bought: Boolean,
    ): Boolean =
        write { l ->
            when {
                bought -> l.tick(itemId, clock(), TickSource.PHONE)
                l.isDone(itemId) -> l.untick(itemId)
                else -> null
            }?.let { it to true }
        } ?: false

    suspend fun untick(itemId: Long): Boolean = write { l -> l.untick(itemId)?.let { it to true } } ?: false

    /**
     * The tick button: unticks a DONE item, else ticks it. Decided inside the
     * write, so a quick second tap undoes the first even before the list redraws.
     */
    suspend fun toggle(itemId: Long): Boolean =
        write { l ->
            (if (l.isDone(itemId)) l.untick(itemId) else l.tick(itemId, clock(), TickSource.PHONE))?.let { it to true }
        } ?: false

    /** X.8: "Not available" on this trip; false when there is nothing to set aside (bought, gone, already set aside). */
    suspend fun markUnavailable(itemId: Long): Boolean = write { l -> l.markUnavailable(itemId, clock())?.let { it to true } } ?: false

    /** "Available after all", and Undo of [markUnavailable]. */
    suspend fun markAvailable(itemId: Long): Boolean = write { l -> l.markAvailable(itemId)?.let { it to true } } ?: false

    suspend fun manualAdd(
        name: String,
        qty: QtyBase,
        unitHint: QtyUnit?,
    ): Long =
        write { l ->
            val target = merger.target(name, null, overrides())
            l.manualAdd(target, qty, unitHint, clock())
        }!!

    /**
     * Step AB: a hand add that says what it did: the item, the contribution it added (what Undo takes back,
     * [takeBackHandAdds]), the aisle it is in and whether the item was on the list already.
     */
    suspend fun addByHand(
        name: String,
        qty: QtyBase,
        unitHint: QtyUnit?,
    ): HandAdded =
        write { l ->
            val target = merger.target(name, null, overrides())
            val existed = l.itemByKey(target.mergeKey) != null
            val (next, itemId) = l.manualAdd(target, qty, unitHint, clock())
            next to HandAdded(itemId, next.contributions.last().id, next.items.getValue(itemId).aisle, existed)
        }!!

    /** Undo of hand adds: what they added and nobody has bought since ([ShoppingList.withdraw]). */
    suspend fun takeBackHandAdds(contributions: Set<Long>) = write { l -> l.withdraw(contributions)?.let { it to Unit } }

    fun target(name: String): NewItem = merger.target(name)

    fun catalogEntry(name: String) = merger.catalogEntry(name)

    /** Validate before any write. Nested repository operations share this Room transaction. */
    suspend fun editItem(
        itemId: Long,
        expectedRev: Long,
        name: String?,
        total: QtyBase?,
        aisle: AisleCode?,
        alwaysAisle: Boolean,
        libraryEdit: PendingLibraryEditEntity? = null,
        packChanged: Boolean = false,
        pack: QtyBase? = null,
        storeId: Long = 1,
    ): Long =
        db.withTransaction {
            val before = load()
            val item = requireNotNull(before.items[itemId]?.takeIf { it.deletedAt == null }) { "This item is no longer on the list" }
            require(item.rev == expectedRev) { "This item changed on the phone or watch. Reopen it before saving." }
            require(name == null || name.isNotBlank()) { "Enter an ingredient name" }
            val collision = name?.let { before.itemByKey(merger.target(it, null, overrides()).mergeKey) }?.takeIf { it.id != itemId }
            // A rename-only merge carries every contribution. A total on the source must never replace the destination's total.
            require(collision == null || total == null) { "Rename and merge first, then reopen the combined item to change its amount." }
            if (total != null) {
                require(!total.isPresence && total.parts.values.all { it > Rational.ZERO }) { "Enter a positive amount" }
                val bought = before.contributionsOf(itemId).filter { it.coveredBy != null }.fold(QtyBase.PRESENCE) { q, c -> q + c.qty }
                // Compared as the edit will read it (KNOWN_ISSUES #50): "3" for a bought "2 cloves" is 3 cloves, not
                // 3 of something else and no cloves.
                val asRead = before.typedTotal(itemId, total)
                require(bought.parts.all { (key, value) -> (asRead.parts[key] ?: Rational.ZERO) >= value }) {
                    "The total cannot be less than what is already bought. Correct the purchase first."
                }
            }
            if (packChanged) {
                require(dao.stores().any { it.id == storeId }) { "Store no longer exists" }
                require(pack == null || (pack.parts.size == 1 && pack.parts.values.all { it > Rational.ZERO })) {
                    "Enter one positive pack size"
                }
            }
            val resultId = name?.let { renameItem(itemId, it) } ?: itemId
            total?.let { editQuantity(resultId, it) }
            // A rename into a row already on the list leaves that row in its aisle (ShoppingList.aisleAfterEdit).
            val renamed = load()
            val chosenAisle = renamed.aisleAfterEdit(itemId, resultId, item.aisle, aisle)
            if (chosenAisle != null && (renamed.items[resultId]?.aisle != chosenAisle || (aisle != null && alwaysAisle))) {
                moveAisle(resultId, chosenAisle, aisle != null && alwaysAisle)
            }
            libraryEdit?.let { dao.putPendingLibraryEdit(it) }
            if (packChanged) {
                val key = requireNotNull(load().items[resultId]).mergeKey
                if (pack == null) {
                    dao.deleteStorePack(storeId, key)
                } else {
                    dao.putStorePacks(listOf(StorePackEntity(storeId, key, json.encodeToString(QtyBase.serializer(), pack))))
                }
                touchListRev()
            }
            resultId
        }

    suspend fun packPreference(
        storeId: Long,
        key: String,
    ): QtyBase? =
        dao.storePacks().firstOrNull { it.storeId == storeId && it.key == key }?.let { json.decodeFromString(QtyBase.serializer(), it.qty) }

    suspend fun pendingLibraryEdits(): List<PendingLibraryEditEntity> = dao.pendingLibraryEdits()

    suspend fun completeLibraryEdit(id: String) = dao.deletePendingLibraryEdit(id)

    suspend fun editQuantity(
        itemId: Long,
        total: QtyBase,
    ) = write { it.editQuantity(itemId, total, clock()) to Unit }

    /**
     * Step AD.10: a row swiped away. Only its unbought shares come off ([ShoppingList.withdrawKeeping]): a row with
     * nothing bought goes; one partly bought stays as what was bought, since nothing undoes a purchase. Null when
     * nothing on it is unbought. The last thing a recipe waited for, it is ready to cook. Undo: [undoRemoveUnbought].
     */
    suspend fun removeUnbought(itemId: Long): Withdrawn? =
        db.withTransaction {
            val stamp = clock()
            val waiting = waiting(load())
            write { l ->
                val ids = l.contributionsOf(itemId).filter { it.coveredBy == null }.map { it.id }.toSet()
                l.withdrawKeeping(ids)
            }?.copy(at = stamp)?.also { markReady(load(), waiting, stamp) }
        }

    /**
     * "Remove them" after [finished]: what it left goes, those of it not bought since; more of the same thing added
     * meanwhile stays. A recipe that was waiting for nothing else is ready to cook. What went (Undo: [undoRemoveUnbought],
     * then [undoFinish]) and how many recipes are ready from this shop.
     */
    suspend fun takeOffLeft(finished: Finished): Pair<Withdrawn?, Int> =
        db.withTransaction {
            val waiting = waiting(load())
            val gone = write { l -> l.withdrawKeeping(finished.leftShares) }
            // A row the shop left partly bought is, with the rest taken off, bought and nothing more: it goes with that
            // shop, into its trip and under its stamp, so the one Undo brings it back. Left on the list it was a bought
            // row that took a second Finish (and made a second trip) to clear.
            val l = load()
            val rows = gone?.contributions.orEmpty().map { it.itemId }.toSet()
            val done = l.liveItems.filter { it.id in rows && l.isDone(it.id) }
            if (done.isNotEmpty()) {
                persist(l, l.finishRows(done.map { it.id }.toSet(), finished.stamp))
                recordTrip(l, done, finished.stamp, into = dao.tripAt(finished.stamp)?.id)
            }
            val boughtFor = done.flatMap { l.contributionsOf(it.id) }.map { it.useId }.toSet()
            gone to finished.ready + markReady(load(), waiting + boughtFor, finished.stamp)
        }

    /** Undo of [removeUnbought] and [takeOffLeft]: the shares back, unbought. False when nothing could come back. */
    suspend fun undoRemoveUnbought(w: Withdrawn): Boolean =
        db.withTransaction {
            if (w.at != 0L) dao.clearReadyAt(w.at)
            // Read before the write: which of the lines are juice, bought as whole fruit, and for how many each is written.
            val fruit = fruitOf(load(), w.servings.keys)
            write { l -> l.reinstate(w, fruit)?.let { it to true } } ?: false
        }

    /** How many whole lemons or limes each line of juice of [useIds]' recipes is at so many servings ([rescaled]'s rule). */
    private suspend fun fruitOf(
        l: ShoppingList,
        useIds: Set<Long>,
    ): (Long, Int) -> Rational? {
        val lines = HashMap<Long, Triple<ParsedIngredient, UnitLocale, Int>>()
        for (recipe in useIds.mapNotNull { l.uses[it]?.recipeId }.distinct().mapNotNull { dao.recipe(it) }) {
            val serves = recipe.servingsOriginal?.takeIf { it > 0 } ?: continue
            val locale = UnitLocale.valueOf(recipe.unitLocale)
            for (line in dao.lines(recipe.id)) {
                lines[line.id] = Triple(json.decodeFromString(ParsedIngredient.serializer(), line.parsedJson), locale, serves)
            }
        }
        return { line, n ->
            lines[line]?.let { (p, locale, serves) -> merger.fruitFor(p, locale, Rational.of(n.toLong(), serves.toLong())) }
        }
    }

    /** Soft-deletes; returns the stamp for Undo. */
    suspend fun softDelete(itemId: Long): Long = takeOff { l, stamp -> l.softDelete(itemId, stamp) }

    /** What [f] takes off goes, and a recipe that waited for nothing else is ready to cook. The stamp of both, for [undoDelete]. */
    private suspend fun takeOff(f: (ShoppingList, Long) -> ShoppingList): Long =
        db.withTransaction {
            val stamp = clock()
            val waiting = waiting(load())
            write { f(it, stamp) to Unit }
            markReady(load(), waiting, stamp)
            stamp
        }

    suspend fun finishShopping(): Long = finish().stamp

    /**
     * "Finish shopping", with the number of ticked items it removed, counted inside
     * the write. What was bought is kept as a trip ([TripItemEntity]) in the same
     * transaction, for Buy again; Undo ([undoDelete]) takes the trip back too. A saved recipe bought for, with nothing
     * of it left to buy, is ready to cook ([RecipeNoteEntity.readySince]).
     */
    suspend fun finish(): Finished {
        val stamp = clock()
        return db.withTransaction {
            val old = load()
            val done = old.liveItems.filter { old.isDone(it.id) }
            val setAside = old.liveItems.filter { it.unavailableAt != null && !old.isDone(it.id) }.associate { it.id to it.unavailableAt!! }
            val next = old.finishShopping(stamp)
            persist(old, next)
            recordTrip(old, done, stamp)
            val shares = next.liveItems.flatMap { next.contributionsOf(it.id) }.filter { it.coveredBy == null }.map { it.id }.toSet()
            // Bought for in this shop, on a row that goes or on one that stays for somebody else's share of it. Nothing
            // ticked is no shop: a tap on Finish that finds nothing changes nothing.
            val boughtFor = old.liveItems.flatMap { old.contributionsOf(it.id) }.filter { it.coveredBy != null }.map { it.useId }.toSet()
            val ready = if (done.isEmpty()) 0 else markReady(old, boughtFor, stamp)
            Finished(stamp, done.size, setAside, next.liveItems.size, shares, ready)
        }
    }

    /**
     * One row per item bought, however many recipes wanted it. [TripItemEntity.byHand]
     * only when nothing but hands put it there: a recipe's onions whose amount was
     * raised (a hand-added share) are still a recipe's, not a household regular.
     */
    private suspend fun recordTrip(
        l: ShoppingList,
        bought: List<com.robert4lyf.hypershop.core.merge.ListItem>,
        stamp: Long,
        /** The trip these belong to, when it is there already ([takeOffLeft]). */
        into: Long? = null,
    ) {
        if (bought.isEmpty()) return
        val tripId = into ?: dao.insertTrip(TripEntity(finishedAt = stamp))
        val manual = l.uses.values.filter { it.kind == UseKind.MANUAL }.map { it.id }.toSet()
        dao.insertTripItems(
            bought.map { item ->
                val cs = l.contributionsOf(item.id)
                val byHand = cs.filter { it.useId in manual }.takeIf { it.size == cs.size }.orEmpty()
                TripItemEntity(
                    tripId = tripId,
                    mergeKey = item.mergeKey,
                    displayName = item.displayName,
                    aisleCode = item.aisle.name,
                    byHand = byHand.isNotEmpty(),
                    qty =
                        byHand.takeIf { it.isNotEmpty() }?.map { it.qty }?.reduce { a, b -> a + b }?.let {
                            json.encodeToString(QtyBase.serializer(), it)
                        },
                    unitHint = byHand.lastOrNull()?.unitHint?.serial,
                )
            },
        )
        dao.pruneTrips(MAX_TRIPS)
    }

    suspend fun clearAll(): Long = takeOff { l, stamp -> l.clearAll(stamp) }

    /**
     * Undo of [finish]: as [undoDelete], and the items it had set aside are set aside again (KNOWN_ISSUES #50: they
     * came back as plain items to buy). Only those still on the list, not bought and not set aside since.
     */
    suspend fun undoFinish(finished: Finished) =
        db.withTransaction {
            undoDelete(finished.stamp)
            write { l ->
                var next = l
                for ((id, at) in finished.setAside) next = next.markUnavailable(id, at) ?: next
                next to Unit
            }
        }

    /** Undo of [softDelete], [clearAll] and [finish]; the recipes that made ready to cook are not. */
    suspend fun undoDelete(stamp: Long) =
        db.withTransaction {
            write { it.undoDelete(stamp) to Unit }
            dao.clearReadyAt(stamp)
            // Undo of "Finish shopping": the trip it kept was not a trip after all.
            dao.deleteTripAt(stamp)
        }

    /**
     * Swaps the item for [name] (an ingredient, or anything typed): it merges into
     * that item if it is already on the list. The new item's name, or null when
     * nothing changed (no such item, or it already is that). [follow] as in [Merger.target].
     */
    suspend fun swapItem(
        itemId: Long,
        name: String,
        follow: Boolean = true,
    ): String? =
        db.withTransaction {
            val from = load().items[itemId]?.mergeKey
            val shown =
                write { l ->
                    val target = merger.target(name, null, overrides(), follow = follow)
                    l.swapItem(itemId, target)?.let { it to target.displayName }
                }
            if (shown != null && from != null) copyShelfRanks(from, merger.target(name, null, overrides(), follow = follow).mergeKey)
            shown
        }

    /**
     * Renames the item from its sheet: [swapItem] when the catalogue files the name elsewhere, and then the name as
     * typed, which the row keeps ("chicken stock cubes" stays that, not the catalogue's "stock cubes"; a name the
     * catalogue files under the same entry used to change nothing). Merged into a row already on the list, that row
     * keeps its own name. Answers the id the item is known by afterwards, or null when nothing changed.
     */
    suspend fun renameItem(
        itemId: Long,
        name: String,
    ): Long? =
        db.withTransaction {
            val swapped = swapItem(itemId, name) != null
            val l = load()
            val id = l.items[itemId]?.takeIf { it.deletedAt == null }?.id ?: l.aliases[itemId] ?: return@withTransaction null
            if (id != itemId) return@withTransaction id
            val named = write { it.renamed(id, name)?.let { r -> r to Unit } } != null
            id.takeIf { swapped || named }
        }

    /** [swapItem] for the item with this key, if one is on the list ("always use instead" set in the library). */
    suspend fun swapKey(
        mergeKey: String,
        name: String,
    ): String? =
        write { l ->
            val item = l.itemByKey(mergeKey) ?: return@write null
            val target = merger.target(name, null, overrides())
            l.swapItem(item.id, target)?.let { it to target.displayName }
        }

    /**
     * Purges soft deletes older than 7 days, and recipes forgotten from the library
     * that nothing uses, imported more than 7 days ago (a newer one may be a review
     * still open, or restored after process death).
     */
    suspend fun purgeDeleted() =
        db.withTransaction {
            val now = clock()
            val before = now - ShoppingList.SEVEN_DAYS
            val old = load()
            // A bought row of a use still being shopped for (its rescaled extra on a live row, say) waits: purging it
            // would take the use's bought share out of its progress (review A.7). It goes once nothing of the use is
            // needed any more, when the use is archived below.
            val stillNeeded = old.uses.values.filter { it.archivedAt == null && old.progress(it.id).toBuy > 0 }.map { it.id }.toSet()
            val ids = dao.deletedBefore(before).filter { id -> old.contributionsOf(id).none { c -> c.useId in stillNeeded } }
            val gone = ids.toSet()
            // A purge changes what the uses' progress says (a bought row gone), so the list is re-read.
            val purged =
                old.copy(items = old.items - gone, contributions = old.contributions.filter { it.itemId !in gone })
                    .let { if (ids.isEmpty()) it else it.copy(listRev = it.listRev + 1) }
            // A recipe left with nothing on the list a week after it was added (its bought
            // items purged, or every line at home) is archived, as "Finish shopping" would
            // have done: it is not the week's reminder any more, and not "on your list".
            val next = purged.archiveSpentUses(before, now)
            if (ids.isNotEmpty() || next != null) {
                persist(old, next ?: purged)
                dao.undelete(ids)
            }
            dao.deleteForgottenRecipes(before, Week.of(now).startEpochDay)
            dao.deleteUnconfirmedRecipes(before)
            // Rows older versions left pointing at items gone for good (review A.2).
            dao.deleteDanglingAliases()
            dao.deleteDanglingDeleted()
        }

    /** Move to another aisle; "Always put X in Y?" yes → a user override. */
    suspend fun moveAisle(
        itemId: Long,
        aisle: AisleCode,
        always: Boolean,
    ) = db.withTransaction {
        val old = load()
        val item = old.items[itemId] ?: return@withTransaction
        persist(old, old.moveAisle(itemId, aisle))
        if (always) dao.putOverride(CategoryOverrideEntity(item.mergeKey, aisle.name, "USER"))
    }

    /** Step AB: the aisle override kept for [mergeKey], as stored (its source too), or null. */
    suspend fun overrideOf(mergeKey: String): CategoryOverrideEntity? = dao.overrides().firstOrNull { it.key == mergeKey }

    /**
     * Step AB: Undo of a remembered move: the item back in [aisle] and the override for [mergeKey] as it was before
     * ([previous], or none), in one transaction ([ShoppingList.moveAisle] bumps the item's rev).
     */
    suspend fun undoRememberedMove(
        itemId: Long,
        aisle: AisleCode,
        mergeKey: String,
        previous: CategoryOverrideEntity?,
        /** Where it was among the others there; null: last. */
        position: Int? = null,
    ) = db.withTransaction {
        val old = load()
        if (old.items[itemId] != null) persist(old, old.moveAisle(itemId, aisle, position))
        if (previous != null) dao.putOverride(previous) else dao.deleteOverride(mergeKey)
    }

    suspend fun setStaple(
        mergeKey: String,
        staple: Boolean,
    ) = if (staple) dao.putStaple(StapleEntity(mergeKey, "USER")) else dao.deleteStaple(mergeKey)

    // ---- catalogue re-key (5.2d) ---------------------------------------------------------

    /**
     * Run when the catalogue version changed. Overrides you set win over seeded ones.
     * One snapshot of the catalogue throughout: an ingredient edit saved meanwhile
     * swaps the live one, and Meta must name the version the list was re-keyed with.
     * [deleted]: ingredients of yours that have just gone from it, id to name.
     */
    suspend fun rekeyIfCatalogChanged(deleted: Map<String, String> = emptyMap()): Boolean =
        db.withTransaction {
            val snap = catalog.copy()
            val meta = dao.meta()!!
            if (meta.catalogVersion == snap.version) return@withTransaction false
            val old = load()
            val r = Rekey.rekey(old, Normaliser(snap), snap)
            // Every live item: a row's text can change with the catalogue (pack sizes,
            // densities) even when its key doesn't.
            persist(old, recounted(r.list, snap).catalogueChanged())
            val overrides = dao.overrides().associateBy { it.key }
            val named = r.renamed + namedSince(snap, deleted) - r.renamed.values
            // On the list or not: a choice made for an ingredient waits for the next time it is wanted.
            for ((from, to) in named) {
                val o = overrides[from] ?: continue
                val existing = overrides[to]
                if (!yoursIntoAnother(from, to) && (existing == null || (existing.source != "USER" && o.source == "USER"))) {
                    dao.putOverride(
                        o.copy(key = to),
                    )
                }
                dao.deleteOverride(from)
            }
            val staples = dao.staples().associateBy { it.key }
            for ((from, to) in named) {
                val st = staples[from] ?: continue
                val existing = staples[to]
                if (!yoursIntoAnother(from, to) && (existing == null || (existing.source != "USER" && st.source == "USER"))) {
                    dao.putStaple(
                        st.copy(key = to),
                    )
                }
                dao.deleteStaple(from)
            }
            for ((from, to) in named) {
                dao.renameRegular(from, to)
                dao.deleteRegular(from)
                dao.renameTripItems(from, to)
                dao.deleteTripItems(from)
            }
            for ((from, to) in named) if (from.removePrefix("cat:") !in Retired.into) renameShelfRanks(from, to)
            dao.putMeta(dao.meta()!!.copy(catalogVersion = snap.version))
            true
        }

    /**
     * What is always at home, in Buy again, or has an aisle, a shelf place or a usual pack of its own, under a name the
     * catalogue had no ingredient for and now does (or under an ingredient of yours since deleted): old key → new. The list's own rows are [Rekey]'s; these need not be on it.
     */
    private suspend fun namedSince(
        snap: Catalog,
        deleted: Map<String, String>,
    ): Map<String, String> {
        val normaliser = Normaliser(snap)
        val kept = dao.regulars().map { it.mergeKey to it.displayName } + dao.tripKeys().map { it.mergeKey to it.displayName }
        val gone =
            kept.filter { (k, _) -> k.startsWith("cat:") && snap.byId[k.removePrefix("cat:")] == null }
                .associate { (k, name) -> k to normaliser.mergeKey(name) } +
                deleted.filterKeys { snap.byId[it] == null }.map { (id, name) -> "cat:$id" to normaliser.mergeKey(name) }
        val since =
            (
                dao.staples().map { it.key } + kept.map { it.first } + dao.overrides().map { it.key } +
                    dao.storePacks().map { it.key } + dao.shelfRanks().mapNotNull { ShelfOrder.mergeKeyIn(it.key) }
            ).distinct()
                .filter { it.startsWith("name:") }
                .mapNotNull { k -> normaliser.entry(k.removePrefix("name:"))?.let { k to it.mergeKey } }
        val retired =
            Retired.into.filter {
                    (old, now) ->
                old !in snap.byId && now in snap.byId
            }.map { (old, now) -> "cat:$old" to "cat:$now" }
        return gone + since + retired
    }

    /**
     * Your own "dried spaghetti", deleted, is the catalogue's spaghetti again. That yours was always at home, or had an
     * aisle of its own, isn't said of that one for you: it would be left off lists unasked. Nor is it of a lemon that there
     * was always a bottle of its juice.
     */
    private fun yoursIntoAnother(
        from: String,
        to: String,
    ) = (from.startsWith("cat:user_") || from.removePrefix("cat:") in Retired.into) && to.startsWith("cat:")

    /**
     * What is still to buy, counted as an import would count it now ([Merger.bought]): "1 carton passata" already on the
     * list adds up with the rest of it, as one added today does. Only lines whose amount is still the recipe's own, and
     * nothing bought, partly at home or corrected by hand (a share of its own in the same measure). A line that can't be
     * counted stays as it was: this runs at start-up, where a throw locks the app.
     */
    private suspend fun recounted(
        l: ShoppingList,
        snap: Catalog,
    ): ShoppingList {
        val open = l.contributions.filter { it.coveredBy == null && it.recipeLineId != null && l.items[it.itemId]?.onHand == null }
        val lines = open.mapNotNull { it.recipeLineId }.distinct().chunked(MAX_ARGS).flatMap { dao.linesById(it) }.associateBy { it.id }
        val recipes = lines.values.map { it.recipeId }.distinct().chunked(MAX_ARGS).flatMap { dao.recipes(it) }.associateBy { it.id }
        val counting = Merger(snap)
        val now =
            open.mapNotNull { c ->
                val line = lines[c.recipeLineId] ?: return@mapNotNull null
                val recipe = recipes[line.recipeId] ?: return@mapNotNull null
                val qty =
                    runCatching {
                        val locale = UnitLocale.valueOf(recipe.unitLocale)
                        val parsed = json.decodeFromString(ParsedIngredient.serializer(), line.parsedJson)
                        val was = parsed.shopBase(locale)
                        val bought = counting.bought(parsed, l.items[c.itemId]?.catalogId?.let { snap.byId[it] }, locale)
                        val (key, amount) = was.parts.entries.singleOrNull() ?: return@mapNotNull null
                        val has = c.qty.parts.entries.singleOrNull()?.takeIf { it.key == key }?.value ?: return@mapNotNull null
                        val serves = recipe.servingsOriginal?.takeIf { it > 0 && !c.noScale }
                        val scale = serves?.let { Rational.of(l.uses.getValue(c.useId).servings.toLong(), it.toLong()) } ?: Rational.ONE
                        val byHand = l.contributionsOf(c.itemId).any { it.recipeLineId == null && key in it.qty.parts }
                        if (bought == was || byHand || has != amount * scale) null else bought.times(scale)
                    }.getOrNull()
                qty?.let { c.id to c.copy(qty = it) }
            }.toMap()
        return if (now.isEmpty()) l else l.copy(contributions = l.contributions.map { now[it.id] ?: it })
    }

    // ---- watch ops (5.2d) ---------------------------------------------------------------

    /**
     * The phone's protocol rules (docs/garmin-protocol.md), in one transaction:
     * epoch, sequence (go-back-N), ItemAlias, coverage by seenListRev, untick of
     * this install's own tick. Results are kept, the last 64 per install.
     */
    suspend fun applyWatch(m: WatchMessage): WatchReply =
        db.withTransaction {
            val meta = dao.meta()!!
            val epoch = meta.listEpoch.toInt()
            when (m) {
                is WatchMessage.Hello -> {
                    val i = dao.install(m.installId)
                    // A claim at the top of the range would make the next seq overflow (a malicious watch only).
                    val claimed = minOf(m.ackedThrough, Int.MAX_VALUE - 1)
                    val last = maxOf(i?.lastSeq ?: claimed, claimed)
                    val offset = clock() - m.watchNow * 1000
                    dao.putInstall(WatchInstallEntity(m.installId, last, offset))
                    // Results the watch has settled are never asked for again.
                    dao.trimOpResults(m.installId, m.ackedThrough)
                    reply(m.installId, last, full = true)
                }
                is WatchMessage.Bye -> reply(m.installId, dao.install(m.installId)?.lastSeq ?: 0, full = false)
                is WatchMessage.Ops -> {
                    val inst = dao.install(m.installId) ?: WatchInstallEntity(m.installId, m.watchAckedThrough, 0)
                    var last = inst.lastSeq
                    // The batch starts right after what the watch has settled, so only results
                    // from there on can still be asked for (a duplicate after a lost ack). The
                    // reply then carries just those exceptions: sending every non-ok result in
                    // the 64-deep history could not fit the payload cap once a handful of noops
                    // had piled up, and the watch then resent the same batch for ever. A batch
                    // with a gap is ignored below, and its claim is ignored with it.
                    if (m.watchAckedThrough <= last) dao.trimOpResults(m.installId, m.watchAckedThrough)
                    var list = load()
                    val start = list
                    for (op in m.ops) {
                        if (op.seq <= last) continue
                        if (op.seq != last + 1) break
                        val result: OpResult =
                            if (m.epoch != epoch) {
                                OpResult.EPOCH
                            } else {
                                val item = list.resolve(op.itemId.toLong())
                                if (item == null) {
                                    OpResult.REJECTED
                                } else {
                                    val at = op.ts * 1000 + inst.clockOffsetMs
                                    val (next, r) =
                                        if (op.done) {
                                            list.watchTick(item.id, op.seenListRev.toLong(), at, m.installId, op.seq)
                                        } else {
                                            list.watchUntick(item.id, m.installId)
                                        }
                                    if (next != null) list = next
                                    when (r) {
                                        WatchTickResult.OK -> OpResult.OK
                                        WatchTickResult.NOOP -> OpResult.NOOP
                                        WatchTickResult.PARTIAL -> OpResult.PARTIAL
                                        WatchTickResult.STILL_DONE -> OpResult.STILL_DONE
                                    }
                                }
                            }
                        last = op.seq
                        dao.putOpResult(WatchOpResultEntity(m.installId, op.seq, result.name))
                    }
                    if (list !== start) persist(start, list)
                    dao.putInstall(inst.copy(lastSeq = last))
                    dao.trimOpResults(m.installId, last - RESULT_HISTORY)
                    reply(m.installId, last, full = list !== start)
                }
            }
        }

    /** The list, the aisles in walking order (hidden ones flagged) and the epoch, for a snapshot. */
    suspend fun watchView(storeId: Long = 1): WatchListView =
        db.withTransaction {
            val byCode = dao.aisles().associateBy { it.code }
            val ordered = dao.aisleOrder(storeId).ifEmpty { dao.aisleOrder(1) }.map { it.aisleCode }
            val rest = byCode.values.sortedBy { it.defaultOrder }.map { it.code }.filter { it !in ordered }
            val aisles =
                (ordered + rest).mapNotNull { code ->
                    val a = AisleCode.entries.firstOrNull { it.name == code } ?: return@mapNotNull null
                    val e = byCode[code]
                    WatchAisle(a, e?.name ?: a.displayName, e?.hidden ?: false)
                }
            WatchListView(load(), aisles, dao.meta()!!.listEpoch.toInt(), shelfOrder(storeId))
        }

    /**
     * An unsolicited snapshot's acks for [installId]: everything applied, with
     * the results the watch has not settled. A push without them would let a
     * watch with a batch in flight read every op in it as ok.
     */
    suspend fun watchAck(installId: Int): WatchReply =
        db.withTransaction { reply(installId, dao.install(installId)?.lastSeq ?: 0, full = true) }

    /**
     * [watchView] and, for [acksFor], its [watchAck], read together. Acks read after the list could cover a
     * batch the list does not show yet: the watch would drop a tick as done and be shown the row unticked.
     */
    suspend fun watchViewWithAck(
        storeId: Long,
        acksFor: Int?,
    ): Pair<WatchListView, WatchReply?> = db.withTransaction { watchView(storeId) to acksFor?.let { watchAck(it) } }

    private suspend fun reply(
        installId: Int,
        last: Int,
        full: Boolean,
    ): WatchReply {
        val ax = dao.opResults(installId).filter { it.result != OpResult.OK.name }.map { it.seq to OpResult.valueOf(it.result) }
        return WatchReply(last, ax, full)
    }

    // ---- epoch (PLAN §3.6) --------------------------------------------------------------

    /**
     * Called at start-up. A missing or different marker file (a restore, or a
     * first launch) starts a new list epoch and forgets every watch install.
     */
    suspend fun checkEpoch(marker: EpochMarker): Boolean =
        db.withTransaction {
            val meta = dao.meta()!!
            val file = marker.read()
            if (file != null && file == meta.epochMarker) return@withTransaction false
            val fresh = EpochMarker.newMarker()
            dao.putMeta(meta.copy(listEpoch = EpochMarker.newEpoch(), epochMarker = fresh, listRev = meta.listRev + 1))
            dao.clearInstalls()
            dao.clearOpResults()
            // The database came from somewhere else: what it says of Health Connect was another install's.
            HealthShare.movedHere(dao)
            marker.write(fresh)
            true
        }

    suspend fun listEpoch(): Long = dao.meta()!!.listEpoch

    /** The epoch and listRev together, from one Meta read (the watch bridge's ack-only reply needs nothing else). */
    suspend fun epochAndRev(): Pair<Long, Long> = dao.meta()!!.let { it.listEpoch to it.listRev }

    /** Every listRev change, without loading the list: for a subscriber that only needs to know "something changed". */
    fun observeListRev(): Flow<Long> = dao.observeListRev().filterNotNull().distinctUntilChanged()

    /** The watch install last recorded, so a push after the phone process restarted need not wait for the watch to speak. */
    suspend fun lastInstall(): Int? = dao.lastInstall()

    /** Import jobs long finished (reviewed, cancelled or failed) go: their result text is the page, tens of KB each. */
    suspend fun purgeOldJobs(before: Long) = dao.deleteFinishedJobsBefore(before)

    // ---- backup and restore (Backup.kt) ----------------------------------------------------

    /** A recipe as a backup accepts it: a title stored before the limit was applied on the way in is cut to it. */
    private fun withinBackupLimits(r: RecipeEntity): RecipeEntity =
        r.title?.takeIf { it.length > MAX_TEXT }?.let { r.copy(title = it.take(MAX_TEXT)) } ?: r

    /** Every user-data table, read in one transaction. */
    suspend fun exportBackup(): BackupData =
        db.withTransaction {
            check(dao.pendingLibraryEdits().isEmpty()) { "Finish saving ingredient preferences before exporting a backup" }
            val meta = dao.meta()!!
            val itemIds = dao.items().map { it.id }.toSet()
            val batches = dao.cookedBatches().filter { CookedBatches.sound(it) }.associateBy { it.id }
            BackupData(
                listRev = meta.listRev,
                nextId = meta.nextId,
                catalogVersion = meta.catalogVersion,
                manualTitle = meta.manualTitle,
                items = dao.items(),
                aliases = dao.aliases().filter { a -> itemIds.contains(a.newId) && !itemIds.contains(a.oldId) },
                recipes = dao.allRecipes().map(::withinBackupLimits),
                lines = dao.allLines(),
                uses = dao.uses(),
                ticks = dao.ticks(),
                contributions = dao.contributions(),
                decisions = dao.allDecisions(),
                aisles = dao.aisles(),
                stores = dao.stores(),
                aisleOrder = dao.allAisleOrder(),
                overrides = dao.overrides(),
                staples = dao.staples(),
                usage = dao.usage(),
                deleted = dao.allDeleted().filter { it.id in itemIds },
                planVersion = 1,
                plannedMeals = dao.allPlannedMeals(),
                trips = dao.trips(),
                tripItems = dao.allTripItems(),
                regulars = dao.regulars(),
                recipeNotes = dao.recipeNotes(),
                shelfRanks = dao.shelfRanks(),
                storePacks = dao.storePacks(),
                collections = dao.collections(),
                collectionRecipes = dao.collectionRecipes(),
                // A line of a batch that can't be read is a line all the same, of no batch.
                freezer = dao.freezer().map { if (CookedBatches.isOf(it, batches[it.batchId])) it else it.copy(batchId = null) },
                // As a restore would accept it: a row that can't be read is nobody's usual anything, and is left behind.
                nutritionUsual = dao.nutritionUsual().filter { soundUsual(it) != null },
                // The deleted ones too: a meal's id is never used again, and a later sync must hear that it went.
                // One of a batch that can't be read is a meal all the same, of no batch.
                mealLog =
                    dao.allMealLog().filter { MealLog.sound(it) }.map { if (it.batchId in batches) it else it.copy(batchId = null) },
                cookedBatches = batches.values.toList(),
                arrangementVersion = 1,
            ).withKnownStores()
        }

    /**
     * Replaces every user-data table with [b], in one transaction, after
     * [BackupValidator] has passed it (the problems are returned and nothing is
     * written otherwise). The list gets a new epoch and marker, and every watch
     * install is forgotten: the watch sees a replaced list, as after a system
     * restore. Import jobs go too (they belong to the old data). The catalogue
     * re-key runs afterwards, so items keyed by an older catalogue still merge;
     * [rekey] false leaves it to the caller, who has the backup's own
     * ingredients still to put in place: re-keyed with this phone's, a row of
     * an ingredient only one of the two has would change for good.
     */
    suspend fun restoreBackup(
        from: BackupData,
        marker: EpochMarker,
        rekey: Boolean = true,
    ): List<String> {
        val b = from.withKnownStores()
        val problems = BackupValidator.validate(b)
        if (problems.isNotEmpty()) return problems
        val fresh = EpochMarker.newMarker()
        db.withTransaction {
            dao.clearPendingLibraryEdits()
            dao.clearPlannedMeals()
            dao.clearTrips()
            dao.clearRegulars()
            dao.clearRecipeNotes()
            dao.clearCollections()
            dao.clearFreezer()
            dao.clearNutritionUsual()
            dao.clearMealLog()
            dao.clearCookedBatches()
            // The log is another log now. Sharing it with Health Connect stops until it is turned on again, and
            // nothing is sent because of a restore (docs/design/health-connect.md).
            HealthShare.restored(dao)
            dao.clearStorePacks()
            dao.clearShelfRanks()
            shelfCache = null
            secondStoreCache = null
            dao.clearDecisions()
            dao.clearContributions()
            dao.clearTicks()
            dao.clearUses()
            dao.clearLines()
            dao.clearRecipes()
            dao.clearAliases()
            dao.clearDeleted()
            dao.clearItems()
            dao.clearAisleOrder()
            dao.clearStores()
            dao.clearAisles()
            dao.clearOverrides()
            dao.clearStaples()
            dao.clearUsage()
            dao.clearJobs()
            dao.clearInstalls()
            dao.clearOpResults()
            // Parents before children. Every aisle must exist: a backup from before an aisle was added gets it at the end.
            val known = b.aisles.map { it.code }.toSet()
            val missing = AisleCode.entries.filter { it.name !in known }.map { AisleEntity(it.name, it.displayName, false, it.ordinal) }
            dao.insertAisles(b.aisles + missing)
            dao.insertStores(b.stores.ifEmpty { listOf(StoreProfileEntity(1, "My store")) })
            val ordered = b.aisleOrder.filter { it.storeId == 1L }
            val had = ordered.map { it.aisleCode }.toSet()
            val after = (ordered.maxOfOrNull { it.position } ?: -1) + 1
            val tail = AisleCode.entries.filter { it.name !in had }.mapIndexed { i, a -> AisleOrderEntity(1, a.name, after + i) }
            dao.putAisleOrder(b.aisleOrder + tail)
            dao.insertOverrides(b.overrides)
            dao.insertStaples(b.staples)
            dao.insertUsage(b.usage)
            dao.upsertItems(b.items)
            dao.upsertAliases(b.aliases)
            dao.putDeleted(b.deleted)
            dao.insertRecipes(b.recipes)
            dao.insertLines(b.lines)
            dao.upsertUses(b.uses)
            dao.upsertTicks(b.ticks)
            dao.upsertContributions(b.contributions)
            dao.putDecisions(b.decisions)
            dao.upsertPlannedMeals(b.plannedMeals)
            b.trips.forEach { dao.insertTrip(it) }
            dao.insertTripItems(b.tripItems)
            dao.pruneTrips(MAX_TRIPS)
            dao.insertRegulars(b.regulars)
            dao.insertRecipeNotes(b.recipeNotes)
            dao.insertCollections(b.collections)
            dao.insertFreezer(b.freezer)
            dao.insertNutritionUsual(b.nutritionUsual)
            dao.insertCookedBatches(b.cookedBatches)
            dao.insertMealLogs(b.mealLog)
            dao.putCollectionRecipes(b.collectionRecipes)
            val ranks =
                if (b.arrangementVersion == 0) {
                    b.stores.flatMap { store -> b.shelfRanks.map { it.copy(storeId = store.id) } }
                } else {
                    b.shelfRanks
                }
            dao.putShelfRanks(ranks)
            dao.putStorePacks(b.storePacks)
            skipRecipeIds(b)
            // A file from before the plan: its recipes on the list become planned meals, as the 4→5 migration did.
            if (b.planVersion == 0) PlanSeed.fromUses(db.openHelper.writableDatabase)
            val meta = dao.meta()!!
            dao.putMeta(
                meta.copy(
                    listEpoch = EpochMarker.newEpoch(),
                    epochMarker = fresh,
                    listRev = maxOf(b.listRev, meta.listRev) + 1,
                    nextId = b.nextId,
                    catalogVersion = b.catalogVersion,
                    manualTitle = b.manualTitle,
                ),
            )
        }
        shelfCache = null
        secondStoreCache = null
        // The database holds the new marker already; a file that can't be written now means one more
        // new epoch at the next start-up (checkEpoch), never a restore reported as failed.
        runCatching { marker.write(fresh) }
        if (rekey) rekeyIfCatalogChanged()
        return emptyList()
    }

    /**
     * A recipe with no link is known by its row ("r:12"), and its stars, notes, portions and collections outlive the row.
     * A fresh database would hand that number out again, to another recipe: the next id is past every one still named.
     */
    private fun skipRecipeIds(b: BackupData) {
        val keys =
            b.recipeNotes.map { it.libraryKey } + b.plannedMeals.map { it.libraryKey } + b.collectionRecipes.map { it.libraryKey } +
                b.freezer.mapNotNull { it.libraryKey } + b.recipes.mapNotNull { it.libraryKey } + b.mealLog.mapNotNull { it.libraryKey } +
                b.cookedBatches.map { it.libraryKey }
        val rows = keys.filter { it.startsWith("r:") }.mapNotNull { it.drop(2).toLongOrNull() }
        val last = rows.filter { it in 1..Int.MAX_VALUE }.maxOrNull() ?: return
        val sql = db.openHelper.writableDatabase
        // No row until the first recipe is inserted.
        sql.execSQL(
            "INSERT INTO sqlite_sequence(name, seq) SELECT 'Recipe', 0 " +
                "WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'Recipe')",
        )
        sql.execSQL("UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = 'Recipe'", arrayOf(last))
    }

    companion object {
        /** How long a removed recipe's stars, notes and photo are kept once nothing names it. */
        const val NOTE_KEEP_MS = 30L * 24 * 60 * 60 * 1000

        const val RESULT_HISTORY = 64

        /** The longest title or link a backup accepts (`BackupValidator`). */
        const val MAX_TEXT = 2_000

        /** A kept method: as many steps, of such a length, as the extractor gives. */
        const val MAX_STEPS = 100
        const val MAX_STEP = 2_000

        const val MAX_BOOK = 120
        const val MAX_PAGE = 20

        /** A rating is stars out of this. */
        const val MAX_STARS = 5

        /** Cooking notes: a few paragraphs of tweaks, not a recipe book. */
        const val MAX_COOKING_NOTES = 4_000

        const val MAX_COLLECTION_NAME = 40

        /** How long after a recipe went on the list it is likely still that size that is being cooked. */
        const val COOKED_WITHIN_MS = 14 * 24 * 60 * 60 * 1000L

        /** What something is called in the freezer; empty when that is nothing. */
        internal fun frozenName(name: String): String = name.trim().take(MAX_TITLE).trim()

        /** The most portions of one thing frozen on one day. */
        const val MAX_PORTIONS = 99

        /** The most a recipe is written, or put on the list, for. */
        const val MAX_SERVINGS = 99

        /** "chicken, tofu, …": the ingredients that fill a collection. */
        const val MAX_COLLECTION_RULE = 300

        /** A photo's web address (and a library key, which can be a page's). */
        const val MAX_URL = 2_000

        /** Trips kept for Buy again: half a year of weekly shops. */
        const val MAX_TRIPS = 26

        /** Below SQLite's 999 bound variables. */
        private const val MAX_ARGS = 500
    }
}

/** What no recipe needs (household things, extras), until it is renamed; "Added by hand" before Y.21. */
const val MANUAL_TITLE = "Miscellaneous"

private const val MAX_TITLE = 80
private const val MS_PER_DAY = 24 * 60 * 60 * 1000L

/** A recipe whose shopping is over but which is still this week's to cook. */
private val KEPT = setOf(UseState.ALL_BOUGHT, UseState.BOUGHT_THE_REST, UseState.NOTHING_TO_BUY)
