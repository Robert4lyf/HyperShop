package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.catalog.Catalog
import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.parse.Normaliser

/** What a re-key did, so the repository can move overrides and staples. */
data class RekeyResult(
    val list: ShoppingList,
    /** mergeKey changes, old → new. */
    val renamed: Map<String, String>,
    /** Items merged away, loser id → survivor id (also recorded as ItemAlias). */
    val merged: Map<Long, Long>,
)

/**
 * Catalogue re-key (PLAN §3.3). After a catalogue update, an item keyed by
 * `name:` whose name now resolves to a catalogue id gets the `cat:` key, and a
 * `cat:` item whose name now resolves to a different entry moves to it. When
 * that clashes with an existing item:
 * - the lower id survives and the contributions (and ticks) move to it;
 * - the survivor's aisle and position win;
 * - its new rev is the higher of the two plus 1;
 * - `ItemAlias(old → new)` redirects watch ops that still use the old id.
 *
 * An ingredient you added and have since deleted leaves its row with a key nothing answers to: the row goes back to its
 * name's own key (or to whatever the catalogue now files that name under), so asking for it again finds the row.
 *
 * An item with a name of its own (renamed on its sheet) is filed by that name when the catalogue has it: "chipotle
 * paste", once another word for chipotle in adobo, goes to its own entry whatever the recipe called it.
 *
 * Override precedence (yours over seeded) is applied by the repository from [RekeyResult].
 */
object Rekey {
    fun rekey(
        list: ShoppingList,
        normaliser: Normaliser,
        catalog: Catalog = CatalogLoader.default,
    ): RekeyResult {
        var l = list
        val renamed = LinkedHashMap<String, String>()
        val merged = LinkedHashMap<Long, Long>()
        for (item in list.liveItems.sortedBy { it.id }) {
            // Merged into another row by now.
            val stored = l.items[item.id] ?: continue
            val filed = item.catalogId?.let { catalog.byId[it] }
            val gone = item.mergeKey.startsWith("cat:") && catalog.byId[item.mergeKey.removePrefix("cat:")] == null
            val ownName = filed != null && !item.displayName.equals(filed.name, ignoreCase = true)
            val said = if (gone) item.displayName else item.normName
            val entry = (if (ownName) catalog.lookup(item.displayName) else null) ?: normaliser.entry(said)
            if (entry == null && !gone) continue
            val newKey = entry?.mergeKey ?: normaliser.mergeKey(said)
            // A catalogue item whose name the catalogue now files elsewhere ("stewing beef", once beef, now
            // braising steak) moves too, or the next recipe asking for it makes a second row. Its old key is
            // still another item's, so overrides and staples stay where they are (not in [renamed]).
            val moved = !gone && item.mergeKey.startsWith("cat:") && item.mergeKey != newKey && entry?.replaceWith == null
            if (!item.mergeKey.startsWith("name:") && !moved && !gone) continue
            // Shown by its old entry's name, a row that moves takes the new entry's; a name of its own stays.
            val current =
                when {
                    moved && filed != null && !ownName && entry != null -> stored.copy(displayName = entry.name)
                    gone -> stored.copy(normName = normaliser.normName(said))
                    else -> stored
                }
            val clash = l.liveItems.firstOrNull { it.mergeKey == newKey && it.id != item.id }
            if (clash == null) {
                l = l.copy(items = l.items + (item.id to current.copy(mergeKey = newKey, catalogId = entry?.id))).bumped(setOf(item.id))
                if (!moved) renamed[item.mergeKey] = newKey
                continue
            }
            val survivor = if (clash.id < item.id) clash else current
            val loser = if (survivor.id == clash.id) current else clash
            val rev = maxOf(survivor.rev, loser.rev) + 1
            l =
                l.copy(
                    items =
                        l.items - loser.id +
                            (
                                survivor.id to
                                    survivor.copy(
                                        mergeKey = newKey, catalogId = entry?.id, rev = rev - 1,
                                        onHand = listOfNotNull(survivor.onHand, loser.onHand).reduceOrNull { a, b -> a + b },
                                    )
                            ),
                    contributions = l.contributions.map { if (it.itemId == loser.id) it.copy(itemId = survivor.id) else it },
                    ticks = l.ticks.map { if (it.itemId == loser.id) it.copy(itemId = survivor.id) else it },
                    aliases = l.aliases + (loser.id to survivor.id),
                ).bumped(setOf(survivor.id))
            if (!moved) renamed[item.mergeKey] = newKey
            merged[loser.id] = survivor.id
        }
        return RekeyResult(l, renamed, merged)
    }
}
