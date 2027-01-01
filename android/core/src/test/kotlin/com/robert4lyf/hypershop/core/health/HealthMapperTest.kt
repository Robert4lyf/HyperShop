package com.robert4lyf.hypershop.core.health

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.LoggedFigure
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NoFigures
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.Usual
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Stage 4C, the pure part: a logged meal as a Health Connect record ([HealthMapper]). What is shared is what is
 * complete and known and nothing else; nothing is a false nought, nothing is clipped, and a record says when it was
 * eaten by where it ends. docs/health-connect-contract.md is this file in words.
 */
class HealthMapperTest {
    private val london = ZoneId.of("Europe/London")
    private val day = LocalDate.of(2027, 1, 14)
    private val now = day.atTime(23, 0).atZone(london).toInstant().toEpochMilli()

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private fun typed(
        kcal: String? = "400",
        protein: String? = "30",
        fat: String? = "10",
        carbs: String? = "50",
        fibre: String? = "6",
    ) = MealSnapshot.typed(
        mapOf(
            Nutrient.ENERGY to kcal?.let(::x),
            Nutrient.PROTEIN to protein?.let(::x),
            Nutrient.FAT to fat?.let(::x),
            Nutrient.CARBOHYDRATE to carbs?.let(::x),
            Nutrient.FIBRE to fibre?.let(::x),
        ),
        takenAt = 1,
    )

    private fun meal(
        snapshot: MealSnapshot = typed(),
        portions: Exact = Exact.ONE,
        at: EatenAt = EatenAt.of(day, LocalTime.of(12, 30), london),
        deleted: Boolean = false,
        version: Int = 1,
        updatedAt: Long = 1_800_000_000_000,
    ) = SharedMeal("5f0c1d7e-0000-4000-8000-000000000001", version, updatedAt, deleted, at, portions, snapshot)

    /** A record as it would be written once its time has come ([aMealWhoseTimeHasNotComeWaitsAndIsNotWrittenAhead] is about before). */
    private fun record(m: SharedMeal) = (HealthMapper.wanted(m, maxOf(now, m.at.instant.toEpochMilli())) as Wanted.Record).record

    private fun why(m: SharedMeal?) = (HealthMapper.wanted(m, now) as Wanted.Nothing).why

    /** A snapshot with one figure of each kind there is. */
    private fun mixed() =
        MealSnapshot(
            source = FigureSource.RECIPE,
            figures =
                mapOf(
                    Nutrient.ENERGY to LoggedFigure("476.25", Coverage.COMPLETE),
                    Nutrient.PROTEIN to LoggedFigure("37", Coverage.PARTIAL),
                    Nutrient.FAT to LoggedFigure("12", Coverage.SO_FAR),
                    Nutrient.CARBOHYDRATE to LoggedFigure("0", Coverage.COMPLETE, trace = true),
                    Nutrient.FIBRE to LoggedFigure(),
                ),
            takenAt = 1,
        )

    // ---- what is shared -------------------------------------------------------------------

    @Test
    fun everyCompleteFigureIsSharedInItsOwnField() {
        val r = record(meal())
        assertEquals(x("400"), r.energyKcal)
        assertEquals(x("30"), r.proteinG)
        assertEquals(x("10"), r.fatG)
        assertEquals(x("50"), r.carbohydrateG)
        assertEquals(x("6"), r.fibreG)
    }

    @Test
    fun aPartialFigureAnUnagreedOneATraceAndAnUnknownOneAreEachAbsentAndNeverNought() {
        val m = meal(mixed())
        assertNull(mixed().problem())
        val r = record(m)
        assertEquals(x("476.25"), r.energyKcal)
        // Partial: some of it is known, and sharing it would pass a part off as the whole.
        assertNull(r.proteinG)
        // "Estimated so far": lines were left out and nobody agreed to that.
        assertNull(r.fatG)
        // A trace is kept as amount "0": it must never reach a reader as nought.
        assertNull(r.carbohydrateG)
        assertNull(r.fibreG)
        for (n in Nutrient.entries.filter { it != Nutrient.ENERGY }) assertNull(HealthMapper.shared(m, n), "$n")
    }

    @Test
    fun aKnownNoughtIsNoughtAndNotAbsent() {
        val r = record(meal(typed(kcal = "0", protein = "0", fat = null, carbs = "12.5", fibre = "0")))
        assertEquals(Exact.ZERO, r.energyKcal)
        assertEquals(Exact.ZERO, r.proteinG)
        assertNull(r.fatG)
        assertEquals(x("12.5"), r.carbohydrateG)
        assertEquals(Exact.ZERO, r.fibreG)
        // And a meal known to be nothing but noughts is still a record: a nought is a figure.
        assertEquals(List(5) { Exact.ZERO }, record(meal(typed("0", "0", "0", "0", "0"))).figures)
    }

