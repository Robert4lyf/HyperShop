package com.robert4lyf.hypershop.core.health

import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.LoggedPortions
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Stage 4E changed the food table and how lines are read. A meal logged before it is what it was: its snapshot is
 * read back as it was kept, what was eaten is that times the portions, and its Health Connect record is made from
 * that and nothing else. The recipe it came from reads differently today; nothing here works it out again.
 */
class HealthUnchangedByTheTableTest {
    private val london = ZoneId.of("Europe/London")
    private val day = LocalDate.of(2026, 12, 20)

    private fun x(s: String) = Exact.parseCell(s)!!

    /**
     * A snapshot as the app kept it under the table of Stage 4A to 4C (`cofid2021-819969d7bbfb`), for a chilli whose
     * passata, beans and thighs were then asked about: partial, and said to be. The text is what was in the database.
     */
    private val kept =
        """{"calc":1,"source":"RECIPE","figures":{"ENERGY":{"amount":"91.7475","coverage":"PARTIAL"},""" +
            """"PROTEIN":{"amount":"0.9145","coverage":"PARTIAL"},"FAT":{"amount":"6.9418","coverage":"PARTIAL"},""" +
            """"CARBOHYDRATE":{"amount":"6.0317","coverage":"PARTIAL"},"FIBRE":{"amount":"1.1908","coverage":"PARTIAL"}},""" +
            """"recipe":"0123456789abcdef0123456789abcdef","reference":"cofid2021-819969d7bbfb","portionsMade":"4",""" +
            """"portionsFrom":"RECIPE","takenAt":1797000000000}"""

    /** One whose figures were whole when it was logged: every line counted, under the old table. */
    private val whole =
        """{"calc":1,"source":"RECIPE","figures":{"ENERGY":{"amount":"476.25","coverage":"COMPLETE"},""" +
            """"PROTEIN":{"amount":"37.175","coverage":"COMPLETE"},"FAT":{"amount":"12.4","coverage":"COMPLETE"},""" +
            """"CARBOHYDRATE":{"amount":"51.0021","coverage":"COMPLETE"},"FIBRE":{"amount":"3.2","coverage":"SO_FAR"}},""" +
            """"recipe":"0123456789abcdef0123456789abcdef","reference":"cofid2021-819969d7bbfb","portionsMade":"4",""" +
            """"portionsFrom":"RECIPE","takenAt":1797000000000}"""

    private fun meal(
        snapshot: MealSnapshot,
        portions: String,
    ) = SharedMeal(
        id = "5f0c1d7e-0000-4000-8000-000000000001",
        version = 1,
        updatedAt = 1_797_000_100_000,
        deleted = false,
        at = EatenAt.of(day, LocalTime.of(19, 0), london),
        portions = x(portions),
        snapshot = snapshot,
    )

    private fun record(m: SharedMeal) = (HealthMapper.wanted(m, m.at.instant.toEpochMilli() + 1) as Wanted.Record).record

    @Test
    fun aMealLoggedUnderTheOldTableIsReadBackAsItWasKept() {
        val s = MealSnapshot.decode(kept)!!
        assertNull(s.problem())
        assertEquals("cofid2021-819969d7bbfb", s.reference)
        assertEquals(FigureSource.RECIPE, s.source)
        assertEquals(listOf("91.7475", "0.9145", "6.9418", "6.0317", "1.1908"), Nutrient.entries.map { s[it].amount })
        assertEquals(Coverage.PARTIAL, s[Nutrient.ENERGY].coverage)
        // Kept again, it is the same text: nothing about it is brought up to date.
        assertEquals(s, MealSnapshot.decode(s.encode()))
        // What was eaten is that times the portions, exactly.
        assertEquals(x("137.62125"), LoggedPortions(s, x("1.5")).amount(Nutrient.ENERGY))
    }

    @Test
    fun itsHealthConnectRecordIsMadeFromThatAndIsWhatItWas() {
        // Partial when it was logged: no figure of it was shared then, and none is now, though the same recipe read
        // today would count more of it. With no figure to share it has no record at all.
        val partial = meal(MealSnapshot.decode(kept)!!, "1")
        assertEquals(Wanted.Nothing(NoRecord.NO_FIGURES), HealthMapper.wanted(partial, partial.at.instant.toEpochMilli() + 1))
        // Whole when it was logged: the same four figures, times the portions; the fibre, never agreed to, still absent.
        val r = record(meal(MealSnapshot.decode(whole)!!, "2"))
        assertEquals(listOf(x("952.5"), x("74.35"), x("102.0042"), x("24.8"), null), r.figures)
        assertEquals("hypershop.meal.1.5f0c1d7e-0000-4000-8000-000000000001", r.clientRecordId)
        assertEquals(1, HealthContract.VERSION)
    }

    @Test
    fun theRecipeReadsDifferentlyTodayAndTheMealDoesNot() {
        // The same lines today: the passata is counted now, so today's figure is not the one that was logged.
        val said = listOf("350g passata", "2 tbsp sunflower oil", "2 onions sliced", "3 garlic cloves finely chopped")
        val lines = RuleParser().parseLines(said)
        val today = NutritionCalculator().estimate(lines, UnitLocale.METRIC, 4)
        val now = MealSnapshot.of(today, FigureSource.RECIPE, takenAt = 1)
        val then = MealSnapshot.decode(kept)!!
        assertNotEquals(then[Nutrient.ENERGY].amount, now[Nutrient.ENERGY].amount)
        assertNotEquals(then.reference, now.reference)
        // A snapshot taken today keeps its figures to four places like any other, whatever the table prints them to.
        // (121.6611 passata + 248.0641 oil + 100.1 onions + 8.82 garlic) / 4.
        assertEquals("119.6588", now[Nutrient.ENERGY].amount)
        assertEquals(now, MealSnapshot.decode(now.encode()))
    }
}
