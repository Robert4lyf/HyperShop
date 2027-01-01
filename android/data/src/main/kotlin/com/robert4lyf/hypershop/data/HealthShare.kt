package com.robert4lyf.hypershop.data

import androidx.room.withTransaction
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.health.HealthLedger
import com.robert4lyf.hypershop.core.health.HealthMapper
import com.robert4lyf.hypershop.core.health.HealthOp
import com.robert4lyf.hypershop.core.health.HealthPlanner
import com.robert4lyf.hypershop.core.health.HealthRecord
import com.robert4lyf.hypershop.core.health.Held
import com.robert4lyf.hypershop.core.health.NoRecord
import com.robert4lyf.hypershop.core.health.Outcome
import com.robert4lyf.hypershop.core.health.Seen
import com.robert4lyf.hypershop.core.health.SharedMeal
import com.robert4lyf.hypershop.core.health.Step
import com.robert4lyf.hypershop.core.health.Wanted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Whether Health Connect is there to be written to. */
enum class HealthAvailability { AVAILABLE, NEEDS_UPDATE, UNSUPPORTED }

/** Why a call to Health Connect did not do what was asked. */
enum class HealthError {
    /** The permission is not held (never given, or taken away). */
    NO_PERMISSION,

    /** Health Connect is not there, or not usable as it is. */
    UNAVAILABLE,

    /** It could not be reached, or would not take the call for now. */
    TRANSIENT,

    /** It will not take this: trying the same thing again is no use. */
    REJECTED,
}

class HealthFailure(
    val kind: HealthError,
    cause: Throwable? = null,
) : Exception(kind.name, cause)

/** One of HyperShop's own records, as found in Health Connect. */
data class OwnRecord(
    val clientRecordId: String,
    val version: Long,
    val endMillis: Long,
)

/**
 * Health Connect, as much of it as sharing needs (docs/design/health-connect.md). Everything it writes, reads and
 * deletes is HyperShop's own nutrition records. Calls fail with [HealthFailure] and nothing else.
 */
interface HealthStore {
    suspend fun availability(): HealthAvailability

    /** The one permission, to write nutrition, is held now. */
    suspend fun canWrite(): Boolean

    /**
     * HyperShop's own records that end in [fromMillis]..[toMillis]; null when reading them back is not allowed, or
     * there are more than can be read in one go. Never another app's.
     */
    suspend fun own(
        fromMillis: Long,
        toMillis: Long,
    ): List<OwnRecord>?

    /** Writes [records], each under its `clientRecordId` and version. */
    suspend fun upsert(records: List<HealthRecord>)

    /** Deletes HyperShop's own records with these `clientRecordId`s, and nothing else. */
    suspend fun delete(clientRecordIds: List<String>)
}

/** No Health Connect at all: the default where none is wired (tests, and a build without it). */
object NoHealthStore : HealthStore {
    override suspend fun availability() = HealthAvailability.UNSUPPORTED

    override suspend fun canWrite() = false

    override suspend fun own(
        fromMillis: Long,
        toMillis: Long,
    ): List<OwnRecord>? = null

    override suspend fun upsert(records: List<HealthRecord>) = throw HealthFailure(HealthError.UNAVAILABLE)

    override suspend fun delete(clientRecordIds: List<String>) = throw HealthFailure(HealthError.UNAVAILABLE)
}

/** How a sync ended. */
enum class SyncResult {
    /** Everything marked was done. */
    DONE,

    /** A pass's worth was done and more is marked: the next pass goes on with it. */
    MORE,

    /** Nothing was marked (or nothing is due yet): Health Connect was not called. */
    IDLE,

    /** Sharing is off. */
    OFF,

    /** The app is not in the foreground. */
    BACKGROUND,

    NO_PERMISSION,
    UNAVAILABLE,

    /** Something could not be sent or confirmed; it waits. */
    FAILED,
}

