package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Rational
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

    /** Bought for four, then the recipe is for two: not bought after all, two are needed, and four again for four. */
    @Test
    fun notBoughtAfterAllIsWhatTheRecipeAsksForNow() {
        val (l, use) = add(ShoppingList(), listOf("4 onions", "800g beef mince"))
        val id = l.itemByKey("cat:onion")!!.id
        val phone = l.tick(id, 5)!!.rescaleUse(use, 2)
        assertEquals(Rational.of(4), phone.covered(id)[BaseKey.ITEMS])
        val watch = l.watchTick(id, l.listRev, 5, 1, 1).first!!.rescaleUse(use, 2)
        for (after in listOf(phone.untick(id)!!, watch.watchUntick(id, 1).first!!)) {
            assertFalse(after.isDone(id))
            assertEquals(Rational.of(2), after.total(id)[BaseKey.ITEMS])
            assertEquals(Rational.of(4), after.rescaleUse(use, 4).uncovered(id)[BaseKey.ITEMS])
            assertTrue(after.items.getValue(id).rev > phone.items.getValue(id).rev)
        }
    }

    /** Of two recipes one was taken off with its onions bought: put back on the shelf, only the other's are needed. */
    @Test
    fun notBoughtAfterAllLeavesOutARecipeTakenOff() {
        val (a, chilli) = add(ShoppingList(), listOf("4 onions"))
        val (l, _) = add(a, listOf("1 onion"))
        val id = l.itemByKey("cat:onion")!!.id

        fun ShoppingList.without(use: Long) = copy(uses = uses + (use to uses.getValue(use).copy(archivedAt = 9)))
        val both = l.tick(id, 5)!!
        assertEquals(Rational.of(5), both.untick(id)!!.uncovered(id)[BaseKey.ITEMS])
        assertEquals(Rational.of(1), both.without(chilli).untick(id)!!.total(id)[BaseKey.ITEMS])
        // Alone on its row it stays, so the tap can be taken back.
        val alone = a.tick(id, 5)!!.without(chilli).untick(id)!!
        assertEquals(Rational.of(4), alone.uncovered(id)[BaseKey.ITEMS])
        assertTrue(alone.tick(id, 6)!!.isDone(id))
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
