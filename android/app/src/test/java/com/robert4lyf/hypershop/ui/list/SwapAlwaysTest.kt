package com.robert4lyf.hypershop.ui.list

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.backup.BackupFileValidator
import com.robert4lyf.hypershop.backup.BackupManager
import com.robert4lyf.hypershop.backup.RestoreOutcome
import com.robert4lyf.hypershop.testutil.TestContainer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** "Always" swaps from an item's sheet: there and back again, and never round in a circle (which no backup takes). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SwapAlwaysTest {
    private fun settle() =
        repeat(20) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }

    private fun swapper(c: com.robert4lyf.hypershop.di.AppContainer): (String, Boolean) -> String {
        val vm = ListViewModel(c)
        settle()
        return { to, always ->
            val r = runBlocking { c.repository.snapshot().liveItems.single() }
            vm.openItem(r.id)
            settle()
            assertTrue("$to is offered", to in vm.sheet.value!!.swaps)
            vm.swapItem(r.id, to, always)
            settle()
            vm.closeItem()
            runBlocking { c.repository.snapshot().liveItems.single().displayName }
        }
    }

    @Test
    fun swapsRoundInACircleStillBackUp() {
        val c = TestContainer.create()
        c.add("2 onions")
        val m = BackupManager(c, "t")
        val clean = runBlocking { m.snapshot() }
        val swap = swapper(c)
        swap("shallot", true)
        swap("red onion", true)
        assertEquals("onion", swap("onion", true))
        assertEquals(emptyList<String>(), BackupFileValidator.validate(runBlocking { m.snapshot() }))
        // Undo of a restore puts back "before", which is checked like any file.
        val before = (runBlocking { m.restore(clean) } as RestoreOutcome.Restored).before
        assertTrue(runBlocking { m.restore(before) } is RestoreOutcome.Restored)
    }

    @Test
    fun backAgainJustThisTime() {
        val c = TestContainer.create()
        c.add("2 onions")
        val swap = swapper(c)
        assertEquals("shallot", swap("shallot", true))
        assertEquals("onion", swap("onion", false))
        // Still always shallots for the next recipe.
        c.add("1 onion")
        assertEquals(setOf("onion", "shallot"), runBlocking { c.repository.snapshot().liveItems.map { it.displayName }.toSet() })
    }

    @Test
    fun backAgainFromNowOn() {
        val c = TestContainer.create()
        c.add("2 onions")
        val swap = swapper(c)
        swap("shallot", true)
        assertEquals("onion", swap("onion", true))
        assertEquals(emptyList<String>(), BackupFileValidator.validate(runBlocking { BackupManager(c, "t").snapshot() }))
        c.add("1 shallot")
        assertEquals("onion", runBlocking { c.repository.snapshot().liveItems.single().displayName })
    }
}
