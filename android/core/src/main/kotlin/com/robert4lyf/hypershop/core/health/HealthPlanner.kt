package com.robert4lyf.hypershop.core.health

/*
 * Stage 4C: what to do about one meal's record (docs/design/health-connect.md, "The sync"). Pure. The sync marks a
 * meal, looks at the meal as it is now and at what is known of Health Connect, and asks here. Nothing is a queued
 * operation, so nothing can arrive late: the answer is always about the meal as it stands.
 *
 * The one rule everything here serves: a record is written over or deleted only when it is the very record this
 * install last wrote. Anything else that is there is someone else's to keep: another install's, a newer log's, or
 * nobody knows whose. It is left as it is and said to be ([HealthPlanner.CONFLICT]). And where it cannot be seen what
 * is there, nothing is written that could land on top of it ([HealthPlanner.UNVERIFIED]).
 */

/** What Health Connect is known to hold of a meal's record. */
enum class Held {
    /** Nothing: never written, or removed by HyperShop. */
    NONE,

    /** A record is there: one this install wrote, or one it found. */
    PRESENT,

    /** It was there, and then removed in Health Connect by someone else. It is not written again. */
    REMOVED_OUTSIDE,
}

enum class HealthOp { UPSERT, DELETE }

/** What is kept about one meal's record, between one look and the next. */
data class HealthLedger(
    val mealId: String,
    val pending: Boolean = false,
    /** Marked by "Share earlier meals": written only where no record is, and never removed. */
    val insertOnly: Boolean = false,
    /**
     * Only this install, since the log it has now began, has ever written this record: the meal's id was made here
     * while sharing was on, or nothing was there when it was first written. A restore ends it. Without it, what is
     * there may be anyone's, and has to be seen before anything is done.
     */
    val owned: Boolean = false,
    val hc: Held = Held.NONE,
    /** Which version of the meal the record there is of; null when it is not known to be any version of this log's. */
    val hcVersion: Int? = null,
    /** The record's `clientRecordVersion` there, as far as known. */
    val hcExport: Long? = null,
    val hcEnd: Long? = null,
    /** The write or delete last started, until it is confirmed. */
    val tryOp: HealthOp? = null,
    val tryVersion: Int? = null,
    val tryExport: Long? = null,
    val tryEnd: Long? = null,
    val failures: Int = 0,
    val retryAt: Long = 0,
    val error: String? = null,
    /**
     * Why nothing is written for the meal as it is: a [NoRecord] by name, [HealthPlanner.CONFLICT] or
     * [HealthPlanner.UNVERIFIED]. For the page to say.
     */
    val skipped: String? = null,
) {
    /** The record there is this install's own last confirmed write, of a known version of this log's meal. */
    val based: Boolean get() = hc == Held.PRESENT && hcVersion != null && hcExport != null

    /**
     * The versions a record may be under and still be this install's own doing: its last confirmed write, and a write
     * it started in this log and has not seen the end of.
     */
    val mine: List<Long>
        get() = listOfNotNull(hcExport.takeIf { based }, tryExport.takeIf { tryOp == HealthOp.UPSERT && tryVersion != null })
}

/** What a look at HyperShop's own records found of one meal. */
sealed interface Seen {
    /** Nothing can be said: reading back was refused, is not yet known to work, or did not cover where it may be. */
    data object Unknown : Seen

    /** It is not there: said only by a look that can be believed and covered everywhere it could be. */
    data object Absent : Seen

    data class Present(
        val version: Long,
        val endMillis: Long,
    ) : Seen
}

/** What to do about one marked meal. */
sealed interface Step {
    /** Write [record], under the version it carries. */
    data class Write(
        val record: HealthRecord,
    ) : Step

    /** Delete the record, by its id. */
    data object Remove : Step

    /** Nothing to send: the ledger becomes [ledger] and the mark is dropped. */
    data class Settle(
        val ledger: HealthLedger,
    ) : Step

    /** Nothing can be sent until what is there can be seen: the ledger becomes [ledger], which keeps its mark and waits. */
    data class Hold(
        val ledger: HealthLedger,
    ) : Step

    /** Not yet: look again at [until], and count nothing against it. */
    data class Wait(
        val until: Long,
    ) : Step
}

/** What became of a [Step.Write] or [Step.Remove], once Health Connect has been looked at again. */
sealed interface Outcome {
    /** Done: the ledger's knowledge becomes [ledger] (its mark is decided by whether the meal has moved on). */
    data class Done(
        val ledger: HealthLedger,
    ) : Outcome

    /**
     * What is there is not what was sent, and is above it: the write was not taken, or was written over. Not a
     * success, and not sent again above it: [ledger] says what is there, and that it is not ours.
     */
    data class Conflict(
        val ledger: HealthLedger,
    ) : Outcome

