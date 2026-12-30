package com.robert4lyf.hypershop.importing

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.data.ImportJobEntity
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.recipes.NewRecipe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ImportJobsTest {
    private val soup = ImportResult("https://example.com/soup", "Soup", 2, UnitLocale.METRIC, "JSON_LD", rawLines = listOf("2 onions"))

    private suspend fun running(c: com.robert4lyf.hypershop.di.AppContainer) =
        c.db.dao().insertJob(ImportJobEntity(0, JobState.RUNNING.name, """{"url":"https://example.com/soup"}""", null, null, c.clock()))

    @Test
    fun aLateFetchResultKeepsOutOfAJobThatMovedOnToPastedLines() =
        runBlocking {
            val c = TestContainer.create()
            val id = running(c)
            // "Paste the ingredients": the job is ready for them; the worker's result, arriving later, is dropped.
            c.importJobs.cancel(id)
            assertEquals(JobState.READY, c.importJobs.get(id)!!.state)
            c.importJobs.finishRun(id, soup)
            assertNull(c.importJobs.get(id)!!.result)
            // A job still running takes the worker's result as before.
            val other = running(c)
            c.importJobs.finishRun(other, soup)
            assertEquals("Soup", c.importJobs.get(other)!!.result!!.title)
        }

    @Test
    fun aDiscardIsOffTheReadyCardUntilUndoPutsItBackAndIsDoneAtStartUpOtherwise() =
        runBlocking {
            val c = TestContainer.create()
            val id = running(c)
            c.importJobs.finish(id, soup)
            assertEquals(listOf(id), c.importJobs.ready.first().map { it.id })
            c.importJobs.discarding(id)
            assertTrue(c.importJobs.ready.first().isEmpty())
            c.importJobs.restore(id)
            assertEquals(listOf(id), c.importJobs.ready.first().map { it.id })
            // The process died with Undo showing: the next start finishes the discard.
            c.importJobs.discarding(id)
            c.importJobs.finishDiscards()
            assertEquals(JobState.DONE, c.importJobs.get(id)!!.state)
        }

    @Test
    fun anEditOrLibraryReAddLeftBehindIsClearedAtStartUpAndAnImportIsNot() =
        runBlocking {
            val c = TestContainer.create()
            val edit = c.importJobs.enqueueReady(ImportInput("", "Soup"), soup.copy(method = "EDIT", editsUse = 7))
            val again = c.importJobs.enqueueReady(ImportInput("", "Soup"), soup.copy(method = ImportResult.LIBRARY))
            val shared = c.importJobs.enqueueReady(ImportInput("", "Soup"), soup)
            assertEquals(setOf(edit, again, shared), c.importJobs.ready.first().map { it.id }.toSet())
            c.importJobs.finishThrowaways()
            assertEquals(listOf(shared), c.importJobs.ready.first().map { it.id })
            assertEquals(JobState.DONE, c.importJobs.get(edit)!!.state)
        }

    @Test
    fun aClaudeAnswerArrivingAfterCancelDoesNotBringTheImportBack() =
        runBlocking {
            val c = TestContainer.create()
            val id = running(c)
            c.importJobs.finishRun(id, soup)
            c.importJobs.discarding(id)
            // The answer to an Ask Claude still in flight when Cancel was tapped: paid for, so kept for Undo.
            c.importJobs.finish(id, soup.copy(title = "Soup, read by Claude"))
            assertEquals(JobState.DISCARDING, c.importJobs.get(id)!!.state)
            assertEquals("Soup, read by Claude", c.importJobs.get(id)!!.result!!.title)
            c.importJobs.done(id)
            c.importJobs.finish(id, soup)
            assertEquals(JobState.DONE, c.importJobs.get(id)!!.state)
            assertEquals("Soup, read by Claude", c.importJobs.get(id)!!.result!!.title)
        }

    /** As long as a line can be, in letters that are three bytes each: what a page's 300 lines can come to. */
    private val wide = "\u5b57".repeat(500)
    private val lines = (1..300).map { ParsedIngredient(raw = wide, name = wide.take(400), note = wide.take(100)) }
    private val steps = List(100) { "\u5b57".repeat(2_000) }

    private suspend fun storedBytes(
        c: com.robert4lyf.hypershop.di.AppContainer,
        id: Long,
    ) = c.db.dao().job(id)!!.resultJson!!.toByteArray().size

    /**
     * [hunt-23] Nothing bigger than Android can read back is kept with a job: only the title was capped, and a long
     * page (or a paste) made a row that could not be read, which start-up then let go, import and all. The method
     * goes first, being only for show, and the recipe is whole.
     */
    @Test
    fun aJobIsNeverKeptBiggerThanItCanBeReadBackAndTheMethodGoesFirst() =
        runBlocking {
            val c = TestContainer.create()
            val big = soup.copy(lines = lines, rawLines = List(300) { wide }, steps = steps)
            assertTrue(Json.encodeToString(ImportResult.serializer(), big).toByteArray().size > ImportJobs.MAX_STORED_BYTES)
            val id = running(c)
            c.importJobs.finish(id, big)
            assertTrue("${storedBytes(c, id)}", storedBytes(c, id) <= ImportJobs.MAX_STORED_BYTES)
            val kept = c.importJobs.get(id)!!
            assertEquals(JobState.READY, kept.state)
            assertEquals(300, kept.result!!.lines.size)
            assertEquals(300, kept.result!!.rawLines.size)
            assertTrue(kept.result!!.steps.isEmpty())
            // Start-up finds nothing to let go.
            c.importJobs.dropUnreadable()
            assertEquals(listOf(id), c.importJobs.ready.first().map { it.id })
            // One that fits is kept as it is, method and all.
            val small = soup.copy(steps = listOf("Chop the onions.", "Simmer."))
            c.importJobs.finish(id, small)
            assertEquals(small, c.importJobs.get(id)!!.result)
        }

    /** [hunt-23] Still too big without its method (the review's own copies of the lines are kept with it): lines go, from the end. */
    @Test
    fun aJobStillTooBigWithoutItsMethodLosesLinesFromTheEndWhicheverWayItIsWritten() =
        runBlocking {
            val c = TestContainer.create()
            val origins = LineIdentity.originsOf(lines)
            val big =
                soup.copy(
                    lines = lines,
                    rawLines = List(300) { wide },
                    steps = steps,
                    origins = origins,
                    corrections = lines.indices.map { LineCorrection(origins[it], lines[it]) },
                    claudeBefore = ReviewLines(lines, origins),
                )

            suspend fun check(id: Long) {
                assertTrue("${storedBytes(c, id)}", storedBytes(c, id) <= ImportJobs.MAX_STORED_BYTES)
                val kept = c.importJobs.get(id)!!.result!!
                assertTrue("${kept.lines.size}", kept.lines.size in 1..299)
                assertEquals(lines.take(kept.lines.size), kept.lines)
                assertEquals(kept.lines.size, kept.origins.size)
            }
            val finished = running(c).also { c.importJobs.finish(it, big) }
            check(finished)
            val run = running(c).also { c.importJobs.finishRun(it, big) }
            check(run)
            val ready = c.importJobs.enqueueReady(ImportInput("", "Soup"), big)
            check(ready)
            // The review's edits, kept with the job as they are made.
            val edited = c.importJobs.enqueueReady(ImportInput("", "Soup"), soup)
            c.importJobs.update(edited, big)
            check(edited)
            c.importJobs.change(edited) { big }
            check(edited)
            c.importJobs.dropUnreadable()
            assertEquals(setOf(finished, run, ready, edited), c.importJobs.ready.first().map { it.id }.toSet())
            // Something else that long: what says which import it was, and that it was too big.
            val odd = running(c).also { c.importJobs.finish(it, soup.copy(pageText = "a".repeat(2_000_000))) }
            assertTrue(storedBytes(c, odd) <= ImportJobs.MAX_STORED_BYTES)
            assertEquals("Soup" to ImportError.TOO_LARGE, c.importJobs.get(odd)!!.result!!.let { it.title to it.error })
        }

    /** [hunt-23] A recipe typed in ("Add a recipe") is cleaned and capped as a shared one is: no soft hyphen in a name, 300 lines of 500. */
    @Test
    fun aTypedRecipeIsCleanedAndCappedAsASharedOneIs() =
        runBlocking {
            val c = TestContainer.create()
            val typed = "75g but\u00ADter\n\uFEFF2\u200B onions\n" + (1..400).joinToString("\n") { "$it g ${"x".repeat(600)}" }
            val id = NewRecipe(c).manual("Stew", 4, typed)!!
            val kept = c.importJobs.get(id)!!.result!!
            assertEquals(300, kept.rawLines.size)
            assertEquals(listOf("75g butter", "2 onions"), kept.rawLines.take(2))
            assertEquals(listOf("butter", "onions"), kept.lines.take(2).map { it.name })
            assertTrue(kept.rawLines.all { it.length <= 500 })
            assertTrue(storedBytes(c, id) <= ImportJobs.MAX_STORED_BYTES)
        }
}
