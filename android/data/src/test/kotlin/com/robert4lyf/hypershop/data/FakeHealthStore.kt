package com.robert4lyf.hypershop.data

import com.robert4lyf.hypershop.core.health.HealthRecord

/**
 * Health Connect as the pages describe it, for the sync's tests. The two things the pages do not settle are both
 * here to be chosen: what a write under a version that is not higher does ([notHigher]), and what a delete of an id
 * that is not there does ([rejectMissingDelete]). Nothing in it is another app's: [HealthStore] cannot name one.
 */
class FakeHealthStore : HealthStore {
    /** "The process ignores the change" (Write data), or it is "written as new data" (Synchronize data). */
    enum class NotHigher { IGNORED, WRITTEN }

    var available = HealthAvailability.AVAILABLE
    var permission = true

    /** Whether HyperShop may read its own records back. */
    var canRead = true

    /** Reading back is allowed and shows nothing of ours: a Health Connect that keeps an app's own records from it. */
    var readsNothing = false
    var notHigher = NotHigher.IGNORED
    var rejectMissingDelete = false

    /** HyperShop's records, by `clientRecordId`. */
    val records = LinkedHashMap<String, HealthRecord>()

    /** Every call made, in order: "upsert 2", "delete 1", "own". */
    val calls = ArrayList<String>()

    /** The next writes and deletes fail with these, before anything is changed. */
    val failures = ArrayDeque<HealthError>()

    /** A record Health Connect will not take. */
    var refuses: (HealthRecord) -> Boolean = { false }

    /** Every write and delete fails with this, though [permission] and [available] say all is well. */
    var always: HealthError? = null

    /** Something else writes each record again at once, under a version this much higher. */
    var outbid = 0L

    /** Runs as HyperShop's own records are read back: whatever happens to the app or the log during a look. */
    var onOwn: (suspend () -> Unit)? = null

    /** Runs each time the permission is asked about, with how many times that is now. */
    var onCanWrite: ((Int) -> Unit)? = null
    private var asked = 0

    /** Every record any write call has carried, applied or not, in order. */
    val sent = ArrayList<HealthRecord>()

    /** Every id any delete call has named, in order. */
    val deleted = ArrayList<String>()

    /** Runs once a write or delete has been applied: a process that dies there, or a meal changed in that moment. */
    var afterChange: (suspend () -> Unit)? = null

    val writes: Int get() = calls.count { it.startsWith("upsert") }
    val deletes: Int get() = calls.count { it.startsWith("delete") }
    val changes: Int get() = writes + deletes

    private fun gate() {
        if (available != HealthAvailability.AVAILABLE) throw HealthFailure(HealthError.UNAVAILABLE)
        if (!permission) throw HealthFailure(HealthError.NO_PERMISSION)
    }

    override suspend fun availability() = available

    override suspend fun canWrite(): Boolean {
        onCanWrite?.invoke(++asked)
        return permission
    }

    override suspend fun own(
        fromMillis: Long,
        toMillis: Long,
    ): List<OwnRecord>? {
        calls += "own"
        gate()
        onOwn?.invoke()
        if (!canRead) return null
        if (readsNothing) return emptyList()
        return records.values.filter { it.endMillis in fromMillis..toMillis }.map { OwnRecord(it.clientRecordId, it.version, it.endMillis) }
    }

    override suspend fun upsert(records: List<HealthRecord>) {
        calls += "upsert ${records.size}"
        sent += records
        gate()
        failures.removeFirstOrNull()?.let { throw HealthFailure(it) }
        always?.let { throw HealthFailure(it) }
        // One that is refused and none is written.
        if (records.any(refuses)) throw HealthFailure(HealthError.REJECTED)
        for (r in records) {
            val there = this.records[r.clientRecordId]
            if (there == null || r.version > there.version || notHigher == NotHigher.WRITTEN) this.records[r.clientRecordId] = r
            if (outbid > 0) this.records[r.clientRecordId] = r.copy(version = r.version + outbid, energyKcal = null, proteinG = r.proteinG)
        }
        afterChange?.invoke()
    }

    override suspend fun delete(clientRecordIds: List<String>) {
        calls += "delete ${clientRecordIds.size}"
        deleted += clientRecordIds
        gate()
        failures.removeFirstOrNull()?.let { throw HealthFailure(it) }
        always?.let { throw HealthFailure(it) }
        if (rejectMissingDelete && clientRecordIds.any { it !in records }) throw HealthFailure(HealthError.REJECTED)
        clientRecordIds.forEach { records.remove(it) }
        afterChange?.invoke()
    }
}
