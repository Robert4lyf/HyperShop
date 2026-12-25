package com.robert4lyf.hypershop.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Collections of saved recipes: made, changed, deleted and brought back, tidied, migrated and backed up. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CollectionsTest {
    @get:Rule val r = DbRule()

    @get:Rule
    val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HyperShopDatabase::class.java)

    private suspend fun all() = r.repo.observeCollections().first()

    private fun marker() =
        EpochMarker(File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "m-${System.nanoTime()}"))

    @Test
    fun aCollectionIsMadeChangedAndListedAToZ() =
        runBlocking {
            val summer = r.repo.saveCollection(null, "  Summer ", null, mapOf("r:1" to true))!!
            val batch = r.repo.saveCollection(null, "batch cooking", " chicken, beans ", emptyMap())!!
            assertEquals(listOf("batch cooking", "Summer"), all().map { it.name })
            assertEquals("chicken, beans", all().first { it.id == batch }.ingredients)
            // Changed: its choices are replaced, and it is the same collection.
            assertEquals(summer, r.repo.saveCollection(summer, "Summer food", "tomato", mapOf("r:2" to true, "r:3" to false)))
            assertEquals(RecipeCollection(summer, "Summer food", "tomato", mapOf("r:2" to true, "r:3" to false)), all().last())
            r.repo.setInCollection(summer, "r:3", true)
            r.repo.setInCollection(summer, "r:2", null)
            assertEquals(mapOf("r:3" to true), all().last().chosen)
        }

    @Test
    fun aBlankOrTakenNameIsRefusedAndSoIsADeletedCollection() =
        runBlocking {
            val id = r.repo.saveCollection(null, "Summer", null, emptyMap())!!
            assertNull(r.repo.saveCollection(null, "  ", null, emptyMap()))
            assertNull(r.repo.saveCollection(null, "SUMMER", null, emptyMap()))
            // Its own name, in other capitals, is its own.
            assertNotNull(r.repo.saveCollection(id, "SUMMER", null, emptyMap()))
            r.repo.deleteCollection(id)
            assertNull(r.repo.saveCollection(id, "Summer", null, mapOf("r:1" to true)))
            r.repo.setInCollection(id, "r:1", true)
            assertEquals(emptyList<RecipeCollection>(), all())
        }

    @Test
    fun deletingACollectionKeepsItsRecipesAndUndoBringsItBack() =
        runBlocking {
            val key = r.save("Chilli", "2 onions")
            val id = r.repo.saveCollection(null, "Batch cooking", "beans", mapOf(key to true))!!
            val was = all().single()
            r.repo.deleteCollection(id)
            assertEquals(emptyList<RecipeCollection>(), all())
            assertEquals(emptyList<CollectionRecipeEntity>(), r.db.dao().collectionRecipes())
            assertTrue(r.repo.observeLibrary().first().any { it.key == key })
            assertTrue(r.repo.restoreCollection(was))
            assertEquals(listOf(was), all())
            // Its name given to another meanwhile: the new one stands.
            r.repo.deleteCollection(id)
            r.repo.saveCollection(null, "batch cooking", null, emptyMap())
            assertFalse(r.repo.restoreCollection(was))
            assertEquals(1, all().size)
        }

    @Test
    fun aDeletedRecipeKeepsItsPlaceForUndoAndGoesWithItsLastCopy() =
        runBlocking {
            val key = r.save("Soup", "1 carrot")
            r.repo.saveCollection(null, "Winter", null, mapOf(key to true, "https://example.com/gone" to true))
            r.repo.removeFromLibrary(key)
            r.repo.retireOrphanNotes(r.now)
            // Its copy is still there for Undo; the other names nothing.
            assertEquals(setOf(key), all().single().chosen.keys)
            r.db.openHelper.writableDatabase.execSQL("DELETE FROM Recipe")
            r.repo.retireOrphanNotes(r.now)
            assertEquals(emptySet<String>(), all().single().chosen.keys)
        }

    @Test
    fun collectionsTravelInABackupAndABadOneIsRefused() =
        runBlocking {
            val key = r.save("Dal", "200 g red lentils")
            r.repo.saveCollection(null, "Batch cooking", "lentils", mapOf(key to false))
            val was = all()
            val b = r.repo.exportBackup()
            for (bad in listOf(
                b.copy(collections = b.collections + b.collections),
                b.copy(collections = b.collections + RecipeCollectionEntity(99, "batch COOKING")),
                b.copy(collections = b.collections.map { it.copy(name = " ") }),
                b.copy(collections = b.collections.map { it.copy(ingredients = "x".repeat(301)) }),
                b.copy(collectionRecipes = b.collectionRecipes + b.collectionRecipes),
                b.copy(collectionRecipes = b.collectionRecipes.map { it.copy(collectionId = 99) }),
                b.copy(collectionRecipes = b.collectionRecipes.map { it.copy(libraryKey = "") }),
            )) {
                assertTrue(BackupValidator.validate(bad).isNotEmpty())
            }
            val other = DbRule().also { it.open() }
            other.repo.saveCollection(null, "Theirs", null, emptyMap())
            assertEquals(emptyList<String>(), other.repo.restoreBackup(b, marker()))
            assertEquals(was, other.repo.observeCollections().first())
            // A file from before collections: restores, and has none.
            assertEquals(
                emptyList<String>(),
                other.repo.restoreBackup(b.copy(collections = emptyList(), collectionRecipes = emptyList()), marker()),
            )
            assertEquals(emptyList<RecipeCollection>(), other.repo.observeCollections().first())
            other.close()
        }

    @Test
    fun v18AddsThemAndKeepsTheNotes() {
        helper.createDatabase("collections.db", 17).apply {
            execSQL("INSERT INTO RecipeNote (libraryKey, rating, updatedAt, timesCooked) VALUES ('r:1', 4, 5, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("collections.db", 18, true, HyperShopDatabase.MIGRATION_17_18)
        db.execSQL("INSERT INTO RecipeCollection (name) VALUES ('Summer')")
        db.execSQL("INSERT INTO CollectionRecipe VALUES (1, 'r:1', 1)")
        val c = db.query("SELECT rating FROM RecipeNote WHERE libraryKey = 'r:1'")
        assertTrue(c.moveToFirst())
        assertEquals(4, c.getInt(0))
        c.close()
        db.close()
    }
}
