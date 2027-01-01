package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Stage 4B, the pure part: what one logged meal keeps ([MealSnapshot]), how many portions may be eaten
 * ([PortionCount]), when ([EatenAt]), and how a day of them adds up ([DayLog]). The recipes are made up for the test.
 */
class MealLogTest {
    private val parser = RuleParser()
    private val calc = NutritionCalculator()

    private fun estimate(
        lines: List<String>,
        servings: Int? = 4,
        edits: NutritionEdits = NutritionEdits.NONE,
    ) = calc.estimate(parser.parseLines(lines), UnitLocale.METRIC, servings, edits, Usual.NONE)

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private val weighed = listOf("400g plain flour", "100g butter", "200g caster sugar")

    // ---- a snapshot ---------------------------------------------------------------------

    @Test
    fun aSnapshotIsOnePortionOfTheEstimateAsItStood() {
        val n = estimate(weighed)
        val s = MealSnapshot.of(n, FigureSource.RECIPE, takenAt = 1_000)
        assertNull(s.problem())
        assertEquals(FigureSource.RECIPE, s.source)
        assertEquals("4", s.portionsMade)
        assertEquals(PortionsFrom.RECIPE, s.portionsFrom)
        assertEquals(n.recipe, s.recipe)
        assertEquals(n.referenceVersion, s.reference)
        for (nutrient in Nutrient.entries) {
            val per = n.perPortion!![nutrient]
            if (n.coverage(nutrient) == Coverage.NONE) {
                assertNull(s[nutrient].amount, "$nutrient")
            } else {
                // Kept to four places of what the estimate said, exactly.
                assertEquals(per.amount.rounded(4).compareTo(s[nutrient].value!!.rounded(4)), 0, "$nutrient")
                assertEquals(n.coverage(nutrient), s[nutrient].coverage)
            }
        }
        // It reads back as itself.
        assertEquals(s, MealSnapshot.decode(s.encode()))
    }

    @Test
    fun aRecipeWithNoPortionsHasNoPortionToLogAndSaysSo() {
        val n = estimate(weighed, servings = null)
        assertNull(n.perPortion)
        val s = MealSnapshot.of(n, FigureSource.RECIPE, takenAt = 1)
        assertEquals(FigureSource.NONE, s.source)
        assertEquals(NoFigures.NO_PORTIONS, s.unknown)
        assertFalse(s.any)
        assertTrue(Nutrient.entries.all { s[it].amount == null && s[it].coverage == Coverage.NONE })
        assertNull(s.problem())
        assertEquals(s, MealSnapshot.decode(s.encode()))
    }

    @Test
    fun aPartialEstimateStaysMarkedPartial() {
        // Nobody can say what "2 chicken breasts" weigh: the estimate is partial, and so is the snapshot, for good.
        val n = estimate(listOf("400g plain flour", "2 chicken breasts"))
        assertEquals(Coverage.PARTIAL, n.coverage(Nutrient.ENERGY))
        val s = MealSnapshot.of(n, FigureSource.RECIPE, takenAt = 1)
        assertEquals(Coverage.PARTIAL, s[Nutrient.ENERGY].coverage)
        assertNotNull(s[Nutrient.ENERGY].value)
        val day = DayLog.totals(listOf(LoggedPortions(s, Exact.ONE)))
        assertTrue(day.getValue(Nutrient.ENERGY).incomplete)
        assertEquals(1, day.getValue(Nutrient.ENERGY).partial)
    }

    @Test
    fun whatIsTypedIsKeptAsTypedAndAnEmptyFieldIsNotNought() {
        val read = TypedFigures.read(mapOf(Nutrient.ENERGY to "250", Nutrient.PROTEIN to "0", Nutrient.FAT to " "))!!
        assertEquals(x("250"), read[Nutrient.ENERGY])
        assertEquals(Exact.ZERO, read[Nutrient.PROTEIN])
        assertNull(read[Nutrient.FAT])
        val s = MealSnapshot.typed(read, takenAt = 5)
        assertNull(s.problem())
        assertEquals(FigureSource.TYPED, s.source)
        assertEquals("0", s[Nutrient.PROTEIN].amount)
        assertEquals(Coverage.COMPLETE, s[Nutrient.PROTEIN].coverage)
        assertNull(s[Nutrient.FAT].amount)
        assertNull(s[Nutrient.FIBRE].amount)
        // Nothing typed at all: nothing known, and not a typed nought.
        val none = MealSnapshot.typed(TypedFigures.read(emptyMap())!!, takenAt = 5)
        assertEquals(FigureSource.NONE, none.source)
        assertFalse(none.any)
        // A slip is refused whole, never read as the nearest number.
        for (bad in listOf("-5", "1,5", "abc", "1e3", "10001")) assertNull(TypedFigures.read(mapOf(Nutrient.ENERGY to bad)), bad)
        assertNull(TypedFigures.read(mapOf(Nutrient.PROTEIN to "2001")))
    }

