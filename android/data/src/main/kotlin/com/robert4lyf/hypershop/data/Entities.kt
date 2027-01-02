package com.robert4lyf.hypershop.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

/*
 * Schema v1 (PLAN §4). Enums are stored by name, never ordinal. Two rules Room
 * annotations cannot express are added in HyperShopDatabase.CALLBACK:
 *  - Item.mergeKey is unique among live items (a partial unique index), so a
 *    soft-deleted item does not block a new one with the same key;
 *  - RecipeUse: kind = 'MANUAL' OR recipeId IS NOT NULL (insert/update triggers).
 *
 * The user-data entities are @Serializable: a backup file (Backup.kt) carries
 * them as they are, so the format and the schema cannot drift apart.
 */

@Serializable
@Entity(tableName = "Meta")
data class MetaEntity(
    @PrimaryKey val id: Int = 1,
    val listEpoch: Long,
    val listRev: Long,
    val catalogVersion: String,
    /** Must match the marker file in noBackupFilesDir; a mismatch means a restore. */
    val epochMarker: String,
    /** The next id for any list row (ShoppingList.nextId); ids are never reused. */
    val nextId: Long,
    /**
     * What "Added by hand" is called ("Household"), or null for that. Kept here
     * rather than on the use: a new hand-added use after "Finish shopping" keeps it.
     */
    val manualTitle: String? = null,
)

@Serializable
@Entity(tableName = "Item", indices = [Index("mergeKey"), Index("aisleCode")])
data class ItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val mergeKey: String,
    val catalogId: String?,
    val normName: String,
    val displayName: String,
    val aisleCode: String,
    val position: Int,
    val rev: Long,
    val deletedAt: Long?,
    val updatedAt: Long,
    /** X.8: set aside as not available on this trip ([ListItem.unavailableAt]); v8. */
    val unavailableAt: Long? = null,
    /** Y.19: what the cupboard check said is at home ([ListItem.onHand]), as [QtyBase] JSON; v12. */
    val onHand: String? = null,
)

@Serializable
@Entity(tableName = "ItemAlias")
data class ItemAliasEntity(
    @PrimaryKey val oldId: Long,
    val newId: Long,
)

@Serializable
@Entity(tableName = "Recipe", indices = [Index("url"), Index("libraryKey")])
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String?,
    val title: String?,
    val servingsOriginal: Int?,
    val unitLocale: String,
    val importedAt: Long,
    val source: String,
    val parsedBy: String,
    val model: String?,
    val claudePending: Boolean,
    /**
     * When it last went on the list; null until then (a review not yet confirmed).
     * Recipes with one form the recipe library, oldest first.
     */
    val lastAddedAt: Long? = null,
    /**
     * Which library entry this copy belongs to: the page's URL, or "r:<id>" of the
     * first copy. Adding again, an edit or a re-add from the library store a new
     * copy with the same key; the library shows the latest.
     */
    val libraryKey: String? = null,
    /** A cookbook recipe's book and page, as typed (photo or typed-in recipes). */
    val book: String? = null,
    val page: String? = null,
)

/** "Ottolenghi Simple · p. 142", "p. 142" or "Ottolenghi Simple"; null when neither was given. */
fun bookRef(
    book: String?,
    page: String?,
): String? {
    val b = book?.trim()?.takeIf { it.isNotEmpty() }
    val p = page?.trim()?.takeIf { it.isNotEmpty() }?.let { "p. $it" }
    return listOfNotNull(b, p).joinToString(" · ").ifEmpty { null }
}

@Serializable
@Entity(
    tableName = "RecipeLine",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recipeId")],
)
data class RecipeLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val section: String?,
    val raw: String,
    /** The ParsedIngredient as JSON. Lines never change; a re-import is a new Recipe. */
    val parsedJson: String,
)

@Serializable
@Entity(
    tableName = "RecipeUse",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("recipeId")],
)
data class RecipeUseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val recipeId: Long?,
    val kind: String,
    val servings: Int,
    val addedAt: Long,
    val archivedAt: Long?,
)

@Serializable
@Entity(
    tableName = "Tick",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("itemId")],
)
data class TickEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val itemId: Long,
    val at: Long,
    val source: String,
    val installId: Int?,
    val seq: Int?,
)

