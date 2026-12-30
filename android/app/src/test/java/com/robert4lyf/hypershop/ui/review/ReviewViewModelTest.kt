package com.robert4lyf.hypershop.ui.review

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.Meaning
import com.robert4lyf.hypershop.data.ImportJobEntity
import com.robert4lyf.hypershop.importing.ImportError
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.importing.JobState
import com.robert4lyf.hypershop.importing.PhotoStore
import com.robert4lyf.hypershop.testutil.CHILLI
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.common.UiMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReviewViewModelTest {
    private fun ready(vm: ReviewViewModel) = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui

    @Test
    fun aRowChangeDuringAddCannotUndoIt() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "1 carrot") })
        val key = ready(vm).aisles.flatMap { it.second }.first().key
        vm.confirm()
        vm.setInStock(key, true)
        vm.setServings(8)
        await(vm.state) { it is ReviewState.Added }
        Thread.sleep(200)
        // The queued row changes found the screen finished and did nothing.
        assertTrue(vm.state.value is ReviewState.Added)
        assertEquals(1, runBlocking { c.repository.usesOnList() }.size)
    }

    @Test
    fun aReviewLeftOpenAcrossARestoreClosesAndTouchesNothing() {
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions", "1 carrot", url = "https://example.com/soup", title = "Soup") }
        val saved = ReviewViewModel(c, job)
        ready(saved)
        saved.saveForLater()
        await(saved.state) { it is ReviewState.Added }
        val file = runBlocking { c.backups.snapshot() }
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("1 onion") })
        ready(vm)
        runBlocking { c.backups.restore(file) }
        vm.confirm()
        await(vm.state) { it == ReviewState.Gone }
        assertEquals(listOf("Soup"), runBlocking { c.repository.observeLibrary().first() }.map { it.title })
        assertTrue(runBlocking { c.repository.snapshot() }.liveItems.isEmpty())
    }

    @Test
    fun saveForLaterKeepsTheRecipeWithoutPlanningOrAddingIt() {
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions", "1 carrot", url = "https://example.com/soup", title = "Soup") }
        val vm = ReviewViewModel(c, job)
        ready(vm)
        vm.saveForLater()
        val added = await(vm.state) { it is ReviewState.Added } as ReviewState.Added
        assertEquals("Soup", added.savedForLater)
        // X.11: in your recipes, and nothing else: no meal planned, nothing on the shopping list.
        assertEquals(listOf("Soup"), runBlocking { c.repository.observeLibrary().first() }.map { it.title })
        assertTrue(runBlocking { c.planner.week(c.planner.currentWeek()) }.isEmpty())
        assertTrue(runBlocking { c.repository.snapshot() }.liveItems.isEmpty())
        assertEquals(JobState.DONE, runBlocking { c.importJobs.get(job) }?.state)
    }

    @Test
    fun rowsAreGroupedByAisleWithStaplesPreTickedAndGarnishOptional() {
        val c = TestContainer.create()
        val id = runBlocking { c.readyJob(*CHILLI) }
        val vm = ReviewViewModel(c, id)
        val ui = ready(vm)
        assertEquals("Weeknight chilli", ui.title)
        assertEquals(4, ui.servings)
        assertEquals(AisleCode.PRODUCE, ui.aisles.first().first)
        val all = ui.aisles.flatMap { it.second }
        assertTrue(all.first { it.key == "cat:salt" }.inStock)
        assertTrue(all.first { it.key == "cat:olive_oil" }.inStock)
        // X.3: a garnish is added like anything else, and said to be optional.
        assertFalse("garnish not pre-ticked", all.first { it.key == "cat:sour_cream" }.inStock)
        assertTrue(all.first { it.key == "cat:sour_cream" }.optional)
        assertFalse(all.first { it.key == "cat:onion" }.inStock)
        assertEquals(all.count { !it.inStock }, ui.addCount)
        assertEquals("2", all.first { it.key == "cat:onion" }.quantity)
        assertEquals(Badge.RULES, ui.badge)
    }

    @Test
    fun inStockToggleConfirmAndUndo() {
        val c = TestContainer.create()
        val id = runBlocking { c.readyJob(*CHILLI) }
        val vm = ReviewViewModel(c, id)
        ready(vm)
        vm.setInStock("cat:onion", true)
        val onionInStock = { s: ReviewState -> s is ReviewState.Ready && s.ui.row("cat:onion").inStock }
        val ui = await(vm.state, ok = onionInStock) as ReviewState.Ready
        vm.confirm()
        val added = await(vm.state) { it is ReviewState.Added } as ReviewState.Added
        assertEquals(ui.ui.addCount, added.count)
        val list = runBlocking { c.repository.snapshot() }
        assertEquals(null, list.itemByKey("cat:onion"))
        assertTrue(list.itemByKey("cat:beef_mince") != null)
        runBlocking { c.repository.undoImport(added.useId) }
        assertTrue(runBlocking { c.repository.snapshot() }.liveItems.isEmpty())
    }

    @Test
    fun aRevChangeRecomputesWithANotice() {
        val c = TestContainer.create()
        val first = runBlocking { c.readyJob("1 onion") }
        val vm1 = ReviewViewModel(c, first)
        ready(vm1)
        val second = runBlocking { c.readyJob("2 onions") }
        val vm2 = ReviewViewModel(c, second)
        ready(vm2)
        vm1.confirm()
        await(vm1.state) { it is ReviewState.Added }
        vm2.confirm()
        val ui = (await(vm2.state) { it is ReviewState.Ready && it.ui.notice != null } as ReviewState.Ready).ui
        assertEquals("Shopping list changed — review updated", ui.notice)
        vm2.confirm()
        await(vm2.state) { it is ReviewState.Added }
    }

    @Test
    fun servingsRescale() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", servings = 4) })
        ready(vm)
        vm.setServings(8)
        val ui = (await(vm.state) { it is ReviewState.Ready && it.ui.servings == 8 } as ReviewState.Ready).ui
        assertEquals("4", ui.aisles.flatMap { it.second }.single().quantity)
    }

    @Test
    fun servingsTypedWhereTheRecipeGivesNoneAreKeptWithIt() {
        // A photo of a cookbook page: "Serves ?" took a number, scaled nothing by it, and dropped it on saving.
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", servings = null) })
        assertNull(ready(vm).servings)
        vm.setServings(1)
        vm.setServings(4)
        val ui = (await(vm.state) { it is ReviewState.Ready && it.ui.servings == 4 } as ReviewState.Ready).ui
        // On the way to four nothing was scaled: it is what the recipe serves, not how many to shop for.
        assertEquals("2", ui.aisles.flatMap { it.second }.single().quantity)
        assertNull(ui.originalServings)
        vm.confirm()
        await(vm.state) { it is ReviewState.Added }
        assertEquals(4, runBlocking { c.repository.observeLibrary().first() }.single().servings)
        assertEquals(4, runBlocking { c.repository.usesOnList() }.single().servings)
        assertEquals(4, runBlocking { c.planner.week(c.planner.currentWeek()) }.single().servings)
    }

    @Test
    fun claudePendingIsParsedInTheForeground() {
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(MockResponse().setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()))
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val job = runBlocking { c.readyJob("200g golden caster sugar", claudePending = true) }
            // UX review 1: the rules' reading shows at once, Claude's is laid over when it lands.
            val vm = ReviewViewModel(c, job)
            assertTrue(ready(vm).badge != Badge.CLAUDE || claude.requestCount == 1)
            val ui = (await(vm.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE && !it.ui.busy } as ReviewState.Ready).ui
            assertEquals(Badge.CLAUDE, ui.badge)
            assertEquals(1, claude.requestCount)
            // Left with Back and opened again from the card: Claude's parse was kept, not paid for twice.
            assertEquals(Badge.CLAUDE, ready(ReviewViewModel(c, job)).badge)
            assertEquals(1, claude.requestCount)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun aMeaningFlagSaysWhyKeepsTheSourceAndAnAmountCorrectionSettlesItByOccurrence() {
        val c = TestContainer.create()
        val job =
            runBlocking {
                c.readyJob("1 large egg plus 1 egg yolk", "2 heaped tablespoons peanut butter", "2 heaped tablespoons peanut butter")
            }
        val vm = ReviewViewModel(c, job)
        val rows = ready(vm).aisles.flatMap { it.second }
        val egg = rows.first { it.name.contains("egg") }
        assertTrue(egg.check)
        assertEquals(Meaning.PART, egg.checkReason)
        assertEquals("1 large egg plus 1 egg yolk", egg.raw)
        assertEquals("2", egg.quantity)
        assertTrue(ReviewViewModel.plainReason(Meaning.PART).contains("yolk"))
        assertTrue(ReviewViewModel.plainReason(Meaning.HEAPED).contains("level amount"))
        val pb = rows.first { it.name.contains("peanut") }
        assertEquals(Meaning.HEAPED, pb.checkReason)
        // The same line written twice: correcting the first occurrence leaves the second asking.
        val lines = vm.sheet(pb.key)!!.lines
        assertEquals(2, lines.size)
        assertTrue(lines.all { it.checkReason == Meaning.HEAPED })
        val before = vm.state.value
        assertTrue(vm.setAmount(lines.first().id, "3 tbsp"))
        // A new state is published only once the edit has been kept with the job.
        await(vm.state) { s -> s !== before && s is ReviewState.Ready && vm.sheet(pb.key)?.lines?.count { it.checkReason == null } == 1 }
        val after = vm.sheet(pb.key)!!.lines
        assertEquals(listOf(null, Meaning.HEAPED), after.map { it.checkReason })
        // Kept with the job: opened again, the correction and the remaining flag are as they were.
        val again = ReviewViewModel(c, job)
        ready(again)
        assertEquals(listOf(null, Meaning.HEAPED), again.sheet(pb.key)!!.lines.map { it.checkReason })
        assertEquals("2 heaped tablespoons peanut butter", again.sheet(pb.key)!!.lines.first().raw)
    }

    @Test
    fun correctionsStandOverAskClaude() {
        val claude = MockWebServer().apply { start() }
        try {
            val fixture = File("../../testdata/claude/synthetic-ok-cake.json").readText()
            claude.enqueue(MockResponse().setBody(fixture))
            claude.enqueue(MockResponse().setBody(fixture))
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            // Read by the rules first; the line Claude answers with is the fixture's.
            val vm = ReviewViewModel(c, runBlocking { c.readyJob("200g golden caster sugar") })
            val key = ready(vm).aisles.flatMap { it.second }.single().key
            // A rename for this recipe: Claude's answer (caster sugar) must not undo it.
            vm.rename(key, "golden sugar")
            await(vm.state) { it is ReviewState.Ready && it.ui.aisles.flatMap { it.second }.single().key == "name:golden sugar" }
            vm.retryWithClaude()
            var ui = (await(vm.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE } as ReviewState.Ready).ui
            assertEquals(1, claude.requestCount)
            assertEquals("name:golden sugar", ui.aisles.flatMap { it.second }.single().key)
            // An edited amount, matched by place when the line count is the same.
            assertTrue(vm.setAmount(vm.sheet("name:golden sugar")!!.lines.single().id, "300 g"))
            await(vm.state) { it is ReviewState.Ready && it.ui.aisles.flatMap { it.second }.single().quantity == "300g" }
            vm.retryWithClaude()
            awaitTrue { claude.requestCount == 2 }
            ui = (await(vm.state) { it is ReviewState.Ready && !it.ui.busy && it.ui.badge == Badge.CLAUDE } as ReviewState.Ready).ui
            assertEquals("300g", ui.aisles.flatMap { it.second }.single().quantity)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun aPhotoIsReadByClaudeOnTheReviewScreen() {
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(MockResponse().setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()))
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3))
            val result = ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo.path)
            val job = runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) }
            val ui = ready(ReviewViewModel(c, job))
            assertEquals(Badge.CLAUDE, ui.badge)
            assertTrue(ui.aisles.isNotEmpty())
            val body = claude.takeRequest().body.readUtf8()
            assertTrue(body.contains("\"type\":\"image\""))
            assertTrue(body.contains("\"data\":\"AQID\""))
            // Read once: the photo is gone and the lines are kept as text.
            assertFalse(photo.exists())
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun aPhotoOpenedJustBeforeItsReviewIsInFrontWaitsForIt() {
        // From the phone: a cookbook photo said "No ingredient list found on that page". The screen can open a moment
        // before it counts as in front, and a photo, with nothing to show until Claude reads it, failed at once.
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(MockResponse().setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()))
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3))
            val result = ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo.path)
            val job = runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) }
            val vm = ReviewViewModel(c, job)
            val waiting = await(vm.state) { it is ReviewState.Failed || it == ReviewState.Loading(ReviewViewModel.STAGE_CLAUDE) }
            assertFalse(waiting.toString(), waiting is ReviewState.Failed)
            assertEquals(0, claude.requestCount)
            c.reviewGate.acquire()
            assertEquals(Badge.CLAUDE, ready(vm).badge)
            assertEquals(1, claude.requestCount)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun aPhotoClaudeCouldNotReadSaysWhyAndTryAgainAsksAgain() {
        val claude = MockWebServer().apply { start() }
        try {
            val refusal = """{"type":"error","error":{"type":"invalid_request_error","message":"x"}}"""
            claude.enqueue(MockResponse().setResponseCode(400).setBody(refusal))
            claude.enqueue(MockResponse().setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()))
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3))
            val result = ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo.path)
            val job = runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) }
            val vm = ReviewViewModel(c, job)
            val failed = await(vm.state) { it is ReviewState.Failed } as ReviewState.Failed
            assertTrue(failed.photo)
            assertEquals("Couldn't read the photo: Claude turned the request down.", failedText(failed))
            // Kept for Try again, which asks Claude again with the same photo.
            assertTrue(photo.exists())
            vm.retryPhoto()
            assertEquals(Badge.CLAUDE, ready(vm).badge)
            assertEquals(2, claude.requestCount)
            assertFalse(photo.exists())
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun aPhotoWithNoIngredientListSaysPhotoNotPage() =
        assertEquals(
            "No ingredient list found in that photo.",
            failedText(ReviewState.Failed(ImportError.NO_RECIPE, emptyList(), photo = true)),
        )

    @Test
    fun aPhotoWithoutAKeyAsksForOne() {
        val c = TestContainer.create()
        c.reviewGate.acquire()
        val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3))
        val result = ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo.path)
        val job = runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) }
        val vm = ReviewViewModel(c, job)
        val failed = await(vm.state) { it is ReviewState.Failed } as ReviewState.Failed
        assertEquals(ImportError.PHOTO_NEEDS_KEY, failed.error)
    }

    @Test
    fun cancelDiscardsTheRecipeAndTheJobOnlyOnceUndoHasPassed() {
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions", url = "https://example.com/chilli") }
        val vm = ReviewViewModel(c, job)
        ready(vm)
        vm.cancel()
        await(vm.state) { it == ReviewState.Cancelled }
        assertTrue(runBlocking { c.db.dao().recipesByUrl("https://example.com/chilli") }.isEmpty())
        // Off the ready card while Undo shows, but not yet done: Undo puts it back.
        assertEquals(JobState.DISCARDING, runBlocking { c.importJobs.get(job) }!!.state)
        runBlocking { c.importJobs.restore(job) }
        assertEquals(JobState.READY, runBlocking { c.importJobs.get(job) }!!.state)
        // The timer of the undone discard finds the job back and leaves it alone.
        runBlocking { vm.discardForGood() }
        assertEquals(JobState.READY, runBlocking { c.importJobs.get(job) }!!.state)
        runBlocking { c.importJobs.discarding(job) }
        runBlocking { vm.discardForGood() }
        assertEquals(JobState.DONE, runBlocking { c.importJobs.get(job) }!!.state)
    }

    @Test
    fun aReviewReopenedMidCallJoinsTheClaudeCallRatherThanPayingTwice() {
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(
                MockResponse()
                    .setHeadersDelay(700, TimeUnit.MILLISECONDS)
                    .setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()),
            )
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val job = runBlocking { c.readyJob("200g golden caster sugar", claudePending = true) }
            val first = ReviewViewModel(c, job)
            await(first.state) { it is ReviewState.Ready && it.ui.retrying }
            // Back and straight in again while Claude is still answering.
            val second = ReviewViewModel(c, job)
            await(first.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE }
            await(second.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE }
            assertEquals(1, claude.requestCount)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun stopWhileRetryingClearsTheSpinner() {
        val claude = MockWebServer().apply { start() }
        try {
            // Long enough that the call is still in flight when Stop is tapped; short enough that the server's
            // shutdown, which waits for the held reply, finishes within its own few seconds (on CI it did not at 5 s).
            claude.enqueue(
                MockResponse()
                    .setHeadersDelay(2, TimeUnit.SECONDS)
                    .setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()),
            )
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val job = runBlocking { c.readyJob("200g golden caster sugar", claudePending = true) }
            // Already tried once in the worker: opening doesn't ask again, "Retry with Claude" does.
            runBlocking { c.importJobs.update(job, c.importJobs.get(job)!!.result!!.copy(claudeTried = true)) }
            val vm = ReviewViewModel(c, job)
            ready(vm)
            vm.retryWithClaude()
            await(vm.state) { it is ReviewState.Ready && it.ui.retrying }
            vm.stopRetry()
            val ui = (await(vm.state) { it is ReviewState.Ready && !it.ui.retrying } as ReviewState.Ready).ui
            assertFalse(ui.busy)
            // Not in flight any more: read offline, with "Ask Claude" one tap away (UX review 5).
            assertEquals(Badge.RULES, ui.badge)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun theReviewAnswersTapsWhileClaudeIsStillReading() {
        // Review 2026-11-23, A: the Claude call held the review's lock, so servings (and every row) waited unseen
        // until it answered.
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(
                MockResponse()
                    .setHeadersDelay(2, TimeUnit.SECONDS)
                    .setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()),
            )
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val job = runBlocking { c.readyJob("200g golden caster sugar", claudePending = true) }
            runBlocking { c.importJobs.update(job, c.importJobs.get(job)!!.result!!.copy(claudeTried = true)) }
            val vm = ReviewViewModel(c, job)
            ready(vm)
            vm.retryWithClaude()
            await(vm.state) { it is ReviewState.Ready && it.ui.retrying }
            vm.setServings(7)
            // Shown while the call is still in flight, and still there once Claude has answered.
            val during = (await(vm.state) { it is ReviewState.Ready && it.ui.servings == 7 } as ReviewState.Ready).ui
            assertTrue(during.retrying)
            val after = (await(vm.state) { it is ReviewState.Ready && !it.ui.retrying } as ReviewState.Ready).ui
            assertEquals(7, after.servings)
            assertEquals(Badge.CLAUDE, after.badge)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun aPageThatArrivedInTheBackgroundIsReadByClaudeOnceTheReviewIsInFront() {
        // Review 2026-11-23, F: with the review not in front when the page arrived, Claude was never asked, and no
        // button offered it.
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(MockResponse().setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()))
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            val job = runBlocking { c.readyJob("200g golden caster sugar", claudePending = true) }
            val vm = ReviewViewModel(c, job)
            assertEquals(Badge.RULES, ready(vm).badge)
            assertEquals(0, claude.requestCount)
            c.reviewGate.acquire()
            val ui = (await(vm.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE } as ReviewState.Ready).ui
            assertFalse(ui.retrying)
            assertEquals(1, claude.requestCount)
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun anAnswerThatLandsAfterStopIsLaidOverAndNotPaidForAgain() {
        val claude = MockWebServer().apply { start() }
        try {
            claude.enqueue(
                MockResponse()
                    .setHeadersDelay(2, TimeUnit.SECONDS)
                    .setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText()),
            )
            val c = TestContainer.create(claude = claude, key = "sk-ant-test")
            c.reviewGate.acquire()
            val job = runBlocking { c.readyJob("200g golden caster sugar", claudePending = true) }
            runBlocking { c.importJobs.update(job, c.importJobs.get(job)!!.result!!.copy(claudeTried = true)) }
            val vm = ReviewViewModel(c, job)
            ready(vm)
            vm.retryWithClaude()
            await(vm.state) { it is ReviewState.Ready && it.ui.retrying }
            vm.stopRetry()
            await(vm.state) { it is ReviewState.Ready && !it.ui.retrying }
            // Review B.10: the answer, billed anyway, is laid over when it lands; the job and the review agree.
            val ui = (await(vm.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE } as ReviewState.Ready).ui
            assertEquals("Claude's reading arrived", ui.notice)
            assertEquals(1, claude.requestCount)
            awaitTrue { runBlocking { c.importJobs.get(job)!!.result!!.parsedBy } == ParsedBy.CLAUDE }
        } finally {
            claude.shutdown()
        }
    }

    @Test
    fun undoOfAnAisleAtHomeLeavesALaterChoiceAlone() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob(*CHILLI) })
        val first = ready(vm)
        val produce = first.aisles.first { it.first == AisleCode.PRODUCE }.second.map { it.key }
        val other = first.aisles.first { it.first != AisleCode.PRODUCE }.second.first { !it.inStock }.key
        val events = mutableListOf<UiMessage>()
        val collecting = CoroutineScope(Dispatchers.Unconfined).launch { vm.events.collect { events += it } }
        vm.aisleInStock(AisleCode.PRODUCE)
        await(vm.state) { s -> s is ReviewState.Ready && produce.all { s.ui.row(it).inStock } }
        // A row set at home after the aisle action (review B.16): Undo of the aisle must not take it back.
        vm.setInStock(other, true)
        await(vm.state) { it is ReviewState.Ready && it.ui.row(other).inStock }
        await(vm.state) { events.any { it.undo != null } }
        runBlocking { events.first { it.undo != null }.undo!!.invoke() }
        val after = await(vm.state) { s -> s is ReviewState.Ready && produce.none { s.ui.row(it).inStock } } as ReviewState.Ready
        assertTrue(after.ui.row(other).inStock)
        collecting.cancel()
    }

    @Test
    fun bookAndPageCountAsAChange() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", url = "") })
        assertFalse(ready(vm).changed)
        vm.setBook("Roasting Tin", "12")
        val ui = (await(vm.state) { it is ReviewState.Ready && it.ui.book == "Roasting Tin" } as ReviewState.Ready).ui
        assertTrue(ui.changed)
        assertEquals("12", ui.page)
    }

    @Test
    fun editsAreKeptWithTheJobAndRestoredOnReopening() {
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions", "1 carrot", servings = 4) }
        val vm = ReviewViewModel(c, job)
        ready(vm)
        vm.setServings(8)
        vm.setInStock("cat:carrot", true)
        vm.moveAisle("cat:onion", AisleCode.FROZEN, always = false)
        await(vm.state) { it is ReviewState.Ready && it.ui.changed && it.ui.row("cat:onion").aisle == AisleCode.FROZEN }
        // Left with Back and opened again from the card: as it was left.
        val again = ready(ReviewViewModel(c, job))
        assertEquals(8, again.servings)
        assertEquals(4, again.originalServings)
        assertTrue(again.row("cat:carrot").inStock)
        assertFalse(again.row("cat:onion").inStock)
        assertEquals(AisleCode.FROZEN, again.row("cat:onion").aisle)
        assertFalse("nothing changed yet on the reopened review", again.changed)
    }

    @Test
    fun clearInStockCanBeUndone() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob(*CHILLI) })
        ready(vm)
        val events = mutableListOf<UiMessage>()
        val collecting = CoroutineScope(Dispatchers.Unconfined).launch { vm.events.collect { events += it } }
        vm.clearInStock()
        val cleared = await(vm.state) { it is ReviewState.Ready && it.ui.inStockCount == 0 } as ReviewState.Ready
        assertEquals(cleared.ui.aisles.sumOf { it.second.size }, cleared.ui.addCount)
        await(vm.state) { events.any { it.text == "Cleared \"at home\"" && it.undo != null } }
        runBlocking { events.single().undo!!.invoke() }
        val restored = await(vm.state) { it is ReviewState.Ready && it.ui.row("cat:salt").inStock } as ReviewState.Ready
        assertTrue(restored.ui.row("cat:olive_oil").inStock)
        collecting.cancel()
    }

    @Test
    fun rowsCarryTheFlagReasonAndTheHeroSumsThemUp() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("1 onion", "1 carrot", "salt", "3-2 eggs") })
        val ui = ready(vm)
        val flagged = ui.aisles.flatMap { it.second }.single { it.check }
        assertEquals("a range that goes down", flagged.checkReason)
        // Step AD.4: its two readings, the one in use (the parser takes the first number) chosen.
        assertEquals(listOf("3", "2"), flagged.range!!.readings)
        assertEquals(0, flagged.range!!.chosen)
        assertTrue(ui.row("cat:onion").adds)
        assertTrue("a staple, pre-ticked", ui.row("cat:salt").inStock)
        assertEquals("3 to add · 1 at home", ui.summary)
    }

    @Test
    fun theReviewWakesWhenTheWorkerFinishesTheJob() {
        val c = TestContainer.create()
        val job =
            runBlocking {
                c.db.dao().insertJob(ImportJobEntity(0, "RUNNING", """{"url":"https://example.com/soup"}""", null, null, 0))
            }
        val vm = ReviewViewModel(c, job)
        Thread.sleep(200)
        assertTrue("still loading while the worker runs", vm.state.value is ReviewState.Loading)
        runBlocking {
            c.importJobs.finish(
                job,
                ImportResult(
                    url = "https://example.com/soup",
                    title = "Soup",
                    servings = 2,
                    locale = UnitLocale.METRIC,
                    method = "JSON_LD",
                    lines = listOf(c.ruleParser.parse("2 onions")),
                    rawLines = listOf("2 onions"),
                ),
            )
        }
        assertEquals("Soup", ready(vm).title)
    }

    @Test
    fun noIngredientsGoesToSelectLinesManually() {
        val c = TestContainer.create()
        val id =
            runBlocking {
                val job =
                    c.db.dao().insertJob(
                        ImportJobEntity(0, "RUNNING", """{"url":"https://example.com/blog"}""", null, null, 0),
                    )
                c.importJobs.finish(
                    job,
                    ImportResult(
                        url = "https://example.com/blog",
                        title = "Gran's scones",
                        servings = null,
                        locale = UnitLocale.METRIC,
                        method = "PAGE_TEXT",
                        pageText = "Gran's scones\n\nThese are lovely.\n225g self-raising flour\n75g butter\n150ml milk\nx",
                        error = ImportError.NO_RECIPE,
                    ),
                )
                job
            }
        val vm = ReviewViewModel(c, id)
        val failed = await(vm.state) { it is ReviewState.Failed } as ReviewState.Failed
        assertEquals(ImportError.NO_RECIPE, failed.error)
        assertEquals(listOf("Gran's scones", "These are lovely.", "225g self-raising flour", "75g butter", "150ml milk"), failed.candidates)
        vm.useLines(listOf("225g self-raising flour", "75g butter\n150ml milk\n"))
        val ui = ready(vm)
        assertEquals("Gran's scones", ui.title)
        assertEquals(3, ui.addCount)
    }
}

private fun ReviewUi.row(key: String) = aisles.flatMap { it.second }.first { it.key == key }
