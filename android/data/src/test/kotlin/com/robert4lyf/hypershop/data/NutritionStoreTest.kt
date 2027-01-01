package com.robert4lyf.hypershop.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robert4lyf.hypershop.core.merge.ApplyResult
import com.robert4lyf.hypershop.core.merge.LineStatus
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Gap
import com.robert4lyf.hypershop.core.nutrition.LabelBasis
import com.robert4lyf.hypershop.core.nutrition.LabelEdit
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import com.robert4lyf.hypershop.core.nutrition.PortionsFrom
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Share
import com.robert4lyf.hypershop.core.nutrition.UsualChange
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Stage 4A: what you say about a saved recipe's nutrition is kept with its library entry, through "Add to list", an
 * edit, a delete and its Undo, a migration and a backup; and nothing that happens on the shopping list changes what
 * the recipe's nutrition is worked out to be.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NutritionStoreTest {
    @get:Rule val r = DbRule()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    private val calc = NutritionCalculator()
    private val planner by lazy { Planner(r.repo) }
    private val curry =
        arrayOf(
            "500g chicken breast",
            "300g basmati rice",
            "2 tbsp olive oil",
            "400g tin chopped tomatoes",
            "2 large potatoes",
            "salt",
            "1 tsp cumin",
        )

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    private suspend fun estimate(
        key: String,
        repo: ListRepository = r.repo,
    ): RecipeNutrition = repo.nutritionSource(key)!!.let { calc.estimate(it.lines, it.locale, it.servings, it.edits) }

    private fun edit(
        n: RecipeNutrition,
        i: Int,
        f: (LineEdit) -> LineEdit,
    ) = n.lines[i].key.let { f(LineEdit(it.hash, it.nth, it.of)) }

    private fun kcal(n: RecipeNutrition) = n.batch[Nutrient.ENERGY].amount

    /** The potatoes weighed (300 g), five portions made, and what was left out agreed to. */
    private suspend fun correct(key: String): NutritionEdits {
        val n = estimate(key)
        val weighed = listOf(edit(n, 4) { it.copy(grams = "300") })
        val edits = NutritionEdits(lines = weighed, portions = PortionsEdit(n.recipe, "5"), agreed = n.omittedToken)
        assertTrue(r.repo.setNutritionEdits(key, edits))
        return edits
    }

    @Test
    fun whatYouSaidIsKeptAndChangesNeitherTheRecipeNorTheList() =
        runBlocking {
            val key = r.save("Curry", *curry)
            planner.addToList(key)
            val before = r.dump()
            val rev = r.db.dao().meta()!!.listRev
            val asked = estimate(key)
            assertEquals(Gap.NEEDS_WEIGHT, (asked.lines[4].outcome as Outcome.Unresolved).why)
            assertEquals(Exact.parseDecimal("1903.6179"), kcal(asked))
            val edits = correct(key)
            assertEquals(edits, r.repo.nutritionSource(key)!!.edits)
            val told = estimate(key)
            // 300 g of potato at 82 kcal.
            assertEquals(Exact.parseDecimal("2149.6179"), kcal(told))
            assertEquals(PortionsFrom.CONFIRMED, told.portionsFrom)
            // The cumin is left out by the app; that was agreed to, with the list it was then.
            assertTrue(told.omittedConfirmed)
            assertEquals(edits.agreed, told.omittedToken)
            assertEquals(Exact.of(42_992_358, 100_000), told.perPortion!![Nutrient.ENERGY].amount)
            assertTrue(told.complete(Nutrient.ENERGY))
            // Not a line of the recipe, not a row of the list, not a rev.
            assertEquals(before, r.dump())
            assertEquals(rev, r.db.dao().meta()!!.listRev)
            assertEquals(4, r.repo.observeLibraryOnce(key)?.servings)
            // Nothing said: nothing kept.
            assertTrue(r.repo.setNutritionEdits(key, NutritionEdits.NONE))
            assertNull(r.repo.recipeNote(key)!!.nutrition)
        }

    @Test
    fun nothingOnTheShoppingListChangesARecipesNutrition() =
        runBlocking {
            val key = r.save("Curry", *curry)
            correct(key)
            val written = estimate(key)
            // On the list: the oil and the salt are staples at home, so they add nothing to buy.
            val applied = planner.addToList(key) as ApplyResult.Applied
            assertTrue(r.repo.lineStatuses(applied.useId).values.any { it == LineStatus.IN_STOCK })
            assertEquals(written, estimate(key))
            // For twice as many: every amount on the list doubles. The recipe is still written for four.
            assertTrue(planner.setUseServings(applied.useId, 8))
            assertEquals(written, estimate(key))
            // Bought, half of it, then all of it; one put back.
            val items = r.repo.snapshot().liveItems.map { it.id }
            assertTrue(items.size >= 3)
            for (id in items.take(2)) assertTrue(r.repo.tick(id))
            assertEquals(written, estimate(key))
            for (id in items.drop(2)) assertTrue(r.repo.tick(id))
            assertTrue(r.repo.untick(items.first()))
            assertEquals(written, estimate(key))
            // The trip finished, and the recipe on the list a second time.
            r.repo.finishShopping()
            assertEquals(written, estimate(key))
            val again = planner.addToList(key) as ApplyResult.Applied
            assertEquals(written, estimate(key))
            // Taken off the list again.
            r.repo.removeFromList(again.useId)
            assertEquals(written, estimate(key))
            assertEquals(Exact.parseDecimal("2149.6179"), kcal(estimate(key)))
        }

    @Test
    fun itStaysThroughAddToListAndAnEditOfAnotherLineAndNotThroughAnEditOfItsOwn() =
        runBlocking {
            val key = r.save("Curry", *curry)
            correct(key)
            val first = r.repo.nutritionSource(key)!!.recipeId
            // "Add to list" stores a new copy of the recipe, with new line ids. It says the same: the same corrections.
            planner.addToList(key)
            val copy = r.repo.nutritionSource(key)!!
            assertNotEquals(first, copy.recipeId)
            assertEquals(0, estimate(key).staleEdits)
            assertEquals(PortionsFrom.CONFIRMED, estimate(key).portionsFrom)
            // An edit of the rice: the potatoes are still the potatoes. The portions were of the recipe as it was.
            val lessRice = curry.map { if ("rice" in it) "250g basmati rice" else it }
            r.save("Curry", *lessRice.toTypedArray())
            var n = estimate(key)
            assertEquals("300", n.lines[4].edit?.grams)
            assertEquals(PortionsFrom.RECIPE, n.portionsFrom)
            assertFalse(n.omittedConfirmed)
            // An edit of the potatoes themselves: three now. What was weighed was two.
            r.save("Curry", *lessRice.map { if ("potatoes" in it) "3 large potatoes" else it }.toTypedArray())
            n = estimate(key)
            assertNull(n.lines[4].edit)
            assertEquals(1, n.staleEdits)
            assertEquals(Gap.NEEDS_WEIGHT, (n.lines[4].outcome as Outcome.Unresolved).why)
            // Put back as it was: it applies again. Nothing was thrown away by the edit.
            r.save("Curry", *curry)
            assertEquals("300", estimate(key).lines[4].edit?.grams)
            assertTrue(estimate(key).omittedConfirmed)
            assertEquals(PortionsFrom.CONFIRMED, estimate(key).portionsFrom)
        }

    @Test
    fun servingsOnTheRecipeAreTheRecipesAndTheListsAreNot() =
        runBlocking {
            val key = r.save("Curry", *curry)
            val four = estimate(key)
            // "Set servings": it serves six as written. A label: the batch is the same, a portion is smaller.
            assertTrue(r.repo.setRecipeServings(key, 6))
            val six = estimate(key)
            assertEquals(four.batch, six.batch)
            assertEquals(kcal(four) / Exact.of(6), six.perPortion!![Nutrient.ENERGY].amount)
            // A recipe that doesn't say has no portion, and no default of one.
            val soup = r.save("Soup", "500g chicken breast", servings = null)
            assertNull(estimate(soup).perPortion)
            assertEquals(PortionsFrom.UNKNOWN, estimate(soup).portionsFrom)
        }

    @Test
    fun deletingTheRecipeKeepsItForTheUndoAndItGoesWithTheRecipeForGood() =
        runBlocking {
            val key = r.save("Curry", *curry)
            val edits = correct(key)
            val removed = r.repo.removeFromLibrary(key)!!
            // Not saved: nothing to estimate, and nothing to correct.
            assertNull(r.repo.nutritionSource(key))
            assertFalse(r.repo.setNutritionEdits(key, NutritionEdits.NONE))
            assertEquals(edits.encode(), r.repo.recipeNote(key)!!.nutrition)
            r.repo.restoreToLibrary(removed)
            assertEquals(edits, r.repo.nutritionSource(key)!!.edits)
            // Deleted for good: the copies go at the purge, and what was said about it with them.
            r.repo.removeFromLibrary(key)
            r.now += 8L * 24 * 3600 * 1000
            r.repo.purgeDeleted()
            r.repo.retireOrphanNotes(r.now)
            r.now += ListRepository.NOTE_KEEP_MS
            assertEquals(1, r.repo.retireOrphanNotes(r.now))
            assertNull(r.repo.recipeNote(key))
        }

    @Test
    fun whatCannotBeTrueIsNotKept() =
        runBlocking {
            val key = r.save("Curry", *curry)
            val n = estimate(key)
            val bad =
                listOf(
                    NutritionEdits(lines = listOf(edit(n, 4) { it.copy(grams = "-300") })),
                    NutritionEdits(lines = listOf(edit(n, 4) { it.copy(grams = "1000000") })),
                    NutritionEdits(lines = listOf(edit(n, 4) { it.copy(label = LabelEdit(LabelBasis.PER_100G, "950", "1")) })),
                    NutritionEdits(lines = listOf(edit(n, 4) { it.copy(excluded = true, grams = "300") })),
                    NutritionEdits(portions = PortionsEdit(n.recipe, "0")),
                    NutritionEdits(v = 99),
                )
            for (e in bad) assertFalse("$e", r.repo.setNutritionEdits(key, e))
            assertNull(r.repo.recipeNote(key)?.nutrition)
            assertFalse(r.repo.setNutritionEdits("https://example.com/not-saved", NutritionEdits.NONE))
            // A row damaged some other way reads as nothing said; the recipe still opens.
            r.repo.setRating(key, 4)
            r.db.dao().putRecipeNote(r.repo.recipeNote(key)!!.copy(nutrition = "{not json"))
            assertEquals(NutritionEdits.NONE, r.repo.nutritionSource(key)!!.edits)
            assertEquals(n, estimate(key))
        }

    @Test
    fun schemaTwentyBecomesTwentyOneWithEveryNoteAsItWas() {
        val name = "nutrition-migration.db"
        helper.createDatabase(name, 20).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL(
                "INSERT INTO RecipeNote (libraryKey, rating, notes, photo, photoUrl, updatedAt, orphanedAt, timesCooked, lastCookedAt, " +
                    "method, readySince) VALUES ('https://example.com/dal', 4, 'more lime', NULL, NULL, 5, NULL, 2, 77, 'Simmer.', 99)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 21, true, HyperShopDatabase.MIGRATION_20_21)
        val c = db.query("SELECT rating, notes, timesCooked, lastCookedAt, method, readySince, nutrition FROM RecipeNote")
        assertTrue(c.moveToFirst())
        assertEquals(4, c.getInt(0))
        assertEquals("more lime", c.getString(1))
        assertEquals(2, c.getInt(2))
        assertEquals(77L, c.getLong(3))
        assertEquals("Simmer.", c.getString(4))
        assertEquals(99L, c.getLong(5))
        assertTrue(c.isNull(6))
        assertFalse(c.moveToNext())
        c.close()
        db.close()
    }

    @Test
    fun aBackupCarriesItAnOlderFileRestoresWithoutAndABadOneIsRefused() =
        runBlocking {
            val key = r.save("Curry", *curry)
            val edits = correct(key)
            val told = estimate(key)
            val b = r.repo.exportBackup()
            assertEquals(edits.encode(), b.recipeNotes.single().nutrition)
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            val json = Json { ignoreUnknownKeys = true }
            val fresh = DbRule().also { it.open() }
            try {
                // Through the file's own text, onto another phone: the same corrections, the same estimate.
                val text = json.encodeToString(BackupData.serializer(), b)
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(json.decodeFromString(BackupData.serializer(), text), marker()))
                assertEquals(edits, fresh.repo.nutritionSource(key)!!.edits)
                assertEquals(told, estimate(key, fresh.repo))
                // A file written before there was any of this: its notes have no such key. It restores, with nothing said.
                val whole = json.parseToJsonElement(text).jsonObject
                val notes = JsonArray(whole.getValue("recipeNotes").jsonArray.map { JsonObject(it.jsonObject - "nutrition") })
                val older = json.decodeFromString(BackupData.serializer(), JsonObject(whole + ("recipeNotes" to notes)).toString())
                assertNull(older.recipeNotes.single().nutrition)
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(older, marker()))
                assertEquals(NutritionEdits.NONE, fresh.repo.nutritionSource(key)!!.edits)
                assertEquals(Exact.parseDecimal("1903.6179"), kcal(estimate(key, fresh.repo)))
                // And a restore over corrections made since puts the file's back: Undo of a restore is a restore.
                assertTrue(fresh.repo.setNutritionEdits(key, NutritionEdits(portions = PortionsEdit(told.recipe, "9"))))
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(b, marker()))
                assertEquals(edits, fresh.repo.nutritionSource(key)!!.edits)
            } finally {
                fresh.close()
            }
            // Made by hand: unreadable, impossible, or megabytes long. Refused before a row is written.
            val bad =
                listOf(
                    "{not json",
                    "[]",
                    """{"v":7}""",
                    """{"lines":[{"line":"0123456789abcdef0123456789abcdef","grams":"-5"}]}""",
                    """{"lines":[{"line":"../../etc/passwd"}]}""",
                    """{"portions":{"recipe":"0123456789abcdef0123456789abcdef","portions":"1e9"}}""",
                    """{"agreed":"../../not-a-list"}""",
                    "{\"v\":1," + " ".repeat(NutritionEdits.MAX_JSON) + "\"lines\":[]}",
                )
            for (text in bad) {
                val file = b.copy(recipeNotes = b.recipeNotes.map { it.copy(nutrition = text) })
                assertTrue(text.take(40), BackupValidator.validate(file).any { "unreadable nutrition corrections" in it })
                assertTrue(text.take(40), r.repo.restoreBackup(file, marker()).isNotEmpty())
            }
            // The refused files changed nothing here.
            assertEquals(edits, r.repo.nutritionSource(key)!!.edits)
        }

    /** [4E-3] A side of "A or B" with its label, and a tin's drained weight, through a backup's text onto another phone. */
    @Test
    fun aChosenSideWithItsLabelAndARememberedTinComeBackFromABackup() =
        runBlocking {
            val key = r.save("Stew", "200g zorb paste or 50g quix paste", "400g can black beans, drained")
            val n = estimate(key)
            val ref = NutritionReferenceLoader.default
            val tin = UsualEntry.weight(n.lines[1].memory.weight!!, ref.food("black_beans_canned_drained")!!, "240")!!
            val label = LabelEdit(LabelBasis.PER_100G, "300", "10")
            val edits =
                NutritionEdits(
                    lines =
                        listOf(
                            edit(n, 0) { it.copy(option = "50g quix paste", label = label) },
                            edit(n, 1) { it.copy(grams = "240") },
                        ),
                )
            assertEquals(NutritionKept.KEPT, r.repo.changeNutrition(key) { NutritionWrite(edits, listOf(UsualChange(tin, null))) })
            val told = estimate(key)
            // 50 g of the side that was chosen, at 300 kcal in 100 g: not 200 g of the other.
            assertEquals(Share.Known(Exact.of(150)), (told.lines[0].outcome as Outcome.Counted).shares.getValue(Nutrient.ENERGY))
            val b = r.repo.exportBackup()
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            val json = Json { ignoreUnknownKeys = true }
            val fresh = DbRule().also { it.open() }
            try {
                val text = json.encodeToString(BackupData.serializer(), b)
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(json.decodeFromString(BackupData.serializer(), text), marker()))
                assertEquals(edits, fresh.repo.nutritionSource(key)!!.edits)
                assertEquals(listOf(tin), fresh.repo.usual().entries)
                assertEquals(told.lines.map { it.outcome }, estimate(key, fresh.repo).lines.map { it.outcome })
                // Changed for every recipe, and never to more than the tin holds; then forgotten.
                assertFalse(fresh.repo.changeUsualWeight(tin, "401"))
                assertTrue(fresh.repo.changeUsualWeight(tin, "235"))
                assertTrue(fresh.repo.forgetUsual(tin.copy(grams = "235")))
                assertTrue(fresh.repo.usual().isEmpty)
                // What was said of this recipe's tin stays with this recipe.
                assertEquals("240", fresh.repo.nutritionSource(key)!!.edits.lines[1].grams)
            } finally {
                fresh.close()
            }
            // A tin that holds more than it is, made by hand: the file is refused whole.
            val bad = b.nutritionUsual.single().let { it.copy(entry = it.entry.replace("\"240\"", "\"900\"")) }
            assertTrue(BackupValidator.validate(b.copy(nutritionUsual = listOf(bad))).isNotEmpty())
        }

    /** [4E-4] A pack's figures for a drained tin, with and without its drained weight, through a backup. */
    @Test
    fun aDrainedTinsLabelComesBackFromABackupAskedOrCountedAsItWas() =
        runBlocking {
            val key = r.save("Chilli", "400g can black beans drained but not rinsed", "200g cheddar")
            val n = estimate(key)
            val label = LabelEdit(LabelBasis.PER_100G, "120", "8")
            val bare = NutritionEdits(lines = listOf(edit(n, 0) { it.copy(label = label) }))
            val weighed = NutritionEdits(lines = listOf(edit(n, 0) { it.copy(label = label, grams = "240") }))
            assertTrue(r.repo.setNutritionEdits(key, bare))
            assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, (estimate(key).lines[0].outcome as Outcome.Unresolved).why)
            for (edits in listOf(bare, weighed)) {
                assertTrue(r.repo.setNutritionEdits(key, edits))
                val b = r.repo.exportBackup()
                assertEquals(emptyList<String>(), BackupValidator.validate(b))
                val fresh = DbRule().also { it.open() }
                try {
                    assertEquals(emptyList<String>(), fresh.repo.restoreBackup(b, marker()))
                    assertEquals(edits, fresh.repo.nutritionSource(key)!!.edits)
                    assertEquals(estimate(key).lines.map { it.outcome }, estimate(key, fresh.repo).lines.map { it.outcome })
                } finally {
                    fresh.close()
                }
            }
            val counted = estimate(key).lines[0].outcome as Outcome.Counted
            assertEquals(Exact.of(240), counted.grams)
            assertEquals(Share.Known(Exact.of(288)), counted.shares.getValue(Nutrient.ENERGY))
        }
}

/** The library's row for [key], once. */
private suspend fun ListRepository.observeLibraryOnce(key: String): LibraryRecipe? = observeLibrary().first().firstOrNull { it.key == key }
