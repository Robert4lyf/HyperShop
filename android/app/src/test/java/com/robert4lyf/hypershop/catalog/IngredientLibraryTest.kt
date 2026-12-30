package com.robert4lyf.hypershop.catalog

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.Rational
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IngredientLibraryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base = CatalogLoader.default

    private fun library(): Pair<IngredientLibrary, com.robert4lyf.hypershop.core.catalog.Catalog> {
        val catalog = base.copy()
        return IngredientLibrary(tmp.root.resolve("library/edits.json"), catalog) to catalog
    }

    @Test
    fun aSynonymIsLookedUpAndSurvivesARestart() =
        runBlocking {
            val (lib, catalog) = library()
            val onion = EntryEdit.of(catalog.byId.getValue("spring_onion"))
            assertTrue(lib.save(onion.copy(synonyms = onion.synonyms + "green shallot")) is SaveResult.Saved)
            assertEquals("spring_onion", catalog.lookup("green shallots")?.id ?: catalog.lookup("green shallot")?.id)
            assertNotEquals(base.version, catalog.version)
            // The bundled catalogue is untouched.
            assertNull(base.lookup("green shallot"))
            val (_, again) = library()
            assertEquals("spring_onion", again.lookup("green shallot")?.id)
            assertEquals(catalog.version, again.version)
        }

    @Test
    fun aNameAnotherIngredientUsesIsRefused() =
        runBlocking {
            val (lib, catalog) = library()
            val r = lib.save(EntryEdit("", "My leek", "My leeks", listOf("onion"), "PRODUCE"))
            assertTrue(r is SaveResult.Taken)
            assertNull(catalog.lookup("my leek"))
            assertEquals(SaveResult.NoName, lib.save(EntryEdit("", " ", "", emptyList(), "PRODUCE")))
        }

    @Test
    fun addThenDeleteAndEditThenReset() =
        runBlocking {
            val (lib, catalog) = library()
            val added = lib.save(EntryEdit("", "Zorbleberry", "Zorbleberries", emptyList(), "PRODUCE")) as SaveResult.Saved
            assertEquals("user_zorbleberry", added.id)
            assertEquals("user_zorbleberry", catalog.lookup("zorbleberries")?.id)
            lib.reset(added.id)
            assertNull(catalog.lookup("zorbleberry"))
            val milk = EntryEdit.of(catalog.byId.getValue("milk"))
            lib.save(milk.copy(aisle = "CHILLED"))
            assertEquals("CHILLED", catalog.byId.getValue("milk").aisle.name)
            lib.reset("milk")
            assertEquals(base.byId.getValue("milk"), catalog.byId.getValue("milk"))
            assertEquals(base.version, catalog.version)
        }

    @Test
    fun anEditKeepsWhatOneWeighs() =
        runBlocking {
            val (lib, catalog) = library()
            lib.save(EntryEdit.of(catalog.byId.getValue("onion")).copy(group = "Salad"))
            assertEquals(base.byId.getValue("onion").gramsEach, catalog.byId.getValue("onion").gramsEach)
            // Passata moved to another aisle before the catalogue knew what a cup of it weighs: the catalogue's is used.
            val passata = EntryEdit.of(catalog.byId.getValue("passata"))
            lib.replaceAll(listOf(passata.copy(group = "Mine", gramsPerCup = null)))
            assertEquals(base.byId.getValue("passata").gramsPerCup, catalog.byId.getValue("passata").gramsPerCup)
            lib.save(passata.copy(group = "Mine", gramsPerCup = 260.0))
            assertEquals(260.0, catalog.byId.getValue("passata").gramsPerCup!!.toDouble(), 0.0)
            // Cleared on the form, it stays cleared (bug hunt, December); given again, it is back.
            lib.save(EntryEdit.of(catalog.byId.getValue("passata")).copy(gramsPerCup = null))
            assertEquals(null, catalog.byId.getValue("passata").gramsPerCup)
            lib.save(EntryEdit.of(catalog.byId.getValue("passata")).copy(aisle = "OTHER"))
            assertEquals(null, catalog.byId.getValue("passata").gramsPerCup)
            // Where one is the pack, it is the pack you say: a tofu of 450 g and 150 g more are two (bug hunt, December).
            lib.save(EntryEdit.of(catalog.byId.getValue("tofu")).copy(packNote = "1 × 450 g pack"))
            assertEquals(450.0, catalog.byId.getValue("tofu").gramsEach!!.toDouble(), 0.0)
        }

    /**
     * [hunt-23] "Grams per cup: 0.0004" passed as more than nothing and was kept as nothing, and a row with cups and
     * grams to add up then divided by it: the list crashed every time it was drawn. It is no weight at all, wherever
     * it comes from: an edit from before it was refused, or a backup's.
     */
    @Test
    fun aCupWeightTooSmallToBeOneIsNone() =
        runBlocking {
            val flour = EntryEdit.of(base.byId.getValue("flour"))
            assertNull(flour.copy(id = "user_dust", gramsPerCup = 0.0004).toEntry().gramsPerCup)
            assertNull(flour.copy(id = "user_dust", gramsPerCup = 0.0).toEntry().gramsPerCup)
            assertEquals(Rational.of(1, 1000), flour.copy(gramsPerCup = 0.001).toEntry().gramsPerCup)
            // An edit an older version kept: read as none given, so the catalogue's own weight stands.
            assertEquals(listOf(flour.copy(gramsPerCup = null)), IngredientLibrary.mended(listOf(flour.copy(gramsPerCup = 0.0004)), base))
            val (lib, catalog) = library()
            lib.replaceAll(listOf(flour.copy(gramsPerCup = 0.0004)))
            assertEquals(base.byId.getValue("flour").gramsPerCup, catalog.byId.getValue("flour").gramsPerCup)
            assertTrue(catalog.entries.none { it.gramsPerCup != null && it.gramsPerCup!! <= Rational.ZERO })
        }

    @Test
    fun aWordTheCatalogueHasSinceGivenItsOwnEntryLeavesAnOlderEdit() {
        // An edit made while "chipotle paste" was another word for chipotle in adobo.
        val chipotle = EntryEdit.of(base.byId.getValue("chipotle"))
        val old = chipotle.copy(synonyms = chipotle.synonyms + "chipotle paste", group = "Mine")
        assertEquals(listOf(chipotle.copy(group = "Mine")), IngredientLibrary.withoutSplitNames(listOf(old), base))
        // A word of yours, or one whose ingredient you edited too, stays.
        val mine = chipotle.copy(synonyms = listOf("smoky stuff", "chipotle paste"))
        val paste = EntryEdit.of(base.byId.getValue("chipotle_paste")).copy(name = "paste", plural = "paste")
        assertEquals(listOf(mine, paste), IngredientLibrary.withoutSplitNames(listOf(mine, paste), base))
    }

    /** Three "Always" swaps could make one before that was caught: the phone that has it must still be able to back up. */
    @Test
    fun aRingOfReplacementsFromAnOlderVersionIsBroken() =
        runBlocking {
            val (lib, catalog) = library()

            fun to(
                id: String,
                other: String,
            ) = EntryEdit.of(catalog.byId.getValue(id)).copy(replaceWith = other)
            lib.replaceAll(listOf(to("onion", "shallot"), to("shallot", "red_onion"), to("red_onion", "onion"), to("leek", "onion")))
            val (again, catalogAgain) = library()
            for (id in again.edits.value.keys) {
                val way = generateSequence(id) { catalogAgain.byId[it]?.replaceWith }.take(9).toList()
                assertTrue("$way", way.size < 9)
            }
            // What led into the ring still does what it said, and only one link of it is gone.
            assertEquals("onion", catalogAgain.byId.getValue("leek").replaceWith)
            assertEquals(1, listOf("onion", "shallot", "red_onion").count { catalogAgain.byId.getValue(it).replaceWith == null })
        }

    /** The bottle of lemon juice is no longer in the catalogue: edits from before it went mean lemons, and can be backed up. */
    @Test
    fun editsThatNameAnIngredientSinceRetired() =
        runBlocking {
            val (lib, catalog) = library()
            val lemon = EntryEdit.of(base.byId.getValue("lemon"))
            val orange =
                EntryEdit.of(
                    base.byId.getValue("lime"),
                ).copy(id = "orange", name = "orange", plural = "oranges", synonyms = emptyList())
            val before =
                listOf(
                    orange.copy(id = "lemon_juice", name = "lemon juice", plural = "lemon juice", synonyms = listOf("bottled lemon juice")),
                    lemon.copy(synonyms = listOf("lemon zest"), swaps = listOf("lemon_juice", "lime_juice"), replaceWith = "lemon_juice"),
                    orange.copy(replaceWith = "lemon_juice", swaps = listOf("lemon_juice", "lemon")),
                )
            lib.replaceAll(before)
            val (again, now) = library()
            for (c in listOf("mended" to IngredientLibrary.mended(before), "read" to again.edits.value.values.toList())) {
                val byId = c.second.associateBy { it.id }
                assertEquals(c.first, setOf("lemon", "orange"), byId.keys)
                assertEquals(c.first, listOf("lime") to null, byId.getValue("lemon").let { it.swaps to it.replaceWith })
                assertEquals(c.first, listOf("lemon") to "lemon", byId.getValue("orange").let { it.swaps to it.replaceWith })
            }
            assertEquals("lemon", now.lookup("lemon juice")?.id)
            assertEquals("lemon", now.lookup("bottled lemon juice")?.id)
            assertTrue(catalog.lookup("lemon zest") != null)
        }
}
