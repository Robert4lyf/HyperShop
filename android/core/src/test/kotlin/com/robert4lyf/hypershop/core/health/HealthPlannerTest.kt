package com.robert4lyf.hypershop.core.health

import com.robert4lyf.hypershop.core.nutrition.Exact
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Stage 4C: what to do about one marked meal ([HealthPlanner]). Each case is one line of "The sync" in
 * docs/design/health-connect.md. The rule under all of them: a record is written over or deleted only when it is the
 * very record this install last wrote; anything else that is there is left and said; and where it cannot be seen what
 * is there, nothing is sent that could land on top of it.
 */
class HealthPlannerTest {
    private val id = "5f0c1d7e-0000-4000-8000-000000000001"
    private val natural = 1_000L
    private val end = 1_800_000_000_000L
    private val rec = HealthRecord(HealthContract.clientRecordId(id)!!, natural, end, 0, energyKcal = Exact.of(400))
    private val want = Wanted.Record(rec)
    private val deleted = Wanted.Nothing(NoRecord.DELETED)

    /** Logged here, with sharing on: its record can only ever have been this install's. */
    private val fresh = HealthLedger(id, pending = true, owned = true)

    /** Written by this install, as version 1 of the meal, under 900. */
    private val shared = fresh.copy(hc = Held.PRESENT, hcVersion = 1, hcExport = 900, hcEnd = end)

    /** Here before: restored, or logged while sharing was off. What is there under its id may be anyone's. */
    private val historical = HealthLedger(id, pending = true)

    /** After a restore: a record is known to be there under 900, and not which state of the meal it is. */
    private val restored = historical.copy(hc = Held.PRESENT, hcExport = 900, hcEnd = end)

    /** Marked by "Share earlier meals". */
    private val earlier = historical.copy(insertOnly = true)

    private fun write(step: Step) = (step as Step.Write).record

    private fun settle(step: Step) = (step as Step.Settle).ledger

    private fun hold(step: Step) = (step as Step.Hold).ledger

    private fun decide(
        ledger: HealthLedger,
        seen: Seen,
        wanted: Wanted = want,
        version: Int = 2,
    ) = HealthPlanner.decide(version, wanted, ledger, seen)

    /** Left as it is, and said: known to be there, not ours, nothing more to send. */
    private fun assertLeft(
        step: Step,
        there: Long,
        why: String,
    ) {
        val l = settle(step)
        assertEquals(HealthPlanner.CONFLICT, l.skipped, why)
        assertEquals(Held.PRESENT, l.hc, why)
        assertEquals(there, l.hcExport, why)
        assertNull(l.hcVersion, why)
        assertFalse(l.owned, why)
        assertFalse(l.pending, why)
        assertTrue(l.mine.isEmpty(), why)
    }

    // ---- this install's own record ----------------------------------------------------------

    @Test
    fun aMealLoggedHereIsWrittenUnderItsOwnVersionWithNoNeedToLook() {
        for (seen in listOf(Seen.Absent, Seen.Unknown)) assertEquals(rec, write(decide(fresh, seen, version = 1)), "$seen")
    }

    @Test
    fun aChangeGoesOverThisInstallsOwnLastWriteAndAboveIt() {
        // The meal's own version is above what was written: that is the version.
        assertEquals(natural, write(decide(shared, Seen.Present(900, end))).version)
        // Where it is not (a clock put back), one above what was written.
        val high = shared.copy(hcExport = 5_000)
        assertEquals(5_001, write(decide(high, Seen.Present(5_000, end))).version)
        // Nothing can be looked at: it is still this install's own, and still goes above.
        assertEquals(5_001, write(decide(high, Seen.Unknown)).version)
        assertEquals(natural, write(decide(shared, Seen.Unknown)).version)
    }

    @Test
    fun aMealAlreadyAsItShouldBeIsLeftAlone() {
        val same = shared.copy(hcVersion = 2)
        assertFalse(settle(decide(same, Seen.Present(900, end))).pending)
        assertFalse(settle(decide(same, Seen.Unknown)).pending)
        assertNull(settle(decide(same, Seen.Present(900, end))).skipped)
    }

