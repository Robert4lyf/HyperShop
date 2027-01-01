package com.robert4lyf.hypershop.health

import android.content.Context
import android.content.Intent
import android.os.RemoteException
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.health.HealthRecord
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.data.HealthAvailability
import com.robert4lyf.hypershop.data.HealthError
import com.robert4lyf.hypershop.data.HealthFailure
import com.robert4lyf.hypershop.data.OwnRecord
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.ZoneOffset

/**
 * Health Connect itself (docs/decisions/004-health-connect.md): the only file that knows the SDK. It writes and
 * deletes nutrition records by their `clientRecordId`, and reads back only HyperShop's own, by data origin. It logs
 * nothing: no figure, time or id of a meal is ever put in a message.
 */
class HealthConnectStore(
    private val context: Context,
) : HealthLink {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    override suspend fun availability(): HealthAvailability =
        when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.NEEDS_UPDATE
            else -> HealthAvailability.UNSUPPORTED
        }

    override suspend fun canWrite(): Boolean = calling { WRITE_NUTRITION in client.permissionController.getGrantedPermissions() }

    override suspend fun own(
        fromMillis: Long,
        toMillis: Long,
    ): List<OwnRecord>? =
        calling {
            val found = ArrayList<OwnRecord>()
            var token: String? = null
            var pages = 0
            do {
                // More than this is not something to read in one go: the caller is told it could not look.
                if (pages++ == MAX_PAGES) return@calling null
                val page =
                    try {
                        client.readRecords(ownRequest(context.packageName, fromMillis, toMillis, token))
                    } catch (_: SecurityException) {
                        // Reading back is not allowed here, even of our own. The sync goes on without looking.
                        return@calling null
                    }
                for (r in page.records) {
                    val id = r.metadata.clientRecordId ?: continue
                    val end = r.endTime.toEpochMilli()
                    // Ours by origin, a meal's by its prefix, and ending in the range asked about.
                    if (r.metadata.dataOrigin.packageName != context.packageName) continue
                    if (HealthContract.mealId(id) == null || end !in fromMillis..toMillis) continue
                    found += OwnRecord(id, r.metadata.clientRecordVersion, end)
                }
                token = page.pageToken
            } while (token != null)
            found
        }

    override suspend fun upsert(records: List<HealthRecord>) {
        calling { client.insertRecords(records.map(::nutritionRecord)) }
    }

    override suspend fun delete(clientRecordIds: List<String>) {
        // By id, and only ever a meal record's id: never a time range, never a record id of anyone's.
        val ids = clientRecordIds.filter { HealthContract.mealId(it) != null }
        if (ids.isEmpty()) return
        calling { client.deleteRecords(NutritionRecord::class, recordIdsList = emptyList(), clientRecordIdsList = ids) }
    }

    override fun askToWrite(): ActivityResultContract<Unit, Boolean> {
        val inner = PermissionController.createRequestPermissionResultContract()
        return object : ActivityResultContract<Unit, Boolean>() {
            override fun createIntent(
                context: Context,
                input: Unit,
            ): Intent = inner.createIntent(context, setOf(WRITE_NUTRITION))

            override fun parseResult(
                resultCode: Int,
                intent: Intent?,
            ): Boolean = WRITE_NUTRITION in inner.parseResult(resultCode, intent)
        }
    }

    // Not resolved first: what this app may see of other packages says nothing about what the system will open.
    override fun manage(context: Context): Intent? =
        runCatching {
            HealthConnectClient.getHealthConnectManageDataIntent(context).takeIf {
                HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
            }
        }.getOrNull()

    private suspend fun <T> calling(block: suspend () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HealthFailure) {
            throw e
        } catch (e: Exception) {
            throw HealthFailure(kind(e))
        }

    companion object {
        /** The one permission HyperShop asks Health Connect for. */
        val WRITE_NUTRITION: String = HealthPermission.getWritePermission(NutritionRecord::class)

        private const val PAGE = 1000
        private const val MAX_PAGES = 5

        /**
         * Every way the SDK fails, as one of four kinds. Nothing of the exception is kept but its kind: a message may
         * name a record. The SDK's own mapping is: no permission, SecurityException; a bad argument,
         * IllegalArgumentException; storage, IOException; the service itself, RemoteException or IllegalStateException.
         */
        fun kind(e: Exception): HealthError =
            when (e) {
                is SecurityException -> HealthError.NO_PERMISSION
                is IllegalArgumentException -> HealthError.REJECTED
                is UnsupportedOperationException -> HealthError.UNAVAILABLE
                is IOException, is RemoteException, is IllegalStateException -> HealthError.TRANSIENT
                else -> HealthError.TRANSIENT
            }

        /**
         * HyperShop's own nutrition records around [fromMillis]..[toMillis]: by data origin, so never another app's.
         * A little wider at the start than asked, since a record is found by where it starts and is kept by where it ends.
         */
        fun ownRequest(
            packageName: String,
            fromMillis: Long,
            toMillis: Long,
            pageToken: String? = null,
        ) = ReadRecordsRequest(
            recordType = NutritionRecord::class,
            timeRangeFilter =
                TimeRangeFilter.between(
                    Instant.ofEpochMilli(maxOf(0, fromMillis - 2 * HealthContract.INTERVAL_MILLIS)),
                    Instant.ofEpochMilli(toMillis + 1),
                ),
            dataOriginFilter = setOf(DataOrigin(packageName)),
            pageSize = PAGE,
            pageToken = pageToken,
        )

        /**
         * [r] as the SDK's record: the five figures it has and nothing else. No name, no meal type, no device. A manual
         * entry: you said you ate it. The SDK checks its own ranges as this is built.
         */
        fun nutritionRecord(r: HealthRecord): NutritionRecord {
            val offset = ZoneOffset.ofTotalSeconds(r.offsetSeconds)
            return NutritionRecord(
                startTime = Instant.ofEpochMilli(r.startMillis),
                startZoneOffset = offset,
                endTime = Instant.ofEpochMilli(r.endMillis),
                endZoneOffset = offset,
                metadata = Metadata.manualEntry(clientRecordId = r.clientRecordId, clientRecordVersion = r.version),
                energy = r.energyKcal?.let { Energy.kilocalories(it.toDouble()) },
                protein = r.proteinG?.let { Mass.grams(it.toDouble()) },
                totalCarbohydrate = r.carbohydrateG?.let { Mass.grams(it.toDouble()) },
                totalFat = r.fatG?.let { Mass.grams(it.toDouble()) },
                dietaryFiber = r.fibreG?.let { Mass.grams(it.toDouble()) },
            )
        }

        /** The nearest double to an exact amount: sixteen significant digits, and never a nought for what is not one. */
        private fun Exact.toDouble(): Double = BigDecimal(num).divide(BigDecimal(den), MathContext.DECIMAL64).toDouble()
    }
}
