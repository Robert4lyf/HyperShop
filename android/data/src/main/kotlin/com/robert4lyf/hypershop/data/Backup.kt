package com.robert4lyf.hypershop.data

import com.robert4lyf.hypershop.core.merge.LineStatus
import com.robert4lyf.hypershop.core.merge.TickSource
import com.robert4lyf.hypershop.core.merge.UseKind
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The database's user data, as one value (docs/design/simplify.md phase 4).
 * Written by [ListRepository.exportBackup], read back by
 * [ListRepository.restoreBackup] after [BackupValidator] has passed it.
 *
 * Left out on purpose: import jobs (transient), watch installs and op results
 * (they belong to the list epoch, which a restore replaces), and anything
 * secret (the key lives outside the database).
 */
@Serializable
data class BackupData(
    val listRev: Long,
    val nextId: Long,
    val catalogVersion: String,
    val manualTitle: String? = null,
    val items: List<ItemEntity> = emptyList(),
    val aliases: List<ItemAliasEntity> = emptyList(),
    val recipes: List<RecipeEntity> = emptyList(),
    val lines: List<RecipeLineEntity> = emptyList(),
    val uses: List<RecipeUseEntity> = emptyList(),
    val ticks: List<TickEntity> = emptyList(),
    val contributions: List<ContributionEntity> = emptyList(),
    val decisions: List<LineDecisionEntity> = emptyList(),
    val aisles: List<AisleEntity> = emptyList(),
    val stores: List<StoreProfileEntity> = emptyList(),
    val aisleOrder: List<AisleOrderEntity> = emptyList(),
    val overrides: List<CategoryOverrideEntity> = emptyList(),
    val staples: List<StapleEntity> = emptyList(),
    val usage: List<ClaudeUsageEntity> = emptyList(),
    val deleted: List<DeletedItemEntity> = emptyList(),
    /**
     * 1 from Release B on: the file carries the meal plan. 0 (an older file): the
     * restore plans its recipes on the list as the 4→5 migration does ([PlanSeed]).
     */
    val planVersion: Int = 0,
    val plannedMeals: List<PlannedMealEntity> = emptyList(),
    val trips: List<TripEntity> = emptyList(),
    val tripItems: List<TripItemEntity> = emptyList(),
    val regulars: List<RegularEntity> = emptyList(),
    /** Ratings, cooking notes and photo addresses (not the photos: see [RecipeNoteEntity]). Absent from older files. */
    val recipeNotes: List<RecipeNoteEntity> = emptyList(),
    /** X.9: the arranged order within aisles. Absent from older files. */
    val shelfRanks: List<ShelfRankEntity> = emptyList(),
    val storePacks: List<StorePackEntity> = emptyList(),
    /** Collections of saved recipes. Absent from older files. */
    val collections: List<RecipeCollectionEntity> = emptyList(),
    val collectionRecipes: List<CollectionRecipeEntity> = emptyList(),
    /** What is in the freezer. Absent from older files. */
    val freezer: List<FreezerEntryEntity> = emptyList(),
    /** What was asked to be remembered for every recipe's nutrition. Absent from older files: nothing is remembered. */
    val nutritionUsual: List<NutritionUsualEntity> = emptyList(),
    /** The meals logged as eaten, the deleted ones too. Absent from older files: nothing was logged. */
    val mealLog: List<MealLogEntity> = emptyList(),
    /** The batches of saved recipes. Absent from older files: none was begun, and no meal says it is of one. */
    val cookedBatches: List<CookedBatchEntity> = emptyList(),
    val arrangementVersion: Int = 0,
) {
    /**
     * With a row for the second store when only its arrangement is there: until December 2026 one could be arranged before
     * it had a row of its own, and a backup of that was refused as damaged. What names any other store goes.
     */
    fun withKnownStores(): BackupData {
        if (stores.isEmpty()) return this
        val named = (shelfRanks.map { it.storeId } + storePacks.map { it.storeId }).toSet()
        val has = stores.map { it.id }.toSet()
        if (has.containsAll(named)) return this
        val second = listOf(StoreProfileEntity(SECOND_STORE, "Second store")).filter { it.id in named - has }
        val known = has + second.map { it.id }
        return copy(
            stores = stores + second,
            shelfRanks =
                shelfRanks.filter {
                    it.storeId in known
                },
            storePacks = storePacks.filter { it.storeId in known },
        )
    }

    /**
     * As [ListRepository.exportBackup] writes it today, for a file from before it did: an alias or a "deleted" row
     * whose item has gone for good is left out, and a recipe's title is cut to what a backup takes. Each was written
     * as it stood by older versions, and their own files were then refused as damaged. Keep the two in step.
     */
    fun asWrittenToday(): BackupData {
        val itemIds = items.map { it.id }.toSet()
        val max = ListRepository.MAX_TEXT
        return copy(
            aliases = aliases.filter { it.newId in itemIds && it.oldId !in itemIds },
            deleted = deleted.filter { it.id in itemIds },
            recipes = recipes.map { r -> r.title?.takeIf { it.length > max }?.let { r.copy(title = it.take(max)) } ?: r },
        )
    }
}