    // ---- a record that is not this install's last write ---------------------------------------

    @Test
    fun aRecordThatIsNotTheOneLastWrittenIsLeftAndSaidWhateverItsVersion() {
        // Higher, lower, or by one: none of them is what this install wrote, so none is written over.
        for (there in listOf(5L, 899L, 901L, 7_777L, Long.MAX_VALUE)) {
            assertLeft(decide(shared, Seen.Present(there, end)), there, "shared, $there")
        }
        // Logged here and never written, yet something is there: not explained, so not touched.
        assertLeft(decide(fresh, Seen.Present(5, end), version = 1), 5, "fresh")
        // Here before: whatever is there was put there by an install or a log that is gone.
        assertLeft(decide(historical, Seen.Present(5, end)), 5, "historical")
        // After a restore, even the very version the ledger remembers: the meal now is not known to be that record's.
        assertLeft(decide(restored, Seen.Present(900, end)), 900, "restored")
        // And it stays left at the next change, and the next.
        val left = settle(decide(restored, Seen.Present(900, end))).copy(pending = true)
        assertLeft(decide(left, Seen.Present(900, end), version = 3), 900, "again")
    }

    @Test
    fun aMealThatWasHereBeforeIsWrittenOnlyWhereItIsSeenThatNothingIsThere() {
        assertEquals(rec, write(decide(historical, Seen.Absent)))
        // It cannot be seen: it waits, with its mark, for nothing but that, and nothing is held against it.
        val h = hold(decide(historical, Seen.Unknown))
        assertTrue(h.pending)
        assertEquals(HealthPlanner.UNVERIFIED, h.skipped)
        assertEquals(HealthPlanner.NEVER, h.retryAt)
        assertEquals(0, h.failures)
        assertEquals(Held.NONE, h.hc)
        // After a restore too: what is there cannot be seen, so the change is not sent over it.
        assertEquals(HealthPlanner.UNVERIFIED, hold(decide(restored, Seen.Unknown)).skipped)
    }

    @Test
    fun anAttemptFromBeforeARestoreIsNotThisLogsOwn() {
        // The ledger of a write started under the log that was: its version is kept, which meal version it was is not.
        val before = historical.copy(tryOp = HealthOp.UPSERT, tryExport = 4_000, tryEnd = end)
        assertTrue(before.mine.isEmpty())
        assertLeft(decide(before, Seen.Present(4_000, end)), 4_000, "the old attempt arrived")
        assertEquals(HealthPlanner.UNVERIFIED, hold(decide(before, Seen.Unknown)).skipped)
    }

    // ---- removed in Health Connect ------------------------------------------------------------

    @Test
    fun aRecordRemovedInHealthConnectIsNotWrittenAgain() {
        for (known in listOf(shared, restored)) {
            val step = decide(known, Seen.Absent)
            assertEquals(Held.REMOVED_OUTSIDE, settle(step).hc)
            assertFalse(settle(step).pending)
            // And it stays that way: a later change, a later look, a delete, "Share earlier meals".
            val gone = settle(step).copy(pending = true)
            for (seen in listOf(Seen.Absent, Seen.Unknown, Seen.Present(1, end))) {
                for (w in listOf(want, deleted)) {
                    assertEquals(Held.REMOVED_OUTSIDE, settle(decide(gone, seen, w, 3)).hc, "$seen $w")
                    assertEquals(Held.REMOVED_OUTSIDE, settle(decide(gone.copy(insertOnly = true), seen, w, 3)).hc)
                }
            }
        }
        // A rewrite that was under way does not explain its absence either: only a delete of ours would.
        val rewriting = shared.copy(tryOp = HealthOp.UPSERT, tryVersion = 2, tryExport = natural, tryEnd = end)
        assertEquals(Held.REMOVED_OUTSIDE, settle(decide(rewriting, Seen.Absent)).hc)
    }

