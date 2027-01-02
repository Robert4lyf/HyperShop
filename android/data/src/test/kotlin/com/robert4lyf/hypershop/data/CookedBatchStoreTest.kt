package com.robert4lyf.hypershop.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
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
 * Stage 4F: a batch is eaten once. What is logged from it, frozen from it or said to have gone is never more than it
 * made, whoever asks, in whatever order and however many at once; and only asking begins another. Recipes are made up.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CookedBatchStoreTest {
    @get:Rule val r = DbRule()

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val meals by lazy { MealLog(r.repo) }
    private val batches by lazy { CookedBatches(r.repo) }
    private val planner by lazy { Planner(r.repo) }
    private val cake = arrayOf("400g plain flour", "100g butter", "200g caster sugar")
    private val four = Exact.of(4)
    private val half = Exact.of(1, 2)
    private var ids = 0

    @Before
    fun up() {
        r.now = today.atTime(13, 0).atZone(london).toInstant().toEpochMilli()
    }

    private fun id() = "batch-test-${ids++}"

    private fun at(day: LocalDate = today) = EatenAt.of(day, LocalTime.of(12, 0), london)

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    private suspend fun rows() = r.db.dao().allMealLog()

    private suspend fun live() = rows().filter { it.deletedAt == null }

    private suspend fun batchRows() = r.db.dao().cookedBatches()

    /** Both tables and the freezer: what a refusal must leave exactly as it was. */
    private suspend fun all() = Triple(rows(), batchRows(), r.db.dao().freezer())

    /** What the review would ask for now: a portion of the batch there is, or the first of a new one. */
    private suspend fun request(
        key: String,
        portions: Exact = Exact.ONE,
        starts: NewBatch? = null,
        at: EatenAt = at(),
    ): LogRequest {
        val source = MealSource.Recipe(key, starts)
        return LogRequest(id(), source, at, portions, meals.preview(source)!!)
    }

    private suspend fun log(
        key: String,
        portions: Exact = Exact.ONE,
        starts: NewBatch? = null,
        at: EatenAt = at(),
    ) = meals.log(request(key, portions, starts, at))

    private suspend fun logged(
        key: String,
        portions: Exact = Exact.ONE,
        starts: NewBatch? = null,
    ) = log(key, portions, starts) as LogResult.Logged

    private suspend fun left(key: String) = batches.current(key)!!.left

    private suspend fun portionsMade(
        key: String,
        n: String,
    ) {
        val s = r.repo.nutritionSource(key)!!
        val recipe = NutritionCalculator().estimate(s.lines, s.locale, s.servings, s.edits).recipe
        assertTrue(r.repo.setNutritionEdits(key, NutritionEdits(portions = PortionsEdit(recipe, n))))
    }

    // ---- four, three, two, one, none --------------------------------------------------------

    @Test
    fun fourPortionsAreEatenOnFourDaysAndTheFifthIsRefused() =
        runBlocking {
            val key = r.save("Cake", *cake)
            // Without a batch there is nothing to have a portion of, whatever the recipe says it serves.
            assertEquals(LogResult.Refused, log(key))
            assertEquals(emptyList<MealLogEntity>(), rows())
            assertEquals(four, request(key).shown.makes)
            val first = logged(key, starts = NewBatch(four))
            assertEquals(Exact.of(3), first.cooked!!.left)
            for (n in 2L downTo 0) {
                // Another day each time, and the app shut in between: the count is the table's, not a screen's or a date's.
                r.now += 86_400_000 * 9
                val again = CookedBatches(ListRepository(r.db, clock = { r.now }))
                assertEquals(Exact.of(n + 1), again.current(key)!!.left)
                assertEquals(Exact.of(n), logged(key).cooked!!.left)
            }
            val before = all()
            for (p in listOf(Exact.ONE, half, Exact.of(1, 100), Exact.of(2))) assertEquals(LogResult.Refused, log(key, p))
            assertEquals(before, all())
            assertEquals(4, live().size)
            assertEquals(1, batchRows().size)
            // Cooked again, because it is said to be: another batch, and the old one's meals are still the old one's.
            val next = logged(key, starts = NewBatch(Exact.of(6)))
            assertEquals(Exact.of(5), next.cooked!!.left)
            assertEquals(2, next.cooked!!.number)
            assertEquals(4, live().count { it.batchId == first.cooked!!.id })
        }

    @Test
    fun partsOfAPortionAddUpExactly() =
        runBlocking {
            val key = r.save("Cake", *cake)
            logged(key, Exact.of(1, 3), NewBatch(Exact.of(3, 2)))
            logged(key, Exact.of(1, 3))
            logged(key, Exact.of(1, 3))
            // Three thirds are one: a half is left, not 0.4999.
            assertEquals(half, left(key))
            assertEquals(LogResult.Refused, log(key, Exact.of(51, 100)))
            assertEquals(Exact.ZERO, logged(key, half).cooked!!.left)
            assertEquals(LogResult.Refused, log(key, Exact.of(1, 100)))
        }

    @Test
    fun whatCannotBeABatchBeginsNoneAndLogsNothing() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val before = all()
            val bad =
                listOf(
                    NewBatch(Exact.ZERO),
                    NewBatch(Exact.of(100)),
                    NewBatch(Exact.of(1, 101)),
                    NewBatch(four, Exact.of(5)),
                    NewBatch(four, Exact.ZERO - Exact.ONE),
                    // A whole portion of half of one.
                    NewBatch(half),
                    NewBatch(four, half),
                    NewBatch(four, Exact.ZERO),
                )
            for (b in bad) assertEquals("$b", LogResult.Refused, log(key, starts = b))
            assertNull(batches.start(key, null, NewBatch(Exact.ZERO)))
            assertNull(batches.start("https://example.com/nothing", null, NewBatch(four)))
            assertEquals(before, all())
        }

    @Test
    fun onlyAskingBeginsABatch() =
        runBlocking {
            val key = r.save("Cake", *cake)
            planner.plan(planner.currentWeek(), key)
            planner.addToList(key)
            for (item in r.repo.snapshot().liveItems) r.repo.tick(item.id)
            r.repo.finish()
            r.repo.markReady(key)
            r.repo.markCooked(key)
            r.repo.putInFreezer("Cake", 4, today, key)
            repeat(3) { meals.preview(MealSource.Recipe(key)) }
            meals.preview(MealSource.Recipe(key, NewBatch(four)))
            portionsMade(key, "8")
            assertEquals(emptyList<CookedBatchEntity>(), batchRows())
            // Nor does any of it touch one there is.
            val begun = batches.start(key, null, NewBatch(four))!!
            val row = batchRows()
            planner.addToList(key)
            r.repo.markReady(key)
            r.repo.markCooked(key)
            r.repo.putInFreezer("Cake", 1, today, key)
            meals.preview(MealSource.Recipe(key, NewBatch(four)))
            r.now += 86_400_000L * 400
            assertEquals(row, batchRows())
            assertEquals(begun, batches.current(key))
        }

    // ---- what is offered --------------------------------------------------------------------

    @Test
    fun whatIsOfferedIsTheRecipesYieldOrWhatItWasLastShoppedFor() =
        runBlocking {
            val key = r.save("Cake", *cake)
            assertEquals(four, request(key).shown.makes)
            // Put on the list for eight: that is what is likely being cooked, for a fortnight.
            planner.addToList(key)
            planner.setServings(planner.week(planner.currentWeek()).single().id, 8)
            assertEquals(Exact.of(8), request(key).shown.makes)
            r.now += ListRepository.COOKED_WITHIN_MS
            assertEquals(four, request(key).shown.makes)
            // The cooking view says how many it is being cooked for.
            assertEquals(Exact.of(2), meals.preview(MealSource.Recipe(key, cookingFor = 2))!!.makes)
            // Nobody has said: asked, not invented. Typed, it is a batch like any other, with nothing known of a portion.
            val stew = r.save("Stew", "500g potatoes", servings = null)
            assertNull(request(stew).shown.makes)
            assertEquals(LogResult.Refused, log(stew))
            val meal = logged(stew, starts = NewBatch(Exact.of(3)))
            assertEquals(Exact.of(2), meal.cooked!!.left)
            assertFalse(meal.meal.snapshot.any)
        }

    // ---- the batch is what it was -----------------------------------------------------------

    @Test
    fun aBatchHoldsWhatItHeldWhateverBecomesOfTheRecipe() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val first = logged(key, starts = NewBatch(four)).meal
            portionsMade(key, "8")
            r.save("Cake", *cake, "300g double cream", servings = 12)
            r.now += 60_000
            val shown = request(key)
            // Still four made and three left, each a quarter of the cake that was cooked.
            assertEquals(four to Exact.of(3), shown.shown.cooked!!.let { it.made to it.left })
            assertTrue(shown.shown.snapshot.same(first.snapshot))
            assertTrue((meals.log(shown) as LogResult.Logged).meal.snapshot.same(first.snapshot))
            // Today's recipe can be asked for, and is said to be that; it is still a portion of the batch.
            val source = MealSource.Recipe(key, asRecipeNow = true)
            val now = meals.preview(source)!!
            assertTrue(now.snapshot.same(now.recipeNow))
            assertFalse(now.snapshot.same(first.snapshot))
            val third = meals.log(LogRequest(id(), source, at(), Exact.ONE, now)) as LogResult.Logged
            assertEquals(Exact.ONE, third.cooked!!.left)
            assertEquals(FigureSource.RECIPE, third.meal.snapshot.source)
            // The recipe deleted, nothing more can be logged of it; what is left of the batch is not lost, should it come back.
            r.repo.removeFromLibrary(key)
            assertNull(meals.preview(MealSource.Recipe(key)))
            assertEquals(Exact.ONE, left(key))
        }

    @Test
    fun aRecipeThatHasNotChangedOffersNothingElseToGoBy() =
        runBlocking {
            val key = r.save("Cake", *cake)
            logged(key, starts = NewBatch(four))
            r.now += 86_400_000
            assertNull(meals.preview(MealSource.Recipe(key))!!.recipeNow)
        }

    @Test
    fun twoRecipesAndTwoBatchesAreEachTheirOwn() =
        runBlocking {
            val a = r.save("Cake", *cake)
            val b = r.save("Stew", "500g potatoes")
            val first = logged(a, starts = NewBatch(four)).meal
            logged(b, Exact.of(2), NewBatch(Exact.of(2)))
            assertEquals(Exact.of(3) to Exact.ZERO, left(a) to left(b))
            assertEquals(LogResult.Refused, log(b))
            // Cooked again with three still left: a portion is of the new one now, and the old three stay its own.
            val second = logged(a, starts = NewBatch(Exact.of(2)))
            assertEquals(Exact.ONE, second.cooked!!.left)
            val each = batches.observe().first().filter { it.libraryKey == a }.associate { it.number to it.left }
            assertEquals(mapOf(1 to Exact.of(3), 2 to Exact.ONE), each)
            // A meal of the first is changed within the first: as much as it has, and no more.
            assertNull(meals.edit(first.id, first.version, MealEdit(first.at, Exact.of(5))))
            val more = meals.edit(first.id, first.version, MealEdit(first.at, four))!!
            assertEquals(Exact.ONE, left(a))
            meals.delete(more.id, more.version)
            assertEquals(Exact.ONE, left(a))
            assertEquals(four, batches.observe().first().first { it.libraryKey == a && it.number == 1 }.left)
        }

    // ---- once, whoever asks -------------------------------------------------------------------

    @Test
    fun theSameRequestIsOneMealOfOneBatchHoweverOftenItIsSent() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val first = request(key, starts = NewBatch(four))
            val results = (1..8).map { async(Dispatchers.Default) { meals.log(first) } }.awaitAll()
            assertEquals(1, results.count { it is LogResult.Logged })
            assertEquals(7, results.count { it == LogResult.Already })
            assertEquals(1, batchRows().size)
            assertEquals(Exact.of(3), left(key))
            // Nor does a retry after the batch has run out, or after the meal was deleted, have another.
            logged(key, Exact.of(3))
            assertEquals(LogResult.Already, meals.log(first))
            val meal = meals.meal(first.id)!!
            meals.delete(meal.id, meal.version)
            assertEquals(LogResult.Already, meals.log(first))
            assertEquals(Exact.ONE, left(key))
        }

    @Test
    fun reviewsOpenAtOnceOfTheSameBatchAreNotAllLogged() =
        runBlocking {
            val key = r.save("Cake", *cake)
            // Each review says it is to be the first of a new batch: one is, and the others look again.
            val firsts = (1..6).map { request(key, starts = NewBatch(four)) }
            val begun = firsts.map { async(Dispatchers.Default) { meals.log(it) } }.awaitAll()
            assertEquals(1, begun.count { it is LogResult.Logged })
            assertEquals(5, begun.count { it == LogResult.Stale })
            assertEquals(1, batchRows().size)
            logged(key, Exact.of(2))
            // One is left, and two screens both show it.
            val before = live().size
            val last = (1..6).map { request(key) }
            val results = last.map { async(Dispatchers.Default) { meals.log(it) } }.awaitAll()
            assertEquals(1, results.count { it is LogResult.Logged })
            assertEquals(5, results.count { it == LogResult.Stale })
            assertEquals(before + 1, live().size)
            assertEquals(Exact.ZERO, left(key))
        }

    @Test
    fun aReviewOfABatchThatHasChangedSinceIsNotLoggedAndChangesNothing() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val none = request(key, starts = NewBatch(four))
            val begun = batches.start(key, null, NewBatch(four))!!
            val open = request(key)
            assertEquals(LogResult.Stale, meals.log(none))
            // Less of it than the review showed: said to have gone, or frozen.
            batches.setLeft(begun, Exact.of(2))
            var before = all()
            assertEquals(LogResult.Stale, meals.log(open))
            assertEquals(before, all())
            // Another batch since, with as many left: still not the one reviewed.
            val two = request(key)
            batches.start(key, batches.current(key), NewBatch(Exact.of(2)))!!
            before = all()
            assertEquals(LogResult.Stale, meals.log(two))
            assertEquals(LogResult.Stale, meals.log(two.copy(source = MealSource.Recipe(key, NewBatch(four)))))
            assertEquals(before, all())
        }

    // ---- changing, deleting and undoing -------------------------------------------------------

    @Test
    fun changingAMealTakesMoreOnlyWhileThereIsMoreAndGivesBackTheRest() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(key, starts = NewBatch(four)).meal
            logged(key, Exact.of(2))
            // One left: it can be two, not two and a hundredth, and a refusal changes nothing.
            val before = all()
            assertNull(meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(201, 100))))
            assertEquals(before, all())
            val two = meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(2)))!!
            assertEquals(Exact.ZERO, left(key))
            assertEquals(meal.batchId, two.batchId)
            assertTrue(meal.snapshot.same(two.snapshot))
            // With none left, its time can still be put right, and it can be less.
            val moved = meals.edit(two.id, two.version, MealEdit(at(today.minusDays(1)), two.portions))!!
            assertEquals(Exact.ZERO, left(key))
            val less = meals.edit(moved.id, moved.version, MealEdit(moved.at, half))!!
            assertEquals(Exact.of(3, 2), left(key))
            assertNull(meals.edit(moved.id, moved.version, MealEdit(moved.at, Exact.ONE)))
            assertEquals(less, meals.meal(meal.id))
        }

    @Test
    fun aDeletedMealIsLeftOfItsBatchAgainAndComesBackOnlyWhileThereIsRoom() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(key, Exact.of(2), NewBatch(Exact.of(2))).meal
            val gone = meals.delete(meal.id, meal.version)!!
            assertEquals(Exact.of(2), left(key))
            // Eaten meanwhile: the two are not there to come back to.
            val other = logged(key).meal
            val before = all()
            assertEquals(UndoResult.NONE_LEFT, meals.restore(gone))
            assertEquals(before, all())
            // That one gone too, it is, once.
            meals.delete(other.id, other.version)
            assertEquals(UndoResult.UNDONE, meals.restore(gone))
            assertEquals(UndoResult.ALREADY, meals.restore(gone))
            assertEquals(Exact.ZERO, left(key))
            assertEquals(1, live().size)
        }

    @Test
    fun aMealOfAFinishedBatchGoesBackToItAndNeverToTheOneAfter() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val old = logged(key, Exact.of(2), NewBatch(Exact.of(2))).meal
            val new = logged(key, starts = NewBatch(four)).cooked!!
            val gone = meals.delete(old.id, old.version)!!
            assertEquals(new, batches.current(key))
            assertEquals(UndoResult.UNDONE, meals.restore(gone))
            assertEquals(new, batches.current(key))
        }

    @Test
    fun undoOfAMealGivesItBackAndTakesAwayABatchItBeganOnlyIfNothingElseDid() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val only = logged(key, starts = NewBatch(four))
            assertEquals(UndoResult.UNDONE, meals.undo(only))
            assertEquals(UndoResult.ALREADY, meals.undo(only))
            // As if it had not been asked: no batch, and the deleted meal's row names none.
            assertEquals(emptyList<CookedBatchEntity>(), batchRows())
            assertNull(rows().single().batchId)
            assertNull(batches.current(key))
            // Two from the next one, and the first undone: the batch stays, with the first's portion back.
            val first = logged(key, starts = NewBatch(four))
            val second = logged(key)
            assertEquals(UndoResult.UNDONE, meals.undo(first))
            assertEquals(Exact.of(3), left(key))
            assertEquals(UndoResult.UNDONE, meals.undo(second))
            assertEquals(four, left(key))
            // Begun, and how much is left put right since: what was said of it is kept.
            val third = logged(key, starts = NewBatch(four))
            batches.setLeft(third.cooked!!, Exact.ONE)
            assertEquals(UndoResult.UNDONE, meals.undo(third))
            assertEquals(Exact.of(2), left(key))
        }

    @Test
    fun manyThingsAtOnceNeverTakeMoreThanThereIs() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(key, starts = NewBatch(Exact.of(6))).meal
            val gone = logged(key, Exact.of(2)).meal.let { meals.delete(it.id, it.version)!! }
            (1..24).map { i ->
                async(Dispatchers.Default) {
                    when (i % 4) {
                        0 -> meals.log(request(key, half))
                        1 -> meals.meal(meal.id)?.let { meals.edit(it.id, it.version, MealEdit(it.at, Exact.of(i.toLong() % 5 + 1))) }
                        2 -> meals.restore(gone)
                        else -> batches.current(key)?.let { batches.freeze(it, "Cake", 1, today) }
                    }
                }
            }.awaitAll()
            val row = batchRows().single()
            assertTrue(CookedBatches.within(row, live().map { it.portions }))
            assertEquals(r.db.dao().freezer().sumOf { it.portions }.toString(), row.gone)
            assertEquals(emptyList<String>(), BackupValidator.validate(r.repo.exportBackup()))
        }

    // ---- what was logged before there were batches ------------------------------------------------

    @Test
    fun mealsFromBeforeBatchesStayAsTheyAreAndHowMuchIsLeftIsAsked() =
        runBlocking {
            val key = r.save("Cake", *cake)
            // Nine portions of a recipe that serves four, as the last version let them be: of who knows how many cakes.
            val snapshot = meals.preview(MealSource.Recipe(key))!!.snapshot.encode()
            val day = today.toEpochDay() - 20
            val old =
                (1..9).map {
                    MealLogEntity(
                        "old-meal-$it", "RECIPE", "Cake", day + it, 700, 0, "Europe/London", "1", snapshot, key,
                        createdAt = it.toLong(), updatedAt = it.toLong(),
                    )
                }
            old.forEach { r.db.dao().insertMealLog(it) }
            assertEquals(old, rows())
            assertNull(batches.current(key))
            val shown = request(key).shown
            assertTrue(shown.loggedBefore)
            // The offer is the recipe's, not what the old ones would leave of it.
            assertEquals(four, shown.makes)
            // Two of this cake were logged before the update: said so, two are left, and no old meal is put in it.
            val meal = logged(key, starts = NewBatch(four, Exact.of(2)))
            assertEquals(Exact.ONE, meal.cooked!!.left)
            assertEquals(old, rows().filter { it.id.startsWith("old-") })
            assertFalse(request(key).shown.loggedBefore)
            // An old one is of no batch: changed and deleted as ever, it gives nothing back to this one.
            val edited = meals.edit("old-meal-9", 1, MealEdit(at(today.minusDays(1)), Exact.of(20)))!!
            assertNull(edited.batchId)
            val gone = meals.delete(edited.id, edited.version)!!
            assertEquals(Exact.ONE, left(key))
            assertEquals(UndoResult.UNDONE, meals.restore(gone))
            assertEquals(Exact.ONE, left(key))
        }

    // ---- how much is left, said by hand ---------------------------------------------------------

    @Test
    fun howMuchIsLeftIsPutRightWithoutLoggingAnything() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(key, starts = NewBatch(four))
            val log = rows()
            val shown = meal.cooked!!
            // Two given away.
            val one = batches.setLeft(shown, Exact.ONE)!!
            assertEquals(Exact.ONE, one.left)
            assertEquals(four, one.made)
            // A screen that still shows three changes nothing; nor does more than was not eaten, or less than none.
            val before = all()
            assertNull(batches.setLeft(shown, Exact.of(2)))
            assertNull(batches.setLeft(one, four))
            assertNull(batches.setLeft(one, Exact.ZERO - Exact.ONE))
            assertEquals(before, all())
            // None after all, and then all that was not eaten.
            val none = batches.setLeft(one, Exact.ZERO)!!
            assertEquals(LogResult.Refused, log(key))
            assertEquals(Exact.of(3), batches.setLeft(none, none.most)!!.left)
            assertEquals(log, rows())
        }

    @Test
    fun aBatchBegunByHandIsUndoneUntilSomethingIsHadFromIt() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val first = batches.start(key, null, NewBatch(four))!!
            // Asked again from a screen that showed none: there is one.
            assertNull(batches.start(key, null, NewBatch(four)))
            assertTrue(batches.undoStart(first))
            assertFalse(batches.undoStart(first))
            val again = batches.start(key, null, NewBatch(four, Exact.of(3)))!!
            assertEquals(Exact.of(3), again.left)
            val meal = logged(key)
            assertFalse(batches.undoStart(again))
            meals.undo(meal)
            // Left is what it was, but a deleted meal is of it: it stays.
            assertFalse(batches.undoStart(again))
            assertEquals(1, batchRows().size)
        }

    // ---- the freezer ----------------------------------------------------------------------------

    @Test
    fun portionsFrozenFromABatchLeaveItAndAreNotThereTwice() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(key, starts = NewBatch(four))
            portionsMade(key, "8")
            val shown = meal.cooked!!
            // More than are left, or of another recipe's batch, or of the batch as it was: nothing moves.
            val stew = r.save("Stew", "500g potatoes")
            val before = all()
            assertNull(batches.freeze(shown, "Cake", 4, today))
            assertNull(batches.freeze(shown, "Cake", 0, today))
            assertNull(batches.freeze(shown, " ", 1, today))
            assertNull(batches.freeze(shown, "Cake", 1, today.plusDays(9)))
            assertNull(batches.freeze(shown.copy(libraryKey = stew), "Stew", 1, today))
            assertNull(batches.freeze(shown.copy(left = four), "Cake", 1, today))
            assertEquals(before, all())
            val line = batches.freeze(shown, "Cake", 2, today)!!.line.id
            assertEquals(Exact.ONE, left(key))
            // What they hold is what the batch's portions hold, not the recipe as it has been corrected since.
            val frozen = MealSnapshot.decode(r.db.dao().freezer().single().batch)!!
            assertEquals(FigureSource.BATCH, frozen.source)
            assertEquals(meal.meal.snapshot.figures, frozen.figures)
            // Eaten from the freezer: it is the freezer's, and nothing more leaves the batch.
            val source = MealSource.Frozen(line, takeOut = 1)
            val out = meals.log(LogRequest(id(), source, at(), Exact.ONE, meals.preview(source)!!)) as LogResult.Logged
            assertEquals(MealKind.FROZEN, out.meal.kind)
            assertNull(out.meal.batchId)
            assertNull(out.cooked)
            assertEquals(Exact.ONE, left(key))
            assertEquals(UndoResult.UNDONE, meals.undo(out))
            assertEquals(2, r.db.dao().freezer().single().portions)
            assertEquals(Exact.ONE, left(key))
            // All four are somewhere: one eaten, two frozen, one left.
            logged(key)
            assertEquals(LogResult.Refused, log(key))
        }

    private suspend fun frozen() = r.db.dao().freezer()

    private suspend fun stock(id: String) = batches.observe().first().first { it.id == id }.left

    @Test
    fun undoOfFreezingPutsThemBackOnceAndOnlyWhileAllIsAsItLeftIt() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val b = batches.start(key, null, NewBatch(four))!!
            val was = all()
            val moved = batches.freeze(b, "Cake", 3, today)!!
            assertEquals(Exact.ONE, left(key))
            // Another portion eaten from the batch meanwhile is no reason not to.
            val eaten = logged(key)
            assertEquals(UndoResult.UNDONE, batches.takeBack(moved))
            assertEquals(Exact.of(3), left(key))
            meals.undo(eaten)
            assertEquals(was.second to was.third, batchRows() to frozen())
            // Asked again, and again once as many more are frozen: those are others, and nothing comes back twice.
            assertEquals(UndoResult.FREEZER_CHANGED, batches.takeBack(moved))
            val again = batches.freeze(batches.current(key)!!, "Cake", 3, today)!!
            assertNotEquals(moved.line.id, again.line.id)
            val before = all()
            assertEquals(UndoResult.FREEZER_CHANGED, batches.takeBack(moved))
            assertEquals(before, all())
            // One taken out, or one more put on the line by hand, or its day corrected: refused whole.
            r.repo.setPortions(again.line.id, 2)
            for (change in listOf<suspend () -> Unit>(
                {},
                { r.repo.setPortions(again.line.id, 4) },
                { r.repo.editFrozen(again.line.id, "Cake", 3, today.minusDays(1)) },
            )) {
                change()
                val now = all()
                assertEquals(UndoResult.FREEZER_CHANGED, batches.takeBack(again))
                assertEquals(now, all())
            }
            // Just as it was again, it is undone.
            r.repo.editFrozen(again.line.id, "Cake", 3, today)
            assertEquals(UndoResult.UNDONE, batches.takeBack(again))
            assertEquals(four, left(key))
        }

    @Test
    fun undoOfFreezingIsRefusedOnceTheBatchWasSaidToHaveMoreOrLess() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val b = batches.start(key, null, NewBatch(four))!!
            val moved = batches.freeze(b, "Cake", 2, today)!!
            // "Three left", said with two in the freezer: one of the two counts cannot be right, and it is not for us to say which.
            batches.setLeft(batches.current(key)!!, Exact.of(3))
            val before = all()
            assertEquals(UndoResult.BATCH_CHANGED, batches.takeBack(moved))
            assertEquals(before, all())
            // Two moves of one batch are undone last first, each its own.
            batches.setLeft(batches.current(key)!!, Exact.of(2))
            val second = batches.freeze(batches.current(key)!!, "Cake", 1, today)!!
            assertEquals(listOf(2, 1), frozen().map { it.portions })
            assertEquals(UndoResult.BATCH_CHANGED, batches.takeBack(moved))
            assertEquals(UndoResult.UNDONE, batches.takeBack(second))
            assertEquals(UndoResult.UNDONE, batches.takeBack(moved))
            assertEquals(four to emptyList<FreezerEntryEntity>(), left(key) to frozen())
        }

    @Test
    fun twoBatchesOfOneRecipeFrozenOnOneDayAreTwoLinesEachOfItsOwn() =
        runBlocking {
            val key = r.save("Cake", *cake)
            // The same recipe, the same figures, the same day, the same millisecond.
            val a = batches.start(key, null, NewBatch(four))!!
            val fromA = batches.freeze(a, "Cake", 2, today)!!
            val b = batches.start(key, batches.current(key), NewBatch(four))!!
            val fromB = batches.freeze(b, "Cake", 2, today)!!
            assertEquals(listOf(a.id to 2, b.id to 2), frozen().map { it.batchId to it.portions })
            assertEquals(MealSnapshot.decode(fromA.line.batch), MealSnapshot.decode(fromB.line.batch))
            // And two put in on their own: theirs, and joined by more of the same, as ever.
            val loose = r.repo.putInFreezer("Cake", 1, today, key)!!
            assertEquals(loose, r.repo.putInFreezer("cake", 1, today, key))
            assertEquals(listOf(a.id to 2, b.id to 2, null to 2), frozen().map { it.batchId to it.portions })
            // The review of one is not the review of the other, though nothing it says is different.
            val lineA = meals.preview(MealSource.Frozen(fromA.line.id, takeOut = 1))!!
            val lineB = meals.preview(MealSource.Frozen(fromB.line.id, takeOut = 1))!!
            assertTrue(lineA.snapshot.same(lineB.snapshot))
            assertFalse(lineA.isWhatWasShown(lineB, stock = false))
            val before = all()
            val wrong = LogRequest(id(), MealSource.Frozen(fromB.line.id, takeOut = 1), at(), Exact.ONE, lineA)
            assertEquals(LogResult.Stale, meals.log(wrong))
            assertEquals(before, all())
            // Each goes back to its own batch: the loose ones to none.
            assertEquals(UndoResult.UNDONE, batches.takeBack(fromA))
            assertEquals(four to Exact.of(2), stock(a.id) to stock(b.id))
            assertEquals(UndoResult.FREEZER_CHANGED, r.repo.takeBackFrozen(fromB.line.id, 2))
            assertEquals(UndoResult.UNDONE, r.repo.takeBackFrozen(loose, 2))
            assertEquals(listOf(fromB.line), frozen())
            assertEquals(four to Exact.of(2), stock(a.id) to stock(b.id))
        }

    @Test
    fun portionsEatenFromALineOfABatchAreNotThereAgainInTheBatch() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val b = batches.start(key, null, NewBatch(four))!!
            val moved = batches.freeze(b, "Cake", 2, today)!!
            val source = MealSource.Frozen(moved.line.id, takeOut = 2)
            val both = LogRequest(id(), source, at(), Exact.of(2), meals.preview(source)!!)
            val eaten = meals.log(both) as LogResult.Logged
            assertEquals(emptyList<FreezerEntryEntity>(), frozen())
            // Eaten, they can't go back to the batch; the meal undone, they are in the freezer again, and then they can.
            assertEquals(UndoResult.FREEZER_CHANGED, batches.takeBack(moved))
            assertEquals(Exact.of(2), left(key))
            assertEquals(UndoResult.UNDONE, meals.undo(eaten))
            assertEquals(listOf(moved.line), frozen())
            assertEquals(UndoResult.UNDONE, batches.takeBack(moved))
            assertEquals(four, left(key))
            // Gone back to the batch, no other Undo brings them into the freezer as well: not of taking them out of it ...
            val more = batches.freeze(batches.current(key)!!, "Cake", 2, today)!!
            val out = r.repo.setPortions(more.line.id, 0)!!
            assertEquals(UndoResult.UNDONE, r.repo.restoreFrozen(out))
            assertEquals(UndoResult.FREEZER_CHANGED, r.repo.restoreFrozen(out))
            assertEquals(UndoResult.UNDONE, batches.takeBack(more))
            var before = all()
            assertEquals(UndoResult.BATCH_CHANGED, r.repo.restoreFrozen(out))
            assertEquals(before, all())
            // ... and not of a meal of them.
            val last = batches.freeze(batches.current(key)!!, "Cake", 2, today)!!
            val again = MealSource.Frozen(last.line.id, takeOut = 1)
            val one = meals.log(LogRequest(id(), again, at(), Exact.ONE, meals.preview(again)!!)) as LogResult.Logged
            r.repo.setPortions(last.line.id, 2)
            assertEquals(UndoResult.UNDONE, batches.takeBack(last))
            before = all()
            assertEquals(UndoResult.BATCH_CHANGED, meals.undo(one))
            assertEquals(before, all())
        }

    @Test
    fun afterARestoreNoUndoFromBeforeItTouchesTheFreezerOrABatch() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val b = batches.start(key, null, NewBatch(four))!!
            val moved = batches.freeze(b, "Cake", 2, today)!!
            val epoch = r.repo.listEpoch()
            val soup = r.repo.putInFreezer("Soup", 2, today)!!
            // The very same lines and batch come back from the file: still not the ones those Undos knew.
            val file = read(text(r.repo.exportBackup()))
            val out = r.repo.setPortions(moved.line.id, 0)!!
            r.repo.restoreFrozen(out)
            assertEquals(emptyList<String>(), r.repo.restoreBackup(file, marker()))
            val before = all()
            assertEquals(moved.line, before.third.first())
            assertEquals(UndoResult.RESTORED, batches.takeBack(moved))
            assertEquals(UndoResult.RESTORED, r.repo.restoreFrozen(out))
            assertEquals(UndoResult.RESTORED, r.repo.takeBackFrozen(soup, 2, epoch))
            r.repo.setPortions(moved.line.id, 0)
            assertEquals(UndoResult.RESTORED, r.repo.restoreFrozen(out))
            assertEquals(before.second, batchRows())
        }

    @Test
    fun aBatchWithPortionsInTheFreezerIsNotUndoneAwayFromUnderThem() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val b = batches.start(key, null, NewBatch(four))!!
            val moved = batches.freeze(b, "Cake", 1, today)!!
            batches.setLeft(batches.current(key)!!, four)
            assertEquals(b, batches.current(key))
            assertFalse(batches.undoStart(b))
            r.repo.setPortions(moved.line.id, 0)
            assertTrue(batches.undoStart(b))
            // Nor by the Undo of the meal that began it: that gives back its portion, and the batch stays.
            val first = logged(key, starts = NewBatch(four))
            batches.freeze(first.cooked!!, "Cake", 1, today)
            batches.setLeft(batches.current(key)!!, Exact.of(3))
            assertEquals(UndoResult.UNDONE, meals.undo(first))
            assertEquals(1, batchRows().size)
            assertEquals(four, left(key))
        }

    @Test
    fun whatWentInOnItsOwnSinceTheBatchIsToldApartWhateverTheClockSays() =
        runBlocking {
            val key = r.save("Cake", *cake)

            suspend fun lately() = request(key, starts = NewBatch(Exact.ONE)).shown.frozenLately
            // Nothing below moves the clock but where it is put back.
            r.repo.putInFreezer("Cake", 1, today, key)
            assertEquals(1, lately())
            batches.start(key, null, NewBatch(four))
            assertEquals(0, lately())
            // Out of the batch: its own, and not asked about.
            batches.freeze(batches.current(key)!!, "Cake", 1, today)
            assertEquals(0, lately())
            // On their own since: as many as went in, and not the one from before it.
            r.repo.putInFreezer("Cake", 2, today, key)
            assertEquals(2, lately())
            r.now -= 60_000
            r.repo.putInFreezer("Cake", 1, today, key)
            assertEquals(3, lately())
            assertEquals(listOf(1, 1, 3), frozen().map { it.portions })
            batches.start(key, batches.current(key), NewBatch(four))
            assertEquals(0, lately())
        }

    @Test
    fun aLineOfAnEarlierBatchIsKnownByItsBatchWithTheClockPutBackBetweenThem() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val a = batches.start(key, null, NewBatch(four))!!
            batches.freeze(a, "Cake", 2, today)
            // By the clock, the line of the first batch is after the second.
            r.now -= 60_000
            batches.start(key, batches.current(key), NewBatch(four))
            assertEquals(0, request(key).shown.frozenLately)
            r.repo.putInFreezer("Cake", 1, today, key)
            assertEquals(listOf(a.id to 2, null to 1), frozen().map { it.batchId to it.portions })
            assertEquals(1, request(key).shown.frozenLately)
        }

    @Test
    fun whatIsFrozenFromNoBatchIsAsItAlwaysWasAndIsRememberedWhenOneIsBegun() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val begun = batches.start(key, null, NewBatch(four))!!
            // Last month's, found at the back: not out of this batch.
            r.repo.putInFreezer("Cake", 2, today.minusDays(40), key)
            assertEquals(begun, batches.current(key))
            r.now += 60_000
            // And two of a new one, before anything is logged from it.
            r.repo.putInFreezer("Cake", 2, today, key)
            val shown = request(key, starts = NewBatch(Exact.ONE)).shown
            assertEquals(2, shown.frozenLately)
            assertEquals(begun, batches.current(key))
            // Out of a batch, they are that batch's and are not asked about again.
            val other = r.save("Stew", "500g potatoes")
            val stew = batches.start(other, null, NewBatch(four))!!
            r.now += 60_000
            batches.freeze(stew, "Stew", 2, today)
            assertEquals(0, request(other, starts = NewBatch(Exact.ONE)).shown.frozenLately)
        }

    // ---- backup ---------------------------------------------------------------------------------

    private val json = Json { ignoreUnknownKeys = true }

    private fun text(b: BackupData) = json.encodeToString(BackupData.serializer(), b)

    private fun read(t: String) = json.decodeFromString(BackupData.serializer(), t)

    @Test
    fun aBackupBringsEveryBatchBackAsItWas() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val first = logged(key, Exact.of(3, 2), NewBatch(four))
            batches.freeze(first.cooked!!, "Cake", 1, today)
            logged(key, starts = NewBatch(Exact.of(2)))
            val mistake = logged(key).meal
            meals.delete(mistake.id, mistake.version)
            val was = all()
            val shown = batches.observe().first()
            val file = read(text(r.repo.exportBackup()))
            assertEquals(emptyList<String>(), BackupValidator.validate(file))
            val other = DbRule().also { it.open() }
            other.now = r.now
            val theirs = CookedBatches(other.repo)
            val mine = other.save("Theirs", "2 onions")
            theirs.start(mine, null, NewBatch(four))
            repeat(2) {
                assertEquals(emptyList<String>(), other.repo.restoreBackup(file, marker()))
                assertEquals(was, Triple(other.db.dao().allMealLog(), other.db.dao().cookedBatches(), other.db.dao().freezer()))
                assertEquals(shown, theirs.observe().first())
            }
            // And is held to there: one left of the second.
            val log = MealLog(other.repo)
            val source = MealSource.Recipe(key)
            val request = LogRequest(id(), source, at(), Exact.of(2), log.preview(source)!!)
            assertEquals(LogResult.Refused, log.log(request))
            assertTrue(log.log(request.copy(portions = Exact.ONE)) is LogResult.Logged)
            other.close()
        }

    @Test
    fun aFileFromBeforeBatchesRestoresWithNoneAndNothingIsMadeUp() =
        runBlocking {
            val key = r.save("Cake", *cake)
            batches.freeze(logged(key, Exact.of(2), NewBatch(four)).cooked!!, "Cake", 1, today)
            // As the last version wrote it: no such list, and no such thing said of a meal or a line.
            val now = json.parseToJsonElement(text(r.repo.exportBackup())).jsonObject
            val meals25 = now.getValue("mealLog") as kotlinx.serialization.json.JsonArray
            val meals24 = kotlinx.serialization.json.JsonArray(meals25.map { JsonObject(it.jsonObject - "batchId") })
            val lines = now.getValue("freezer") as kotlinx.serialization.json.JsonArray
            assertTrue("batchId" in lines.single().jsonObject)
            val lines24 = kotlinx.serialization.json.JsonArray(lines.map { JsonObject(it.jsonObject - "batchId") })
            val old = read(JsonObject(now - "cookedBatches" + ("mealLog" to meals24) + ("freezer" to lines24)).toString())
            assertEquals(emptyList<String>(), BackupValidator.validate(old))
            assertEquals(emptyList<String>(), r.repo.restoreBackup(old, marker()))
            assertEquals(emptyList<CookedBatchEntity>(), batchRows())
            val meal = live().single()
            assertEquals("2" to null, meal.portions to meal.batchId)
            assertEquals(1 to null, frozen().single().let { it.portions to it.batchId })
            val shown = request(key).shown
            assertNull(shown.cooked)
            assertTrue(shown.loggedBefore)
        }

    @Test
    fun aFileWithABatchThatCouldNotBeIsRefusedWholeAndNothingIsWritten() =
        runBlocking {
            val key = r.save("Cake", *cake)
            batches.freeze(logged(key, Exact.of(2), NewBatch(four)).cooked!!, "Cake", 1, today)
            val b = r.repo.exportBackup()
            val batch = b.cookedBatches.single()
            val meal = b.mealLog.single()
            val line = b.freezer.single()
            val loose = b.copy(freezer = emptyList())

            fun with(c: CookedBatchEntity) = loose.copy(cookedBatches = listOf(c))

            fun of(f: FreezerEntryEntity) = b.copy(freezer = listOf(f))
            val other24 = MealSnapshot.decode(line.batch)!!
            val typed = MealSnapshot.typed(emptyMap(), 0).copy(source = FigureSource.TYPED)
            assertEquals(emptyList<String>(), BackupValidator.validate(loose))
            val bad =
                listOf(
                    // Eaten more than it made, or had left.
                    with(batch.copy(made = "1")),
                    with(batch.copy(gone = "3")),
                    with(batch.copy(gone = "5")),
                    loose.copy(mealLog = listOf(meal, meal.copy(id = "another-one", portions = "5/2"))),
                    // A meal of a batch that is not there, or of another recipe's, or that can be of none.
                    loose.copy(cookedBatches = emptyList()),
                    with(batch.copy(libraryKey = "https://example.com/other")),
                    loose.copy(mealLog = listOf(meal.copy(kind = MealKind.FROZEN.name))),
                    loose.copy(mealLog = listOf(meal.copy(batchId = ""))),
                    // Twice, or two under one number.
                    loose.copy(cookedBatches = listOf(batch, batch)),
                    loose.copy(cookedBatches = listOf(batch, batch.copy(id = "another-batch"))),
                    // Numbers that are not the app's.
                    with(batch.copy(made = "0")),
                    with(batch.copy(made = "100")),
                    with(batch.copy(made = "4.0")),
                    with(batch.copy(made = "8/2")),
                    with(batch.copy(gone = "-1")),
                    with(batch.copy(gone = "")),
                    with(batch.copy(number = 0)),
                    with(batch.copy(startedAt = -1)),
                    with(batch.copy(id = "'; DROP")).copy(mealLog = emptyList()),
                    with(batch.copy(libraryKey = "")).copy(mealLog = emptyList()),
                    with(batch.copy(snapshot = "{}")),
                    with(batch.copy(snapshot = typed.encode())),
                    with(batch.copy(snapshot = "x".repeat(MealSnapshot.MAX_JSON + 1))),
                    // A freezer line of a batch that is not there, is another recipe's, or does not hold what it holds.
                    b.copy(cookedBatches = emptyList(), mealLog = emptyList()),
                    of(line.copy(batchId = "another-batch")),
                    of(line.copy(batchId = "")),
                    of(line.copy(libraryKey = "https://example.com/other")),
                    of(line.copy(libraryKey = null)),
                    of(line.copy(batch = null)),
                    of(line.copy(batch = other24.copy(takenAt = other24.takenAt + 1).encode())),
                    of(line.copy(batch = MealSnapshot.unknown(null).encode())),
                )
            val other = DbRule().also { it.open() }
            other.now = r.now
            CookedBatches(other.repo).start(other.save("Mine", "2 onions"), null, NewBatch(four))
            val before = other.dump() + other.db.dao().cookedBatches()
            for ((i, file) in bad.withIndex()) {
                assertTrue("bad file $i passed", BackupValidator.validate(file).isNotEmpty())
                assertTrue("bad file $i restored", other.repo.restoreBackup(file, marker()).isNotEmpty())
                assertEquals("bad file $i changed something", before, other.dump() + other.db.dao().cookedBatches())
            }
            assertEquals(emptyList<String>(), other.repo.restoreBackup(b, marker()))
            other.close()
        }

    @Test
    fun aBatchThatCannotBeReadIsLeftOutOfTheFileAndItsMealsAreNot() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val meal = logged(key, starts = NewBatch(four))
            val moved = batches.freeze(meal.cooked!!, "Cake", 1, today)!!
            r.db.dao().updateCookedBatch(batchRows().single().copy(snapshot = "{}"))
            val file = r.repo.exportBackup()
            assertEquals(emptyList<String>(), BackupValidator.validate(file))
            assertEquals(emptyList<CookedBatchEntity>(), file.cookedBatches)
            assertEquals(meal.meal.id to null, file.mealLog.single().let { it.id to it.batchId })
            assertEquals(moved.line.copy(batchId = null), file.freezer.single())
        }

    // ---- Health Connect ---------------------------------------------------------------------------

    @Test
    fun aBatchIsNothingToHealthConnectAndAMealOfOneIsTheSameRecordAsEver() =
        runBlocking {
            val fake = FakeHealthStore()
            val share = HealthShare(r.repo, fake) { true }
            val key = r.save("Cake", *cake)
            // Logged before sharing was turned on: nothing is sent because a batch came along.
            val earlier = logged(key, starts = NewBatch(four))
            assertTrue(share.enable())
            share.sync()
            val begun = batches.start(key, earlier.cooked, NewBatch(Exact.of(3)))!!
            val fewer = batches.setLeft(begun, Exact.of(2))!!
            batches.freeze(fewer, "Cake", 1, today)
            share.sync()
            assertEquals(emptyList<HealthLedgerEntity>(), r.db.dao().allHealthLedger().filter { it.pending })
            assertEquals(0, fake.records.size)
            // A meal from it: one record, by the meal's own id and version, of its own snapshot times its portions.
            val request = request(key, half).copy(id = "00000000-0000-4000-8000-000000000001")
            val meal = (meals.log(request) as LogResult.Logged).meal
            assertEquals(SyncResult.DONE, share.sync())
            val one = fake.records.values.single()
            assertEquals(HealthContract.clientRecordId(meal.id), one.clientRecordId)
            // What becomes of the batch is no change to the record.
            val sent = fake.records.toMap()
            batches.setLeft(batches.current(key)!!, Exact.ZERO)
            batches.start(key, batches.current(key), NewBatch(four))
            share.sync()
            assertEquals(sent, fake.records.toMap())
            // A refused change is none; a real one is the next version of the same record; a delete takes it away.
            assertNull(meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(9))))
            share.sync()
            assertEquals(sent, fake.records.toMap())
            val less = meals.edit(meal.id, meal.version, MealEdit(meal.at, Exact.of(1, 4)))!!
            share.sync()
            val next = fake.records.values.single()
            assertEquals(one.clientRecordId, next.clientRecordId)
            assertTrue(next.version > one.version)
            assertNotNull(meals.delete(less.id, less.version))
            share.sync()
            assertEquals(0, fake.records.size)
        }
}