private const val SECOND_STORE = 2L

/**
 * Everything a restore checks before a single row is written: the file is a
 * backup, its ids are unique, every reference points at a row that is there,
 * every stored enum and JSON decodes, keys are unique among live items, and
 * nothing is absurdly large. A problem list; empty means safe to restore.
 */
object BackupValidator {
    const val MAX_ROWS = 50_000

    /** Some way past any day a phone will show. */
    private const val MAX_EPOCH_DAY = 100_000L
    private const val MAX_TEXT = 2_000

    /** The names RecipePhotos gives its files. */
    val PHOTO_NAME = Regex("[a-f0-9]{8,64}\\.jpg")
    private const val MAX_JSON = 20_000

    /** More stores than anyone walks: the checks below and the restore do work per store. */
    private const val MAX_STORES = 100

    /** The bounds of a number in an amount: far past any recipe, far short of where adding two up overflows. */
    private const val MAX_NUM = 1_000_000_000_000L
    private const val MAX_DEN = 1_000_000_000L

    /**
     * An amount the app can show and add up (KNOWN_ISSUES #50): each slot a key it knows, each number positive or
     * zero and within [MAX_NUM]/[MAX_DEN]. A file with an unknown slot, or a denominator that overflowed in a sum,
     * passed, restored, and then crashed the list every time it was drawn.
     */
    private fun sound(q: QtyBase): Boolean =
        q.parts.size <= 8 &&
            runCatching { q.keys }.isSuccess &&
            q.parts.values.all { it >= Rational.ZERO && it.num <= MAX_NUM && it.den in 1..MAX_DEN }

    private fun soundAmount(text: String): Boolean =
        text.length <= MAX_JSON && runCatching { json.decodeFromString(QtyBase.serializer(), text) }.getOrNull()?.let(::sound) == true

    private val json = Json { ignoreUnknownKeys = true }

    /** Where a freezer batch's figures can be from: taken when it was frozen, or nothing known. */
    private val BATCH_SOURCES = setOf(FigureSource.BATCH, FigureSource.NONE)

    /** What a page or Claude may say a recipe serves (the extractors keep 1..100). */
    private const val MAX_SERVINGS = 100

    /** A plan week within about 270 years of 1970 either way: past that it is not a real week. */
    private const val MIN_WEEK = -100_000L
    private const val MAX_WEEK = 100_000L
    private const val MAX_ID = Int.MAX_VALUE.toLong()

