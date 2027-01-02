package com.robert4lyf.hypershop.ui.meals

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.DayLog
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.LoggedFigure
import com.robert4lyf.hypershop.core.nutrition.LoggedPortions
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.NoFigures
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.PortionsFrom
import com.robert4lyf.hypershop.data.FrozenFood
import com.robert4lyf.hypershop.data.LogRequest
import com.robert4lyf.hypershop.data.LoggedMeal
import com.robert4lyf.hypershop.data.MealEdit
import com.robert4lyf.hypershop.data.MealPreview
import com.robert4lyf.hypershop.data.MealSource
import com.robert4lyf.hypershop.data.UndoResult
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val TODAY = LocalDate.of(2027, 1, 14)
private val LONDON = ZoneId.of("Europe/London")

private fun at(
    hour: Int,
    minute: Int,
    day: LocalDate = TODAY,
) = EatenAt.of(day, LocalTime.of(hour, minute), LONDON)

/** A portion's figures, made up: energy, protein, carbohydrate, fat, fibre; null for one nobody has. */
private fun portion(
    vararg amounts: String?,
    coverage: Coverage = Coverage.COMPLETE,
    source: FigureSource = FigureSource.RECIPE,
) = MealSnapshot(
    source = source,
    figures = Nutrient.entries.mapIndexed { i, n -> n to (amounts[i]?.let { LoggedFigure(it, coverage) } ?: LoggedFigure()) }.toMap(),
    recipe = "recipe",
    reference = "table",
    portionsMade = "4",
    portionsFrom = PortionsFrom.RECIPE,
)

// In Nutrient's own order: energy, protein, fat, carbohydrate, fibre.
private val CHILLI_PORTION = portion("476", "37", "14.5", "40", "9")
private val CHILLI = LoggedMeal("meal-0001", MealKind.RECIPE, "Weeknight chilli", at(12, 30), Exact.of(3, 2), CHILLI_PORTION, "k1", 1)
private val DAL =
    LoggedMeal(
        "meal-0002",
        MealKind.FROZEN,
        "Red lentil dal",
        at(19, 0),
        Exact.ONE,
        portion("310", "18", "6", "44", null, source = FigureSource.BATCH),
        "k2",
        1,
    )
private val PIE =
    LoggedMeal(
        "meal-0003",
        MealKind.RECIPE,
        "Chicken pie",
        at(13, 0),
        Exact.ONE,
        portion("380", "12", "15", "50", "3", coverage = Coverage.PARTIAL),
        "k3",
        1,
    )
private val FLAPJACK =
    LoggedMeal(
        "meal-0004",
        MealKind.OTHER,
        "Flapjack",
        at(15, 45),
        Exact.ONE,
        MealSnapshot.typed(mapOf(Nutrient.ENERGY to Exact.of(250)), 0),
        null,
        1,
    )

/** Four made and none eaten yet; and six of something nothing is known of. */
private val CHILLI_BATCH = CookedBatch("batch-0001", "k1", 1, Exact.of(4), Exact.ZERO, Exact.of(4), CHILLI_PORTION, 0)
private val STEW =
    CookedBatch("batch-0004", "k4", 1, Exact.of(6), Exact.ZERO, Exact.of(6), MealSnapshot.unknown(NoFigures.NO_PORTIONS), 0)
private val TAKEAWAY = LoggedMeal("meal-0005", MealKind.OTHER, "Takeaway", at(20, 15), Exact.ONE, MealSnapshot.unknown(null), null, 1)
private val WATER =
    LoggedMeal(
        "meal-0006",
        MealKind.OTHER,
        "Water",
        at(9, 0),
        Exact.of(2),
        MealSnapshot.typed(
            Nutrient.entries.associateWith {
                Exact.ZERO
            },
            0,
        ),
        null,
        1,
    )

private fun ui(
    vararg meals: LoggedMeal,
    day: LocalDate = TODAY,
) = MealLogUi(
    loaded = true,
    day = day,
    today = TODAY,
    meals = meals.sortedBy { it.at.minute },
    totals = DayLog.totals(meals.map { LoggedPortions(it.snapshot, it.portions) }),
    week = listOf(MealPick("Weeknight chilli", null, LogTarget.Recipe("k1")), MealPick("Chicken pie", null, LogTarget.Recipe("k3"))),
    frozen = listOf(MealPick("Red lentil dal", "3 portions · Frozen 4 Dec · 5 weeks ago", LogTarget.Frozen(7))),
    saved =
        listOf("Weeknight chilli" to "k1", "Chicken pie" to "k3", "Red lentil dal" to "k2", "Stew" to "k4").map {
                (t, k) ->
            MealPick(t, null, LogTarget.Recipe(k))
        },
)

