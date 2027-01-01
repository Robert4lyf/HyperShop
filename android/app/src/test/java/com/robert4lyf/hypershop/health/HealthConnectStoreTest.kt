package com.robert4lyf.hypershop.health

import android.content.Context
import android.os.RemoteException
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.health.HealthMapper
import com.robert4lyf.hypershop.core.health.HealthRecord
import com.robert4lyf.hypershop.core.health.NoRecord
import com.robert4lyf.hypershop.core.health.SharedMeal
import com.robert4lyf.hypershop.core.health.Wanted
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.data.HealthAvailability
import com.robert4lyf.hypershop.data.HealthError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The one file that knows the SDK ([HealthConnectStore]), as far as the JVM can take it: the records it builds are the
 * SDK's own classes, so the SDK's own checks of range and of time run here, and what it asks to read is by data origin.
 * What Health Connect then does with a write, a delete or a read is not run here: that needs a phone
 * (docs/plans/stage-4c-phone-smoke.md).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HealthConnectStoreTest {
    private val london = ZoneId.of("Europe/London")
    private val end = Instant.parse("2026-07-14T11:30:00Z").toEpochMilli()

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private fun record(
        kcal: Exact? = x("476.25"),
        protein: Exact? = x("37"),
        carbs: Exact? = null,
        fat: Exact? = Exact.ZERO,
        fibre: Exact? = null,
    ) = HealthRecord("hypershop.meal.1.5f0c1d7e-0000-4000-8000-000000000001", 42, end, 3600, kcal, protein, carbs, fat, fibre)

    @Test
    fun aRecordIsTheFiveFiguresInTheirUnitsAndNothingElse() {
        val r = HealthConnectStore.nutritionRecord(record())
        assertEquals(476.25, r.energy!!.inKilocalories, 0.0)
        assertEquals(37.0, r.protein!!.inGrams, 0.0)
        // Nought is written as nought; what is not known is not written.
        assertEquals(0.0, r.totalFat!!.inGrams, 0.0)
        assertNull(r.totalCarbohydrate)
        assertNull(r.dietaryFiber)
        // Nothing that was not asked for: no name, no kind of meal, and not one other nutrient.
        assertNull(r.name)
        assertEquals(MealType.MEAL_TYPE_UNKNOWN, r.mealType)
        val others =
            listOf(
                r.biotin, r.caffeine, r.calcium, r.energyFromFat, r.chloride, r.cholesterol, r.chromium, r.copper, r.folate,
                r.folicAcid, r.iodine, r.iron, r.magnesium, r.manganese, r.molybdenum, r.monounsaturatedFat, r.niacin,
                r.pantothenicAcid, r.phosphorus, r.polyunsaturatedFat, r.potassium, r.riboflavin, r.saturatedFat, r.selenium,
                r.sodium, r.sugar, r.thiamin, r.transFat, r.unsaturatedFat, r.vitaminA, r.vitaminB12, r.vitaminB6, r.vitaminC,
                r.vitaminD, r.vitaminE, r.vitaminK, r.zinc,
            )
        assertTrue(others.all { it == null })
    }

    @Test
    fun itEndsWhenTheMealWasEatenWithTheOffsetItWasEatenAt() {
        val r = HealthConnectStore.nutritionRecord(record())
        assertEquals(Instant.ofEpochMilli(end), r.endTime)
        assertEquals(Duration.ofSeconds(60), Duration.between(r.startTime, r.endTime))
        assertEquals(ZoneOffset.ofHours(1), r.endZoneOffset)
        assertEquals(ZoneOffset.ofHours(1), r.startZoneOffset)
        // The day a reader attributes it to: the local date of the end, at the end's offset.
        assertEquals(LocalDate.of(2026, 7, 14), r.endTime.atOffset(r.endZoneOffset!!).toLocalDate())
    }

    @Test
    fun itIsAManualEntryUnderTheMealsIdAndVersionWithNoDevice() {
        val m = HealthConnectStore.nutritionRecord(record()).metadata
        assertEquals("hypershop.meal.1.5f0c1d7e-0000-4000-8000-000000000001", m.clientRecordId)
        assertEquals(42, m.clientRecordVersion)
        assertEquals(Metadata.RECORDING_METHOD_MANUAL_ENTRY, m.recordingMethod)
        assertNull(m.device)
    }

    @Test
    fun theSdksOwnRangeIsTheMappersRange() {
        // Exactly what Health Connect documents as its most: the SDK takes it, and so does the mapper.
        val most = HealthContract.MAX
        val r = HealthConnectStore.nutritionRecord(record(kcal = most, protein = most, carbs = most, fat = most, fibre = most))
        assertEquals(100_000.0, r.energy!!.inKilocalories, 0.0)
        assertEquals(100_000.0, r.dietaryFiber!!.inGrams, 0.0)
        // One step past it, in each field: the SDK itself refuses the record. Nothing here clips it to fit.
        val past = most + x("0.0001")
        val each =
            listOf(
                record(kcal = past),
                record(protein = past),
                record(carbs = past),
                record(fat = past),
                record(fibre = past),
            )
        for (bad in each) {
            assertTrue(runCatching { HealthConnectStore.nutritionRecord(bad) }.exceptionOrNull() is IllegalArgumentException)
        }
        // The SDK's own constants, so a change to them in a later version fails here.
        assertTrue(
            runCatching {
                NutritionRecord(r.startTime, null, r.endTime, null, r.metadata, energy = Energy.kilocalories(100_000.01))
            }.isFailure,
        )
        assertTrue(
            runCatching { NutritionRecord(r.startTime, null, r.endTime, null, r.metadata, protein = Mass.grams(100_000.01)) }.isFailure,
        )
        assertNotNull(NutritionRecord(r.startTime, null, r.endTime, null, r.metadata, energy = Energy.kilocalories(0.0)))
        // And it needs a start before its end: the minute the record is given.
        assertTrue(
            runCatching { NutritionRecord(r.endTime, null, r.endTime, null, r.metadata) }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    @Test
    fun whatTheMapperWillWriteTheSdkWillBuildAndWhatItWillNotIsNeverAskedOfIt() {
        fun meal(
            kcal: String,
            portions: Exact,
        ) = SharedMeal(
            "5f0c1d7e-0000-4000-8000-000000000001",
            1,
            1_800_000_000_000,
            false,
            EatenAt.of(LocalDate.of(2026, 1, 14), LocalTime.of(0, 0), london),
            portions,
            MealSnapshot.typed(mapOf(Nutrient.ENERGY to x(kcal)), takenAt = 1),
        )
        val now = Instant.parse("2026-01-15T00:00:00Z").toEpochMilli()
        // A third of a portion: the nearest double to the exact amount, not a rounded one.
        val third = (HealthMapper.wanted(meal("400", Exact.of(1, 3)), now) as Wanted.Record).record
        val r = HealthConnectStore.nutritionRecord(third)
        assertEquals(400.0 / 3, r.energy!!.inKilocalories, 1e-12)
        // Midnight: it starts the day before and is the new day's by its end.
        assertEquals(LocalDate.of(2026, 1, 14), r.endTime.atOffset(r.endZoneOffset!!).toLocalDate())
        assertEquals(LocalDate.of(2026, 1, 13), r.startTime.atOffset(r.startZoneOffset!!).toLocalDate())
        // The most the log can hold is within what the SDK takes; twice that is stopped by the mapper, before the SDK.
        val most = (HealthMapper.wanted(meal("10000", Exact.of(10)), now) as Wanted.Record).record
        assertEquals(100_000.0, HealthConnectStore.nutritionRecord(most).energy!!.inKilocalories, 0.0)
        assertEquals(NoRecord.OUT_OF_RANGE, (HealthMapper.wanted(meal("10000", Exact.of(20)), now) as Wanted.Nothing).why)
        // Something tiny is still not nought.
        val tiny = (HealthMapper.wanted(meal("0.0001", Exact.of(1, 100)), now) as Wanted.Record).record
        assertTrue(HealthConnectStore.nutritionRecord(tiny).energy!!.inKilocalories > 0.0)
    }

    @Test
    fun readingBackAsksOnlyForHyperShopsOwnNutritionRecords() {
        val q = HealthConnectStore.ownRequest("com.robert4lyf.hypershop", end - 1_000, end + 1_000)
        assertEquals(NutritionRecord::class, q.recordType)
        // By data origin: nothing another app wrote can come back, whatever is in that range.
        assertEquals(setOf(DataOrigin("com.robert4lyf.hypershop")), q.dataOriginFilter)
        assertTrue(q.timeRangeFilter.startTime!!.toEpochMilli() <= end - 1_000 - HealthContract.INTERVAL_MILLIS)
        assertTrue(q.timeRangeFilter.endTime!!.toEpochMilli() > end + 1_000)
        assertNull(q.pageToken)
        assertEquals("next", HealthConnectStore.ownRequest("p", 0, 1, "next").pageToken)
    }

    @Test
    fun thisBuildsOwnPackageIsOneOfTheTwoOriginsTheContractNames() {
        // Unit tests run the debug build, which is also what Obtainium installs: its records are under the .debug origin.
        assertTrue(com.robert4lyf.hypershop.BuildConfig.APPLICATION_ID in HealthContract.ORIGINS)
        assertEquals("com.robert4lyf.hypershop.debug", com.robert4lyf.hypershop.BuildConfig.APPLICATION_ID)
        assertEquals(HealthContract.ORIGINS[0] + ".debug", HealthContract.ORIGINS[1])
    }

    @Test
    fun theOnePermissionIsToWriteNutrition() {
        assertEquals("android.permission.health.WRITE_NUTRITION", HealthConnectStore.WRITE_NUTRITION)
    }

    @Test
    fun everyWayTheSdkFailsIsOneOfFourKindsAndNothingOfItsMessageIsKept() {
        assertEquals(HealthError.NO_PERMISSION, HealthConnectStore.kind(SecurityException("meal 5f0c…")))
        assertEquals(HealthError.REJECTED, HealthConnectStore.kind(IllegalArgumentException("energy 999999")))
        assertEquals(HealthError.TRANSIENT, HealthConnectStore.kind(IOException()))
        assertEquals(HealthError.TRANSIENT, HealthConnectStore.kind(RemoteException()))
        assertEquals(HealthError.TRANSIENT, HealthConnectStore.kind(IllegalStateException()))
        assertEquals(HealthError.UNAVAILABLE, HealthConnectStore.kind(UnsupportedOperationException()))
        assertEquals(HealthError.TRANSIENT, HealthConnectStore.kind(RuntimeException()))
        assertEquals("REJECTED", com.robert4lyf.hypershop.data.HealthFailure(HealthError.REJECTED).message)
    }

    @Test
    fun theSdkItselfRefusesARecordThatStartsInTheFuture() {
        // Not on the pages, found by building one: the SDK checks the start against the clock. So a meal whose time has
        // not come is held back by the mapper (NoRecord.NOT_YET) and never reaches this; if one did, it is a refusal
        // of that record alone, not a crash.
        val ahead = record().copy(endMillis = System.currentTimeMillis() + 86_400_000)
        val refused = runCatching { HealthConnectStore.nutritionRecord(ahead) }.exceptionOrNull()
        assertTrue(refused is IllegalArgumentException)
        assertEquals(HealthError.REJECTED, HealthConnectStore.kind(refused as Exception))
        // A meal eaten this minute starts a minute ago: taken.
        val nowMinute = System.currentTimeMillis() / 60_000 * 60_000
        assertNotNull(HealthConnectStore.nutritionRecord(record().copy(endMillis = nowMinute)))
    }

    @Test
    fun withNoHealthConnectBehindItTheStoreAnswersAndDoesNotThrowAnythingButItsOwnFailure() =
        runBlocking {
            // Robolectric has no Health Connect. The store must still answer what it is asked, in its own terms.
            val store = HealthConnectStore(ApplicationProvider.getApplicationContext<Context>())
            assertTrue(store.availability() in HealthAvailability.entries)
            for (call in listOf<suspend () -> Any?>({
                store.canWrite()
            }, { store.own(0, 1) }, { store.upsert(listOf(record())) }, { store.delete(listOf(record().clientRecordId)) })) {
                val thrown = runCatching { call() }.exceptionOrNull()
                assertTrue("$thrown", thrown == null || thrown is com.robert4lyf.hypershop.data.HealthFailure)
            }
        }
}
