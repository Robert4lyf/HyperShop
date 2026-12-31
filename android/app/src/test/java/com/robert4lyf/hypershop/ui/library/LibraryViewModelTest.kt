package com.robert4lyf.hypershop.ui.library

import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.backup.BackupFileValidator
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.list.add
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LibraryViewModelTest {
    @Test
    fun anIngredientYouAddTakesOverItemsAlreadyOnTheList() {
        val c = TestContainer.create()
        c.add("3 zorbleberries")
        val before = runBlocking { c.repository.snapshot() }.liveItems.single()
        assertTrue(before.mergeKey.startsWith("name:"))
        val vm = LibraryViewModel(c)
        val error =
            runBlocking {
                vm.save(
                    EntryForm(name = "zorbleberry", plural = "zorbleberries", aisle = AisleCode.NUTS_DRIED_FRUIT, alwaysInStock = false),
                )
            }
        assertNull(error)
        val list = runBlocking { c.repository.snapshot() }
        val item = list.itemByKey("cat:user_zorbleberry")!!
        // Re-keyed, in the aisle you chose, and redrawn (its rev moved on).
        assertEquals(AisleCode.NUTS_DRIED_FRUIT, item.aisle)
        assertTrue(item.rev > before.rev)
        assertEquals(1, list.liveItems.size)
        // And it shows in the library, marked as yours (ui is kept current while collected).
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.ui.collect {} }
        val ui = await(vm.ui) { u -> u.rows.any { it.id == "user_zorbleberry" } }
        assertTrue(ui.rows.single { it.id == "user_zorbleberry" }.custom)
        watching.cancel()
    }

    @Test
    fun useInsteadMayNotGoRoundInACircle() {
        // A backup refuses replacements that never settle, so the library must not save one.
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        runBlocking {
            assertNull(vm.save(EntryForm(name = "zorbleberry", plural = "zorbleberries", aisle = AisleCode.NUTS_DRIED_FRUIT)))
            val nuts = AisleCode.NUTS_DRIED_FRUIT
            assertNull(vm.save(EntryForm(name = "fnordberry", plural = "fnordberries", aisle = nuts, replaceWith = "zorbleberry")))
            val zorble = vm.form("user_zorbleberry")
            val error = vm.save(zorble.copy(replaceWith = "fnordberry"))
            assertTrue(error.toString(), error != null && error.contains("both ways"))
            // Three in a ring are caught too.
            assertNull(vm.save(EntryForm(name = "glorpberry", plural = "glorpberries", aisle = nuts, replaceWith = "fnordberry")))
            assertTrue(vm.save(zorble.copy(replaceWith = "glorpberry")) != null)
            // Resetting an ingredient others use instead forgets those references, so the library stays whole.
            c.library.reset("user_zorbleberry")
            assertEquals(null, c.library.edits.value.getValue("user_fnordberry").replaceWith)
        }
    }

    @Test
    fun searchKeepsWhatYouTypedAndFilters() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.ui.collect {} }
        await(vm.ui) { it.rows.size == it.total && it.total > 0 }
        vm.search("corian")
        // The field reads this back at once, before any filtering.
        assertEquals("corian", vm.query)
        Snapshot.sendApplyNotifications()
        val ui = await(vm.ui) { u -> u.rows.size < u.total }
        assertTrue(ui.rows.any { it.id == "coriander" })
        watching.cancel()
    }

    @Test
    fun aNameTakenByAnotherIngredientIsExplained() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        val error = runBlocking { vm.save(EntryForm(name = "My onion", synonyms = "onion")) }
        assertEquals("\"onion\" is already onion", error)
    }

    @Test
    fun theAisleChipsNarrowTheList() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.ui.collect {} }
        await(vm.ui) { it.loaded && it.rows.size == it.total }
        vm.filterAisle(AisleCode.PRODUCE)
        Snapshot.sendApplyNotifications()
        val ui = await(vm.ui) { u -> u.rows.size < u.total }
        assertTrue(ui.rows.all { it.aisle == AisleCode.PRODUCE })
        assertTrue(ui.rows.any { it.id == "onion" })
        watching.cancel()
    }

    @Test
    fun suggestionsAreNamesStartingWithWhatIsTyped() {
        val vm = LibraryViewModel(TestContainer.create())
        assertEquals(emptyList<String>(), vm.suggest(" "))
        val onion = vm.suggest("onio")
        assertEquals("onion", onion.first())
        assertTrue(onion.size <= 5)
        // Typed in full, nothing more to offer for that name.
        assertFalse("onion" in vm.suggest("onion"))
    }

    @Test
    fun resetCanBeUndone() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        val got = mutableListOf<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val form = runBlocking { vm.form("paprika") }
        assertNull(runBlocking { vm.save(form.copy(synonyms = "sweet paprika, paprika powder")) })
        assertTrue("paprika" in c.library.edits.value)
        vm.reset("paprika")
        await(vm.ui) { "paprika" !in c.library.edits.value && got.size == 2 }
        assertEquals("Reset paprika", got[1].text)
        runBlocking { got[1].undo!!.invoke() }
        assertEquals(listOf("sweet paprika", "paprika powder"), c.library.edits.value["paprika"]?.synonyms)
        watching.cancel()
    }

    /**
     * [hunt-23] Deleting an ingredient of yours makes the others forget it: one that was always used instead of
     * another, or swapped for. Undo brought the ingredient back and left them forgetting.
     */
    @Test
    fun undoOfADeleteBringsBackWhatTheOthersSaidOfIt() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        val got = mutableListOf<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val nuts = AisleCode.NUTS_DRIED_FRUIT
        runBlocking {
            assertNull(vm.save(EntryForm(name = "zorbleberry", plural = "zorbleberries", aisle = nuts)))
            assertNull(vm.save(EntryForm(name = "fnordberry", plural = "fnordberries", aisle = nuts, replaceWith = "zorbleberry")))
            assertNull(vm.save(vm.form("paprika").copy(swaps = "zorbleberry, onion")))
        }
        assertEquals(listOf("user_zorbleberry", "onion"), c.library.edits.value.getValue("paprika").swaps)
        vm.reset("user_zorbleberry")
        await(vm.ui) { got.any { it.text == "Deleted zorbleberry" } }
        assertNull(c.library.edits.value.getValue("user_fnordberry").replaceWith)
        assertEquals(listOf("onion"), c.library.edits.value.getValue("paprika").swaps)

        runBlocking { got.last().undo!!.invoke() }
        assertTrue("user_zorbleberry" in c.library.edits.value)
        assertEquals("user_zorbleberry", c.library.edits.value.getValue("user_fnordberry").replaceWith)
        assertEquals(listOf("user_zorbleberry", "onion"), c.library.edits.value.getValue("paprika").swaps)
        assertEquals("user_zorbleberry", c.catalog.byId.getValue("user_fnordberry").replaceWith)
        // And the library is one a backup takes.
        assertEquals(emptyList<String>(), BackupFileValidator.validate(runBlocking { c.backups.snapshot() }))
        watching.cancel()
    }

    /** [hunt-23] 0.0004 g is no weight: kept as 0, the list divided by it every time it was drawn. */
    @Test
    fun aCupWeightThatRoundsToNothingIsRefused() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        runBlocking {
            val form = vm.form("flour")
            for (bad in listOf("0.0004", "0", "-3", "NaN", "2001")) {
                assertEquals(bad, "Grams per cup must be a number up to 2000", vm.save(form.copy(gramsPerCup = bad)))
            }
            assertNull(vm.save(form.copy(gramsPerCup = "0.001")))
            assertNull(vm.save(form.copy(gramsPerCup = "125,5")))
        }
        assertTrue(c.catalog.entries.none { it.gramsPerCup != null && it.gramsPerCup!! <= Rational.ZERO })
    }

    @Test
    fun alwaysInStockFollowsTheSwitch() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        val form = runBlocking { vm.form("paprika") }
        runBlocking { vm.save(form.copy(alwaysInStock = true)) }
        assertTrue("cat:paprika" in runBlocking { c.repository.staples() })
    }

    @Test
    fun aPackNoteInAnotherContainerChangesWhatItIsSoldIn() {
        val c = TestContainer.create()
        val vm = LibraryViewModel(c)
        runBlocking {
            assertNull(vm.save(vm.form("harissa").copy(packNote = "90 g tube")))
            assertEquals("tube", c.catalog.byId.getValue("harissa").shoppingUnit)
            // Another change leaves it alone.
            assertNull(vm.save(vm.form("harissa").copy(group = "Pastes")))
            assertEquals("tube", c.catalog.byId.getValue("harissa").shoppingUnit)
        }
    }
}