    /** It did not take. Tried again later. */
    data object Failed : Outcome
}

object HealthPlanner {
    /** Records in one call to Health Connect. Its own limit is 1000. */
    const val BATCH = 50

    /** Batches in one pass: what "Share earlier meals" can mark at most, and no more. */
    const val MAX_BATCHES = 10

    /** [HealthLedger.skipped]: a record is there that is not this install's last write. It is left as it is. */
    const val CONFLICT = "CONFLICT"

    /** [HealthLedger.skipped]: what is there cannot be seen, so nothing is written that could land on top of it. */
    const val UNVERIFIED = "UNVERIFIED"

    /** [HealthLedger.retryAt] of a meal that waits for reading back to be seen to work, and for nothing else. */
    const val NEVER = Long.MAX_VALUE

    /** Past this many failures the wait stops growing. */
    private val BACKOFF_MINUTES = listOf(1L, 5L, 30L, 120L, 720L)

    /** How long to leave a meal alone after its [failures]th failure in a row. */
    fun backoffMillis(failures: Int): Long = BACKOFF_MINUTES[(failures - 1).coerceIn(0, BACKOFF_MINUTES.lastIndex)] * 60_000L

    /**
     * What to do about a marked meal: [mealVersion] is the meal's own version now, [wanted] what Health Connect should
     * hold of it, [ledger] what is known, [seen] what a look just found. For a record that is not [HealthLedger.owned],
     * [Seen.Absent] must come from a look over everything HyperShop has there, not over where the meal now is.
     */
    fun decide(
        mealVersion: Int,
        wanted: Wanted,
        ledger: HealthLedger,
        seen: Seen,
    ): Step {
        // Removed in Health Connect by its owner: that stands, whatever happens to the meal here.
        if (ledger.hc == Held.REMOVED_OUTSIDE) return Step.Settle(ledger.settled())
        return when (wanted) {
            is Wanted.Nothing -> nothing(wanted, ledger, seen)
            is Wanted.Record -> record(mealVersion, wanted.record, ledger, seen)
        }
    }

    private fun nothing(
        wanted: Wanted.Nothing,
        ledger: HealthLedger,
        seen: Seen,
    ): Step {
        if (wanted.why == NoRecord.NOT_YET) return Step.Wait(wanted.until)
        val why = wanted.why.takeIf { it != NoRecord.DELETED }?.name
        val none = ledger.settled(why).copy(hc = Held.NONE, hcVersion = null, hcEnd = null)
        return when (seen) {
            is Seen.Present ->
                when {
                    // "Share earlier meals" never removes anything: what is there is left, and noted.
                    ledger.insertOnly -> Step.Settle(ledger.settled(why).found(seen))
                    // The record this install last wrote, and no other, goes with its meal.
                    seen.version in ledger.mine -> Step.Remove
                    else -> Step.Settle(ledger.settled(CONFLICT).found(seen))
                }
            Seen.Absent -> Step.Settle(none)
            Seen.Unknown ->
                when {
                    ledger.insertOnly -> Step.Settle(ledger.settled(why))
                    // Only this install has written it, and it wrote it or may have: it goes.
                    ledger.owned && (ledger.hc == Held.PRESENT || ledger.tryOp == HealthOp.UPSERT) -> Step.Remove
                    // Something is there that cannot be seen and is not known to be ours: it is not deleted blind.
                    ledger.hc == Held.PRESENT || ledger.tryOp == HealthOp.UPSERT -> Step.Hold(ledger.held())
                    else -> Step.Settle(ledger.settled(why))
                }
        }
    }

    private fun record(
        mealVersion: Int,
        natural: HealthRecord,
        ledger: HealthLedger,
        seen: Seen,
    ): Step {
        // The write last started was of the meal as it is now: the same content, and so the same version.
        val again = ledger.tryExport.takeIf { ledger.tryOp == HealthOp.UPSERT && ledger.tryVersion == mealVersion }
        val asItShouldBe = ledger.based && ledger.tryOp == null && ledger.hcVersion == mealVersion
        when (seen) {
            is Seen.Present ->
                return when {
                    // The write last started did arrive: the process died before it could be noted.
                    again != null && seen.version == again ->
                        Step.Settle(
                            ledger.settled().holding(mealVersion, seen.version, seen.endMillis),
                        )
                    asItShouldBe && seen.version == ledger.hcExport -> Step.Settle(ledger.settled())
                    // "Share earlier meals" writes nothing over what is there.
                    ledger.insertOnly -> Step.Settle(ledger.settled().found(seen))
                    // It is this install's own last write: a change made here goes over it, and over nothing else.
                    seen.version in ledger.mine -> write(natural, ledger, again)
                    else -> Step.Settle(ledger.settled(CONFLICT).found(seen))
                }
            Seen.Absent ->
                // It was there, no delete of ours was under way, and it is gone: someone removed it.
                if (ledger.hc == Held.PRESENT && ledger.tryOp != HealthOp.DELETE) {
                    return Step.Settle(ledger.settled().copy(hc = Held.REMOVED_OUTSIDE))
                }
            Seen.Unknown -> {
                if (asItShouldBe) return Step.Settle(ledger.settled())
                // What is there may be anyone's, and cannot be seen: nothing is written that could land on top of it.
                if (!ledger.owned) return Step.Hold(ledger.held())
            }
        }
        return write(natural, ledger, again)
    }