/** Sharing as the page shows it. */
data class HealthStatus(
    val enabled: Boolean = false,
    /** Why it was turned off for you ("RESTORE"), until it is turned on again. */
    val stoppedBy: String? = null,
    val lastSyncAt: Long? = null,
    val lastResult: SyncResult? = null,
    /** Whether reading back HyperShop's own records worked, the last time it was tried. */
    val verified: Boolean? = null,
    /** Records Health Connect holds, as far as is known. */
    val shared: Int = 0,
    val waiting: Int = 0,
    /** Of [waiting], those that have failed and wait for another try. */
    val failing: Int = 0,
    /** Records removed in Health Connect itself, and so not written again. */
    val removedOutside: Int = 0,
    /** Marked meals with no record because nothing complete is known of them, or a figure is out of range. */
    val notWritten: Int = 0,
)

/** What "Remove from Health Connect" did. */
data class RemoveResult(
    val removed: Int,
    /** Whether Health Connect itself was asked what is there (false: only what the ledger knew was removed). */
    val looked: Boolean,
    /** Null when it went through; otherwise why it stopped. Sharing is off either way. */
    val error: HealthError? = null,
)

/**
 * Sharing logged meals with Health Connect: the switch, the marks, and the one sync (docs/design/health-connect.md).
 * Owns [HealthSharingEntity] and [HealthLedgerEntity]. It reads the meal log and never writes it; it writes nothing of
 * the list, the plan or the freezer, and moves no rev. One pass at a time ([mutex]).
 */