    @Test
    fun aRecordAbsentBecauseOfOurOwnDeleteIsWrittenAgainWhenTheMealIsBack() {
        // Deleted, the delete started, then the delete undone: the record is gone by our hand, and is wanted again.
        val deleting = shared.copy(tryOp = HealthOp.DELETE, tryVersion = 2)
        assertEquals(natural, write(decide(deleting, Seen.Absent, version = 3)).version)
        // A first write that never arrived is simply sent.
        val first = fresh.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        assertEquals(natural, write(decide(first, Seen.Absent, version = 1)).version)
    }

    // ---- the process died between the call and the note ---------------------------------------

    @Test
    fun aWriteThatArrivedBeforeTheProcessDiedIsConfirmedAndNotSentAgain() {
        val died = fresh.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        val l = settle(decide(died, Seen.Present(natural, end), version = 1))
        assertEquals(Held.PRESENT, l.hc)
        assertEquals(1, l.hcVersion)
        assertEquals(natural, l.hcExport)
        assertNull(l.tryOp)
        assertFalse(l.pending)
        assertTrue(l.owned)
    }

    @Test
    fun theSameMealSentAgainGoesUnderTheSameVersionAndAChangedOneNever() {
        val died = fresh.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = 4_000, tryEnd = end)
        // Nothing can be looked at, or it is not there: the same content, the same version.
        assertEquals(4_000, write(decide(died, Seen.Unknown, version = 1)).version)
        assertEquals(4_000, write(decide(died, Seen.Absent, version = 1)).version)
        // The meal has changed since that attempt: never the attempt's version for other content.
        assertEquals(4_001, write(decide(died, Seen.Unknown)).version)
        // The attempt did arrive, and the meal has changed since: it is ours, and the change goes above it.
        assertEquals(4_001, write(decide(died, Seen.Present(4_000, end))).version)
        // The attempt did not arrive over the write before it: the same attempt again, over our own earlier write.
        val rewrite = shared.copy(tryOp = HealthOp.UPSERT, tryVersion = 2, tryExport = 4_000, tryEnd = end)
        assertEquals(4_000, write(decide(rewrite, Seen.Present(900, end))).version)
        // Something that is neither is there: not ours, and not gone above.
        assertLeft(decide(died, Seen.Present(9_000, end), version = 1), 9_000, "neither")
        assertLeft(decide(rewrite, Seen.Present(3_000, end)), 3_000, "between the two")
    }

    // ---- "Share earlier meals" ----------------------------------------------------------------

    @Test
    fun shareEarlierMealsWritesOnlyWhereItIsSeenThatNothingIsAndNeverRemoves() {
        assertEquals(rec, write(decide(earlier, Seen.Absent, version = 1)))
        // Where it cannot be seen, nothing is written: not under the meal's own version, not under any.
        val h = hold(decide(earlier, Seen.Unknown, version = 1))
        assertEquals(HealthPlanner.UNVERIFIED, h.skipped)
        assertTrue(h.insertOnly)
        assertTrue(h.pending)
        // A record is there, older or newer: left as it is, and noted without saying which version of the meal it is.
        for (there in listOf(5L, natural, 99_999L)) {
            val l = settle(decide(earlier, Seen.Present(there, end), version = 1))
            assertEquals(Held.PRESENT, l.hc)
            assertNull(l.hcVersion)
            assertEquals(there, l.hcExport)
            assertFalse(l.pending)
            assertFalse(l.insertOnly)
            assertFalse(l.owned)
            // Asked only to fill what is missing, it found nothing missing: that is not a conflict.
            assertNull(l.skipped)
        }
        // A meal with nothing to share removes nothing by it, even a record that is there.
        val none = Wanted.Nothing(NoRecord.NO_FIGURES)
        assertEquals(Held.PRESENT, settle(decide(earlier, Seen.Present(5, end), none, 1)).hc)
        assertEquals(Held.NONE, settle(decide(earlier, Seen.Absent, none, 1)).hc)
        assertEquals("NO_FIGURES", settle(decide(earlier, Seen.Absent, none, 1)).skipped)
        assertEquals("NO_FIGURES", settle(decide(earlier, Seen.Unknown, none, 1)).skipped)
    }

    // ---- no record is wanted ------------------------------------------------------------------

    @Test
    fun aDeletedMealsRecordIsRemovedOnlyWhenItIsThisInstallsOwnLastWrite() {
        assertEquals(Step.Remove, decide(shared, Seen.Present(900, end), deleted))
        // It cannot be looked at, and only this install has ever written it: it goes.
        assertEquals(Step.Remove, decide(shared, Seen.Unknown, deleted))
        // A write of ours that may have arrived.
        val maybe = fresh.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        assertEquals(Step.Remove, decide(maybe, Seen.Unknown, deleted))
        assertEquals(Step.Remove, decide(maybe, Seen.Present(natural, end), deleted))
        // Not there: nothing is sent.
        assertEquals(Held.NONE, settle(decide(shared, Seen.Absent, deleted)).hc)
        assertEquals(Held.NONE, settle(decide(fresh, Seen.Unknown, deleted)).hc)
        assertNull(settle(decide(fresh, Seen.Absent, deleted)).skipped)
    }

    @Test
    fun aRecordThatIsNotOursIsNotDeletedWithItsMeal() {
        // Another version than the one written: someone else's now.
        assertLeft(decide(shared, Seen.Present(901, end), deleted), 901, "shared")
        assertLeft(decide(shared, Seen.Present(5, end), deleted), 5, "shared, lower")
        // An earlier install's, found under the id of a meal deleted here.
        assertLeft(decide(historical, Seen.Present(900, end), deleted), 900, "historical")
        assertLeft(decide(restored, Seen.Present(900, end), deleted), 900, "restored")
        // Known to be there and not seen: not deleted blind. It waits to be seen.
        assertEquals(HealthPlanner.UNVERIFIED, hold(decide(restored, Seen.Unknown, deleted)).skipped)
        // Nothing known to be there and nothing seen: nothing to do, and nothing to say.
        val quiet = settle(decide(historical, Seen.Unknown, deleted))
        assertFalse(quiet.pending)
        assertNull(quiet.skipped)
    }

    @Test
    fun aMealWhoseFiguresWentLosesItsRecordAndSaysWhy() {
        for (why in listOf(NoRecord.NO_FIGURES, NoRecord.OUT_OF_RANGE, NoRecord.UNREADABLE, NoRecord.BAD_ID)) {
            assertEquals(Step.Remove, decide(shared, Seen.Present(900, end), Wanted.Nothing(why)))
            assertEquals(why.name, settle(decide(fresh, Seen.Absent, Wanted.Nothing(why))).skipped)
        }
    }

    @Test
    fun aMealWhoseTimeHasNotComeWaitsAndNothingIsHeldAgainstIt() {
        assertEquals(Step.Wait(5), decide(fresh, Seen.Absent, Wanted.Nothing(NoRecord.NOT_YET, until = 5), 1))
    }

    // ---- a version never wraps round ----------------------------------------------------------

    @Test
    fun whereNothingIsAboveWhatWasWrittenNothingIsSent() {
        val top = shared.copy(hcExport = Long.MAX_VALUE)
        for (seen in listOf(Seen.Present(Long.MAX_VALUE, end), Seen.Unknown)) {
            val l = settle(decide(top, seen))
            assertEquals(HealthPlanner.CONFLICT, l.skipped, "$seen")
            assertFalse(l.pending)
        }
        // One below the top: the top itself, and not past it.
        val almost = shared.copy(hcExport = Long.MAX_VALUE - 1)
        assertEquals(Long.MAX_VALUE, write(decide(almost, Seen.Present(Long.MAX_VALUE - 1, end))).version)
        // An attempt at the top, of a meal that has changed since.
        val tried = fresh.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = Long.MAX_VALUE, tryEnd = end)
        assertEquals(HealthPlanner.CONFLICT, settle(decide(tried, Seen.Unknown)).skipped)
        // The meal's own version is never negative either.
        assertTrue(HealthContract.naturalVersion(Long.MAX_VALUE, Int.MAX_VALUE) > 0)
    }

    // ---- after the call -----------------------------------------------------------------------

    @Test
    fun aWriteIsConfirmedOnlyWhenTheRecordIsThereUnderTheVersionSent() {
        val step = Step.Write(rec)
        val trying =
            historical.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end, failures = 2, error = "TRANSIENT")
        val done = (HealthPlanner.confirm(step, 1, trying, Seen.Present(natural, end)) as Outcome.Done).ledger
        assertEquals(Held.PRESENT, done.hc)
        assertEquals(1, done.hcVersion)
        assertEquals(natural, done.hcExport)
        assertEquals(end, done.hcEnd)
        assertNull(done.tryOp)
        assertEquals(0, done.failures)
        assertNull(done.error)
        // Written where nothing was: from here on it is this install's own.
        assertTrue(done.owned)
        assertTrue(done.based)
        // Taken by Health Connect, and not there: not done.
        assertEquals(Outcome.Failed, HealthPlanner.confirm(step, 1, trying, Seen.Absent))
        // An older one is still there: not done.
        assertEquals(Outcome.Failed, HealthPlanner.confirm(step, 1, trying, Seen.Present(natural - 1, end)))
        // Nothing can be looked at: Health Connect having taken it is all there is.
        assertEquals(Held.PRESENT, (HealthPlanner.confirm(step, 1, trying, Seen.Unknown) as Outcome.Done).ledger.hc)
    }

    @Test
    fun aWriteThatWasNotTakenIsNotCalledDoneAndIsNotSentAgainAboveWhatIsThere() {
        val step = Step.Write(rec)
        val trying = fresh.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        // A higher version is there: ours was ignored, or written over. Either way it is not ours that is there.
        val left = (HealthPlanner.confirm(step, 1, trying, Seen.Present(natural + 50, end)) as Outcome.Conflict).ledger
        assertEquals(HealthPlanner.CONFLICT, left.skipped)
        assertEquals(natural + 50, left.hcExport)
        assertNull(left.hcVersion)
        assertFalse(left.owned)
        assertFalse(left.pending)
        assertNull(left.tryOp)
        assertFalse(left.based)
        // And the next change is not a reason to go above it.
        assertLeft(decide(left.copy(pending = true), Seen.Present(natural + 50, end)), natural + 50, "after")
        assertEquals(HealthPlanner.UNVERIFIED, hold(decide(left.copy(pending = true), Seen.Unknown)).skipped)
    }

    @Test
    fun aDeleteIsConfirmedWhenTheRecordIsGone() {
        val trying = shared.copy(tryOp = HealthOp.DELETE, tryVersion = 2)
        for (seen in listOf(Seen.Absent, Seen.Unknown)) {
            val done = (HealthPlanner.confirm(Step.Remove, 2, trying, seen) as Outcome.Done).ledger
            assertEquals(Held.NONE, done.hc)
            assertNull(done.hcVersion)
            assertNull(done.tryOp)
            assertTrue(done.owned)
        }
        assertEquals(Outcome.Failed, HealthPlanner.confirm(Step.Remove, 2, trying, Seen.Present(900, end)))
    }

    // ---- waiting ------------------------------------------------------------------------------

    @Test
    fun eachFailureWaitsLongerAndNeverLessThanAMinuteNorMoreThanHalfADay() {
        val waits = (1..8).map { HealthPlanner.backoffMillis(it) / 60_000 }
        assertEquals(listOf(1L, 5L, 30L, 120L, 720L, 720L, 720L, 720L), waits)
        assertEquals(60_000, HealthPlanner.backoffMillis(0))
        assertEquals(60_000, HealthPlanner.backoffMillis(-3))
    }

    @Test
    fun aLookForOurOwnRecordCoversEverywhereThisInstallMayHavePutIt() {
        val moved = shared.copy(hcEnd = 10, tryEnd = 20)
        assertEquals(listOf(10L, 20L, end, 30L), HealthPlanner.times(want, moved, 30))
        assertEquals(listOf(40L), HealthPlanner.times(deleted, fresh, 40))
        assertEquals(emptyList<Long>(), HealthPlanner.times(deleted, fresh, null))
    }
}
