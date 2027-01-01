package com.robert4lyf.hypershop.core.health

import com.robert4lyf.hypershop.core.nutrition.Exact
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Stage 4C: what to do about one marked meal ([HealthPlanner]). Each case is one line of "The sync" in
 * docs/design/health-connect.md: what is written, what is removed, what is left alone, and under which version.
 */
class HealthPlannerTest {
    private val id = "meal-1"
    private val natural = 1_000L
    private val end = 1_800_000_000_000L
    private val rec = HealthRecord(HealthContract.clientRecordId(id), natural, end, 0, energyKcal = Exact.of(400))
    private val want = Wanted.Record(rec)
    private val deleted = Wanted.Nothing(NoRecord.DELETED)
    private val marked = HealthLedger(id, pending = true)
    private val shared = HealthLedger(id, pending = true, hc = Held.PRESENT, hcVersion = 1, hcExport = 900, hcEnd = end)

    private fun write(step: Step) = (step as Step.Write).record

    private fun settle(step: Step) = (step as Step.Settle).ledger

    // ---- a record is wanted -----------------------------------------------------------------

    @Test
    fun aMealNeverSharedIsWrittenUnderItsOwnVersion() {
        for (seen in listOf(Seen.Absent, Seen.Unknown)) {
            assertEquals(rec, write(HealthPlanner.decide(1, want, marked, seen)), "$seen")
        }
    }

    @Test
    fun aChangedMealIsWrittenAboveWhatIsThere() {
        // The meal's own version is above the ledger's: that is the version.
        assertEquals(natural, write(HealthPlanner.decide(2, want, shared, Seen.Present(900, end))).version)
        // Health Connect holds more than the meal's own version says (an older copy, restored and then changed).
        assertEquals(5_001, write(HealthPlanner.decide(2, want, shared.copy(hcExport = 5_000), Seen.Present(5_000, end))).version)
        // The ledger knows nothing (a reinstall) and a look finds a higher version: above that.
        assertEquals(7_778, write(HealthPlanner.decide(2, want, marked, Seen.Present(7_777, end))).version)
        // Nothing can be looked at: the ledger's floor still holds.
        assertEquals(5_001, write(HealthPlanner.decide(2, want, shared.copy(hcExport = 5_000), Seen.Unknown)).version)
    }

    @Test
    fun aRecordRemovedInHealthConnectIsNotWrittenAgain() {
        val step = HealthPlanner.decide(2, want, shared, Seen.Absent)
        assertEquals(Held.REMOVED_OUTSIDE, settle(step).hc)
        assertFalse(settle(step).pending)
        // And it stays that way: a later change, a later look, a delete, "Share earlier meals".
        val gone = settle(step).copy(pending = true)
        for (seen in listOf(Seen.Absent, Seen.Unknown, Seen.Present(1, end))) {
            for (w in listOf(want, deleted)) {
                assertEquals(Held.REMOVED_OUTSIDE, settle(HealthPlanner.decide(3, w, gone, seen)).hc, "$seen $w")
                assertEquals(Held.REMOVED_OUTSIDE, settle(HealthPlanner.decide(3, w, gone.copy(insertOnly = true), seen)).hc)
            }
        }
        // A rewrite that was under way does not explain its absence either: only a delete of ours would.
        val rewriting = shared.copy(tryOp = HealthOp.UPSERT, tryVersion = 2, tryExport = natural, tryEnd = end)
        assertEquals(Held.REMOVED_OUTSIDE, settle(HealthPlanner.decide(2, want, rewriting, Seen.Absent)).hc)
    }

    @Test
    fun aRecordAbsentBecauseOfOurOwnDeleteIsWrittenAgainWhenTheMealIsBack() {
        // Deleted, the delete started, then the delete undone: the record is gone by our hand, and is wanted again.
        val deleting = shared.copy(tryOp = HealthOp.DELETE, tryVersion = 2)
        assertEquals(natural, write(HealthPlanner.decide(3, want, deleting, Seen.Absent)).version)
        // A first write that never arrived is simply sent.
        val first = marked.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        assertEquals(natural, write(HealthPlanner.decide(1, want, first, Seen.Absent)).version)
    }

    @Test
    fun aWriteThatArrivedBeforeTheProcessDiedIsConfirmedAndNotSentAgain() {
        val died = marked.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        val l = settle(HealthPlanner.decide(1, want, died, Seen.Present(natural, end)))
        assertEquals(Held.PRESENT, l.hc)
        assertEquals(1, l.hcVersion)
        assertEquals(natural, l.hcExport)
        assertNull(l.tryOp)
        assertFalse(l.pending)
    }

