package com.robert4lyf.hypershop.catalog

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.parse.QuantityInput
import com.robert4lyf.hypershop.data.PendingLibraryEditEntity
import com.robert4lyf.hypershop.di.Startup
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.awaitTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LibraryOutboxTest {
    @Test
    fun aFailedLibraryWriteKeepsTheOriginalAndTheCommittedEditForRetry() =
        runBlocking {
            val c = TestContainer.create()
            val quantity = QuantityInput.parse("2")!!
            val id = c.repository.manualAdd("retry test ingredient", quantity, null)
            val item = c.repository.snapshot().items.getValue(id)
            val edit = EntryEdit("user_retry", "retry test ingredient", "retry test ingredients", aisle = item.aisle.name, custom = true)
            assertTrue(c.library.save(edit) is SaveResult.Saved)
            val file = File(c.context.filesDir, "library/edits.json")
            val original = file.readText()
            val pending = PendingLibraryEditEntity("failed-save", Json.encodeToString(EntryEdit.serializer(), edit.copy(group = "Usual")))
            c.repository.editItem(id, item.rev, null, quantity, null, false, pending)
            // A directory at the temporary-file path deterministically refuses the write, even as root.
            val obstruction = File(file.parentFile, file.name + ".tmp")
            assertTrue(obstruction.mkdir())
            try {
                var failed = false
                try {
                    c.flushLibraryEdits()
                } catch (_: IOException) {
                    failed = true
                }
                assertTrue(failed)
                assertEquals(original, file.readText())
                assertEquals(null, c.catalog.lookup(edit.name)?.group)
                assertEquals(listOf(pending), c.repository.pendingLibraryEdits())
                assertEquals(quantity, c.repository.snapshot().total(id))
            } finally {
                assertTrue(obstruction.delete())
            }
            c.flushLibraryEdits()
            assertTrue(c.repository.pendingLibraryEdits().isEmpty())
            assertEquals("Usual", c.catalog.lookup(edit.name)?.group)
            assertEquals(quantity, c.repository.snapshot().total(id))
        }

    @Test
    fun anEditThatCanNeverBeSavedIsDroppedAndSaidNotAWallAtEveryStart() =
        runBlocking {
            val c = TestContainer.create(ready = false)
            val quantity = QuantityInput.parse("2")!!
            val id = c.repository.manualAdd("zorblax", quantity, null)
            val rev = c.repository.snapshot().items.getValue(id).rev
            // Named between the edit's commit and the start that replays it (or by a restore).
            assertTrue(c.library.save(EntryEdit("", "zorblax", "zorblaxes", aisle = "PRODUCE", custom = true)) is SaveResult.Saved)
            val taken = EntryEdit("user_item_1", "zorblax", "zorblaxes", aisle = "PRODUCE", group = "Usual", custom = true)
            c.repository.editItem(
                id,
                rev,
                null,
                quantity,
                null,
                false,
                PendingLibraryEditEntity("taken", Json.encodeToString(EntryEdit.serializer(), taken)),
            )
            val again = c.repository.snapshot().items.getValue(id).rev
            c.repository.editItem(id, again, null, quantity, null, false, PendingLibraryEditEntity("unreadable", "{ half"))
            c.startUp()
            awaitTrue { c.startup.value == Startup.Ready }
            assertTrue(c.repository.pendingLibraryEdits().isEmpty())
            assertEquals(quantity, c.repository.snapshot().total(id))
            assertTrue(c.notice.value.orEmpty(), "zorblax" in c.notice.value.orEmpty())
        }

    @Test
    fun aWordThatHasBecomeYourOwnIngredientIsNoReasonToRefuseACategory() =
        runBlocking {
            val c = TestContainer.create()
            // "zucchini" is another word for courgette in the catalogue; made an ingredient of its own since.
            assertTrue(c.library.save(EntryEdit("", "zorblax", "zorblaxes", aisle = "PRODUCE", custom = true)) is SaveResult.Saved)
            val courgette = c.catalog.byId.getValue("courgette")
            val edit =
                EntryEdit(
                    courgette.id,
                    courgette.name,
                    courgette.plural,
                    courgette.synonyms + "zorblax",
                    aisle = courgette.aisle.name,
                    group = "Usual",
                )
            assertTrue(c.library.save(edit) is SaveResult.Taken)
            assertTrue(c.library.save(edit, typed = false) is SaveResult.Saved)
            assertEquals("Usual", c.catalog.byId.getValue("courgette").group)
            assertEquals("zorblax", c.catalog.lookup("zorblax")?.name)
        }

    @Test
    fun aCommittedPreferenceCanBeReplayedIdempotentlyBeforeSuccess() =
        runBlocking {
            val c = TestContainer.create()
            val quantity = QuantityInput.parse("2")!!
            val id = c.repository.manualAdd("test ingredient", quantity, null)
            val item = c.repository.snapshot().items.getValue(id)
            val edit =
                EntryEdit(
                    "user_outbox",
                    "test ingredient",
                    "test ingredients",
                    aisle = item.aisle.name,
                    group = "Usual",
                    custom = true,
                )
            val pending = PendingLibraryEditEntity("interrupted-save", Json.encodeToString(EntryEdit.serializer(), edit))
            c.repository.editItem(
                id, item.rev, null, quantity, null, false, pending,
                packChanged = true, pack = QuantityInput.parse("400 g"), storeId = 1,
            )
            // This is the interrupted boundary: DB committed, library file not yet written.
            assertEquals(listOf(pending), c.repository.pendingLibraryEdits())
            c.flushLibraryEdits()
            c.flushLibraryEdits()
            assertTrue(c.repository.pendingLibraryEdits().isEmpty())
            assertEquals("Usual", c.catalog.lookup("test ingredient")?.group)
            val after = c.repository.snapshot()
            assertEquals(quantity, after.total(id))
            assertEquals(QuantityInput.parse("400 g"), c.repository.packPreference(1, after.items.getValue(id).mergeKey))
        }
}
