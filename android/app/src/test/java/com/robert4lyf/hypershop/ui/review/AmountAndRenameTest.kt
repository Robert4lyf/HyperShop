package com.robert4lyf.hypershop.ui.review

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.readyJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Y.16: "Set" and "Rename" on the row sheet each show what they did (owner: "doesn't appear to do anything"). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AmountAndRenameTest {
    private fun ready(vm: ReviewViewModel) = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui

    @Test
    fun anAmountInJarsReadsAsJarsNotOther() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("truffle pesto") })
        val key = ready(vm).aisles.flatMap { it.second }.single().key
        val line = vm.sheet(key)!!.lines.single()
        assertTrue(vm.setAmount(line.id, "1 jar"))
        await(vm.state) { s -> s is ReviewState.Ready && vm.sheet(key)?.lines?.single()?.amount != null }
        assertEquals("1 jar", vm.sheet(key)!!.lines.single().amount)
    }

    /** "2 x 250 g" set on mince was two of something. */
    @Test
    fun soManyOfASizeIsAllOfThem() {
        val c = TestContainer.create()
        for ((line, set, want) in listOf(
            Triple("250g beef mince", "2 x 250 g", "500g"),
            Triple("500g beef mince", "250g pack", "250g"),
            Triple("4 chicken breasts", "2 x 150 g", "2"),
        )) {
            val vm = ReviewViewModel(c, runBlocking { c.readyJob(line) })
            val key = ready(vm).aisles.flatMap { it.second }.single().key
            assertTrue(vm.setAmount(vm.sheet(key)!!.lines.single().id, set))
            await(vm.state) { s -> s is ReviewState.Ready && !s.ui.busy && s.ui.changed }
            assertEquals(set, want, ready(vm).aisles.flatMap { it.second }.single().quantity)
        }
    }

    @Test
    fun anAmountOnItsOwnIsNotAnIngredient() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions") })
        ready(vm)
        for (t in listOf("250g", "2", "-")) assertFalse(t, vm.addLine(t))
        assertEquals("Couldn't read “250g” as something to buy", runBlocking { vm.events.first() }.text)
        assertEquals(1, ready(vm).aisles.flatMap { it.second }.size)
    }

    @Test
    fun anotherWordForTheSameItemSaysSoAndOffersNoRename() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("250g butter") })
        val key = ready(vm).aisles.flatMap { it.second }.single().key
        assertFalse(vm.renameChanges(key, "Cold butter"))
        assertTrue(vm.renamePreview("Cold butter", key)!!.startsWith("That is unsalted butter already"))
        // Y.17: salted butter is an item of its own.
        assertTrue(vm.renameChanges(key, "Salted butter"))
    }
}
