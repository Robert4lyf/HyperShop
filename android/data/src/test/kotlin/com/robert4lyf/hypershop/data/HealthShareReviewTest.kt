package com.robert4lyf.hypershop.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.health.HealthPlanner
import com.robert4lyf.hypershop.core.health.HealthRecord
import com.robert4lyf.hypershop.core.health.Held
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * The review of 75d623a: what it found in the sync, each as the test that failed before the fix. Nothing is sent once
 * consent, the foreground, the permission or the log it was read from has gone, however far a pass has got; nothing
 * is written over or deleted that is not the very record this install last wrote; "Remove" forgets only what it saw
 * go; and a record's id is a meal's UUID and nothing else.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HealthShareReviewTest {
    @get:Rule val r = DbRule()

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val fake = FakeHealthStore()
    private var foreground = true
    private var ids = 0
    private val meals get() = MealLog(r.repo)
    private lateinit var health: HealthShare

    @Before
    fun up() {
        r.now = today.atTime(13, 0).atZone(london).toInstant().toEpochMilli()
        health = HealthShare(r.repo, fake) { foreground }
    }

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private fun at(
        day: LocalDate = today,
        time: LocalTime = LocalTime.of(12, 0),
    ) = EatenAt.of(day, time, london)

    private fun other(
        name: String,
        kcal: String?,
    ) = MealSource.Other(name, mapOf(Nutrient.ENERGY to kcal?.let(::x)))

    /** Ids as the app makes them: a UUID. */
    private fun uuid() = "00000000-0000-4000-8000-%012d".format(ids++)

    private suspend fun log(
        name: String = "Soup",
        kcal: String? = "400",
        at: EatenAt = at(),
    ): LoggedMeal {
        val source = other(name, kcal)
        return (meals.log(LogRequest(uuid(), source, at, Exact.ONE, meals.preview(source)!!)) as LogResult.Logged).meal
    }

    private suspend fun now(m: LoggedMeal) = meals.meal(m.id)!!

    private suspend fun edit(
        m: LoggedMeal,
        portions: Exact = m.portions,
        at: EatenAt = m.at,
        kcal: String? = "400",
    ): LoggedMeal = meals.edit(m.id, now(m).version, MealEdit(at, portions, other(m.name, kcal)))!!

    private fun cid(m: LoggedMeal) = HealthContract.clientRecordId(m.id)!!

    private fun rec(m: LoggedMeal): HealthRecord? = fake.records[cid(m)]

    private suspend fun ledger(m: LoggedMeal) = r.db.dao().healthLedger(m.id)

    private suspend fun status() = health.status.first()

    private suspend fun on() = assertTrue(health.enable())

    private fun marker() =
        EpochMarker(
            File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "hr-${System.nanoTime()}"),
        )

    /** [block], the first time it is asked for and never again. */
    private fun once(block: suspend () -> Unit): suspend () -> Unit {
        var done = false
        return {
            if (!done) {
                done = true
                block()
            }
        }
    }

    /** A record that is there already and is not this install's doing: another version, other figures. */
    private fun foreign(
        m: LoggedMeal,
        version: Long = 5,
        end: Long = m.at.instant.toEpochMilli(),
    ) = HealthRecord(cid(m), version, end, 0, energyKcal = x("999")).also { fake.records[it.clientRecordId] = it }

    /** Reading back has been seen to work: a meal logged now, shared, and found there. */
    private suspend fun proven() {
        log("Proof", at = at(time = LocalTime.of(7, 0)))
        assertEquals(SyncResult.DONE, health.sync())
        assertEquals(true, status().verified)
        fake.calls.clear()
        fake.sent.clear()
        fake.deleted.clear()
    }

    // ==== 1. nothing is sent once the ground it stood on has gone ==============================

    @Test
    fun aRestoreDuringTheLookSendsNothingOfTheLogThatWas() =
        runBlocking {
            val empty = r.repo.exportBackup()
            on()
            log()
            fake.onOwn = once { r.repo.restoreBackup(empty, marker()) }
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertTrue(fake.records.isEmpty())
            assertFalse(status().enabled)
            assertEquals(0, status().waiting)
        }

    @Test
    fun aRestoreOfTheVerySameMealsDuringTheLookStillSendsNothing() =
        runBlocking {
            on()
            val m = log()
            // The file holds the meal exactly as it is: after the restore its row is the row the pass read.
            val same = r.repo.exportBackup()
            fake.onOwn = once { assertEquals(emptyList<String>(), r.repo.restoreBackup(same, marker())) }
            assertEquals(SyncResult.OFF, health.sync())
            assertEquals(now(m).version, 1)
            // The meal is the same; the consent to share it is not there any more.
            assertTrue(fake.sent.isEmpty())
            assertFalse(status().enabled)
        }

    @Test
    fun aLogRestoredAndTheSwitchOnAgainDuringTheLookStillSendsNothingOfThePassThatWas() =
        runBlocking {
            on()
            log()
            val same = r.repo.exportBackup()
            fake.onOwn =
                once {
                    r.repo.restoreBackup(same, marker())
                    // The switch on again, the meal's row the same: only that it is another log tells the pass to stop.
                    r.db.dao().putHealthSharing(r.db.dao().healthSharing()!!.copy(enabled = true))
                }
            assertEquals(SyncResult.OFF, health.sync())
            assertTrue(fake.sent.isEmpty())
            // Nothing of the restored log was marked, so nothing of it is sent by the next pass either.
            health.sync(manual = true)
            assertTrue(fake.sent.isEmpty())
        }

    @Test
    fun theAppLeavingTheScreenAsThePermissionIsAskedAboutSendsNothing() =
        runBlocking {
            on()
            fake.onCanWrite = null
            val m = log()
            // The pass has looked, decided, and is about to send: the last thing before the call is this question.
            var n = 0
            fake.onCanWrite = { if (++n == 2) foreground = false }
            assertEquals(SyncResult.BACKGROUND, health.sync())
            assertTrue(fake.sent.isEmpty())
            assertNull(ledger(m)!!.tryOp)
            foreground = true
            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(m))
        }

    @Test
    fun theAppLeavingTheScreenDuringTheLookSendsNothing() =
        runBlocking {
            on()
            val m = log()
            fake.onOwn = once { foreground = false }
            assertEquals(SyncResult.BACKGROUND, health.sync())
            assertTrue(fake.sent.isEmpty())
            // Nothing is held against the meal, and it goes when the app is back.
            assertEquals(0, ledger(m)!!.failures)
            foreground = true
            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(m))
        }

    @Test
    fun thePermissionGoingDuringTheLookIsSeenBeforeAnythingIsSubmitted() =
        runBlocking {
            on()
            val m = log()
            fake.onOwn = once { fake.permission = false }
            assertEquals(SyncResult.NO_PERMISSION, health.sync())
            // Not submitted and refused: not submitted.
            assertTrue(fake.sent.isEmpty())
            assertEquals(0, fake.changes)
            assertTrue(ledger(m)!!.pending)
            assertEquals(0, ledger(m)!!.failures)
        }

    @Test
    fun aMealEditedDuringTheLookIsNeverSentAsItWas() =
        runBlocking {
            on()
            val m = log()
            fake.onOwn = once { edit(m, portions = Exact.of(2)) }
            health.sync()
            health.sync()
            // 400 kcal was the meal when the pass read it. It is never what Health Connect is given.
            assertEquals(listOf(x("800")), fake.sent.map { it.energyKcal })
            assertEquals(x("800"), rec(m)!!.energyKcal)
            assertFalse(ledger(m)!!.pending)
        }

    @Test
    fun aMealDeletedDuringTheLookIsNeverSent() =
        runBlocking {
            on()
            val m = log()
            fake.onOwn = once { meals.delete(m.id, 1) }
            health.sync()
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertTrue(fake.deleted.isEmpty())
            assertNull(rec(m))
        }

    @Test
    fun aRestoreBetweenTheDeletesAndTheWritesStopsTheWrites() =
        runBlocking {
            val empty = r.repo.exportBackup()
            on()
            val gone = log("Gone", at = at(time = LocalTime.of(9, 0)))
            health.sync()
            meals.delete(gone.id, 1)
            log("New")
            fake.sent.clear()
            // The deletes go first; as Health Connect takes them, a backup is restored.
            fake.afterChange = once { r.repo.restoreBackup(empty, marker()) }
            health.sync()
            assertEquals(listOf(cid(gone)), fake.deleted)
            assertTrue(fake.sent.isEmpty())
            // What Health Connect had already taken is noted as it is: that record is gone.
            assertEquals(Held.NONE.name, ledger(gone)!!.hc)
            assertFalse(ledger(gone)!!.pending)
        }

    @Test
    fun aRestoreWhileRecordsGoOneByOneStopsTheRestAndWhatWentIsNoted() =
        runBlocking {
            val empty = r.repo.exportBackup()
            on()
            val refused = log("Refused", at = at(time = LocalTime.of(8, 0)))
            val taken = log("Taken", at = at(time = LocalTime.of(9, 0)))
            val never = log("Never", at = at(time = LocalTime.of(10, 0)))
            fake.refuses = { it.clientRecordId == cid(refused) }
            // The three together are refused, so each goes on its own; the restore lands as the second is taken.
            fake.afterChange = once { r.repo.restoreBackup(empty, marker()) }
            health.sync()
            assertNotNull(rec(taken))
            assertNull(rec(never))
            assertFalse(fake.sent.drop(3).any { it.clientRecordId == cid(never) })
            val l = ledger(taken)!!
            assertEquals(Held.PRESENT.name, l.hc)
            assertEquals(rec(taken)!!.version, l.hcExport)
            assertNull(l.hcVersion)
            assertFalse(l.pending)
        }

    @Test
    fun aRestoreAfterTheFirstFiftyStopsTheNextFifty() =
        runBlocking {
            val empty = r.repo.exportBackup()
            on()
            repeat(60) { log("Meal $it", at = at(today.minusDays((it % 20).toLong()), LocalTime.of(8 + it % 5, it % 60))) }
            fake.afterChange = once { r.repo.restoreBackup(empty, marker()) }
            health.sync()
            assertEquals(listOf("upsert 50"), fake.calls.filter { it.startsWith("upsert") })
            assertEquals(50, fake.records.size)
            assertEquals(50, status().shared)
            assertEquals(0, status().waiting)
        }

    @Test
    fun aLogRestoredAndSharingTurnedOnAgainUnderAPassIsNotTakenForTheLogItRead() =
        runBlocking {
            on()
            val m = log()
            // The file has the same meal at the same version, saying something else: a version number proves nothing.
            val backup = r.repo.exportBackup()
            val file = backup.copy(mealLog = backup.mealLog.map { it.copy(portions = "2") })
            fake.afterChange =
                once {
                    assertEquals(emptyList<String>(), r.repo.restoreBackup(file, marker()))
                    // As if the switch were on again before the pass had finished.
                    r.db.dao().putHealthSharing(r.db.dao().healthSharing()!!.copy(enabled = true))
                }
            health.sync()
            // What was sent is the old log's 400 kcal. It is there, and is not this log's meal at version 1.
            assertEquals(x("400"), rec(m)!!.energyKcal)
            assertEquals(1, now(m).version)
            val l = ledger(m)!!
            assertEquals(Held.PRESENT.name, l.hc)
            assertNull(l.hcVersion)
            assertFalse(l.pending)
        }

    // ==== 2. nothing is written over or deleted that is not this install's own last write ======

    @Test
    fun shareEarlierMealsWritesNothingWhereItCannotLook() =
        runBlocking {
            val m = log()
            val there = foreign(m)
            fake.canRead = false
            on()
            assertEquals(1, health.backfill(today.toEpochDay(), 7))
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertEquals(there, rec(m))
            // It is said, it is not counted as waiting to be sent, and it is not tried again on its own.
            assertEquals(1, status().unverified)
            assertEquals(0, status().waiting)
            assertEquals(0, status().failing)
            assertEquals(HealthPlanner.UNVERIFIED, ledger(m)!!.skipped)
            val calls = fake.calls.size
            repeat(3) { assertEquals(SyncResult.IDLE, health.sync()) }
            assertEquals(calls, fake.calls.size)
            // "Sync now" looks again, and is none the wiser.
            health.sync(manual = true)
            assertTrue(fake.sent.isEmpty())
            assertEquals(1, status().unverified)
            // Once it can look, it sees the record that was there all along, and leaves it.
            fake.canRead = true
            health.sync(manual = true)
            assertTrue(fake.sent.isEmpty())
            assertEquals(there, rec(m))
            assertEquals(0, status().unverified)
            assertEquals(Held.PRESENT.name, ledger(m)!!.hc)
            assertNull(ledger(m)!!.hcVersion)
        }

    @Test
    fun earlierMealsWaitOnlyUntilALookHasShownARecordOfOurs() =
        runBlocking {
            // A new install and an empty Health Connect: a look that finds nothing cannot yet be told from one that
            // is shown nothing.
            val m = log("Earlier", at = at(today.minusDays(2)))
            on()
            assertEquals(1, health.backfill(today.toEpochDay(), 7))
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertEquals(1, status().unverified)
            // A meal logged now is this install's own and needs no look. Once it is seen there, looks are believed,
            // and what was waiting for that goes in the same pass.
            val now = log("Now")
            assertEquals(SyncResult.DONE, health.sync())
            assertNotNull(rec(now))
            assertNotNull(rec(m))
            assertEquals(0, status().unverified)
            assertEquals(true, status().verified)
            assertTrue(ledger(m)!!.owned)
        }

    @Test
    fun aMealLoggedNowIsSharedWhereNothingCanBeSeenAndOneFromBeforeIsNot() =
        runBlocking {
            fake.canRead = false
            val before = log("Before")
            on()
            val fresh = log("Fresh")
            edit(before, portions = Exact.of(2))
            health.sync()
            // Its id was made here, with sharing on: nothing can be under it but what this install writes.
            assertNotNull(rec(fresh))
            assertTrue(ledger(fresh)!!.owned)
            // The other was here before sharing was on. Nothing says what is under its id, and it cannot be looked at.
            assertNull(rec(before))
            assertFalse(ledger(before)!!.owned)
            assertEquals(1, status().unverified)
            // The fresh one is kept true as ever, unseen.
            edit(fresh, portions = Exact.of(2))
            health.sync()
            assertEquals(x("800"), rec(fresh)!!.energyKcal)
        }

    @Test
    fun shareEarlierMealsWritesNothingWhereALookShowsNothingOfOurs() =
        runBlocking {
            val m = log()
            val there = foreign(m)
            fake.readsNothing = true
            on()
            assertEquals(1, health.backfill(today.toEpochDay(), 7))
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertEquals(there, rec(m))
        }

    @Test
    fun shareEarlierMealsFindsARecordThatIsNotWhereTheMealNowIs() =
        runBlocking {
            val m = log()
            // The record of it is ten days back: the meal's time was changed on an install that is gone.
            val there = foreign(m, end = at(today.minusDays(10)).instant.toEpochMilli())
            on()
            proven()
            assertEquals(1, health.backfill(today.toEpochDay(), 7))
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertEquals(there, rec(m))
        }

    @Test
    fun afterAReinstallARecordOfTheOldInstallIsNeitherWrittenOverNorDeleted() =
        runBlocking {
            on()
            val edited = log("Edited", at = at(time = LocalTime.of(9, 0)))
            val deleted = log("Deleted", at = at(time = LocalTime.of(10, 0)))
            health.sync()
            r.repo.checkEpoch(marker())
            val before = HashMap(fake.records)
            on()
            proven()
            edit(edited, portions = Exact.of(2))
            meals.delete(deleted.id, 1)
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertTrue(fake.deleted.isEmpty())
            assertEquals(before[cid(edited)], rec(edited))
            assertEquals(before[cid(deleted)], rec(deleted))
            // Both are said: two records that are not this install's, left as they are.
            assertEquals(2, status().conflicts)
            assertEquals(0, status().waiting)
            assertEquals(HealthPlanner.CONFLICT, ledger(edited)!!.skipped)
            // And "Share earlier meals" does not offer to write over them.
            assertEquals(0, health.backfillCount(today.toEpochDay(), 7))
        }

    @Test
    fun afterARestoreAChangedMealIsNotWrittenOverTheRecordOfTheLogThatWas() =
        runBlocking {
            on()
            val a = log("A")
            health.sync()
            val older = r.repo.exportBackup()
            r.now += 3_600_000
            edit(a, portions = Exact.of(2))
            health.sync()
            val newer = rec(a)!!
            r.now += 3_600_000
            r.repo.restoreBackup(older, marker())
            on()
            // The restored A is the older one. Changing it now does not make it newer than what was shared.
            edit(a, kcal = "111")
            fake.sent.clear()
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertEquals(newer, rec(a))
            val gone = meals.delete(a.id, now(a).version)
            assertNotNull(gone)
            health.sync()
            assertTrue(fake.deleted.isEmpty())
            assertEquals(newer, rec(a))
            assertEquals(1, status().conflicts)
        }

    @Test
    fun afterARestoreARecordThatCannotBeSeenIsNotDeletedWithItsMeal() =
        runBlocking {
            fake.canRead = false
            on()
            val a = log("A")
            health.sync()
            val backup = r.repo.exportBackup()
            r.repo.restoreBackup(backup, marker())
            on()
            meals.delete(a.id, now(a).version)
            health.sync()
            // Known to be there, not known to be this log's, and not to be seen: not deleted blind.
            assertTrue(fake.deleted.isEmpty())
            assertNotNull(rec(a))
            assertEquals(1, status().unverified)
        }

    @Test
    fun aRestoreMakesItAnotherLog() =
        runBlocking {
            on()
            log()
            health.sync()
            val was = r.db.dao().healthSharing()!!.generation
            r.repo.restoreBackup(r.repo.exportBackup(), marker())
            assertEquals(was + 1, r.db.dao().healthSharing()!!.generation)
            assertTrue(r.db.dao().allHealthLedger().none { it.owned || it.hcVersion != null || it.tryVersion != null })
            // And so does the database turning up on another install.
            r.repo.checkEpoch(marker())
            assertEquals(was + 2, r.db.dao().healthSharing()!!.generation)
        }

    @Test
    fun aRecordThatIsNotTheOneLastWrittenIsNeitherWrittenOverNorDeleted() =
        runBlocking {
            on()
            val edited = log("Edited", at = at(time = LocalTime.of(9, 0)))
            val deleted = log("Deleted", at = at(time = LocalTime.of(10, 0)))
            health.sync()
            // Each is now another record than the one this install wrote: higher for one, lower for the other.
            val higher = foreign(edited, version = rec(edited)!!.version + 7)
            val lower = foreign(deleted, version = 3)
            fake.sent.clear()
            edit(edited, portions = Exact.of(2))
            meals.delete(deleted.id, 1)
            health.sync()
            assertTrue(fake.sent.isEmpty())
            assertTrue(fake.deleted.isEmpty())
            assertEquals(higher, rec(edited))
            assertEquals(lower, rec(deleted))
            assertEquals(2, status().conflicts)
            // Not shared, and not said to be: neither is counted as waiting, or as up to date with its meal.
            assertEquals(0, status().waiting)
            assertNull(ledger(edited)!!.hcVersion)
            assertNull(ledger(deleted)!!.hcVersion)
        }

    @Test
    fun aHigherVersionThatAppearsAsTheWriteGoesIsLeftAndTheWriteIsNotCalledDone() =
        runBlocking {
            on()
            proven()
            val m = log()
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
            health.sync()
            health.sync(manual = true)
            // Sent once, not taken, and not sent again above what was found.
            assertEquals(1, fake.sent.size)
            assertEquals(stale, rec(m))
            val l = ledger(m)!!
            assertNull(l.hcVersion)
            assertFalse(l.owned)
            assertFalse(l.pending)
            assertEquals(HealthPlanner.CONFLICT, l.skipped)
            assertEquals(stale.version, l.hcExport)
            assertEquals(1, status().conflicts)
        }

    @Test
    fun aVersionThatCannotBeGoneAboveIsNotWrappedRound() =
        runBlocking {
            on()
            val m = log()
            health.sync()
            // The record this install wrote, as high as a version goes.
            val top = rec(m)!!.copy(version = Long.MAX_VALUE)
            fake.records[cid(m)] = top
            r.db.dao().putHealthLedger(ledger(m)!!.copy(hcExport = Long.MAX_VALUE))
            fake.sent.clear()
            edit(m, portions = Exact.of(2))
            health.sync()
            // Nothing below it is sent as though it were above it.
            assertTrue(fake.sent.none { it.version < 0 })
            assertTrue(fake.sent.isEmpty())
            assertEquals(top, rec(m))
            assertEquals(1, status().conflicts)
        }

    // ==== 3. "Remove" forgets only what it saw go ==============================================

    @Test
    fun removeWhereALookShowsNothingStillDeletesWhatTheLedgerKnowsAndForgetsNothingUnseen() =
        runBlocking {
            fake.readsNothing = true
            on()
            val a = log("A")
            val b = log("B")
            health.sync()
            assertEquals(2, fake.records.size)
            val result = health.removeAll()
            assertNull(result.error)
            // The look found nothing, which proves nothing: what the ledger knows was written is deleted by its id.
            assertTrue(fake.records.isEmpty())
            assertEquals(2, result.removed)
            // And neither is put down as "removed in Health Connect by its owner".
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.NONE.name, ledger(b)!!.hc)
            // Nobody can say that nothing is left: a look that shows nothing of ours did not show these either.
            assertFalse(result.complete)
            assertEquals(0, result.retained)
            assertEquals(0, status().removedOutside)
        }

    @Test
    fun removeWhereItCannotLookSaysItCouldNotCheck() =
        runBlocking {
            fake.canRead = false
            on()
            val a = log("A")
            health.sync()
            val result = health.removeAll()
            assertNull(result.error)
            assertNull(rec(a))
            assertEquals(1, result.removed)
            assertFalse(result.complete)
        }

    @Test
    fun removeThatIsSeenToLeaveSomethingKeepsItInTheLedgerAndIsNotComplete() =
        runBlocking {
            on()
            val a = log("A")
            val b = log("B")
            health.sync()
            // Health Connect takes the delete of B and B is still there afterwards.
            val kept = rec(b)!!
            fake.afterChange = once { fake.records[cid(b)] = kept }
            val result = health.removeAll()
            assertNull(result.error)
            assertFalse(result.complete)
            assertEquals(1, result.removed)
            assertEquals(1, result.retained)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(b)!!.hc)
            // Asked again, it goes, and this time it is seen to.
            val again = health.removeAll()
            assertTrue(again.complete)
            assertEquals(1, again.removed)
            assertTrue(fake.records.isEmpty())
        }

    @Test
    fun removeKeepsTheLedgerOfARecordHealthConnectWouldNotDelete() =
        runBlocking {
            fake.canRead = false
            fake.rejectMissingDelete = true
            on()
            val a = log("A")
            val b = log("B")
            health.sync()
            // B's record is not there, and a delete of what is not there is refused: nothing says what became of it.
            fake.records.remove(cid(b))
            val result = health.removeAll()
            assertNull(rec(a))
            assertEquals(1, result.removed)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(b)!!.hc)
            assertFalse(result.complete)
            assertEquals(1, result.retained)
        }

    @Test
    fun removeDeletesWhatItFindsAndWhatTheLedgerKnowsTogetherAndNothingElse() =
        runBlocking {
            fake.rejectMissingDelete = true
            on()
            val a = log("A")
            health.sync()
            // Found and not known: an earlier install's. Known and not found: a write the ledger noted that never arrived.
            val orphan =
                HealthRecord(HealthContract.clientRecordId("11111111-1111-4111-8111-111111111111")!!, 3, 1_000_000, 0, energyKcal = x("1"))
            fake.records[orphan.clientRecordId] = orphan
            val ghost = log("Ghost")
            r.db.dao().putHealthLedger(ledger(ghost)!!.copy(tryOp = "UPSERT", tryVersion = 1, tryExport = 7))
            // Not a meal record at all, and never named.
            val notOurs = HealthRecord("something.else.entirely", 3, 2_000_000, 0, energyKcal = x("1"))
            fake.records[notOurs.clientRecordId] = notOurs
            val result = health.removeAll()
            assertNull(result.error)
            assertEquals(setOf(notOurs.clientRecordId), fake.records.keys)
            // All three ids were named, and no other; the one that was not there was refused on its own and hurt nothing.
            assertEquals(setOf(cid(a), orphan.clientRecordId, cid(ghost)), fake.deleted.toSet())
            assertEquals(2, result.removed)
            assertEquals(0, result.retained)
            assertTrue(result.complete)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertNull(ledger(ghost)!!.tryOp)
        }

    // ==== 5. the review of 6e62c6d: "Remove" lets each call through too, the one-by-one ones included ==========

    /** Three shared meals, the last one's record gone: with a delete of a missing id refused, the three together are refused. */
    private suspend fun threeWithOneMissing(): List<LoggedMeal> {
        fake.rejectMissingDelete = true
        on()
        val all = listOf("A", "B", "C").mapIndexed { i, n -> log(n, at = at(time = LocalTime.of(9 + i, 0))) }
        health.sync()
        fake.records.remove(cid(all[2]))
        fake.calls.clear()
        fake.deleted.clear()
        return all
    }

    private suspend fun assertNothingWentAndNothingIsClaimed(
        result: RemoveResult,
        all: List<LoggedMeal>,
    ) {
        assertFalse(result.complete)
        assertEquals(0, result.removed)
        assertEquals(3, result.retained)
        for (m in all) assertEquals(m.name, Held.PRESENT.name, ledger(m)!!.hc)
        assertFalse(status().enabled)
    }

    @Test
    fun removeSendsNothingMoreOnceTheAppHasLeftTheScreenAfterABatchIsRefused() =
        runBlocking {
            val all = threeWithOneMissing()
            // The app is on the screen when the three are sent together, and gone by the time they are refused.
            var n = 0
            fake.onCanWrite = { if (++n == 2) foreground = false }
            val result = health.removeAll()
            // The one call, refused. None sent singly after it.
            assertEquals(listOf("delete 3"), fake.calls.filter { it.startsWith("delete") })
            assertEquals(HealthError.TRANSIENT, result.error)
            assertNothingWentAndNothingIsClaimed(result, all)
            assertEquals(2, fake.records.size)
            // Back on the screen and asked again, it goes on from what is true.
            foreground = true
            fake.onCanWrite = null
            val again = health.removeAll()
            assertNull(again.error)
            assertEquals(2, again.removed)
            assertTrue(fake.records.isEmpty())
        }

    @Test
    fun removeSendsNothingMoreOnceTheAppHasLeftTheScreenAfterTheFirstSingleCall() =
        runBlocking {
            val (a, b, c) = threeWithOneMissing()
            fake.afterChange = once { foreground = false }
            val result = health.removeAll()
            assertEquals(listOf("delete 3", "delete 1"), fake.calls.filter { it.startsWith("delete") })
            assertEquals(HealthError.TRANSIENT, result.error)
            assertFalse(result.complete)
            // The one Health Connect took is noted as gone; the two never asked about are kept as they were.
            assertNull(rec(a))
            assertNotNull(rec(b))
            assertEquals(1, result.removed)
            assertEquals(2, result.retained)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(b)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(c)!!.hc)
            assertFalse(status().enabled)
            assertEquals(2, status().shared)
        }

    @Test
    fun removeAsksAboutThePermissionBeforeEachSingleCallAndNotOfHealthConnectByTryingIt() =
        runBlocking {
            val (a, b, c) = threeWithOneMissing()
            fake.afterChange = once { fake.permission = false }
            val result = health.removeAll()
            // Not submitted and refused: not submitted.
            assertEquals(listOf("delete 3", "delete 1"), fake.calls.filter { it.startsWith("delete") })
            assertEquals(listOf(cid(a), cid(b), cid(c), cid(a)), fake.deleted)
            assertEquals(HealthError.NO_PERMISSION, result.error)
            assertFalse(result.complete)
            assertEquals(1, result.removed)
            assertEquals(2, result.retained)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(b)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(c)!!.hc)
            assertFalse(status().enabled)
        }

    @Test
    fun removeAsksWhetherHealthConnectIsThereBeforeEachSingleCall() =
        runBlocking {
            val (a, b, c) = threeWithOneMissing()
            fake.afterChange = once { fake.available = HealthAvailability.NEEDS_UPDATE }
            val result = health.removeAll()
            assertEquals(listOf("delete 3", "delete 1"), fake.calls.filter { it.startsWith("delete") })
            assertEquals(HealthError.UNAVAILABLE, result.error)
            assertFalse(result.complete)
            assertEquals(Held.NONE.name, ledger(a)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(b)!!.hc)
            assertEquals(Held.PRESENT.name, ledger(c)!!.hc)
            assertFalse(status().enabled)
        }

    @Test
    fun removeNeverSaysNothingIsLeftOnALookItCannotBelieve() =
        runBlocking {
            // Nothing known, nothing found, and no look has ever shown a record of ours: nothing to delete, and no
            // ground for saying that nothing is there.
            on()
            val empty = health.removeAll()
            assertNull(empty.error)
            assertEquals(0, empty.removed)
            assertFalse(empty.complete)
            // The same where every delete is taken and the look afterwards is refused, or shows nothing at all.
            for (blind in listOf<() -> Unit>({ fake.canRead = false }, { fake.readsNothing = true })) {
                fake.canRead = true
                fake.readsNothing = false
                on()
                log()
                health.sync()
                blind()
                // Whatever was believed before, this look is not one to go by.
                r.db.dao().putHealthSharing(r.db.dao().healthSharing()!!.copy(verified = null))
                val result = health.removeAll()
                assertNull(result.error)
                assertEquals(1, result.removed)
                assertEquals(0, result.retained)
                assertFalse(result.complete)
            }
            // And the app leaving before the look afterwards: everything was taken, and still nothing is claimed.
            fake.canRead = true
            fake.readsNothing = false
            on()
            log()
            health.sync()
            fake.afterChange = once { foreground = false }
            val unseen = health.removeAll()
            assertFalse(unseen.complete)
            assertEquals(1, unseen.removed)
        }
}
