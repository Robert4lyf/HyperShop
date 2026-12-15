package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Where the row ends up after the item sheet's Save renames it (ListRepository.editItem does these steps in one
 * transaction). Synthetic items only.
 */
class EditAisleTest {
    private val one = QtyBase.of(Rational.ONE, null, UnitLocale.METRIC)

    private fun twoRows(): Triple<ShoppingList, Long, Long> {
        val (a, milk) = ShoppingList().manualAdd(merger.target("milk"), one, null, 1)
        val (b, tin) = a.manualAdd(merger.target("coconut milk"), one, null, 2)
        return Triple(b, milk, tin)
    }

    /** The sheet's Save for [id]: rename to [name], the form's aisle [picked] (null when untouched). */
    private fun save(
        l: ShoppingList,
        id: Long,
        name: String,
        picked: AisleCode? = null,
    ): Pair<ShoppingList, Long> {
        val source = l.items.getValue(id)
        val renamed = l.swapItem(id, merger.target(name)) ?: l
        val result = renamed.aliases[id] ?: id
        val aisle = renamed.aisleAfterEdit(id, result, source.aisle, picked)
        val filed = if (aisle != null && renamed.items.getValue(result).aisle != aisle) renamed.moveAisle(result, aisle) else renamed
        return filed to result
    }

    @Test
    fun aRenameIntoAnotherRowLeavesThatRowWhereItWas() {
        val (l, milk, tin) = twoRows()
        assertEquals(AisleCode.DAIRY_EGGS, l.items.getValue(milk).aisle)
        assertEquals(AisleCode.TINS_JARS, l.items.getValue(tin).aisle)
        val (after, result) = save(l, tin, "milk")
        assertEquals(milk, result)
        assertEquals(1, after.liveItems.size)
        assertEquals(AisleCode.DAIRY_EGGS, after.items.getValue(milk).aisle)
    }

    @Test
    fun anAisleChosenOnTheFormIsLaidOverTheMergedRow() {
        val (l, milk, tin) = twoRows()
        val (after, _) = save(l, tin, "milk", picked = AisleCode.FROZEN)
        assertEquals(AisleCode.FROZEN, after.items.getValue(milk).aisle)
    }

    @Test
    fun aRenameToARowNotOnTheListKeepsTheAisleTheFormShowed() {
        val (l, _, tin) = twoRows()
        // "oat milk" is filed free-from; the row stays among the tins, as the form showed.
        val (after, result) = save(l, tin, "oat milk")
        assertEquals(tin, result)
        assertEquals(AisleCode.TINS_JARS, after.items.getValue(tin).aisle)
    }

    @Test
    fun aRowThatIsGoneHasNoAisleToFile() {
        val (l, _, tin) = twoRows()
        assertNull(l.softDelete(tin, 5).aisleAfterEdit(tin, tin, AisleCode.TINS_JARS, null))
    }
}
