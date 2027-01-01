package com.robert4lyf.hypershop.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.robert4lyf.hypershop.core.nutrition.Caveat
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Gap
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Usual
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * What you asked to be remembered for other recipes' nutrition (schema v22): kept, changed, forgotten and reset; with a
 * correction or not at all; through a migration and a backup; and never a row of the shopping list. The weights are
 * made up for the test.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NutritionUsualStoreTest {
    @get:Rule val r = DbRule()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    private val calc = NutritionCalculator()
    private val ref = NutritionReferenceLoader.default
    private val planner by lazy { Planner(r.repo) }
    private val cake = arrayOf("4 medium eggs", "200g caster sugar", "2 chicken breasts", "125ml milk")
    private val omelette = arrayOf("2 medium eggs", "10g butter")

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    private suspend fun estimate(
        key: String,
        repo: ListRepository = r.repo,
    ): RecipeNutrition = repo.nutritionSource(key)!!.let { calc.estimate(it.lines, it.locale, it.servings, it.edits, it.usual) }

    private fun grams(
        n: RecipeNutrition,
        i: Int,
    ) = (n.lines[i].outcome as? Outcome.Counted)?.grams

    /** The three things a person might remember from [cake]: what a medium egg and a chicken breast weigh, and which milk. */
    private suspend fun entries(key: String): List<UsualEntry> {
        val n = estimate(key)
        return listOf(
            UsualEntry.weight(n.lines[0].memory.weight!!, ref.food("egg_raw")!!, "58")!!,
            UsualEntry.weight(n.lines[2].memory.weight!!, ref.food("chicken_breast_raw")!!, "150")!!,
            UsualEntry.food(n.lines[3].memory.food!!, ref.food("whole_milk")!!)!!,
        )
    }

    @Test
    fun rememberedWithACorrectionItAnswersEverySavedRecipeAndChangesNothingOnTheList() =
        runBlocking {
            val first = r.save("Cake", *cake)
            val second = r.save("Omelette", *omelette)
            planner.addToList(first)
            planner.addToList(second)
            r.repo.tick(r.repo.snapshot().liveItems.first().id)
            val before = r.dump()
            val rev = r.db.dao().meta()!!.listRev
            val itemRevs = r.repo.snapshot().items.values.map { it.id to it.rev }
            assertEquals(listOf(0, 2, 3), estimate(first).toReview.map { it.index })
            assertEquals(Gap.NEEDS_WEIGHT, (estimate(second).lines[0].outcome as Outcome.Unresolved).why)
            val (egg, breast, milk) = entries(first)
            // The eggs weighed for this recipe (232 g), and one of them remembered: both, in one go.
            val local = estimate(first).lines[0].key.let { LineEdit(it.hash, it.nth, it.of, grams = "232") }
            assertTrue(r.repo.setNutritionEdits(first, NutritionEdits(lines = listOf(local)), listOf(egg)))
            assertEquals(Usual(listOf(egg)), r.repo.usual())
            assertEquals(Usual(listOf(egg)), r.repo.observeUsual().first())
            // The other recipe, saved before any of this and never opened since, is worked out with it.
            val told = estimate(second)
            assertEquals(Exact.of(116), grams(told, 0))
            assertTrue(Caveat.USUAL_WEIGHT in (told.lines[0].outcome as Outcome.Counted).caveats)
            assertTrue(told.toReview.isEmpty())
            // This recipe keeps its own figure, said to be a correction of this recipe.
            assertEquals(setOf(Caveat.CORRECTED), (estimate(first).lines[0].outcome as Outcome.Counted).caveats)
            assertTrue(r.repo.rememberUsual(breast))
            assertTrue(r.repo.rememberUsual(milk))
            assertEquals(emptyList<Int>(), estimate(first).toReview.map { it.index })
            assertEquals(3, r.repo.usual().entries.size)
            // Not a line of a recipe, not a row of the list, not a rev, not the week's plan.
            assertEquals(before, r.dump())
            assertEquals(rev, r.db.dao().meta()!!.listRev)
            assertEquals(itemRevs, r.repo.snapshot().items.values.map { it.id to it.rev })
            // Said again for the same thing: in its place, not beside it.
            assertTrue(r.repo.rememberUsual(egg.copy(grams = "60")))
            assertEquals(3, r.repo.usual().entries.size)
            assertEquals(Exact.of(120), grams(estimate(second), 0))
        }

    @Test
    fun aCorrectionAndWhatIsRememberedWithItAreKeptTogetherOrNotAtAll() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val (egg, breast, _) = entries(key)
            val local = estimate(key).lines[0].key.let { LineEdit(it.hash, it.nth, it.of, grams = "232") }
            val edits = NutritionEdits(lines = listOf(local))
            val bad =
                listOf(
                    listOf(egg.copy(grams = "0")),
                    listOf(egg, breast.copy(measure = "tin")),
                    listOf(egg, egg.copy(grams = "61")),
                    listOf(egg.copy(name = "Egg")),
                )
            for (remember in bad) assertFalse("$remember", r.repo.setNutritionEdits(key, edits, remember))
            assertNull(r.repo.recipeNote(key)?.nutrition)
            assertTrue(r.repo.usual().isEmpty)
            // A correction that can't be one takes what was ticked with it down too.
            assertFalse(r.repo.setNutritionEdits(key, NutritionEdits(lines = listOf(local.copy(grams = "-1"))), listOf(egg)))
            assertFalse(r.repo.setNutritionEdits("https://example.com/not-saved", edits, listOf(egg)))
            assertTrue(r.repo.usual().isEmpty)
            for (e in listOf(
                egg.copy(grams = "5001"),
                egg.copy(region = "uk"),
                egg.copy(state = "WITH_WASTE"),
            )) assertFalse(r.repo.rememberUsual(e))
            assertEquals(0, r.db.dao().countNutritionUsual())
        }

    @Test
    fun changedAndForgottenOnlyAsTheScreenShowedItAndAResetLeavesEachRecipesOwnCorrections() =
        runBlocking {
            val first = r.save("Cake", *cake)
            val second = r.save("Omelette", *omelette)
            val (egg, breast, milk) = entries(first)
            val local = estimate(first).lines[2].key.let { LineEdit(it.hash, it.nth, it.of, grams = "410") }
            assertTrue(r.repo.setNutritionEdits(first, NutritionEdits(lines = listOf(local)), listOf(egg, breast, milk)))
            val kept = r.repo.recipeNote(first)!!.nutrition
            // 58 g became 61 on another screen: a change or a forget from the stale one is refused, and nothing moves.
            assertTrue(r.repo.changeUsualWeight(egg, "61"))
            val now = egg.copy(grams = "61")
            assertFalse(r.repo.changeUsualWeight(egg, "70"))
            assertFalse(r.repo.forgetUsual(egg))
            assertEquals(Exact.of(122), grams(estimate(second), 0))
            // A weight that can't be one, or a weight for a food choice.
            assertFalse(r.repo.changeUsualWeight(now, "0"))
            assertFalse(r.repo.changeUsualWeight(now, "abc"))
            assertFalse(r.repo.changeUsualWeight(milk, "5"))
            assertEquals(Usual(listOf(now, breast, milk).sortedBy { it.key }), r.repo.usual())
            // Forgotten: the omelette's eggs are a question again. Forgotten twice is forgotten.
            assertTrue(r.repo.forgetUsual(now))
            assertTrue(r.repo.forgetUsual(now))
            assertEquals(Gap.NEEDS_WEIGHT, (estimate(second).lines[0].outcome as Outcome.Unresolved).why)
            // Undo puts it back; not over something remembered for the same thing since.
            r.repo.restoreUsual(listOf(now))
            assertEquals(Exact.of(122), grams(estimate(second), 0))
            assertTrue(r.repo.forgetUsual(now))
            assertTrue(r.repo.rememberUsual(egg.copy(grams = "55")))
            r.repo.restoreUsual(listOf(now))
            assertEquals(Exact.of(110), grams(estimate(second), 0))
            // Reset: everything goes by the table again, and what was said about the cake itself is exactly as it was.
            val were = r.repo.forgetAllUsual()
            assertEquals(3, were.size)
            assertTrue(r.repo.usual().isEmpty)
            assertEquals(kept, r.repo.recipeNote(first)!!.nutrition)
            val after = estimate(first)
            assertEquals(Exact.of(410), grams(after, 2))
            assertEquals(listOf(0, 3), after.toReview.map { it.index })
            assertEquals(emptyList<UsualEntry>(), r.repo.forgetAllUsual())
            r.repo.restoreUsual(were)
            assertEquals(3, r.repo.usual().entries.size)
        }

    @Test
    fun savedFromTwoPlacesAtOnceEachIsKeptOnceAndTheTableHasAnEnd() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val (egg, breast, milk) = entries(key)
            // The same three from several screens at once, and a forget in among them.
            List(12) { i ->
                async {
                    when (i % 4) {
                        0 -> r.repo.rememberUsual(egg)
                        1 -> r.repo.rememberUsual(breast)
                        2 -> r.repo.rememberUsual(milk)
                        else -> r.repo.forgetUsual(milk)
                    }
                }
            }.awaitAll()
            val kept = r.repo.usual().entries
            assertTrue(kept.containsAll(listOf(egg, breast)))
            assertEquals(kept.size, kept.map { it.key }.toSet().size)
            assertTrue(kept.size in 2..3)
            r.repo.forgetAllUsual()
            // As many as are kept, and not one more; changing one that is there is still allowed.
            for (i in 0 until UsualEntry.MAX_ENTRIES) assertTrue(r.repo.rememberUsual(egg.copy(name = "egg n$i")))
            assertFalse(r.repo.rememberUsual(egg))
            assertFalse(r.repo.setNutritionEdits(key, NutritionEdits.NONE, listOf(egg)))
            assertTrue(r.repo.rememberUsual(egg.copy(name = "egg n7", grams = "59")))
            assertEquals(UsualEntry.MAX_ENTRIES, r.db.dao().countNutritionUsual())
            r.repo.restoreUsual(listOf(egg))
            assertEquals(UsualEntry.MAX_ENTRIES, r.db.dao().countNutritionUsual())
        }

    @Test
    fun aRowThatCannotBeReadIsNobodysUsualAnythingAndNeverStopsARecipeOpening() =
        runBlocking {
            val key = r.save("Omelette", *omelette)
            val egg = UsualEntry.weight(estimate(key).lines[0].memory.weight!!, ref.food("egg_raw")!!, "58")!!
            val dao = r.db.dao()
            dao.putNutritionUsual(NutritionUsualEntity("not-a-key", "{not json", 1))
            // A sound entry under another's key is not that one's.
            dao.putNutritionUsual(NutritionUsualEntity("0123456789abcdef0123456789abcdef", egg.encode(), 1))
            assertTrue(r.repo.usual().isEmpty)
            assertEquals(Gap.NEEDS_WEIGHT, (estimate(key).lines[0].outcome as Outcome.Unresolved).why)
            assertTrue(r.repo.rememberUsual(egg))
            assertEquals(Exact.of(116), grams(estimate(key), 0))
            // A backup leaves them behind, so that it is one a restore takes.
            val b = r.repo.exportBackup()
            assertEquals(listOf(egg.key), b.nutritionUsual.map { it.key })
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            // Reset clears them with the rest.
            r.repo.forgetAllUsual()
            assertEquals(0, dao.countNutritionUsual())
        }

    @Test
    fun schemaTwentyOneBecomesTwentyTwoWithEveryRowAsItWasAndNothingRemembered() {
        val name = "usual-migration.db"
        val said = """{"v":1,"lines":[{"line":"0123456789abcdef0123456789abcdef","grams":"300"}]}"""
        helper.createDatabase(name, 21).apply {
            execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_Item_mergeKey_live ON Item(mergeKey) WHERE deletedAt IS NULL")
            execSQL("INSERT INTO Meta VALUES (1, 7, 12, 'old', 'marker', 99, NULL)")
            execSQL(
                "INSERT INTO RecipeNote (libraryKey, rating, notes, photo, photoUrl, updatedAt, orphanedAt, timesCooked, lastCookedAt, " +
                    "method, readySince, nutrition) VALUES ('https://example.com/dal', 4, 'more lime', NULL, NULL, 5, NULL, 2, 77, " +
                    "'Simmer.', 99, '$said')",
            )
            execSQL("INSERT INTO FreezerEntry (id, libraryKey, name, portions, frozenOn) VALUES (1, NULL, 'Dal', 3, 20000)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 22, true, HyperShopDatabase.MIGRATION_21_22)
        val c = db.query("SELECT rating, notes, method, readySince, nutrition FROM RecipeNote")
        assertTrue(c.moveToFirst())
        assertEquals(listOf("4", "more lime", "Simmer.", "99", said), (0..4).map { c.getString(it) })
        assertFalse(c.moveToNext())
        c.close()
        for ((table, rows) in listOf("NutritionUsual" to 0, "FreezerEntry" to 1, "Meta" to 1)) {
            val n = db.query("SELECT COUNT(*) FROM $table")
            n.moveToFirst()
            assertEquals(table, rows, n.getInt(0))
            n.close()
        }
        db.close()
        // Opened by the app itself, as an upgraded install is: Room's own check of the new table, and it can be written.
        val room =
            Room.databaseBuilder(ApplicationProvider.getApplicationContext(), HyperShopDatabase::class.java, name)
                .addCallback(HyperShopDatabase.CALLBACK)
                .addMigrations(HyperShopDatabase.MIGRATION_21_22)
                .allowMainThreadQueries()
                .build()
        runBlocking {
            assertEquals(said, room.dao().recipeNote("https://example.com/dal")!!.nutrition)
            room.dao().putNutritionUsual(NutritionUsualEntity("k", "{}", 1))
            assertEquals(1, room.dao().countNutritionUsual())
        }
        room.close()
    }

    @Test
    fun aBackupCarriesItAnOlderFileRestoresWithNoneAndABadOneIsRefusedWhole() =
        runBlocking {
            val first = r.save("Cake", *cake)
            val second = r.save("Omelette", *omelette)
            val all = entries(first)
            for (e in all) assertTrue(r.repo.rememberUsual(e))
            val told = estimate(second)
            val b = r.repo.exportBackup()
            assertEquals(all.map { it.key }.sorted(), b.nutritionUsual.map { it.key })
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            val json = Json { ignoreUnknownKeys = true }
            val text = json.encodeToString(BackupData.serializer(), b)
            val fresh = DbRule().also { it.open() }
            try {
                // Through the file's own text, onto another phone: the same things remembered, the same estimate.
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(json.decodeFromString(BackupData.serializer(), text), marker()))
                assertEquals(r.repo.usual(), fresh.repo.usual())
                assertEquals(told, estimate(second, fresh.repo))
                // A file from before there was any of this has no such key: it restores, and nothing is remembered. What
                // was remembered on this phone goes with everything else a restore replaces.
                val older =
                    json.decodeFromString(
                        BackupData.serializer(),
                        JsonObject(json.parseToJsonElement(text).jsonObject - "nutritionUsual").toString(),
                    )
                assertTrue(older.nutritionUsual.isEmpty())
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(older, marker()))
                assertTrue(fresh.repo.usual().isEmpty)
                assertEquals(Gap.NEEDS_WEIGHT, (estimate(second, fresh.repo).lines[0].outcome as Outcome.Unresolved).why)
                // And the newer file over that again.
                assertEquals(emptyList<String>(), fresh.repo.restoreBackup(b, marker()))
                assertEquals(3, fresh.repo.usual().entries.size)
            } finally {
                fresh.close()
            }
            // Made by hand. Each is refused before a row is written, and everything here is as it was.
            val row = b.nutritionUsual.first()
            val egg = all.first()
            val bad =
                listOf(
                    b.nutritionUsual + row,
                    listOf(row.copy(entry = "{not json")),
                    listOf(row.copy(entry = "[]")),
                    listOf(row.copy(key = "0123456789abcdef0123456789abcdef")),
                    listOf(row.copy(key = "../../etc/passwd")),
                    listOf(row.copy(entry = egg.copy(grams = "-5").encode())),
                    listOf(row.copy(entry = egg.copy(grams = "1000000").encode())),
                    listOf(row.copy(entry = egg.copy(measure = "packet").encode())),
                    listOf(row.copy(entry = egg.copy(name = "'; DROP TABLE Item; --").encode())),
                    listOf(row.copy(entry = egg.copy(v = 9).encode())),
                    listOf(row.copy(entry = "{\"v\":1," + " ".repeat(UsualEntry.MAX_JSON) + "\"kind\":\"FOOD\"}")),
                    List(
                        UsualEntry.MAX_ENTRIES + 1,
                    ) { i -> egg.copy(name = "egg n$i").let { NutritionUsualEntity(it.key, it.encode(), 1) } },
                )
            val before = r.dump()
            for (rows in bad) {
                val file = b.copy(nutritionUsual = rows)
                assertTrue(rows.first().entry.take(40), BackupValidator.validate(file).any { "remembered food" in it })
                assertTrue(r.repo.restoreBackup(file, marker()).isNotEmpty())
            }
            assertEquals(before, r.dump())
            assertEquals(3, r.repo.usual().entries.size)
            assertEquals(told, estimate(second))
        }
}
