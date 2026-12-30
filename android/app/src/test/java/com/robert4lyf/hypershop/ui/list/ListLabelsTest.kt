package com.robert4lyf.hypershop.ui.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Rows in an aisle that isn't their category's own, and a row swiped away and put back. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ListLabelsTest {
    @get:Rule val compose = createComposeRule()

    private val none = ListActions({}, {}, {})

    private fun row(
        id: Long,
        name: String,
        group: String?,
    ) = ListRow(id, name, name, null, TickState.OPEN, AisleCode.PASTA_RICE_GRAINS, group)

    @Test
    fun itemsMovedToAnotherAisleKeepTheirCategoriesTogether() {
        // From the review: this list closed the app at every open, "Key group-PASTA_RICE_GRAINS-Beans & pulses was already used".
        val c = TestContainer.create()
        c.add("chickpeas", "chopped tomatoes", "kidney beans", "spaghetti", "basmati rice", "red lentils")
        runBlocking {
            for (i in c.repository.snapshot().liveItems) c.repository.moveAisle(i.id, AisleCode.PASTA_RICE_GRAINS, always = false)
        }
        val vm = ListViewModel(c)
        CoroutineScope(Dispatchers.Main).launch { vm.ui.collect {} }
        val ui = await(vm.ui) { u -> u.aisles.singleOrNull()?.second?.size == 6 }
        val groups = ui.aisles.single().second.map { it.group }
        assertEquals("$groups", groups.distinct().size, groups.zipWithNext().count { (a, b) -> a != b } + 1)
        assertTrue("$groups", groups.distinct().size > 2)
        compose.setContent { HyperShopTheme(dynamicColor = false) { ListScreen(ui, none) } }
        for (g in groups.distinct()) compose.onAllNodesWithText(g ?: "Other").assertCountEquals(1)
    }

    @Test
    fun aLabelThatComesTwiceIsTwoLabels() {
        // However the rows come to be in this order (a category of yours called "Other", say), the list opens.
        val rows =
            listOf(
                row(1, "a", "Other"),
                row(2, "b", null),
                row(3, "c", "Rice"),
                row(4, "d", "Pasta"),
                row(5, "e", "Rice"),
                row(6, "f", "Pasta"),
            )
        val ui = ListUi(aisles = listOf(AisleCode.PASTA_RICE_GRAINS to rows), loaded = true)
        compose.setContent { HyperShopTheme(dynamicColor = false) { ListScreen(ui, none) } }
        compose.onAllNodesWithText("Rice").assertCountEquals(2)
        compose.onAllNodesWithText("Other").assertCountEquals(2)
    }

    @Test
    fun whatIsSetAsideIsNeitherBoughtNorToBuy() {
        assertEquals("Nothing left to buy", listCount(0, 0))
        assertEquals("All bought", listCount(0, 3))
        val aside = row(1, "milk", null).copy(unavailable = true)
        assertEquals("1 set aside", cardCount(listOf(aside)))
        assertEquals("1 to buy", cardCount(listOf(aside, row(2, "eggs", null))))
        assertEquals("Bought ✓", cardCount(listOf(row(2, "eggs", null).copy(state = TickState.DONE))))
    }

    @Test
    fun aRowSwipedAwayAndPutBackLateIsThereToSee() {
        val rows = listOf(row(1, "milk", null), row(2, "eggs", null))
        var shown by mutableStateOf(rows)
        var removed = 0
        val actions = none.copy(onRemove = { removed++ })
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                ListScreen(ListUi(aisles = listOf(AisleCode.PASTA_RICE_GRAINS to shown), loaded = true), actions)
            }
        }
        val at = compose.onNodeWithTag("item-1").getUnclippedBoundsInRoot().left
        compose.onNodeWithTag("swipe-1").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(-width / 10f, 0f)) }
            up()
        }
        // The list is slow to drop it: the swipe has long run out by then.
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals("asked for once", 1, removed)
        shown = rows.drop(1)
        compose.waitForIdle()
        // Undo: the same row, under its own id.
        shown = rows
        compose.waitForIdle()
        val back = compose.onNodeWithTag("item-1").getUnclippedBoundsInRoot().left
        assertTrue("$back, was $at", back - at in (-1).dp..1.dp)
    }

    @Test
    fun movingAnItemLeavesItsCategoryAlone() {
        val c = TestContainer.create()
        c.add("basil")
        val vm = ListViewModel(c)
        CoroutineScope(Dispatchers.Main).launch { vm.ui.collect {} }
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val id = runBlocking { c.repository.snapshot() }.liveItems.single().id
        vm.openItem(id)
        val sheet = await(vm.sheet) { it != null }!!
        assertEquals("Herbs", sheet.group)
        vm.saveItem(id, ItemChanges(aisle = AisleCode.FROZEN, alwaysAisle = true))
        awaitTrue { got.isNotEmpty() }
        assertEquals("Herbs", c.catalog.byId.getValue("basil").group)
        assertTrue(runBlocking { c.repository.pendingLibraryEdits() }.isEmpty())
    }
}