@Serializable
@Entity(
    tableName = "Contribution",
    foreignKeys = [
        ForeignKey(entity = RecipeUseEntity::class, parentColumns = ["id"], childColumns = ["useId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(
            entity = RecipeLineEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeLineId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(entity = ItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TickEntity::class, parentColumns = ["id"], childColumns = ["coveredBy"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("useId"), Index("recipeLineId"), Index("itemId"), Index("coveredBy")],
)
data class ContributionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val useId: Long,
    val recipeLineId: Long?,
    val itemId: Long,
    /** QtyBase as JSON; "{}" is presence. */
    val qtyBase: String,
    val noScale: Boolean,
    val createdListRev: Long,
    val coveredBy: Long?,
    val unitHint: String?,
    val homeUsed: String? = null,
)

@Serializable
@Entity(
    tableName = "LineDecision",
    primaryKeys = ["useId", "recipeLineId"],
    foreignKeys = [
        ForeignKey(entity = RecipeUseEntity::class, parentColumns = ["id"], childColumns = ["useId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(
            entity = RecipeLineEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeLineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recipeLineId")],
)
data class LineDecisionEntity(
    val useId: Long,
    val recipeLineId: Long,
    val status: String,
)

@Entity(tableName = "ImportJob")
data class ImportJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val state: String,
    val inputRefs: String,
    val resultJson: String?,
    val error: String?,
    val createdAt: Long,
)

@Serializable
@Entity(tableName = "Aisle")
data class AisleEntity(
    @PrimaryKey val code: String,
    val name: String,
    val hidden: Boolean,
    val defaultOrder: Int,
)

@Serializable
@Entity(tableName = "StoreProfile")
data class StoreProfileEntity(
    @PrimaryKey val id: Long,
    val name: String,
)

@Serializable
@Entity(
    tableName = "AisleOrder",
    primaryKeys = ["storeId", "aisleCode"],
    foreignKeys = [
        ForeignKey(
            entity = StoreProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["storeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AisleOrderEntity(
    val storeId: Long,
    val aisleCode: String,
    val position: Int,
)

@Serializable
@Entity(tableName = "CategoryOverride")
data class CategoryOverrideEntity(
    @PrimaryKey val key: String,
    val aisleCode: String,
    val source: String,
)

@Serializable
@Entity(tableName = "Staple")
data class StapleEntity(
    @PrimaryKey val key: String,
    val source: String,
)

@Serializable
@Entity(tableName = "ClaudeUsage", primaryKeys = ["date", "model"])
data class ClaudeUsageEntity(
    /** ISO date, UTC. */
    val date: String,
    val model: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val cacheWrite: Long,
    val cacheRead: Long,
    val calls: Int,
)

@Serializable
@Entity(tableName = "DeletedItem")
data class DeletedItemEntity(
    @PrimaryKey val id: Long,
    val deletedAt: Long,
)

@Entity(tableName = "WatchInstall")
data class WatchInstallEntity(
    @PrimaryKey val installId: Int,
    val lastSeq: Int,
    val clockOffsetMs: Long,
)

@Entity(tableName = "WatchOpResult", primaryKeys = ["installId", "seq"])
data class WatchOpResultEntity(
    val installId: Int,
    val seq: Int,
    val result: String,
)

/** A recipe's number of lines (the library's "12 ingredients"). */
data class LineCount(
    val recipeId: Long,
    val n: Int,
)

/** A query's row, not a table: how many meals a saved recipe has been planned as, and the latest one's time and servings. */
data class KeyUse(
    val key: String,
    val n: Int,
    val lastAt: Long,
    val servings: Int?,
)

/**
 * A meal planned for a week (docs/design/release-b.md): only the intent. Its
 * ingredients come from the saved recipe ([libraryKey], its latest copy) and its
 * shopping from the use it was put on the list as ([useId]), never copied here.
 * [useId] is null until "Add to the list", and again if that use is removed.
 */
@Serializable
@Entity(
    tableName = "PlannedMeal",
    foreignKeys = [
        ForeignKey(entity = RecipeUseEntity::class, parentColumns = ["id"], childColumns = ["useId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("weekStart"), Index("useId"), Index("libraryKey")],
)
data class PlannedMealEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The week's Monday as an epoch day ([com.robert4lyf.hypershop.core.plan.Week]). */
    val weekStart: Long,
    val libraryKey: String,
    /** Null: the recipe's own servings. */
    val servings: Int?,
    val position: Int,
    val useId: Long?,
    val addedAt: Long,
    /** X.14: "Cooked it" on this meal, and when; null until then. A second tap takes it back. */
    val cookedAt: Long? = null,
)

/** A finished shopping trip: when "Finish shopping" was pressed. Its items are [TripItemEntity]. */
@Serializable
@Entity(tableName = "Trip")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val finishedAt: Long,
)

/**
 * One item bought on a trip, once however many recipes wanted it. [byHand]: some
 * of it was typed or added from Buy again, which is what makes it a household
 * purchase rather than a recipe's; [qty] is that hand-added amount (QtyBase JSON).
 */
@Serializable
@Entity(
    tableName = "TripItem",
    primaryKeys = ["tripId", "mergeKey"],
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("mergeKey")],
)
data class TripItemEntity(
    val tripId: Long,
    val mergeKey: String,
    val displayName: String,
    val aisleCode: String,
    val byHand: Boolean,
    val qty: String?,
    val unitHint: String?,
)

/** What a past trip's items were kept under, and one name each was called. */
data class KeyAndName(
    val mergeKey: String,
    val displayName: String,
)

/** A Buy again preference: [pinned] always offered, or not, hidden from suggestions. */
@Serializable
@Entity(tableName = "Regular")
data class RegularEntity(
    @PrimaryKey val mergeKey: String,
    val displayName: String,
    val pinned: Boolean,
)

/**
 * What you keep about a saved recipe, by its library entry ([LibraryRecipe.key]),
 * so it outlives Edit and Add again (each makes a new copy): a rating out of 5,
 * cooking notes, and a photo. [photo] is a file in the app's own storage
 * ([com.robert4lyf.hypershop] RecipePhotos), [photoUrl] the recipe page's own
 * photo it was taken from, so a restore onto another phone can fetch it again.
 */
@Serializable
@Entity(tableName = "RecipeNote")
data class RecipeNoteEntity(
    @PrimaryKey val libraryKey: String,
    val rating: Int? = null,
    val notes: String? = null,
    val photo: String? = null,
    val photoUrl: String? = null,
    val updatedAt: Long = 0,
    /**
     * When the start-up check first found nothing naming this entry any more (no stored copy of the recipe, no
     * planned meal): it is deleted, and its photo with it, [ListRepository.NOTE_KEEP_MS] after that. Null while
     * something names it. See [ListRepository.retireOrphanNotes].
     */
    val orphanedAt: Long? = null,
    /** How often it was cooked, from before Step AA.6 (no longer counted), and when last, by "Mark as cooked". */
    @ColumnInfo(defaultValue = "0") val timesCooked: Int = 0,
    val lastCookedAt: Long? = null,
    /**
     * How the recipe is made, as its page gave it: a step a line, section headings as "Heading:" lines (v17). Kept
     * with the library entry so the recipe outlives its page; set from an import of the page, never typed here.
     */
    val method: String? = null,
    /**
     * "Ready to cook" (v20): since when everything for it has been bought. Set when a shop is finished with nothing of it
     * left to buy ([ListRepository.finish]) or by hand; "Mark as cooked" clears it, and nothing else but Undo does.
     */
    val readySince: Long? = null,
    /**
     * What you said about its nutrition (v21): which food a line is, what it weighs, what to leave out, how many portions
     * it makes, as [com.robert4lyf.hypershop.core.nutrition.NutritionEdits] JSON. Corrections only: no result is kept, and
     * neither the recipe nor the list is changed by them.
     */
    val nutrition: String? = null,
)

/**
 * A named group of saved recipes ("Batch cooking", "Summer"). [ingredients], when set ("chicken, tofu"), is the rule
 * that fills it ([com.robert4lyf.hypershop.core.search.CollectionRule]); what was ticked by hand is [CollectionRecipeEntity].
 */
@Serializable
@Entity(tableName = "RecipeCollection")
data class RecipeCollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val ingredients: String? = null,
)

/**
 * A hand-made choice about one saved recipe (by library entry, as [RecipeNoteEntity]) in one collection: put in, or
 * ([included] false) kept out of one whose rule would take it in. No row: the rule decides.
 */
@Serializable
@Entity(
    tableName = "CollectionRecipe",
    primaryKeys = ["collectionId", "libraryKey"],
    foreignKeys = [
        ForeignKey(
            entity = RecipeCollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("libraryKey")],
)
data class CollectionRecipeEntity(
    val collectionId: Long,
    val libraryKey: String,
    val included: Boolean,
)

/**
 * Portions of one thing in the freezer, frozen on one day ([frozenOn], an epoch day): a saved recipe's ([libraryKey]), or
 * something typed. [name] is what it was called when it went in; a saved recipe's own title is shown while it is saved.
 */
@Serializable
@Entity(tableName = "FreezerEntry")
data class FreezerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val libraryKey: String? = null,
    val name: String,
    val portions: Int,
    val frozenOn: Long,
    /**
     * What a portion of this batch held when it was frozen (v23), as
     * [com.robert4lyf.hypershop.core.nutrition.MealSnapshot] JSON: a saved recipe's estimate as it stood that day. Null
     * for something typed, and for everything frozen before v23: nobody wrote down what those held. Read only when a
     * portion is logged as eaten; the freezer's own counting never looks at it.
     */
    val batch: String? = null,
    /**
     * The cooked batch these portions were moved out of (v25, [CookedBatchEntity.id]): each such move is a line of its own,
     * that nothing else joins. Null for everything put in the freezer on its own, and for what was there before v25.
     */
    val batchId: String? = null,
)

/**
 * A freezer line as it was left or found, with the row of the batch it came out of ([FreezerEntryEntity.batchId]) and the
 * log's epoch then: what an Undo has to find just so before it moves a portion of a batch.
 */
data class FreezerReceipt(
    val line: FreezerEntryEntity,
    val batch: CookedBatchEntity?,
    val epoch: Long,
)

/**
 * One meal you said you ate (v23, docs/design/meal-log.md). Written only by "Log" on the log's own review: nothing
 * bought, planned, cooked, frozen or taken out of the freezer makes one. [id] is made once by the screen that asks,
 * so asking twice writes once. [day], [minute], [offsetSeconds] and [zone] are the clock on the wall where it was eaten
 * ([com.robert4lyf.hypershop.core.nutrition.EatenAt]); [portions] an exact fraction ("3/2"); [snapshot] what one
 * portion held, frozen when it was logged ([com.robert4lyf.hypershop.core.nutrition.MealSnapshot] JSON) and never
 * worked out again. [libraryKey] says which saved recipe it was and is followed nowhere. [version] goes up with every
 * change; a deleted meal keeps its row ([deletedAt]) so its id is never used again. [batchId] (v25) is the batch of the
 * recipe it was a portion of ([CookedBatchEntity]); null for every other kind, and for what was logged before batches.
 */
@Serializable
@Entity(tableName = "MealLog", indices = [Index("day"), Index("batchId")])
data class MealLogEntity(
    @PrimaryKey val id: String,
    /** [com.robert4lyf.hypershop.core.nutrition.MealKind], by name. */
    val kind: String,
    val name: String,
    val day: Long,
    val minute: Int,
    val offsetSeconds: Int,
    val zone: String,
    val portions: String,
    val snapshot: String,
    val libraryKey: String? = null,
    val version: Int = 1,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val batchId: String? = null,
)

/**
 * One cooking of a saved recipe (v25, docs/design/meal-log.md, "Batches"): the [number]th said to have been cooked. Made
 * only because you said so. [made] is how many portions it made, an exact fraction, and never changes; [gone] what went
 * from it without being logged as eaten (into the freezer, given away, said by hand). What is left is worked out: [made]
 * less [gone] less the meals with its [id] ([MealLogEntity.batchId]) that are not deleted. [snapshot] is what one portion
 * holds, as the recipe stood when it was begun. The batch with the highest [number] is the one a portion is of now.
 */
@Serializable
@Entity(tableName = "CookedBatch", indices = [Index(value = ["libraryKey", "number"], unique = true)])
data class CookedBatchEntity(
    @PrimaryKey val id: String,
    val libraryKey: String,
    val number: Int,
    val made: String,
    val gone: String,
    val snapshot: String,
    val startedAt: Long,
)

/** A batch and the portions of one meal logged from it: a row for each, or one with null for a batch with none. */
data class BatchMeal(
    @Embedded val batch: CookedBatchEntity,
    val eaten: String?,
)

/**
 * One thing you asked to be remembered for every recipe's nutrition (v22): which food a name means, or what one of
 * something weighs, as [com.robert4lyf.hypershop.core.nutrition.UsualEntry] JSON under the entry's own
 * [com.robert4lyf.hypershop.core.nutrition.UsualEntry.key]. Written only from a correction ticked "Remember for other
 * recipes". It names no recipe and nothing of the list, and no rev moves with it.
 */
@Serializable
@Entity(tableName = "NutritionUsual")
data class NutritionUsualEntity(
    @PrimaryKey val key: String,
    val entry: String,
    val updatedAt: Long = 0,
)

/**
 * Whether meals are shared with Health Connect (v24, docs/design/health-connect.md): one row, about this install only.
 * Never in a backup file; a restore turns [enabled] off and says so in [stoppedBy]. [verified]: whether reading back
 * HyperShop's own records worked the last time it was tried.
 */
@Entity(tableName = "HealthSharing")
data class HealthSharingEntity(
    @PrimaryKey val id: Int = 1,
    val enabled: Boolean = false,
    val stoppedBy: String? = null,
    val lastSyncAt: Long? = null,
    val lastResult: String? = null,
    val verified: Boolean? = null,
    /**
     * Which log this is: it goes up when a backup is restored or the database turns up on another install. A pass of
     * the sync belongs to the one it began under, and sends nothing once it has moved on: a restored meal can have the
     * very version number the old one had.
     */
    val generation: Long = 0,
)

/**
 * What is known of one meal's record in Health Connect, and whether there is something to do about it (v24): the
 * fields of [com.robert4lyf.hypershop.core.health.HealthLedger], enums by name. A row is made when a meal is marked to
 * share. It describes this install's Health Connect, so it is never in a backup file.
 */
@Entity(tableName = "HealthLedger", indices = [Index("pending")])
data class HealthLedgerEntity(
    @PrimaryKey val mealId: String,
    val pending: Boolean = false,
    val insertOnly: Boolean = false,
    val owned: Boolean = false,
    val hc: String = "NONE",
    val hcVersion: Int? = null,
    val hcExport: Long? = null,
    val hcEnd: Long? = null,
    val tryOp: String? = null,
    val tryVersion: Int? = null,
    val tryExport: Long? = null,
    val tryEnd: Long? = null,
    val failures: Int = 0,
    val retryAt: Long = 0,
    val error: String? = null,
    val skipped: String? = null,
)

/** How much there is of each kind in [HealthLedgerEntity], for the page's status line. */
data class HealthCounts(
    val shared: Int,
    val waiting: Int,
    val failing: Int,
    val removedOutside: Int,
    val notWritten: Int,
    val conflicts: Int,
    val unverified: Int,
)

/** A collection and its rows, read together so neither is seen without the other. */
data class CollectionWithRecipes(
    @Embedded val collection: RecipeCollectionEntity,
    @Relation(parentColumn = "id", entityColumn = "collectionId") val recipes: List<CollectionRecipeEntity>,
)

/**
 * X.9: where a group or an item sits within its aisle, as the shopper arranged it.
 * Keys are [com.robert4lyf.hypershop.core.merge.ShelfOrder.groupKey] and `itemKey`;
 * kept across trips, like the walking order.
 */
@Serializable
@Entity(tableName = "ShelfRank", primaryKeys = ["key", "storeId"])
data class ShelfRankEntity(
    val key: String,
    val rank: Int,
    @ColumnInfo(defaultValue = "1") val storeId: Long = 1,
)

/** Durable outbox: the list edit and its ingredient preference commit together. */
@Entity(tableName = "PendingLibraryEdit")
data class PendingLibraryEditEntity(
    @PrimaryKey val id: String,
    val payload: String,
)

/** Optional usual pack size at a store, not stock or an amount purchased. */
@Serializable
@Entity(tableName = "StorePack", primaryKeys = ["storeId", "key"])
data class StorePackEntity(
    val storeId: Long,
    val key: String,
    val qty: String,
)
