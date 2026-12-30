package com.robert4lyf.hypershop.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.claude.ClaudeModel
import com.robert4lyf.hypershop.data.ClaudeUsageEntity
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.list.add
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What Claude has cost, across a restore: the spending limits count from it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UsageRestoreTest {
    @Test
    fun spendingOutlivesARestore() =
        runBlocking {
            val c = TestContainer.create()
            c.add("2 onions")
            val m = BackupManager(c, "t")
            val day = c.today().toString()
            c.repository.recordUsage(day, ClaudeModel.HAIKU.id, 10, 10, 0, 0)
            val backup = m.jsonOf(m.snapshot())
            repeat(50) { c.repository.recordUsage(day, ClaudeModel.OPUS.id, 2_000, 4_000, 0, 0) }
            val was = c.usageHistory().toSet()
            assertTrue(m.restore((m.inspectText(backup) as Inspection.Ok).file) is RestoreOutcome.Restored)
            assertEquals(was, c.usageHistory().toSet())
            // A new phone: the file's own history, as today.
            val other = TestContainer.create()
            assertTrue(BackupManager(other, "t").restore((m.inspectText(backup) as Inspection.Ok).file) is RestoreOutcome.Restored)
            assertEquals(1, other.usageHistory().sumOf { it.calls })
        }

    @Test
    fun aDateThatIsNoneIsRefused() {
        val c = TestContainer.create()
        c.add("2 onions")
        val m = BackupManager(c, "t")
        val f = runBlocking { m.snapshot() }
        val bad = f.copy(data = f.data.copy(usage = listOf(ClaudeUsageEntity("2026-13-40", "claude-haiku-5-5", 1, 1, 0, 0, 1))))
        assertTrue(m.inspectText(m.jsonOf(bad)) is Inspection.Broken)
    }

    @Test
    fun aPhoneThatAlreadyHasOneCarriesOn() =
        runBlocking {
            val c = TestContainer.create()
            c.repository.recordUsage("2026-13-40", ClaudeModel.HAIKU.id, 1, 1, 0, 0)
            assertEquals(0, c.usageHistory().size)
        }

    /** Restored by an older version, which took it: it must stop neither a backup nor a restore now. */
    @Test
    fun aPhoneThatAlreadyHasOneStillBacksUpAndRestores() =
        runBlocking {
            val c = TestContainer.create()
            c.add("2 onions")
            val m = BackupManager(c, "t")
            val clean = m.snapshot()
            c.repository.recordUsage("2026-13-40", ClaudeModel.HAIKU.id, 1, 1, 0, 0)
            assertEquals(emptyList<String>(), BackupFileValidator.validate(m.snapshot()))
            assertTrue(m.restore(clean) is RestoreOutcome.Restored)
        }
}