    fun validate(b: BackupData): List<String> {
        val problems = ArrayList<String>()

        fun check(
            ok: Boolean,
            what: String,
        ) {
            if (!ok && problems.size < 20) problems += what
        }
        val tables =
            listOf(
                "items" to b.items.size,
                "recipes" to b.recipes.size,
                "lines" to b.lines.size,
                "uses" to b.uses.size,
                "ticks" to b.ticks.size,
                "contributions" to b.contributions.size,
                "decisions" to b.decisions.size,
            )
        for ((t, n) in tables) check(n <= MAX_ROWS, "$t: $n rows is more than a backup can hold")
        check(b.nextId >= 1, "nextId must be at least 1")
        check(b.listRev >= 1, "listRev must be at least 1")
        // The watch carries ids and listRev as 32-bit numbers (review D.36).
        check(b.nextId <= MAX_ID && b.listRev <= MAX_ID, "ids or listRev beyond what the watch can carry")

        val itemIds = b.items.map { it.id }
        val recipeIds = b.recipes.map { it.id }
        val lineIds = b.lines.map { it.id }
        val useIds = b.uses.map { it.id }
        val tickIds = b.ticks.map { it.id }
        val contributionIds = b.contributions.map { it.id }
        for ((t, ids) in listOf(
            "items" to itemIds,
            "recipes" to recipeIds,
            "lines" to lineIds,
            "uses" to useIds,
            "ticks" to tickIds,
            "contributions" to contributionIds,
        )) {
            check(ids.size == ids.toSet().size, "$t: duplicate ids")
            check(ids.all { it >= 1 }, "$t: an id below 1")
        }
        val listIds = itemIds + useIds + tickIds + contributionIds
        check(listIds.all { it < b.nextId }, "nextId is not above every list id")
        val items = itemIds.toSet()
        val recipes = recipeIds.toSet()
        val lines = lineIds.toSet()
        val uses = useIds.toSet()
        val ticks = tickIds.toSet()
        val aisleNames = AisleCode.entries.map { it.name }.toSet()

        for (i in b.items) {
            check(i.aisleCode in aisleNames, "item ${i.id}: unknown aisle ${i.aisleCode}")
            check(
                i.mergeKey.length in 1..MAX_TEXT && i.displayName.length <= MAX_TEXT && i.normName.length <= MAX_TEXT &&
                    (i.catalogId?.length ?: 0) <= MAX_TEXT,
                "item ${i.id}: text too long",
            )
            check(i.rev >= 1, "item ${i.id}: rev below 1")
            check(i.onHand == null || soundAmount(i.onHand), "item ${i.id}: unreadable amount at home")
        }
        // What the list does with them on every draw: add an item's amounts up. Sound one by one, they must also add.
        for ((itemId, cs) in b.contributions.groupBy { it.itemId }) {
            val adds =
                runCatching {
                    cs.mapNotNull { runCatching { json.decodeFromString(QtyBase.serializer(), it.qtyBase) }.getOrNull() }
                        .fold(QtyBase.PRESENCE) { a, q -> a + q }
                        .let(::sound)
                }.getOrDefault(false)
            check(adds, "item $itemId: its amounts do not add up")
        }
        val liveKeys = b.items.filter { it.deletedAt == null }.map { it.mergeKey }
        check(liveKeys.size == liveKeys.toSet().size, "two live items share a key")
        for (a in b.aliases) check(a.newId in items, "alias ${a.oldId}: points at a missing item ${a.newId}")
        check(b.aliases.map { it.oldId }.toSet().size == b.aliases.size, "duplicate aliases")
        check(b.deleted.map { it.id }.toSet().size == b.deleted.size, "duplicate deleted items")
        check(b.stores.size <= MAX_STORES, "stores: ${b.stores.size} is more than a backup can hold")
        val storeIds = b.stores.map { it.id }.toSet()
        check(storeIds.size == b.stores.size, "duplicate stores")
        for (st in b.stores) check(st.name.length <= MAX_TEXT, "store ${st.id}: name too long")
        val orderKeys = b.aisleOrder.map { it.storeId to it.aisleCode }
        check(orderKeys.size == orderKeys.toSet().size, "duplicate aisle order rows")
        val usageKeys = b.usage.map { it.date to it.model }
        check(usageKeys.size == usageKeys.toSet().size, "duplicate usage rows")
        for (r in b.recipes) {
            check((r.title?.length ?: 0) <= MAX_TEXT && (r.url?.length ?: 0) <= MAX_TEXT, "recipe ${r.id}: text too long")
            // Every other word a recipe row holds: the app writes a few characters in each, a file could hold megabytes.
            check(
                listOf(r.libraryKey, r.book, r.page, r.source, r.parsedBy, r.model).all { (it?.length ?: 0) <= MAX_TEXT },
                "recipe ${r.id}: text too long",
            )
            check(
                runCatching { com.robert4lyf.hypershop.core.model.UnitLocale.valueOf(r.unitLocale) }.isSuccess,
                "recipe ${r.id}: unknown locale",
            )
        }
        for (l in b.lines) {
            check(l.recipeId in recipes, "line ${l.id}: recipe ${l.recipeId} is missing")
            check(
                l.raw.length <= MAX_TEXT && l.parsedJson.length <= MAX_JSON && (l.section?.length ?: 0) <= MAX_TEXT,
                "line ${l.id}: text too long",
            )
            check(
                runCatching { json.decodeFromString(ParsedIngredient.serializer(), l.parsedJson) }.isSuccess,
                "line ${l.id}: unreadable parse",
            )
        }
        for (u in b.uses) {
            val kind = runCatching { UseKind.valueOf(u.kind) }.getOrNull()
            check(kind != null, "use ${u.id}: unknown kind ${u.kind}")
            check(kind != UseKind.RECIPE || u.recipeId != null, "use ${u.id}: a recipe use without a recipe")
            check(u.recipeId == null || u.recipeId in recipes, "use ${u.id}: recipe ${u.recipeId} is missing")
            check(u.servings >= 1, "use ${u.id}: servings below 1")
        }
        for (t in b.ticks) {
            check(t.itemId in items, "tick ${t.id}: item ${t.itemId} is missing")
            check(runCatching { TickSource.valueOf(t.source) }.isSuccess, "tick ${t.id}: unknown source")
        }
        val tickItem = b.ticks.associate { it.id to it.itemId }
        for (c in b.contributions) {
            check(c.useId in uses, "contribution ${c.id}: use ${c.useId} is missing")
            check(c.itemId in items, "contribution ${c.id}: item ${c.itemId} is missing")
            check(c.recipeLineId == null || c.recipeLineId in lines, "contribution ${c.id}: line ${c.recipeLineId} is missing")
            check(c.coveredBy == null || c.coveredBy in ticks, "contribution ${c.id}: tick ${c.coveredBy} is missing")
            check(c.coveredBy == null || tickItem[c.coveredBy] == c.itemId, "contribution ${c.id}: covered by another item's tick")
            val home = c.homeUsed?.let { runCatching { json.decodeFromString(QtyBase.serializer(), it) }.getOrNull() }
            val qty = runCatching { json.decodeFromString(QtyBase.serializer(), c.qtyBase) }.getOrNull()
            check(
                c.homeUsed == null || (
                    home != null && c.coveredBy != null && qty != null &&
                        home.parts.all { (k, v) -> v >= Rational.ZERO && v <= (qty.parts[k] ?: Rational.ZERO) }
                ),
                "contribution ${c.id}: invalid home allocation",
            )
            check(c.createdListRev <= b.listRev, "contribution ${c.id}: made after the list's own revision")
            check(soundAmount(c.qtyBase), "contribution ${c.id}: unreadable amount")
            check(c.homeUsed == null || soundAmount(c.homeUsed), "contribution ${c.id}: unreadable home amount")
            check(c.unitHint == null || c.unitHint.length <= 20, "contribution ${c.id}: bad unit")
        }
        for (d in b.decisions) {
            check(d.useId in uses && d.recipeLineId in lines, "decision ${d.useId}/${d.recipeLineId}: missing use or line")
            check(runCatching { LineStatus.valueOf(d.status) }.isSuccess, "decision ${d.useId}/${d.recipeLineId}: unknown status")
        }
        val decisionKeys = b.decisions.map { it.useId to it.recipeLineId }
        check(decisionKeys.size == decisionKeys.toSet().size, "duplicate decisions")
        for (a in b.aisles) check(a.code in aisleNames && a.name.length <= MAX_TEXT, "aisle ${a.code}: unknown or too long")
        check(b.aisles.map { it.code }.toSet().size == b.aisles.size, "duplicate aisles")
        // The restore fills in the walking order for store 1; without that store the rows would have no parent.
        check(b.stores.isEmpty() || 1L in storeIds, "stores: store 1 is missing")
        for (o in b.aisleOrder) check(
            o.aisleCode in aisleNames && o.storeId in storeIds,
            "aisle order ${o.aisleCode}: unknown aisle or store",
        )
        for (o in b.overrides) check(
            o.aisleCode in aisleNames && o.key.length in 1..MAX_TEXT && o.source.length <= MAX_TEXT,
            "override ${o.key.take(40)}: unknown aisle or bad key",
        )
        check(b.overrides.map { it.key }.toSet().size == b.overrides.size, "duplicate overrides")
        for (st in b.staples) check(st.key.length in 1..MAX_TEXT && st.source.length <= MAX_TEXT, "staple: bad key")
        check(b.staples.map { it.key }.toSet().size == b.staples.size, "duplicate staples")
        val deletedAt = b.items.associate { it.id to it.deletedAt }
        for (d in b.deleted) check(d.id in items, "deleted ${d.id}: item is missing")
        for (d in b.deleted) check(deletedAt[d.id] != null, "deleted ${d.id}: the item is live")
        for (u in b.usage) {
            check(runCatching { java.time.LocalDate.parse(u.date) }.isSuccess && u.model.length <= 100, "usage ${u.date.take(10)}: bad row")
            check(
                u.inputTokens >= 0 && u.outputTokens >= 0 && u.cacheWrite >= 0 && u.cacheRead >= 0 && u.calls >= 0,
                "usage ${u.date.take(10)}: a negative count",
            )
        }
        for ((t, n) in listOf(
            "planned meals" to b.plannedMeals.size,
            "trips" to b.trips.size,
            "trip items" to b.tripItems.size,
            "regulars" to b.regulars.size,
        )) {
            check(n <= MAX_ROWS, "$t: $n rows is more than a backup can hold")
        }
        check(b.planVersion in 0..1, "unknown plan version ${b.planVersion}")
        // A file from before the plan has none: the restore plans its recipes itself, and must not plan them twice.
        check(
            b.planVersion > 0 || (b.plannedMeals.isEmpty() && b.trips.isEmpty() && b.tripItems.isEmpty() && b.regulars.isEmpty()),
            "a file without a plan has plan rows",
        )
        // A meal is a recipe's: linked to the hand-added use, "Remove" would take the household list off.
        val recipeUses = b.uses.filter { it.kind == UseKind.RECIPE.name }.map { it.id }.toSet()
        val mealIds = b.plannedMeals.map { it.id }
        check(mealIds.size == mealIds.toSet().size && mealIds.all { it >= 1 }, "planned meals: duplicate or bad ids")
        for (m in b.plannedMeals) {
            check(m.libraryKey.length in 1..MAX_TEXT, "planned meal ${m.id}: bad recipe key")
            check(m.servings == null || m.servings in 1..MAX_SERVINGS, "planned meal ${m.id}: servings out of range")
            check(m.useId == null || m.useId in recipeUses, "planned meal ${m.id}: use ${m.useId} is missing or not a recipe's")
            check(m.weekStart in MIN_WEEK..MAX_WEEK, "planned meal ${m.id}: week out of range")
        }
        val tripIds = b.trips.map { it.id }
        check(tripIds.size == tripIds.toSet().size && tripIds.all { it >= 1 }, "trips: duplicate or bad ids")
        val trips = tripIds.toSet()
        for (t in b.tripItems) {
            check(t.tripId in trips, "trip item ${t.mergeKey.take(40)}: trip ${t.tripId} is missing")
            check(t.aisleCode in aisleNames, "trip item ${t.mergeKey.take(40)}: unknown aisle")
            check(t.mergeKey.length in 1..MAX_TEXT && t.displayName.length <= MAX_TEXT, "trip item: text too long")
            check(t.qty == null || soundAmount(t.qty), "trip item ${t.mergeKey.take(40)}: unreadable amount")
            check(t.unitHint == null || t.unitHint.length <= 20, "trip item ${t.mergeKey.take(40)}: bad unit")
        }
        val tripKeys = b.tripItems.map { it.tripId to it.mergeKey }
        check(tripKeys.size == tripKeys.toSet().size, "duplicate trip items")
        for (r in b.regulars) check(r.mergeKey.length in 1..MAX_TEXT && r.displayName.length <= MAX_TEXT, "regular: bad key")
        check(b.regulars.map { it.mergeKey }.toSet().size == b.regulars.size, "duplicate regulars")
        check(b.recipeNotes.size <= MAX_ROWS, "recipeNotes: ${b.recipeNotes.size} rows is more than a backup can hold")
        check(b.recipeNotes.map { it.libraryKey }.toSet().size == b.recipeNotes.size, "duplicate recipe notes")
        check(b.shelfRanks.size <= MAX_ROWS, "shelfRanks: ${b.shelfRanks.size} rows is more than a backup can hold")
        check(b.arrangementVersion in 0..1, "unsupported shelf arrangement version")
        check(b.storePacks.size <= MAX_ROWS, "too many store pack preferences")
        check(b.storePacks.map { it.storeId to it.key }.distinct().size == b.storePacks.size, "duplicate store packs")
        for (p in b.storePacks) {
            // Not read at all past the length any amount has: one pack size, not megabytes to parse.
            val q =
                p.qty.takeIf { it.length <= MAX_JSON }
                    ?.let { runCatching { json.decodeFromString(QtyBase.serializer(), it) }.getOrNull() }
            check(p.storeId in storeIds && p.key.length in 1..MAX_TEXT, "invalid store pack key")
            check(
                q != null && runCatching { q.keys }.isSuccess && q.parts.size == 1 &&
                    q.parts.values.all { it > Rational.ZERO },
                "invalid pack amount",
            )
        }
        check(b.shelfRanks.map { it.storeId to it.key }.toSet().size == b.shelfRanks.size, "duplicate shelf ranks")
        check(
            b.shelfRanks.all { it.key.length in 1..MAX_TEXT && it.rank >= 0 && it.storeId in storeIds },
            "shelf rank: bad key or rank",
        )
        for (n in b.recipeNotes) {
            check(n.libraryKey.length in 1..ListRepository.MAX_URL, "recipe note: bad recipe key")
            check(n.rating == null || n.rating in 1..ListRepository.MAX_STARS, "recipe note: rating out of range")
            check((n.notes?.length ?: 0) <= ListRepository.MAX_COOKING_NOTES, "recipe note: notes too long")
            check(n.timesCooked >= 0, "recipe note: cooked a negative number of times")
            check(
                (n.method?.length ?: 0) <= ListRepository.MAX_STEPS * (ListRepository.MAX_STEP + 1),
                "recipe note: method too long",
            )
            check((n.photo?.length ?: 0) <= MAX_TEXT && (n.photoUrl?.length ?: 0) <= ListRepository.MAX_URL, "recipe note: photo too long")
            // What the app would have written, or nothing: one it can't read is a file made by hand.
            check(n.nutrition == null || NutritionEdits.decode(n.nutrition) != null, "recipe note: unreadable nutrition corrections")
            // A file name, never a path: a restore must not point the app at a file outside its photo folder.
            check(n.photo == null || PHOTO_NAME.matches(n.photo), "recipe note: bad photo name")
        }
        check(b.collections.size <= MAX_ROWS && b.collectionRecipes.size <= MAX_ROWS, "collections: more than a backup can hold")
        val collectionIds = b.collections.map { it.id }
        check(collectionIds.size == collectionIds.toSet().size && collectionIds.all { it >= 1 }, "collections: duplicate or bad ids")
        check(b.collections.map { it.name.lowercase() }.toSet().size == b.collections.size, "two collections share a name")
        for (c in b.collections) {
            check(c.name.isNotBlank() && c.name.length <= ListRepository.MAX_COLLECTION_NAME, "collection ${c.id}: bad name")
            check((c.ingredients?.length ?: 0) <= ListRepository.MAX_COLLECTION_RULE, "collection ${c.id}: ingredients too long")
        }
        val knownCollections = collectionIds.toSet()
        for (r in b.collectionRecipes) {
            check(r.collectionId in knownCollections, "collection recipe: collection ${r.collectionId} is missing")
            check(r.libraryKey.length in 1..ListRepository.MAX_URL, "collection recipe: bad recipe key")
        }
        check(
            b.collectionRecipes.map { it.collectionId to it.libraryKey }.toSet().size == b.collectionRecipes.size,
            "duplicate collection recipes",
        )
        check(b.freezer.size <= MAX_ROWS, "freezer: more than a backup can hold")
        val frozenIds = b.freezer.map { it.id }
        check(frozenIds.size == frozenIds.toSet().size && frozenIds.all { it >= 1 }, "freezer: duplicate or bad ids")
        for (f in b.freezer) {
            check(f.name.isNotBlank() && f.name.length <= MAX_TEXT, "freezer ${f.id}: bad name")
            check(f.portions in 1..ListRepository.MAX_PORTIONS, "freezer ${f.id}: bad portions")
            check(f.frozenOn in 0..MAX_EPOCH_DAY, "freezer ${f.id}: bad day")
            check(f.libraryKey == null || f.libraryKey.length in 1..ListRepository.MAX_URL, "freezer ${f.id}: bad recipe key")
            // What a batch held is a saved recipe's, and reads back as what the app writes, or the file was made by hand.
            check(
                f.batch == null || (f.libraryKey != null && MealSnapshot.decode(f.batch)?.source in BATCH_SOURCES),
                "freezer ${f.id}: unreadable batch figures",
            )
        }
        check(b.mealLog.size <= MealLog.MAX_MEALS, "meal log: more than a backup can hold")
        // An id is a meal's for good: two rows under one would be two meals to one sync, or one meal eaten twice.
        check(b.mealLog.map { it.id }.toSet().size == b.mealLog.size, "meal log: duplicate ids")
        for (m in b.mealLog.take(MealLog.MAX_MEALS)) {
            check(
                m.id.length <= MAX_TEXT && m.name.length <= MAX_TEXT && m.snapshot.length <= MealSnapshot.MAX_JSON && MealLog.sound(m),
                "meal ${m.id.take(40)}: not a meal the app could have logged",
            )
        }
        check(b.cookedBatches.size <= CookedBatches.MAX_BATCHES, "batches: more than a backup can hold")
        check(b.cookedBatches.map { it.id }.toSet().size == b.cookedBatches.size, "batches: duplicate ids")
        check(
            b.cookedBatches.map { it.libraryKey to it.number }.toSet().size == b.cookedBatches.size,
            "batches: two of a recipe under one number",
        )
        // A meal is of a batch of its own recipe that is in the file, and no batch has been eaten more than it made.
        val batches = b.cookedBatches.associateBy { it.id }
        for (m in b.mealLog) {
            check(m.batchId == null || batches[m.batchId]?.libraryKey == m.libraryKey, "meal ${m.id.take(40)}: of no batch of its recipe")
        }
        // And a freezer line moved out of a batch is of one in the file, of its recipe, and holds what its portions hold.
        for (f in b.freezer) {
            check(f.batchId == null || CookedBatches.isOf(f, batches[f.batchId]), "freezer ${f.id}: of no batch of its recipe")
        }
        val eaten = b.mealLog.filter { it.batchId != null && it.deletedAt == null }.groupBy({ it.batchId }, { it.portions })
        for (c in b.cookedBatches.take(CookedBatches.MAX_BATCHES)) {
            check(
                c.id.length <= MAX_TEXT && c.snapshot.length <= MealSnapshot.MAX_JSON && CookedBatches.sound(c) &&
                    CookedBatches.within(c, eaten[c.id].orEmpty()),
                "batch ${c.id.take(40)}: not a batch the app could have kept",
            )
        }
        check(b.nutritionUsual.size <= UsualEntry.MAX_ENTRIES, "remembered foods: more than a backup can hold")
        check(b.nutritionUsual.map { it.key }.toSet().size == b.nutritionUsual.size, "duplicate remembered foods")
        // What the app would have written, under the key it would have written it under, or the file was made by hand.
        for (u in b.nutritionUsual.take(UsualEntry.MAX_ENTRIES)) {
            check(UsualEntry.decode(u.entry)?.key == u.key, "remembered food: unreadable, or not what its key says")
        }
        check(b.catalogVersion.length <= MAX_TEXT, "the catalogue version is too long")
        check((b.manualTitle?.length ?: 0) <= MAX_TEXT, "the hand-added title is too long")
        return problems
    }
}
