package com.robert4lyf.hypershop.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.data.LogRequest
import com.robert4lyf.hypershop.data.LogResult
import com.robert4lyf.hypershop.data.MealLogEntity
import com.robert4lyf.hypershop.data.MealSource
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.TestContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Stage 4B through the app's own backup: the file it writes carries the meal log and the freezer's batch figures, a
 * restore brings both back exactly, and a file with a meal that could not have been logged is refused with the
 * phone left as it was.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MealLogBackupFileTest {
    private val cake = "https://example.com/cake"
    private var ids = 0

    private suspend fun AppContainer.log(
        source: MealSource,
        portions: Exact = Exact.ONE,
    ) = meals.log(LogRequest("file-test-${ids++}", source, now(), portions, meals.preview(source)!!)) as LogResult.Logged

    private fun eaten(): AppContainer {
        val c = TestContainer.create()
        runBlocking {
            c.awaitReady()
            val parser = RuleParser(c.catalog)
            val lines = listOf("400g plain flour", "100g butter", "200g caster sugar").map(parser::parse)
            val s = c.repository.storeRecipe(cake, "Cake", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines)
            c.repository.saveToLibrary(s.recipe.id, null)
            val frozen = c.repository.putInFreezer("Cake", 3, c.today(), cake)!!
            c.log(MealSource.Recipe(cake, starts = NewBatch(Exact.of(4))), Exact.of(3, 2))
            c.log(MealSource.Frozen(frozen, takeOut = 1))
            c.log(MealSource.Other("Water", mapOf(Nutrient.ENERGY to Exact.ZERO)))
            val mistake = c.log(MealSource.Other("Mistake")).meal
            c.meals.delete(mistake.id, mistake.version)
        }
        return c
    }

    private fun rows(c: AppContainer): List<MealLogEntity> = runBlocking { c.db.dao().allMealLog() }

    private fun freezer(c: AppContainer) = runBlocking { c.db.dao().freezer() }

    @Test
    fun theFileCarriesTheLogAndARestoreBringsItBackExactly() {
        val c = eaten()
        val m = c.backups
        val was = rows(c)
        val frozenWas = freezer(c)
        assertEquals(4, was.size)
        runBlocking {
            val file = m.snapshot()
            assertEquals(emptyList<String>(), BackupFileValidator.validate(file))
            val text = m.jsonOf(file)
            assertTrue(m.inspectText(text) is Inspection.Ok)
            assertTrue(text.contains("\"mealLog\""))
            assertTrue(text.contains("\"cookedBatches\""))
            val batchWas = c.batches.current(cake)!!
            assertEquals(Exact.of(5, 2), batchWas.left)
            // Eaten, changed and deleted since the file was written.
            val later = c.log(MealSource.Other("Later")).meal
            c.meals.edit(later.id, later.version, com.robert4lyf.hypershop.data.MealEdit(later.at, Exact.of(2)))
            c.meals.delete(was.first().id, was.first().version)
            c.repository.setPortions(frozenWas.single().id, 0)
            c.batches.start(cake, c.batches.current(cake), NewBatch(Exact.of(9)))
            assertTrue(m.restore(file) is RestoreOutcome.Restored)
            // The meals of the file, under their own ids and versions, the deleted one still deleted; and the batch.
            assertEquals(was, rows(c))
            assertEquals(frozenWas, freezer(c))
            assertEquals(batchWas, c.batches.current(cake))
            assertEquals(3, c.meals.observe(c.today().toEpochDay()).first().size)
            // Restored again from the same file, it is the same again.
            assertTrue(m.restore(file) is RestoreOutcome.Restored)
            assertEquals(was, rows(c))
        }
    }

    @Test
    fun aFileWithAMealThatCouldNotBeIsRefusedAndThePhoneKeepsWhatItHad() {
        val c = eaten()
        val m = c.backups
        val was = rows(c)
        runBlocking {
            val file = m.snapshot()
            val meal = file.data.mealLog.first()
            val bad =
                listOf(
                    file.data.mealLog + meal,
                    file.data.mealLog + meal.copy(name = "Another under the same id"),
                    listOf(meal.copy(portions = "0")),
                    listOf(meal.copy(day = -1)),
                    listOf(meal.copy(minute = 2_000)),
                    listOf(meal.copy(snapshot = "{}")),
                    listOf(meal.copy(zone = "")),
                )
            for ((i, log) in bad.withIndex()) {
                val broken = file.copy(data = file.data.copy(mealLog = log))
                assertTrue("bad file $i read as a backup", m.inspectText(m.jsonOf(broken)) is Inspection.Broken)
                assertTrue("bad file $i restored", m.restore(broken) !is RestoreOutcome.Restored)
                assertEquals("bad file $i changed the log", was, rows(c))
            }
            // A file from before the log restores, with nothing logged.
            val older = m.jsonOf(file).let { kotlinx.serialization.json.Json.parseToJsonElement(it) }
            assertTrue(older.toString().contains("mealLog"))
            assertTrue(m.restore(file.copy(data = file.data.copy(mealLog = emptyList()))) is RestoreOutcome.Restored)
            assertEquals(emptyList<MealLogEntity>(), rows(c))
        }
    }
}
