package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.AisleCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TickingTest {
    @Test
    fun finishShoppingSoftDeletesDoneItemsAndUndoes() {
        var (l, _) = add(ShoppingList(), listOf("2 onions", "1 carrot"))
        l = l.tick(l.itemByKey("cat:onion")!!.id, 5)!!
        val finished = l.finishShopping(now = 100)
        assertEquals(listOf("cat:carrot"), finished.liveItems.map { it.mergeKey })
        assertEquals(l.shape(), finished.undoDelete(100).shape())
    }

    @Test
    fun revsAndListRevBump() {
        val (l, _) = add(ShoppingList(), listOf("2 onions", "1 carrot"))
        val onion = l.itemByKey("cat:onion")!!
        val carrot = l.itemByKey("cat:carrot")!!
        val t = l.tick(onion.id, 5)!!
        assertEquals(l.listRev + 1, t.listRev)
        assertEquals(onion.rev + 1, t.items.getValue(onion.id).rev)
        assertEquals(carrot.rev, t.items.getValue(carrot.id).rev)
        val moved = t.moveAisle(carrot.id, AisleCode.FROZEN)
        assertEquals(carrot.rev + 1, moved.items.getValue(carrot.id).rev)
    }

    /** Bought in two goes, then the recipe edited: one tick for the one share, so one tap takes it back. */
    @Test
    fun anEditLeavesNoTickThatCoversNothing() {
        var (l, use) = add(ShoppingList(), listOf("2 onions"))
        val id = l.itemByKey("cat:onion")!!.id
        l = l.tick(id, 5)!!.rescaleUse(use, 8).tick(id, 6)!!
        val (base, removed) = l.removeUseKeeping(use)
        val (e, use2) = add(base, listOf("4 onions"))
        val after = e.inheritPurchases(removed!!, use2)
        val row = after.itemByKey("cat:onion")!!.id
        assertTrue(after.isDone(row))
        assertEquals(after.contributions.mapNotNull { it.coveredBy }.toSet(), after.ticks.map { it.id }.toSet())
        assertFalse(after.untick(row)!!.isDone(row))
    }

    /** One left over from an older version, covering nothing, is not what a tap takes back. */
    @Test
    fun aTickThatCoversNothingIsPassedOver() {
        val (l, _) = add(ShoppingList(), listOf("2 onions"))
        val id = l.itemByKey("cat:onion")!!.id
        val stale = l.tick(id, 5)!!.let { it.copy(ticks = it.ticks + Tick(999, id, 6, TickSource.PHONE)) }
        assertFalse(stale.untick(id)!!.isDone(id))
        assertNull(l.copy(ticks = listOf(Tick(999, id, 6, TickSource.PHONE))).untick(id))
    }
}
