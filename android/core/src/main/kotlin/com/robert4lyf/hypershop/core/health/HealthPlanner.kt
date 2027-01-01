package com.robert4lyf.hypershop.core.health

/*
 * Stage 4C: what to do about one meal's record (docs/design/health-connect.md, "The sync"). Pure. The sync marks a
 * meal, looks at the meal as it is now and at what is known of Health Connect, and asks here. Nothing is a queued
 * operation, so nothing can arrive late: the answer is always about the meal as it stands.
 */

/** What Health Connect is known to hold of a meal's record. */
enum class Held {
    /** Nothing: never written, or removed by HyperShop. */
    NONE,

    /** A record HyperShop wrote (or found there already). */
    PRESENT,

    /** It was written, and then removed in Health Connect by someone else. It is not written again. */
    REMOVED_OUTSIDE,
}

enum class HealthOp { UPSERT, DELETE }

/** What is kept about one meal's record, between one look and the next. */
data class HealthLedger(
    val mealId: String,
    val pending: Boolean = false,
    /** Marked by "Share earlier meals": written only where no record is, and never removed. */
    val insertOnly: Boolean = false,
    val hc: Held = Held.NONE,
    /** Which version of the meal the record there is of; null when it was found there and not written by this ledger. */
    val hcVersion: Int? = null,
    /** The record's `clientRecordVersion` there, as far as known: the next write goes above it. */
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
    /** Why the meal as it is has no record ([NoRecord], by name), for the page to say. */
    val skipped: String? = null,
)

/** What a look at HyperShop's own records found of one meal. */
sealed interface Seen {
    /** Reading back was refused: nothing can be said. */
    data object Unknown : Seen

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

    /** Health Connect holds a higher version than was sent: remembered in [ledger], and sent above it next time. */
    data class Raise(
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

    /** Past this many failures the wait stops growing. */
    private val BACKOFF_MINUTES = listOf(1L, 5L, 30L, 120L, 720L)

    /** How long to leave a meal alone after its [failures]th failure in a row. */
    fun backoffMillis(failures: Int): Long = BACKOFF_MINUTES[(failures - 1).coerceIn(0, BACKOFF_MINUTES.lastIndex)] * 60_000L

    /**
     * What to do about a marked meal: [mealVersion] is the meal's own version now, [wanted] what Health Connect should
     * hold of it, [ledger] what is known, [seen] what a look just found.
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
        val skipped = wanted.why.takeIf { it != NoRecord.DELETED }?.name
        // "Share earlier meals" never removes anything: what is there is left, and noted.
        if (ledger.insertOnly) {
            return Step.Settle(
                when (seen) {
                    is Seen.Present -> ledger.settled(skipped).holding(null, seen.version, seen.endMillis)
                    else -> ledger.settled(skipped)
                },
            )
        }
        val mayBeThere =
            when (seen) {
                is Seen.Present -> true
                Seen.Absent -> false
                Seen.Unknown -> ledger.hc == Held.PRESENT || ledger.tryOp == HealthOp.UPSERT
            }
        return if (mayBeThere) Step.Remove else Step.Settle(ledger.settled(skipped).copy(hc = Held.NONE, hcVersion = null, hcEnd = null))
    }

    private fun record(
        mealVersion: Int,
        natural: HealthRecord,
        ledger: HealthLedger,
        seen: Seen,
    ): Step {
        val retry = ledger.tryOp == HealthOp.UPSERT && ledger.tryVersion == mealVersion && ledger.tryExport != null
        when (seen) {
            Seen.Absent ->
                // It was written and confirmed, no delete of ours was under way, and it is gone: someone removed it.
                if (ledger.hc == Held.PRESENT && ledger.tryOp != HealthOp.DELETE) {
                    return Step.Settle(ledger.settled().copy(hc = Held.REMOVED_OUTSIDE))
                }
            is Seen.Present -> {
                // The write last started did arrive: the process died before it could be noted.
                if (retry && seen.version == ledger.tryExport) {
                    return Step.Settle(ledger.settled().holding(mealVersion, seen.version, seen.endMillis))
                }
                // Already as it should be.
                val asItWas = ledger.hc == Held.PRESENT && ledger.tryOp == null && ledger.hcVersion == mealVersion
                if (asItWas && ledger.hcExport == seen.version) return Step.Settle(ledger.settled())
                // "Share earlier meals" writes nothing over what is there.
                if (ledger.insertOnly) return Step.Settle(ledger.settled().holding(null, seen.version, seen.endMillis))
            }
            Seen.Unknown ->
                // Nothing can be looked at; the ledger says it is already as it should be.
                if (ledger.hc == Held.PRESENT && ledger.tryOp == null && ledger.hcVersion == mealVersion) {
                    return Step.Settle(ledger.settled())
                }
        }
        val there = (seen as? Seen.Present)?.version
        val export =
            if (retry && (there == null || there < ledger.tryExport!!)) {
                // The same content under the same version as before: sent twice, it is written once.
                ledger.tryExport
            } else {
                val floor = listOfNotNull(ledger.hcExport, ledger.tryExport, there).maxOrNull()
                if (floor == null) natural.version else maxOf(natural.version, floor + 1)
            }
        return Step.Write(natural.copy(version = export))
    }

    /**
     * What became of [step] for the meal at [mealVersion], by what a second look found ([Seen.Unknown] when there can
     * be none: then Health Connect having taken the call is all there is to go by). The ledger in the answer has the
     * attempt cleared; whether its mark stays is for the caller, who knows whether the meal has moved on since.
     */
    fun confirm(
        step: Step,
        mealVersion: Int,
        ledger: HealthLedger,
        seen: Seen,
    ): Outcome {
        val done = ledger.settled().copy(pending = ledger.pending)
        return when (step) {
            is Step.Write ->
                when (seen) {
                    Seen.Unknown -> Outcome.Done(done.holding(mealVersion, step.record.version, step.record.endMillis))
                    Seen.Absent -> Outcome.Failed
                    is Seen.Present ->
                        when {
                            seen.version == step.record.version -> Outcome.Done(done.holding(mealVersion, seen.version, seen.endMillis))
                            seen.version > step.record.version -> Outcome.Raise(done.holding(null, seen.version, seen.endMillis))
                            else -> Outcome.Failed
                        }
                }
            Step.Remove ->
                when (seen) {
                    is Seen.Present -> Outcome.Failed
                    else -> Outcome.Done(done.copy(hc = Held.NONE, hcVersion = null, hcEnd = null))
                }
            is Step.Settle -> Outcome.Done(step.ledger)
            is Step.Wait -> Outcome.Done(ledger)
        }
    }

    /**
     * The times a look has to cover to find a record wherever it may be: where the ledger last knew it, where the last
     * attempt put it, where [wanted] would, and [mealEnd], where the meal as it is would (a deleted meal's too: a
     * record left by an earlier install is found by its time, not by the ledger).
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

    private fun HealthLedger.holding(
        mealVersion: Int?,
        export: Long,
        end: Long,
    ): HealthLedger = copy(hc = Held.PRESENT, hcVersion = mealVersion, hcExport = export, hcEnd = end)
}