    @Test
    fun aSnapshotThatSaysSomethingImpossibleIsNotRead() {
        val good = MealSnapshot.of(estimate(weighed), FigureSource.RECIPE, takenAt = 1)
        val energy = good[Nutrient.ENERGY]

        fun with(f: LoggedFigure) = good.copy(figures = good.figures + (Nutrient.ENERGY to f))
        val bad =
            listOf(
                with(energy.copy(amount = null)),
                with(energy.copy(amount = "-1")),
                with(energy.copy(amount = "abc")),
                with(energy.copy(amount = "1e9")),
                with(energy.copy(amount = "100001")),
                with(LoggedFigure("12", Coverage.NONE)),
                with(LoggedFigure("12", Coverage.COMPLETE, trace = true)),
                good.copy(figures = good.figures - Nutrient.FIBRE),
                good.copy(calc = MealSnapshot.CALC + 1),
                good.copy(calc = 0),
                good.copy(source = FigureSource.NONE),
                good.copy(unknown = NoFigures.NO_PORTIONS),
                good.copy(portionsMade = "0"),
                good.copy(portionsMade = "four"),
                good.copy(takenAt = -1),
                good.copy(recipe = "x".repeat(200)),
                MealSnapshot.unknown(null).copy(source = FigureSource.TYPED),
            )
        for (b in bad) {
            assertNotNull(b.problem(), "$b")
            assertNull(MealSnapshot.decode(b.encode()), "$b")
        }
        assertNull(MealSnapshot.decode(null))
        assertNull(MealSnapshot.decode(""))
        assertNull(MealSnapshot.decode("{}"))
        assertNull(MealSnapshot.decode("x".repeat(MealSnapshot.MAX_JSON + 1)))
    }

    @Test
    fun aSnapshotDoesNotFollowTheRecipeOnceTaken() {
        val before = MealSnapshot.of(estimate(weighed), FigureSource.RECIPE, takenAt = 1)
        // The recipe corrected afterwards (portions made: 8) is another estimate; the snapshot taken is what it was.
        val n = estimate(weighed)
        val after =
            MealSnapshot.of(
                estimate(weighed, edits = NutritionEdits(portions = PortionsEdit(n.recipe, "8"))),
                FigureSource.RECIPE,
                2,
            )
        assertFalse(before.same(after))
        assertEquals("8", after.portionsMade)
        assertEquals("4", before.portionsMade)
        // The same figures taken at another moment are the same figures.
        assertTrue(before.same(before.copy(takenAt = 99)))
    }

    // ---- how many portions ---------------------------------------------------------------

    @Test
    fun portionsAreExactFractionsWithinBounds() {
        assertEquals(Exact.of(5, 4), PortionCount.parse("1.25"))
        assertEquals(Exact.of(3, 4), PortionCount.parse("3/4"))
        assertEquals(Exact.of(3, 2), PortionCount.parse("1 1/2"))
        assertEquals(Exact.of(1, 3), PortionCount.parse(" 1/3 "))
        assertEquals(Exact.of(20), PortionCount.parse("20"))
        assertEquals(Exact.of(1, 100), PortionCount.parse("0.01"))
        for (bad in listOf("", "0", "0.0", "0/3", "1/0", "-1", "20.5", "21", "1/101", "1.255", "1,5", "half", "1 1/0", "2 / ", "999")) {
            assertNull(PortionCount.parse(bad), bad)
        }
        for (e in PortionCount.QUICK + listOf(Exact.of(1, 3), Exact.of(5, 4), Exact.of(20))) {
            assertEquals(e, PortionCount.decode(PortionCount.encode(e)))
        }
        // Kept in lowest terms and in range, or it is not what the app wrote.
        for (bad in listOf(null, "", "2/4", "0", "21", "1/101", "3/2 ", "1.5", "-1/2", "1/0", "99999")) assertNull(
            PortionCount.decode(bad),
            "$bad",
        )
    }

