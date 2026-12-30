package com.robert4lyf.hypershop.importing

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.awaitJob
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.review.ReviewState
import com.robert4lyf.hypershop.ui.review.ReviewViewModel
import com.robert4lyf.hypershop.ui.review.failedText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** Claude is asked once for a recipe, by its review while that is in front, and what it answered is kept. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AskedOnceTest {
    private lateinit var pages: MockWebServer
    private lateinit var claude: MockWebServer
    private val cake get() = File("../../testdata/claude/synthetic-ok-cake.json").readText()

    @Before
    fun up() {
        pages = MockWebServer().apply { start() }
        claude = MockWebServer().apply { start() }
    }

    @After
    fun down() {
        pages.shutdown()
        claude.shutdown()
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun photoReview(): Pair<AppContainer, ReviewViewModel> {
        val c = TestContainer.create(claude = claude, key = "sk-ant-test")
        c.reviewGate.acquire()
        val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3))
        val result = ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo.path)
        val job = runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) }
        return c to ReviewViewModel(c, job)
    }

    private fun answer(ingredients: String) =
        """{"model":"claude-haiku-5-5","stop_reason":"end_turn","usage":{"input_tokens":900,"output_tokens":300},"content":""" +
            """[{"type":"text","text":""" +
            kotlinx.serialization.json.JsonPrimitive(
                """{"status":"ok","title":null,"servings":null,"ingredients":[$ingredients],"source_urls":[]}""",
            ).toString() + "}]}"

    private val sugar =
        """{"raw":"200g golden caster sugar","name":"golden caster sugar","quantity":200,"quantity_max":null,""" +
            """"quantity_text":"200g","unit":"g","alt_quantity":null,"alt_unit":null,"note":null,"section":null,""" +
            """"optional":false,"estimated":false,"aisle_suggestion":null}"""

    private val textPage =
        "<html><head><title>Nan's stew</title></head><body><p>You need 500g beef and 2 onions.</p><p>Stew it all.</p></body></html>"
    private val dataPage =
        """<html><head><title>Lemon drizzle</title><script type="application/ld+json">{"@context":"https://schema.org",""" +
            """"@type":"Recipe","name":"Lemon drizzle","recipeIngredient":["200g golden caster sugar","juice of 1 lemon"]}""" +
            """</script></head><body></body></html>"""

    private fun html(s: String) = MockResponse().setHeader("Content-Type", "text/html").setBody(s)

    /** The page is here and Claude is reading: the rules' reading is on screen, not "Fetching the page…". */
    @Test
    fun theRulesReadingShowsWhileClaudeReadsAnImportOpenedAtOnce() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        c.reviewGate.acquire()
        claude.enqueue(MockResponse().setBody(cake).setHeadersDelay(2, TimeUnit.SECONDS))
        pages.enqueue(html(dataPage))
        val vm = ReviewViewModel(c, runBlocking { c.importJobs.enqueue(ImportInput(pages.url("/r").toString())) })
        val ui = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        assertEquals("Lemon drizzle", ui.title)
        await(vm.state) { it is ReviewState.Ready && it.ui.retrying }
        await(vm.state) { it is ReviewState.Ready && !it.ui.busy && !it.ui.retrying }
        assertEquals(1, claude.requestCount)
    }

    @Test
    fun aPhotoIsPaidForOnce() {
        repeat(3) { claude.enqueue(MockResponse().setBody(cake)) }
        val (c, vm) = photoReview()
        await(vm.state) { it is ReviewState.Ready }
        settle(2_000)
        repeat(claude.requestCount) { i ->
            val b = claude.takeRequest().body.readUtf8()
        }
        assertEquals(1, runBlocking { c.usageHistory().sumOf { it.calls } })
    }

    @Test
    fun aPhotoReadByClaudeStaysReadByClaude() {
        claude.enqueue(MockResponse().setBody(cake))
        repeat(3) { claude.enqueue(MockResponse().setResponseCode(400).setBody("{}")) }
        val (_, vm) = photoReview()
        val first = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        settle(2_000)
        val then = (vm.state.value as ReviewState.Ready).ui
        assertEquals(1, claude.requestCount)
    }

    @Test
    fun aPageOfTextOpenedFromTheCardIsPaidForOnce() {
        repeat(3) { claude.enqueue(MockResponse().setBody(cake)) }
        pages.enqueue(
            MockResponse().setHeader(
                "Content-Type",
                "text/html",
            ).setBody("<html><body><p>You need 500g beef.</p><p>Stew it.</p></body></html>"),
        )
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        val id = runBlocking { c.importJobs.enqueue(ImportInput(pages.url("/r").toString())).also { c.awaitJob(it) } }
        c.reviewGate.acquire()
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it is ReviewState.Ready }
        settle(2_000)
        assertEquals(1, runBlocking { c.usageHistory().sumOf { it.calls } })
    }

    @Test
    fun aPhotoClaudeCouldNotBeReachedForWaitsOnTheReadyCard() {
        repeat(3) { claude.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)) }
        val (c, vm) = photoReview()
        val f = await(vm.state) { it is ReviewState.Failed } as ReviewState.Failed
        val ready = runBlocking { c.importJobs.ready.first() }
        assertEquals(1, ready.size)
    }

    @Test
    fun aPageOfTextThatArrivedInTheBackgroundIsAskedAboutWhenTheReviewIsBack() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(cake))
        c.reviewGate.acquire()
        pages.enqueue(html(textPage).setHeadersDelay(1500, TimeUnit.MILLISECONDS))
        val id = runBlocking { c.importJobs.enqueue(ImportInput(pages.url("/r").toString())) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it == ReviewState.Loading("Fetching the page…") }
        pages.takeRequest(5, TimeUnit.SECONDS)
        c.reviewGate.release() // Home, while the page loads
        val s = await(vm.state) { it is ReviewState.Failed || it is ReviewState.Loading && "Claude" in it.stage }
        c.reviewGate.acquire() // back again
        runCatching { await(vm.state, 3_000) { it is ReviewState.Ready } }
        assertTrue(vm.state.value.toString(), vm.state.value is ReviewState.Ready)
    }

    @Test
    fun aPageOfTextClaudeFailedOnSaysSoAndCanBeTriedAgain() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        c.reviewGate.acquire()
        claude.enqueue(MockResponse().setResponseCode(400).setBody("{}"))
        pages.enqueue(html(textPage))
        val id = runBlocking { c.importJobs.enqueue(ImportInput(pages.url("/r").toString())) }
        val vm = ReviewViewModel(c, id)
        val f = await(vm.state) { it is ReviewState.Failed } as ReviewState.Failed
        assertEquals("Couldn't read that page: Claude turned the request down.", failedText(f))
        claude.enqueue(MockResponse().setBody(cake))
        vm.retryRead()
        await(vm.state) { it is ReviewState.Ready }
        assertEquals("not fetched again", 1, pages.requestCount)
    }

    @Test
    fun aCancelledImportNeverCallsClaudeThoughAnotherReviewIsInFront() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(cake))
        c.reviewGate.acquire()
        pages.enqueue(html(dataPage).setHeadersDelay(2, TimeUnit.SECONDS))
        val id = runBlocking { c.importJobs.enqueue(ImportInput(pages.url("/r").toString())) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it == ReviewState.Loading("Fetching the page…") }
        vm.cancel()
        await(vm.state) { it == ReviewState.Cancelled }
        c.reviewGate.release()
        runBlocking { vm.discardForGood() } // the Undo has passed
        c.reviewGate.acquire() // another recipe's review
        val asked = claude.takeRequest(5, TimeUnit.SECONDS)
        Thread.sleep(300)
        assertEquals(null, asked)
    }

    @Test
    fun cancelThenUndoDoesNotPayTwice() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(cake).setHeadersDelay(700, TimeUnit.MILLISECONDS))
        claude.enqueue(MockResponse().setBody(cake))
        c.reviewGate.acquire()
        val id = runBlocking { c.readyJob("200g golden caster sugar", "juice of 1 lemon", claudePending = true) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it is ReviewState.Ready && it.ui.retrying }
        assertNotNull(claude.takeRequest(5, TimeUnit.SECONDS))
        vm.cancel()
        await(vm.state) { it == ReviewState.Cancelled }
        // The answer lands (and is billed) while "Import discarded · Undo" shows.
        awaitTrue { runBlocking { c.usageHistory().sumOf { it.calls } } == 1 && c.parseInFlight(id) == null }
        runBlocking { c.importJobs.restore(id) } // Undo
        val again = ReviewViewModel(c, id)
        await(again.state) { it is ReviewState.Ready && !it.ui.busy }
        Thread.sleep(500)
        val calls = runBlocking { c.usageHistory().sumOf { it.calls } }
        assertEquals(1, claude.requestCount)
    }

    @Test
    fun aPhotoCancelledWhileItIsReadComesBackRead() {
        // Cancel on a photo being read, the answer lands, Undo.
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(cake).setHeadersDelay(700, TimeUnit.MILLISECONDS))
        claude.enqueue(MockResponse().setBody(cake))
        c.reviewGate.acquire()
        val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3))
        val result = ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo.path)
        val id = runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it == ReviewState.Loading(ReviewViewModel.STAGE_CLAUDE) }
        assertNotNull(claude.takeRequest(5, TimeUnit.SECONDS))
        vm.cancel()
        await(vm.state) { it == ReviewState.Cancelled }
        awaitTrue { runBlocking { c.usageHistory().sumOf { it.calls } } == 1 && c.parseInFlight(id) == null }
        runBlocking { c.importJobs.restore(id) }
        val s = await(ReviewViewModel(c, id).state) { it is ReviewState.Ready || it is ReviewState.Failed }
        assertTrue(s is ReviewState.Ready)
    }

    @Test
    fun anAnswerWithNoIngredientsDoesNotReplaceTheOnesRead() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(answer("")).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        c.reviewGate.acquire()
        val id = runBlocking { c.readyJob("200g golden caster sugar", "juice of 1 lemon", claudePending = true) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it is ReviewState.Ready }
        val after = (await(vm.state) { it is ReviewState.Ready && !it.ui.busy } as ReviewState.Ready).ui
        val reopened = await(ReviewViewModel(c, id).state) { it is ReviewState.Failed || it is ReviewState.Ready }
        assertEquals(2, after.aisles.sumOf { it.second.size })
    }

    @Test
    fun aLineClaudeLeftOutIsSaid() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(answer(sugar)).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        c.reviewGate.acquire()
        val id = runBlocking { c.readyJob("200g golden caster sugar", "500g beef mince", "3 eggs", claudePending = true) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it is ReviewState.Ready }
        val after = (await(vm.state) { it is ReviewState.Ready && !it.ui.busy } as ReviewState.Ready).ui
        assertEquals("Claude left out 500g beef mince; 3 eggs. Add what you need.", after.notice)
        vm.addLine("3 eggs")
        val added = await(vm.state) { it is ReviewState.Ready && it.ui.notice?.contains("eggs") == false } as ReviewState.Ready
        assertEquals("Claude left out 500g beef mince. Add what you need.", added.ui.notice)
    }

    /** One corrected or taken off by hand while Claude read is settled, not left out. */
    @Test
    fun aLineChangedOrRemovedByHandWasNotLeftOut() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        claude.enqueue(MockResponse().setBody(answer(sugar)).setHeadersDelay(1500, TimeUnit.MILLISECONDS))
        c.reviewGate.acquire()
        val id = runBlocking { c.readyJob("200g golden caster sugar", "500g beef mince", "3 eggs", "2 onions", claudePending = true) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it is ReviewState.Ready && it.ui.retrying }
        vm.editLine(vm.sheet("cat:egg")!!.lines.single().id, "4 eggs")
        await(vm.state) { s -> s is ReviewState.Ready && s.ui.aisles.any { a -> a.second.any { it.quantity.orEmpty().startsWith("4") } } }
        vm.removeLine(vm.sheet("cat:onion")!!.lines.single().id)
        val after = await(vm.state) { it is ReviewState.Ready && !it.ui.busy && !it.ui.retrying } as ReviewState.Ready
        // The mince is kept, to check: with lines changed by hand, Claude's can't be lined up with them.
        assertEquals(null, after.ui.notice)
        assertTrue(after.ui.aisles.any { a -> a.second.any { it.name == "beef mince" && it.check } })
    }

    /** The answer lands on the job after the review that is opening has read it: it is used, and not asked for again. */
    @Test
    fun anAnswerThatLandsAsTheReviewOpensIsNotPaidForTwice() {
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        val id = runBlocking { c.readyJob("herby zorblax", claudePending = true) }
        val vm = ReviewViewModel(c, id)
        await(vm.state) { it is ReviewState.Ready }
        val landed =
            runBlocking {
                val r = c.importJobs.get(id)!!.result!!
                r.copy(
                    parsedBy = ParsedBy.CLAUDE,
                    claudePending = false,
                    lines = c.ruleParser.parseLines(listOf("3 lemons")),
                ).also { c.importJobs.update(id, it) }
            }
        // A name typed over what the review still holds is kept with the answer, not over it.
        vm.setTitle("Typed")
        awaitTrue { runBlocking { c.importJobs.get(id)!!.result!!.title } == "Typed" }
        assertEquals(landed.lines, runBlocking { c.importJobs.get(id)!!.result!!.lines })
        c.reviewGate.acquire()
        await(vm.state) { s -> s is ReviewState.Ready && s.ui.aisles.any { a -> a.second.any { it.key == "cat:lemon" } } }
        settle(300)
        assertEquals(0, claude.requestCount)
    }

    /** A page of nothing but text that is on the list already: asked before Claude is paid to read it again. */
    @Test
    fun aPageAlreadyOnTheListIsAskedAboutBeforeItIsPaidFor() {
        repeat(3) { claude.enqueue(MockResponse().setBody(cake)) }
        repeat(3) { pages.enqueue(html(textPage)) }
        val c = TestContainer.create(pages, claude, key = "sk-ant-test")
        c.reviewGate.acquire()
        val url = pages.url("/stew").toString()

        fun open(u: String) = ReviewViewModel(c, runBlocking { c.importJobs.enqueue(ImportInput(u)) })
        val first = open(url)
        await(first.state) { it is ReviewState.Ready && !it.ui.busy }
        first.confirm()
        await(first.state) { it is ReviewState.Added }
        // "#recipe" is a place on the same page.
        val no = open("$url#recipe")
        await(no.state) { it is ReviewState.AlreadyOnList }
        no.cancel()
        await(no.state) { it == ReviewState.Cancelled }
        assertEquals(1, claude.requestCount)
        val yes = open(url)
        await(yes.state) { it is ReviewState.AlreadyOnList }
        yes.addAgain()
        yes.addAgain()
        await(yes.state) { it is ReviewState.Ready && !it.ui.busy }
        settle(500)
        assertEquals(2, claude.requestCount)
    }
}