    @Test
    fun withNothingCompleteThereIsNoRecord() {
        assertEquals(NoRecord.NO_FIGURES, why(meal(MealSnapshot.unknown(NoFigures.NO_PORTIONS))))
        assertEquals(NoRecord.NO_FIGURES, why(meal(MealSnapshot.unknown(NoFigures.OLD_BATCH))))
        assertEquals(NoRecord.NO_FIGURES, why(meal(typed(null, null, null, null, null))))
        val partialOnly =
            mixed().copy(figures = mixed().figures + (Nutrient.ENERGY to LoggedFigure("476", Coverage.PARTIAL)))
        assertNull(partialOnly.problem())
        assertEquals(NoRecord.NO_FIGURES, why(meal(partialOnly)))
    }

    @Test
    fun aDeletedMealAndARowThatCannotBeReadHaveNoRecord() {
        assertEquals(NoRecord.DELETED, why(meal(deleted = true)))
        assertEquals(NoRecord.UNREADABLE, why(null))
    }

    // ---- portions -------------------------------------------------------------------------

    @Test
    fun whatWasEatenIsOnePortionTimesThePortionsExactly() {
        assertEquals(x("600"), record(meal(portions = Exact.of(3, 2))).energyKcal)
        assertEquals(x("200"), record(meal(portions = Exact.of(1, 2))).energyKcal)
        // A third of a portion is a third: not 133.3333.
        val third = record(meal(portions = Exact.of(1, 3)))
        assertEquals(Exact.of(400, 3), third.energyKcal)
        assertEquals(Exact.of(2), third.fibreG)
        assertEquals(x("8000"), record(meal(portions = Exact.of(20))).energyKcal)
        // A small amount of a small portion is still not nought.
        val tiny = record(meal(typed(kcal = "0.0001"), portions = Exact.of(1, 100))).energyKcal!!
        assertTrue(tiny.isPositive)
    }

    // ---- the SDK's range ------------------------------------------------------------------

    @Test
    fun aFigureAtTheLimitIsSharedAndOnePastItIsNotClippedButLeavesNoRecord() {
        // 10,000 kcal a portion, ten portions: exactly what Health Connect takes.
        val at = record(meal(typed(kcal = "10000"), portions = Exact.of(10)))
        assertEquals(HealthContract.MAX, at.energyKcal)
        // Twenty portions: 200,000 kcal. Not 100,000, and not a record with the energy missing.
        assertEquals(NoRecord.OUT_OF_RANGE, why(meal(typed(kcal = "10000"), portions = Exact.of(20))))
        assertEquals(NoRecord.OUT_OF_RANGE, why(meal(typed(protein = "2000"), portions = Exact.of(51))))
        assertEquals(x("100000"), record(meal(typed(protein = "2000"), portions = Exact.of(50))).proteinG)
        assertEquals(NoRecord.OUT_OF_RANGE, why(meal(typed(kcal = "5000.01"), portions = Exact.of(20))))
    }

    // ---- where the figures come from --------------------------------------------------------

    @Test
    fun aRecordIsMadeFromTheMealsOwnSnapshotWhateverItsSource() {
        // The same figures, as a recipe's, a freezer batch's and typed: the record is the snapshot's, and nothing
        // here can look at today's recipe.
        val figures = typed().figures
        for (source in listOf(FigureSource.RECIPE, FigureSource.BATCH, FigureSource.TYPED)) {
            val r = record(meal(MealSnapshot(source = source, figures = figures, recipe = "h1", reference = "t1", takenAt = 9)))
            assertEquals(record(meal()).figures, r.figures, "$source")
        }
    }

    @Test
    fun aRealRecipesPortionSharesOnlyWhatItsEstimateHasWhole() {
        val calc = NutritionCalculator()
        val parser = RuleParser()

        fun snapshot(vararg lines: String) =
            MealSnapshot.of(
                calc.estimate(parser.parseLines(lines.toList()), UnitLocale.METRIC, 4, NutritionEdits.NONE, Usual.NONE),
                FigureSource.RECIPE,
                takenAt = 1,
            )
        val whole = snapshot("400g plain flour", "100g butter", "200g caster sugar")
        val r = record(meal(whole, portions = Exact.of(2)))
        for (n in Nutrient.entries) {
            val shared = HealthMapper.shared(meal(whole, portions = Exact.of(2)), n)
            if (whole[n].coverage == Coverage.COMPLETE && !whole[n].trace) {
                assertEquals(whole[n].value!! * Exact.of(2), shared, "$n")
            } else {
                assertNull(shared, "$n")
            }
        }
        assertEquals(whole[Nutrient.ENERGY].value!! * Exact.of(2), r.energyKcal)
        // A line nobody can weigh makes the estimate partial: nothing of it is passed off as the whole.
        val short = snapshot("400g plain flour", "some butter")
        assertTrue(Nutrient.entries.any { short[it].coverage != Coverage.COMPLETE })
        for (n in Nutrient.entries.filter { short[it].coverage != Coverage.COMPLETE }) assertNull(HealthMapper.shared(meal(short), n), "$n")
    }

