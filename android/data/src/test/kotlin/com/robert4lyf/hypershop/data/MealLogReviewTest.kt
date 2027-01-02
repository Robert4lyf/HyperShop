package com.robert4lyf.hypershop.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The review of 36fde40: what it found in the meal log's store, each as the test that failed before the fix. A log
 * that is refused changes nothing at all; a meal is of exactly the thing its review showed; an Undo is whole or is
 * nothing and says which; and nothing is eaten at a time still to come.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MealLogReviewTest {
    @get:Rule val r = DbRule()

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val meals by lazy { MealLog(r.repo) }
    private val cake = arrayOf("400g plain flour", "100g butter", "200g caster sugar")
    private var ids = 0

    @Before
    fun up() {
        r.now = today.atTime(13, 0).atZone(london).toInstant().toEpochMilli()
    }

    private fun id() = "review-test-${ids++}"

    private fun at(
        day: LocalDate = today,
        time: LocalTime = LocalTime.of(12, 0),
    ) = EatenAt.of(day, time, london)

    /** A request as the review would make it from what it shows now. */
    private suspend fun request(
        source: MealSource,
        portions: Exact = Exact.ONE,
        at: EatenAt = at(),
    ) = meals.asReviewed(source).let { LogRequest(id(), it, at, portions, meals.preview(it)!!) }

    private suspend fun rows() = r.db.dao().allMealLog()

    private suspend fun live() = rows().filter { it.deletedAt == null }

    private suspend fun freezer() = r.db.dao().freezer()

    private suspend fun portionsMade(
        key: String,
        n: String,
    ) {
        val s = r.repo.nutritionSource(key)!!
        val recipe = NutritionCalculator().estimate(s.lines, s.locale, s.servings, s.edits).recipe
        assertTrue(r.repo.setNutritionEdits(key, NutritionEdits(portions = PortionsEdit(recipe, n))))
    }

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    // ---- (1) a log that is not written changes nothing ------------------------------------

    @Test
    fun aLogThatIsNotWrittenLeavesTheFreezerExactlyAsItWas() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val line = r.repo.putInFreezer("Cake", 3, today, key)!!
            val before = freezer()
            val ok = request(MealSource.Frozen(line, takeOut = 1))
            val notWritten =
                listOf(
                    // Portions leave the freezer as the whole portions eaten, and no other number of them.
                    ok.copy(portions = Exact.of(1, 2)),
                    ok.copy(portions = Exact.of(3, 2)),
                    ok.copy(portions = Exact.of(2)),
                    ok.copy(source = MealSource.Frozen(line, takeOut = 3)),
                    ok.copy(source = MealSource.Frozen(line, takeOut = -1)),
                    ok.copy(source = MealSource.Frozen(line, takeOut = 4), portions = Exact.of(4)),
                    // Everything else that refuses a meal refuses it before the freezer is touched.
                    ok.copy(id = "no"),
                    ok.copy(portions = Exact.of(21)),
                    ok.copy(at = ok.at.copy(zone = "")),
                    ok.copy(at = at(today.plusDays(1))),
                )
            for (bad in notWritten) {
                assertFalse("$bad", meals.log(bad) is LogResult.Logged)
                assertEquals("$bad", before, freezer())
                assertEquals("$bad", emptyList<MealLogEntity>(), rows())
            }
            // As reviewed, it is one meal and one portion out.
            assertTrue(meals.log(ok) is LogResult.Logged)
            assertEquals(2, freezer().single().portions)
        }

    @Test
    fun portionsLeaveOnlyTheStockTheReviewShowed() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val line = r.repo.putInFreezer("Cake", 3, today, key)!!
            val reviewed = request(MealSource.Frozen(line, takeOut = 1))
            // One taken out at the freezer's own screen while the review was open.
            r.repo.setPortions(line, 2)
            assertEquals(LogResult.Stale, meals.log(reviewed))
            assertEquals(2, freezer().single().portions)
            assertEquals(emptyList<MealLogEntity>(), rows())
            // Not taking any out, the stock is no part of what was reviewed.
            assertTrue(meals.log(reviewed.copy(source = MealSource.Frozen(line))) is LogResult.Logged)
            assertEquals(2, freezer().single().portions)
        }

    // ---- (5) a meal is of the thing its review showed -------------------------------------

    @Test
    fun anotherLineUnderTheSameIdIsNotLoggedAsTheOneReviewed() =
        runBlocking {
            val chilli = r.save("Chilli", "500g potatoes")
            val dal = r.save("Dal", "500g potatoes")
            val day = today.minusDays(60).toEpochDay()
            // Two lines from before figures were kept: nothing known of either, so their figures are "the same".
            val id = r.db.dao().putFreezerEntry(FreezerEntryEntity(0, chilli, "Chilli", 2, day))
            val reviewed = request(MealSource.Frozen(id, takeOut = 1))
            // A restore since: that id is now another recipe's line.
            r.db.dao().putFreezerEntry(FreezerEntryEntity(id, dal, "Dal", 5, day))
            assertEquals(LogResult.Stale, meals.log(reviewed))
            assertEquals(5, freezer().single().portions)
            assertEquals(emptyList<MealLogEntity>(), rows())
            // The same recipe frozen on another day is another line too.
            r.db.dao().putFreezerEntry(FreezerEntryEntity(id, chilli, "Chilli", 2, day + 7))
            assertEquals(LogResult.Stale, meals.log(reviewed))
            // And so is another batch of it with the same figures: a batch is the one frozen at its own moment.
            val first = r.repo.putInFreezer("Dal", 2, today, dal)!!
            val ofFirst = request(MealSource.Frozen(first))
            val row = freezer().first { it.id == first }
            r.now += 60_000
            val again = r.repo.portionNow(dal, FigureSource.BATCH)!!
            assertTrue(again.same(com.robert4lyf.hypershop.core.nutrition.MealSnapshot.decode(row.batch)))
            r.db.dao().putFreezerEntry(row.copy(batch = again.encode()))
            assertEquals(LogResult.Stale, meals.log(ofFirst))
            assertEquals(emptyList<MealLogEntity>(), rows())
        }

    @Test
    fun aRecipeRenamedOrReplacedBehindTheReviewIsNotLoggedUnderTheOldReview() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val reviewed = request(MealSource.Recipe(key))
            r.repo.renameLibrary(key, "Sponge")
            // The same figures under another name: not what the review said would be logged.
            assertEquals(LogResult.Stale, meals.log(reviewed))
            assertEquals(emptyList<MealLogEntity>(), rows())
            val again = request(MealSource.Recipe(key))
            assertEquals("Sponge", (meals.log(again) as LogResult.Logged).meal.name)
            // A review of one thing is not a licence to log another kind of thing with the same figures.
            val line = r.repo.putInFreezer("Sponge", 1, today, key)!!
            val frozen = request(MealSource.Frozen(line))
            assertEquals(LogResult.Stale, meals.log(frozen.copy(source = MealSource.Recipe(key))))
            assertEquals(1, live().size)
        }

    @Test
    fun anOldBatchValuedByTodaysRecipeSaysSoAndStaysSoForGood() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val old = r.db.dao().putFreezerEntry(FreezerEntryEntity(0, key, "Cake", 3, today.minusDays(90).toEpochDay()))
            val meal = (meals.log(request(MealSource.Frozen(old, asRecipeNow = true))) as LogResult.Logged).meal
            // A frozen portion whose figures are the recipe's of the day it was logged: never the batch's.
            assertEquals(MealKind.FROZEN, meal.kind)
            assertEquals(FigureSource.RECIPE, meal.snapshot.source)
            assertEquals("4", meal.snapshot.portionsMade)
            // The recipe corrected, the meal changed, the recipe deleted: where its figures came from does not move.
            portionsMade(key, "8")
            val edited = meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(2)))!!
            assertEquals(meal.snapshot, edited.snapshot)
            r.repo.removeFromLibrary(key)
            assertEquals(meal.snapshot, meals.meal(meal.id)!!.snapshot)
            // The next one from the same old line, unasked, is not known; it does not inherit the choice.
            val next = (meals.log(request(MealSource.Frozen(old))) as LogResult.Logged).meal
            assertEquals(FigureSource.NONE, next.snapshot.source)
        }

    // ---- (2) Undo is whole, or nothing, and says which ------------------------------------

    private suspend fun logged(
        source: MealSource,
        portions: Exact = Exact.ONE,
    ) = meals.log(request(source, portions)) as LogResult.Logged

    @Test
    fun undoWithNoRoomInTheFreezerUndoesNothing() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val line = r.repo.putInFreezer("Cake", ListRepository.MAX_PORTIONS, today, key)!!
            val eaten = logged(MealSource.Frozen(line, takeOut = 1))
            // Filled again while the Undo was on the screen.
            r.repo.setPortions(line, ListRepository.MAX_PORTIONS)
            assertEquals(UndoResult.NO_ROOM, meals.undo(eaten))
            // Neither half: the meal is still logged, and the freezer is as it was.
            assertNotNull(meals.meal(eaten.meal.id))
            assertEquals(ListRepository.MAX_PORTIONS, freezer().single().portions)
            // With room made, it is undone, once.
            r.repo.setPortions(line, 50)
            assertEquals(UndoResult.UNDONE, meals.undo(eaten))
            assertEquals(51, freezer().single().portions)
            assertEquals(UndoResult.ALREADY, meals.undo(eaten))
            assertEquals(51, freezer().single().portions)
            assertEquals(emptyList<MealLogEntity>(), live())
        }

    @Test
    fun undoPutsPortionsBackOnlyOnTheLineTheyLeft() =
        runBlocking {
            val cakeKey = r.save("Cake", *cake)
            val stew = r.save("Stew", "500g potatoes")
            val line = r.repo.putInFreezer("Cake", 1, today, cakeKey)!!
            val eaten = logged(MealSource.Frozen(line, takeOut = 1))
            assertEquals(emptyList<FreezerEntryEntity>(), freezer())
            // A restore since: that id is another recipe's line now.
            r.db.dao().putFreezerEntry(FreezerEntryEntity(line, stew, "Stew", 4, today.toEpochDay()))
            assertEquals(UndoResult.FREEZER_CHANGED, meals.undo(eaten))
            assertEquals(4, freezer().single().portions)
            assertNotNull(meals.meal(eaten.meal.id))
            // Nor onto another batch of the same recipe that has taken its place.
            r.db.dao().deleteFreezerEntry(line)
            r.now += 60_000
            portionsMade(cakeKey, "8")
            r.db.dao().putFreezerEntry(
                FreezerEntryEntity(line, cakeKey, "Cake", 2, today.toEpochDay(), r.repo.portionNow(cakeKey, FigureSource.BATCH)!!.encode()),
            )
            assertEquals(UndoResult.FREEZER_CHANGED, meals.undo(eaten))
            assertEquals(2, freezer().single().portions)
            assertEquals(1, live().size)
        }

    @Test
    fun undoBringsBackTheLastPortionAsTheLineItWasAndKeepsWhatElseChanged() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val line = r.repo.putInFreezer("Cake", 3, today, key)!!
            val was = freezer().single()
            val first = logged(MealSource.Frozen(line, takeOut = 1))
            // Another out at the freezer's own screen, and the line's day corrected, while the Undo showed.
            r.repo.setPortions(line, 1)
            assertEquals(UndoResult.UNDONE, meals.undo(first))
            assertEquals(2, freezer().single().portions)
            // The last two eaten: the line goes; Undo brings it back as the line it was, with its batch.
            val last = logged(MealSource.Frozen(line, takeOut = 2), Exact.of(2))
            assertEquals(emptyList<FreezerEntryEntity>(), freezer())
            assertEquals(UndoResult.UNDONE, meals.undo(last))
            assertEquals(listOf(was.copy(portions = 2)), freezer())
            // A meal changed since it was logged is not undone by the log's Undo, and the freezer is left alone.
            val third = logged(MealSource.Frozen(line, takeOut = 1))
            meals.edit(third.meal.id, third.meal.version, MealEdit(third.meal.at, Exact.of(1, 2)))
            assertEquals(UndoResult.CHANGED, meals.undo(third))
            assertEquals(1, freezer().single().portions)
            assertEquals(1, live().size)
        }

    @Test
    fun undoAfterARestoreUndoesNothing() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val line = r.repo.putInFreezer("Cake", 3, today, key)!!
            val eaten = logged(MealSource.Frozen(line, takeOut = 1))
            // Backed up and restored while the Undo was still offered: the phone is the file's now.
            val file = r.repo.exportBackup()
            assertEquals(emptyList<String>(), r.repo.restoreBackup(file, marker()))
            val restored = rows()
            assertEquals(UndoResult.RESTORED, meals.undo(eaten))
            assertEquals(restored, rows())
            assertEquals(2, freezer().single().portions)
        }

    @Test
    fun manyUndosAndStockChangesAtOnceEndWholeEitherWay() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val line = r.repo.putInFreezer("Cake", 10, today, key)!!
            val eaten = logged(MealSource.Frozen(line, takeOut = 1))
            val results =
                (1..8).map { i ->
                    async(Dispatchers.Default) {
                        if (i % 2 == 0) meals.undo(eaten) else UndoResult.ALREADY.also { r.repo.putInFreezer("Cake", 1, today, key) }
                    }
                }.awaitAll()
            // Four put one in each; the four Undos put the eaten one back once between them.
            assertEquals(1, results.count { it == UndoResult.UNDONE })
            assertEquals(9 + 4 + 1, freezer().single().portions)
            assertEquals(emptyList<MealLogEntity>(), live())
        }

    // ---- (4) eaten, not to be eaten ---------------------------------------------------------

    @Test
    fun nothingIsEatenAtATimeStillToCome() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val now = EatenAt.at(r.now, london)
            val ok = request(MealSource.Recipe(key), at = now)
            // A minute from now has not happened; nor has this evening, nor tomorrow.
            for (later in listOf(1L, 60L, 11 * 60L, 24 * 60L)) {
                val at = EatenAt.at(r.now + later * 60_000, london)
                assertEquals("$later min", LogResult.Refused, meals.log(ok.copy(id = id(), at = at)))
            }
            assertEquals(emptyList<MealLogEntity>(), rows())
            // This minute has, and so has every one before it.
            val meal = (meals.log(ok) as LogResult.Logged).meal
            assertTrue(meals.log(request(MealSource.Recipe(key), at = EatenAt.at(r.now - 60_000, london))) is LogResult.Logged)
            // A meal is not moved to a time to come either; changed otherwise, its own time stands.
            assertEquals(null, meals.edit(meal.id, meal.version, MealEdit(EatenAt.at(r.now + 60_000, london), Exact.ONE)))
            assertEquals(Exact.of(2), meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(2)))!!.portions)
        }

    @Test
    fun aMealAtTheSecondOfTwoOneThirtiesStaysTheSecondWhenOnlyItsPortionsChange() =
        runBlocking {
            // 31 October 2027, London: 01:30 comes twice. Eaten at the second, in winter time.
            val second = java.time.ZonedDateTime.of(2027, 10, 31, 1, 30, 0, 0, london).withLaterOffsetAtOverlap()
            r.now = second.plusMinutes(5).toInstant().toEpochMilli()
            val at = EatenAt.at(second.toInstant().toEpochMilli(), london)
            assertEquals(0, at.offsetSeconds)
            assertEquals(LocalTime.of(1, 30), at.time)
            val meal = (meals.log(request(MealSource.Other("Toast"), at = at)) as LogResult.Logged).meal
            assertEquals(at, meal.at)
            val edited = meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(2)))!!
            assertEquals(second.toInstant(), edited.at.instant)
            // Backdated to the first of the two, it is the first: an hour earlier, the same wall time.
            val first = EatenAt.of(LocalDate.of(2027, 10, 31), LocalTime.of(1, 30), london)
            val moved = meals.edit(edited.id, edited.version, MealEdit(first, Exact.of(2)))!!
            assertEquals(3600, moved.at.offsetSeconds)
            assertEquals(3600L, java.time.Duration.between(moved.at.instant, second.toInstant()).seconds)
        }
}
