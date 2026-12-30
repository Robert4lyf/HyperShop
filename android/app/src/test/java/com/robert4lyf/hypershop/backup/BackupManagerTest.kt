package com.robert4lyf.hypershop.backup

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.catalog.EntryEdit
import com.robert4lyf.hypershop.catalog.SaveResult
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.list.add
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The file side of a backup: written, read back, and every refusal in words. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupManagerTest {
    @Test
    fun writeThenInspectIsOk() {
        val c = TestContainer.create(key = "sk-ant-test")
        c.add("2 onions", "1 carrot")
        val m = BackupManager(c, "1.0-test")
        val file = File(c.context.cacheDir, "b-${System.nanoTime()}.json")
        val uri = Uri.fromFile(file)
        val written = runBlocking { m.writeTo(c.context, uri) }
        assertTrue(written.toString(), written.isSuccess)
        assertEquals(2, written.getOrThrow().itemsOnList)
        shadowOf(c.context.contentResolver).registerInputStreamSupplier(uri) { file.inputStream() }
        val i = runBlocking { m.inspect(c.context, uri) }
        assertTrue(i.toString(), i is Inspection.Ok)
        val ok = i as Inspection.Ok
        assertEquals("1.0-test", ok.summary.appVersion)
        assertEquals(1, ok.summary.recipes)
        // Written as an archive; its JSON is the plain backup's, readable on its own, without any resolver.
        assertTrue(BackupArchive.isArchive(file.readBytes()))
        assertTrue(m.inspectText(m.jsonOf(runBlocking { m.snapshot() })) is Inspection.Ok)
        assertEquals(Inspection.NotABackup, m.inspectText("milk, eggs"))
        assertEquals(Inspection.NotABackup, m.inspectText("""{"format":"something-else","version":1}"""))
        assertEquals(Inspection.Newer(2), m.inspectText("""{"format":"hypershop-backup","version":2}"""))
        // A header field of the wrong shape is not a backup, and not a crash.
        assertEquals(Inspection.NotABackup, m.inspectText("""{"format":{},"version":1}"""))
        assertEquals(Inspection.NotABackup, m.inspectText("""{"format":"hypershop-backup","version":[1]}"""))
        assertEquals(Inspection.NotABackup, m.inspectText("""{"format":"hypershop-backup","version":null}"""))
        assertTrue(m.inspectText("""{"format":"hypershop-backup","version":1}""") is Inspection.Broken)
        // The key never travels.
        // Every entry read inflated: the compressed bytes would hide it.
        val inflated =
            java.util.zip.ZipInputStream(file.inputStream()).use {
                    z ->
                generateSequence { z.nextEntry }.map { String(z.readBytes()) }.toList()
            }
        assertTrue(inflated.joinToString().contains("hypershop-backup"))
        assertTrue(inflated.none { it.contains("sk-ant") })
    }

    @Test
    fun whatIsWrittenCanAlwaysBeRestored() {
        val c = TestContainer.create()
        c.add("2 onions")
        runBlocking {
            c.settings.setClaudeAlways(true)
            // The second store arranged, and walked, before its aisles were ever put in order.
            c.repository.arrange(com.robert4lyf.hypershop.core.merge.ShelfOrder(mapOf("g:PRODUCE:Herbs" to 0)), storeId = 2)
            c.settings.setActiveStore(2)
            val long = "x".repeat(400)
            val saved = c.library.save(EntryEdit("", long, long, listOf(), "PRODUCE", shoppingUnit = long, packNote = long, custom = true))
            assertTrue(saved.toString(), saved is SaveResult.Saved)
            assertEquals(emptyList<String>(), BackupFileValidator.validate(c.backups.snapshot()))
        }
        val m = c.backups
        val read = m.inspectText(m.jsonOf(runBlocking { m.snapshot() }))
        assertTrue(read.toString(), read is Inspection.Ok)
        runBlocking {
            c.settings.setClaudeAlways(false)
            c.settings.setActiveStore(1)
            assertTrue(m.restore((read as Inspection.Ok).file) is RestoreOutcome.Restored)
            assertEquals(true, c.settings.claudeAlways.first())
            assertEquals(2L, c.settings.activeStore.first())
            // Arranged before it had a row of its own, as older versions let it be: it gets one, and keeps its order.
            val old = read.file.data.copy(stores = read.file.data.stores.filter { it.id == 1L })
            assertTrue(m.restore((m.inspectText(m.jsonOf(read.file.copy(data = old))) as Inspection.Ok).file) is RestoreOutcome.Restored)
            assertEquals(listOf(1L, 2L), c.repository.storeProfiles().map { it.id })
            assertEquals(listOf(2L), c.db.dao().shelfRanks().map { it.storeId }.distinct())
            // A file with no second store: the phone does not go on walking one that isn't there.
            val first = read.file.copy(data = old.copy(shelfRanks = emptyList(), storePacks = emptyList()))
            assertTrue(m.restore((m.inspectText(m.jsonOf(first)) as Inspection.Ok).file) is RestoreOutcome.Restored)
            assertEquals(1L, c.settings.activeStore.first())
        }
    }

    @Test
    fun dataThatCouldNotBeRestoredIsNotCalledBackedUp() {
        val c = TestContainer.create()
        c.add("2 onions")
        c.db.openHelper.writableDatabase.execSQL("UPDATE Meta SET nextId = 0")
        val file = File(c.context.cacheDir, "bad-${System.nanoTime()}.json")
        val written = runBlocking { c.backups.writeTo(c.context, Uri.fromFile(file)) }
        assertTrue(written.toString(), written.exceptionOrNull() is UnsoundBackup)
        assertTrue(!file.exists() || file.length() == 0L)
    }

    @Test
    fun theFirstFormatStaysReadable() {
        val c = TestContainer.create()
        // As the first version wrote it, before settings and library edits had defaults to lean on.
        val v1 =
            """{"format":"hypershop-backup","version":1,"createdAt":1760000000000,""" +
                """"data":{"listRev":1,"nextId":1,"catalogVersion":"x"}}"""
        val i = BackupManager(c).inspectText(v1)
        assertTrue(i.toString(), i is Inspection.Ok)
        // A required field missing is a broken file, not a crash.
        assertTrue(BackupManager(c).inspectText("""{"format":"hypershop-backup","version":1,"data":{}}""") is Inspection.Broken)
    }
}
