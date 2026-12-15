package com.robert4lyf.hypershop.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Renaming a row from its sheet into another row that is already on the list (synthetic items only). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RenameMergeTest {
    @get:Rule val r = DbRule()

    private suspend fun add(
        name: String,
        n: Int = 1,
    ) = r.repo.manualAdd(name, QtyBase.of(Rational.of(n), null, UnitLocale.METRIC), null)

    @Test
    fun aRenameIntoAnotherRowKeepsThatRowsAisle() =
        runBlocking {
            val milk = add("milk")
            val tin = add("coconut milk")
            val before = r.repo.snapshot()
            assertEquals(AisleCode.DAIRY_EGGS, before.items.getValue(milk).aisle)
            assertEquals(AisleCode.TINS_JARS, before.items.getValue(tin).aisle)

            // What the sheet sends when only the name was typed: no aisle.
            val id = r.repo.editItem(tin, before.items.getValue(tin).rev, "milk", null, null, false)

            val after = r.repo.snapshot()
            assertEquals(milk, id)
            assertNull(after.items[tin])
            assertEquals(milk, after.aliases[tin])
            assertEquals(1, after.liveItems.size)
            // Both rows' amounts are on the one row, and it stays where the milk was.
            assertEquals(Rational.of(2), after.total(milk).parts.values.single())
            assertEquals(AisleCode.DAIRY_EGGS, after.items.getValue(milk).aisle)
        }
}
