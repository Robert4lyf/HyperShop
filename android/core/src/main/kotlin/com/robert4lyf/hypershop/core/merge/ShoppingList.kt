package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational

enum class UseKind { RECIPE, MANUAL }

enum class TickSource { PHONE, WATCH }

data class ListItem(
    val id: Long,
    val mergeKey: String,
    val catalogId: String?,
    val normName: String,
    val displayName: String,
    val aisle: AisleCode,
    val position: Int,
    val rev: Long = 1,
    val deletedAt: Long? = null,
    /**
     * "Not available" on this trip (X.8): set aside, still needed. It stops counting as left; ticking it after all
     * clears it, and so does "Finish shopping", which leaves it on the list for the next trip like anything unbought.
     */
    val unavailableAt: Long? = null,
    /**
     * Y.19: some of it is already at home ("300 g", from the cupboard check), taken off what the recipes need
     * together, so only the shortfall is bought. Not a total: the contributions still say what is needed, and a
     * recipe added later raises the need while what is at home stays the same.
     */
    val onHand: QtyBase? = null,
)

/**
 * A use's shopping, counted in items ([ShoppingList.progress]). [partlyBought] are
 * among [toBuy]: some of the item is bought, more is still needed.
 */
data class UseProgress(
    val toBuy: Int,
    val partlyBought: Int,
    val bought: Int,
    val removed: Int,
) {
    val state: UseState
        get() =
            when {
                toBuy > 0 -> UseState.STILL_NEEDED
                bought == 0 && removed == 0 -> UseState.NOTHING_TO_BUY
                bought == 0 -> UseState.DROPPED
                removed == 0 -> UseState.ALL_BOUGHT
                else -> UseState.BOUGHT_THE_REST
            }
}

/**
 * - [STILL_NEEDED]: something it needs is on the list, unbought.
 * - [ALL_BOUGHT]: it needed shopping, and every item was bought.
 * - [BOUGHT_THE_REST]: bought what it needed, after taking some items off unbought.
 * - [NOTHING_TO_BUY]: it added nothing (every line at home).
 * - [DROPPED]: its items were taken off unbought, none bought ("Clear all", deleted by hand).
 *
 * "No longer planned" is not a state here: that is the use removed or archived.
 */
enum class UseState { STILL_NEEDED, ALL_BOUGHT, BOUGHT_THE_REST, NOTHING_TO_BUY, DROPPED }

data class RecipeUse(
    val id: Long,
    val recipeId: Long?,
    val kind: UseKind,
    val servings: Int,
    val addedAt: Long,
    val archivedAt: Long? = null,
)

/** One recipe line for [ShoppingList.addToUse], already scaled. */
data class UseLineAdd(
    val target: NewItem,
    val recipeLineId: Long,
    val qty: QtyBase,
    val noScale: Boolean,
    val unitHint: QtyUnit?,
)

/** Already scaled (PLAN §3.3). */
data class Contribution(
    val id: Long,
    val useId: Long,
    val recipeLineId: Long?,
    val itemId: Long,
    val qty: QtyBase,
    val noScale: Boolean,
    val createdListRev: Long,
    val coveredBy: Long? = null,
    /** The line's own unit, for the "as written" units setting. */
    val unitHint: QtyUnit? = null,
    /** Portion of this covered requirement supplied from home. Null is a pre-v16 tick. */
    val homeUsed: QtyBase? = null,
)

data class Tick(
    val id: Long,
    val itemId: Long,
    val at: Long,
    val source: TickSource,
    val installId: Int? = null,
    val seq: Int? = null,
)

/**
 * The whole list as pure data, with every list operation as a function that
 * returns a new list (PLAN §3.3). `:data` runs these inside one Room
 * transaction each and writes the difference; the property tests run them
 * directly.
 *
 * Every operation that changes an item's contributions, ticks or aisle bumps
 * that item's `rev`, and every operation bumps `listRev` once.
 */
