package com.robert4lyf.hypershop.backup

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.catalog.EntryEdit
import com.robert4lyf.hypershop.catalog.SaveResult
import com.robert4lyf.hypershop.core.merge.UnitsSetting
import com.robert4lyf.hypershop.data.DeletedItemEntity
import com.robert4lyf.hypershop.data.ItemAliasEntity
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

    /**
     * [hunt-23] Files older versions wrote, with what they held then: a list "by type" (a view since removed), an
     * alias and a "deleted" row whose items had gone for good, and a page's title as long as the page gave it. Each is
     * read as today's app would have written it, and restores; none makes the file "damaged".
     */
    @Test
    fun whatOlderVersionsWroteIsMendedNotRefused() {
        val c = TestContainer.create()
        c.add("2 onions")
        val m = c.backups
        val now = runBlocking { m.snapshot() }

        val byType = m.inspectText(m.jsonOf(now.copy(settings = now.settings.copy(listView = "TYPE"))))
        assertTrue(byType.toString(), byType is Inspection.Ok)
        assertEquals("STORE", (byType as Inspection.Ok).file.settings.listView)
        // Only a view the app once had: any other word there is not a backup of ours.
        assertTrue(m.inspectText(m.jsonOf(now.copy(settings = now.settings.copy(listView = "GRID")))) is Inspection.Broken)

        val item = now.data.items.first().id
        val recipe = now.data.recipes.first()
        val old =
            now.copy(
                data =
                    now.data.copy(
                        // 900 and 901 went for good at a purge; the alias and the row that say so stayed behind.
                        aliases = listOf(ItemAliasEntity(900, 901), ItemAliasEntity(902, item)),
                        deleted = listOf(DeletedItemEntity(900, 5)),
                        recipes = listOf(recipe.copy(title = "T".repeat(5_000))) + now.data.recipes.drop(1),
                    ),
            )
        assertTrue("as written, it is refused", BackupFileValidator.validate(old).isNotEmpty())
        val read = m.inspectText(m.jsonOf(old))
        assertTrue(read.toString(), read is Inspection.Ok)
        val mended = (read as Inspection.Ok).file.data
        assertEquals(listOf(ItemAliasEntity(902, item)), mended.aliases)
        assertEquals(emptyList<DeletedItemEntity>(), mended.deleted)
        assertEquals(2_000, mended.recipes.first().title!!.length)
        runBlocking {
            assertTrue(m.restore(read.file) is RestoreOutcome.Restored)
            assertEquals(2_000, c.db.dao().allRecipes().first { it.id == recipe.id }.title!!.length)
        }
    }

    /** [hunt-23] "3 recipes" before a restore is the recipes in Recipes, not every copy Edit and Add again made of them. */
    @Test
    fun theSummaryCountsSavedRecipesNotTheirCopies() {
        val c = TestContainer.create()
        c.add("2 onions")
        val m = c.backups
        val one = runBlocking { m.snapshot() }
        val r = one.data.recipes.single { it.lastAddedAt != null }
        val key = r.libraryKey ?: r.url ?: "r:${r.id}"
        assertEquals(1, m.summary(one).recipes)
        val copies =
            listOf(
                r,
                // Added again, and edited: two more copies of the same recipe.
                r.copy(id = r.id + 1, libraryKey = key),
                r.copy(id = r.id + 2, libraryKey = key),
                // Another recipe, and a copy of a third that was never saved.
                r.copy(id = r.id + 3, libraryKey = "r:another"),
                r.copy(id = r.id + 4, libraryKey = "r:unsaved", lastAddedAt = null),
            )
        assertEquals(2, m.summary(one.copy(data = one.data.copy(recipes = copies))).recipes)
        // The real thing: "Add to list" again stores its own copy.
        runBlocking { c.repository.addSavedRecipe(r.id) }
        assertEquals(1, m.summary(runBlocking { m.snapshot() }).recipes)
    }

    /**
     * [hunt-23] A restore puts the settings in after the list. The watch and the widget draw the list again when its
     * revision moves, so it must move once the units and the store are the file's: or they keep the old ones' list.
     */
    @Test
    fun aRestoreMovesTheListAgainOnceTheSettingsAreIn() {
        val c = TestContainer.create()
        c.add("450 g flour")
        val m = c.backups
        runBlocking {
            c.settings.setUnits(UnitsSetting.IMPERIAL)
            val file = m.snapshot()
            c.settings.setUnits(UnitsSetting.METRIC)
            var listRev = -1L
            var itemRev = -1L
            // Just after the settings stage: the units are the file's from here on.
            m.beforeStage = {
                if (it == BackupManager.Stage.LIBRARY) {
                    assertEquals(UnitsSetting.IMPERIAL, c.settings.units.first())
                    listRev = c.repository.epochAndRev().second
                    itemRev = c.repository.snapshot().liveItems.single().rev
                }
            }
            assertTrue(m.restore(file) is RestoreOutcome.Restored)
            assertTrue("the list's revision moved after the units did", c.repository.epochAndRev().second > listRev)
            assertTrue("and the row's, whose amount reads differently", c.repository.snapshot().liveItems.single().rev > itemRev)
        }
    }
}