class HealthShare(
    private val repo: ListRepository,
    private val store: HealthStore,
    /** Whether the app is in the foreground: nothing is sent otherwise. */
    private val foreground: () -> Boolean = { true },
) {
    private val db = repo.db
    private val dao = repo.dao
    private val mutex = Mutex()

    val status: Flow<HealthStatus> =
        combine(dao.observeHealthSharing(), dao.observeHealthCounts()) { s, c ->
            HealthStatus(
                enabled = s?.enabled == true,
                stoppedBy = s?.stoppedBy,
                lastSyncAt = s?.lastSyncAt,
                lastResult = s?.lastResult?.let { name -> SyncResult.entries.firstOrNull { it.name == name } },
                verified = s?.verified,
                shared = c.shared,
                waiting = c.waiting,
                failing = c.failing,
                removedOutside = c.removedOutside,
                notWritten = c.notWritten,
            )
        }

    /** Every change to what is marked: the app syncs on each, in the foreground. */
    val marks: Flow<Int> = dao.observeHealthPending()

    suspend fun enabled(): Boolean = dao.healthSharing()?.enabled == true

    suspend fun availability(): HealthAvailability = guarded { store.availability() } ?: HealthAvailability.UNSUPPORTED

    suspend fun canWrite(): Boolean = guarded { store.canWrite() } ?: false

    /**
     * Turns sharing on, if Health Connect is there and the permission is held: the page asks for the permission before
     * it asks this. From now on a logged or changed meal is marked; nothing logged before is.
     */
    suspend fun enable(): Boolean =
        mutex.withLock {
            if (availability() != HealthAvailability.AVAILABLE || !canWrite()) return@withLock false
            db.withTransaction { dao.putHealthSharing(sharing().copy(enabled = true, stoppedBy = null)) }
            true
        }

    /** Turns sharing off. Nothing more is written; nothing already written is removed. */
    suspend fun disable() =
        mutex.withLock {
            db.withTransaction { dao.putHealthSharing(sharing().copy(enabled = false, stoppedBy = null)) }
        }

    private suspend fun sharing(): HealthSharingEntity = dao.healthSharing() ?: HealthSharingEntity()

    /**
     * One pass: every marked meal that is due, in batches. [manual] ("Sync now") also tries what is waiting out a
     * failure. Health Connect is not called at all when nothing is due.
     */
    suspend fun sync(manual: Boolean = false): SyncResult =
        mutex.withLock {
            if (!enabled()) return@withLock SyncResult.OFF
            if (!foreground()) return@withLock SyncResult.BACKGROUND
            val horizon = if (manual) Long.MAX_VALUE else repo.clock()
            if (dao.dueHealthLedger(horizon, emptyList(), 1).isEmpty()) return@withLock SyncResult.IDLE
            val result =
                try {
                    when {
                        store.availability() != HealthAvailability.AVAILABLE -> SyncResult.UNAVAILABLE
                        !store.canWrite() -> SyncResult.NO_PERMISSION
                        else -> pass(horizon)
                    }
                } catch (f: HealthFailure) {
                    result(f.kind)
                }
            db.withTransaction { dao.putHealthSharing(sharing().copy(lastSyncAt = repo.clock(), lastResult = result.name)) }
            result
        }

    private fun result(kind: HealthError): SyncResult =
        when (kind) {
            HealthError.NO_PERMISSION -> SyncResult.NO_PERMISSION
            HealthError.UNAVAILABLE -> SyncResult.UNAVAILABLE
            HealthError.TRANSIENT, HealthError.REJECTED -> SyncResult.FAILED
        }

    /** Notes whether reading back HyperShop's own records can be relied on ([HealthSharingEntity.verified]). */
    private suspend fun verified(v: Boolean) =
        db.withTransaction { sharing().takeIf { it.verified != v }?.let { dao.putHealthSharing(it.copy(verified = v)) } }

    /** One marked meal in a batch: its ledger row, the meal as it is, and what should be done. */
    private class Item(
        val ledger: HealthLedger,
        /** The meal's own version when it was read; null when the log has no such meal. */
        val version: Int?,
        val wanted: Wanted,
        val times: List<Long>,
    ) {
        val id: String get() = ledger.mealId
        val clientId: String get() = HealthContract.clientRecordId(id)
        lateinit var step: Step
    }

    private suspend fun pass(horizon: Long): SyncResult {
        val tried = HashSet<String>()
        val raised = HashSet<String>()
        var failed = false
        // "Not there" is believed only once a look has shown a record this install wrote: a look that is allowed and
        // finds nothing proves nothing about a Health Connect that shows us nothing of our own.
        var trusted = sharing().verified == true
        repeat(HealthPlanner.MAX_BATCHES) {
            val now = repo.clock()
            val items =
                db.withTransaction {
                    dao.dueHealthLedger(horizon, tried.toList(), HealthPlanner.BATCH).map { row ->
                        val meal = dao.mealLog(row.mealId)
                        val shared = meal?.let(::shared)
                        val wanted = HealthMapper.wanted(shared, now)
                        Item(
                            ledger(row),
                            meal?.version,
                            wanted,
                            HealthPlanner.times(wanted, ledger(row), shared?.at?.instant?.toEpochMilli()),
                        )
                    }
                }
            if (items.isEmpty()) return if (failed) SyncResult.FAILED else SyncResult.DONE
            tried += items.map { it.id }

            val before = look(items)
            if (before == null) {
                verified(false)
                trusted = false
            }
            for (item in items) {
                item.step =
                    if (item.version == null) {
                        // A mark for a meal the log does not have (a restore, under way as this ran): nothing is known
                        // to want, so nothing is sent and nothing removed.
                        Step.Settle(item.ledger.copy(pending = false, insertOnly = false))
                    } else {
                        HealthPlanner.decide(item.version, item.wanted, item.ledger, seen(before, item, trusted))
                    }
            }
            for (item in items) {
                when (val step = item.step) {
                    is Step.Settle -> finish(item, step.ledger)
                    is Step.Wait -> finish(item, item.ledger.copy(retryAt = step.until), keepMark = true)
                    is Step.Write, Step.Remove -> Unit
                }
            }
            val removes = items.filter { it.step is Step.Remove }
            val writes = items.filter { it.step is Step.Write }
            if (removes.isEmpty() && writes.isEmpty()) return@repeat
            // Noted before Health Connect is called: a process that dies after it answers knows what it had asked.
            val attempted = (removes + writes).map { it to attempt(it) }.toMap()

            val called = ArrayList<Item>()
            val refused = ArrayList<Item>()
            var stop: HealthError? = null
            try {
                call(removes, called, refused) { batch -> store.delete(batch.map { it.clientId }) }
                call(writes, called, refused) { batch -> store.upsert(batch.map { (it.step as Step.Write).record }) }
            } catch (f: HealthFailure) {
                stop = f.kind
            }
            val after = if (before == null || called.isEmpty()) null else look(called)
            var proved = false
            var doubted = before != null && called.isNotEmpty() && after == null
            for (item in called) {
                val ledger = attempted.getValue(item)
                var seen = seen(after, item, trustAbsent = true)
                val sent = (item.step as? Step.Write)?.record
                if (sent != null && seen is Seen.Present && seen.version == sent.version) proved = true
                if (sent != null && seen == Seen.Absent) {
                    // Health Connect took it a moment ago and the look does not show it: it is the look that cannot
                    // be relied on here, not the write that failed.
                    seen = Seen.Unknown
                    doubted = true
                }
                when (val outcome = HealthPlanner.confirm(item.step, item.version!!, ledger, seen)) {
                    is Outcome.Done -> finish(item, outcome.ledger.copy(pending = false, skipped = skipped(item)))
                    is Outcome.Raise ->
                        if (raised.add(item.id)) {
                            // Sent above what was found, in a later batch of this pass: once.
                            finish(item, outcome.ledger, keepMark = true)
                            tried -= item.id
                        } else {
                            // Above it again: something else keeps writing this record. It waits like any failure.
                            fail(item, outcome.ledger.copy(failures = ledger.failures), RAISED, now)
                            failed = true
                        }
                    Outcome.Failed -> {
                        fail(item, ledger, UNCONFIRMED, now)
                        failed = true
                    }
                }
            }
            if (doubted) {
                verified(false)
                trusted = false
            } else if (proved) {
                verified(true)
                trusted = true
            }
            // One Health Connect would not take: it waits on its own, and holds up nothing else.
            for (item in refused) fail(item, attempted.getValue(item), HealthError.REJECTED.name, now)
            if (refused.isNotEmpty()) failed = true
            if (stop != null) {
                // Not reached: everything not sent waits. The permission or Health Connect itself gone counts against no meal.
                val unsent = (removes + writes).filter { it !in called && it !in refused }
                if (stop == HealthError.TRANSIENT) unsent.forEach { fail(it, attempted.getValue(it), stop.name, now) }
                throw HealthFailure(stop)
            }
        }
        return when {
            failed -> SyncResult.FAILED
            dao.dueHealthLedger(horizon, tried.toList(), 1).isNotEmpty() -> SyncResult.MORE
            else -> SyncResult.DONE
        }
    }

    /**
     * Sends [items] in one call: those that went through join [called]. If Health Connect will not take the batch, each
     * is sent on its own, and one it still will not take joins [refused]. Anything else stops the pass (thrown), with
     * [called] holding what had gone through by then.
     */
    private suspend fun call(
        items: List<Item>,
        called: MutableList<Item>,
        refused: MutableList<Item>,
        send: suspend (List<Item>) -> Unit,
    ) {
        if (items.isEmpty()) return
        try {
            send(items)
            called += items
            return
        } catch (f: HealthFailure) {
            if (f.kind != HealthError.REJECTED) throw f
        }
        for (item in items) {
            try {
                send(listOf(item))
                called += item
            } catch (f: HealthFailure) {
                if (f.kind != HealthError.REJECTED) throw f
                refused += item
            }
        }
    }

    /** HyperShop's own records over the times [items] could have one at; null when that cannot be looked at. */
    private suspend fun look(items: List<Item>): Map<String, OwnRecord>? {
        val times = items.flatMap { it.times }
        if (times.isEmpty()) return emptyMap()
        return store.own(times.min() - LOOK_MARGIN, times.max() + LOOK_MARGIN)?.associateBy { it.clientRecordId }
    }

    /**
     * What a look found of [item]. A record that is found is there. One that is not found is "not there" only when
     * [trustAbsent]; otherwise nothing can be said, and the ledger is gone by.
     */
    private fun seen(
        found: Map<String, OwnRecord>?,
        item: Item,
        trustAbsent: Boolean,
    ): Seen {
        val there = found?.get(item.clientId)
        return when {
            there != null -> Seen.Present(there.version, there.endMillis)
            found != null && trustAbsent -> Seen.Absent
            else -> Seen.Unknown
        }
    }

    private fun skipped(item: Item): String? =
        (item.wanted as? Wanted.Nothing)?.why?.takeIf { it != NoRecord.DELETED && it != NoRecord.NOT_YET }?.name

    /** Notes what is about to be asked of Health Connect for [item], and answers the ledger as it then stands. */
    private suspend fun attempt(item: Item): HealthLedger {
        val step = item.step
        val record = (step as? Step.Write)?.record
        val ledger =
            item.ledger.copy(
                tryOp = if (record != null) HealthOp.UPSERT else HealthOp.DELETE,
                tryVersion = item.version,
                tryExport = record?.version,
                tryEnd = record?.endMillis,
            )
        finish(item, ledger, keepMark = true)
        return ledger
    }

    private suspend fun fail(
        item: Item,
        ledger: HealthLedger,
        error: String,
        now: Long,
    ) {
        val failures = ledger.failures + 1
        finish(
            item,
            ledger.copy(failures = failures, retryAt = now + HealthPlanner.backoffMillis(failures), error = error),
            keepMark = true,
        )
    }

    /**
     * Writes what is now known of [item]'s record. The mark is dropped only when [ledger] says so and the meal is still
     * the version this pass looked at: a meal that has moved on meanwhile keeps its mark, and is looked at again. With
     * sharing turned off under the pass (a restore), the knowledge is kept and the mark is not.
     */
    private suspend fun finish(
        item: Item,
        ledger: HealthLedger,
        keepMark: Boolean = false,
    ) = db.withTransaction {
        val on = enabled()
        val moved = dao.mealLog(item.id)?.version != item.version
        val pending = on && (keepMark || ledger.pending || moved)
        val row =
            entity(
                ledger.copy(
                    pending = pending,
                    insertOnly = ledger.insertOnly && !moved && pending,
                    // A change made meanwhile asked to be looked at now, whatever this pass was waiting for.
                    retryAt = if (moved) 0 else ledger.retryAt,
                    // Restored under the pass: the meal's versions start again, and say nothing of this record now.
                    hcVersion = ledger.hcVersion.takeIf { on },
                    tryVersion = ledger.tryVersion.takeIf { on },
                ),
            )
        // Written only when it says something new. A write wakes the sync ([marks]); a pass that ends where the last
        // one did must wake nothing, or a Health Connect that keeps refusing would be asked again without end.
        if (dao.healthLedger(item.id) != row) dao.putHealthLedger(row)
    }

    /**
     * Marks the meals eaten in the last [days] days (7, 30 or 90; at most [MAX_BACKFILL] of them, the latest first)
     * that have never been shared, to be written only where no record is. Asked for and confirmed on the page, and the
     * only way anything from before sharing was turned on is sent. Answers how many were marked.
     */
    suspend fun backfill(
        today: Long,
        days: Int,
    ): Int =
        mutex.withLock {
            db.withTransaction {
                if (!enabled()) return@withTransaction 0
                val rows = backfillable(today, days)
                for (m in rows) dao.putHealthLedger(HealthLedgerEntity(mealId = m.id, pending = true, insertOnly = true))
                rows.size
            }
        }

    /** How many meals [backfill] would mark, for the page to say before it is confirmed. */
    suspend fun backfillCount(
        today: Long,
        days: Int,
    ): Int = db.withTransaction { backfillable(today, days).size }

    private suspend fun backfillable(
        today: Long,
        days: Int,
    ): List<MealLogEntity> {
        require(days in BACKFILL_DAYS) { "not a range that is offered" }
        return dao.mealLogSince(today - days + 1, MAX_BACKFILL).filter { m ->
            val l = dao.healthLedger(m.id)
            // Never marked; or marked once and nothing came of it that a second look would change.
            l == null || (l.hc == Held.NONE.name && !l.pending && l.tryOp == null && l.skipped == null)
        }
    }

    /**
     * "Remove from Health Connect", confirmed on the page: sharing goes off, and the records HyperShop wrote are
     * deleted by their ids: those the ledger knows of, and, where Health Connect can be asked, every one of
     * HyperShop's own it finds. Never by date, never anything without this app's id prefix. A record already removed
     * in Health Connect stays noted as that.
     */
    suspend fun removeAll(): RemoveResult =
        mutex.withLock {
            db.withTransaction {
                dao.putHealthSharing(sharing().copy(enabled = false, stoppedBy = null))
                dao.clearHealthPending()
            }
            var removed = 0
            var looked = false
            try {
                if (store.availability() != HealthAvailability.AVAILABLE) throw HealthFailure(HealthError.UNAVAILABLE)
                if (!store.canWrite()) throw HealthFailure(HealthError.NO_PERMISSION)
                val found =
                    store.own(
                        0,
                        repo.clock() + LOOK_MARGIN,
                    )?.map { it.clientRecordId }?.filter { HealthContract.mealId(it) != null }
                looked = found != null
                val known = dao.heldHealthLedger().map { HealthContract.clientRecordId(it.mealId) }
                // Where it can be seen, what is there is deleted, and only that; otherwise what the ledger says was written.
                for (chunk in (found ?: known).distinct().chunked(HealthPlanner.BATCH)) {
                    removed += delete(chunk, lenient = found == null)
                    forget(chunk, gone = false)
                }
                // Written once, and not there now: removed in Health Connect by its owner, and noted as that.
                if (found != null) forget(known - found.toSet(), gone = true)
            } catch (f: HealthFailure) {
                return@withLock RemoveResult(removed, looked, f.kind)
            }
            RemoveResult(removed, looked)
        }

    /**
     * Deletes [ids] and answers how many went. [lenient] (nothing could be looked at, so one of them may not be there):
     * one that Health Connect will not take on its own is passed over and not counted.
     */
    private suspend fun delete(
        ids: List<String>,
        lenient: Boolean,
    ): Int {
        try {
            store.delete(ids)
            return ids.size
        } catch (f: HealthFailure) {
            if (f.kind != HealthError.REJECTED || !lenient) throw f
        }
        var n = 0
        for (id in ids) {
            try {
                store.delete(listOf(id))
                n++
            } catch (f: HealthFailure) {
                if (f.kind != HealthError.REJECTED) throw f
            }
        }
        return n
    }

    /** The ledger no longer says Health Connect holds these. [gone]: they went before HyperShop removed them. */
    private suspend fun forget(
        clientIds: Collection<String>,
        gone: Boolean,
    ) = db.withTransaction {
        for (id in clientIds.mapNotNull(HealthContract::mealId)) {
            val row = dao.healthLedger(id) ?: continue
            if (row.hc == Held.REMOVED_OUTSIDE.name) continue
            val hc = if (gone && row.hc == Held.PRESENT.name && row.tryOp != HealthOp.DELETE.name) Held.REMOVED_OUTSIDE else Held.NONE
            dao.putHealthLedger(HealthLedgerEntity(mealId = id, hc = hc.name, hcExport = row.hcExport, skipped = row.skipped))
        }
    }

    private suspend fun <T> guarded(call: suspend () -> T): T? =
        try {
            call()
        } catch (_: HealthFailure) {
            null
        }

    companion object {
        val BACKFILL_DAYS = listOf(7, 30, 90)
        const val MAX_BACKFILL = HealthPlanner.BATCH * HealthPlanner.MAX_BATCHES

        /** A look covers a record's whole minute and a little either side. */
        private const val LOOK_MARGIN = HealthContract.INTERVAL_MILLIS + 1_000

        /** A meal's row as sharing reads it, or null when it is not one the app could have written. */
        fun shared(row: MealLogEntity): SharedMeal? =
            MealLog.read(row)?.let { m ->
                SharedMeal(m.id, m.version, row.updatedAt, row.deletedAt != null, m.at, m.portions, m.snapshot)
            }

        internal fun ledger(e: HealthLedgerEntity): HealthLedger =
            HealthLedger(
                mealId = e.mealId,
                pending = e.pending,
                insertOnly = e.insertOnly,
                hc = Held.entries.firstOrNull { it.name == e.hc } ?: Held.NONE,
                hcVersion = e.hcVersion,
                hcExport = e.hcExport,
                hcEnd = e.hcEnd,
                tryOp = HealthOp.entries.firstOrNull { it.name == e.tryOp },
                tryVersion = e.tryVersion,
                tryExport = e.tryExport,
                tryEnd = e.tryEnd,
                failures = e.failures,
                retryAt = e.retryAt,
                error = e.error,
                skipped = e.skipped,
            )

        internal fun entity(l: HealthLedger): HealthLedgerEntity =
            HealthLedgerEntity(
                mealId = l.mealId,
                pending = l.pending,
                insertOnly = l.insertOnly,
                hc = l.hc.name,
                hcVersion = l.hcVersion,
                hcExport = l.hcExport,
                hcEnd = l.hcEnd,
                tryOp = l.tryOp?.name,
                tryVersion = l.tryVersion,
                tryExport = l.tryExport,
                tryEnd = l.tryEnd,
                failures = l.failures,
                retryAt = l.retryAt,
                error = l.error,
                skipped = l.skipped,
            )

        /**
         * A meal was written, in this transaction. It is marked to be looked at when sharing is on, or when the ledger
         * already has a row for it (a record HyperShop wrote is kept true even for a change made while sharing is off,
         * and sent when it is next on). A meal first logged while sharing is off gets no row, and is never sent.
         */
        internal suspend fun changed(
            dao: ListDao,
            mealId: String,
        ) {
            if (dao.healthSharing()?.enabled == true) dao.insertHealthLedger(HealthLedgerEntity(mealId = mealId, pending = true))
            dao.markHealthLedger(mealId)
        }

        /**
         * A backup was restored, in this transaction: sharing goes off, and says why if it was on; every mark goes.
         * What the ledger knows of Health Connect stays, for this is still the same Health Connect: that a record is
         * there, and under which `clientRecordVersion`. Which version of the meal it is of is forgotten: the log is
         * another log, and the same version number in it may be another meal's state.
         */
        internal suspend fun restored(dao: ListDao) {
            val was = dao.healthSharing() ?: HealthSharingEntity()
            dao.putHealthSharing(was.copy(enabled = false, stoppedBy = if (was.enabled) STOPPED_BY_RESTORE else was.stoppedBy))
            dao.clearHealthPending()
            dao.forgetHealthVersions()
        }

        /** The database turned up on another install (a system restore, another phone): none of it is about this one. */
        internal suspend fun movedHere(dao: ListDao) {
            dao.clearHealthLedger()
            dao.putHealthSharing(HealthSharingEntity())
        }

        const val STOPPED_BY_RESTORE = "RESTORE"

        /** Health Connect took the call, and the record is not as it was sent. */
        const val UNCONFIRMED = "UNCONFIRMED"

        /** Twice running, a higher version than any this install wrote was found after the write. */
        const val RAISED = "RAISED"
    }
}