    /**
     * A write of [natural]: under [again] when it is the same content as the write last started, and otherwise above
     * everything this install has written of it. Where there is nothing above that, nothing is sent: a version is
     * never wrapped round to look like a higher one.
     */
    private fun write(
        natural: HealthRecord,
        ledger: HealthLedger,
        again: Long?,
    ): Step {
        val floor = ledger.mine.maxOrNull()
        return when {
            again != null && (floor == null || again >= floor) -> Step.Write(natural.copy(version = again))
            floor == null || natural.version > floor -> Step.Write(natural)
            floor == Long.MAX_VALUE -> Step.Settle(ledger.settled(CONFLICT))
            else -> Step.Write(natural.copy(version = floor + 1))
        }
    }

    /**
     * What became of [step] for the meal at [mealVersion], by what a second look found ([Seen.Unknown] when there can
     * be none: then Health Connect having taken the call is all there is to go by, which is enough only because
     * [decide] sends nothing where someone else's record could be). The ledger in the answer has the attempt cleared;
     * whether its mark stays is for the caller, who knows whether the meal has moved on since.
     */
    fun confirm(
        step: Step,
        mealVersion: Int,
        ledger: HealthLedger,
        seen: Seen,
    ): Outcome {
        val done = ledger.settled().copy(pending = ledger.pending)
        return when (step) {
            is Step.Write -> {
                // Written where nothing was, or over our own: from here on nobody else has ever written it.
                val ours = done.holding(mealVersion, step.record.version, step.record.endMillis).copy(owned = true)
                when (seen) {
                    Seen.Unknown -> Outcome.Done(ours)
                    Seen.Absent -> Outcome.Failed
                    is Seen.Present ->
                        when {
                            seen.version == step.record.version -> Outcome.Done(ours.copy(hcEnd = seen.endMillis))
                            seen.version > step.record.version -> Outcome.Conflict(ledger.settled(CONFLICT).found(seen))
                            else -> Outcome.Failed
                        }
                }
            }
            Step.Remove ->
                when (seen) {
                    is Seen.Present -> Outcome.Failed
                    else -> Outcome.Done(done.copy(hc = Held.NONE, hcVersion = null, hcEnd = null))
                }
            is Step.Settle -> Outcome.Done(step.ledger)
            is Step.Hold -> Outcome.Done(step.ledger)
            is Step.Wait -> Outcome.Done(ledger)
        }
    }

    /**
     * The times a look has to cover to find an [HealthLedger.owned] record wherever this install may have put it:
     * where the ledger last knew it, where the last attempt put it, where [wanted] would, and [mealEnd], where the meal
     * as it is would. A record that is not owned may be anywhere, and is looked for everywhere.
     */
    fun times(
        wanted: Wanted,
        ledger: HealthLedger,
        mealEnd: Long?,
    ): List<Long> = listOfNotNull(ledger.hcEnd, ledger.tryEnd, (wanted as? Wanted.Record)?.record?.endMillis, mealEnd)

    private fun HealthLedger.settled(skipped: String? = null): HealthLedger =
        copy(
            pending = false,
            insertOnly = false,
            tryOp = null,
            tryVersion = null,
            tryExport = null,
            tryEnd = null,
            failures = 0,
            retryAt = 0,
            error = null,
            skipped = skipped,
        )

    /** Waiting until what is there can be seen: the mark stays, nothing is counted against it, and it is not tried on its own. */
    private fun HealthLedger.held(): HealthLedger = copy(pending = true, failures = 0, retryAt = NEVER, error = null, skipped = UNVERIFIED)

    private fun HealthLedger.holding(
        mealVersion: Int?,
        export: Long,
        end: Long,
    ): HealthLedger = copy(hc = Held.PRESENT, hcVersion = mealVersion, hcExport = export, hcEnd = end)

    /** A record is there that this ledger did not put there, or cannot say it did: known to be there, and not ours. */
    private fun HealthLedger.found(seen: Seen.Present): HealthLedger =
        copy(hc = Held.PRESENT, hcVersion = null, hcExport = seen.version, hcEnd = seen.endMillis, owned = false)
}
