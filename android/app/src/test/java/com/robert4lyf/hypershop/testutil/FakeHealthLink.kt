package com.robert4lyf.hypershop.testutil

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import com.robert4lyf.hypershop.core.health.HealthRecord
import com.robert4lyf.hypershop.data.HealthAvailability
import com.robert4lyf.hypershop.data.HealthError
import com.robert4lyf.hypershop.data.HealthFailure
import com.robert4lyf.hypershop.data.OwnRecord
import com.robert4lyf.hypershop.health.HealthLink

/**
 * Health Connect for the app's tests: what it holds of HyperShop's, whether the permission is held, and what its
 * permission screen answers when it is shown. Not the SDK: what a phone's Health Connect does is not proved here.
 */
class FakeHealthLink : HealthLink {
    var available = HealthAvailability.AVAILABLE
    var permission = false
    var canRead = true

    /** What the person answers when Health Connect's permission screen is shown. */
    var grants = true

    /** How many times that screen has been shown. */
    var asked = 0
    val records = LinkedHashMap<String, HealthRecord>()
    val calls = ArrayList<String>()
    val failures = ArrayDeque<HealthError>()

    val changes: Int get() = calls.count { !it.startsWith("own") }

    private fun gate() {
        if (available != HealthAvailability.AVAILABLE) throw HealthFailure(HealthError.UNAVAILABLE)
        if (!permission) throw HealthFailure(HealthError.NO_PERMISSION)
    }

    override suspend fun availability() = available

    override suspend fun canWrite() = permission

    override suspend fun own(
        fromMillis: Long,
        toMillis: Long,
    ): List<OwnRecord>? {
        synchronized(calls) { calls += "own" }
        gate()
        if (!canRead) return null
        return synchronized(records) {
            records.values.filter { it.endMillis in fromMillis..toMillis }.map { OwnRecord(it.clientRecordId, it.version, it.endMillis) }
        }
    }

    override suspend fun upsert(records: List<HealthRecord>) {
        synchronized(calls) { calls += "upsert ${records.size}" }
        gate()
        failures.removeFirstOrNull()?.let { throw HealthFailure(it) }
        synchronized(this.records) {
            for (r in records) {
                val there = this.records[r.clientRecordId]
                if (there == null || r.version > there.version) this.records[r.clientRecordId] = r
            }
        }
    }

    override suspend fun delete(clientRecordIds: List<String>) {
        synchronized(calls) { calls += "delete ${clientRecordIds.size}" }
        gate()
        failures.removeFirstOrNull()?.let { throw HealthFailure(it) }
        synchronized(records) { clientRecordIds.forEach { records.remove(it) } }
    }

    /** The records as they are now, for a test on another thread than the sync's. */
    fun held(): List<HealthRecord> = synchronized(records) { records.values.toList() }

    override fun askToWrite(): ActivityResultContract<Unit, Boolean> =
        object : ActivityResultContract<Unit, Boolean>() {
            override fun createIntent(
                context: Context,
                input: Unit,
            ) = Intent("com.robert4lyf.hypershop.test.HEALTH_PERMISSION")

            override fun parseResult(
                resultCode: Int,
                intent: Intent?,
            ): Boolean = resultCode == Activity.RESULT_OK
        }

    override fun manage(context: Context): Intent? = null

    /**
     * Stands in for the system showing Health Connect's permission screen: it counts the asking, and answers as
     * [grants] says. A test provides it as the screen's `LocalActivityResultRegistryOwner`.
     */
    val screen =
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry =
                object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        asked++
                        permission = grants
                        dispatchResult(requestCode, if (grants) Activity.RESULT_OK else Activity.RESULT_CANCELED, Intent())
                    }
                }
        }
}