    @Test
    fun portionsAreSaidPlainly() {
        assertEquals("½ portion", PortionCount.portions(Exact.of(1, 2)))
        assertEquals("1 portion", PortionCount.portions(Exact.ONE))
        assertEquals("1½ portions", PortionCount.portions(Exact.of(3, 2)))
        assertEquals("2 portions", PortionCount.portions(Exact.of(2)))
        assertEquals("0.75 portion", PortionCount.portions(Exact.of(3, 4)))
        assertEquals("1.25 portions", PortionCount.portions(Exact.of(5, 4)))
        assertEquals("1/3 portion", PortionCount.portions(Exact.of(1, 3)))
        assertEquals("1 1/3 portions", PortionCount.portions(Exact.of(4, 3)))
        // What a field is filled with reads back as what it was.
        for (e in PortionCount.QUICK + listOf(Exact.of(5, 2), Exact.of(1, 3), Exact.of(4, 3), Exact.of(5, 4), Exact.of(1, 100))) {
            assertEquals(e, PortionCount.parse(PortionCount.typed(e)))
        }
    }

    @Test
    fun portionsScaleASnapshotExactlyAndChangingThemIsOnlyThat() {
        val s = MealSnapshot.typed(mapOf(Nutrient.ENERGY to x("250"), Nutrient.PROTEIN to x("7.5")), takenAt = 1)
        assertEquals(x("250"), LoggedPortions(s, Exact.ONE).amount(Nutrient.ENERGY))
        assertEquals(x("125"), LoggedPortions(s, PortionCount.HALF).amount(Nutrient.ENERGY))
        assertEquals(x("375"), LoggedPortions(s, Exact.of(3, 2)).amount(Nutrient.ENERGY))
        // A third of 7.5 g is 2.5 g exactly, and three of them are the portion again.
        val third = LoggedPortions(s, Exact.of(1, 3)).amount(Nutrient.PROTEIN)!!
        assertEquals(x("2.5"), third)
        assertEquals(x("7.5"), third + third + third)
        // Nothing known stays nothing known, however many portions.
        assertNull(LoggedPortions(s, Exact.of(2)).amount(Nutrient.FAT))
    }

    // ---- when ----------------------------------------------------------------------------

    private val london = ZoneId.of("Europe/London")

    @Test
    fun aMealBelongsToTheLocalDayItWasEatenOn() {
        // 23:59 and a minute later are two days.
        val late = EatenAt.of(LocalDate.of(2027, 1, 14), LocalTime.of(23, 59), london)
        val early = EatenAt.of(LocalDate.of(2027, 1, 15), LocalTime.of(0, 0), london)
        assertEquals(late.day + 1, early.day)
        assertEquals(23 * 60 + 59, late.minute)
        assertEquals(0, early.minute)
        assertEquals(60, java.time.Duration.between(late.instant, early.instant).seconds)
        // In summer the same wall time is an hour earlier in UTC, and still that local day.
        val summer = EatenAt.of(LocalDate.of(2027, 7, 1), LocalTime.of(0, 30), london)
        assertEquals(3600, summer.offsetSeconds)
        assertEquals(LocalDate.of(2027, 7, 1), summer.date)
        assertEquals(ZonedDateTime.of(2027, 6, 30, 23, 30, 0, 0, ZoneId.of("UTC")).toInstant(), summer.instant)
        // Seconds are dropped: a meal is eaten at a minute.
        assertEquals(LocalTime.of(12, 34), EatenAt.of(LocalDate.of(2027, 1, 14), LocalTime.of(12, 34, 56), london).time)
    }

