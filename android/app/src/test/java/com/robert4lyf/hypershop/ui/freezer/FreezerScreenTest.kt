package com.robert4lyf.hypershop.ui.freezer

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.Locale

private val TODAY = LocalDate.of(2026, 12, 25)

private val FOOD =
    listOf(
        FrozenRow(1, "Chicken stock", 2, LocalDate.of(2026, 9, 20)),
        FrozenRow(2, "Weeknight chilli", 4, LocalDate.of(2026, 12, 4), fromRecipe = true),
        FrozenRow(3, "Slow-cooked beef ragù with red wine and porcini mushrooms", 1, TODAY, fromRecipe = true),
    )

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FreezerScreenTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private val actions =
        FreezerActions(
            onPut = { name, n, on, from -> events += "put $name $n $on${from?.let { " of ${it.id}" }.orEmpty()}" },
            onPortions = { row, n -> events += "portions ${row.id} $n" },
            onEdit = { row, name, n, on -> events += "edit ${row.id} $name $n $on" },
            onRemove = { events += "remove ${it.id}" },
        )

    private fun show(
        ui: FreezerUi,
        dark: Boolean = false,
    ) = compose.setContent { HyperShopTheme(dark = dark, dynamicColor = false) { FreezerScreen(ui, TODAY, actions) } }

    @Test
    fun oldestFirstWithHowLongAgoAndPortionsAPressAway() {
        show(FreezerUi(loaded = true, food = FOOD))
        compose.onNodeWithText("7 portions, oldest first").assertExists()
        compose.onNodeWithText("Frozen 20 Sep · 3 months ago").assertExists()
        compose.onNodeWithText("Frozen 4 Dec · 3 weeks ago").assertExists()
        compose.onNodeWithText("Frozen today").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("freezer-light.png"))
        compose.onNodeWithTag("portions-2-fewer").performClick()
        // The last one can go too.
        compose.onNodeWithTag("portions-3-fewer").assertIsEnabled().performClick()
        assertEquals(listOf("portions 2 3", "portions 3 0"), events)
    }

    @Test
    fun darkToo() {
        show(FreezerUi(loaded = true, food = FOOD), dark = true)
        compose.onRoot().captureRoboImage(Shots.path("freezer-dark.png"))
    }

    @Test
    fun emptyItSaysHowToFillIt() {
        show(FreezerUi(loaded = true))
        compose.onNodeWithText("Nothing in the freezer yet").assertExists()
    }

    @Test
    fun addingOffersTheSavedRecipesAsYouType() {
        show(FreezerUi(loaded = true, food = FOOD, saved = listOf("Chicken curry", "Red lentil dal", "Weeknight chilli")))
        compose.onNodeWithTag("freezer-add").performClick()
        compose.onNodeWithTag("freezer-save").assertIsNotEnabled()
        compose.onNodeWithTag("freezer-name").performTextInput("lent")
        compose.onNodeWithTag("freezer-day").assertTextContains("Frozen today")
        compose.onNode(isDialog()).captureRoboImage(Shots.path("freezer-add-light.png"))
        compose.onNodeWithText("Red lentil dal").performClick()
        repeat(3) { compose.onNodeWithTag("freezer-portions-more").performClick() }
        compose.onNodeWithTag("freezer-save").performClick()
        assertEquals(listOf("put Red lentil dal 4 $TODAY"), events)
        compose.onNodeWithTag("freezer-form").assertDoesNotExist()
    }

    @Test
    fun aLineIsCorrectedOrRemovedFromItsForm() {
        show(FreezerUi(loaded = true, food = FOOD))
        compose.onNodeWithTag("frozen-1").performClick()
        compose.onNodeWithTag("freezer-name").performTextReplacement("Turkey stock")
        // A day chosen in the picker.
        compose.onNodeWithTag("freezer-day").performClick()
        compose.onNodeWithText("Sunday, September 13, 2026", substring = true).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithTag("freezer-day").assertTextContains("Frozen 13 Sep · 3 months ago")
        compose.onNodeWithTag("freezer-save").performClick()
        // A saved recipe's keeps the recipe's name.
        compose.onNodeWithTag("frozen-2").performClick()
        compose.onNodeWithTag("freezer-name").assertDoesNotExist()
        compose.onNodeWithTag("freezer-remove").performClick()
        assertEquals(listOf("edit 1 Turkey stock 2 2026-09-13", "remove 2"), events)
    }

    @Test
    fun howLongAgoInWords() {
        val was = Locale.getDefault()
        Locale.setDefault(Locale.UK)
        try {
            fun line(daysAgo: Long) = frozenLine(TODAY.minusDays(daysAgo), TODAY)
            assertEquals("Frozen today", line(0))
            // A phone whose clock went back.
            assertEquals("Frozen today", line(-1))
            assertEquals("Frozen yesterday", line(1))
            assertEquals("Frozen 12 Dec · 13 days ago", line(13))
            assertEquals("Frozen 11 Dec · 2 weeks ago", line(14))
            assertEquals("Frozen 24 Oct · 8 weeks ago", line(62))
            assertEquals("Frozen 23 Oct · 2 months ago", line(63))
            assertEquals("Frozen 25 Dec 2025 · 12 months ago", line(365))
            assertEquals("Frozen 25 Dec 2023 · 3 years ago", line(1096))
        } finally {
            Locale.setDefault(was)
        }
    }

    @Test
    fun theFirstNumberOfferedIsWhatIsLikelyLeft() {
        // Eight cooked of a recipe for four: four eaten, four left.
        assertEquals(4, portionsToOffer(8, 4))
        assertEquals(4, portionsToOffer(null, 4))
        assertEquals(4, portionsToOffer(4, 4))
        assertEquals(2, portionsToOffer(2, 4))
        assertEquals(1, portionsToOffer(null, null))
    }
}
