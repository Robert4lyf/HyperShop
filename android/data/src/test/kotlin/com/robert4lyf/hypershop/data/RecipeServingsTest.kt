package com.robert4lyf.hypershop.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.merge.ApplyResult
import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** How many a saved recipe serves, given or corrected after it was saved: no amount moves, and the next one scales from the truth. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RecipeServingsTest {
    @get:Rule val r = DbRule()

    private val planner by lazy { Planner(r.repo) }

    private suspend fun add(key: String) = (planner.addToList(key) as ApplyResult.Applied).useId

    private suspend fun onions(): Rational? = r.repo.snapshot().let { l -> l.itemByKey("cat:onion")?.let { l.total(it.id)[BaseKey.ITEMS] } }

    /** What there is to buy and what is bought: everything but the uses' own servings. */
    private suspend fun amounts() = r.repo.snapshot().let { Triple(it.items, it.contributions, it.ticks) }

    private suspend fun onList(useId: Long) = r.repo.usesOnList().single { it.useId == useId }.servings

    private suspend fun saved(key: String) = r.repo.observeLibrary().first().single { it.key == key }

    private suspend fun meal(useId: Long) = r.db.dao().mealsOfUse(useId).single().servings

    /** "Edit" on a saved recipe, saved again as [lines] serving [servings]. */
    private suspend fun edit(
        key: String,
        servings: Int?,
        vararg lines: String,
    ) {
        val s =
            r.repo.storeRecipe(
                key, saved(key).title, servings, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false,
                lines.map { RuleParser().parse(it) }, key,
            )
        r.repo.saveToLibrary(s.recipe.id, null, edit = true)
    }

    /** [hunt-23] Swiped off, the recipe then made for more, and Undo: what comes back is for as many as it is made for now. */
    @Test
    fun undoOfASwipeAfterTheServingsMovedBringsBackWhatIsNeededNow() =
        runBlocking {
            val key = r.save("Soup", "2 onions", "1 leek", servings = 2)
            val use = add(key)
            val gone = r.repo.removeUnbought(r.repo.snapshot().itemByKey("cat:onion")!!.id)!!
            assertTrue(planner.setUseServings(use, 4))
            r.repo.undoRemoveUnbought(gone)
            assertEquals(Rational.of(4), onions())
            // And from there it scales as the rest does.
            assertTrue(planner.setUseServings(use, 2))
            assertEquals(Rational.of(2), onions())
        }

    /** [hunt-23] An edit that says it serves six, and adds a pinch of salt: still a correction, and true of what is on the list. */
    @Test
    fun aNumberCorrectedWithALineAddedIsTrueOfTheListToo() =
        runBlocking {
            val key = r.save("Dal", "2 onions", "200g red lentils", servings = 4)
            val use = add(key)
            val before = amounts()
            edit(key, 6, "2 onions", "200g red lentils", "1 pinch salt")
            assertEquals(before, amounts())
            assertEquals(6, onList(use))
            assertEquals(6, meal(use))
            // Rewritten for fewer, with a line gone: the list's four stay four.
            val other = r.save("Stew", "4 carrots", "2 leeks", servings = 4)
            val stew = add(other)
            edit(other, 2, "2 carrots")
            assertEquals(4, onList(stew))
        }

    @Test
    fun aRecipeThatDidNotSayIsGivenANumberAndOnlyThenScales() =
        runBlocking {
            val key = r.save("Sausage pasta", "2 onions", "300g farfalle", servings = null)
            val use = add(key)
            r.repo.tick(r.repo.snapshot().itemByKey("cat:farfalle")!!.id)
            val before = amounts()
            assertNull(onList(use))
            assertFalse("nothing to scale from yet", planner.setUseServings(use, 8))
            assertTrue(r.repo.setRecipeServings(key, 4))
            // What it went on the list with is what it takes for four: not an amount or a tick moves.
            assertEquals(before, amounts())
            assertEquals(4, saved(key).servings)
            assertEquals(4, onList(use))
            assertEquals(4, meal(use))
            // And from here it scales, from four.
            assertTrue(planner.setUseServings(use, 8))
            assertEquals(Rational.of(4), onions())
        }

    @Test
    fun twiceOnTheListBothAreForThatMany() =
        runBlocking {
            val key = r.save("Sausage pasta", "2 onions", servings = null)
            val uses = listOf(add(key), add(key))
            assertTrue(r.repo.setRecipeServings(key, 3))
            assertEquals(listOf(3, 3), uses.map { onList(it) })
            assertEquals(Rational.of(4), onions())
        }

    @Test
    fun aNumberCorrectedInEditIsTrueOfWhatIsOnTheListToo() =
        runBlocking {
            val key = r.save("Dal", "2 onions", "200g red lentils", servings = 4)
            val use = add(key)
            val before = amounts()
            edit(key, 2, "2 onions", "200g red lentils")
            assertEquals(before, amounts())
            assertEquals(2, saved(key).servings)
            // It said "Serves 4" over amounts for two: stepping that down to 2 would have bought half of what it takes.
            assertEquals(2, onList(use))
            assertEquals(2, meal(use))
            planner.setUseServings(use, 4)
            assertEquals(Rational.of(4), onions())
        }

    @Test
    fun aSizeThatIsNoWholeNumberRoundsDownSoNothingComesOutShort() =
        runBlocking {
            val key = r.save("Dal", "4 onions", servings = 4)
            val use = add(key)
            planner.setUseServings(use, 3)
            assertEquals(Rational.of(3), onions())
            assertTrue(r.repo.setRecipeServings(key, 6))
            // Three of the four onions of a recipe for six is enough for four and a half.
            assertEquals(4, onList(use))
            assertEquals(Rational.of(3), onions())
        }

    @Test
    fun aRecipeRewrittenForFewerLeavesTheListAlone() =
        runBlocking {
            val key = r.save("Dal", "4 onions", servings = 4)
            val use = add(key)
            // Half of everything, for two: what is on the list is still the old amounts, for four.
            edit(key, 2, "2 onions")
            assertEquals(2, saved(key).servings)
            assertEquals(4, onList(use))
            assertEquals(4, meal(use))
            assertEquals(Rational.of(4), onions())
        }

    @Test
    fun aRecipeThatNeverSaidAndIsRewrittenLeavesTheListsOldAmountsAlone() =
        runBlocking {
            val key = r.save("Dal", "4 onions", servings = null)
            val use = add(key)
            // Half of everything, and now said to be for two: the four onions on the list are not for two.
            edit(key, 2, "2 onions")
            assertNull(onList(use))
            assertEquals(Rational.of(4), onions())
            // Said again on the saved recipe it is still only the new amounts' number.
            assertTrue(r.repo.setRecipeServings(key, 3))
            assertNull(onList(use))
        }

    @Test
    fun aMealOffTheListSaysTheRightNumberAndAnImportSavedAgainChangesNothing() =
        runBlocking {
            val key = r.save("Dal", "2 onions", servings = 4)
            val use = add(key)
            r.repo.removeFromList(use)
            assertTrue(r.repo.setRecipeServings(key, 6))
            val meal = r.db.dao().mealsOfRecipe(key).single()
            assertNull(meal.useId)
            assertEquals(6, meal.servings)
            // The same page shared again and only saved is its own reading, not a correction of this one.
            val again = add(key)
            r.save("Dal", "2 onions", url = key, servings = 2)
            assertEquals(6, onList(again))
        }

    @Test
    fun moreServingsOnTheListBuyTheLemonsTheJuiceNeeds() =
        runBlocking {
            suspend fun lemons() = r.repo.snapshot().let { l -> l.total(l.itemByKey("cat:lemon")!!.id)[BaseKey.ITEMS] }
            val use = add(r.save("Dal", "1 tbsp lemon juice", servings = 2))
            assertEquals(Rational.ONE, lemons())
            // 60 ml is two lemons, not one for every two people; however it is stepped there.
            assertTrue(planner.setUseServings(use, 8))
            assertEquals(Rational.of(2), lemons())
            for (n in 7 downTo 2) planner.setUseServings(use, n)
            assertEquals(Rational.ONE, lemons())
            r.repo.rescaleUse(use, 8)
            assertEquals(Rational.of(2), lemons())
        }

    @Test
    fun aNumberOutOfRangeOrForARecipeThatIsGoneIsRefused() =
        runBlocking {
            val key = r.save("Dal", "2 onions", servings = null)
            assertFalse(r.repo.setRecipeServings(key, 0))
            assertFalse(r.repo.setRecipeServings(key, 100))
            r.repo.removeFromLibrary(key)
            assertFalse(r.repo.setRecipeServings(key, 4))
        }
}
