package com.robert4lyf.hypershop.watch

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.sync.PayloadCap
import com.robert4lyf.hypershop.core.sync.PayloadSize
import com.robert4lyf.hypershop.core.sync.WatchCodec
import com.robert4lyf.hypershop.core.sync.WatchMessage
import com.robert4lyf.hypershop.core.sync.WatchOp
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.TestContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Step 7.2: what the phone sends back for each thing the watch says. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WatchSyncCoordinatorTest {
    private val install = 77

    private fun AppContainer.fake() = watchLink as FakeWatchLink

    /** As "Add item" does it. */
    private suspend fun AppContainer.addTyped(lines: List<String>) {
        for (line in lines) {
            val p = ruleParser.parse(line)
            repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
        }
    }

    private fun AppContainer.pages() = fake().sent.map { requireNotNull(WatchCodec.decodePage(it)) }

    private suspend fun AppContainer.hello() {
        val epoch = repository.listEpoch().toInt()
        watchSync.handle(WatchCodec.encode(WatchMessage.Hello(epoch, install, 0, 1_760_000_000, 0)))
    }

    /** What the coordinator sends from its own scope arrives a little later. */
    private suspend fun AppContainer.awaitSent(
        what: String,
        ok: (List<Map<String, Any>>) -> Boolean,
    ) {
        try {
            withTimeout(10_000) { while (!ok(fake().sent)) delay(20) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("$what: not sent in time; sent ${fake().sent.size} payloads")
        }
    }

    private fun List<Map<String, Any>>.names() = mapNotNull { WatchCodec.decodePage(it) }.flatMap { it.items }.map { it.name }

    @Test
    fun startPushesOnAppReadyAndOnEveryListChange() =
        runBlocking {
            val c = TestContainer.create()
            c.addTyped(listOf("milk"))
            c.hello()
            c.fake().sent.clear()

            // The fake is APP_READY from the start: the last snapshot goes again at once.
            c.watchSync.start()
            c.awaitSent("APP_READY push") { it.isNotEmpty() }
            assertTrue("a full snapshot", c.pages().first().pages > 0)

            // A list change is pushed without the watch asking.
            c.fake().sent.clear()
            c.addTyped(listOf("bread"))
            c.awaitSent("listRev push") { sent -> sent.names().any { it.contains("bread", ignoreCase = true) } }

            // No watch, no push; the watch back, the change it missed.
            c.fake().sent.clear()
            c.fake().setState(WatchLinkState.DISCONNECTED)
            c.addTyped(listOf("eggs"))
            delay(300)
            assertTrue("nothing while disconnected", c.fake().sent.isEmpty())
            c.fake().setState(WatchLinkState.APP_READY)
            c.awaitSent("push on reconnect") { sent -> sent.names().any { it.contains("egg", ignoreCase = true) } }
        }

    @Test
    fun aPushAfterTheProcessRestartedGoesToTheInstallOnRecord() =
        runBlocking {
            val c = TestContainer.create()
            c.addTyped(listOf("milk"))
            c.hello()

            // A new process: the coordinator remembers nothing, the database does.
            val link = FakeWatchLink()
            val restarted =
                WatchSyncCoordinator(
                    link = link,
                    repository = c.repository,
                    catalog = c.catalog,
                    units = { c.settings.units.first() },
                    scope = c.applicationScope,
                )
            assertNull(restarted.install)
            restarted.push(force = true)
            assertEquals(install, restarted.install)
            val pages = link.sent.map { requireNotNull(WatchCodec.decodePage(it)) }
            assertTrue("the list went without a hello", pages.first().pages > 0)
            assertTrue(pages.flatMap { it.items }.any { it.name.contains("milk", ignoreCase = true) })
            // The install has not spoken since this process started: the page carries no acks (review D.34).
            assertEquals(0, pages.first().ackedThrough)
            assertTrue(pages.first().ackExceptions.isEmpty())

            // No install on record (a new epoch forgets them all): nothing to push to.
            c.repository.checkEpoch(com.robert4lyf.hypershop.data.EpochMarker(java.nio.file.Files.createTempDirectory("epoch").toFile()))
            val fresh = FakeWatchLink()
            WatchSyncCoordinator(fresh, c.repository, c.catalog, { c.settings.units.first() }, c.applicationScope).push(force = true)
            assertTrue(fresh.sent.isEmpty())
        }

    @Test
    fun helloGetsTheWholeListInPagesUnderTheCap() =
        runBlocking {
            val c = TestContainer.create()
            // Thirty distinct names (a line ending in a number is read as "that many", spec R3.7).
            c.addTyped(List(30) { "item number ${it.toString().map { d -> 'a' + d.digitToInt() }.joinToString("")}" })
            c.watchSync.cap = PayloadCap(bytes = 384, maxPages = 16)
            c.hello()
            val pages = c.pages()
            assertTrue("several pages", pages.size > 1)
            assertTrue(c.fake().sent.all { PayloadSize.of(it) <= 384 })
            assertEquals(pages.size, pages.first().pages)
            assertEquals(30, pages.sumOf { it.items.size } + pages.first().more)
            assertEquals(c.repository.snapshot().listRev.toInt(), pages.first().listRev)
        }

    @Test
    fun aTickIsAppliedAndAnsweredWithTheNewList() =
        runBlocking {
            val c = TestContainer.create()
            c.addTyped(listOf("2 onions", "milk"))
            c.hello()
            val first = c.pages()
            val onion = first.flatMap { it.items }.first { it.name.contains("onion") }
            c.fake().sent.clear()

            val epoch = c.repository.listEpoch().toInt()
            c.watchSync.handle(
                WatchCodec.encode(WatchMessage.Ops(epoch, install, listOf(WatchOp(1, onion.id, true, first[0].listRev, 1_760_000_010)))),
            )
            assertTrue(c.repository.snapshot().isDone(onion.id.toLong()))
            val reply = c.pages()
            assertEquals(1, reply.first().ackedThrough)
            assertTrue("a full snapshot", reply.first().pages > 0)
            assertTrue(reply.flatMap { it.items }.first { it.id == onion.id }.done)
            // The list-change push that follows the tick has nothing to add: the reply was it.
            c.fake().sent.clear()
            c.watchSync.push(force = false)
            assertTrue("the tick's listRev went once", c.fake().sent.isEmpty())

            // The same batch again (its reply was lost): acked, nothing applied twice, ack-only.
            c.fake().sent.clear()
            c.watchSync.handle(
                WatchCodec.encode(WatchMessage.Ops(epoch, install, listOf(WatchOp(1, onion.id, true, first[0].listRev, 1_760_000_010)))),
            )
            val dup = c.pages().single()
            assertEquals(0, dup.pages)
            assertEquals(1, dup.ackedThrough)
            assertEquals(1, c.db.dao().ticks().size)
        }

    @Test
    fun aListChangeIsPushedOnceAndNotForARevTheWatchHas() =
        runBlocking {
            val c = TestContainer.create()
            c.addTyped(listOf("milk"))
            c.hello()
            c.fake().sent.clear()
            c.watchSync.push(force = false)
            assertTrue("already sent this listRev", c.fake().sent.isEmpty())
            c.addTyped(listOf("bread"))
            c.watchSync.push(force = false)
            assertTrue(c.pages().flatMap { it.items }.any { it.name.contains("bread", ignoreCase = true) })
            c.fake().sent.clear()
            c.watchSync.push(force = true)
            assertTrue("APP_READY re-sends", c.fake().sent.isNotEmpty())
        }

    @Test
    fun probeIsAnsweredAndGarbageIsNot() =
        runBlocking {
            val c = TestContainer.create()
            c.watchSync.handle(mapOf("v" to 1, "t" to "prb", "ep" to 0, "ii" to install, "n" to 500))
            val reply = c.fake().sent.single()
            assertEquals("prb", reply["t"])
            assertTrue(PayloadSize.of(reply) in 500..510)

            c.fake().sent.clear()
            for (junk in listOf(
                mapOf("v" to 1, "t" to "ops", "ep" to 0, "ii" to install, "op" to "x"),
                mapOf("t" to 5),
                emptyMap<String, Any>(),
            )) {
                c.watchSync.handle(junk)
            }
            assertTrue(c.fake().sent.isEmpty())
        }

    /** The watch can't tell a list that never came from one that never changed: the phone tries again, a few times. */
    @Test
    fun aListThatDidNotGetThroughIsSentAgain() =
        runBlocking {
            val c = TestContainer.create()
            c.addTyped(listOf("milk"))
            c.hello()
            val link = Flaky()
            val sync =
                WatchSyncCoordinator(
                    link = link,
                    repository = c.repository,
                    catalog = c.catalog,
                    units = { c.settings.units.first() },
                    scope = c.applicationScope,
                    retryAfterMs = listOf(50L, 50L, 50L),
                )
            link.failing = 2
            sync.push(force = true)
            withTimeout(10_000) { while (link.got.isEmpty()) delay(20) }
            assertEquals(3, link.tried)
            assertEquals(c.repository.epochAndRev().second.toInt(), sync.sent.value)
            delay(300)
            assertEquals("and not once more", 3, link.tried)

            // Nothing gets through: three more tries, then it waits for something else to send.
            link.failing = Int.MAX_VALUE
            sync.push(force = true)
            delay(1_000)
            assertEquals(3 + 1 + 3, link.tried)
            assertEquals("the watch may not have this list", -1, sync.sent.value)
        }

    /** Four things changed on the phone while nothing gets through: each starts the tries again, and the last is not given up on. */
    @Test
    fun howeverManyChangesFailedTheListIsSentAgain() =
        runBlocking {
            for (changes in 1..6) {
                val c = TestContainer.create()
                c.addTyped(listOf("milk"))
                c.hello()
                val link = Flaky()
                val sync =
                    WatchSyncCoordinator(
                        link = link,
                        repository = c.repository,
                        catalog = c.catalog,
                        units = { c.settings.units.first() },
                        scope = c.applicationScope,
                        retryAfterMs = listOf(400L, 400L, 400L),
                    )
                link.failing = changes
                repeat(changes) { sync.push(force = true) }
                assertEquals(changes, link.tried)
                withTimeout(10_000) { while (link.got.isEmpty()) delay(20) }
                assertEquals("after $changes", c.repository.epochAndRev().second.toInt(), sync.sent.value)
            }
        }

    /**
     * [hunt-23] A batch can land while a push is being put together. The acks a list travels with are never
     * from after it: the watch would settle a tick that the list then shows undone. (A race, so many rounds
     * on two threads: before the fix a round in a few went wrong, and none may.)
     */
    @Test
    fun acksAreNeverNewerThanTheListTheyTravelWith() =
        runBlocking {
            val c = TestContainer.create()
            c.addTyped(listOf("2 onions"))
            c.hello()
            val onion = c.pages().flatMap { it.items }.single()
            val epoch = c.repository.listEpoch().toInt()
            c.fake().sent.clear()

            val rounds = 150
            // revAfter[seq]: the listRev once that tick was in.
            val revAfter = IntArray(rounds + 1)
            revAfter[0] = c.repository.epochAndRev().second.toInt()
            val pusher = launch(Dispatchers.Default) { while (isActive) c.watchSync.push(force = true) }
            for (seq in 1..rounds) {
                val op = WatchOp(seq, onion.id, seq % 2 == 1, revAfter[seq - 1], 1_760_000_010L + seq)
                c.watchSync.handle(WatchCodec.encode(WatchMessage.Ops(epoch, install, listOf(op))))
                revAfter[seq] = c.repository.epochAndRev().second.toInt()
            }
            pusher.cancelAndJoin()

            assertTrue("every tick and untick moved the list", revAfter.toList().zipWithNext().all { (a, b) -> b > a })
            val lists = c.pages().filter { it.pages > 0 }
            assertTrue("lists went out meanwhile", lists.isNotEmpty())
            for (p in lists) {
                assertTrue(
                    "acked through ${p.ackedThrough}, beside list ${p.listRev} from before it (${revAfter[p.ackedThrough]})",
                    p.listRev >= revAfter[p.ackedThrough],
                )
            }
        }

    /** A link that is up and loses the next [failing] messages. */
    private class Flaky : WatchLink {
        override val state = MutableStateFlow(WatchLinkState.APP_READY)
        val got = CopyOnWriteArrayList<Map<String, Any>>()

        @Volatile var tried = 0

        @Volatile var failing = 0

        override fun start() = Unit

        override suspend fun send(payload: Map<String, Any>): Boolean {
            tried += 1
            if (failing > 0) {
                failing -= 1
                return false
            }
            got += payload
            return true
        }

        override fun onReceive(handler: (Map<*, *>) -> Unit) = Unit
    }
}