data class ShoppingList(
    val items: Map<Long, ListItem> = emptyMap(),
    val uses: Map<Long, RecipeUse> = emptyMap(),
    val contributions: List<Contribution> = emptyList(),
    val ticks: List<Tick> = emptyList(),
    val aliases: Map<Long, Long> = emptyMap(),
    val listRev: Long = 1,
    val nextId: Long = 1,
) {
    val liveItems: List<ListItem> get() = items.values.filter { it.deletedAt == null }

    // Built once per list, on first use: the list screen asks for every item's
    // contributions several times per redraw. Same order as [contributions].
    private val byItem: Map<Long, List<Contribution>> by lazy { contributions.groupBy { it.itemId } }
    private val byUse: Map<Long, List<Contribution>> by lazy { contributions.groupBy { it.useId } }

    fun contributionsOf(itemId: Long): List<Contribution> = byItem[itemId] ?: emptyList()

    /** A use's contributions, in id order. */
    fun contributionsOfUse(useId: Long): List<Contribution> = byUse[useId] ?: emptyList()

    /**
     * The live rows [useIds] still need something from, each counted once
     * however many of the uses share it: two recipes wanting onions are one
     * onion row on the list, so one item still needed, not two.
     */
    fun rowsStillNeeded(useIds: Collection<Long>): Set<Long> {
        val wanted = useIds.toSet()
        return contributions
            .filter { it.useId in wanted && it.coveredBy == null && items[it.itemId]?.deletedAt == null }
            .map { it.itemId }
            .toSet()
    }

    /**
     * Where a use's shopping stands, item by item, from its own contributions: an
     * item it still needs (an uncovered contribution on a live item), one it has
     * bought (every one of its contributions on the item covered), and one taken
     * off the list unbought (an uncovered contribution on a deleted item). Ticks
     * cover exactly what existed when they were made, so more of an item added
     * later (another recipe, more servings) is still needed by the use that added
     * it, and already bought for the one that didn't. Derived, never stored.
     */

    fun progress(useId: Long): UseProgress {
        var toBuy = 0
        var partly = 0
        var bought = 0
        var removed = 0
        for ((itemId, cs) in contributionsOfUse(useId).groupBy { it.itemId }) {
            val live = items[itemId]?.deletedAt == null
            val open = cs.any { it.coveredBy == null }
            when {
                open && live -> {
                    toBuy++
                    if (isPartial(itemId)) partly++
                }
                open -> removed++
                else -> bought++
            }
        }
        return UseProgress(toBuy, partly, bought, removed)
    }

    /**
     * Archives the recipe uses added before [before] with nothing left on the list
     * (their bought items purged, or every line at home), as [finishShopping] would
     * have: they are not the week's reminder any more. Null when there are none.
     */
    fun archiveSpentUses(
        before: Long,
        now: Long,
    ): ShoppingList? {
        val spent =
            uses.values.filter {
                it.kind == UseKind.RECIPE && it.archivedAt == null && it.addedAt < before && contributionsOfUse(it.id).isEmpty()
            }
        if (spent.isEmpty()) return null
        return copy(uses = uses + spent.map { it.id to it.copy(archivedAt = now) }).bumped(emptySet())
    }

    fun isDone(itemId: Long): Boolean = contributionsOf(itemId).let { cs -> cs.isNotEmpty() && cs.all { it.coveredBy != null } }

    fun isPartial(itemId: Long): Boolean =
        contributionsOf(itemId).let { cs ->
            cs.any {
                it.coveredBy != null
            } && cs.any { it.coveredBy == null }
        }

    fun total(itemId: Long): QtyBase = contributionsOf(itemId).fold(QtyBase.PRESENCE) { a, c -> a + c.qty }

    fun uncovered(itemId: Long): QtyBase =
        contributionsOf(
            itemId,
        ).filter { it.coveredBy == null }.fold(QtyBase.PRESENCE) { a, c -> a + c.qty }

    /** What is still to buy: the unbought need less what is at home ([ListItem.onHand]). */
    fun toBuy(itemId: Long): QtyBase {
        val need = uncovered(itemId)
        val home = items[itemId]?.onHand?.minusClamped(homeConsumed(itemId)) ?: return need
        // Home deductions belong to recipe requirements, never deliberately added manual extras.
        val recipeNeed =
            contributionsOf(itemId).filter { it.coveredBy == null && uses[it.useId]?.kind == UseKind.RECIPE }
                .fold(QtyBase.PRESENCE) { q, c -> q + c.qty }
        val deduction =
            QtyBase(
                home.parts.mapValues {
                        (k, v) ->
                    v.min(recipeNeed.parts[k] ?: Rational.ZERO)
                }.filterValues { it > Rational.ZERO },
            )
        return need.minusClamped(deduction)
    }

    /** Home stock is allocated once per covered requirement, never deducted again after a servings increase. */
    fun homeConsumed(itemId: Long): QtyBase {
        val home = items[itemId]?.onHand ?: QtyBase.PRESENCE
        val covered = contributionsOf(itemId).filter { it.coveredBy != null && uses[it.useId]?.kind == UseKind.RECIPE }
        val explicit = covered.fold(QtyBase.PRESENCE) { q, c -> q + (c.homeUsed ?: QtyBase.PRESENCE) }
        val legacy = covered.filter { it.homeUsed == null }.fold(QtyBase.PRESENCE) { q, c -> q + c.qty }
        val inferred = home.minusClamped(explicit).let { available -> available.minusClamped(available.minusClamped(legacy)) }
        return explicit + inferred
    }

    fun purchased(itemId: Long): QtyBase = covered(itemId).minusClamped(homeConsumed(itemId))

    private fun cover(
        ids: Set<Long>,
        tickId: Long,
        itemId: Long,
    ): List<Contribution> {
        var available = items[itemId]?.onHand?.minusClamped(homeConsumed(itemId)) ?: QtyBase.PRESENCE
        return contributions.map { c ->
            if (c.id !in ids) {
                c
            } else {
                val home =
                    if (uses[c.useId]?.kind == UseKind.RECIPE) {
                        c.qty.minusClamped(
                            c.qty.minusClamped(available),
                        )
                    } else {
                        QtyBase.PRESENCE
                    }
                available = available.minusClamped(home)
                c.copy(coveredBy = tickId, homeUsed = home)
            }
        }
    }

    /** Y.19: [qty] of the item is at home (null: none said); bumps its rev, as the row's text changes. */
    fun setOnHand(
        itemId: Long,
        qty: QtyBase?,
    ): ShoppingList? {
        val item = items[itemId]?.takeIf { it.deletedAt == null } ?: return null
        if (item.onHand == qty) return null
        return copy(items = items + (itemId to item.copy(onHand = qty))).bumped(setOf(itemId))
    }

    fun covered(itemId: Long): QtyBase =
        contributionsOf(
            itemId,
        ).filter { it.coveredBy != null }.fold(QtyBase.PRESENCE) { a, c -> a + c.qty }

    fun itemByKey(mergeKey: String): ListItem? = items.values.firstOrNull { it.mergeKey == mergeKey && it.deletedAt == null }

    /** Follows ItemAlias (catalogue re-keys). */
    fun resolve(id: Long): ListItem? {
        var cur = id
        repeat(8) {
            items[cur]?.let { if (it.deletedAt == null) return it }
            cur = aliases[cur] ?: return null
        }
        return null
    }

    // ---- ticking (3.2b) ---------------------------------------------------------

    /** A phone tick covers every uncovered contribution. Null when there is nothing to cover. */
    fun tick(
        itemId: Long,
        at: Long,
        source: TickSource = TickSource.PHONE,
    ): ShoppingList? {
        if (contributionsOf(itemId).none { it.coveredBy == null }) return null
        val t = Tick(nextId, itemId, at, source)
        return copy(
            ticks = ticks + t,
            contributions = cover(contributionsOf(itemId).filter { it.coveredBy == null }.map { it.id }.toSet(), t.id, itemId),
            // Found after all: no longer set aside.
            items = items.mapValues { (id, i) -> if (id == itemId) i.copy(unavailableAt = null) else i },
            nextId = nextId + 1,
        ).bumped(setOf(itemId))
    }

    /** Uncovers exactly the contributions of the item's most recent tick (of those that still cover something). */
    fun untick(itemId: Long): ShoppingList? {
        val covering = contributionsOf(itemId).mapNotNull { it.coveredBy }.toSet()
        val t = ticks.lastOrNull { it.itemId == itemId && it.id in covering } ?: return null
        return undoing(t)
    }

    /**
     * [t] taken back: what it covered is needed again, but only what the recipes still ask for. Two things a purchase
     * holds are not: the spare that fewer servings left of it ([rescaleUse]), and the share of a recipe taken off the
     * list since. That last one stays when nothing else is on the row, or a mistaken tap would take the row away.
     */
    private fun undoing(t: Tick): ShoppingList {
        val asked = contributions.filter { it.coveredBy == t.id && !it.noScale }.map { it.useId to it.recipeLineId }.toSet()

        fun spare(c: Contribution) = c.noScale && c.recipeLineId != null && (c.useId to c.recipeLineId) in asked

        fun takenOff(c: Contribution) = uses[c.useId]?.let { it.kind == UseKind.RECIPE && it.archivedAt != null } == true
        val wanted = contributionsOf(t.itemId).any { !takenOff(it) }
        return copy(
            ticks = ticks - t,
            contributions =
                contributions.mapNotNull {
                    when {
                        it.coveredBy != t.id -> it
                        spare(it) || wanted && takenOff(it) -> null
                        else -> it.copy(coveredBy = null, homeUsed = null)
                    }
                },
        ).bumped(setOf(t.itemId))
    }

    /** Set aside for this trip. Not once all that is left of it is bought (the rest swiped off): then it is simply bought. */
    fun isUnavailable(itemId: Long): Boolean =
        items[itemId]?.let { it.deletedAt == null && it.unavailableAt != null } == true && !isDone(itemId)

    /** X.8: "Not available" on this trip, for a live item with something still to buy; null when there is nothing to set aside. */
    fun markUnavailable(
        itemId: Long,
        now: Long,
    ): ShoppingList? {
        val item = items[itemId]?.takeIf { it.deletedAt == null && it.unavailableAt == null } ?: return null
        if (isDone(itemId)) return null
        return copy(items = items + (itemId to item.copy(unavailableAt = now))).bumped(setOf(itemId))
    }

    /** "Available after all" (and Undo of [markUnavailable]). */
    fun markAvailable(itemId: Long): ShoppingList? {
        val item = items[itemId]?.takeIf { it.unavailableAt != null } ?: return null
        return copy(items = items + (itemId to item.copy(unavailableAt = null))).bumped(setOf(itemId))
    }

    /**
     * Soft-deletes DONE items (stamped [now], so [undoDelete] can bring exactly
     * them back) and archives uses fully covered for 7 days. What was set aside as not available is needed again
     * on the next trip: it stays on the list, no longer set aside.
     */
    fun finishShopping(now: Long): ShoppingList {
        val done = liveItems.filter { isDone(it.id) }.map { it.id }.toSet()
        val tickAt = HashMap<Long, Long>(ticks.size).also { m -> ticks.forEach { m.putIfAbsent(it.id, it.at) } }
        val archived =
            uses.mapValues { (id, u) ->
                val cs = contributionsOfUse(id)
                val coveredFor7Days =
                    cs.isNotEmpty() &&
                        cs.all { c -> c.coveredBy != null && (tickAt[c.coveredBy] ?: now) <= now - SEVEN_DAYS }
                // Only a recipe is ever spent: what is added by hand is one standing group, never archived.
                if (u.kind == UseKind.RECIPE && u.archivedAt == null && coveredFor7Days) u.copy(archivedAt = now) else u
            }
        val setAside = liveItems.filter { it.unavailableAt != null && it.id !in done }.map { it.id }.toSet()
        return copy(
            items =
                items.mapValues { (id, i) ->
                    when (id) {
                        in done -> i.copy(deletedAt = now)
                        in setAside -> i.copy(unavailableAt = null)
                        else -> i
                    }
                },
            uses = archived,
        ).bumped(done + setAside)
    }

    /** [ids] go as [finishShopping] sends what is bought: stamped [now], so its Undo brings them back with the rest. */
    fun finishRows(
        ids: Set<Long>,
        now: Long,
    ): ShoppingList =
        copy(
            items =
                items.mapValues {
                        (id, i) ->
                    if (id in ids && i.deletedAt == null) i.copy(deletedAt = now) else i
                },
        ).bumped(ids)

    fun clearAll(now: Long): ShoppingList {
        val live = liveItems.map { it.id }.toSet()
        return copy(items = items.mapValues { (id, i) -> if (id in live) i.copy(deletedAt = now) else i }).bumped(live)
    }

    fun softDelete(
        itemId: Long,
        now: Long,
    ): ShoppingList = copy(items = items.mapValues { (id, i) -> if (id == itemId) i.copy(deletedAt = now) else i }).bumped(setOf(itemId))

    /**
     * Undoes a soft delete, a "Finish shopping" or a "Clear all" stamped [stamp].
     * An item whose key is live again (re-added since) stays deleted.
     */
    fun undoDelete(stamp: Long): ShoppingList {
        val liveKeys = liveItems.map { it.mergeKey }.toSet()
        // One row per key: two operations stamped in the same millisecond can each have deleted a row
        // with the same key, and only one of them may come back (keys are unique among live rows).
        val back =
            items.values
                .filter { it.deletedAt == stamp && it.mergeKey !in liveKeys }
                .groupBy { it.mergeKey }
                .map { (_, rows) -> rows.maxOf { it.id } }
                .toSet()
        // "Finish shopping" also archived uses with the same stamp.
        return copy(
            items = items.mapValues { (id, i) -> if (id in back) i.copy(deletedAt = null) else i },
            uses = uses.mapValues { (_, u) -> if (u.archivedAt == stamp) u.copy(archivedAt = null) else u },
        ).bumped(back)
    }

    // ---- watch ops (PLAN §3.6, docs/garmin-protocol.md) ----------------------------

    /**
     * A watch tick: covers the uncovered contributions created at or before
     * [seenListRev]. Returns the new list (or null when nothing changed) and the result.
     */
    fun watchTick(
        itemId: Long,
        seenListRev: Long,
        at: Long,
        installId: Int,
        seq: Int,
    ): Pair<ShoppingList?, WatchTickResult> {
        val open = contributionsOf(itemId).filter { it.coveredBy == null }
        val toCover = open.filter { it.createdListRev <= seenListRev }.map { it.id }.toSet()
        val later = open.size - toCover.size
        if (toCover.isEmpty()) return null to if (later > 0) WatchTickResult.PARTIAL else WatchTickResult.NOOP
        val t = Tick(nextId, itemId, at, TickSource.WATCH, installId, seq)
        val l =
            copy(
                ticks = ticks + t,
                contributions = cover(toCover, t.id, itemId),
                // Found after all, as a phone tick says: a wrist tick on an item set aside here brings it back.
                items = items.mapValues { (id, i) -> if (id == itemId) i.copy(unavailableAt = null) else i },
                nextId = nextId + 1,
            ).bumped(setOf(itemId))
        return l to if (later > 0) WatchTickResult.PARTIAL else WatchTickResult.OK
    }

    /** A watch untick: undoes this install's most recent watch tick on the item. */
    fun watchUntick(
        itemId: Long,
        installId: Int,
    ): Pair<ShoppingList?, WatchTickResult> {
        val t =
            ticks.lastOrNull { it.itemId == itemId && it.source == TickSource.WATCH && it.installId == installId }
                ?: return null to WatchTickResult.NOOP
        val l = undoing(t)
        return l to if (l.isDone(itemId)) WatchTickResult.STILL_DONE else WatchTickResult.OK
    }

    // ---- uses (3.2a, 5.2c) ------------------------------------------------------

    /**
     * Removes a use and everything that cascades from it: its contributions,
     * ticks left covering nothing, and items left with no contributions. This
     * is also Undo of an import.
     */
    fun removeUse(useId: Long): ShoppingList = removeUseKeeping(useId).first

    /**
     * [removeUse], also returning what went (null when there was no such use),
     * so "Remove from list" can offer Undo through [restoreUse].
     */
    fun removeUseKeeping(useId: Long): Pair<ShoppingList, RemovedUse?> {
        val use = uses[useId]
        val gone = contributions.filter { it.useId == useId }
        val affected = gone.map { it.itemId }.toSet()
        val rest = contributions.filter { it.useId != useId }
        val covering = rest.mapNotNull { it.coveredBy }.toSet()
        val liveTicks = ticks.filter { it.id in covering }
        val empty = affected.filter { id -> rest.none { it.itemId == id } }.toSet()
        val removed =
            use?.let {
                RemovedUse(
                    use = it,
                    // Every row it was on, not only the ones it emptied: a shared row can go later
                    // (another recipe removed, the purge), and Undo must not point at nothing.
                    items = affected.mapNotNull { id -> items[id] },
                    contributions = gone,
                    ticks = ticks.filter { t -> t.id !in covering },
                )
            }
        return copy(
            uses = uses - useId,
            contributions = rest,
            ticks = liveTicks,
            items = items - empty,
        ).bumped(affected - empty) to removed
    }

    /**
     * Undo of [removeUse]: the use, its contributions and the ticks that only
     * covered them come back. An item removed with it comes back too, unless its
     * key is live again (re-added since), in which case its contributions join that
     * item; one deleted before the removal comes back deleted, not onto the live row.
     * Ids are never reused, so the old ids are free. Null when the use is back already.
     */
    fun restoreUse(r: RemovedUse): ShoppingList? {
        if (r.use.id in uses) return null
        var items = this.items
        val redirect = HashMap<Long, Long>()
        for (i in r.items) {
            if (i.id in items) continue
            val live = itemByKey(i.mergeKey)
            if (live != null && i.deletedAt == null) redirect[i.id] = live.id else items = items + (i.id to i)
        }
        // Couldn't be found, and bought but for what this use wanted: still not found, now that is back.
        for (i in r.items) {
            val now = items[i.id]?.takeIf { i.unavailableAt != null && it.unavailableAt == null && isDone(i.id) } ?: continue
            items = items + (i.id to now.copy(unavailableAt = i.unavailableAt))
        }
        // A tick that has gone since (an untick) no longer covers anything: what it covered is needed again.
        val tickIds = ticks.map { it.id }.toSet() + r.ticks.map { it.id }
        val cs =
            r.contributions.map { c ->
                val moved = redirect[c.itemId]?.let { c.copy(itemId = it) } ?: c
                val gone = moved.coveredBy != null && moved.coveredBy !in tickIds
                val open = if (gone) moved.copy(coveredBy = null, homeUsed = null) else moved
                // Back onto another row that is live now: new to that row, so a watch tick made before this covers
                // none of it (as a share added by an edit; KNOWN_ISSUES #50).
                if (c.itemId in redirect && open.coveredBy == null) open.copy(createdListRev = listRev + 1) else open
            }
        val ts = r.ticks.map { t -> redirect[t.itemId]?.let { t.copy(itemId = it) } ?: t }
        return copy(
            uses = uses + (r.use.id to r.use),
            items = items,
            contributions = contributions + cs,
            ticks = ticks + ts,
        ).bumped(cs.map { it.itemId }.toSet())
    }

    /**
     * An edit: the new use [useId] inherits what was bought for the use it replaces
     * ([r], as [removeUseKeeping] returned it), so no purchase is undone by editing a
     * recipe. Per ingredient (merge key): what was bought stays bought, on the row it
     * was bought on (a finished row stays finished, its extra on the live row), and the
     * new amount is still needed only beyond it; fewer than were bought leaves the
     * bought amount at the new one; an ingredient the edit dropped keeps its bought
     * share with no line. A row the removal emptied comes back for its purchase, and
     * so do the ticks that covered only this use. What was added by hand is one standing use over many trips: a
     * finished trip's milk is not this one's, so what was bought on finished rows stays as it was and counts for nothing.
     */
    fun inheritPurchases(
        r: RemovedUse,
        useId: Long,
    ): ShoppingList {
        if (uses[useId]?.kind != UseKind.MANUAL) return inheriting(r, useId)
        val finished = r.items.filter { it.deletedAt != null }.associateBy { it.id }
        val (past, now) = r.contributions.filter { it.coveredBy != null }.partition { it.itemId in finished }
        val l = inheriting(r.copy(contributions = now), useId)
        if (past.isEmpty()) return l
        val covering = past.map { it.coveredBy }.toSet()
        val have = l.ticks.map { it.id }.toSet()
        return l.copy(
            items = past.map { it.itemId }.filter { it !in l.items }.associateWith { finished.getValue(it) } + l.items,
            contributions = l.contributions + past.map { it.copy(useId = useId) },
            ticks = l.ticks + r.ticks.filter { it.id in covering && it.id !in have },
        )
    }

    private fun inheriting(
        r: RemovedUse,
        useId: Long,
    ): ShoppingList {
        val bought = r.contributions.filter { it.coveredBy != null }
        if (bought.isEmpty() || useId !in uses) return this
        val rev = listRev + 1
        var nextId = nextId
        var items = this.items
        var ticks = this.ticks
        var contributions = this.contributions
        val touched = HashSet<Long>()
        val oldItems = r.items.associateBy { it.id }
        val carried = r.ticks.associateBy { it.id }
        // Per ingredient, not per old row: a purchase can sit on two rows (a finished row and the
        // live row its extra went on), and the new shares are reduced once by the whole of it.
        for ((key, rows) in bought.groupBy { oldItems[it.itemId]?.mergeKey }) {
            if (key == null) continue
            val byRow = rows.groupBy { it.itemId }
            val boughtQty = rows.fold(QtyBase.PRESENCE) { a, c -> a + c.qty }
            // The new use's shares for this ingredient, as they stand now (an earlier key may have changed them).
            val news = contributions.filter { it.useId == useId && items[it.itemId]?.mergeKey == key }
            val target = news.fold(QtyBase.PRESENCE) { a, c -> a + c.qty }
            // Bought by the piece and now asked for by weight ("2 onions" edited to "600g onions"): the two can't be
            // set against each other. What was bought stays as it was bought, as a dropped ingredient's does, and the
            // new amount is asked for: said on the list, where taking it as covered would say nothing and lose the two.
            val apart = !target.isPresence && !boughtQty.isPresence && boughtQty.parts.keys.none { it in target.parts }
            val keep =
                when {
                    news.isEmpty() || apart -> boughtQty
                    target.isPresence || boughtQty.isPresence -> boughtQty
                    boughtQty.parts.all { (k, v) -> (target.parts[k] ?: Rational.ZERO) >= v } -> boughtQty
                    else -> target
                }

            // One ingredient on two lines ("200g butter", "100g butter"): each has the part of a purchase that it has of
            // the need, so a change of servings later scales what is bought and what is needed of both alike.
            fun shared(q: QtyBase): List<Pair<Contribution?, QtyBase>> {
                if (news.size < 2 || q.isPresence || target.isPresence) return listOf(news.firstOrNull() to q)
                return news.mapIndexed { i, c ->
                    val part =
                        q.parts.mapValues { (k, v) ->
                            val all = target.parts[k] ?: Rational.ZERO
                            if (all > Rational.ZERO) {
                                v * (c.qty.parts[k] ?: Rational.ZERO) / all
                            } else if (i == 0) {
                                v
                            } else {
                                Rational.ZERO
                            }
                        }
                    c to QtyBase(part.filterValues { it > Rational.ZERO })
                }.filter { (_, part) -> !part.isPresence }
            }
            // The new shares are still needed only beyond what is kept bought.
            val held = if (apart) emptyMap() else shared(keep).associate { (c, q) -> c?.id to q }
            for (c in news) {
                val left = c.qty.minusClamped(held[c.id] ?: QtyBase.PRESENCE)
                contributions =
                    if (left.isPresence) {
                        contributions.filter { it.id != c.id }
                    } else {
                        contributions.map { if (it.id == c.id) it.copy(qty = left) else it }
                    }
                touched += c.itemId
            }
            // What is kept bought goes back row by row (in full in the usual case; when the new amount is
            // smaller than was bought, the first rows keep theirs and the last keeps the rest).
            var toKeep = keep
            for ((oldItemId, cs) in byRow) {
                val oldItem = oldItems[oldItemId] ?: continue
                val rowBought = cs.fold(QtyBase.PRESENCE) { a, c -> a + c.qty }
                // Bought on another trip and more than the new amount: kept as spare, as [rescaleUse] keeps it.
                val spare = keep != boughtQty && toKeep.isPresence && !rowBought.isPresence
                val rowKeep =
                    if (keep == boughtQty || toKeep.isPresence || rowBought.isPresence) {
                        rowBought
                    } else {
                        // The smaller of the row's purchase and what is left to keep.
                        rowBought.minusClamped(rowBought.minusClamped(toKeep))
                    }
                toKeep = toKeep.minusClamped(rowKeep)
                // Where the purchase stays: its row if still there or finished; else the live row for the key; else its row back.
                val row = items[oldItemId] ?: if (oldItem.deletedAt != null) oldItem else (itemByKey(oldItem.mergeKey) ?: oldItem)
                if (row.id !in items) items = items + (row.id to row)
                // One share, one tick: a second one brought back would cover nothing, and take a tap of its own to undo.
                val coveredBy = cs.first().coveredBy!!
                if (ticks.none { it.id == coveredBy }) ticks = ticks + (carried[coveredBy] ?: continue).copy(itemId = row.id)
                val first = cs.first()
                val home = cs.mapNotNull { it.homeUsed }.reduceOrNull { a, b -> a + b }?.let { it.minusClamped(it.minusClamped(rowKeep)) }
                val homes = home?.let { h -> shared(h).associate { (c, q) -> c?.id to q } }
                for ((c, part) in if (apart) listOf(null to rowKeep) else shared(rowKeep)) {
                    contributions = contributions +
                        Contribution(
                            nextId++, useId, c?.recipeLineId, row.id, part,
                            // A bought share with no line in the new recipe is not rescaled: a servings change
                            // must not put the dropped ingredient back on the list.
                            noScale = (c?.noScale ?: true) || spare,
                            createdListRev = rev,
                            coveredBy = coveredBy, unitHint = c?.unitHint ?: first.unitHint,
                            homeUsed = homes?.let { it[c?.id] ?: QtyBase.PRESENCE },
                        )
                }
                touched += row.id
            }
        }
        // A live row the inheritance left with nothing on it (the new amount is within what was bought on a
        // finished row) goes, with any tick that covered only it: there is nothing to buy or to keep.
        val holding = contributions.map { it.itemId }.toSet()
        val emptied = touched.filter { id -> id !in holding && items[id]?.deletedAt == null }.toSet()
        if (emptied.isNotEmpty()) {
            items = items - emptied
            ticks = ticks.filter { it.itemId !in emptied }
        }
        return copy(items = items, contributions = contributions, ticks = ticks, nextId = nextId).bumped(touched)
    }

    /**
     * The same amounts, now known to be for [servings]: the recipe said nothing about servings, or said it wrong. Not a
     * [rescaleUse]: nothing to buy changes.
     */
    fun relabelUse(
        useId: Long,
        servings: Int,
    ): ShoppingList {
        val use = uses[useId] ?: return this
        return if (servings <= 0 || servings == use.servings) this else copy(uses = uses + (useId to use.copy(servings = servings)))
    }

    /**
     * Rescales a recipe use to new servings; `noScale` contributions stay. [fruit]: how many whole lemons a line of juice
     * is at so many servings ([Merger.fruitFor]), null for any other line. The whole lemon was rounded up from a spoon of
     * juice, so four times the people are not four times the lemons.
     */
    fun rescaleUse(
        useId: Long,
        servings: Int,
        fruit: (lineId: Long, servings: Int) -> Rational? = { _, _ -> null },
    ): ShoppingList {
        val use = uses[useId] ?: return this
        if (servings <= 0 || servings == use.servings) return this
        val f = Rational.of(servings.toLong(), use.servings.toLong())
        val scaled = contributions.filter { it.useId == useId && !it.noScale }
        val rev = listRev + 1
        var nextId = nextId
        val replaced = HashMap<Long, Contribution?>()
        val added = ArrayList<Contribution>()
        val created = LinkedHashMap<Long, ListItem>()
        // Rows a spare was drawn on: their shares changed, whether or not the line had one of its own there.
        val drawn = HashSet<Long>()

        // An open share that grows is a share created now: a watch tick made before the change
        // then covers none of it, never the extra (as [editQuantity]'s new share). A line is never
        // open twice on one row, so the increase is not split off; a share that shrinks is smaller.
        fun resized(
            c: Contribution,
            to: QtyBase,
        ) {
            val grows = !to.isPresence && to.parts.all { (k, v) -> v >= (c.qty.parts[k] ?: Rational.ZERO) } && to != c.qty
            replaced[c.id] = if (c.coveredBy == null && grows) c.copy(qty = to, createdListRev = rev) else c.copy(qty = to)
        }
        // By recipe line, not by row: after a finished trip a line's bought part stays on the finished
        // (deleted) row and its extra lives on a new one, and the two have to be scaled as one amount.
        for (group in scaled.groupBy { it.recipeLineId ?: -it.itemId }.values) {
            val covered = group.filter { it.coveredBy != null }
            val open = group.filter { it.coveredBy == null }
            val line = group.first().recipeLineId
            val asked = group.fold(QtyBase.PRESENCE) { acc, c -> acc + c.qty }
            // An amount changed by hand is no longer the juice's, and scales as any other.
            val was = line?.let { fruit(it, use.servings) }?.takeIf { asked == QtyBase(mapOf(BaseKey.ITEMS.encode() to it)) }
            val by = was?.let { w -> fruit(line, servings)?.let { it / w } } ?: f
            val target = asked.times(by)
            val bought = covered.fold(QtyBase.PRESENCE) { acc, c -> acc + c.qty }
            // What a smaller servings count no longer needs of a purchase is not thrown away: it is kept beside
            // the line as a bought share that does not scale, and is the first thing more servings draw on. So
            // 4 servings bought, down to 2 and back to 4 asks for nothing more.
            val spare =
                if (line == null) {
                    emptyList()
                } else {
                    contributions.filter { it.useId == useId && it.noScale && it.coveredBy != null && it.recipeLineId == line }
                }
            when {
                covered.isEmpty() || target.isPresence -> group.forEach { resized(it, it.qty.times(by)) }
                // What was bought stays bought, and only the difference is still needed: a
                // tick covers the amount there was when it was made, never an amount added later.
                bought.parts.all { (k, v) -> (target.parts[k] ?: Rational.ZERO) >= v } -> {
                    var rest = target.minusClamped(bought)
                    open.forEach { replaced[it.id] = null }
                    for (sp in spare) {
                        if (rest.isPresence) break
                        // The lesser of what is still needed and what is spare, slot by slot.
                        val take = rest.minusClamped(rest.minusClamped(sp.qty))
                        if (take.isPresence) continue
                        val left = sp.qty.minusClamped(take)
                        val back = covered.firstOrNull { it.itemId == sp.itemId && it.coveredBy == sp.coveredBy }
                        drawn += sp.itemId
                        if (back != null) {
                            replaced[sp.id] = if (left.isPresence) null else sp.copy(qty = left)
                            replaced[back.id] = (replaced[back.id] ?: back).let { it.copy(qty = it.qty + take) }
                        } else if (left.isPresence) {
                            // The line has nothing of its own on the spare's row (an edit put the whole purchase there
                            // as spare): what is drawn stays where it was bought, under its own tick, as the line's.
                            // Moved to another row it would leave this one with nothing on it, and its tick covering nothing.
                            replaced[sp.id] = sp.copy(noScale = false)
                        } else {
                            replaced[sp.id] = sp.copy(qty = left)
                            added +=
                                Contribution(
                                    nextId++, useId, line, sp.itemId, take,
                                    noScale = false, createdListRev = sp.createdListRev, coveredBy = sp.coveredBy, unitHint = sp.unitHint,
                                )
                        }
                        rest = rest.minusClamped(take)
                    }
                    if (!rest.isPresence) {
                        val first = open.firstOrNull()
                        if (first != null) {
                            resized(first, rest)
                        } else {
                            // Bought and finished: the extra goes back on the list, onto the live row for it if
                            // there is one, else a new row. The finished row stays finished with what was bought:
                            // reviving it would leave a bought row on the list once the extra went again.
                            val c = covered.first()
                            val item = items.getValue(c.itemId)
                            val onto =
                                if (item.deletedAt == null) {
                                    item.id
                                } else {
                                    itemByKey(item.mergeKey)?.id
                                        ?: created.values.firstOrNull { it.mergeKey == item.mergeKey }?.id
                                        ?: item.copy(
                                            id = nextId++,
                                            rev = 1,
                                            deletedAt = null,
                                            position = nextPosition(item.aisle) + created.size,
                                        ).also { created[it.id] = it }.id
                                }
                            added += Contribution(nextId++, useId, c.recipeLineId, onto, rest, false, rev, unitHint = c.unitHint)
                        }
                    }
                }
                // Fewer servings than were bought for: nothing left to buy. The line's own bought share shrinks with
                // it, and the rest of the purchase is kept as spare (above), on the same row under the same tick.
                else -> {
                    val k = bought.parts.keys.first()
                    val r = (target.parts[k] ?: Rational.ZERO) / bought.parts.getValue(k)
                    for (c in covered) {
                        val smaller = c.qty.times(r)
                        replaced[c.id] = c.copy(qty = smaller)
                        val over = c.qty.minusClamped(smaller)
                        if (line == null || over.isPresence) continue
                        val sp = spare.firstOrNull { it.itemId == c.itemId && it.coveredBy == c.coveredBy }
                        if (sp != null) {
                            replaced[sp.id] = (replaced[sp.id] ?: sp).let { it.copy(qty = it.qty + over) }
                        } else {
                            added +=
                                Contribution(
                                    nextId++, useId, line, c.itemId, over,
                                    noScale = true, createdListRev = c.createdListRev, coveredBy = c.coveredBy, unitHint = c.unitHint,
                                )
                        }
                    }
                    open.forEach { replaced[it.id] = null }
                }
            }
        }
        val kept = contributions.mapNotNull { if (it.id in replaced) replaced[it.id] else it } + added
        // A live row this left with nothing on it (the extra of a finished trip, scaled away again) goes:
        // it was never bought, so there is no tick to keep. A row still holding anything stays.
        val touched = scaled.map { it.itemId }.toSet() + added.map { it.itemId } + drawn
        val holding = kept.map { it.itemId }.toSet()
        val emptied = touched.filter { id -> id !in holding && (items[id] ?: created[id])?.deletedAt == null }.toSet()
        return copy(
            uses = uses + (useId to use.copy(servings = servings)),
            items = items + created - emptied,
            contributions = kept,
            ticks = ticks.filter { it.itemId !in emptied },
            nextId = nextId,
        ).bumped(touched - emptied)
    }

    /**
     * "Need it" on an in-stock ingredient: the recipe lines left out on review go
     * on the list as contributions of their own use, created now, so a tick from
     * before never covers them. Null when there is nothing to add.
     */
    fun addToUse(
        useId: Long,
        adds: List<UseLineAdd>,
    ): ShoppingList? {
        if (useId !in uses || adds.isEmpty()) return null
        val rev = listRev + 1
        var l = this
        val touched = HashSet<Long>()
        for (a in adds) {
            val (l2, itemId) = l.ensureItem(a.target)
            val c = Contribution(l2.nextId, useId, a.recipeLineId, itemId, a.qty, a.noScale, rev, unitHint = a.unitHint)
            l = l2.copy(contributions = l2.contributions + c, nextId = l2.nextId + 1)
            touched += itemId
        }
        return l.bumped(touched)
    }

    /**
     * Takes back contributions not bought yet ([ids]; a covered one stays, so a
     * purchase is never undone by this): the Undo of Buy again, and "Have it" in
     * the At home check. A row left with nothing on it goes, as [removeUse] does.
     * Null when none of [ids] could go.
     */
    fun withdraw(ids: Set<Long>): ShoppingList? = withdrawKeeping(ids)?.first

    /** [withdraw], also returning what went, so [reinstate] can put it back (Undo). */
    fun withdrawKeeping(ids: Set<Long>): Pair<ShoppingList, Withdrawn>? {
        val gone = contributions.filter { it.id in ids && it.coveredBy == null }
        if (gone.isEmpty()) return null
        val goneIds = gone.map { it.id }.toSet()
        val rest = contributions.filter { it.id !in goneIds }
        val affected = gone.map { it.itemId }.toSet()
        val empty = affected.filter { id -> rest.none { it.itemId == id } }.toSet()
        val wanted = rest.filter { it.coveredBy == null }.map { it.itemId }.toSet()
        val aside = (affected - empty - wanted).mapNotNull { id -> items[id]?.unavailableAt?.let { id to it } }.toMap()
        return copy(
            items = items - empty,
            contributions = rest,
            ticks = ticks.filter { it.itemId !in empty },
        ).bumped(affected - empty) to
            Withdrawn(
                gone, empty.mapNotNull { items[it] }, aside,
                servings =
                    gone.mapNotNull {
                            c ->
                        uses[c.useId]?.let { c.useId to it.servings }
                    }.toMap(),
            )
    }

    /**
     * Undo of [withdrawKeeping]: the shares come back unbought; a row that went
     * with them comes back too, unless its key is live again, when they join that
     * row. Shares of a use that has gone since are dropped (there is nothing to
     * need them). Null when nothing could come back. A share of a recipe made for another number since comes back as
     * what it takes for that number ([fruit] as in [rescaleUse]): [rescaleUse] scales only what is on the list, so the
     * old amount back under the new servings would be the wrong one for good.
     */
    fun reinstate(
        w: Withdrawn,
        fruit: (lineId: Long, servings: Int) -> Rational? = { _, _ -> null },
    ): ShoppingList? {
        var l = this
        val redirect = HashMap<Long, Long>()
        for (i in w.items) {
            if (i.id in l.items) continue
            val live = l.itemByKey(i.mergeKey)
            if (live != null && i.deletedAt == null) redirect[i.id] = live.id else l = l.copy(items = l.items + (i.id to i))
        }
        val have = l.contributions.map { it.id }.toSet()
        val back =
            w.contributions
                .filter { it.id !in have && it.useId in l.uses }
                .map { c ->
                    val moved =
                        (redirect[c.itemId]?.let { c.copy(itemId = it) } ?: c).copy(
                            coveredBy = null,
                            homeUsed = null,
                            qty = forNow(c, w, fruit),
                        )
                    // Onto another row that is live now: new to that row for a watch tick made before this.
                    if (c.itemId in redirect) moved.copy(createdListRev = l.listRev + 1) else moved
                }
                .filter { it.itemId in l.items }
        if (back.isEmpty()) return null
        val touched = back.map { it.itemId }.toSet()
        // A line is never open twice on one row: more servings since may have put its extra there already.
        var all = l.contributions
        for (c in back) {
            val open =
                all.firstOrNull {
                    c.recipeLineId != null && !c.noScale && !it.noScale && it.coveredBy == null &&
                        it.useId == c.useId && it.recipeLineId == c.recipeLineId && it.itemId == c.itemId
                }
            val joined = open?.copy(qty = open.qty + c.qty, createdListRev = l.listRev + 1)
            all = if (joined == null) all + c else all.map { if (it.id == joined.id) joined else it }
        }
        l = l.copy(contributions = all)
        for ((id, at) in w.setAside) {
            val i = l.items[id]?.takeIf { id in touched && it.unavailableAt == null } ?: continue
            l = l.copy(items = l.items + (id to i.copy(unavailableAt = at)))
        }
        return l.bumped(touched)
    }

    /** What [c], taken off when its recipe was for [Withdrawn.servings], is now that the recipe is for another number. */
    private fun forNow(
        c: Contribution,
        w: Withdrawn,
        fruit: (lineId: Long, servings: Int) -> Rational?,
    ): QtyBase {
        val was = w.servings[c.useId]?.takeIf { it > 0 } ?: return c.qty
        val now = uses[c.useId]?.servings?.takeIf { it > 0 && it != was } ?: return c.qty
        if (c.noScale) return c.qty
        // Whole lemons for a line of juice are counted afresh, as [rescaleUse] counts them.
        val line = c.recipeLineId
        val then = line?.let { fruit(it, was) }?.takeIf { c.qty == QtyBase(mapOf(BaseKey.ITEMS.encode() to it)) }
        val by = then?.let { t -> fruit(line, now)?.let { it / t } } ?: Rational.of(now.toLong(), was.toLong())
        return c.qty.times(by)
    }

    // ---- manual changes ---------------------------------------------------------

    /** The single MANUAL use, created on first need. */
    fun manualUse(now: Long): Pair<ShoppingList, Long> {
        val mine = uses.values.filter { it.kind == UseKind.MANUAL }
        mine.firstOrNull { it.archivedAt == null }?.let { return this to it.id }
        // One archived by an older version (Remove from list, or a Finish a week after its ticks): hand adds went
        // into it unseen. It comes back, so the hand-added group shows again.
        mine.firstOrNull()?.let { return copy(uses = uses + (it.id to it.copy(archivedAt = null))) to it.id }
        val u = RecipeUse(nextId, null, UseKind.MANUAL, 1, now)
        return copy(uses = uses + (u.id to u), nextId = nextId + 1) to u.id
    }

    /**
     * Adds an item by hand (the "Add item" field): a new contribution in the
     * MANUAL use, on the existing item for this mergeKey or a new one.
     */
    fun manualAdd(
        target: NewItem,
        qty: QtyBase,
        unitHint: QtyUnit?,
        now: Long,
    ): Pair<ShoppingList, Long> {
        val (l, useId) = manualUse(now)
        val (l2, itemId) = l.ensureItem(target)
        val rev = l2.listRev + 1
        val c = Contribution(l2.nextId, useId, null, itemId, qty, noScale = qty.isPresence, createdListRev = rev, unitHint = unitHint)
        return l2.copy(contributions = l2.contributions + c, nextId = l2.nextId + 1).bumped(setOf(itemId)) to itemId
    }

    /**
     * Sets the item's total to [newTotal] per dimension. An increase is a new
     * MANUAL contribution created at the new listRev, so a tick from before the
     * edit never covers it. A decrease comes off the existing contributions,
     * uncovered ones first (then covered ones, so a DONE item stays DONE), the
     * MANUAL use's before recipes', newest first; nothing goes below zero.
     */
    fun editQuantity(
        itemId: Long,
        newTotal: QtyBase,
        now: Long,
    ): ShoppingList {
        val current = total(itemId)
        val newTotal = sameCountUnit(current, newTotal)
        val delta =
            (current.parts.keys + newTotal.parts.keys)
                .associateWith { k -> (newTotal.parts[k] ?: Rational.ZERO) - (current.parts[k] ?: Rational.ZERO) }
                .filterValues { !it.isZero }
        if (delta.isEmpty()) return this
        val manualId = uses.values.firstOrNull { it.kind == UseKind.MANUAL }?.id
        var cs = contributions
        val emptied = HashSet<Long>()
        for ((k, d) in delta) {
            if (d > Rational.ZERO) continue
            var left = Rational.ZERO - d
            val order =
                cs.filter { it.itemId == itemId && (it.qty.parts[k] ?: Rational.ZERO) > Rational.ZERO }
                    .sortedWith(compareBy<Contribution>({ it.coveredBy != null }, { it.useId != manualId }).thenByDescending { it.id })
            for (c in order) {
                if (left.isZero) break
                val take = minOf(c.qty.parts.getValue(k), left)
                left -= take
                val qty = c.qty.minusClamped(QtyBase(mapOf(k to take)))
                if (qty.isPresence && c.coveredBy == null) emptied += c.id
                cs = cs.map { if (it.id == c.id) it.copy(qty = qty) else it }
            }
        }
        var l = copy(contributions = cs)
        val increase = QtyBase(delta.filterValues { it > Rational.ZERO })
        if (!increase.isPresence) {
            val (withUse, useId) = l.manualUse(now)
            val c = Contribution(withUse.nextId, useId, null, itemId, increase, noScale = false, createdListRev = withUse.listRev + 1)
            l = withUse.copy(contributions = withUse.contributions + c, nextId = withUse.nextId + 1)
        }
        // An uncovered contribution brought down to nothing goes, unless it is all the item has.
        if (emptied.isNotEmpty() && l.contributions.any { it.itemId == itemId && it.id !in emptied }) {
            l = l.copy(contributions = l.contributions.filter { it.id !in emptied })
        }
        return l.bumped(setOf(itemId))
    }

    fun moveAisle(
        itemId: Long,
        aisle: AisleCode,
        /** Null: last in [aisle]. */
        position: Int? = null,
    ): ShoppingList {
        val i = items[itemId] ?: return this
        return copy(items = items + (itemId to i.copy(aisle = aisle, position = position ?: nextPosition(aisle)))).bumped(setOf(itemId))
    }

    /**
     * The item's own name, as typed on its sheet ("chicken stock cubes" where the catalogue says "stock cubes"): only
     * what the row says, never its key, aisle or amounts. Null when nothing would change.
     */
    fun renamed(
        itemId: Long,
        displayName: String,
    ): ShoppingList? {
        val item = items[itemId]?.takeIf { it.deletedAt == null } ?: return null
        val name = displayName.trim().lowercase()
        if (name.isEmpty() || name == item.displayName) return null
        return copy(items = items + (itemId to item.copy(displayName = name))).bumped(setOf(itemId))
    }

    /**
     * The aisle the row an edit from the item's sheet ended on is filed in, once the rename has been done: [picked] when
     * the form's aisle was changed, else the aisle the form showed ([sourceAisle], so "grelots" stays among the
     * vegetables). A rename that merged the item into a row already on the list ([resultId] is not [sourceId]) leaves
     * that row where it was: the aisle of the item that went into it must not move a row the shopper did not open.
     * Null when the row is gone.
     */
    fun aisleAfterEdit(
        sourceId: Long,
        resultId: Long,
        sourceAisle: AisleCode,
        picked: AisleCode?,
    ): AisleCode? {
        val result = items[resultId]?.takeIf { it.deletedAt == null } ?: return null
        return picked ?: if (resultId != sourceId) result.aisle else sourceAisle
    }

    /** The units setting changed: every live item's shown amount did, so every live rev bumps. */
    fun unitsChanged(): ShoppingList = bumped(liveItems.map { it.id }.toSet())

    /**
     * "Swap for maple syrup": the item becomes [target]. When [target] is already
     * on the list, this item's contributions and ticks move to it (it keeps its
     * aisle and place) and this one is merged away, as in a catalogue re-key;
     * otherwise this item is renamed in place (moving to the target's aisle).
     * Amounts carry over as written. Null when nothing would change.
     */
    fun swapItem(
        itemId: Long,
        target: NewItem,
    ): ShoppingList? {
        val item = items[itemId]?.takeIf { it.deletedAt == null } ?: return null
        if (item.mergeKey == target.mergeKey) return null
        val existing = itemByKey(target.mergeKey)
        if (existing == null) {
            val position = if (target.aisle == item.aisle) item.position else nextPosition(target.aisle)
            val renamed =
                item.copy(
                    mergeKey = target.mergeKey,
                    catalogId = target.catalogId,
                    normName = target.normName,
                    displayName = target.displayName,
                    aisle = target.aisle,
                    position = position,
                )
            return copy(items = items + (itemId to renamed)).bumped(setOf(itemId))
        }
        val rev = maxOf(existing.rev, item.rev) + 1
        return copy(
            items =
                items - itemId + (
                    existing.id to
                        existing.copy(
                            rev = rev - 1,
                            onHand =
                                listOfNotNull(existing.onHand, item.onHand).reduceOrNull {
                                        a,
                                        b,
                                    ->
                                    a + b
                                },
                        )
                ),
            contributions = contributions.map { if (it.itemId == itemId) it.copy(itemId = existing.id) else it },
            ticks = ticks.map { if (it.itemId == itemId) it.copy(itemId = existing.id) else it },
            aliases = aliases + (itemId to existing.id),
        ).bumped(setOf(existing.id))
    }

    /** A new catalogue version: every live item's text may change, so all are bumped. */
    fun catalogueChanged(): ShoppingList = bumped(liveItems.map { it.id }.toSet())

    // ---- helpers ----------------------------------------------------------------

    /** [typed] as [editQuantity] will read it for this item: a bare "3" for "2 cloves garlic" is 3 cloves. */
    fun typedTotal(
        itemId: Long,
        typed: QtyBase,
    ): QtyBase = sameCountUnit(total(itemId), typed)

    /**
     * A bare number typed for an item counted in one unit means that unit:
     * "3" for "2 cloves garlic" is 3 cloves, not 3 garlic and no cloves.
     */
    fun sameCountUnit(
        current: QtyBase,
        typed: QtyBase,
    ): QtyBase {
        val bare = BaseKey.ITEMS.encode()
        val n = typed.parts[bare] ?: return typed
        if (typed.parts.size != 1 || current.parts.containsKey(bare)) return typed
        val counts = current.parts.keys.filter { BaseKey.decode(it).dimension == Dimension.COUNT }
        return if (counts.size == 1) QtyBase(mapOf(counts.single() to n)) else typed
    }

    internal fun ensureItem(t: NewItem): Pair<ShoppingList, Long> {
        itemByKey(t.mergeKey)?.let { return this to it.id }
        val item = ListItem(nextId, t.mergeKey, t.catalogId, t.normName, t.displayName, t.aisle, nextPosition(t.aisle))
        return copy(items = items + (item.id to item), nextId = nextId + 1) to item.id
    }

    internal fun nextPosition(aisle: AisleCode): Int = (items.values.filter { it.aisle == aisle }.maxOfOrNull { it.position } ?: -1) + 1

    /**
     * One transaction's worth of bookkeeping: listRev + 1, and each touched item's rev + 1. One with nothing left to buy is
     * no longer set aside ("Can't find it"): more of it, wanted later, is to be looked for.
     */
    internal fun bumped(itemIds: Set<Long>): ShoppingList =
        copy(
            listRev = listRev + 1,
            items =
                items.mapValues { (id, i) ->
                    if (id !in itemIds) return@mapValues i
                    i.copy(rev = i.rev + 1, unavailableAt = i.unavailableAt?.takeUnless { isDone(id) })
                },
        )

    companion object {
        const val SEVEN_DAYS = 7L * 24 * 60 * 60 * 1000
    }
}

enum class WatchTickResult { OK, NOOP, PARTIAL, STILL_DONE }

/** What [ShoppingList.withdrawKeeping] took off: unbought shares, and rows they emptied. */
data class Withdrawn(
    val contributions: List<Contribution>,
    val items: List<ListItem>,
    /** Rows that couldn't be found, with when, and are bought but for these: found, until these are back. */
    val setAside: Map<Long, Long> = emptyMap(),
    /** When, for what else was written with it; 0 for nothing. */
    val at: Long = 0,
    /** How many each recipe was for when its shares went: one made for another number since comes back as that takes. */
    val servings: Map<Long, Int> = emptyMap(),
)

/** What [ShoppingList.removeUseKeeping] took off the list, for Undo. */
data class RemovedUse(
    val use: RecipeUse,
    /** Every row the use had contributions on, as they were: Undo re-adds the ones gone since. */
    val items: List<ListItem>,
    val contributions: List<Contribution>,
    /** Ticks that covered nothing else. */
    val ticks: List<Tick>,
)

/** What an incoming line needs to become an item. */
data class NewItem(
    val mergeKey: String,
    val catalogId: String?,
    val normName: String,
    val displayName: String,
    val aisle: AisleCode,
)
