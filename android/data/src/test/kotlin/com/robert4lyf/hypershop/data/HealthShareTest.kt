package com.robert4lyf.hypershop.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.health.HealthRecord
import com.robert4lyf.hypershop.core.health.Held
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.data.FakeHealthStore.NotHigher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Stage 4C: the sync of logged meals to Health Connect ([HealthShare]), against [FakeHealthStore]. Every meal here is
 * written by the meal log's own store, so a mark is made where the app makes it: in the meal's transaction. What is
 * proved is JVM evidence against a fake; what a phone's Health Connect really does is docs/plans/stage-4c-phone-smoke.md.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HealthShareTest {
    @get:Rule val r = DbRule()

    private class Died : RuntimeException("the process died here")

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val fake = FakeHealthStore()
    private var foreground = true
    private var ids = 0
    private val meals get() = MealLog(r.repo)
    private lateinit var health: HealthShare

    /** A new [HealthShare] over the same database: what a new process has. */
    private fun process() {
        health = HealthShare(r.repo, fake) { foreground }
    }

    @Before
    fun up() {
        r.now = today.atTime(13, 0).atZone(london).toInstant().toEpochMilli()
        process()
    }

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private fun at(
        day: LocalDate = today,
        time: LocalTime = LocalTime.of(12, 0),
    ) = EatenAt.of(day, time, london)

    private fun other(
        name: String,
        kcal: String?,
        protein: String? = "30",
    ) = MealSource.Other(name, mapOf(Nutrient.ENERGY to kcal?.let(::x), Nutrient.PROTEIN to protein?.let(::x)))

    private suspend fun log(
        name: String = "Soup",
        kcal: String? = "400",
        at: EatenAt = at(),
        portions: Exact = Exact.ONE,
    ): LoggedMeal {
        val source = other(name, kcal)
        val id = "meal-test-%04d".format(ids++)
        return (meals.log(LogRequest(id, source, at, portions, meals.preview(source)!!)) as LogResult.Logged).meal
    }

    private suspend fun now(m: LoggedMeal) = meals.meal(m.id)!!

    private suspend fun edit(
        m: LoggedMeal,
        portions: Exact = m.portions,
        at: EatenAt = m.at,
        kcal: String? = "400",
    ): LoggedMeal = meals.edit(m.id, now(m).version, MealEdit(at, portions, other(m.name, kcal)))!!

    private fun cid(m: LoggedMeal) = HealthContract.clientRecordId(m.id)

    private fun rec(m: LoggedMeal): HealthRecord? = fake.records[cid(m)]

    private suspend fun ledger(m: LoggedMeal) = r.db.dao().healthLedger(m.id)

    private suspend fun status() = health.status.first()

    private suspend fun on() = assertTrue(health.enable())

    private fun marker() =
        EpochMarker(
            File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "h-${System.nanoTime()}"),
        )

    // ---- off until it is turned on ----------------------------------------------------------

    @Test
    fun offUntilTurnedOnAndThenOnlyWhatIsLoggedFromThenOn() =
        runBlocking {
            val before = log("Before")
            assertFalse(status().enabled)
            assertNull(ledger(before))
            assertEquals(SyncResult.OFF, health.sync())
            assertEquals(SyncResult.OFF, health.sync(manual = true))
            assertTrue(fake.calls.isEmpty())

            on()
            val after = log("After")
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(setOf(cid(after)), fake.records.keys)
            // A change to the one from before, while sharing is on, is a change made now: it is shared.
            edit(before, portions = Exact.of(2))
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("800"), rec(before)!!.energyKcal)
        }

    @Test
    fun turningItOnNeedsHealthConnectAndThePermission() =
        runBlocking {
            fake.permission = false
            assertFalse(health.enable())
            fake.permission = true
            for (a in listOf(HealthAvailability.NEEDS_UPDATE, HealthAvailability.UNSUPPORTED)) {
                fake.available = a
                assertFalse(health.enable())
            }
            assertFalse(status().enabled)
            // With no Health Connect wired at all, it cannot be turned on.
            assertFalse(HealthShare(r.repo, NoHealthStore).enable())
            fake.available = HealthAvailability.AVAILABLE
            assertTrue(health.enable())
            assertTrue(status().enabled)
        }

    // ---- one meal, one record ---------------------------------------------------------------

    @Test
    fun aLoggedMealIsMarkedAsItIsWrittenAndSharedOnce() =
        runBlocking {
            on()
            val m = log(at = at(time = LocalTime.of(12, 30)), portions = Exact.of(3, 2))
            // Marked already, by the log's own transaction: nothing has to run for the mark to be there.
            assertTrue(ledger(m)!!.pending)
            assertEquals(1, status().waiting)
            assertEquals(SyncResult.DONE, health.sync())
            val rec = rec(m)!!
            assertEquals("hypershop.meal.1.${m.id}", rec.clientRecordId)
            assertEquals(x("600"), rec.energyKcal)
            assertEquals(x("45"), rec.proteinG)
            // Typed with nothing for them: not known, and not nought.
            assertNull(rec.fatG)
            assertNull(rec.carbohydrateG)
            assertNull(rec.fibreG)
            assertEquals(m.at.instant.toEpochMilli(), rec.endMillis)
            assertEquals(0, rec.offsetSeconds)
            val l = ledger(m)!!
            assertFalse(l.pending)
            assertEquals(Held.PRESENT.name, l.hc)
            assertEquals(1, l.hcVersion)
            assertEquals(rec.version, l.hcExport)
            assertNull(l.tryOp)
            assertEquals(1, status().shared)
            assertEquals(SyncResult.DONE, status().lastResult)
            assertEquals(true, status().verified)

            // Nothing to do: Health Connect is not called at all.
            val calls = fake.calls.size
            assertEquals(SyncResult.IDLE, health.sync())
            assertEquals(SyncResult.IDLE, health.sync(manual = true))
            assertEquals(calls, fake.calls.size)
            assertEquals(1, fake.writes)
        }

    @Test
    fun anEditRewritesTheSameRecordAndADeleteRemovesIt() =
        runBlocking {
            on()
            val m = log()
            health.sync()
            val first = rec(m)!!
            edit(m, portions = Exact.of(2), at = at(today.minusDays(1), LocalTime.of(19, 15)))
            assertTrue(ledger(m)!!.pending)
            assertEquals(SyncResult.DONE, health.sync())
            val second = rec(m)!!
            assertEquals(1, fake.records.size)
            assertTrue(second.version > first.version)
            assertEquals(x("800"), second.energyKcal)
            assertEquals(at(today.minusDays(1), LocalTime.of(19, 15)).instant.toEpochMilli(), second.endMillis)
            assertEquals(2, ledger(m)!!.hcVersion)

            val gone = meals.delete(m.id, now(m).version)!!
            assertEquals(SyncResult.DONE, health.sync())
            assertTrue(fake.records.isEmpty())
            assertEquals(Held.NONE.name, ledger(m)!!.hc)
            assertEquals(0, status().shared)

            // Undo of the delete: it is back, above what it was.
            assertTrue(meals.restore(gone))
            assertEquals(SyncResult.DONE, health.sync())
            assertTrue(rec(m)!!.version > second.version)
            assertEquals(x("800"), rec(m)!!.energyKcal)
        }

    @Test
    fun undoOfALoggedMealTakesItsRecordAway() =
        runBlocking {
            on()
            val source = other("Stew", "500")
            val logged = meals.log(LogRequest("meal-undo-0001", source, at(), Exact.ONE, meals.preview(source)!!)) as LogResult.Logged
            health.sync()
            assertEquals(1, fake.records.size)
            assertEquals(UndoResult.UNDONE, meals.undo(logged))
            assertEquals(SyncResult.DONE, health.sync())
            assertTrue(fake.records.isEmpty())
            assertEquals(1, fake.deletes)
        }

    @Test
    fun editDeleteAndUndoBeforeASyncEndAsTheMealIsAndNothingStaleIsSent() =
        runBlocking {
            on()
            val m = log()
            edit(m, portions = Exact.of(2))
            val gone = meals.delete(m.id, now(m).version)!!
            assertTrue(meals.restore(gone))
            edit(m, portions = Exact.of(3))
            assertEquals(SyncResult.DONE, health.sync())
            // One write, of the meal as it ended up.
            assertEquals(1, fake.writes)
            assertEquals(0, fake.deletes)
            assertEquals(x("1200"), rec(m)!!.energyKcal)
            assertEquals(5, ledger(m)!!.hcVersion)

            // Logged and deleted before anything was sent: nothing is written, and there is nothing to delete.
            val never = log("Never")
            meals.delete(never.id, now(never).version)
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(1, fake.writes)
            assertEquals(0, fake.deletes)
            assertNull(rec(never))
        }

    // ---- what has no record -----------------------------------------------------------------

    @Test
    fun aMealWithNothingKnownHasNoRecordAndOneThatLosesItsFiguresLosesItsRecord() =
        runBlocking {
            on()
            val unknown =
                meals.log(
                    LogRequest("meal-none-0001", other("Pie", null, null), at(), Exact.ONE, meals.preview(other("Pie", null, null))!!),
                )
            val none = (unknown as LogResult.Logged).meal
            assertEquals(SyncResult.DONE, health.sync())
            assertTrue(fake.records.isEmpty())
            assertEquals(0, fake.changes)
            assertEquals("NO_FIGURES", ledger(none)!!.skipped)
            assertEquals(1, status().notWritten)

            val m = log()
            health.sync()
            val first = rec(m)!!
            // Its figures are taken away: the record it had goes, rather than stay saying what is no longer said.
            meals.edit(m.id, 1, MealEdit(m.at, m.portions, other(m.name, null, null)))!!
            assertEquals(SyncResult.DONE, health.sync())
            assertNull(rec(m))
            assertEquals("NO_FIGURES", ledger(m)!!.skipped)
            // And come back: so does the record, above what it was.
            edit(m, kcal = "350")
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("350"), rec(m)!!.energyKcal)
            assertTrue(rec(m)!!.version > first.version)
            assertNull(ledger(m)!!.skipped)
        }

    @Test
    fun aFigurePastWhatHealthConnectTakesIsNotClippedAndTheMealIsNotWritten() =
        runBlocking {
            on()
            val m = log(kcal = "10000", portions = Exact.of(10))
            health.sync()
            assertEquals(HealthContract.MAX, rec(m)!!.energyKcal)
            edit(m, portions = Exact.of(20), kcal = "10000")
            assertEquals(SyncResult.DONE, health.sync())
            // 200,000 kcal: not written as 100,000, and the record that said 100,000 is not left standing.
            assertNull(rec(m))
            assertEquals("OUT_OF_RANGE", ledger(m)!!.skipped)
            assertEquals(1, status().notWritten)
        }

    // ---- failing, waiting, trying again -----------------------------------------------------

    @Test
    fun aFailureWaitsAndIsNotTriedAgainUntilItsTimeOrSyncNow() =
        runBlocking {
            on()
            fake.failures += HealthError.TRANSIENT
            val m = log()
            assertEquals(SyncResult.FAILED, health.sync())
            var l = ledger(m)!!
            assertTrue(l.pending)
            assertEquals(1, l.failures)
            assertEquals(r.now + 60_000, l.retryAt)
            assertEquals("TRANSIENT", l.error)
            assertEquals(1, status().failing)
            assertEquals(SyncResult.FAILED, status().lastResult)

            // However often it is asked, nothing is sent before its time: Health Connect is not called at all.
            val calls = fake.calls.size
            repeat(20) { assertEquals(SyncResult.IDLE, health.sync()) }
            r.now += 59_999
            assertEquals(SyncResult.IDLE, health.sync())
            assertEquals(calls, fake.calls.size)
            // A second failure waits five minutes.
            r.now += 1
            fake.failures += HealthError.TRANSIENT
            assertEquals(SyncResult.FAILED, health.sync())
            l = ledger(m)!!
            assertEquals(2, l.failures)
            assertEquals(r.now + 5 * 60_000, l.retryAt)
            assertEquals(SyncResult.IDLE, health.sync())
            // "Sync now" does not wait.
            assertEquals(SyncResult.DONE, health.sync(manual = true))
            assertNotNull(rec(m))
            l = ledger(m)!!
            assertEquals(0, l.failures)
            assertEquals(0, l.retryAt)
            assertNull(l.error)
        }

    @Test
    fun aChangeToAMealThatIsWaitingIsTriedAtOnce() =
        runBlocking {
            on()
            fake.failures += HealthError.TRANSIENT
            val m = log()
            assertEquals(SyncResult.FAILED, health.sync())
            assertEquals(SyncResult.IDLE, health.sync())
            edit(m, portions = Exact.of(2))
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("800"), rec(m)!!.energyKcal)
        }

    @Test
    fun aFailureOutlivesTheProcess() =
        runBlocking {
            on()
            fake.failures += HealthError.TRANSIENT
            val m = log()
            health.sync()
            process()
            assertEquals(SyncResult.IDLE, health.sync())
            r.now += 60_000
            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(m))
        }

    // ---- the process dies between Health Connect's answer and the note of it ----------------

    private fun diesAfterTheWrite(
        canRead: Boolean,
        notHigher: NotHigher,
    ) = runBlocking {
        fake.canRead = canRead
        fake.notHigher = notHigher
        on()
        val m = log()
        fake.afterChange = { throw Died() }
        assertTrue(runCatching { health.sync() }.exceptionOrNull() is Died)
        // Health Connect has it; the ledger knows only that it was asked.
        val written = rec(m)!!
        var l = ledger(m)!!
        assertTrue(l.pending)
        assertEquals("UPSERT", l.tryOp)
        assertEquals(written.version, l.tryExport)
        assertEquals(Held.NONE.name, l.hc)

        fake.afterChange = null
        process()
        assertEquals(SyncResult.DONE, health.sync())
        assertEquals(1, fake.records.size)
        // The same record under the same version: never a second one, never a different one.
        assertEquals(written, rec(m))
        // Where it can be looked at, it is seen to be there and not sent again.
        assertEquals(if (canRead) 1 else 2, fake.writes)
        l = ledger(m)!!
        assertFalse(l.pending)
        assertEquals(Held.PRESENT.name, l.hc)
        assertEquals(1, l.hcVersion)
        assertNull(l.tryOp)
        assertEquals(SyncResult.IDLE, health.sync())
    }

    @Test
    fun aWriteTakenBeforeTheProcessDiedIsNotedAndNotDoubled() = diesAfterTheWrite(canRead = true, notHigher = NotHigher.IGNORED)

    @Test
    fun theSameWhenANotHigherVersionIsWrittenAnyway() = diesAfterTheWrite(canRead = true, notHigher = NotHigher.WRITTEN)

    @Test
    fun theSameWhenNothingCanBeReadBack() = diesAfterTheWrite(canRead = false, notHigher = NotHigher.IGNORED)

    @Test
    fun theSameWhenNothingCanBeReadBackAndANotHigherVersionIsWrittenAnyway() =
        diesAfterTheWrite(
            canRead = false,
            notHigher = NotHigher.WRITTEN,
        )

    @Test
    fun aMealChangedAfterTheProcessDiedIsSentAboveTheLostAttempt() =
        runBlocking {
            on()
            val m = log()
            fake.afterChange = { throw Died() }
            runCatching { health.sync() }
            val lost = rec(m)!!
            fake.afterChange = null
            process()
            edit(m, portions = Exact.of(2))
            assertEquals(SyncResult.DONE, health.sync())
            assertTrue(rec(m)!!.version > lost.version)
            assertEquals(x("800"), rec(m)!!.energyKcal)
        }

    @Test
    fun aDeleteTakenBeforeTheProcessDiedIsNotedAndTheRecordStaysGone() =
        runBlocking {
            for (missing in listOf(false, true)) {
                fake.rejectMissingDelete = missing
                for (canRead in listOf(true, false)) {
                    fake.canRead = canRead
                    on()
                    val m = log()
                    health.sync()
                    meals.delete(m.id, 1)
                    fake.afterChange = { throw Died() }
                    assertTrue(runCatching { health.sync() }.exceptionOrNull() is Died)
                    assertNull(rec(m))
                    assertEquals("DELETE", ledger(m)!!.tryOp)
                    fake.afterChange = null
                    process()
                    val result = health.sync()
                    assertNull(rec(m))
                    // Looked at, it is seen to be gone and nothing is sent. Not looked at, the delete is sent again;
                    // if Health Connect refuses a delete of what is not there, that waits and is not sent in a loop.
                    if (canRead || !missing) {
                        assertEquals("canRead=$canRead missing=$missing", SyncResult.DONE, result)
                        assertFalse(ledger(m)!!.pending)
                        assertEquals(Held.NONE.name, ledger(m)!!.hc)
                    } else {
                        assertEquals(SyncResult.FAILED, result)
                        assertEquals("REJECTED", ledger(m)!!.error)
                        val calls = fake.calls.size
                        assertEquals(SyncResult.IDLE, health.sync())
                        assertEquals(calls, fake.calls.size)
                    }
                    health.disable()
                }
            }
        }

    // ---- the permission, and Health Connect itself ------------------------------------------

    @Test
    fun withThePermissionTakenAwayNothingIsSentAndNothingIsLost() =
        runBlocking {
            on()
            val m = log()
            fake.permission = false
            assertEquals(SyncResult.NO_PERMISSION, health.sync())
            assertEquals(0, fake.changes)
            var l = ledger(m)!!
            assertTrue(l.pending)
            // Nothing is held against the meal for it, so it goes the moment the permission is back.
            assertEquals(0, l.failures)
            assertEquals(0, l.retryAt)
            assertEquals(SyncResult.NO_PERMISSION, status().lastResult)
            assertTrue(status().enabled)

            // Taken away between the check and the call.
            fake.permission = true
            fake.failures += HealthError.NO_PERMISSION
            assertEquals(SyncResult.NO_PERMISSION, health.sync())
            l = ledger(m)!!
            assertTrue(l.pending)
            assertEquals(0, l.failures)
            assertEquals(0, l.retryAt)
            assertNull(rec(m))

            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(m))
        }

    @Test
    fun withHealthConnectGoneOrTheAppInTheBackgroundNothingIsSent() =
        runBlocking {
            on()
            val m = log()
            fake.available = HealthAvailability.NEEDS_UPDATE
            assertEquals(SyncResult.UNAVAILABLE, health.sync())
            assertEquals(0, ledger(m)!!.failures)
            fake.available = HealthAvailability.AVAILABLE
            foreground = false
            val calls = fake.calls.size
            assertEquals(SyncResult.BACKGROUND, health.sync())
            assertEquals(SyncResult.BACKGROUND, health.sync(manual = true))
            assertEquals(calls, fake.calls.size)
            foreground = true
            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(m))
        }

    @Test
    fun aHealthConnectThatSaysYesAndThenRefusesIsNotAskedWithoutEnd() =
        runBlocking {
            // The permission reads as held and every write is refused for want of it. Nothing is held against the meal
            // for that, so only one thing stops the sync being woken by its own notes: a pass that ends where the last
            // one did writes nothing to the ledger.
            on()
            val m = log()
            for (kind in listOf(HealthError.NO_PERMISSION, HealthError.UNAVAILABLE)) {
                fake.always = kind
                health.sync()
                val first = ledger(m)!!
                var woken = 0
                val watch = launch(Dispatchers.Unconfined) { health.marks.drop(1).collect { woken++ } }
                repeat(3) { health.sync() }
                assertEquals(first, ledger(m))
                assertEquals(0, first.failures)
                yield()
                assertEquals("$kind", 0, woken)
                watch.cancel()
            }
            fake.always = null
            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(m))
        }

    @Test
    fun aRecordSomethingElseKeepsWritingHigherIsTriedTwiceAndThenWaits() =
        runBlocking {
            on()
            val m = log()
            fake.outbid = 1_000
            assertEquals(SyncResult.FAILED, health.sync())
            // Once, then once above what was found, and no more.
            assertEquals(2, fake.writes)
            val l = ledger(m)!!
            assertTrue(l.pending)
            assertEquals(HealthShare.RAISED, l.error)
            assertEquals(r.now + 60_000, l.retryAt)
            val calls = fake.calls.size
            repeat(5) { assertEquals(SyncResult.IDLE, health.sync()) }
            assertEquals(calls, fake.calls.size)
            // Left alone, the next try goes above it and stands.
            fake.outbid = 0
            assertEquals(SyncResult.DONE, health.sync(manual = true))
            assertEquals(x("400"), rec(m)!!.energyKcal)
            assertEquals(0, ledger(m)!!.failures)
        }

    // ---- a meal changed while it is being sent ----------------------------------------------

    @Test
    fun aMealEditedWhileItIsBeingSentKeepsItsMarkAndIsSentAgain() =
        runBlocking {
            on()
            val m = log()
            var once = true
            fake.afterChange = {
                if (once) {
                    once = false
                    edit(m, portions = Exact.of(2))
                }
            }
            health.sync()
            // What was sent was the meal as it was; the ledger says so, and that there is more to do.
            val l = ledger(m)!!
            assertTrue(l.pending)
            assertEquals(1, l.hcVersion)
            assertEquals(x("400"), rec(m)!!.energyKcal)
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("800"), rec(m)!!.energyKcal)
            assertEquals(2, ledger(m)!!.hcVersion)
        }

    @Test
    fun aMealDeletedWhileItIsBeingSentDoesNotComeBack() =
        runBlocking {
            on()
            val m = log()
            var once = true
            fake.afterChange = {
                if (once) {
                    once = false
                    meals.delete(m.id, 1)
                }
            }
            health.sync()
            assertTrue(ledger(m)!!.pending)
            assertEquals(SyncResult.DONE, health.sync())
            assertNull(rec(m))
            assertEquals(SyncResult.IDLE, health.sync())
            assertNull(rec(m))
        }

    // ---- removed in Health Connect ----------------------------------------------------------

    @Test
    fun aRecordRemovedInHealthConnectIsNotWrittenAgain() =
        runBlocking {
            on()
            val m = log()
            val other = log("Other")
            health.sync()
            fake.records.remove(cid(m))
            // Nothing has changed here, so nothing looks and nothing is sent.
            assertEquals(SyncResult.IDLE, health.sync())
            edit(m, portions = Exact.of(2))
            assertEquals(SyncResult.DONE, health.sync())
            assertNull(rec(m))
            assertEquals(Held.REMOVED_OUTSIDE.name, ledger(m)!!.hc)
            assertEquals(1, status().removedOutside)
            assertEquals(1, status().shared)
            // Not by another edit, not by a delete and its undo, not by "Share earlier meals".
            edit(m, portions = Exact.of(3))
            val gone = meals.delete(m.id, now(m).version)!!
            meals.restore(gone)
            health.sync()
            assertEquals(0, health.backfillCount(today.toEpochDay(), 90))
            assertEquals(0, health.backfill(today.toEpochDay(), 90))
            health.sync()
            assertNull(rec(m))
            assertEquals(1, fake.records.size)
            assertNotNull(rec(other))
        }

    @Test
    fun whereNothingCanBeReadBackAChangedMealIsWrittenAgainAndAnUnchangedOneNever() =
        runBlocking {
            // The fallback, as the design says it is: a removal in Health Connect cannot be seen.
            fake.canRead = false
            on()
            val m = log()
            val still = log("Still")
            health.sync()
            assertEquals(false, status().verified)
            fake.records.clear()
            assertEquals(SyncResult.IDLE, health.sync())
            edit(m, portions = Exact.of(2))
            health.sync()
            assertNotNull(rec(m))
            assertNull(rec(still))
        }

    @Test
    fun aLookThatShowsNothingOfOursIsNotTakenForEveryRecordHavingBeenRemoved() =
        runBlocking {
            // Reading back is allowed, and empty: not an error, so nothing says it cannot be relied on.
            fake.readsNothing = true
            on()
            val m = log()
            val other = log("Other")
            // The writes are not counted as failed for not being seen...
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(2, fake.records.size)
            assertEquals(false, status().verified)
            assertEquals(0, status().failing)
            // ...and a change is still sent, not held back as "removed in Health Connect".
            edit(m, portions = Exact.of(2))
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("800"), rec(m)!!.energyKcal)
            assertEquals(0, status().removedOutside)
            meals.delete(other.id, 1)
            assertEquals(SyncResult.DONE, health.sync())
            assertNull(rec(other))
            // Once a look does show a record this install wrote, "not there" is believed again.
            fake.readsNothing = false
            edit(m, portions = Exact.of(3))
            health.sync()
            assertEquals(true, status().verified)
            fake.records.remove(cid(m))
            edit(m, portions = Exact.of(4))
            health.sync()
            assertNull(rec(m))
            assertEquals(1, status().removedOutside)
        }

    @Test
    fun beforeAnyRecordOfOursHasBeenSeenNothingIsTakenForRemoved() =
        runBlocking {
            // The ledger says a record is there (an attempt that arrived, noted without a look); the first look of this
            // install finds nothing. Nothing has yet shown that looking works: the change is sent.
            fake.canRead = false
            on()
            val m = log()
            health.sync()
            fake.canRead = true
            fake.readsNothing = true
            edit(m, portions = Exact.of(2))
            health.sync()
            assertEquals(x("800"), rec(m)!!.energyKcal)
            assertEquals(Held.PRESENT.name, ledger(m)!!.hc)
        }

    // ---- turning it off ---------------------------------------------------------------------

    @Test
    fun offNothingIsSentAndOnAgainOnlyWhatWasAlreadySharedIsBroughtUpToDate() =
        runBlocking {
            on()
            val shared = log("Shared")
            val removed = log("Removed")
            health.sync()
            health.disable()
            assertFalse(status().enabled)
            // What was shared stays.
            assertEquals(2, fake.records.size)
            val calls = fake.calls.size

            edit(shared, portions = Exact.of(2))
            meals.delete(removed.id, 1)
            val whileOff = log("While off")
            assertEquals(SyncResult.OFF, health.sync())
            assertEquals(SyncResult.OFF, health.sync(manual = true))
            assertEquals(calls, fake.calls.size)
            assertNull(ledger(whileOff))

            on()
            assertEquals(SyncResult.DONE, health.sync())
            // The record HyperShop wrote is true again; the meal it never shared is still not shared.
            assertEquals(x("800"), rec(shared)!!.energyKcal)
            assertNull(rec(removed))
            assertNull(rec(whileOff))
            assertEquals(1, fake.records.size)
        }

    // ---- a restore ---------------------------------------------------------------------------

    @Test
    fun aBackupHoldsNothingOfSharing() =
        runBlocking {
            on()
            log()
            health.sync()
            val backup = r.repo.exportBackup()
            val json = Json.encodeToString(BackupData.serializer(), backup)
            assertFalse(json.contains("health", ignoreCase = true))
            assertFalse(json.contains("hypershop.meal."))
            // On another phone: the meal is there, sharing is off, and nothing is marked or known.
            r.close()
            r.open()
            process()
            assertEquals(emptyList<String>(), r.repo.restoreBackup(backup, marker()))
            assertEquals(1, r.db.dao().allMealLog().size)
            assertFalse(status().enabled)
            assertNull(status().stoppedBy)
            assertTrue(r.db.dao().allHealthLedger().isEmpty())
            assertEquals(SyncResult.OFF, health.sync())
        }

    @Test
    fun restoringAnOlderBackupTurnsSharingOffAndSendsNothing() =
        runBlocking {
            on()
            val a = log("A")
            health.sync()
            val older = r.repo.exportBackup()
            r.now += 3_600_000
            edit(a, portions = Exact.of(2))
            val b = log("B")
            health.sync()
            val newer = rec(a)!!
            val inHealthConnect = HashMap(fake.records)
            // Something marked and not yet sent when the restore comes.
            edit(a, portions = Exact.of(3))
            val calls = fake.calls.size

            r.now += 3_600_000
            assertEquals(emptyList<String>(), r.repo.restoreBackup(older, marker()))
            assertFalse(status().enabled)
            assertEquals(HealthShare.STOPPED_BY_RESTORE, status().stoppedBy)
            assertEquals(0, status().waiting)
            assertEquals(SyncResult.OFF, health.sync())
            assertEquals(calls, fake.calls.size)
            // Health Connect is as it was: the newer A, and B, which the backup has never heard of.
            assertEquals(inHealthConnect, fake.records)

            // Turned on again: still nothing is sent for the restore's sake.
            on()
            assertNull(status().stoppedBy)
            assertEquals(SyncResult.IDLE, health.sync())
            assertEquals(calls, fake.calls.size)
            assertEquals(inHealthConnect, fake.records)
            assertEquals(0, health.backfillCount(today.toEpochDay(), 90))

            // The restored A is at version 1 again and will be 2 again: the ledger must not take that for the 2 it sent.
            assertEquals(Held.PRESENT.name, ledger(a)!!.hc)
            assertNull(ledger(a)!!.hcVersion)
            // A change made now to the restored meal is sent, above the newer record that was there.
            assertEquals(1, now(a).version)
            edit(a, kcal = "111")
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("111"), rec(a)!!.energyKcal)
            assertTrue(rec(a)!!.version > newer.version)
            assertEquals(inHealthConnect[cid(b)], rec(b))
        }

    @Test
    fun restoringANewerOrAnEmptyBackupSendsNothingEither() =
        runBlocking {
            val empty = r.repo.exportBackup()
            on()
            val a = log("A")
            health.sync()
            val older = r.repo.exportBackup()
            edit(a, portions = Exact.of(2))
            log("B")
            val newer = r.repo.exportBackup()
            // Go back, turn sharing on, then restore the newer one: it has a changed A and a B this phone never sent.
            r.repo.restoreBackup(older, marker())
            on()
            val inHealthConnect = HashMap(fake.records)
            val calls = fake.calls.size
            for (file in listOf(newer, empty)) {
                assertEquals(emptyList<String>(), r.repo.restoreBackup(file, marker()))
                assertFalse(status().enabled)
                assertEquals(HealthShare.STOPPED_BY_RESTORE, status().stoppedBy)
                assertEquals(0, status().waiting)
                on()
                assertEquals(SyncResult.IDLE, health.sync())
                assertEquals(calls, fake.calls.size)
                assertEquals(inHealthConnect, fake.records)
            }
            // The log is empty now; what was shared is still in Health Connect, and the ledger still knows it is.
            assertTrue(r.db.dao().allMealLog().isEmpty())
            assertEquals(1, status().shared)
        }

    @Test
    fun aRestoreWithSharingOffLeavesItOffAndSaysNothing() =
        runBlocking {
            log()
            val backup = r.repo.exportBackup()
            r.repo.restoreBackup(backup, marker())
            assertFalse(status().enabled)
            assertNull(status().stoppedBy)
        }

    @Test
    fun aRestoreWhileAMealIsBeingSentLeavesNothingMarked() =
        runBlocking {
            val empty = r.repo.exportBackup()
            on()
            val m = log()
            fake.afterChange = { r.repo.restoreBackup(empty, marker()) }
            health.sync()
            fake.afterChange = null
            assertFalse(status().enabled)
            assertEquals(0, status().waiting)
            // What was sent is known to be there; it is not removed because the log no longer has the meal.
            assertEquals(Held.PRESENT.name, ledger(m)!!.hc)
            on()
            assertEquals(SyncResult.IDLE, health.sync())
            assertNotNull(rec(m))
        }

    // ---- another install ---------------------------------------------------------------------

    @Test
    fun aDatabaseThatTurnsUpOnAnotherInstallHasSharingOffAndAnEmptyLedger() =
        runBlocking {
            on()
            val m = log()
            health.sync()
            // A system restore, a transfer, a reinstall: the database arrives, this phone's marker file does not.
            assertTrue(r.repo.checkEpoch(marker()))
            assertFalse(status().enabled)
            assertNull(status().stoppedBy)
            assertTrue(r.db.dao().allHealthLedger().isEmpty())
            assertEquals(SyncResult.OFF, health.sync())
            assertNotNull(rec(m))
        }

    @Test
    fun afterAReinstallAChangeGoesAboveARecordTheOldInstallLeftAndADeleteRemovesIt() =
        runBlocking {
            on()
            val m = log()
            val d = log("To delete")
            health.sync()
            r.repo.checkEpoch(marker())
            // The old install's records are still in Health Connect, one under a version this install could not reach.
            val stale = rec(m)!!.copy(version = Long.MAX_VALUE / 4, energyKcal = x("999"))
            fake.records[cid(m)] = stale
            on()
            assertEquals(SyncResult.IDLE, health.sync())
            assertEquals(stale, rec(m))

            edit(m, portions = Exact.of(2))
            meals.delete(d.id, 1)
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(x("800"), rec(m)!!.energyKcal)
            assertEquals(stale.version + 1, rec(m)!!.version)
            assertNull(rec(d))
            // And the next change goes above that again.
            edit(m, portions = Exact.of(3))
            health.sync()
            assertEquals(stale.version + 2, rec(m)!!.version)
            assertEquals(x("1200"), rec(m)!!.energyKcal)
        }

    @Test
    fun aHigherVersionThatAppearsBetweenTheLookAndTheWriteIsFoundAndWrittenOver() =
        runBlocking {
            on()
            val m = log()
            // Not there at the look, there at the write (another copy of the app got in first), under a higher version.
            fake.failures += HealthError.TRANSIENT
            assertEquals(SyncResult.FAILED, health.sync())
            val stale = HealthRecord(cid(m), Long.MAX_VALUE / 4, m.at.instant.toEpochMilli(), 0, energyKcal = x("999"))
            val real = fake.refuses
            var first = true
            fake.refuses = {
                if (first) {
                    first = false
                    fake.records[cid(m)] = stale
                }
                real(it)
            }
            assertEquals(SyncResult.DONE, health.sync(manual = true))
            assertEquals(x("400"), rec(m)!!.energyKcal)
            assertEquals(stale.version + 1, rec(m)!!.version)
            assertFalse(ledger(m)!!.pending)
        }

    // ---- "Share earlier meals" --------------------------------------------------------------

    @Test
    fun shareEarlierMealsIsBoundedAndWritesOnlyWhereNothingIs() =
        runBlocking {
            val old = log("Forty days", at = at(today.minusDays(40)))
            val ten = log("Ten days", at = at(today.minusDays(10)))
            val six = log("Six days", at = at(today.minusDays(6)))
            val seven = log("Seven days", at = at(today.minusDays(7)))
            val none =
                (
                    meals.log(
                        LogRequest(
                            "meal-bf-none",
                            other("No figures", null, null),
                            at(),
                            Exact.ONE,
                            meals.preview(other("No figures", null, null))!!,
                        ),
                    ) as LogResult.Logged
                ).meal
            val gone = log("Deleted")
            meals.delete(gone.id, 1)
            val day = today.toEpochDay()
            // Off: nothing can be marked.
            assertEquals(0, health.backfill(day, 30))
            on()
            assertEquals(SyncResult.IDLE, health.sync())
            assertTrue(fake.records.isEmpty())
            // The last 7 days are today and the six before.
            assertEquals(2, health.backfillCount(day, 7))
            assertEquals(4, health.backfillCount(day, 30))
            assertEquals(5, health.backfillCount(day, 90))
            assertTrue(runCatching { health.backfillCount(day, 365) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { health.backfill(day, 91) }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(0, status().waiting)

            // A record for one of them is there already (an earlier install's): it is not written over.
            val there = HealthRecord(cid(ten), 5, ten.at.instant.toEpochMilli(), 0, energyKcal = x("123"))
            fake.records[cid(ten)] = there
            assertEquals(4, health.backfill(day, 30))
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(setOf(cid(ten), cid(six), cid(seven)), fake.records.keys)
            assertEquals(there, rec(ten))
            assertNull(ledger(ten)!!.hcVersion)
            assertEquals(Held.PRESENT.name, ledger(ten)!!.hc)
            assertEquals("NO_FIGURES", ledger(none)!!.skipped)
            assertNull(rec(old))
            assertNull(rec(gone))
            // Asked again, there is nothing more to mark in that range; a wider one has the one older meal.
            assertEquals(0, health.backfill(day, 30))
            assertEquals(1, health.backfill(day, 90))
            health.sync()
            assertNotNull(rec(old))
            // A change made to the one that was left alone is a change: it is written, above what was there.
            edit(ten, portions = Exact.of(2))
            health.sync()
            assertEquals(x("800"), rec(ten)!!.energyKcal)
            assertTrue(rec(ten)!!.version > there.version)
        }

    @Test
    fun shareEarlierMealsNeverRemovesAndMarksNoMoreThanItsLimit() =
        runBlocking {
            // A meal with nothing to share, and a record of it there from before: left as it is.
            val none =
                (
                    meals.log(
                        LogRequest(
                            "meal-bf-keep",
                            other("No figures", null, null),
                            at(),
                            Exact.ONE,
                            meals.preview(other("No figures", null, null))!!,
                        ),
                    ) as LogResult.Logged
                ).meal
            val there = HealthRecord(cid(none), 5, none.at.instant.toEpochMilli(), 0, energyKcal = x("123"))
            fake.records[cid(none)] = there
            on()
            assertEquals(1, health.backfill(today.toEpochDay(), 7))
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(there, rec(none))
            assertEquals(0, fake.deletes)
            assertEquals(500, HealthShare.MAX_BACKFILL)
        }

    // ---- "Remove from Health Connect" -------------------------------------------------------

    @Test
    fun removeDeletesHyperShopsRecordsByIdAndNothingElseAndTurnsSharingOff() =
        runBlocking {
            on()
            val a = log("A")
            val b = log("B")
            val outside = log("Removed outside")
            health.sync()
            val waiting = log("Waiting")
            fake.records.remove(cid(outside))
            // An earlier install's record the ledger has never heard of, and one that is not a meal record at all.
            val orphan =
                HealthRecord(HealthContract.clientRecordId("11111111-1111-4111-8111-111111111111"), 3, 1_000_000, 0, energyKcal = x("1"))
            val notOurs = HealthRecord("something.else.entirely", 3, 2_000_000, 0, energyKcal = x("1"))
            fake.records[orphan.clientRecordId] = orphan
            fake.records[notOurs.clientRecordId] = notOurs

            val result = health.removeAll()
            assertNull(result.error)
            assertTrue(result.looked)
            assertEquals(3, result.removed)
            assertEquals(setOf(notOurs.clientRecordId), fake.records.keys)
            assertFalse(status().enabled)
            assertEquals(0, status().shared)
            assertEquals(0, status().waiting)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.NONE.name, ledger(b)!!.hc)
            // The one that was already gone is noted as removed there, so nothing writes it again.
            assertEquals(Held.REMOVED_OUTSIDE.name, ledger(outside)!!.hc)
            assertFalse(ledger(waiting)!!.pending)
            // Every delete named ids; none was of a range.
            assertTrue(fake.calls.filter { it.startsWith("delete") }.all { it == "delete 3" })

            // Starting over: on, and "Share earlier meals" writes what is in the log again.
            on()
            assertEquals(3, health.backfill(today.toEpochDay(), 7))
            health.sync()
            assertEquals(setOf(cid(a), cid(b), cid(waiting), notOurs.clientRecordId), fake.records.keys)
        }

    @Test
    fun removeWhereNothingCanBeReadBackDeletesWhatTheLedgerKnowsAndSaysItDidNotLook() =
        runBlocking {
            fake.canRead = false
            fake.rejectMissingDelete = true
            on()
            val a = log("A")
            val b = log("B")
            health.sync()
            val orphan =
                HealthRecord(HealthContract.clientRecordId("11111111-1111-4111-8111-111111111111"), 3, 1_000_000, 0, energyKcal = x("1"))
            fake.records[orphan.clientRecordId] = orphan
            // One the ledger believes is there and is not: the delete of it is refused, and passed over.
            fake.records.remove(cid(b))
            val result = health.removeAll()
            assertNull(result.error)
            assertFalse(result.looked)
            assertEquals(1, result.removed)
            assertNull(rec(a))
            assertEquals(setOf(orphan.clientRecordId), fake.records.keys)
            assertEquals(0, status().shared)
        }

    @Test
    fun removeWithoutThePermissionRemovesNothingAndStillTurnsSharingOff() =
        runBlocking {
            on()
            val a = log("A")
            health.sync()
            fake.permission = false
            val result = health.removeAll()
            assertEquals(HealthError.NO_PERMISSION, result.error)
            assertEquals(0, result.removed)
            assertNotNull(rec(a))
            assertFalse(status().enabled)
            assertEquals(1, status().shared)
            // Interrupted half way: what went is noted, and the rest can be asked for again.
            fake.permission = true
            on()
            log("B")
            health.sync()
            fake.failures += HealthError.TRANSIENT
            assertEquals(HealthError.TRANSIENT, health.removeAll().error)
            assertEquals(2, fake.records.size)
            assertEquals(2, health.removeAll().removed)
            assertTrue(fake.records.isEmpty())
        }

    // ---- many at once ------------------------------------------------------------------------

    @Test
    fun manyMealsGoInBoundedBatchesAndOneHealthConnectRefusesHoldsUpNoOther() =
        runBlocking {
            on()
            val all = (0 until 120).map { log("Meal $it", at = at(today.minusDays((it % 30).toLong()), LocalTime.of(8 + it % 5, it % 60))) }
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(listOf("upsert 50", "upsert 50", "upsert 20"), fake.calls.filter { it.startsWith("upsert") })
            assertEquals(120, fake.records.size)
            assertEquals(120, status().shared)

            // One record Health Connect will not take, among forty changed.
            val poison = all[7]
            fake.refuses = { it.clientRecordId == cid(poison) }
            fake.calls.clear()
            for (m in all.take(40)) edit(m, portions = Exact.of(2))
            assertEquals(SyncResult.FAILED, health.sync())
            for (m in all.take(40)) {
                if (m.id == poison.id) {
                    assertEquals(x("400"), rec(m)!!.energyKcal)
                    assertEquals("REJECTED", ledger(m)!!.error)
                    assertTrue(ledger(m)!!.pending)
                    assertEquals(r.now + 60_000, ledger(m)!!.retryAt)
                } else {
                    assertEquals(m.name, x("800"), rec(m)!!.energyKcal)
                    assertFalse(ledger(m)!!.pending)
                }
            }
            // The batch once, then each on its own: bounded, and not again until its time.
            assertEquals(41, fake.writes)
            fake.calls.clear()
            assertEquals(SyncResult.IDLE, health.sync())
            assertTrue(fake.calls.isEmpty())
            fake.refuses = { false }
            assertEquals(SyncResult.DONE, health.sync(manual = true))
            assertEquals(x("800"), rec(poison)!!.energyKcal)
        }

    @Test
    fun aPassSendsNoMoreThanItsLimitAndTheRestWaitsForTheNext() =
        runBlocking {
            on()
            repeat(510) { log("Meal $it", at = at(today.minusDays((it % 60).toLong()), LocalTime.of(it % 12, it % 60))) }
            // Not a failure: there is more, and the next pass goes on with it.
            assertEquals(SyncResult.MORE, health.sync())
            assertEquals(0, status().failing)
            assertEquals(500, fake.records.size)
            assertEquals(10, status().waiting)
            assertEquals(SyncResult.DONE, health.sync())
            assertEquals(510, fake.records.size)
        }

    // ---- nothing else moves -----------------------------------------------------------------

    @Test
    fun sharingChangesNothingOfTheListOrTheMealLog() =
        runBlocking {
            val key = r.save("Cake", "400g plain flour", "100g butter")
            r.repo.putInFreezer("Cake", 3, today, key)
            on()
            val dump = r.dump()
            val rev = r.repo.epochAndRev()
            val m = log()
            val rows = r.db.dao().allMealLog()
            health.sync()
            edit(m, portions = Exact.of(2))
            health.sync()
            health.backfill(today.toEpochDay(), 90)
            health.removeAll()
            assertEquals(dump, r.dump())
            assertEquals(rev, r.repo.epochAndRev())
            assertEquals(rows.map { it.id }, r.db.dao().allMealLog().map { it.id })
        }
}
