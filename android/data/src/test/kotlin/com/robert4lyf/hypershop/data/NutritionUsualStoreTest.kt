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
import com.robert4lyf.hypershop.core.nutrition.UsualChange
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

    /** As a screen keeps it: all that is said about the recipe, and what was ticked, against what it saw remembered ([seen]). */
    private suspend fun keep(
        key: String,
        edits: NutritionEdits,
        remember: List<UsualEntry>,
        seen: Usual? = null,
    ): NutritionKept {
        val saw = seen ?: r.repo.usual()
        return r.repo.changeNutrition(key) { NutritionWrite(edits, remember.map { UsualChange(it, saw.under(it.key)) }) }
    }

    /** Remembered in place of whatever is remembered for the same thing now. */
    private suspend fun remember(e: UsualEntry): Boolean = r.repo.rememberUsual(e, r.repo.usual().under(e.key))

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
            assertEquals(NutritionKept.KEPT, keep(first, NutritionEdits(lines = listOf(local)), listOf(egg)))
            assertEquals(Usual(listOf(egg)), r.repo.usual())
            assertEquals(Usual(listOf(egg)), r.repo.observeUsual().first())
            // The other recipe, saved before any of this and never opened since, is worked out with it.
            val told = estimate(second)
            assertEquals(Exact.of(116), grams(told, 0))
            assertTrue(Caveat.USUAL_WEIGHT in (told.lines[0].outcome as Outcome.Counted).caveats)
            assertTrue(told.toReview.isEmpty())
            // This recipe keeps its own figure, said to be a correction of this recipe.
            assertEquals(setOf(Caveat.CORRECTED), (estimate(first).lines[0].outcome as Outcome.Counted).caveats)
            assertTrue(remember(breast))
            assertTrue(remember(milk))
            assertEquals(emptyList<Int>(), estimate(first).toReview.map { it.index })
            assertEquals(3, r.repo.usual().entries.size)
            // Not a line of a recipe, not a row of the list, not a rev, not the week's plan.
            assertEquals(before, r.dump())
            assertEquals(rev, r.db.dao().meta()!!.listRev)
            assertEquals(itemRevs, r.repo.snapshot().items.values.map { it.id to it.rev })
            // Said again for the same thing: in its place, not beside it.
            assertTrue(remember(egg.copy(grams = "60")))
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
            for (remember in bad) assertEquals("$remember", NutritionKept.REFUSED, keep(key, edits, remember))
            assertNull(r.repo.recipeNote(key)?.nutrition)
            assertTrue(r.repo.usual().isEmpty)
            // A correction that can't be one takes what was ticked with it down too.
            assertEquals(NutritionKept.REFUSED, keep(key, NutritionEdits(lines = listOf(local.copy(grams = "-1"))), listOf(egg)))
            assertEquals(NutritionKept.REFUSED, keep("https://example.com/not-saved", edits, listOf(egg)))
            assertTrue(r.repo.usual().isEmpty)
            for (e in listOf(
                egg.copy(grams = "5001"),
                egg.copy(region = "uk"),
                egg.copy(state = "WITH_WASTE"),
            )) assertFalse(r.repo.rememberUsual(e, null))
            assertEquals(0, r.db.dao().countNutritionUsual())
        }

    @Test
    fun changedAndForgottenOnlyAsTheScreenShowedItAndAResetLeavesEachRecipesOwnCorrections() =
        runBlocking {
            val first = r.save("Cake", *cake)
            val second = r.save("Omelette", *omelette)
            val (egg, breast, milk) = entries(first)
            val local = estimate(first).lines[2].key.let { LineEdit(it.hash, it.nth, it.of, grams = "410") }
            assertEquals(NutritionKept.KEPT, keep(first, NutritionEdits(lines = listOf(local)), listOf(egg, breast, milk)))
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
            assertTrue(remember(egg.copy(grams = "55")))
            r.repo.restoreUsual(listOf(now))
            assertEquals(Exact.of(110), grams(estimate(second), 0))
            // Reset: everything goes by the table again, and what was said about the cake itself is exactly as it was.
            val were = r.repo.forgetAllUsual(r.repo.usual().entries)!!
            assertEquals(3, were.size)
            assertTrue(r.repo.usual().isEmpty)
            assertEquals(kept, r.repo.recipeNote(first)!!.nutrition)
            val after = estimate(first)
            assertEquals(Exact.of(410), grams(after, 2))
            assertEquals(listOf(0, 3), after.toReview.map { it.index })
            assertEquals(emptyList<UsualEntry>(), r.repo.forgetAllUsual(emptyList()))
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
                        0 -> remember(egg)
                        1 -> remember(breast)
                        2 -> remember(milk)
                        else -> r.repo.forgetUsual(milk)
                    }
                }
            }.awaitAll()
            val kept = r.repo.usual().entries
            assertTrue(kept.containsAll(listOf(egg, breast)))
            assertEquals(kept.size, kept.map { it.key }.toSet().size)
            assertTrue(kept.size in 2..3)
            r.repo.forgetAllUsual(r.repo.usual().entries)
            // As many as are kept, and not one more; changing one that is there is still allowed.
            for (i in 0 until UsualEntry.MAX_ENTRIES) assertTrue(remember(egg.copy(name = "egg n$i")))
            assertFalse(remember(egg))
            assertEquals(NutritionKept.REFUSED, keep(key, NutritionEdits.NONE, listOf(egg)))
            assertTrue(remember(egg.copy(name = "egg n7", grams = "59")))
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
            assertTrue(remember(egg))
            assertEquals(Exact.of(116), grams(estimate(key), 0))
            // A backup leaves them behind, so that it is one a restore takes.
            val b = r.repo.exportBackup()
            assertEquals(listOf(egg.key), b.nutritionUsual.map { it.key })
            assertEquals(emptyList<String>(), BackupValidator.validate(b))
            // Reset clears them with the rest.
            r.repo.forgetAllUsual(r.repo.usual().entries)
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
                .addMigrations(
                    HyperShopDatabase.MIGRATION_21_22,
                    HyperShopDatabase.MIGRATION_22_23,
                    HyperShopDatabase.MIGRATION_23_24,
                    HyperShopDatabase.MIGRATION_24_25,
                )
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
            for (e in all) assertTrue(remember(e))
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

    /**
     * Review of fb330f6: a change is decided from what is kept at the moment it is written. Another screen's correction
     * made between this one's look and its save is neither lost nor written over, and a save that finds its line already
     * spoken for keeps nothing.
     */
    @Test
    fun aChangeIsDecidedFromWhatIsKeptWhenItIsWrittenSoNeitherOfTwoIsLost() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val looked = r.repo.nutritionSource(key)!!
            val n = estimate(key)

            fun said(
                i: Int,
                grams: String,
            ) = n.lines[i].key.let { LineEdit(it.hash, it.nth, it.of, grams = grams) }
            // Another screen corrects the chicken after this one looked; this one then corrects the eggs.
            assertEquals(NutritionKept.KEPT, r.repo.changeNutrition(key) { NutritionWrite(it.edits.with(said(2, "410"))) })
            var seen: NutritionEdits? = null
            assertEquals(
                NutritionKept.KEPT,
                r.repo.changeNutrition(key) {
                    seen = it.edits
                    NutritionWrite(it.edits.with(said(0, "232")))
                },
            )
            // It was given what is kept now, not what it looked at, and both corrections are there.
            assertTrue(looked.edits.isEmpty)
            assertEquals(listOf("410"), seen!!.lines.map { it.grams })
            assertEquals(setOf("232", "410"), r.repo.nutritionSource(key)!!.edits.lines.map { it.grams }.toSet())
            // A save that finds something else said about its line since it looked answers "not what I saw": nothing moves.
            val before = r.repo.recipeNote(key)!!.nutrition
            val stale =
                r.repo.changeNutrition(key) { now ->
                    if (now.edits.lines.firstOrNull { it.key == said(0, "").key } != null) {
                        null
                    } else {
                        NutritionWrite(
                            now.edits.with(said(0, "250")),
                        )
                    }
                }
            assertEquals(NutritionKept.STALE, stale)
            assertEquals(before, r.repo.recipeNote(key)!!.nutrition)
            // Many at once, each on its own line of a long recipe: every one is kept.
            val long = r.save("Stew", *Array(12) { "${100 + it}g carrots" })
            val stew = estimate(long)
            List(12) { i ->
                async {
                    val e = stew.lines[i].key.let { LineEdit(it.hash, it.nth, it.of, grams = "${i + 1}") }
                    r.repo.changeNutrition(long) { NutritionWrite(it.edits.with(e)) }
                }
            }.awaitAll()
            assertEquals((1..12).map { "$it" }.toSet(), r.repo.nutritionSource(long)!!.edits.lines.map { it.grams }.toSet())
        }

    /**
     * Review of fb330f6: what is ticked is kept only against what the screen saw remembered for the same thing, "nothing"
     * included. Anything else, and neither it nor the correction it came with is written: what another screen
     * remembered meanwhile is never written over unseen.
     */
    @Test
    fun whatIsTickedIsKeptOnlyAgainstWhatTheScreenSawRememberedAndElseNeitherIsKept() =
        runBlocking {
            val key = r.save("Cake", *cake)
            val (egg, breast, _) = entries(key)
            val local = estimate(key).lines[0].key.let { LineEdit(it.hash, it.nth, it.of, grams = "232") }
            val edits = NutritionEdits(lines = listOf(local))
            val sawNothing = r.repo.usual()
            // The screen saw nothing remembered for an egg; another remembers 61 g before it saves.
            assertTrue(r.repo.rememberUsual(egg.copy(grams = "61"), null))
            assertEquals(NutritionKept.STALE, keep(key, edits, listOf(egg), seen = sawNothing))
            assertNull(r.repo.recipeNote(key)?.nutrition)
            assertEquals(listOf("61"), r.repo.usual().entries.map { it.grams })
            // It saw 58, and 61 is kept: the same.
            assertEquals(NutritionKept.STALE, keep(key, edits, listOf(egg.copy(grams = "60")), seen = Usual(listOf(egg))))
            assertFalse(r.repo.rememberUsual(egg.copy(grams = "60"), egg))
            assertFalse(r.repo.rememberUsual(egg.copy(grams = "60"), null))
            // Two ticked, one of them behind: neither is kept, nor the correction.
            assertEquals(NutritionKept.STALE, keep(key, edits, listOf(breast, egg), seen = sawNothing))
            assertNull(r.repo.recipeNote(key)?.nutrition)
            assertEquals(listOf("61"), r.repo.usual().entries.map { it.grams })
            // It saw 61, and 61 is kept: 58 in its place, with the correction.
            val saw61 = r.repo.usual()
            assertEquals(NutritionKept.KEPT, keep(key, edits, listOf(egg, breast), seen = saw61))
            assertEquals(Usual(listOf(egg, breast).sortedBy { it.key }), r.repo.usual())
            assertEquals(edits, r.repo.nutritionSource(key)!!.edits)
            // It saw 58, and that was forgotten meanwhile: not put back by a save that expected to replace it.
            val saw58 = r.repo.usual()
            assertTrue(r.repo.forgetUsual(egg))
            assertEquals(NutritionKept.STALE, keep(key, NutritionEdits.NONE, listOf(egg.copy(grams = "59")), seen = saw58))
            assertEquals(listOf(breast), r.repo.usual().entries)
            assertEquals(edits, r.repo.nutritionSource(key)!!.edits)
            // "Forget all" from a list that is behind forgets nothing; from the list as it is, everything.
            assertNull(r.repo.forgetAllUsual(saw58.entries))
            assertNull(r.repo.forgetAllUsual(emptyList()))
            assertNull(r.repo.forgetAllUsual(listOf(breast.copy(grams = "151"))))
            assertEquals(listOf(breast), r.repo.usual().entries)
            assertEquals(listOf(breast), r.repo.forgetAllUsual(listOf(breast)))
            assertTrue(r.repo.usual().isEmpty)
        }
}
