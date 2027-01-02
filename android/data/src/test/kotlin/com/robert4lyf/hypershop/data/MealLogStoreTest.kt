package com.robert4lyf.hypershop.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.DayLog
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.LabelBasis
import com.robert4lyf.hypershop.core.nutrition.LabelEdit
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.LoggedPortions
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.core.nutrition.NoFigures
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.PortionCount
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * Stage 4B: the meal log as it is kept. A meal is written once, only when asked for, with what a portion held at that
 * moment; nothing else in the app writes one, and logging one changes nothing else. Recipes and figures are made up.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MealLogStoreTest {
    @get:Rule val r = DbRule()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val noon = LocalTime.of(12, 0)
    private val meals by lazy { MealLog(r.repo) }
    private val planner by lazy { Planner(r.repo) }
    private val calc = NutritionCalculator()
    private val cake = arrayOf("400g plain flour", "100g butter", "200g caster sugar")
    private var ids = 0

    @Before
    fun up() {
        r.now = today.atTime(13, 0).atZone(london).toInstant().toEpochMilli()
    }

    private fun id() = "meal-test-${ids++}"

    private fun at(
        day: LocalDate = today,
        time: LocalTime = noon,
    ) = EatenAt.of(day, time, london)

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    private suspend fun rows() = r.db.dao().allMealLog()

    private suspend fun live() = rows().filter { it.deletedAt == null }

    /** Logs [source] as the review would: what the preview shows is what is asked for. */
    private suspend fun log(
        source: MealSource,
        portions: Exact = Exact.ONE,
        at: EatenAt = at(),
        id: String = id(),
    ): LogResult = meals.asReviewed(source).let { meals.log(LogRequest(id, it, at, portions, meals.preview(it)!!)) }

    private suspend fun logged(
        source: MealSource,
        portions: Exact = Exact.ONE,
        at: EatenAt = at(),
    ) = log(source, portions, at) as LogResult.Logged

    private suspend fun portionsMade(
        key: String,
        n: String,
    ) {
        val s = r.repo.nutritionSource(key)!!
        val recipe = calc.estimate(s.lines, s.locale, s.servings, s.edits).recipe
        assertTrue(r.repo.setNutritionEdits(key, NutritionEdits(portions = PortionsEdit(recipe, n))))
    }

    private fun kcal(s: MealSnapshot) = s[Nutrient.ENERGY].value

    /** Equal to the four places a snapshot keeps. */
    private fun assertNear(
        expected: Exact?,
        actual: Exact?,
    ) = assertEquals(expected!!.rounded(3), actual!!.rounded(3))

    /** Everything that is not the meal log, as the tests of the list dump it, and the notes and revs beside it. */
    private suspend fun everythingElse(): String =
        r.dump() + r.db.dao().recipeNotes().map { it.copy(updatedAt = 0) } + r.repo.snapshot().listRev + planner.week(planner.currentWeek())

    /**
     * [4E-4] A meal logged when a drained tin's label went by the whole tin keeps the figures it was logged with. Only the
     * recipe is asked again: nobody knows today what was in the tin that was eaten.
     */
    @Test
    fun aMealLoggedByTheWholeTinIsNotWorkedOutAgain() =
        runBlocking {
            val key = r.save("Beans", "400g can black beans drained but not rinsed")
            val n = r.repo.nutritionSource(key)!!.let { calc.estimate(it.lines, it.locale, it.servings) }
            val line = n.lines.single().key
            val said = LineEdit(line.hash, line.nth, line.of, label = LabelEdit(LabelBasis.PER_100G, "120", "8"))
            // The whole tin, as an earlier version took it: 480 kcal for four.
            assertTrue(r.repo.setNutritionEdits(key, NutritionEdits(lines = listOf(said.copy(grams = "400")))))
            val meal = logged(MealSource.Recipe(key)).meal
            assertEquals(Exact.of(120), kcal(meal.snapshot))
            // The same label with no weight is a question now, and the meal is what it was, figure for figure.
            assertTrue(r.repo.setNutritionEdits(key, NutritionEdits(lines = listOf(said))))
            val now = r.repo.nutritionSource(key)!!.let { calc.estimate(it.lines, it.locale, it.servings, it.edits) }
            assertEquals(1, now.toReview.size)
            assertEquals(meal, meals.meal(meal.id))
        }

    // ---- nothing logs but "Log" ------------------------------------------------------------

    @Test
    fun buyingPlanningCookingAndFreezingLogNothing() =
        runBlocking {
            val key = r.save("Cake", *cake)
            planner.plan(planner.currentWeek(), key)
            planner.addToList(key)
            for (item in r.repo.snapshot().liveItems) r.repo.tick(item.id)
            r.repo.finish()
            r.repo.markReady(key)
            r.repo.markCooked(key)
            val frozen = r.repo.putInFreezer("Cake", 4, today, key)!!
            r.repo.setPortions(frozen, 3)
            r.repo.setPortions(frozen, 0)
            r.repo.putInFreezer("Stock", 1, today)
            assertEquals(emptyList<MealLogEntity>(), rows())
            assertEquals(emptyList<LoggedMeal>(), meals.observe(today.toEpochDay()).first())
        }

    @Test
    fun loggingAMealChangesNothingElse() =
        runBlocking {
            val key = r.save("Cake", *cake)
            planner.addToList(key)
            r.repo.tick(r.repo.snapshot().liveItems.first().id)
            r.repo.markReady(key)
            val frozen = r.repo.putInFreezer("Cake", 4, today, key)!!
            val before = everythingElse()
            logged(MealSource.Recipe(key))
            logged(MealSource.Recipe(key), Exact.of(3, 2))
            logged(MealSource.Frozen(frozen))
            logged(MealSource.Other("Flat white"))
            assertEquals(4, live().size)
            // The plan, the list, its ticks and revs, "ready to cook", "cooked" and the freezer are exactly as they were.
            assertEquals(before, everythingElse())
            // A planned meal stays planned and is not marked cooked by being eaten.
            val meal = planner.week(planner.currentWeek()).single()
            assertNull(meal.cookedAt)
            assertNotNull(r.db.dao().recipeNote(key)!!.readySince)
        }

    // ---- once, and only once ---------------------------------------------------------------

    @Test
    fun theSameRecipeTwiceIsTwoMealsAndTheSameRequestTwiceIsOne() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val source = MealSource.Recipe(key, starts = NewBatch(Exact.of(4)))
            val shown = meals.preview(source)!!
            val request = LogRequest(id(), source, at(), Exact.ONE, shown)
            val first = meals.log(request)
            assertTrue(first is LogResult.Logged)
            // The second tap, a retry, the screen made again with what it had saved: the same request, and nothing more.
            assertEquals(LogResult.Already, meals.log(request))
            assertEquals(LogResult.Already, meals.log(request.copy(portions = Exact.of(2))))
            assertEquals(1, live().size)
            // Lunch and supper of the same thing are asked for twice, and are two meals.
            logged(MealSource.Recipe(key), at = at(time = LocalTime.of(8, 0)))
            assertEquals(2, live().size)
            // A deleted meal's id is still its own: a stale retry does not bring it back.
            val meal = (first as LogResult.Logged).meal
            assertNotNull(meals.delete(meal.id, meal.version))
            assertEquals(LogResult.Already, meals.log(request))
            assertEquals(1, live().size)
            assertEquals(2, rows().size)
        }

    @Test
    fun manyAtOnceWriteEachMealOnce() =
        runBlocking {
            // Something with no batch to run out of: what is left of one is CookedBatchStoreTest's.
            val source = MealSource.Other("Toast")
            val shown = meals.preview(source)!!
            val same = LogRequest(id(), source, at(), Exact.ONE, shown)
            val results =
                (1..12).map { i ->
                    async(Dispatchers.Default) { if (i % 2 == 0) meals.log(same) else meals.log(same.copy(id = "other-$i-abcdef")) }
                }.awaitAll()
            // Six different meals and one asked for six times: seven rows, and five answers of "already".
            assertEquals(7, live().size)
            assertEquals(7, results.count { it is LogResult.Logged })
            assertEquals(5, results.count { it == LogResult.Already })
            assertEquals(7, rows().map { it.id }.toSet().size)
        }

    @Test
    fun whatCannotBeIsRefusedAndNothingIsWritten() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val source = MealSource.Recipe(key, starts = NewBatch(Exact.of(4)))
            val shown = meals.preview(source)!!
            val ok = LogRequest(id(), source, at(), Exact.ONE, shown)
            val bad =
                listOf(
                    ok.copy(id = ""),
                    ok.copy(id = "a b; drop"),
                    ok.copy(id = "x".repeat(65)),
                    ok.copy(portions = Exact.ZERO),
                    ok.copy(portions = Exact.of(21)),
                    ok.copy(portions = Exact.of(1, 101)),
                    ok.copy(at = ok.at.copy(minute = 1440)),
                    ok.copy(at = ok.at.copy(zone = "")),
                    // Tomorrow has not been eaten in, and nor has this evening.
                    ok.copy(at = at(today.plusDays(1))),
                    ok.copy(at = at(time = LocalTime.of(23, 59))),
                    ok.copy(source = MealSource.Other("  ")),
                    ok.copy(source = MealSource.Other("Cake", mapOf(Nutrient.ENERGY to Exact.of(10_001)))),
                )
            for (b in bad) assertEquals("$b", LogResult.Refused, meals.log(b))
            // What it was a portion of is not there.
            assertNull(meals.preview(MealSource.Recipe("https://example.com/nothing")))
            assertNull(meals.preview(MealSource.Frozen(99)))
            assertEquals(LogResult.Stale, meals.log(ok.copy(source = MealSource.Recipe("https://example.com/nothing"))))
            assertEquals(LogResult.Stale, meals.log(ok.copy(source = MealSource.Frozen(99))))
            assertEquals(emptyList<MealLogEntity>(), rows())
            // Yesterday, last year and this very minute are all times something was eaten.
            assertTrue(meals.log(ok.copy(id = id(), at = at(today.minusDays(1)))) is LogResult.Logged)
            assertTrue(log(MealSource.Recipe(key), at = at(today.minusYears(1))) is LogResult.Logged)
            assertTrue(log(MealSource.Recipe(key), at = at(time = LocalTime.of(13, 0))) is LogResult.Logged)
        }

    @Test
    fun aMealIsOfWhatItsReviewShowed() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val source = MealSource.Recipe(key, starts = NewBatch(Exact.of(4)))
            val shown = meals.preview(source)!!
            // Corrected on another screen between the review being drawn and "Log" being tapped.
            portionsMade(key, "8")
            val request = LogRequest(id(), source, at(), Exact.ONE, shown)
            assertEquals(LogResult.Stale, meals.log(request))
            assertEquals(emptyList<MealLogEntity>(), rows())
            // Looked at again, it is what is there now, and is logged as that.
            val now = meals.preview(source)!!
            assertEquals("8", now.snapshot.portionsMade)
            assertTrue(meals.log(request.copy(shown = now)) is LogResult.Logged)
            assertEquals(now.snapshot.copy(takenAt = 0), MealSnapshot.decode(rows().single().snapshot)!!.copy(takenAt = 0))
        }

    // ---- what a portion held, kept --------------------------------------------------------

    @Test
    fun aLoggedMealKeepsItsFiguresWhateverBecomesOfTheRecipe() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(MealSource.Recipe(key), Exact.of(3, 2)).meal
            assertEquals(FigureSource.RECIPE, meal.snapshot.source)
            assertEquals("4", meal.snapshot.portionsMade)
            assertEquals(Coverage.COMPLETE, meal.snapshot[Nutrient.ENERGY].coverage)
            val was = rows().single()
            // Portions corrected: the recipe's own page now says half as much a portion.
            portionsMade(key, "8")
            val another = MealSource.Recipe(key, starts = NewBatch(Exact.of(8)))
            assertNear(kcal(meal.snapshot)!! / Exact.of(2), kcal(meals.preview(another)!!.snapshot))
            // The batch it came from holds what it held, and so will another portion of it.
            assertTrue(meal.snapshot.same(meals.preview(MealSource.Recipe(key))!!.snapshot))
            // Saved again with another line, then deleted altogether.
            r.save("Cake", *cake, "300g double cream")
            r.repo.removeFromLibrary(key)
            r.repo.retireOrphanNotes(r.now)
            assertNull(meals.preview(MealSource.Recipe(key)))
            assertEquals(listOf(was), rows())
            val read = meals.observe(today.toEpochDay()).first().single()
            assertEquals(meal, read)
            assertEquals("Cake", read.name)
            assertEquals(key, read.libraryKey)
        }

    @Test
    fun aRecipeThatDoesNotSayItsPortionsIsLoggedAsNotKnownNotGuessed() =
        runBlocking {
            val key = r.save("Stew", "500g potatoes", "200g carrots", servings = null)
            val preview = meals.preview(MealSource.Recipe(key))!!
            assertEquals(NoFigures.NO_PORTIONS, preview.snapshot.unknown)
            assertFalse(preview.snapshot.any)
            val meal = logged(MealSource.Recipe(key)).meal
            assertEquals(FigureSource.NONE, meal.snapshot.source)
            // It is a meal in the day, with nothing known of it: not a nought.
            val day = DayLog.totals(listOf(LoggedPortions(meal.snapshot, meal.portions)))
            assertTrue(Nutrient.entries.all { day.getValue(it).notKnown && day.getValue(it).unknown == 1 })
            // Once the portions are said, the next meal can have figures; the one logged before still has none.
            portionsMade(key, "4")
            assertFalse(meals.preview(MealSource.Recipe(key))!!.snapshot.any)
            assertTrue(logged(MealSource.Recipe(key, asRecipeNow = true)).meal.snapshot.any)
            assertFalse(meals.meal(meal.id)!!.snapshot.any)
        }

    @Test
    fun aPartialEstimateIsLoggedPartial() =
        runBlocking {
            val key = r.save("Chicken pie", "400g plain flour", "2 chicken breasts")
            val meal = logged(MealSource.Recipe(key)).meal
            assertEquals(Coverage.PARTIAL, meal.snapshot[Nutrient.ENERGY].coverage)
            assertNotNull(kcal(meal.snapshot))
        }

    @Test
    fun somethingElseIsANameAndWhatYouKnowOfItWhichMayBeNothing() =
        runBlocking {
            val snack =
                logged(
                    MealSource.Other("  Flapjack  ", mapOf(Nutrient.ENERGY to Exact.of(250), Nutrient.PROTEIN to Exact.ZERO)),
                ).meal
            assertEquals("Flapjack", snack.name)
            assertEquals(MealKind.OTHER, snack.kind)
            assertEquals(FigureSource.TYPED, snack.snapshot.source)
            assertEquals(Exact.of(250), kcal(snack.snapshot))
            // Typed nought is nought; not typed is not known.
            assertEquals(Exact.ZERO, snack.snapshot[Nutrient.PROTEIN].value)
            assertNull(snack.snapshot[Nutrient.FAT].value)
            val takeaway = logged(MealSource.Other("Takeaway")).meal
            assertEquals(FigureSource.NONE, takeaway.snapshot.source)
            assertNull(takeaway.libraryKey)
            val day = DayLog.totals(listOf(snack, takeaway).map { LoggedPortions(it.snapshot, it.portions) })
            assertEquals(Exact.of(250), day.getValue(Nutrient.ENERGY).amount)
            assertEquals(1, day.getValue(Nutrient.ENERGY).unknown)
            assertTrue(day.getValue(Nutrient.FAT).notKnown)
        }

    // ---- the freezer ----------------------------------------------------------------------

    @Test
    fun aFrozenPortionIsTheBatchItCameFromNotTheRecipeAsItIsNow() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val january = r.repo.putInFreezer("Cake", 4, today.minusDays(40), key)!!
            val asFrozen = meals.preview(MealSource.Frozen(january))!!
            assertEquals(FigureSource.BATCH, asFrozen.snapshot.source)
            assertEquals("4", asFrozen.snapshot.portionsMade)
            assertNull(asFrozen.recipeNow)
            // The recipe is corrected afterwards, and a second batch frozen: each batch is what it was made as.
            portionsMade(key, "8")
            val later = r.repo.putInFreezer("Cake", 2, today.minusDays(40), key)!!
            assertNotEquals(january, later)
            val first = logged(MealSource.Frozen(january), at = at(today.minusDays(3))).meal
            val second = logged(MealSource.Frozen(later)).meal
            assertEquals(kcal(asFrozen.snapshot), kcal(first.snapshot))
            assertNear(kcal(first.snapshot)!! / Exact.of(2), kcal(second.snapshot))
            assertEquals(MealKind.FROZEN, first.kind)
            // Another portion of the first batch days later, with the recipe deleted meanwhile: the same figures.
            r.repo.removeFromLibrary(key)
            val again = logged(MealSource.Frozen(january)).meal
            assertEquals(first.snapshot.copy(takenAt = 0), again.snapshot.copy(takenAt = 0))
            assertEquals("Cake", again.name)
            // None of that took anything out of the freezer.
            assertEquals(listOf(4, 2), r.repo.observeFreezer().first().map { it.portions })
        }

    @Test
    fun moreOfTheSameBatchJoinsItsLineAndAnotherBatchDoesNot() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val a = r.repo.putInFreezer("Cake", 2, today, key)!!
            assertEquals(a, r.repo.putInFreezer("Cake", 1, today, key))
            portionsMade(key, "8")
            val b = r.repo.putInFreezer("Cake", 1, today, key)!!
            assertNotEquals(a, b)
            assertEquals(listOf(3, 1), r.repo.observeFreezer().first().map { it.portions })
        }

    @Test
    fun whatWasFrozenBeforeBatchesWereKeptIsNotKnownUnlessYouSayToUseTheRecipe() =
        runBlocking {
            val key = r.save("Cake", *cake)
            // As every row made before v23 is: no batch.
            val old = r.db.dao().putFreezerEntry(FreezerEntryEntity(0, key, "Cake", 3, today.minusDays(90).toEpochDay()))
            val typed = r.db.dao().putFreezerEntry(FreezerEntryEntity(0, null, "Stock", 2, today.minusDays(90).toEpochDay()))
            val preview = meals.preview(MealSource.Frozen(old))!!
            assertEquals(NoFigures.OLD_BATCH, preview.snapshot.unknown)
            assertFalse(preview.snapshot.any)
            // Offered, never taken: what the recipe as saved today would give.
            assertEquals(FigureSource.RECIPE, preview.recipeNow!!.source)
            val unknown = logged(MealSource.Frozen(old)).meal
            assertEquals(FigureSource.NONE, unknown.snapshot.source)
            // Asked for, it is logged as the recipe's figures of today, and says that is what they are.
            val chosen = logged(MealSource.Frozen(old, asRecipeNow = true)).meal
            assertEquals(FigureSource.RECIPE, chosen.snapshot.source)
            assertEquals(MealKind.FROZEN, chosen.kind)
            assertEquals(kcal(preview.recipeNow!!), kcal(chosen.snapshot))
            // Something typed into the freezer is no recipe: nothing to offer.
            val stock = meals.preview(MealSource.Frozen(typed))!!
            assertEquals(NoFigures.NOT_A_RECIPE, stock.snapshot.unknown)
            assertNull(stock.recipeNow)
            assertEquals(stock.snapshot, meals.preview(MealSource.Frozen(typed, asRecipeNow = true))!!.snapshot)
            // Its recipe deleted, an old batch has nothing to offer either.
            r.repo.removeFromLibrary(key)
            assertNull(meals.preview(MealSource.Frozen(old))!!.recipeNow)
        }

    @Test
    fun portionsLeaveTheFreezerWithAMealOnlyWhenTheReviewSaysSoAndAllOrNothing() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val frozen = r.repo.putInFreezer("Cake", 2, today, key)!!

            suspend fun left() = r.repo.observeFreezer().first().sumOf { it.portions }
            // More than are there: nothing is written, and nothing leaves.
            assertEquals(LogResult.Stale, log(MealSource.Frozen(frozen, takeOut = 3), Exact.of(3)))
            // Or another number than was eaten: that is no request the review can make.
            assertEquals(LogResult.Refused, log(MealSource.Frozen(frozen, takeOut = 2)))
            assertEquals(LogResult.Refused, log(MealSource.Frozen(frozen, takeOut = -1)))
            assertEquals(2, left())
            assertEquals(emptyList<MealLogEntity>(), rows())
            val one = log(MealSource.Frozen(frozen, takeOut = 1)) as LogResult.Logged
            assertEquals(1, left())
            assertEquals(1, one.takenOut)
            // The last one out takes the line with it; the meal keeps the batch's figures all the same.
            val last = log(MealSource.Frozen(frozen, takeOut = 1)) as LogResult.Logged
            assertEquals(0, left())
            assertEquals(FigureSource.BATCH, last.meal.snapshot.source)
            // Undo: the meal goes and the portion is back, as the line it was.
            meals.undo(last)
            assertEquals(1, left())
            assertEquals(1, live().size)
            assertEquals(FigureSource.BATCH, meals.preview(MealSource.Frozen(frozen))!!.snapshot.source)
            meals.undo(one)
            assertEquals(2, left())
            assertEquals(emptyList<MealLogEntity>(), live())
            // Undone twice is undone once.
            meals.undo(one)
            assertEquals(2, left())
        }

    // ---- changing and deleting -------------------------------------------------------------

    @Test
    fun changingThePortionsIsMoreOfTheSameFiguresAndNothingIsWorkedOutAgain() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(MealSource.Recipe(key)).meal
            portionsMade(key, "8")
            val edited = meals.edit(meal.id, meal.version, MealEdit(at(today.minusDays(1), LocalTime.of(20, 15)), Exact.of(5, 4)))!!
            assertEquals(meal.snapshot, edited.snapshot)
            assertEquals(Exact.of(5, 4), edited.portions)
            assertEquals(meal.version + 1, edited.version)
            assertEquals(kcal(meal.snapshot)!! * Exact.of(5, 4), LoggedPortions(edited.snapshot, edited.portions).amount(Nutrient.ENERGY))
            // It moved to the day it was eaten on.
            assertEquals(emptyList<LoggedMeal>(), meals.observe(today.toEpochDay()).first())
            assertEquals(listOf(edited), meals.observe(today.minusDays(1).toEpochDay()).first())
            // A screen that still shows it as it was changes nothing.
            assertNull(meals.edit(meal.id, meal.version, MealEdit(at(), Exact.of(2))))
            assertNull(meals.delete(meal.id, meal.version))
            // Nor does anything impossible, or a recipe's figures typed over.
            assertNull(meals.edit(edited.id, edited.version, MealEdit(at(), Exact.ZERO)))
            assertNull(meals.edit(edited.id, edited.version, MealEdit(at(today.plusDays(3)), Exact.ONE)))
            assertNull(
                meals.edit(
                    edited.id,
                    edited.version,
                    MealEdit(at(), Exact.ONE, MealSource.Other("Cake", mapOf(Nutrient.ENERGY to Exact.of(1)))),
                ),
            )
            assertEquals(edited, meals.meal(meal.id))
            // Saved untouched, it is not another version.
            assertEquals(edited, meals.edit(edited.id, edited.version, MealEdit(edited.at, edited.portions)))
        }

    @Test
    fun somethingTypedCanBeRenamedAndItsFiguresTypedAgain() =
        runBlocking {
            val meal = logged(MealSource.Other("Flapjack", mapOf(Nutrient.ENERGY to Exact.of(250)))).meal
            val same =
                meals.edit(
                    meal.id,
                    meal.version,
                    MealEdit(meal.at, meal.portions, MealSource.Other("Flapjack", mapOf(Nutrient.ENERGY to Exact.of(250)))),
                )!!
            assertEquals(meal, same)
            val edited =
                meals.edit(
                    meal.id,
                    meal.version,
                    MealEdit(
                        meal.at,
                        Exact.of(2),
                        MealSource.Other("Oat bar", mapOf(Nutrient.ENERGY to Exact.of(300), Nutrient.FAT to Exact.ZERO)),
                    ),
                )!!
            assertEquals("Oat bar", edited.name)
            assertEquals(Exact.of(300), kcal(edited.snapshot))
            assertEquals(Exact.ZERO, edited.snapshot[Nutrient.FAT].value)
            // A figure taken away is not known again, not nought.
            val cleared = meals.edit(edited.id, edited.version, MealEdit(meal.at, Exact.of(2), MealSource.Other("Oat bar")))!!
            assertEquals(FigureSource.NONE, cleared.snapshot.source)
            assertNull(kcal(cleared.snapshot))
        }

    @Test
    fun aDeletedMealLeavesTheDayKeepsItsRowAndComesBackWithUndo() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(MealSource.Recipe(key)).meal
            val gone = meals.delete(meal.id, meal.version)!!
            assertEquals(emptyList<LoggedMeal>(), meals.observe(today.toEpochDay()).first())
            assertNull(meals.meal(meal.id))
            val row = rows().single()
            assertNotNull(row.deletedAt)
            assertEquals(meal.version + 1, row.version)
            // Deleted twice is deleted once.
            assertNull(meals.delete(meal.id, gone.version))
            assertEquals(UndoResult.UNDONE, meals.restore(gone))
            val back = meals.meal(meal.id)!!
            assertEquals(meal.copy(version = meal.version + 2), back)
            // Undo twice is once; and an Undo does not undo a later delete.
            assertEquals(UndoResult.ALREADY, meals.restore(gone))
            val again = meals.delete(back.id, back.version)!!
            assertEquals(UndoResult.ALREADY, meals.restore(gone))
            assertEquals(UndoResult.UNDONE, meals.restore(again))
        }

    // ---- the day --------------------------------------------------------------------------

    @Test
    fun aDayIsTheLocalDayEatenOnEarliestFirst() =
        runBlocking {
            val key = r.save("Cake", *cake)
            // Looked back on from the end of the day.
            r.now = today.atTime(23, 59, 30).atZone(london).toInstant().toEpochMilli()
            val supper = logged(MealSource.Recipe(key), at = at(time = LocalTime.of(19, 30))).meal
            val breakfast = logged(MealSource.Other("Toast"), at = at(time = LocalTime.of(7, 5))).meal
            val lateLastNight = logged(MealSource.Other("Crisps"), at = at(today.minusDays(1), LocalTime.of(23, 59))).meal
            val justAfterMidnight = logged(MealSource.Other("Cocoa"), at = at(time = LocalTime.of(0, 0))).meal
            assertEquals(listOf(justAfterMidnight, breakfast, supper), meals.observe(today.toEpochDay()).first())
            assertEquals(listOf(lateLastNight), meals.observe(today.minusDays(1).toEpochDay()).first())
            // Logged in London, read on a phone whose clock is now Tokyo's: the days are the days they were eaten on.
            assertEquals("Europe/London", rows().first { it.id == supper.id }.zone)
            assertEquals(today.toEpochDay(), rows().first { it.id == supper.id }.day)
        }

    @Test
    fun theNightTheClocksChangeKeepsEachMealOnItsDay() =
        runBlocking {
            // Eaten on 31 October 2027, the 25-hour day, and logged later.
            val day = LocalDate.of(2027, 10, 31)
            r.now = day.plusDays(1).atTime(9, 0).atZone(london).toInstant().toEpochMilli()
            val first = logged(MealSource.Other("Early"), at = at(day, LocalTime.of(1, 30))).meal
            val late = logged(MealSource.Other("Late"), at = at(day, LocalTime.of(23, 30))).meal
            assertEquals(3600, first.at.offsetSeconds)
            assertEquals(0, late.at.offsetSeconds)
            assertEquals(listOf(first, late), meals.observe(day.toEpochDay()).first())
            // 28 March 2027: 01:30 was never on the clock, and is kept as the 02:30 it was.
            val spring = logged(MealSource.Other("Spring"), at = at(LocalDate.of(2027, 3, 28), LocalTime.of(1, 30))).meal
            assertEquals(LocalTime.of(2, 30), spring.at.time)
            assertEquals(LocalDate.of(2027, 3, 28), spring.at.date)
        }

    // ---- migration ------------------------------------------------------------------------

    @Test
    fun schemaTwentyTwoBecomesTwentyThreeWithEveryRowAsItWasAndNothingLogged() {
        helper.createDatabase("meals.db", 22).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL(
                "INSERT INTO FreezerEntry (id, libraryKey, name, portions, frozenOn) " +
                    "VALUES (7, 'https://example.com/chilli', 'Chilli', 3, 20800)",
            )
            execSQL("INSERT INTO FreezerEntry (id, libraryKey, name, portions, frozenOn) VALUES (8, NULL, 'Stock', 1, 20801)")
            execSQL(
                "INSERT INTO RecipeNote (libraryKey, rating, updatedAt, timesCooked, readySince, nutrition) " +
                    "VALUES ('https://example.com/chilli', 4, 5, 2, 99, NULL)",
            )
            execSQL("INSERT INTO NutritionUsual (`key`, entry, updatedAt) VALUES ('k', '{}', 3)")
            execSQL(
                "INSERT INTO PlannedMeal (id, weekStart, libraryKey, servings, position, useId, addedAt, cookedAt) " +
                    "VALUES (1, 20800, 'https://example.com/chilli', 4, 0, NULL, 10, 11)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate("meals.db", 23, true, HyperShopDatabase.MIGRATION_22_23)
        db.query("SELECT COUNT(*) FROM MealLog").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
        db.query("SELECT id, libraryKey, name, portions, frozenOn, batch FROM FreezerEntry ORDER BY id").use {
            assertTrue(it.moveToFirst())
            assertEquals(listOf("7", "https://example.com/chilli", "Chilli", "3", "20800"), (0..4).map { i -> it.getString(i) })
            // What was already frozen has no batch figures: nobody wrote them down.
            assertTrue(it.isNull(5))
            assertTrue(it.moveToNext())
            assertEquals("Stock", it.getString(2))
            assertTrue(it.isNull(5))
        }
        db.query("SELECT rating, timesCooked, readySince FROM RecipeNote").use {
            it.moveToFirst()
            assertEquals(listOf(4, 2, 99), (0..2).map { i -> it.getInt(i) })
        }
        db.query("SELECT cookedAt FROM PlannedMeal").use {
            it.moveToFirst()
            assertEquals(11, it.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM NutritionUsual").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        db.close()
    }

    // ---- backup ---------------------------------------------------------------------------

    @Test
    fun aBackupCarriesTheLogAnOlderFileRestoresWithNoneAndRestoringTwiceIsRestoringOnce() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val frozen = r.repo.putInFreezer("Cake", 3, today, key)!!
            val eaten = logged(MealSource.Recipe(key), Exact.of(3, 2)).meal
            logged(MealSource.Frozen(frozen), at = at(today.minusDays(1)))
            logged(MealSource.Other("Water", mapOf(Nutrient.ENERGY to Exact.ZERO)))
            logged(MealSource.Other("Takeaway"))
            val deleted = logged(MealSource.Other("Mistake")).meal
            meals.delete(deleted.id, deleted.version)
            val was = rows()
            val b = r.repo.exportBackup()
            assertEquals(5, b.mealLog.size)
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            // Through the file's own text, as a backup goes.
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            val file = json.decodeFromString(BackupData.serializer(), json.encodeToString(BackupData.serializer(), b))
            val other = DbRule().also { it.open() }
            val theirs = MealLog(other.repo)
            other.now = r.now
            theirs.log(LogRequest("theirs-0001", MealSource.Other("Theirs"), at(), Exact.ONE, theirs.preview(MealSource.Other("Theirs"))!!))
            assertEquals(emptyList<String>(), other.repo.restoreBackup(file, marker()))
            // The same meals under the same ids and versions, the deleted one still deleted; what was there has gone.
            assertEquals(was, other.db.dao().allMealLog())
            val read = theirs.observe(today.toEpochDay()).first()
            assertEquals(3, read.size)
            assertEquals(eaten, read.first { it.id == eaten.id })
            // Nought is still nought and not known still not known.
            assertEquals(Exact.ZERO, read.first { it.name == "Water" }.snapshot[Nutrient.ENERGY].value)
            assertNull(read.first { it.name == "Takeaway" }.snapshot[Nutrient.ENERGY].value)
            // The batch came with the freezer.
            val restored = other.repo.observeFreezer().first().single()
            assertEquals(FigureSource.BATCH, theirs.preview(MealSource.Frozen(restored.id))!!.snapshot.source)
            // The same file again: the same rows, not twice as many.
            assertEquals(emptyList<String>(), other.repo.restoreBackup(file, marker()))
            assertEquals(was, other.db.dao().allMealLog())
            // A file from before the log: restores, and nothing is logged.
            assertEquals(emptyList<String>(), other.repo.restoreBackup(file.copy(mealLog = emptyList()), marker()))
            assertEquals(emptyList<MealLogEntity>(), other.db.dao().allMealLog())
            // A file from before batches: the freezer comes back with none, which is what it says.
            assertEquals(
                emptyList<String>(),
                other.repo.restoreBackup(file.copy(freezer = file.freezer.map { it.copy(batch = null) }), marker()),
            )
            val legacy = other.repo.observeFreezer().first().single()
            assertEquals(NoFigures.OLD_BATCH, theirs.preview(MealSource.Frozen(legacy.id))!!.snapshot.unknown)
            other.close()
        }

    @Test
    fun aFileWithAMealThatCouldNotHaveBeenLoggedIsRefusedWholeAndNothingIsWritten() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val frozen = r.repo.putInFreezer("Cake", 3, today, key)!!
            logged(MealSource.Recipe(key))
            logged(MealSource.Frozen(frozen))
            logged(MealSource.Other("Flapjack", mapOf(Nutrient.ENERGY to Exact.of(250))))
            val b = r.repo.exportBackup()
            val recipe = b.mealLog.first { it.kind == MealKind.RECIPE.name }
            val typed = b.mealLog.first { it.kind == MealKind.OTHER.name }

            fun with(m: MealLogEntity) = b.copy(mealLog = b.mealLog.filter { it.id != m.id } + m)
            val snapshot = MealSnapshot.decode(recipe.snapshot)!!
            val bad =
                listOf(
                    // The same id twice, as the same meal or as two.
                    b.copy(mealLog = b.mealLog + recipe),
                    b.copy(mealLog = b.mealLog + typed.copy(id = recipe.id)),
                    with(recipe.copy(id = "")),
                    with(recipe.copy(id = "has spaces in it")),
                    b.copy(mealLog = listOf(recipe.copy(id = "x".repeat(5_000)))),
                    with(recipe.copy(kind = "BRUNCH")),
                    with(recipe.copy(name = " ")),
                    with(recipe.copy(name = "x".repeat(81))),
                    // When: a day, a minute, an offset and a zone that are each one.
                    with(recipe.copy(day = -1)),
                    with(recipe.copy(day = Long.MAX_VALUE)),
                    with(recipe.copy(minute = 1440)),
                    with(recipe.copy(minute = -1)),
                    with(recipe.copy(offsetSeconds = 100_000)),
                    with(recipe.copy(zone = "")),
                    with(recipe.copy(zone = "Europe/London'; --")),
                    // How many: an exact fraction in lowest terms, within bounds.
                    with(recipe.copy(portions = "0")),
                    with(recipe.copy(portions = "1.5")),
                    with(recipe.copy(portions = "2/4")),
                    with(recipe.copy(portions = "21")),
                    with(recipe.copy(portions = "-1")),
                    with(recipe.copy(portions = "")),
                    // What a portion held: what the app writes, or nothing.
                    with(recipe.copy(snapshot = "")),
                    with(recipe.copy(snapshot = "{}")),
                    with(recipe.copy(snapshot = "not json")),
                    with(recipe.copy(snapshot = "x".repeat(MealSnapshot.MAX_JSON + 1))),
                    with(recipe.copy(snapshot = snapshot.copy(calc = 99).encode())),
                    with(recipe.copy(snapshot = snapshot.copy(figures = snapshot.figures - Nutrient.FAT).encode())),
                    with(recipe.copy(snapshot = recipe.snapshot.replace("\"COMPLETE\"", "\"NONE\""))),
                    with(recipe.copy(snapshot = recipe.snapshot.replace(Regex("\"amount\":\"[0-9.]+\""), "\"amount\":\"-5\""))),
                    // Figures from where that kind of meal cannot have them.
                    with(recipe.copy(snapshot = typed.snapshot)),
                    with(typed.copy(snapshot = recipe.snapshot)),
                    with(typed.copy(libraryKey = key)),
                    with(recipe.copy(libraryKey = null)),
                    with(recipe.copy(libraryKey = "")),
                    with(recipe.copy(version = 0)),
                    with(recipe.copy(createdAt = -1)),
                    with(recipe.copy(updatedAt = recipe.createdAt - 1)),
                    with(recipe.copy(deletedAt = recipe.updatedAt + 1)),
                    // A freezer batch that is not one.
                    b.copy(freezer = b.freezer.map { it.copy(batch = "{}") }),
                    b.copy(freezer = b.freezer.map { it.copy(batch = typed.snapshot) }),
                    b.copy(freezer = b.freezer.map { it.copy(libraryKey = null) }),
                )
            val other = DbRule().also { it.open() }
            other.now = r.now
            val theirs = MealLog(other.repo)
            val mine = other.save("Mine", "2 onions")
            other.repo.putInFreezer("Mine", 2, today, mine)
            theirs.log(LogRequest("theirs-0001", MealSource.Other("Theirs"), at(), Exact.ONE, theirs.preview(MealSource.Other("Theirs"))!!))
            val before = other.dump() + other.db.dao().allMealLog()
            for ((i, file) in bad.withIndex()) {
                assertTrue("bad file $i passed", BackupValidator.validate(file).isNotEmpty())
                assertTrue("bad file $i restored", other.repo.restoreBackup(file, marker()).isNotEmpty())
                // Refused before a row is written: the phone has exactly what it had.
                assertEquals("bad file $i changed something", before, other.dump() + other.db.dao().allMealLog())
            }
            // And the file as it was written is taken.
            assertEquals(emptyList<String>(), other.repo.restoreBackup(b, marker()))
            assertEquals(3, other.db.dao().allMealLog().size)
            other.close()
        }

    @Test
    fun aRowThatCannotBeReadIsNotShownNotExportedAndNeverStopsADayOpening() =
        runBlocking {
            val meal = logged(MealSource.Other("Toast")).meal
            r.db.dao().insertMealLog(rows().single().copy(id = "damaged-0001", snapshot = "{}"))
            assertEquals(listOf(meal), meals.observe(today.toEpochDay()).first())
            assertEquals(listOf(meal.id), r.repo.exportBackup().mealLog.map { it.id })
            assertEquals(emptyList<String>(), BackupValidator.validate(r.repo.exportBackup()))
        }

    @Test
    fun portionsAreKeptAsTheFractionTheyWere() =
        runBlocking {
            for (p in PortionCount.QUICK + listOf(Exact.of(1, 3), Exact.of(5, 4), Exact.of(20), Exact.of(1, 100))) {
                val meal = logged(MealSource.Other("Rice", mapOf(Nutrient.ENERGY to Exact.of(300))), p).meal
                assertEquals(p, meals.meal(meal.id)!!.portions)
                assertEquals(Exact.of(300) * p, LoggedPortions(meal.snapshot, meal.portions).amount(Nutrient.ENERGY))
            }
        }
}