/** Stage 4B on the screen: the day's log, the picker, the review and a logged meal's page, with the app's own data faked. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class MealLogScreenTest {
    @get:Rule val compose = createComposeRule()

    private val requests = mutableListOf<LogRequest>()
    private val events = mutableListOf<String>()
    private val edits = mutableListOf<Pair<LoggedMeal, MealEdit>>()

    /** What the app would say logging each thing would write. */
    private fun preview(source: MealSource): MealPreview? =
        when (source) {
            is MealSource.Recipe ->
                when (source.libraryKey) {
                    "k1" -> MealPreview(MealKind.RECIPE, "Weeknight chilli", CHILLI_PORTION, "k1", cooked = CHILLI_BATCH)
                    "k4" -> STEW.let { MealPreview(MealKind.RECIPE, "Stew", it.snapshot, "k4", cooked = it) }
                    else -> null
                }
            is MealSource.Frozen -> {
                val food = FrozenFood(source.freezerId, "Red lentil dal", 3, LocalDate.of(2026, 12, 4), "k2")
                when (source.freezerId) {
                    // A batch with its own figures.
                    7L -> MealPreview(MealKind.FROZEN, food.name, DAL.snapshot, "k2", food)
                    // One frozen before figures were kept: not known, unless asked to go by the recipe as it is today.
                    8L -> {
                        val now = portion("300", "17", "6", "42", null)
                        val s = if (source.asRecipeNow) now else MealSnapshot.unknown(NoFigures.OLD_BATCH)
                        MealPreview(MealKind.FROZEN, food.name, s, "k2", food, now)
                    }
                    else -> null
                }
            }
            is MealSource.Other -> null
        }

    /** The clock on the wall of the faked app; a test about another night moves it. */
    private var now = at(13, 5)

    private val meals = MealActions(preview = ::preview, log = { requests += it }, now = { now }, zone = { LONDON })

    private val actions =
        MealLogActions(
            onDay = { events += "day $it" },
            onEdit = { meal, change -> edits += meal to change },
            onDelete = { events += "delete ${it.id}" },
            onChanged = { events += "changed" },
        )

    private fun show(
        ui: MealLogUi,
        dark: Boolean = false,
    ) = compose.setContent { HyperShopTheme(dark = dark, dynamicColor = false) { MealLogScreen(ui, actions, meals) } }

    private fun review(
        target: LogTarget,
        dark: Boolean = false,
    ) = compose.setContent {
        HyperShopTheme(dark = dark, dynamicColor = false) {
            val state = rememberLogMeal()
            androidx.compose.runtime.LaunchedEffect(Unit) { state.open(target) }
            LogMealHost(state, meals)
        }
    }

    private fun figures() = compose.onNodeWithTag("log-figures")

    // ---- the day --------------------------------------------------------------------------

    @Test
    fun aDayIsWhatWasLoggedWithWhatIsShortSaidSo() {
        show(ui(CHILLI, FLAPJACK, DAL))
        compose.onNodeWithText("Today · Thu 14 Jan").assertExists()
        compose.onNodeWithText("Logged · 3 meals").assertExists()
        // 714 + 250 + 310 kcal, every meal with a figure: whole.
        compose.onNodeWithTag("logged-Energy").assertTextContains("1,274 kcal")
        // The flapjack has no protein figure, and nothing has one for the dal's fibre.
        compose.onNodeWithTag("logged-Protein").assertTextContains("74 g, partial")
        compose.onNodeWithTag("logged-Fibre").assertTextContains("14 g, partial")
        compose.onNodeWithTag("logged-short").assertTextEquals(MealLogText.SHORT)
        compose.onNodeWithText("1½ portions · About 714 kcal · 56 g protein").assertExists()
        compose.onNodeWithText("1 portion · 250 kcal · protein not known").assertExists()
        compose.onNodeWithText("From the freezer").assertExists()
        // Never a total, a target or a verdict on the day.
        for (word in listOf("Total", "total", "remaining", "goal", "target", "complete")) {
            compose.onNode(hasText(word, substring = true)).assertDoesNotExist()
        }
        compose.onRoot().captureRoboImage(Shots.path("meal-log-light.png"))
        for (id in listOf(CHILLI.id, FLAPJACK.id, DAL.id)) compose.onNodeWithTag("meal-$id").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun darkToo() {
        show(ui(CHILLI, PIE, TAKEAWAY), dark = true)
        compose.onNodeWithText("1 portion · Partial estimate: 380 kcal · 12 g protein").assertExists()
        compose.onNodeWithText("1 portion · Nutrition not known").assertExists()
        compose.onNodeWithTag("logged-Energy").assertTextContains("1,094 kcal, partial")
        compose.onRoot().captureRoboImage(Shots.path("meal-log-dark.png"))
    }

    @Test
    fun nothingLoggedIsNotNoughtAndNoughtIsNotNothing() {
        show(ui())
        compose.onNodeWithTag("nothing-logged").assertTextEquals("Nothing logged")
        compose.onNodeWithTag("logged").assertDoesNotExist()
        compose.onNode(hasText("kcal", substring = true)).assertDoesNotExist()
        compose.onNode(hasText("0", substring = false)).assertDoesNotExist()
    }

    @Test
    fun aTypedNoughtIsShownAsNoughtAndAMealWithNoFiguresAsNotKnown() {
        show(ui(WATER, TAKEAWAY))
        // Water is known to be nought; the takeaway is not known: together, nought, and short.
        compose.onNodeWithTag("logged-Energy").assertTextContains("0 kcal, partial")
        compose.onNodeWithText("2 portions · 0 kcal · 0 g protein").assertExists()
        compose.onNodeWithTag("logged-short").assertExists()
    }

    @Test
    fun onlyWhatNobodyKnowsIsNotKnownAndOnlyWhatIsKnownHasNoFootnote() {
        show(ui(TAKEAWAY))
        for (n in listOf(
            "Energy",
            "Protein",
            "Carbohydrate",
            "Fat",
            "Fibre",
        )) compose.onNodeWithTag("logged-$n").assertTextContains("Not known")
        compose.onNodeWithText("Logged · 1 meal").assertExists()
    }

    @Test
    fun aDayWhollyKnownSaysSoByHavingNothingToAdd() {
        show(ui(WATER))
        compose.onNodeWithTag("logged-Energy").assertTextContains("0 kcal")
        compose.onNodeWithTag("logged-short").assertDoesNotExist()
        compose.onNode(hasText("partial", substring = true)).assertDoesNotExist()
    }

    @Test
    fun theDayGoesBackAndNeverPastToday() {
        show(ui(CHILLI))
        compose.onNodeWithTag("day-on").assertIsNotEnabled()
        compose.onNodeWithTag("day-back").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("day ${TODAY.minusDays(1)}"), events)
        // Any earlier day from the date itself; a day to come can't be chosen.
        compose.onNodeWithTag("day-pick").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Friday, January 15, 2027", substring = true).assertIsNotEnabled()
        compose.onNodeWithText("Sunday, January 10, 2027", substring = true).performClick()
        compose.onNodeWithText("OK").performClick()
        assertEquals("day 2027-01-10", events.last())
    }

    @Test
    fun anEarlierDaySaysWhichAndCanGoOn() {
        show(ui(CHILLI.copy(at = at(12, 30, TODAY.minusDays(3))), day = TODAY.minusDays(3)))
        compose.onNodeWithText("Mon 11 Jan").assertExists()
        compose.onNodeWithTag("day-on").assertIsEnabled().performClick()
        assertEquals(listOf("day ${TODAY.minusDays(2)}"), events)
    }

    // ---- what to log ----------------------------------------------------------------------

    @Test
    fun thePickerOffersThisWeekTheFreezerSavedRecipesAndSomethingElse() {
        show(ui())
        compose.onNodeWithTag("meals-add").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("This week").assertExists()
        compose.onNodeWithText("In the freezer").assertExists()
        compose.onNodeWithText("3 portions · Frozen 4 Dec · 5 weeks ago").assertExists()
        compose.onNodeWithTag("pick-other").assertHeightIsAtLeast(48.dp)
        compose.onRoot().captureRoboImage(Shots.path("meal-log-picker-light.png"))
        // A saved recipe by name.
        compose.onNodeWithTag("meal-picker").performScrollToNode(hasTestTag("pick-search"))
        compose.onNodeWithTag("pick-search").performTextInput("ste")
        compose.onNodeWithText("This week").assertDoesNotExist()
        compose.onNodeWithTag("pick-saved-0").assertTextContains("Stew").performClick()
        // Picked, its review opens; nothing is logged by picking.
        compose.onNodeWithTag("log-name").assertTextEquals("Stew")
        assertEquals(emptyList<LogRequest>(), requests)
    }

    // ---- the review -----------------------------------------------------------------------

    @Test
    fun theReviewSaysWhatWillBeLoggedAndLogsThatOnce() {
        review(LogTarget.Recipe("k1"))
        compose.onNodeWithTag("log-name").assertTextEquals("Weeknight chilli")
        compose.onNodeWithTag("log-day").assertTextContains("Today")
        compose.onNodeWithTag("log-time").assertTextContains("13:05")
        figures().assertTextEquals("1 portion · About 476 kcal · 37 g protein")
        compose.onNode(isDialog()).captureRoboImage(Shots.path("log-meal-light.png"))
        compose.onNodeWithTag("eaten-1.5").assertHeightIsAtLeast(48.dp).performClick()
        figures().assertTextEquals("1½ portions · About 714 kcal · 56 g protein")
        compose.onNodeWithTag("eaten-0.5").performClick()
        figures().assertTextEquals("½ portion · About 238 kcal · 19 g protein")
        compose.onNodeWithTag("eaten-2").performClick()
        for (tag in listOf("log-day", "log-time", "log-confirm", "log-cancel")) compose.onNodeWithTag(tag).assertHeightIsAtLeast(48.dp)
        // Two taps before the screen has drawn again: the same request twice, never two meals.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("log-confirm").performClick()
        runCatching { compose.onNodeWithTag("log-confirm").performClick() }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("log-meal-form").assertDoesNotExist()
        assertEquals(1, requests.map { it.id }.toSet().size)
        val request = requests.first()
        assertEquals(MealSource.Recipe("k1"), request.source)
        assertEquals(CHILLI_BATCH, request.shown.cooked)
        assertEquals(Exact.of(2), request.portions)
        assertEquals(at(13, 5), request.at)
        assertEquals(CHILLI_PORTION, request.shown.snapshot)
        assertEquals("Weeknight chilli", request.shown.name)
        assertTrue(com.robert4lyf.hypershop.data.MealLog.ID.matches(request.id))
    }

    @Test
    fun anotherNumberOfPortionsIsAnExactFractionOrNothing() {
        review(LogTarget.Recipe("k1"))
        compose.onNodeWithTag("eaten-other").performClick()
        compose.onNodeWithTag("eaten-field").performTextReplacement("3/4")
        figures().assertTextEquals("0.75 portion · About 357 kcal · 28 g protein")
        for (bad in listOf("", "0", "abc", "21", "1/0", "-1", "1,5")) {
            compose.onNodeWithTag("eaten-field").performTextReplacement(bad)
            compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
            figures().assertDoesNotExist()
        }
        compose.onNodeWithTag("eaten-field").performTextReplacement("1 1/3")
        figures().assertTextEquals("1 1/3 portions · About 635 kcal · 49 g protein")
        compose.onNodeWithTag("log-confirm").assertIsEnabled().performClick()
        assertEquals(Exact.of(4, 3), requests.single().portions)
    }

    @Test
    fun aRecipeWithNoPortionsIsOfferedAsNotKnownNotGuessed() {
        review(LogTarget.Recipe("k4"))
        figures().assertTextEquals("1 portion · Nutrition not known: the recipe's portions aren't set")
        compose.onNodeWithTag("log-confirm").assertIsEnabled().performClick()
        assertEquals(FigureSource.NONE, requests.single().shown.snapshot.source)
    }

    @Test
    fun whatIsNotThereAnyMoreCannotBeLogged() {
        review(LogTarget.Recipe("gone"))
        compose.onNodeWithTag("log-gone").assertExists()
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
    }

    @Test
    fun aFrozenPortionIsItsBatchAndLeavesTheFreezerOnlyIfTicked() {
        review(LogTarget.Frozen(7))
        compose.onNodeWithText("From the freezer · Frozen 4 Dec 2026 · 5 weeks ago").assertExists()
        figures().assertTextEquals("1 portion · About 310 kcal · 18 g protein")
        // A batch with figures of its own is never offered today's recipe instead.
        compose.onNodeWithTag("log-recipe-now").assertDoesNotExist()
        compose.onNodeWithTag("log-take-out").assertIsOff().assertHeightIsAtLeast(48.dp)
        compose.onNode(isDialog()).captureRoboImage(Shots.path("log-meal-frozen-light.png"))
        // Half a portion is not one out of the freezer, and four are more than are there: nothing to tick.
        compose.onNodeWithTag("eaten-0.5").performClick()
        compose.onNodeWithTag("log-take-out").assertDoesNotExist()
        compose.onNodeWithTag("eaten-2").performClick()
        compose.onNodeWithText("Take 2 out of the freezer").assertExists()
        compose.onNodeWithTag("log-confirm").performClick()
        // Not ticked: the freezer is not asked to change.
        assertEquals(MealSource.Frozen(7, asRecipeNow = false, takeOut = 0), requests.single().source)
    }

    @Test
    fun tickedThePortionsLeaveTheFreezerWithTheMeal() {
        review(LogTarget.Frozen(7))
        compose.onNodeWithTag("log-take-out").performClick()
        compose.onNodeWithTag("log-confirm").performClick()
        assertEquals(MealSource.Frozen(7, asRecipeNow = false, takeOut = 1), requests.single().source)
    }

    @Test
    fun aBatchFromBeforeFiguresWereKeptIsNotKnownUnlessYouSayToUseTheRecipe() {
        review(LogTarget.Frozen(8))
        figures().assertTextEquals("1 portion · Nutrition not known: frozen before figures were kept")
        compose.onNodeWithTag("log-recipe-now").assertIsOff().performClick()
        figures().assertTextEquals("1 portion · About 300 kcal · 17 g protein")
        // Said for what it is: today's recipe, not what that batch held.
        compose.onNodeWithTag("log-recipe-now-note").assertTextEquals(MealLogText.RECIPE_NOT_BATCH)
        compose.onNodeWithTag("log-confirm").performClick()
        val request = requests.single()
        assertEquals(MealSource.Frozen(8, asRecipeNow = true, takeOut = 0), request.source)
        assertEquals(FigureSource.RECIPE, request.shown.snapshot.source)
    }

    @Test
    fun somethingElseNeedsANameAndNoFigures() {
        review(LogTarget.Other)
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("log-other-name").performTextInput("Flapjack")
        figures().assertTextEquals("1 portion · Nutrition not known")
        compose.onNodeWithTag("log-confirm").assertIsEnabled()
        compose.onNodeWithTag("log-typed-ENERGY").performScrollTo().performTextInput("250")
        figures().assertTextEquals("1 portion · 250 kcal · protein not known")
        compose.onNodeWithTag("log-typed-PROTEIN").performScrollTo().performTextInput("0")
        figures().assertTextEquals("1 portion · 250 kcal · 0 g protein")
        compose.onNode(isDialog()).captureRoboImage(Shots.path("log-meal-other-light.png"))
        // A slip is not logged as the nearest number.
        compose.onNodeWithTag("log-typed-FAT").performScrollTo().performTextInput("-3")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("log-typed-FAT").performTextReplacement("")
        compose.onNodeWithTag("log-confirm").assertIsEnabled().performClick()
        val request = requests.single()
        val source = request.source as MealSource.Other
        assertEquals("Flapjack", source.name)
        assertEquals(Exact.of(250), source.typed[Nutrient.ENERGY])
        assertEquals(Exact.ZERO, source.typed[Nutrient.PROTEIN])
        assertNull(source.typed[Nutrient.FAT])
        assertNull(request.shown.snapshot[Nutrient.FAT].amount)
        assertEquals("0", request.shown.snapshot[Nutrient.PROTEIN].amount)
        assertEquals(MealKind.OTHER, request.shown.kind)
        assertEquals("Flapjack", request.shown.name)
    }

    @Test
    fun anEarlierDayAndTimeAreChosenInTheReview() {
        review(LogTarget.Recipe("k1"))
        compose.onNodeWithTag("log-day").performClick()
        compose.onNodeWithText("Friday, January 15, 2027", substring = true).assertIsNotEnabled()
        compose.onNodeWithText("Wednesday, January 13, 2027", substring = true).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithTag("log-day").assertTextContains("Yesterday")
        compose.onNodeWithTag("log-time").performClick()
        compose.onNodeWithTag("log-hour").performTextReplacement("8")
        compose.onNodeWithTag("log-minute").performTextReplacement("15")
        compose.onNodeWithTag("log-time-ok").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("log-time").assertTextContains("08:15")
        compose.onNodeWithTag("log-confirm").performClick()
        assertEquals(at(8, 15, TODAY.minusDays(1)), requests.single().at)
    }

    private fun setTime(
        hour: String,
        minute: String,
    ) {
        compose.onNodeWithTag("log-time").performClick()
        compose.onNodeWithTag("log-hour").performTextReplacement(hour)
        compose.onNodeWithTag("log-minute").performTextReplacement(minute)
        compose.onNodeWithTag("log-time-ok").performClick()
    }

    // Review of 36fde40, (4): the day picker stopped at today, and any time of today could be logged.
    @Test
    fun aTimeStillToComeIsSaidAndCannotBeLogged() {
        review(LogTarget.Recipe("k1"))
        compose.onNodeWithTag("log-to-come").assertDoesNotExist()
        // A minute from now has not happened.
        setTime("13", "06")
        compose.onNodeWithTag("log-to-come").assertTextEquals(MealLogText.TO_COME)
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        setTime("23", "59")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        // What is not a time at all is not taken.
        compose.onNodeWithTag("log-time").performClick()
        for ((h, m) in listOf("24" to "00", "" to "10", "12" to "60", "12" to "")) {
            compose.onNodeWithTag("log-hour").performTextReplacement(h)
            compose.onNodeWithTag("log-minute").performTextReplacement(m)
            compose.onNodeWithTag("log-time-ok").assertIsNotEnabled()
        }
        compose.onNodeWithTag("log-hour").performTextReplacement("13")
        compose.onNodeWithTag("log-minute").performTextReplacement("05")
        compose.onNodeWithTag("log-time-ok").performClick()
        // This minute has come; and 23:59 yesterday came long ago.
        compose.onNodeWithTag("log-to-come").assertDoesNotExist()
        compose.onNodeWithTag("log-confirm").assertIsEnabled()
        setTime("23", "59")
        compose.onNodeWithTag("log-day").performClick()
        compose.onNodeWithText("Wednesday, January 13, 2027", substring = true).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithTag("log-to-come").assertDoesNotExist()
        compose.onNodeWithTag("log-confirm").assertIsEnabled().performClick()
        assertEquals(at(23, 59, TODAY.minusDays(1)), requests.single().at)
    }

    @Test
    fun onTheNightTheClocksGoForwardTheTimeShownIsTheTimeLogged() {
        // 28 March 2027: 01:00 became 02:00. Looked back on at noon.
        now = at(12, 0, LocalDate.of(2027, 3, 28))
        review(LogTarget.Recipe("k1"))
        setTime("01", "30")
        // No clock showed 01:30 that night; the review shows the 02:30 that will be logged, not the 01:30 typed.
        compose.onNodeWithTag("log-time").assertTextContains("02:30")
        compose.onNodeWithTag("log-confirm").performClick()
        val at = requests.single().at
        assertEquals(LocalTime.of(2, 30), at.time)
        assertEquals(3600, at.offsetSeconds)
        assertEquals(LocalDate.of(2027, 3, 28), at.date)
    }

    @Test
    fun onTheNightTheClocksGoBackNowIsTheSecondOfTwoAndATimeChosenIsTheFirst() {
        // 31 October 2027: 01:30 comes twice. It is the second of them now.
        val second = java.time.ZonedDateTime.of(2027, 10, 31, 1, 30, 0, 0, LONDON).withLaterOffsetAtOverlap()
        now = EatenAt.at(second.toInstant().toEpochMilli(), LONDON)
        assertEquals(0, now.offsetSeconds)
        review(LogTarget.Recipe("k1"))
        // Said which of the two, and logged as the moment it is, not an hour before it.
        compose.onNodeWithTag("log-time").assertTextContains("01:30 (UTC)")
        compose.onNodeWithTag("log-confirm").performClick()
        assertEquals(now, requests.single().at)
        assertEquals(second.toInstant(), requests.single().at.instant)
    }

    @Test
    fun aTimeChosenInTheHourThatCameTwiceIsTheFirstAndSaysSo() {
        val second = java.time.ZonedDateTime.of(2027, 10, 31, 1, 30, 0, 0, LONDON).withLaterOffsetAtOverlap()
        now = EatenAt.at(second.toInstant().toEpochMilli(), LONDON)
        review(LogTarget.Recipe("k1"))
        setTime("01", "10")
        compose.onNodeWithTag("log-time").assertTextContains("01:10 (UTC+1)")
        compose.onNodeWithTag("log-to-come").assertDoesNotExist()
        compose.onNodeWithTag("log-confirm").performClick()
        assertEquals(3600, requests.single().at.offsetSeconds)
        assertEquals(LocalTime.of(1, 10), requests.single().at.time)
    }

    // Review of 36fde40, (3): the open page followed the live meal while its fields stayed as they were first filled.
    @Test
    fun aPageOpenOnAMealThatChangesElsewhereClosesAndIsNeverSavedOverTheChange() {
        var shown by androidx.compose.runtime.mutableStateOf(ui(CHILLI, FLAPJACK))
        compose.setContent { HyperShopTheme(dynamicColor = false) { MealLogScreen(shown, actions, meals) } }
        compose.onNodeWithTag("meal-${CHILLI.id}").performClick()
        compose.onNodeWithTag("eaten-2").performClick()
        figures().assertTextEquals("2 portions · About 952 kcal · 74 g protein")
        // Changed on another screen while this page was open: half a portion, and so another version.
        val elsewhere = CHILLI.copy(portions = Exact.of(1, 2), version = 2)
        shown = ui(elsewhere, FLAPJACK)
        compose.waitForIdle()
        // The page is of the meal it opened on, which is no longer the meal: it closes, says so, and saves nothing.
        compose.onNodeWithTag("edit-meal-form").assertDoesNotExist()
        assertEquals(listOf("changed"), events)
        assertEquals(emptyList<Pair<LoggedMeal, MealEdit>>(), edits)
        // Opened again it is the meal as it is now, and a change is of that.
        compose.onNodeWithTag("meal-${CHILLI.id}").performClick()
        figures().assertTextEquals("½ portion · About 238 kcal · 19 g protein")
        compose.onNodeWithTag("eaten-1").performClick()
        compose.onNodeWithTag("meal-save").performClick()
        assertEquals(listOf(elsewhere to MealEdit(elsewhere.at, Exact.ONE, null)), edits)
        // The same for a delete: it is never of a version the page did not show.
        compose.onNodeWithTag("meal-${FLAPJACK.id}").performClick()
        shown = ui(elsewhere, FLAPJACK.copy(name = "Oat bar", version = 2))
        compose.waitForIdle()
        compose.onNodeWithTag("meal-delete").assertDoesNotExist()
        assertEquals(listOf("changed", "changed"), events)
        // Deleted elsewhere, its page just goes: there is nothing left to look at again.
        compose.onNodeWithTag("meal-${CHILLI.id}").performClick()
        shown = ui(FLAPJACK.copy(name = "Oat bar", version = 2))
        compose.waitForIdle()
        compose.onNodeWithTag("edit-meal-form").assertDoesNotExist()
        assertEquals(listOf("changed", "changed"), events)
    }

    @Test
    fun aMealAtTheSecondOfTwoOneThirtiesKeepsItsMomentWhenOnlyItsPortionsChange() {
        val day = LocalDate.of(2027, 10, 31)
        val second = java.time.ZonedDateTime.of(2027, 10, 31, 1, 30, 0, 0, LONDON).withLaterOffsetAtOverlap()
        now = at(9, 0, day)
        val meal = CHILLI.copy(at = EatenAt.at(second.toInstant().toEpochMilli(), LONDON))
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { MealLogScreen(ui(meal, day = day).copy(today = day), actions, meals) }
        }
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        compose.onNodeWithTag("log-time").assertTextContains("01:30 (UTC)")
        compose.onNodeWithTag("eaten-2").performClick()
        compose.onNodeWithTag("meal-save").performClick()
        assertEquals(meal.at, edits.single().second.at)
        assertEquals(0, edits.single().second.at.offsetSeconds)
        // Moved to a time to come, it is not saved; its own time, though past or not, always stands.
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        setTime("09", "01")
        compose.onNodeWithTag("log-to-come").assertExists()
        compose.onNodeWithTag("meal-save").assertIsNotEnabled()
    }

    @Test
    fun anUndoThatDidNothingSaysWhyAndOneThatWorkedSaysNothing() {
        val quiet = setOf(UndoResult.UNDONE, UndoResult.ALREADY)
        for (r in quiet) assertNull(MealLogText.notUndone(r))
        for (r in UndoResult.entries - quiet) {
            assertTrue("$r", MealLogText.notUndone(r)!!.startsWith("Not undone: "))
        }
        // A frozen portion valued by the recipe of the day says so wherever it is shown.
        val chosen = DAL.copy(snapshot = portion("300", "17", "6", "42", null))
        assertEquals(MealLogText.FROZEN_BY_RECIPE, MealLogText.from(chosen))
        assertTrue(MealLogText.FROZEN_BY_RECIPE.contains("not the batch's own figures"))
        assertEquals("From the freezer", MealLogText.from(DAL))
    }

    @Test
    fun aReviewMadeAgainFromWhatItSavedIsTheSameReviewAndTheSameMeal() {
        val restart = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        lateinit var state: LogMealState
        restart.setContent {
            HyperShopTheme(dynamicColor = false) {
                state = rememberLogMeal()
                androidx.compose.runtime.LaunchedEffect(Unit) { if (state.open == null) state.open(LogTarget.Recipe("k1")) }
                LogMealHost(state, meals)
            }
        }
        compose.onNodeWithTag("eaten-1.5").performClick()
        compose.onNodeWithTag("log-day").performClick()
        compose.onNodeWithText("Wednesday, January 13, 2027", substring = true).performClick()
        compose.onNodeWithText("OK").performClick()
        val id = state.id
        // Torn down and made again, as after the app was closed behind it: the same id, and what was chosen.
        restart.emulateSavedInstanceStateRestore()
        assertEquals(id, state.id)
        figures().assertTextEquals("1½ portions · About 714 kcal · 56 g protein")
        compose.onNodeWithTag("log-day").assertTextContains("Yesterday")
        compose.onNodeWithTag("log-confirm").performClick()
        val request = requests.single()
        assertEquals(id, request.id)
        assertEquals(Exact.of(3, 2), request.portions)
        assertEquals(TODAY.minusDays(1), request.at.date)
        // The next review is another meal.
        compose.runOnIdle { state.open(LogTarget.Recipe("k1")) }
        compose.onNodeWithTag("log-confirm").performClick()
        assertEquals(2, requests.map { it.id }.toSet().size)
    }

    // ---- a logged meal's page -------------------------------------------------------------

    @Test
    fun aLoggedMealIsChangedOrDeletedFromItsPage() {
        show(ui(CHILLI, FLAPJACK))
        compose.onNodeWithTag("meal-${CHILLI.id}").performClick()
        compose.onNodeWithTag("edit-meal-form").assertExists()
        figures().assertTextEquals("1½ portions · About 714 kcal · 56 g protein")
        // A recipe's figures are not there to be typed over.
        compose.onNodeWithTag("log-typed-ENERGY").assertDoesNotExist()
        compose.onNodeWithTag("eaten-2").performClick()
        figures().assertTextEquals("2 portions · About 952 kcal · 74 g protein")
        compose.onNodeWithTag("meal-save").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(CHILLI to MealEdit(CHILLI.at, Exact.of(2), null)), edits)
        compose.onNodeWithTag("edit-meal-form").assertDoesNotExist()
        // Something typed opens with what was typed, and can be said again.
        compose.onNodeWithTag("meal-${FLAPJACK.id}").performClick()
        compose.onNodeWithTag("log-typed-ENERGY").performScrollTo().assertTextContains("250")
        compose.onNodeWithTag("log-other-name").performTextReplacement("Oat bar")
        compose.onNodeWithTag("log-typed-ENERGY").performTextReplacement("300")
        compose.onNodeWithTag("meal-save").performClick()
        val (meal, change) = edits.last()
        assertEquals(FLAPJACK, meal)
        assertEquals(
            MealSource.Other(
                "Oat bar",
                Nutrient.entries.associateWith {
                    if (it == Nutrient.ENERGY) Exact.of(300) else null
                },
            ),
            change.other,
        )
        compose.onNodeWithTag("meal-${CHILLI.id}").performClick()
        compose.onNodeWithTag("meal-delete").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("delete ${CHILLI.id}"), events)
    }

    // ---- small and large ------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun onASmallScreenWithLargeTextTheDayReadsAndEverythingCanBeReached() {
        show(ui(CHILLI, PIE, TAKEAWAY), dark = true)
        compose.onNodeWithTag("logged-Energy").assertIsDisplayed()
        compose.onRoot().captureRoboImage(Shots.path("meal-log-small-large-text-dark.png"))
        for (tag in listOf(
            "day-back",
            "day-pick",
            "day-on",
            "meals-add",
        )) compose.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("meal-log").performScrollToNode(hasTestTag("meal-${TAKEAWAY.id}"))
        compose.onNodeWithTag("meal-${TAKEAWAY.id}").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun onASmallScreenWithLargeTextTheReviewScrollsToEverything() {
        review(LogTarget.Frozen(8))
        compose.onNodeWithTag("log-name").assertIsDisplayed()
        compose.onRoot().captureRoboImage(Shots.path("log-meal-small-large-text.png"))
        val controls =
            listOf("log-day", "log-time", "eaten-0.5", "eaten-1", "eaten-1.5", "eaten-2", "eaten-other", "log-recipe-now", "log-take-out")
        for (tag in controls) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("log-figures").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("log-confirm").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, requests.size)
    }
}