    @Test
    fun theSameMealSentAgainGoesUnderTheSameVersionAndAChangedOneNever() {
        val died = marked.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = 4_000, tryEnd = end)
        // Nothing can be looked at, or it is not there: the same content, the same version.
        assertEquals(4_000, write(HealthPlanner.decide(1, want, died, Seen.Unknown)).version)
        assertEquals(4_000, write(HealthPlanner.decide(1, want, died, Seen.Absent)).version)
        assertEquals(4_000, write(HealthPlanner.decide(1, want, died, Seen.Present(3_000, end))).version)
        // The meal has changed since that attempt: never the attempt's version for other content.
        assertEquals(4_001, write(HealthPlanner.decide(2, want, died, Seen.Unknown)).version)
        assertEquals(4_001, write(HealthPlanner.decide(2, want, died, Seen.Present(4_000, end))).version)
        // Something higher is there: above it.
        assertEquals(9_001, write(HealthPlanner.decide(1, want, died, Seen.Present(9_000, end))).version)
    }

    @Test
    fun aMealAlreadyAsItShouldBeIsLeftAlone() {
        val same = shared.copy(hcVersion = 2)
        assertFalse(settle(HealthPlanner.decide(2, want, same, Seen.Present(900, end))).pending)
        assertFalse(settle(HealthPlanner.decide(2, want, same, Seen.Unknown)).pending)
    }

    // ---- "Share earlier meals" -------------------------------------------------------------

    @Test
    fun shareEarlierMealsWritesOnlyWhereNothingIsAndNeverRemoves() {
        val earlier = marked.copy(insertOnly = true)
        assertEquals(natural, write(HealthPlanner.decide(1, want, earlier, Seen.Absent)).version)
        // Nothing can be looked at: the meal's own version, which Health Connect's own rule puts below a newer record.
        assertEquals(natural, write(HealthPlanner.decide(1, want, earlier, Seen.Unknown)).version)
        // A record is there, older or newer: left as it is, and noted without saying which version of the meal it is.
        for (there in listOf(5L, natural, 99_999L)) {
            val l = settle(HealthPlanner.decide(1, want, earlier, Seen.Present(there, end)))
            assertEquals(Held.PRESENT, l.hc)
            assertNull(l.hcVersion)
            assertEquals(there, l.hcExport)
            assertFalse(l.pending)
            assertFalse(l.insertOnly)
        }
        // A meal with nothing to share removes nothing by it, even a record that is there.
        val none = Wanted.Nothing(NoRecord.NO_FIGURES)
        assertEquals(Held.PRESENT, settle(HealthPlanner.decide(1, none, earlier, Seen.Present(5, end))).hc)
        assertEquals(Held.NONE, settle(HealthPlanner.decide(1, none, earlier, Seen.Absent)).hc)
        assertEquals("NO_FIGURES", settle(HealthPlanner.decide(1, none, earlier, Seen.Absent)).skipped)
    }

    // ---- no record is wanted ---------------------------------------------------------------

    @Test
    fun aDeletedMealsRecordIsRemovedWhereOneIsOrMayBe() {
        assertEquals(Step.Remove, HealthPlanner.decide(2, deleted, shared, Seen.Present(900, end)))
        assertEquals(Step.Remove, HealthPlanner.decide(2, deleted, shared, Seen.Unknown))
        // Found there though the ledger knows nothing (an earlier install's): removed, for the meal was deleted.
        assertEquals(Step.Remove, HealthPlanner.decide(2, deleted, marked, Seen.Present(900, end)))
        // A write that may have arrived.
        val maybe = marked.copy(tryOp = HealthOp.UPSERT, tryVersion = 1, tryExport = natural, tryEnd = end)
        assertEquals(Step.Remove, HealthPlanner.decide(2, deleted, maybe, Seen.Unknown))
        // Not there: nothing is sent.
        assertEquals(Held.NONE, settle(HealthPlanner.decide(2, deleted, shared, Seen.Absent)).hc)
        assertEquals(Held.NONE, settle(HealthPlanner.decide(2, deleted, marked, Seen.Unknown)).hc)
        assertNull(settle(HealthPlanner.decide(2, deleted, marked, Seen.Absent)).skipped)
    }

    @Test
    fun aMealWhoseFiguresWentLosesItsRecordAndSaysWhy() {
        for (why in listOf(NoRecord.NO_FIGURES, NoRecord.OUT_OF_RANGE, NoRecord.UNREADABLE)) {
            assertEquals(Step.Remove, HealthPlanner.decide(2, Wanted.Nothing(why), shared, Seen.Present(900, end)))
            assertEquals(why.name, settle(HealthPlanner.decide(2, Wanted.Nothing(why), marked, Seen.Absent)).skipped)
        }
    }

    @Test
    fun aMealWhoseTimeHasNotComeWaitsAndNothingIsHeldAgainstIt() {
        val step = HealthPlanner.decide(1, Wanted.Nothing(NoRecord.NOT_YET, until = 5), marked, Seen.Absent)
        assertEquals(Step.Wait(5), step)
    }

    // ---- after the call --------------------------------------------------------------------

    @Test
    fun aWriteIsConfirmedOnlyWhenTheRecordIsThereUnderTheVersionSent() {
        val step = Step.Write(rec)
        val trying =
            marked.copy(
                tryOp = HealthOp.UPSERT,
                tryVersion = 1,
                tryExport = natural,
                tryEnd = end,
                failures = 2,
                error = "TRANSIENT",
            )
        val done = (HealthPlanner.confirm(step, 1, trying, Seen.Present(natural, end)) as Outcome.Done).ledger
        assertEquals(Held.PRESENT, done.hc)
        assertEquals(1, done.hcVersion)
        assertEquals(natural, done.hcExport)
        assertEquals(end, done.hcEnd)
        assertNull(done.tryOp)
        assertEquals(0, done.failures)
        assertNull(done.error)
        // Taken by Health Connect, and not there: not done.
        assertEquals(Outcome.Failed, HealthPlanner.confirm(step, 1, trying, Seen.Absent))
        // An older one is still there: not done.
        assertEquals(Outcome.Failed, HealthPlanner.confirm(step, 1, trying, Seen.Present(natural - 1, end)))
        // A higher one is there: remembered, and the mark stays so it is sent above that.
        val raise = (HealthPlanner.confirm(step, 1, trying, Seen.Present(natural + 50, end)) as Outcome.Raise).ledger
        assertEquals(natural + 50, raise.hcExport)
        assertNull(raise.hcVersion)
        assertTrue(raise.pending)
        assertEquals(natural + 51, write(HealthPlanner.decide(1, want, raise, Seen.Present(natural + 50, end))).version)
        // Nothing can be looked at: Health Connect having taken it is all there is.
        assertEquals(Held.PRESENT, (HealthPlanner.confirm(step, 1, trying, Seen.Unknown) as Outcome.Done).ledger.hc)
    }

    @Test
    fun aDeleteIsConfirmedWhenTheRecordIsGone() {
        val trying = shared.copy(tryOp = HealthOp.DELETE, tryVersion = 2)
        for (seen in listOf(Seen.Absent, Seen.Unknown)) {
            val done = (HealthPlanner.confirm(Step.Remove, 2, trying, seen) as Outcome.Done).ledger
            assertEquals(Held.NONE, done.hc)
            assertNull(done.hcVersion)
            assertNull(done.tryOp)
            // What was there is still the floor for whatever is written next.
            assertEquals(900L, done.hcExport)
        }
        assertEquals(Outcome.Failed, HealthPlanner.confirm(Step.Remove, 2, trying, Seen.Present(900, end)))
    }

    // ---- waiting ---------------------------------------------------------------------------

    @Test
    fun eachFailureWaitsLongerAndNeverLessThanAMinuteNorMoreThanHalfADay() {
        val waits = (1..8).map { HealthPlanner.backoffMillis(it) / 60_000 }
        assertEquals(listOf(1L, 5L, 30L, 120L, 720L, 720L, 720L, 720L), waits)
        assertEquals(60_000, HealthPlanner.backoffMillis(0))
        assertEquals(60_000, HealthPlanner.backoffMillis(-3))
    }

    @Test
    fun aLookCoversEverywhereTheRecordMayBe() {
        val moved = shared.copy(hcEnd = 10, tryEnd = 20)
        assertEquals(listOf(10L, 20L, end, 30L), HealthPlanner.times(want, moved, 30))
        assertEquals(listOf(40L), HealthPlanner.times(deleted, marked, 40))
        assertEquals(emptyList<Long>(), HealthPlanner.times(deleted, marked, null))
    }
}