    @Test
    fun theNowOfAnotherZoneIsThatZonesDay() {
        // 23:30 UTC on 14 January is already the 15th in Tokyo and still the 14th in New York.
        val at = ZonedDateTime.of(2027, 1, 14, 23, 30, 10, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        val tokyo = EatenAt.at(at, ZoneId.of("Asia/Tokyo"))
        val newYork = EatenAt.at(at, ZoneId.of("America/New_York"))
        assertEquals(LocalDate.of(2027, 1, 15), tokyo.date)
        assertEquals(LocalDate.of(2027, 1, 14), newYork.date)
        assertEquals(LocalTime.of(8, 30), tokyo.time)
        assertEquals("Asia/Tokyo", tokyo.zone)
        // The same moment either way, to the minute; and the day kept does not move when it is read elsewhere.
        assertEquals(tokyo.instant, newYork.instant)
        assertNull(tokyo.problem())
    }

    @Test
    fun theNightTheClocksGoForwardAndTheNightTheyGoBack() {
        // 28 March 2027, London: 01:00 becomes 02:00. 01:30 was never on a clock; it is 02:30 BST.
        val skipped = EatenAt.of(LocalDate.of(2027, 3, 28), LocalTime.of(1, 30), london)
        assertEquals(LocalTime.of(2, 30), skipped.time)
        assertEquals(3600, skipped.offsetSeconds)
        assertEquals(LocalDate.of(2027, 3, 28), skipped.date)
        // 31 October 2027: 02:00 becomes 01:00. 01:30 was on the clock twice; it is the first, in summer time.
        val twice = EatenAt.of(LocalDate.of(2027, 10, 31), LocalTime.of(1, 30), london)
        assertEquals(LocalTime.of(1, 30), twice.time)
        assertEquals(3600, twice.offsetSeconds)
        // That day has 25 hours, and a meal at each end of it is on it.
        val first = EatenAt.of(LocalDate.of(2027, 10, 31), LocalTime.of(0, 0), london)
        val last = EatenAt.of(LocalDate.of(2027, 10, 31), LocalTime.of(23, 59), london)
        assertEquals(first.day, last.day)
        assertEquals(25 * 3600L - 60, java.time.Duration.between(first.instant, last.instant).seconds)
    }

    @Test
    fun aTimeThatCannotBeIsRefused() {
        val ok = EatenAt.of(LocalDate.of(2027, 1, 14), LocalTime.of(12, 0), london)
        assertNull(ok.problem())
        for (bad in listOf(
            ok.copy(day = -1),
            ok.copy(day = EatenAt.MAX_DAY + 1),
            ok.copy(minute = -1),
            ok.copy(minute = EatenAt.MINUTES_A_DAY),
            ok.copy(offsetSeconds = 19 * 3600),
            ok.copy(offsetSeconds = -19 * 3600),
            ok.copy(zone = ""),
            ok.copy(zone = "Europe/London; DROP TABLE"),
            ok.copy(zone = "x".repeat(65)),
        )) {
            assertNotNull(bad.problem(), "$bad")
        }
    }

    // ---- a day ---------------------------------------------------------------------------

    private fun typed(
        kcal: String?,
        protein: String? = null,
    ) = MealSnapshot.typed(mapOf(Nutrient.ENERGY to kcal?.let(::x), Nutrient.PROTEIN to protein?.let(::x)), takenAt = 1)

    @Test
    fun aDayIsTheSumOfWhatIsKnownAndSaysWhatIsNot() {
        val day =
            DayLog.totals(
                listOf(
                    LoggedPortions(typed("400", "30"), Exact.ONE),
                    LoggedPortions(typed("250"), Exact.of(3, 2)),
                    LoggedPortions(MealSnapshot.unknown(NoFigures.NO_PORTIONS), Exact.ONE),
                ),
            )
        val energy = day.getValue(Nutrient.ENERGY)
        assertEquals(x("775"), energy.amount)
        assertEquals(2, energy.known)
        assertEquals(1, energy.unknown)
        assertTrue(energy.incomplete)
        val protein = day.getValue(Nutrient.PROTEIN)
        assertEquals(x("30"), protein.amount)
        assertEquals(1, protein.known)
        assertEquals(2, protein.unknown)
        // Nobody typed any fat: it is not known, and it is not nought.
        val fat = day.getValue(Nutrient.FAT)
        assertTrue(fat.notKnown)
        assertEquals(3, fat.unknown)
    }

    @Test
    fun aTrueNoughtIsNotTheSameAsNothingLoggedOrNothingKnown() {
        // Water, typed as 0 kcal: known, whole, and nought.
        val water = DayLog.totals(listOf(LoggedPortions(typed("0", "0"), Exact.of(2)))).getValue(Nutrient.ENERGY)
        assertFalse(water.notKnown)
        assertFalse(water.incomplete)
        assertTrue(water.amount.isZero)
        assertFalse(water.traceOnly)
        // Nothing logged: there are no figures to speak of at all.
        val nothing = DayLog.totals(emptyList()).getValue(Nutrient.ENERGY)
        assertTrue(nothing.notKnown)
        assertEquals(0, nothing.known + nothing.unknown)
    }

    @Test
    fun theSameRecipeTwiceInADayIsTwoMeals() {
        val s = MealSnapshot.of(estimate(weighed), FigureSource.RECIPE, takenAt = 1)
        val one = DayLog.totals(listOf(LoggedPortions(s, Exact.ONE))).getValue(Nutrient.ENERGY)
        val two = DayLog.totals(listOf(LoggedPortions(s, Exact.ONE), LoggedPortions(s, Exact.ONE))).getValue(Nutrient.ENERGY)
        assertEquals(one.amount + one.amount, two.amount)
        assertEquals(2, two.known)
    }
}