    // ---- when -----------------------------------------------------------------------------

    @Test
    fun aRecordEndsWhenTheMealWasEatenAndStartsAMinuteBefore() {
        val at = EatenAt.of(day, LocalTime.of(12, 30), london)
        val r = record(meal(at = at))
        assertEquals(at.instant.toEpochMilli(), r.endMillis)
        assertEquals(60_000, r.endMillis - r.startMillis)
        assertEquals(0, r.offsetSeconds)
        assertEquals(0L, r.endMillis % 60_000)
    }

    private fun localDay(r: HealthRecord): LocalDate =
        Instant.ofEpochMilli(r.endMillis).atOffset(ZoneOffset.ofTotalSeconds(r.offsetSeconds)).toLocalDate()

    @Test
    fun aMealAtMidnightIsTheNewDaysByItsEndThoughItStartsTheDayBefore() {
        val r = record(meal(at = EatenAt.of(day, LocalTime.MIDNIGHT, london)))
        assertEquals(day, localDay(r))
        val start = Instant.ofEpochMilli(r.startMillis).atOffset(ZoneOffset.ofTotalSeconds(r.offsetSeconds))
        assertEquals(day.minusDays(1), start.toLocalDate())
        // The last minute of the day before is that day's.
        assertEquals(day.minusDays(1), localDay(record(meal(at = EatenAt.of(day.minusDays(1), LocalTime.of(23, 59), london)))))
    }

    @Test
    fun theDayIsTheWallClocksWhereItWasEatenWhateverUtcSays() {
        // 00:30 on the 15th in Auckland is still the 14th in UTC; 23:30 on the 14th in Honolulu is the 15th there.
        val auckland = record(meal(at = EatenAt.of(LocalDate.of(2027, 1, 15), LocalTime.of(0, 30), ZoneId.of("Pacific/Auckland"))))
        assertEquals(13 * 3600, auckland.offsetSeconds)
        assertEquals(LocalDate.of(2027, 1, 15), localDay(auckland))
        assertEquals(LocalDate.of(2027, 1, 14), Instant.ofEpochMilli(auckland.endMillis).atOffset(ZoneOffset.UTC).toLocalDate())
        val honolulu = record(meal(at = EatenAt.of(day, LocalTime.of(23, 30), ZoneId.of("Pacific/Honolulu"))))
        assertEquals(-10 * 3600, honolulu.offsetSeconds)
        assertEquals(day, localDay(honolulu))
        assertEquals(day.plusDays(1), Instant.ofEpochMilli(honolulu.endMillis).atOffset(ZoneOffset.UTC).toLocalDate())
    }

    @Test
    fun theNightTheClocksGoForwardAndTheNightTheyGoBack() {
        // 28 March 2027, London: 01:30 does not happen; the clocks showed 02:30, an hour ahead of UTC.
        val forward = record(meal(at = EatenAt.of(LocalDate.of(2027, 3, 28), LocalTime.of(1, 30), london)))
        assertEquals(3600, forward.offsetSeconds)
        assertEquals(Instant.parse("2027-03-28T01:30:00Z").toEpochMilli(), forward.endMillis)
        assertEquals(LocalDate.of(2027, 3, 28), localDay(forward))
        // 31 October 2027: 01:30 happens twice. The two records are an hour apart and differ by their offset.
        val first = record(meal(at = EatenAt.at(Instant.parse("2027-10-31T00:30:00Z").toEpochMilli(), london)))
        val second = record(meal(at = EatenAt.at(Instant.parse("2027-10-31T01:30:00Z").toEpochMilli(), london)))
        assertEquals(3600, first.offsetSeconds)
        assertEquals(0, second.offsetSeconds)
        assertEquals(3_600_000, second.endMillis - first.endMillis)
        assertEquals(localDay(first), localDay(second))
        // A meal just after midnight that night keeps summer time's offset: the 31st, not the 30th.
        val early = record(meal(at = EatenAt.of(LocalDate.of(2027, 10, 31), LocalTime.of(0, 5), london)))
        assertEquals(3600, early.offsetSeconds)
        assertEquals(LocalDate.of(2027, 10, 31), localDay(early))
    }

    @Test
    fun aMealWhoseTimeHasNotComeWaitsAndIsNotWrittenAhead() {
        val later = EatenAt.at(now + 5 * 60_000, london)
        val w = HealthMapper.wanted(meal(at = later), now) as Wanted.Nothing
        assertEquals(NoRecord.NOT_YET, w.why)
        assertEquals(later.instant.toEpochMilli(), w.until)
        // This minute has come.
        assertTrue(HealthMapper.wanted(meal(at = EatenAt.at(now, london)), now) is Wanted.Record)
    }

