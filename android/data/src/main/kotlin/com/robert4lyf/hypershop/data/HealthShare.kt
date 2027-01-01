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
    /** Records Health Connect holds, as far as is known, that are not counted in [conflicts]. */
    val shared: Int = 0,
    /** Marked meals there is something to send for. */
    val waiting: Int = 0,
    /** Of [waiting], those that have failed and wait for another try. */
    val failing: Int = 0,
    /** Records removed in Health Connect itself, and so not written again. */
    val removedOutside: Int = 0,
    /** Marked meals with no record because nothing complete is known of them, or a figure is out of range. */
    val notWritten: Int = 0,
    /** Records that are there and are not this install's last write: left as they are. */
    val conflicts: Int = 0,
    /** Meals not sent because what Health Connect holds cannot be seen, and they could land on top of it. */
    val unverified: Int = 0,
)

/** What "Remove from Health Connect" did. */
data class RemoveResult(
    /** Records Health Connect took a delete for, and that are not seen there now. */
    val removed: Int,
    /** A look that can be believed showed that nothing of HyperShop's is left. Otherwise nobody can say. */
    val complete: Boolean,
    /** Records that are, or may still be, there: a delete that was refused, or one still seen afterwards. */
    val retained: Int = 0,
    /** Null when every call went through; otherwise why it stopped. Sharing is off either way. */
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
                conflicts = c.conflicts,
                unverified = c.unverified,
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
     * failure, or for reading back to be seen to work. Health Connect is not called at all when nothing is due.
     */
    suspend fun sync(manual: Boolean = false): SyncResult =
        mutex.withLock {
            val began = sharing()
            if (!began.enabled) return@withLock SyncResult.OFF
            if (!foreground()) return@withLock SyncResult.BACKGROUND
            val horizon = if (manual) Long.MAX_VALUE else repo.clock()
            if (dao.dueHealthLedger(horizon, emptyList(), 1).isEmpty()) return@withLock SyncResult.IDLE
            val result =
                try {
                    when {
                        store.availability() != HealthAvailability.AVAILABLE -> SyncResult.UNAVAILABLE
                        !store.canWrite() -> SyncResult.NO_PERMISSION
                        else -> Pass(horizon, began.generation, began.verified == true).run()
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

    /** The pass has lost what it stood on: consent, the foreground, or the log it began under. Nothing more is sent. */
    private class Halt(
        val result: SyncResult,
    ) : Exception()

    /** One marked meal in a batch: its ledger row, the meal exactly as it was read, and what should be done. */
    private class Item(
        val ledger: HealthLedger,
        /** The meal's row when it was read; null when the log has no such meal. */
        val row: MealLogEntity?,
        val wanted: Wanted,
        val times: List<Long>,
    ) {
        val id: String get() = ledger.mealId

        /** Null for a meal whose id no record can have; nothing is ever sent for one. */
        val clientId: String? get() = HealthContract.clientRecordId(id)
        val version: Int? get() = row?.version
        lateinit var step: Step

        /** The ledger as it was noted when a call for this meal was let through. */
        var noted: HealthLedger? = null
    }

    /**
     * One pass, under the log ([generation]) it began with. Every call that changes Health Connect is let through
     * singly ([admit]): the switch still on, the app still on the screen, the log still that log, the permission still
     * held, and each meal still exactly the row that was read. Once any of the first three has gone nothing more is
     * sent, and what Health Connect had already taken is noted as what it is.
     */
    private inner class Pass(
        private val horizon: Long,
        private val generation: Long,
        /**
         * "Not there" is believed only once a look has shown a record of ours: a look that is allowed and finds
         * nothing proves nothing about a Health Connect that shows an app nothing of its own.
         */
        private var trusted: Boolean,
    ) {
        private val tried = HashSet<String>()
        private var failed = false

        /** What is in Health Connect's hands right now: a call made and not yet answered. */
        private var flying: List<Item> = emptyList()

        suspend fun run(): SyncResult {
            try {
                repeat(HealthPlanner.MAX_BATCHES) {
                    standing()
                    val now = repo.clock()
                    val items = read(now)
                    if (items.isEmpty()) return if (failed) SyncResult.FAILED else SyncResult.DONE
                    tried += items.map { it.id }
                    batch(items, now)
                }
            } catch (h: Halt) {
                return h.result
            }
            return when {
                failed -> SyncResult.FAILED
                dao.dueHealthLedger(horizon, tried.toList(), 1).isNotEmpty() -> SyncResult.MORE
                else -> SyncResult.DONE
            }
        }

        /** Whether the pass still has what it began with. Asked before anything is read, and again before anything is sent. */
        private suspend fun standing() {
            if (!foreground()) throw Halt(SyncResult.BACKGROUND)
            val s = sharing()
            if (!s.enabled || s.generation != generation) throw Halt(SyncResult.OFF)
        }

        private suspend fun read(now: Long): List<Item> =
            db.withTransaction {
                dao.dueHealthLedger(horizon, tried.toList(), HealthPlanner.BATCH).map { row ->
                    val meal = dao.mealLog(row.mealId)
                    val shared = meal?.let(::shared)
                    val wanted = HealthMapper.wanted(shared, now)
                    Item(ledger(row), meal, wanted, HealthPlanner.times(wanted, ledger(row), shared?.at?.instant?.toEpochMilli()))
                }
            }

        private suspend fun batch(
            items: List<Item>,
            now: Long,
        ) {
            // A record that is not this install's own may be anywhere, so everything of HyperShop's is looked at.
            val wide = items.any { !it.ledger.owned }
            val found = if (wide) everything() else window(items)
            when {
                found == null -> doubt()
                found.isNotEmpty() -> trust()
            }
            for (item in items) {
                item.step =
                    if (item.version == null) {
                        // A mark for a meal the log does not have: nothing is known to want, so nothing is sent or removed.
                        Step.Settle(item.ledger.copy(pending = false, insertOnly = false))
                    } else {
                        HealthPlanner.decide(item.version!!, item.wanted, item.ledger, seen(found, item, wide))
                    }
            }
            for (item in items) {
                when (val step = item.step) {
                    is Step.Settle -> finish(item, step.ledger)
                    is Step.Hold -> finish(item, step.ledger, keepMark = true)
                    is Step.Wait -> finish(item, item.ledger.copy(retryAt = step.until), keepMark = true)
                    is Step.Write, Step.Remove -> Unit
                }
            }
            val removes = items.filter { it.step is Step.Remove && it.clientId != null }
            val writes = items.filter { it.step is Step.Write }
            if (removes.isEmpty() && writes.isEmpty()) return

            val called = ArrayList<Item>()
            val refused = ArrayList<Item>()
            var stop: HealthError? = null
            var halt: Halt? = null
            try {
                send(removes, called, refused) { batch -> store.delete(batch.map { it.clientId!! }) }
                send(writes, called, refused) { batch -> store.upsert(batch.map { (it.step as Step.Write).record }) }
            } catch (f: HealthFailure) {
                stop = f.kind
            } catch (h: Halt) {
                halt = h
            }
            // Whatever stopped it, what Health Connect has taken is noted as taken.
            acknowledge(called, look = found != null && stop == null && halt == null, now)
            // One Health Connect would not take: it waits on its own, and holds up nothing else.
            for (item in refused) fail(item, item.noted!!, HealthError.REJECTED.name, now)
            if (refused.isNotEmpty()) failed = true
            // A call that was made and never answered may or may not have been taken: it waits, and is looked for.
            if (stop == HealthError.TRANSIENT) flying.forEach { fail(it, it.noted!!, stop.name, now) }
            flying = emptyList()
            halt?.let { throw it }
            stop?.let { throw HealthFailure(it) }
        }

        /**
         * Sends [items] in one call: those that went through join [called]. If Health Connect will not take the batch,
         * each is sent on its own, and one it still will not take joins [refused]. Every call, the first and each one
         * after it, is let through by [admit] first. Anything else stops the pass (thrown), with [called] holding what
         * had gone through by then and [flying] what was in the call that did not come back.
         */
        private suspend fun send(
            items: List<Item>,
            called: MutableList<Item>,
            refused: MutableList<Item>,
            call: suspend (List<Item>) -> Unit,
        ) {
            val together = admit(items)
            if (together.isEmpty()) return
            try {
                flying = together
                call(together)
                flying = emptyList()
                called += together
                return
            } catch (f: HealthFailure) {
                if (f.kind != HealthError.REJECTED) throw f
                flying = emptyList()
            }
            for (item in together) {
                val one = admit(listOf(item))
                if (one.isEmpty()) continue
                try {
                    flying = one
                    call(one)
                    called += item
                } catch (f: HealthFailure) {
                    if (f.kind != HealthError.REJECTED) throw f
                    refused += item
                }
                flying = emptyList()
            }
        }

        /**
         * The last thing before a call that changes Health Connect, and the whole of what lets it through: the app on
         * the screen, Health Connect there, the permission held, and then, in one transaction, the switch on, the log
         * the one this pass began under, and each meal still exactly the row that was read. A meal that is not is left
         * out of the call (it has been marked again by whatever changed it, and is read afresh). For those let through
         * the attempt is noted in the same transaction: a process that dies once Health Connect has answered knows what
         * it had asked.
         *
         * What cannot be had is the call and this check as one act: a restore that commits after this and before
         * Health Connect takes the call is not stopped by it. Such a call is noted as what it is, a record that is there.
         */
        private suspend fun admit(items: List<Item>): List<Item> {
            if (items.isEmpty()) return items
            if (!foreground()) throw Halt(SyncResult.BACKGROUND)
            if (store.availability() != HealthAvailability.AVAILABLE) throw HealthFailure(HealthError.UNAVAILABLE)
            if (!store.canWrite()) throw HealthFailure(HealthError.NO_PERMISSION)
            val through =
                db.withTransaction {
                    standing()
                    items.filter { dao.mealLog(it.id) == it.row }.onEach { item ->
                        val record = (item.step as? Step.Write)?.record
                        val noted =
                            item.ledger.copy(
                                tryOp = if (record != null) HealthOp.UPSERT else HealthOp.DELETE,
                                tryVersion = item.version,
                                tryExport = record?.version,
                                tryEnd = record?.endMillis,
                            )
                        finish(item, noted, keepMark = true)
                        item.noted = noted
                    }
                }
            // Changed under the pass: not sent as it was, and read again in a later batch.
            tried -= (items - through.toSet()).map { it.id }.toSet()
            return through
        }

        /** Looks for what was just sent, where that may be done, and notes what became of each call Health Connect took. */
        private suspend fun acknowledge(
            called: List<Item>,
            look: Boolean,
            now: Long,
        ) {
            if (called.isEmpty()) return
            // A look that fails for now says nothing either way; one that is refused says reading back cannot be relied on.
            var refusedToLook = false
            val after =
                if (!look) {
                    null
                } else {
                    try {
                        window(called).also { refusedToLook = it == null }
                    } catch (_: HealthFailure) {
                        null
                    }
                }
            var proved = false
            var doubted = refusedToLook
            for (item in called) {
                val ledger = item.noted!!
                var seen = if (after == null) Seen.Unknown else seen(after, item, wide = true, believe = true)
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
                    // Not taken, or written over: said, and not sent again above what is there.
                    is Outcome.Conflict -> finish(item, outcome.ledger)
                    Outcome.Failed -> {
                        fail(item, ledger, UNCONFIRMED, now)
                        failed = true
                    }
                }
            }
            if (doubted) {
                doubt()
            } else if (proved) {
                trust()
            }
        }

        private suspend fun trust() {
            if (trusted) return
            trusted = true
            verified(true)
            // What was waiting only for this can go: in this pass, if there is room.
            val waiting = dao.allHealthLedger().filter { it.pending && it.skipped == HealthPlanner.UNVERIFIED }.map { it.mealId }
            if (waiting.isNotEmpty()) {
                db.withTransaction { dao.releaseUnverifiedHealth(HealthPlanner.NEVER) }
                tried -= waiting.toSet()
            }
        }

        private suspend fun doubt() {
            trusted = false
            verified(false)
        }

        /** HyperShop's own records over the times [items] could have one at; null when that cannot be looked at. */
        private suspend fun window(items: List<Item>): Map<String, OwnRecord>? {
            val times = items.flatMap { it.times }
            if (times.isEmpty()) return emptyMap()
            return store.own(times.min() - LOOK_MARGIN, times.max() + LOOK_MARGIN)?.meals()
        }

        /** Every record HyperShop has there, whenever it ends; null when that cannot be looked at, or is too much to. */
        private suspend fun everything(): Map<String, OwnRecord>? = store.own(0, repo.clock() + LOOK_MARGIN)?.meals()

        /** Meal records only, by id: anything else of ours that a look returns is not one of these and proves nothing. */
        private fun List<OwnRecord>.meals(): Map<String, OwnRecord> =
            filter { HealthContract.mealId(it.clientRecordId) != null }.associateBy { it.clientRecordId }

        /**
         * What a look found of [item]. A record that is found is there. One that is not found is "not there" only when
         * the look can be believed and covered everywhere it could be: the times this install put it at, for its own;
         * everything ([wide]), for any other.
         */
        private fun seen(
            found: Map<String, OwnRecord>?,
            item: Item,
            wide: Boolean,
            believe: Boolean = trusted,
        ): Seen {
            val there = item.clientId?.let { found?.get(it) }
            return when {
                there != null -> Seen.Present(there.version, there.endMillis)
                found != null && believe && (wide || item.ledger.owned) -> Seen.Absent
                else -> Seen.Unknown
            }
        }

        private fun skipped(item: Item): String? =
            (item.wanted as? Wanted.Nothing)?.why?.takeIf { it != NoRecord.DELETED && it != NoRecord.NOT_YET }?.name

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
         * Writes what is now known of [item]'s record. The mark is dropped only when [ledger] says so and the meal is
         * still exactly the row this pass read: a meal that has changed meanwhile keeps its mark, and is looked at
         * again. With the log restored under the pass, what Health Connect holds is kept and nothing else is: not the
         * mark, not which version of the meal the record is of (the new log may use the same number for another state),
         * not that the record is this log's own.
         */
        private suspend fun finish(
            item: Item,
            ledger: HealthLedger,
            keepMark: Boolean = false,
        ) = db.withTransaction {
            val s = sharing()
            val same = s.generation == generation
            val on = s.enabled && same
            val moved = dao.mealLog(item.id) != item.row
            val pending = on && (keepMark || ledger.pending || moved)
            val row =
                entity(
                    ledger.copy(
                        pending = pending,
                        insertOnly = ledger.insertOnly && !moved && pending,
                        // A change made meanwhile asked to be looked at now, whatever this pass was waiting for.
                        retryAt = if (moved || !pending) 0 else ledger.retryAt,
                        hcVersion = ledger.hcVersion.takeIf { same },
                        tryVersion = ledger.tryVersion.takeIf { same },
                        owned = ledger.owned && same,
                    ),
                )
            // Written only when it says something new. A write wakes the sync ([marks]); a pass that ends where the last
            // one did must wake nothing, or a Health Connect that keeps refusing would be asked again without end.
            if (dao.healthLedger(item.id) != row) dao.putHealthLedger(row)
        }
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
                for (m in rows) {
                    val was = dao.healthLedger(m.id) ?: HealthLedgerEntity(mealId = m.id)
                    dao.putHealthLedger(was.copy(pending = true, insertOnly = true, retryAt = 0))
                }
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
            HealthContract.isMealId(m.id) &&
                (l == null || (l.hc == Held.NONE.name && !l.pending && l.tryOp == null && l.skipped == null))
        }
    }

    /**
     * "Remove from Health Connect", confirmed on the page: sharing goes off, and the records HyperShop wrote are
     * deleted by their ids: those the ledger knows of and those a look finds, together. Never by date, never anything
     * that is not a meal record's id. The ledger forgets only what was seen to go: a record Health Connect would not
     * delete, or that is still there afterwards, is kept as it was. And it is [RemoveResult.complete] only when a look
     * that can be believed shows nothing left; a look that is refused, or shows nothing without ever having shown
     * anything, proves nothing, and the page says to look in Health Connect itself.
     */
    suspend fun removeAll(): RemoveResult =
        mutex.withLock {
            db.withTransaction {
                dao.putHealthSharing(sharing().copy(enabled = false, stoppedBy = null))
                dao.clearHealthPending()
            }
            val accepted = LinkedHashSet<String>()
            val refused = LinkedHashSet<String>()
            var found: Set<String>? = null
            var believed = false
            var left: Set<String>? = null
            var error: HealthError? = null
            try {
                admitRemoval()
                found = ownIds()
                // Showing us a record of ours, now or before, is what makes "nothing there" mean something.
                believed = found != null && (found.isNotEmpty() || sharing().verified == true)
                val known = dao.heldHealthLedger().mapNotNull { HealthContract.clientRecordId(it.mealId) }
                for (chunk in (found.orEmpty() + known).distinct().chunked(HealthPlanner.BATCH)) delete(chunk, accepted, refused)
                // The look that would say nothing is left is a call like any other: not made from off the screen.
                admitRemoval()
                left = ownIds()
            } catch (f: HealthFailure) {
                error = f.kind
            }
            val still = left.orEmpty()
            db.withTransaction {
                for (id in accepted + refused) {
                    val meal = HealthContract.mealId(id) ?: continue
                    val row = dao.healthLedger(meal) ?: continue
                    if (row.hc == Held.REMOVED_OUTSIDE.name) continue
                    val wasGone = believed && id !in found.orEmpty()
                    val went = id in accepted && id !in still
                    when {
                        // Written once, and not there when looked for: removed in Health Connect by its owner, and noted as that.
                        wasGone && row.hc == Held.PRESENT.name && row.tryOp != HealthOp.DELETE.name ->
                            dao.putHealthLedger(HealthLedgerEntity(mealId = meal, hc = Held.REMOVED_OUTSIDE.name))
                        wasGone || went -> dao.putHealthLedger(HealthLedgerEntity(mealId = meal))
                        // Refused, or still there: nothing says it went, so nothing is forgotten.
                        else -> Unit
                    }
                }
            }
            val kept = dao.heldHealthLedger().mapNotNull { HealthContract.clientRecordId(it.mealId) }.toSet()
            val retained = (kept + still).size
            val removed = accepted.count { it !in still && (!believed || it in found.orEmpty()) }
            RemoveResult(
                removed = removed,
                complete = error == null && believed && left != null && left.isEmpty() && retained == 0,
                retained = retained,
                error = error,
            )
        }

    /** The ids of every meal record HyperShop has there; null when that cannot be looked at. */
    private suspend fun ownIds(): Set<String>? =
        store.own(0, repo.clock() + LOOK_MARGIN)?.map { it.clientRecordId }?.filter { HealthContract.mealId(it) != null }?.toSet()

    /**
     * What lets one call of "Remove" through, asked immediately before every one of them: the app on the screen, Health
     * Connect there, the permission held. (The sync's [Pass.admit] also asks about the switch, the log and the meal's
     * row; none of those is what a removal stands on: it was asked for by name, turns the switch off itself, and names
     * records, not meals.) Where one fails the removal stops there: what Health Connect has taken is noted, what was
     * never asked about is kept as it was, and nothing is said to be complete.
     */
    private suspend fun admitRemoval() {
        if (!foreground()) throw HealthFailure(HealthError.TRANSIENT)
        if (store.availability() != HealthAvailability.AVAILABLE) throw HealthFailure(HealthError.UNAVAILABLE)
        if (!store.canWrite()) throw HealthFailure(HealthError.NO_PERMISSION)
    }

    /**
     * Deletes [ids], together or, where Health Connect will not take them together, each on its own: those it took
     * join [accepted], those it still would not take [refused]. Every call, the one for all of them and each single one
     * after it, is let through by [admitRemoval] first. Anything else stops the removal (thrown).
     */
    private suspend fun delete(
        ids: List<String>,
        accepted: MutableSet<String>,
        refused: MutableSet<String>,
    ) {
        try {
            admitRemoval()
            store.delete(ids)
            accepted += ids
            return
        } catch (f: HealthFailure) {
            if (f.kind != HealthError.REJECTED) throw f
        }
        for (id in ids) {
            try {
                admitRemoval()
                store.delete(listOf(id))
                accepted += id
            } catch (f: HealthFailure) {
                if (f.kind != HealthError.REJECTED) throw f
                refused += id
            }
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
                owned = e.owned,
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
                owned = l.owned,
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
         *
         * [created]: the write was the meal's own logging, under an id made for it just now. With sharing on, its
         * record is this log's own from the start ([HealthLedger.owned]): nothing can be there under that id yet. A
         * meal that was here before (restored, or logged while sharing was off) is not known to be, and is looked for.
         */
        internal suspend fun changed(
            dao: ListDao,
            mealId: String,
            created: Boolean = false,
        ) {
            if (dao.healthSharing()?.enabled == true) {
                dao.insertHealthLedger(HealthLedgerEntity(mealId = mealId, pending = true, owned = created))
            }
            dao.markHealthLedger(mealId)
        }

        /**
         * A backup was restored, in this transaction: sharing goes off, and says why if it was on; every mark goes; and
         * it is another log now ([HealthSharingEntity.generation]), so a pass under way sends nothing more. What the
         * ledger knows of Health Connect stays, for this is still the same Health Connect: that a record is there, and
         * under which `clientRecordVersion`. Which version of the meal it is of is forgotten, and that it is this
         * log's own: the log is another log, the same version number in it may be another state of the meal, and the
         * record may be of a newer one.
         */
        internal suspend fun restored(dao: ListDao) {
            val was = dao.healthSharing() ?: HealthSharingEntity()
            dao.putHealthSharing(
                was.copy(
                    enabled = false,
                    stoppedBy = if (was.enabled) STOPPED_BY_RESTORE else was.stoppedBy,
                    generation = was.generation + 1,
                ),
            )
            dao.clearHealthPending()
            dao.forgetHealthVersions()
        }

        /** The database turned up on another install (a system restore, another phone): none of it is about this one. */
        internal suspend fun movedHere(dao: ListDao) {
            val was = dao.healthSharing()
            dao.clearHealthLedger()
            dao.putHealthSharing(HealthSharingEntity(generation = (was?.generation ?: 0) + 1))
        }

        const val STOPPED_BY_RESTORE = "RESTORE"

        /** Health Connect took the call, and the record is not as it was sent. */
        const val UNCONFIRMED = "UNCONFIRMED"
    }
}