    // ---- ids and versions ------------------------------------------------------------------

    @Test
    fun theIdIsThePrefixAndTheMealsUuidAndNothingElseIsOne() {
        val r = record(meal())
        assertEquals("hypershop.meal.1.5f0c1d7e-0000-4000-8000-000000000001", r.clientRecordId)
        assertEquals("5f0c1d7e-0000-4000-8000-000000000001", HealthContract.mealId(r.clientRecordId))
        assertEquals(r.clientRecordId, HealthContract.clientRecordId("5f0c1d7e-0000-4000-8000-000000000001"))
        // What the app makes is what is allowed: java.util.UUID's own text.
        repeat(20) { assertTrue(HealthContract.isMealId(java.util.UUID.randomUUID().toString())) }
        val notOne =
            listOf(
                "",
                "abc",
                "meal-test-0001",
                // Upper case, braces, no hyphens, a character too many or too few, a space, something after it.
                "5F0C1D7E-0000-4000-8000-000000000001",
                "{5f0c1d7e-0000-4000-8000-000000000001}",
                "5f0c1d7e00004000800000000000000001",
                "5f0c1d7e-0000-4000-8000-0000000000011",
                "5f0c1d7e-0000-4000-8000-00000000000",
                " 5f0c1d7e-0000-4000-8000-000000000001",
                "5f0c1d7e-0000-4000-8000-000000000001\n",
                "5f0c1d7e-0000-4000-8000-000000000001.x",
                "5f0c1d7g-0000-4000-8000-000000000001",
            )
        for (bad in notOne) {
            assertFalse(HealthContract.isMealId(bad), bad)
            assertNull(HealthContract.clientRecordId(bad), bad)
            assertNull(HealthContract.mealId(HealthContract.ID_PREFIX + bad), bad)
        }
        // Another contract's, another app's, the prefix alone, nothing.
        assertNull(HealthContract.mealId("hypershop.meal.2.5f0c1d7e-0000-4000-8000-000000000001"))
        assertNull(HealthContract.mealId("someone.else"))
        assertNull(HealthContract.mealId(HealthContract.ID_PREFIX))
        assertNull(HealthContract.mealId(null))
    }

    @Test
    fun aMealWhoseIdIsNotAUuidHasNoRecord() {
        // The app never makes one; a file could hold one. There is no record id for it, so nothing is shared of it.
        for (bad in listOf("meal-test-0001", "5F0C1D7E-0000-4000-8000-000000000001")) {
            assertEquals(NoRecord.BAD_ID, why(meal().copy(id = bad)))
            assertEquals(NoRecord.BAD_ID, why(meal(deleted = true).copy(id = bad)))
        }
    }

    @Test
    fun bothBuildsOriginsAreNamedAndTheContractIsStillTheFirst() {
        assertEquals(listOf("com.robert4lyf.hypershop", "com.robert4lyf.hypershop.debug"), HealthContract.ORIGINS)
        assertEquals(1, HealthContract.VERSION)
        assertEquals("hypershop.meal.1.", HealthContract.ID_PREFIX)
        assertEquals(60_000, HealthContract.INTERVAL_MILLIS)
    }

    @Test
    fun theVersionOnlyGoesUpAsAMealChangesHoweverTheClockBehaves() {
        var updatedAt = 1_800_000_000_000L
        var last = HealthContract.naturalVersion(updatedAt, 1)
        val steps = listOf(0L, 0L, 1L, 0L, 86_400_000L, 0L, 0L, 5L)
        for ((i, step) in steps.withIndex()) {
            // updatedAt never goes back (MealLog.later); the version always goes up by one.
            updatedAt += step
            val v = HealthContract.naturalVersion(updatedAt, i + 2)
            assertTrue(v > last, "change ${i + 2}")
            last = v
        }
        // A later edit of an older copy (after a restore) is above an earlier edit of a newer one.
        assertTrue(HealthContract.naturalVersion(1_800_000_060_000, 3) > HealthContract.naturalVersion(1_800_000_000_000, 9))
        // The same meal at the same version is the same version: a write sent twice is one write.
        assertEquals(record(meal()).version, record(meal()).version)
        assertNotEquals(record(meal()).version, record(meal(version = 2)).version)
        // The largest of both still fits, and stays positive.
        assertTrue(HealthContract.naturalVersion(Long.MAX_VALUE, Int.MAX_VALUE) > 0)
        assertTrue(HealthContract.naturalVersion(4_102_444_800_000, 1_000_000) > HealthContract.naturalVersion(4_102_444_800_000, 999_999))
        assertEquals(0, HealthContract.naturalVersion(-5, -5))
    }
}
