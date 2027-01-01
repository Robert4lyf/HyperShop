package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.catalog.CatalogLoader
import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Recipes worked out by hand from CoFID 2021's figures (per 100 g; [NutritionReferenceTest] has them against the
 * workbook), each line as the app's own parser reads it. Every expected number below is exact: the calculator never
 * rounds, and the sums were done on paper as decimals.
 */
class NutritionCalculatorTest {
    private val parser = RuleParser()
    private val calc = NutritionCalculator()

    private fun lines(vararg text: String): List<ParsedIngredient> = parser.parseLines(text.toList())

    private fun estimate(
        lines: List<ParsedIngredient>,
        servings: Int? = 4,
        edits: NutritionEdits = NutritionEdits.NONE,
        locale: UnitLocale = UnitLocale.METRIC,
    ) = calc.estimate(lines, locale, servings, edits)

    private fun one(
        text: String,
        locale: UnitLocale = UnitLocale.METRIC,
    ) = estimate(lines(text), locale = locale).lines.single().outcome

    private fun x(s: String) = Exact.parseDecimal(s)!!

    private fun kcal(text: String): Exact = ((one(text) as Outcome.Counted).shares.getValue(Nutrient.ENERGY) as Share.Known).amount

    private fun gap(text: String): Gap = (one(text) as Outcome.Unresolved).why

    private fun skip(text: String): Skip = (one(text) as Outcome.NotCounted).why

    private fun edit(
        n: RecipeNutrition,
        i: Int,
        f: (LineEdit) -> LineEdit,
    ) = n.lines[i].key.let { f(LineEdit(it.hash, it.nth, it.of)) }

    /** 500 g chicken breast, 300 g basmati, 2 tbsp olive oil, a 400 g tin of tomatoes: the worked example of the design note. */
    private val chickenAndRice = lines("500g chicken breast", "300g basmati rice", "2 tbsp olive oil", "400g tin chopped tomatoes")

    @Test
    fun aRecipeWorkedByHand() {
        val n = estimate(chickenAndRice)
        // Chicken 106 x 5 = 530; rice 351 x 3 = 1053; oil 30 ml at 90.7 g per 100 ml = 27.21 g, 899 x 0.2721 = 244.6179;
        // tomatoes 19 x 4 = 76.
        assertEquals(x("1903.6179"), n.batch[Nutrient.ENERGY].amount)
        // 120 + 24.3 + 4.4, and a trace in the oil.
        assertEquals(x("148.7"), n.batch[Nutrient.PROTEIN].amount)
        assertEquals(1, n.batch[Nutrient.PROTEIN].traces)
        // 5.5 + 1.5 + 99.9 x 0.2721 + 0.4
        assertEquals(Exact.of(3_458_279, 100_000), n.batch[Nutrient.FAT].amount)
        // By weight: rice (83.6 / 1.10 + 0.1 / 1.05) x 3 = 228 2/7; tomatoes 3.8 / 1.05 x 4 = 14 10/21. Not 251.1 + 15.2.
        assertEquals(Exact.of(5098, 21), n.batch[Nutrient.CARBOHYDRATE].amount)
        assertEquals("242.76", n.batch[Nutrient.CARBOHYDRATE].amount.rounded(2).toPlainString())
        // 3.3 + 3.2, both AOAC.
        assertEquals(x("6.5"), n.batch[Nutrient.FIBRE].amount)
        assertEquals(PortionsFrom.RECIPE, n.portionsFrom)
        val portion = n.perPortion!!
        assertEquals(Exact.of(475_904_475, 1_000_000), portion[Nutrient.ENERGY].amount)
        assertEquals(x("37.175"), portion[Nutrient.PROTEIN].amount)
        assertEquals(Exact.of(86_456_975, 10_000_000), portion[Nutrient.FAT].amount)
        assertEquals(Exact.of(2549, 42), portion[Nutrient.CARBOHYDRATE].amount)
        assertEquals(x("1.625"), portion[Nutrient.FIBRE].amount)
        for (nutrient in Nutrient.entries) assertEquals(Coverage.COMPLETE, n.coverage(nutrient), nutrient.name)
        assertEquals(emptyList<LineNutrition>(), n.toReview)
        assertEquals(emptyList<LineNutrition>(), n.omitted)
        // Only shown rounded.
        assertEquals("476", portion[Nutrient.ENERGY].amount.rounded().toPlainString())
        assertEquals("37", portion[Nutrient.PROTEIN].amount.rounded().toPlainString())
        assertEquals("61", portion[Nutrient.CARBOHYDRATE].amount.rounded().toPlainString())
    }

    @Test
    fun halfAndAQuarterOfAPortionAndTheWholeBatch() {
        val portion = estimate(chickenAndRice).perPortion!!
        assertEquals(Exact.of(2_379_522_375, 10_000_000), (portion * Exact.of(1, 2))[Nutrient.ENERGY].amount)
        assertEquals(Exact.of(11_897_611_875, 100_000_000), (portion * Exact.of(1, 4))[Nutrient.ENERGY].amount)
        assertEquals(x("18.5875"), (portion * Exact.of(1, 2))[Nutrient.PROTEIN].amount)
        assertEquals(Exact.of(929_375, 100_000), (portion * Exact.of(1, 4))[Nutrient.PROTEIN].amount)
        // Four portions are the batch again, to the last digit.
        assertEquals(x("1903.6179"), (portion * Exact.of(4))[Nutrient.ENERGY].amount)
    }

    @Test
    fun cookingMoreMakesMorePortionsOfTheSameThing() {
        val n = estimate(chickenAndRice)
        // Cooked for 6 where it is written for 4: half as much again of everything, and of the portions.
        val by = Exact.of(6, 4)
        val bigger = n.batch * by
        assertEquals(Exact.of(285_542_685, 100_000), bigger[Nutrient.ENERGY].amount)
        assertEquals(n.perPortion!![Nutrient.ENERGY].amount, (bigger / (n.portions!! * by))[Nutrient.ENERGY].amount)
        // A third is exact too.
        val third = n.batch * Exact.of(1, 3)
        assertEquals(n.batch[Nutrient.FAT].amount, (third * Exact.of(3))[Nutrient.FAT].amount)
    }

    @Test
    fun aLineSaidTwiceIsCountedTwice() {
        val n = estimate(lines("For the sauce:", "100g cheddar", "For the top:", "100g cheddar", "100g cheddar"))
        assertEquals(x("1248"), n.batch[Nutrient.ENERGY].amount)
        assertEquals(3, n.counted.size)
        // The one under another heading is another line; the two under one heading are the first and second of two.
        assertEquals(listOf(0 to 1, 0 to 2, 1 to 2), n.lines.map { it.key.nth to it.key.of })
        assertEquals(2, n.lines.map { it.key.hash }.toSet().size)
    }

    @Test
    fun anIngredientNobodyKnowsLeavesTheTotalShortAndSaysSo() {
        val n = estimate(lines("500g chicken breast", "1 jar tikka masala sauce"))
        assertEquals(Gap.UNKNOWN_FOOD, (n.lines[1].outcome as Outcome.Unresolved).why)
        assertEquals(1, n.toReview.size)
        // What is counted is counted: the figure is a partial one, and not nought.
        assertEquals(x("530"), n.batch[Nutrient.ENERGY].amount)
        for (nutrient in Nutrient.entries) assertFalse(n.complete(nutrient), nutrient.name)
        // Nothing known at all is not a recipe of nought either.
        val none = estimate(lines("1 jar tikka masala sauce"))
        assertEquals(Exact.ZERO, none.batch[Nutrient.ENERGY].amount)
        assertFalse(none.complete(Nutrient.ENERGY))
        assertFalse(estimate(emptyList()).complete(Nutrient.ENERGY))
    }

    @Test
    fun aFigureTheTableDoesNotHaveIsMissingNotZero() {
        // Tofu: fibre "N" by both methods.
        val tofu = estimate(lines("200g tofu"))
        assertEquals(x("146"), tofu.batch[Nutrient.ENERGY].amount)
        assertTrue(tofu.complete(Nutrient.ENERGY))
        assertEquals(NutrientTotal(Exact.ZERO, unknown = 1, traces = 0), tofu.batch[Nutrient.FIBRE])
        assertFalse(tofu.complete(Nutrient.FIBRE))
        // A stock cube, weighed: energy and carbohydrate "N". Its protein and fat are known.
        val cube = estimate(lines("10g chicken stock cube"))
        assertEquals(1, cube.batch[Nutrient.ENERGY].unknown)
        assertEquals(1, cube.batch[Nutrient.CARBOHYDRATE].unknown)
        assertFalse(cube.complete(Nutrient.ENERGY))
        assertEquals(x("1.54"), cube.batch[Nutrient.PROTEIN].amount)
        assertTrue(cube.complete(Nutrient.PROTEIN))
        // A trace is known, and too small to add.
        val soy = estimate(lines("100g soy sauce"))
        assertEquals(NutrientTotal(Exact.ZERO, unknown = 0, traces = 1), soy.batch[Nutrient.FAT])
        assertTrue(soy.complete(Nutrient.FAT))
        assertEquals(NutrientTotal(Exact.ZERO, unknown = 0, traces = 1), soy.batch[Nutrient.FIBRE])
    }

    @Test
    fun fibreWithOnlyAnNspFigureIsUnknownNotAddedToLabelFibre() {
        // Pasta has no AOAC figure, and NSP 3.7: a different measure of fibre, so the fibre is short of the pasta.
        val n = estimate(lines("200g spaghetti", "100g wholewheat spaghetti"))
        // Wholewheat has AOAC 11.7.
        assertEquals(NutrientTotal(x("11.7"), unknown = 1, traces = 0, known = 1), n.batch[Nutrient.FIBRE])
        assertEquals(Coverage.PARTIAL, n.coverage(Nutrient.FIBRE))
        assertEquals(Coverage.COMPLETE, n.coverage(Nutrient.ENERGY))
        // On its own there is no fibre figure at all: none, and not nought.
        assertEquals(Coverage.NONE, estimate(lines("200g spaghetti")).coverage(Nutrient.FIBRE))
    }

    @Test
    fun carbohydrateIsAddedByWeightFromTheTableAndFromALabelAlike() {
        // Sugar is 105.0 "as monosaccharide" in CoFID: 100 g of it is 100 g of carbohydrate, not 105.
        val recipe = lines("100g white sugar", "300g basmati rice", "350g tikka masala sauce")
        val asked = estimate(recipe)
        assertEquals(Exact.of(100) + Exact.of(228) + Exact.of(2, 7), asked.batch[Nutrient.CARBOHYDRATE].amount)
        // A label's carbohydrate is by weight already: 8 g per 100 g of 350 g is 28 g more, as typed.
        val label = edit(asked, 2) { it.copy(label = LabelEdit(LabelBasis.PER_100G, "95", "1.5", "6", "8")) }
        val told = estimate(recipe, edits = NutritionEdits(lines = listOf(label)))
        assertEquals(Exact.of(356) + Exact.of(2, 7), told.batch[Nutrient.CARBOHYDRATE].amount)
        assertEquals(Coverage.COMPLETE, told.coverage(Nutrient.CARBOHYDRATE))
        // A food whose starch nobody measured has no weight of carbohydrate: unknown, and the total short of it.
        val spiced = estimate(lines("300g basmati rice", "20g curry powder"))
        assertEquals(1, spiced.batch[Nutrient.CARBOHYDRATE].unknown)
        assertEquals(Coverage.PARTIAL, spiced.coverage(Nutrient.CARBOHYDRATE))
        // 46.6 kcal of curry powder is known all the same.
        assertEquals(x("1099.6"), spiced.batch[Nutrient.ENERGY].amount)
    }

    @Test
    fun theRecipesOwnMetricFigureIsUsedOnceAndNotAsWell() {
        // 500 ml x 1.03 (CoFID's specific gravity) = 515 g; 46 x 5.15. The two cups are not added to it.
        assertEquals(x("236.9"), kcal("2 cups (500ml) semi-skimmed milk"))
        // The grams the recipe gives, not the spoons.
        assertEquals(x("223.2"), kcal("2 tbsp (30g) butter"))
        val milk = one("2 cups (500ml) semi-skimmed milk") as Outcome.Counted
        assertEquals(x("515"), milk.grams)
        assertEquals(setOf(Caveat.DENSITY), milk.caveats)
    }

    @Test
    fun aRangeIsCountedHalfWayNotAtItsTop() {
        val c = one("100-200g cheddar") as Outcome.Counted
        assertEquals(x("150"), c.grams)
        assertEquals(setOf(Caveat.RANGE), c.caveats)
        assertEquals(x("624"), kcal("100-200g cheddar"))
        // The shopping list buys the top of it. That is not what was eaten.
        assertEquals("200", parser.parse("100-200g cheddar").shopBase(UnitLocale.METRIC).parts.getValue("mass").toString())
        assertEquals(1, estimate(lines("100-200g cheddar")).estimatedAmounts)
    }

    @Test
    fun unitsOfWeightAndVolume() {
        // 453.6 g x 2.25
        assertEquals(x("1020.6"), kcal("1 lb beef mince"))
        // 226.8 g x 4.16
        assertEquals(x("943.488"), kcal("8 oz cheddar"))
        assertEquals(x("1060"), kcal("1kg chicken breast"))
        assertEquals(x("236.9"), kcal("0.5 litre semi-skimmed milk"))
        // 50 ml at 90.9 g per 100 ml = 45.45 g; x 8.99
        assertEquals(x("408.5955"), kcal("50ml rapeseed oil"))

        // A cup is 240 ml in an American recipe and 250 in a metric one: 247.2 g and 257.5 g of milk by CoFID's 1.03.
        fun cup(locale: UnitLocale) =
            ((one("1 cup semi-skimmed milk", locale) as Outcome.Counted).shares.getValue(Nutrient.ENERGY) as Share.Known).amount
        assertEquals(x("113.712"), cup(UnitLocale.US))
        assertEquals(x("118.45"), cup(UnitLocale.METRIC))
    }

    @Test
    fun aCupOrSpoonIsWeighedByAUsdaPortionOfThatFoodInItsOwnMeasure() {
        fun counted(
            text: String,
            locale: UnitLocale,
        ) = one(text, locale) as Outcome.Counted
        // An American cup of flour is the cup USDA weighed: 125 g. 352 x 1.25.
        val us = counted("1 cup plain flour", UnitLocale.US)
        assertEquals(x("125"), us.grams)
        assertEquals(setOf(Caveat.PORTION), us.caveats)
        val flour = us.portion!!
        assertEquals("169761", flour.fdcId)
        assertEquals(listOf("Wheat flour, white, all-purpose, unenriched", "cup"), listOf(flour.fdcDescription, flour.wording))
        assertEquals(x("440"), (us.shares.getValue(Nutrient.ENERGY) as Share.Known).amount)
        // A metric cup is 250 ml against that cup's 236.59: more flour, by exactly that much.
        val metric = counted("1 cup plain flour", UnitLocale.METRIC)
        assertEquals(Exact.of(250) * Exact.of(125) / Measure.CUP.ml!!, metric.grams)
        assertEquals("132.1", metric.grams!!.rounded(1).toPlainString())
        // Two American tablespoons of butter: 2 x 14.2 g. Two 15 ml spoons: a little more.
        assertEquals(x("28.4"), counted("2 tbsp butter", UnitLocale.US).grams)
        assertEquals("28.81", counted("2 tbsp butter", UnitLocale.METRIC).grams!!.rounded(2).toPlainString())
        assertEquals(x("4"), counted("1 tsp sugar", UnitLocale.US).grams)
        // Millilitres go by the same measure: a 400 ml tin of coconut milk at 226 g a cup.
        assertEquals("382.1", counted("400ml tin coconut milk", UnitLocale.METRIC).grams!!.rounded(1).toPlainString())
        // Measured by the millilitre in the source: the same in any recipe. 15 ml at 0.909.
        assertEquals(x("13.635"), counted("1 tbsp vegetable oil", UnitLocale.US).grams)
        assertEquals(x("13.635"), counted("1 tbsp vegetable oil", UnitLocale.METRIC).grams)
        // CoFID's own specific gravity comes before any of it.
        assertEquals(setOf(Caveat.DENSITY), counted("100ml double cream", UnitLocale.METRIC).caveats)
        // And with no figure for that food, there is no weight.
        for (line in listOf("1 tbsp coconut oil", "1 cup basmati rice", "2 tbsp brown sugar", "1 cup grated cheddar")) {
            assertEquals(Gap.NEEDS_WEIGHT, gap(line), line)
        }
    }

    @Test
    fun rawAndCookedAreDifferentFoods() {
        assertEquals(x("702"), kcal("200g basmati rice"))
        assertEquals(x("234"), kcal("200g cooked basmati rice"))
        assertEquals(x("324"), kcal("300g chicken"))
        assertEquals(x("531"), kcal("300g cooked chicken, shredded"))
        assertEquals("basmati_rice_boiled", (one("200g cooked basmati rice") as Outcome.Counted).food!!.id)
        // Cooked, and the table has no cooked figures for it: asked, not taken as raw.
        assertEquals(Gap.WHICH_FOOD, gap("300g cooked chicken thighs"))
    }

    @Test
    fun pulsesAreAskedUnlessTheLineSaysDriedTinnedOrCooked() {
        val asked = one("200g chickpeas") as Outcome.Unresolved
        assertEquals(Gap.WHICH_FOOD, asked.why)
        assertEquals(listOf("chickpeas_dried", "chickpeas_boiled", "chickpeas_canned_drained"), asked.candidates.map { it.id })
        assertEquals(x("640"), kcal("200g dried chickpeas"))
        assertEquals(x("258"), kcal("200g cooked chickpeas"))
        // Red lentils are sold dried; green ones come in tins too.
        assertEquals(x("466.5"), kcal("150g red lentils"))
        assertEquals(Gap.WHICH_FOOD, gap("150g green lentils"))
    }

    @Test
    fun aTinIsDrainedByCofidsOwnProportionAndNeverByAnAssumedSize() {
        // 400 g x 0.62 = 248 g drained; 129 x 2.48.
        val tin = one("1 x 400g tin chickpeas, drained and rinsed") as Outcome.Counted
        assertEquals(x("248"), tin.grams)
        assertEquals(setOf(Caveat.DRAINED), tin.caveats)
        assertEquals(x("319.92"), kcal("1 x 400g tin chickpeas, drained and rinsed"))
        assertEquals(x("20.832"), (tin.shares.getValue(Nutrient.PROTEIN) as Share.Known).amount)
        // Two tins of 400 g: 800 x 0.66 = 528 g.
        assertEquals(x("528"), kcal("2 x 400g tins kidney beans"))
        assertEquals(x("319.92"), kcal("400g tinned chickpeas"))
        // The weight is already the drained one.
        val drained = one("240g chickpeas (drained weight)") as Outcome.Counted
        assertEquals(x("240"), drained.grams)
        assertEquals(emptySet<Caveat>(), drained.caveats)
        assertEquals(x("240"), (one("1 x 400g tin chickpeas (240g drained weight)") as Outcome.Counted).grams)
        // 160 x 0.62 = 99.2 g; 109 x 0.992.
        assertEquals(x("108.128"), kcal("1 x 160g can tuna in brine, drained"))
        // No size on the line: a tin is not taken to be 400 g.
        assertEquals(Gap.NEEDS_WEIGHT, gap("1 tin chickpeas, drained"))
        assertEquals(Gap.NEEDS_WEIGHT, gap("2 tins chopped tomatoes"))
        // Tomatoes go in with their juice: the whole tin.
        assertEquals(x("152"), kcal("2 x 400g tins chopped tomatoes"))
    }

    @Test
    fun oilIsWeighedByAMeasuredFigureOrNotAtAll() {
        assertEquals(x("244.6179"), kcal("2 tbsp olive oil"))
        assertEquals(x("179.8"), kcal("20g olive oil"))
        assertEquals(x("244.6179"), kcal("2 tbsp extra virgin olive oil, plus extra to serve"))
        // No amount: it matters, and it is not guessed.
        assertEquals(Gap.NO_AMOUNT, gap("oil, for frying"))
        // Solid at room temperature, and no one figure for it in the sources: not turned into grams.
        assertEquals(Gap.NEEDS_WEIGHT, gap("1 tbsp coconut oil"))
    }

    @Test
    fun soManyOfSomethingIsWeighedByAUsdaPortionOfThatFoodAndSizeOrNotAtAll() {
        fun counted(
            text: String,
            locale: UnitLocale = UnitLocale.METRIC,
        ) = one(text, locale) as Outcome.Counted
        // An onion of no stated size: 143 g of edible onion (Foundation Foods), so two are 286 g at 35 kcal.
        val onions = counted("2 onions")
        assertEquals(x("286"), onions.grams)
        assertEquals(setOf(Caveat.PORTION), onions.caveats)
        val by = onions.portion!!
        assertEquals(listOf("790646", "foundation", "Onions, yellow, raw"), listOf(by.fdcId, by.fdcDataset, by.fdcDescription))
        assertEquals(x("100.1"), kcal("2 onions"))
        assertEquals(1, estimate(lines("2 onions")).estimatedAmounts)
        // A size the line gives is that size, from the same source.
        assertEquals(x("300"), counted("2 large onions").grams)
        assertEquals(x("70"), counted("1 small onion").grams)
        assertEquals(x("197"), counted("1 red onion").grams)
        assertEquals(x("71.5"), counted("1/2 onion").grams)
        // No unsized carrot in the source: a medium one, 61 g.
        assertEquals(x("122"), counted("2 carrots").grams)
        assertEquals(x("144"), counted("2 large carrots").grams)
        assertEquals(x("119"), counted("1 red pepper, deseeded and sliced").grams)
        assertEquals(x("80"), counted("2 sticks celery").grams)
        // A range, half way: 2.5 cloves at 3 g.
        val garlic = counted("2-3 garlic cloves, crushed")
        assertEquals(x("7.5"), garlic.grams)
        assertEquals(setOf(Caveat.RANGE, Caveat.PORTION), garlic.caveats)
        // The juice of a lemon is what one yields: 48 g.
        assertEquals(listOf("lemon_juice", x("48")), counted("juice of 1 lemon").let { listOf(it.food!!.id, it.grams) })
        assertEquals(listOf("lime_juice", x("44")), counted("1 lime juiced").let { listOf(it.food!!.id, it.grams) })
        // A size the source doesn't have is not the nearest one.
        assertEquals(Gap.NEEDS_WEIGHT, gap("1 small tomato"))
        // FoodData Central's eggs are US grades, for an American recipe; a UK one's medium and large were weighed in the
        // UK. One of no stated size is not taken for a medium one, and nothing was weighed for a small one.
        assertEquals(x("103.008"), counted("2 medium eggs").grams)
        assertEquals(x("115.362"), counted("2 large eggs").grams)
        for (line in listOf("3 eggs", "2 small eggs", "2 extra large eggs")) assertEquals(Gap.NEEDS_WEIGHT, gap(line), line)
        assertEquals(x("150.9"), counted("3 eggs", UnitLocale.US).grams)
        assertEquals(x("100"), counted("2 large eggs", UnitLocale.US).grams)
        assertEquals(x("112"), counted("2 extra large eggs", UnitLocale.US).grams)
        // Nothing says what these weigh, and nothing is made up: a chicken breast least of all.
        val unweighed =
            listOf("2 chicken breasts", "2 chicken thighs", "2 new potatoes", "2 fillets salmon", "1 tin chickpeas, drained", "1 lemon")
        for (line in unweighed) {
            assertEquals(Gap.NEEDS_WEIGHT, gap(line), line)
        }
        // The shopping catalogue says an onion is 150 g, for buying them. That is not what was read.
        assertEquals(150.0, CatalogLoader.default.lookup("onion")!!.gramsEach!!.toDouble())
    }

    @Test
    fun aWeightTheRecipeGivesComesBeforeAnyTypicalOne() {
        // The recipe weighed its onion: 200 g as it comes, 0.90 of it edible (CoFID). Not USDA's 143 g.
        val onion = one("1 onion (about 200g)") as Outcome.Counted
        assertEquals(x("180"), onion.grams)
        assertEquals(setOf(Caveat.EDIBLE_PART), onion.caveats)
        assertNull(onion.portion)
        // Grams beside the spoons or the cup are the amount.
        val butter = one("2 tbsp (30g) butter") as Outcome.Counted
        assertEquals(x("30"), butter.grams)
        assertEquals(emptySet<Caveat>(), butter.caveats)
        assertEquals(x("120"), (one("1 cup (120g) plain flour", UnitLocale.US) as Outcome.Counted).grams)
        assertEquals(x("200"), (one("200g cherry tomatoes") as Outcome.Counted).grams)
        assertEquals(x("204"), (one("12 cherry tomatoes") as Outcome.Counted).grams)
        // And a weight you give comes before both.
        val recipe = lines("2 onions")
        val told = estimate(recipe, edits = NutritionEdits(lines = listOf(edit(estimate(recipe), 0) { it.copy(grams = "310") })))
        val yours = told.lines[0].outcome as Outcome.Counted
        assertEquals(x("310"), yours.grams)
        assertEquals(setOf(Caveat.CORRECTED), yours.caveats)
        assertNull(yours.portion)
    }

    @Test
    fun aTypicalWeightIsAlreadyTheEdiblePartAndNothingIsTakenOffItAgain() {
        // CoFID's edible proportion of an onion is 0.90 and of a carrot 0.71. USDA's weights are of the edible part.
        assertEquals(Figure.parse("0.90"), NutritionReferenceLoader.default.food("onion")!!.edibleProportion)
        assertEquals(x("286"), (one("2 onions") as Outcome.Counted).grams)
        assertEquals(Figure.parse("0.71"), NutritionReferenceLoader.default.food("carrot")!!.edibleProportion)
        assertEquals(x("122"), (one("2 carrots") as Outcome.Counted).grams)
        // Flesh only, against the flesh-only row: not the row weighed with skin and stone.
        val avocado = one("1 avocado") as Outcome.Counted
        assertEquals(listOf("avocado", x("136")), listOf(avocado.food!!.id, avocado.grams))
        assertEquals("banana", (one("2 bananas") as Outcome.Counted).food!!.id)
        // The recipe's own weight of whole things still is: bananas weighed in their skins, a squash with its peel.
        assertEquals("banana_with_skin", (one("2 bananas (about 150g each)") as Outcome.Counted).food!!.id)
        assertEquals(x("656"), (one("1 butternut squash (about 800g), peeled") as Outcome.Counted).grams)
    }

    @Test
    fun wholeThingsWithAWeightAreTurnedIntoWhatIsEaten() {
        // 800 g as it comes x 0.82 (CoFID's edible proportion) = 656 g; 36 x 6.56.
        val squash = one("1 butternut squash (about 800g), peeled") as Outcome.Counted
        assertEquals(x("656"), squash.grams)
        assertEquals(setOf(Caveat.EDIBLE_PART), squash.caveats)
        assertEquals(x("236.16"), kcal("1 butternut squash (about 800g), peeled"))
        // Bananas have figures weighed with their skins: 300 g x 0.51.
        val bananas = one("2 bananas (about 150g each)") as Outcome.Counted
        assertEquals("banana_with_skin", bananas.food!!.id)
        assertEquals(setOf(Caveat.WITH_WASTE), bananas.caveats)
        assertEquals(x("153"), kcal("2 bananas (about 150g each)"))
        // Each, or both? The line doesn't say.
        assertEquals(Gap.NEEDS_WEIGHT, gap("2 chicken breasts (about 300g)"))
        assertEquals(x("318"), kcal("2 chicken breasts (about 150g each)"))
        assertEquals(x("636"), kcal("4 skinless chicken breasts, about 600g total"))
        assertEquals(emptySet<Caveat>(), (one("2 chicken breasts (about 150g each)") as Outcome.Counted).caveats)
        // "2 x 150g": each, said by the recipe.
        assertEquals(x("318"), kcal("2 x 150g skinless free-range chicken breasts"))
        assertEquals(Gap.NEEDS_WEIGHT, gap("2 chicken breasts (300g)"))
        // A weight on its own is what goes in the pan.
        assertEquals(x("410"), kcal("500g potatoes, peeled and cubed"))
    }

    @Test
    fun weighedWithItsBones() {
        // Figures for a whole bird weighed with its bones: 1500 g x 1.31.
        val bird = one("1.5kg whole chicken") as Outcome.Counted
        assertEquals("chicken_whole_raw_with_bone", bird.food!!.id)
        assertEquals(setOf(Caveat.WITH_WASTE), bird.caveats)
        assertEquals(x("1965"), kcal("1.5kg whole chicken"))
        // Thighs on the bone: the table has them boned only, and the bone is not guessed away.
        val thighs = lines("1kg chicken thighs, bone in")
        val asked = estimate(thighs)
        assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, (asked.lines[0].outcome as Outcome.Unresolved).why)
        // You weighed the meat: 650 g x 1.09.
        val told = estimate(thighs, edits = NutritionEdits(lines = listOf(edit(asked, 0) { it.copy(grams = "650") })))
        assertEquals(x("708.5"), told.batch[Nutrient.ENERGY].amount)
        assertEquals("chicken_thigh_raw", (told.lines[0].outcome as Outcome.Counted).food!!.id)
    }

    @Test
    fun lemonJuiceIsNotALemonWhateverTheShoppingListBuys() {
        // On the list "lemon juice" is lemons. Eaten, it is juice: 30 ml at 244 g a cup, 7 kcal per 100 g.
        val juice = one("2 tbsp lemon juice") as Outcome.Counted
        assertEquals("lemon_juice", juice.food!!.id)
        assertEquals(setOf(Caveat.PORTION), juice.caveats)
        assertEquals("30.94", juice.grams!!.rounded(2).toPlainString())
        // The parser flags "juice of" for the shopping list. Read as juice, there is nothing left to ask.
        assertTrue(parser.parse("juice of 1 lemon").check)
        assertEquals(x("3.36"), kcal("juice of 1 lemon"))
        // The fruit itself has no typical weight here; the zest is not the fruit; orange juice is not an orange.
        assertEquals(Gap.NEEDS_WEIGHT, gap("1 lemon"))
        assertEquals(emptyList<Food>(), (one("zest of 1 lemon") as Outcome.Unresolved).candidates)
        assertEquals("orange_juice", (one("200ml orange juice") as Outcome.Counted).food!!.id)
    }

    @Test
    fun whatIsLeftOutIsListedAndIsNotCalledCompleteUntilYouSaySo() {
        val recipe =
            lines(
                "salt and pepper, to taste",
                "1 tsp ground cumin",
                "2-3 garlic cloves, crushed",
                "a pinch of salt",
                "500ml water",
                "50g parmesan, grated (optional)",
                "handful of fresh coriander, to serve",
                "crusty bread, to serve",
                "1 thumb-sized piece ginger",
                "sea salt and freshly ground black pepper",
                "2 tsp ground coriander",
                "100g cheddar",
            )
        val n = estimate(recipe)
        val why = n.lines.map { (it.outcome as? Outcome.NotCounted)?.why }
        assertEquals(
            listOf(
                Skip.SEASONING, Skip.SEASONING, null, Skip.NOTHING_IN_IT, Skip.NOTHING_IN_IT, Skip.OPTIONAL, Skip.TO_SERVE,
                Skip.TO_SERVE, Skip.SEASONING, Skip.SEASONING, Skip.SEASONING, null,
            ),
            why,
        )
        // Garlic by the clove has a weight now: 7.5 g, 7.35 kcal. With the cheddar's 416.
        assertEquals(x("423.35"), n.batch[Nutrient.ENERGY].amount)
        assertEquals(emptyList<LineNutrition>(), n.toReview)
        // Eight lines left out by the app. Salt and water are not among them: they are settled, being nothing.
        assertEquals(listOf(0, 1, 5, 6, 7, 8, 9, 10), n.omitted.map { it.index })
        assertEquals(listOf(3, 4), n.notCounted.filter { (it.outcome as Outcome.NotCounted).settled }.map { it.index })
        // So it is an estimate so far, and not a complete one: the bread alone could be half of it.
        assertEquals(Coverage.SO_FAR, n.coverage(Nutrient.ENERGY))
        assertFalse(n.complete(Nutrient.ENERGY))
        // One confirmation for all of them, said of this recipe as it is.
        val ok = NutritionEdits(agreed = n.omittedToken)
        val confirmed = estimate(recipe, edits = ok)
        assertTrue(confirmed.omittedConfirmed)
        assertEquals(emptyList<LineNutrition>(), confirmed.omitted)
        assertEquals(Coverage.COMPLETE, confirmed.coverage(Nutrient.ENERGY))
        assertEquals(n.batch, confirmed.batch)
        assertEquals(10, confirmed.notCounted.size)
        // The recipe changed: what was confirmed was another recipe's list.
        val changed = estimate(recipe.dropLast(1) + lines("150g cheddar"), edits = ok)
        assertFalse(changed.omittedConfirmed)
        assertEquals(Coverage.SO_FAR, changed.coverage(Nutrient.ENERGY))
        // A gap is a gap whatever was confirmed.
        val gap = recipe + lines("2 chicken breasts")
        assertEquals(Coverage.PARTIAL, estimate(gap, edits = NutritionEdits(agreed = estimate(gap).omittedToken)).coverage(Nutrient.ENERGY))
        // "Count it": the optional parmesan, 50 g x 4.15.
        val counted = estimate(recipe, edits = NutritionEdits(lines = listOf(edit(n, 5) { it.copy(include = true) })))
        assertEquals(x("630.85"), counted.batch[Nutrient.ENERGY].amount)
        // And a spice asked to be counted needs its weight like anything else.
        val cumin = estimate(recipe, edits = NutritionEdits(lines = listOf(edit(n, 1) { it.copy(include = true) })))
        assertEquals(Gap.NEEDS_WEIGHT, (cumin.lines[1].outcome as Outcome.Unresolved).why)
        // Each left out by you, one by one, is settled too, with nothing said about the rest.
        val one = estimate(lines("100g cheddar", "50g parmesan (optional)"))
        assertEquals(Coverage.SO_FAR, one.coverage(Nutrient.ENERGY))
        val notEaten = NutritionEdits(lines = listOf(edit(one, 1) { it.copy(excluded = true) }))
        val excluded = estimate(one.lines.map { it.line }, edits = notEaten)
        assertEquals(Coverage.COMPLETE, excluded.coverage(Nutrient.ENERGY))
    }

    @Test
    fun aSeasoningThatIsWeighedIsCountedAndAFigureItLacksIsUnknownNotSkipped() {
        // Weighed, and the table has its energy: 20 g of ginger at 44.
        assertEquals(x("8.8"), kcal("20g fresh ginger, grated"))
        // Five spice's energy is "N" in CoFID. Weighed, it is counted: its protein is known, and its energy is a gap.
        val paprika = estimate(lines("10g chinese five spice", "100g cheddar"))
        val line = paprika.lines[0].outcome as Outcome.Counted
        assertEquals(Share.Unknown, line.shares.getValue(Nutrient.ENERGY))
        assertEquals(x("0.95"), (line.shares.getValue(Nutrient.PROTEIN) as Share.Known).amount)
        assertEquals(Coverage.PARTIAL, paprika.coverage(Nutrient.ENERGY))
        assertEquals(Coverage.COMPLETE, paprika.coverage(Nutrient.PROTEIN))
        // Alone, there is no energy figure at all: none, which is not the same as nought.
        val alone = estimate(lines("10g chinese five spice"))
        assertEquals(Coverage.NONE, alone.coverage(Nutrient.ENERGY))
        assertEquals(NutrientTotal(Exact.ZERO, unknown = 1, traces = 0, known = 0), alone.batch[Nutrient.ENERGY])
        // A trace is something known: soy sauce's fat.
        val soy = estimate(lines("100g soy sauce"))
        assertEquals(NutrientTotal(Exact.ZERO, unknown = 0, traces = 1, known = 0), soy.batch[Nutrient.FAT])
        assertEquals(Coverage.COMPLETE, soy.coverage(Nutrient.FAT))
        // Not weighed, a spice is left out and listed; a pinch of anything too; bicarbonate of soda is all noughts.
        assertEquals(Skip.SEASONING, skip("2 tsp ground cumin"))
        assertEquals(Skip.A_PINCH, skip("1 pinch of sugar"))
        assertFalse(Skip.A_PINCH.settled || Skip.SEASONING.settled || Skip.OPTIONAL.settled || Skip.TO_SERVE.settled)
        assertEquals(Skip.NOTHING_IN_IT, skip("1 tsp bicarbonate of soda"))
        assertTrue(Skip.NOTHING_IN_IT.settled && Skip.EXCLUDED.settled)
        // "No need to peel" is not the peel.
        assertEquals(x("204"), kcal("600g carrots washed and coarsely grated (no need to peel)"))
    }

    @Test
    fun whatTheReaderWasUnsureOfIsAskedAndAGuessedAmountIsMarked() {
        assertEquals(Gap.ALTERNATIVE, gap("200g butter or margarine"))
        assertEquals(Gap.CHECK, gap("2 heaped tbsp plain flour"))
        assertEquals(Gap.CHECK, gap("1 large egg plus 1 egg yolk"))
        // You said which: 200 g of butter.
        val either = lines("200g butter or margarine")
        val asked = estimate(either)
        val told = estimate(either, edits = NutritionEdits(lines = listOf(edit(asked, 0) { it.copy(food = "butter") })))
        assertEquals(x("1488"), told.batch[Nutrient.ENERGY].amount)
        assertEquals(setOf(Caveat.CORRECTED), (told.lines[0].outcome as Outcome.Counted).caveats)
        // An amount the reader guessed is counted, and counted among the estimated ones.
        val guessed = estimate(listOf(parser.parse("150g cheddar").copy(estimated = true)))
        assertEquals(setOf(Caveat.AMOUNT_GUESSED), (guessed.lines[0].outcome as Outcome.Counted).caveats)
        assertEquals(1, guessed.estimatedAmounts)
        // An amount no recipe has.
        assertEquals(Gap.CHECK, gap("500kg plain flour"))
    }

    @Test
    fun aVariantTheTableDoesNotHaveIsAskedNotRoundedToTheNearest() {
        assertEquals(Gap.WHICH_FOOD, gap("500g lean beef mince (5% fat)"))
        assertEquals(x("1125"), kcal("500g beef mince"))
        assertEquals(x("650"), kcal("500g extra lean beef mince"))
        val milk = one("300ml milk") as Outcome.Unresolved
        assertEquals(Gap.WHICH_FOOD, milk.why)
        assertEquals(listOf("whole_milk", "semi_skimmed_milk", "skimmed_milk"), milk.candidates.map { it.id })
        assertEquals(
            listOf(
                "tuna_in_brine_drained",
                "tuna_in_oil_drained",
            ),
            (one("1 x 160g can tuna in spring water, drained") as Outcome.Unresolved).candidates.map {
                it.id
            },
        )
        assertEquals(Gap.WHICH_FOOD, gap("200g prawns"))
        assertEquals(x("136"), kcal("200g cooked prawns"))
        assertEquals(Gap.WHICH_FOOD, gap("2 tbsp light olive oil"))
        assertEquals(Gap.WHICH_FOOD, gap("100g smoked tofu"))
        // A brand is not a food in the table.
        assertEquals(Gap.UNKNOWN_FOOD, gap("400g Heinz baked beans"))
    }

    @Test
    fun withoutPortionsThereIsABatchAndNoPortion() {
        val n = estimate(chickenAndRice, servings = null)
        assertEquals(PortionsFrom.UNKNOWN, n.portionsFrom)
        assertNull(n.portions)
        assertNull(n.perPortion)
        assertEquals(x("1903.6179"), n.batch[Nutrient.ENERGY].amount)
        // A number of servings that isn't one is not a default of 1 either.
        assertNull(estimate(chickenAndRice, servings = 0).perPortion)
        assertNull(estimate(chickenAndRice, servings = -2).perPortion)
    }

    @Test
    fun theYieldYouConfirmIsWhatABatchIsDividedBy() {
        val n = estimate(chickenAndRice)
        val six = NutritionEdits(portions = PortionsEdit(n.recipe, "6"))
        val confirmed = estimate(chickenAndRice, edits = six)
        assertEquals(PortionsFrom.CONFIRMED, confirmed.portionsFrom)
        // 1903.6179 / 6
        assertEquals(Exact.of(31_726_965, 100_000), confirmed.perPortion!![Nutrient.ENERGY].amount)
        // The batch is the same: it is not a scaling of the recipe.
        assertEquals(n.batch, confirmed.batch)
        // It stands where the recipe says nothing, and half portions are portions.
        val unsaid = estimate(chickenAndRice, servings = null, edits = six)
        assertEquals(Exact.of(31_726_965, 100_000), unsaid.perPortion!![Nutrient.ENERGY].amount)
        val five = estimate(chickenAndRice, edits = NutritionEdits(portions = PortionsEdit(n.recipe, "4.5")))
        assertEquals(n.batch[Nutrient.ENERGY].amount / x("4.5"), five.perPortion!![Nutrient.ENERGY].amount)
        // Of this recipe as it is: with a line changed, it is the recipe's own number again.
        val changed = lines("600g chicken breast", "300g basmati rice", "2 tbsp olive oil", "400g tin chopped tomatoes")
        assertEquals(PortionsFrom.RECIPE, estimate(changed, edits = six).portionsFrom)
        // The same lines in another order are the same recipe.
        assertEquals(PortionsFrom.CONFIRMED, estimate(chickenAndRice.reversed(), edits = six).portionsFrom)
    }

    @Test
    fun yourCorrectionsOfFoodWeightAndLabel() {
        val recipe = lines("200g prawns", "2 chicken breasts", "1 jar tikka masala sauce", "1 tin coconut milk", "100g cheddar")
        val asked = estimate(recipe)
        assertEquals(4, asked.toReview.size)
        val edits =
            NutritionEdits(
                lines =
                    listOf(
                        edit(asked, 0) { it.copy(food = "prawns_cooked") },
                        edit(asked, 1) { it.copy(grams = "340") },
                        // The jar's label, per 100 g, and the 350 g of it used.
                        edit(asked, 2) { it.copy(grams = "350", label = LabelEdit(LabelBasis.PER_100G, "95", "1.5", "6", "8", "1.2")) },
                        // The tin's label per portion, two of them: no fat, carbohydrate or fibre typed.
                        edit(asked, 3) { it.copy(label = LabelEdit(LabelBasis.PER_PORTION, "180", "3", portions = "2")) },
                    ),
            )
        assertNull(edits.problem())
        val n = estimate(recipe, edits = edits)
        assertEquals(emptyList<LineNutrition>(), n.toReview)
        // 136 + 340 x 1.06 + 332.5 + 360 + 416
        assertEquals(x("1604.9"), n.batch[Nutrient.ENERGY].amount)
        // 32.4 + 81.6 + 5.25 + 6 + 25.4
        assertEquals(x("150.65"), n.batch[Nutrient.PROTEIN].amount)
        assertTrue(n.complete(Nutrient.ENERGY))
        // The tin's label gave no fat: the fat is short by it, and says so.
        assertEquals(1, n.batch[Nutrient.FAT].unknown)
        assertFalse(n.complete(Nutrient.FAT))
        val jar = n.lines[2].outcome as Outcome.Counted
        assertNull(jar.food)
        assertEquals(setOf(Caveat.LABEL, Caveat.CORRECTED), jar.caveats)
        assertEquals(x("4.2"), (jar.shares.getValue(Nutrient.FIBRE) as Share.Known).amount)
        // A label per 100 g on a line with no weight still needs the weight.
        val noWeight =
            estimate(
                recipe,
                edits = NutritionEdits(lines = listOf(edit(asked, 2) { it.copy(label = LabelEdit(LabelBasis.PER_100G, "95", "1.5")) })),
            )
        assertEquals(Gap.NEEDS_WEIGHT, (noWeight.lines[2].outcome as Outcome.Unresolved).why)
        // Not eaten: out of the sum, and not a gap.
        val without = estimate(recipe, edits = edits.with(edit(asked, 4) { it.copy(excluded = true) }))
        assertEquals(x("1188.9"), without.batch[Nutrient.ENERGY].amount)
        assertEquals(Skip.EXCLUDED, (without.lines[4].outcome as Outcome.NotCounted).why)
        assertTrue(without.complete(Nutrient.ENERGY))
    }

    @Test
    fun aCorrectionStaysWithTheLineItWasMadeAboutAndGoesNowhereElse() {
        val recipe = lines("2 chicken breasts", "300g basmati rice")
        val asked = estimate(recipe)
        val edits = NutritionEdits(lines = listOf(edit(asked, 0) { it.copy(grams = "340") }))
        assertEquals(x("1413.4"), estimate(recipe, edits = edits).batch[Nutrient.ENERGY].amount)

        fun applies(vararg changed: String) = estimate(lines(*changed), edits = edits).let { (it.lines[0].edit != null) to it.staleEdits }
        // Another copy of the recipe saying the same, and one with another line changed or the lines moved: it holds.
        assertEquals(true to 0, applies("2 chicken breasts", "300g basmati rice"))
        assertEquals(true to 0, applies("2 chicken breasts", "250g basmati rice", "1 onion"))
        assertEquals(1, estimate(lines("300g basmati rice", "2 chicken breasts"), edits = edits).lines.count { it.edit != null })
        // The amount, the name, the state or the note changed: it is not about this line any more.
        for (now in listOf(
            "3 chicken breasts",
            "2 chicken thighs",
            "2 cooked chicken breasts",
            "2 chicken breasts, skin on",
            "2 large chicken breasts",
        )) {
            assertEquals(false to 1, applies(now, "300g basmati rice"), now)
        }
        // Read in American cups it is another recipe.
        assertNull(estimate(recipe, edits = edits, locale = UnitLocale.US).lines[0].edit)
        // Under another heading it is another line.
        assertNull(estimate(lines("For the filling:", "2 chicken breasts"), edits = edits).lines[0].edit)
    }

    @Test
    fun ofTwoLinesThatSayTheSameACorrectionIsNeverGuessedAcross() {
        val twice = lines("2 chicken breasts", "300g basmati rice", "2 chicken breasts")
        val asked = estimate(twice)
        val second = NutritionEdits(lines = listOf(edit(asked, 2) { it.copy(grams = "400") }))
        val n = estimate(twice, edits = second)
        assertNull(n.lines[0].edit)
        assertEquals("400", n.lines[2].edit?.grams)
        assertEquals(Gap.NEEDS_WEIGHT, (n.lines[0].outcome as Outcome.Unresolved).why)
        // One of the two taken out: which is left? Neither keeps it, whichever it was said of.
        val first = NutritionEdits(lines = listOf(edit(asked, 0) { it.copy(grams = "400") }))
        for (edits in listOf(first, second)) {
            val one = estimate(lines("2 chicken breasts", "300g basmati rice"), edits = edits)
            assertNull(one.lines[0].edit)
            assertEquals(1, one.staleEdits)
        }
        // A third added the same.
        assertEquals(
            3,
            estimate(lines("2 chicken breasts", "2 chicken breasts", "2 chicken breasts"), edits = second).lines.count {
                it.edit == null
            },
        )
    }

    @Test
    fun valuesThatCannotBeRightAreRefused() {
        fun label(
            per: LabelBasis = LabelBasis.PER_100G,
            kcal: String = "100",
            protein: String = "5",
            fat: String? = null,
            carbohydrate: String? = null,
            fibre: String? = null,
            portions: String? = null,
        ) = LabelEdit(per, kcal, protein, fat, carbohydrate, fibre, portions).problem()
        assertNull(label())
        assertNull(label(kcal = "899", protein = "0", fat = "99.9", carbohydrate = "0"))
        assertNull(label(kcal = "744", protein = "0.6", fat = "82.2", carbohydrate = "0.6", fibre = "0"))
        assertNull(label(LabelBasis.PER_PORTION, kcal = "450", protein = "30", fat = "12", carbohydrate = "50", portions = "1.5"))
        for (bad in listOf("-5", "NaN", "Infinity", "1e3", "12,5", "", "abc", "1.23456")) {
            assertEquals("A figure isn't a number", label(kcal = bad), bad)
            assertEquals("A figure isn't a number", label(fat = bad), bad)
        }
        assertEquals("More than 900 kcal in 100 g", label(kcal = "950"))
        assertEquals("More than 100 g in 100 g", label(protein = "60", fat = "30", carbohydrate = "20"))
        // 50 g of fat is 450 kcal; 20 is a slip.
        assertEquals(
            "Too few kcal for that protein, fat and carbohydrate",
            label(kcal = "20", protein = "5", fat = "50", carbohydrate = "5"),
        )
        // 10 g protein, 5 g fat, 10 g carbohydrate is 125 kcal; if all the rest were alcohol, 650.
        assertEquals(
            "Too many kcal for that protein, fat and carbohydrate",
            label(kcal = "800", protein = "10", fat = "5", carbohydrate = "10"),
        )
        assertEquals("How many portions went in?", label(LabelBasis.PER_PORTION))
        assertEquals("Portions out of range", label(LabelBasis.PER_PORTION, portions = "0"))
        assertEquals("Portions out of range", label(LabelBasis.PER_PORTION, portions = "101"))
        assertEquals("Too much for one portion", label(LabelBasis.PER_PORTION, kcal = "5001", portions = "1"))
        assertEquals("Portions go with figures per portion", label(portions = "2"))

        val hash = "0123456789abcdef0123456789abcdef"
        assertNull(LineEdit(hash, grams = "248.5").problem())
        for (grams in listOf(
            "0",
            "-1",
            "100001",
            "1e9",
            "NaN",
            "",
        )) assertEquals("A weight out of range", LineEdit(hash, grams = grams).problem(), grams)
        assertEquals("Left out, and counted", LineEdit(hash, excluded = true, grams = "10").problem())
        assertEquals(
            "A label, and a food from the table",
            LineEdit(hash, food = "butter", label = LabelEdit(LabelBasis.PER_100G, "100", "5")).problem(),
        )
        assertEquals("A line that isn't one", LineEdit("xyz").problem())
        assertEquals("A line that isn't one", LineEdit(hash, nth = 2, of = 2).problem())
        assertEquals("Portions out of range", PortionsEdit(hash, "0").problem())
        assertEquals("Portions out of range", PortionsEdit(hash, "1001").problem())
        assertEquals("Portions out of range", PortionsEdit("short", "4").problem())
        assertEquals(
            "A line corrected twice",
            NutritionEdits(lines = listOf(LineEdit(hash, grams = "1"), LineEdit(hash, grams = "2"))).problem(),
        )
        assertEquals("A version this app doesn't know", NutritionEdits(v = 2).problem())
    }

    @Test
    fun aBadCorrectionIsNotUsedAndNeverBreaksTheSum() {
        val recipe = lines("2 chicken breasts", "100g cheddar")
        val asked = estimate(recipe)
        val bad =
            NutritionEdits(
                lines =
                    listOf(
                        edit(asked, 0) { it.copy(grams = "-340") },
                        edit(asked, 1) { it.copy(label = LabelEdit(LabelBasis.PER_100G, "9999", "5")) },
                    ),
                portions = PortionsEdit(asked.recipe, "0"),
            )
        val n = estimate(recipe, edits = bad)
        assertEquals(asked.batch, n.batch)
        assertEquals(asked.portions, n.portions)
        assertEquals(2, n.staleEdits)
        // A food that is not in the table (a later table dropped it): asked again, not counted as something else.
        val gone = estimate(recipe, edits = NutritionEdits(lines = listOf(edit(asked, 0) { it.copy(food = "dodo_breast", grams = "340") })))
        assertEquals(Gap.UNKNOWN_FOOD, (gone.lines[0].outcome as Outcome.Unresolved).why)
    }

    @Test
    fun whatIsKeptReadsBackTheSameAndRubbishReadsAsNothingKept() {
        val asked = estimate(chickenAndRice)
        val edits =
            NutritionEdits(
                lines =
                    listOf(
                        edit(asked, 0) { it.copy(food = "chicken_thigh_raw", grams = "480.5") },
                        edit(asked, 2) { it.copy(excluded = true) },
                        edit(asked, 3) { it.copy(grams = "400", label = LabelEdit(LabelBasis.PER_100G, "21", "1.2", "0.1", "3.9", "0.9")) },
                    ),
                portions = PortionsEdit(asked.recipe, "5"),
                agreed = asked.recipe,
            )
        assertEquals(edits, NutritionEdits.decode(edits.encode()))
        assertEquals(estimate(chickenAndRice, edits = edits), estimate(chickenAndRice, edits = NutritionEdits.decode(edits.encode())!!))
        assertEquals(NutritionEdits.NONE, NutritionEdits.decode(null))
        assertEquals(NutritionEdits.NONE, NutritionEdits.decode("  "))
        for (bad in listOf(
            "{",
            "[]",
            "null",
            "\"x\"",
            """{"v":2}""",
            """{"lines":[{"line":"zz"}]}""",
            """{"lines":[{"line":"0123456789abcdef0123456789abcdef","grams":"-1"}]}""",
        )) {
            assertNull(NutritionEdits.decode(bad), bad)
        }
        assertNull(NutritionEdits.decode("{" + " ".repeat(NutritionEdits.MAX_JSON) + "}"))
        // A key a later version adds is not a reason to lose the rest.
        assertEquals(NutritionEdits.NONE, NutritionEdits.decode("""{"v":1,"somethingNew":true}"""))
        // An empty correction is no correction.
        val bare = edits.copy(portions = null, agreed = null).without(asked.lines[0].key).without(asked.lines[2].key)
        assertEquals(NutritionEdits.NONE, bare.with(edit(asked, 3) { it }))
    }

    @Test
    fun aRecipeIsKnownByWhatItsLinesSayNotByWhichCopyItIs() {
        val a = lines("500g chicken breast", "For the rice:", "300g basmati rice")
        val b = lines("500g chicken breast", "For the rice:", "300g basmati rice")
        assertEquals(RecipeIdentity.keys(a, UnitLocale.METRIC), RecipeIdentity.keys(b, UnitLocale.METRIC))
        assertEquals(RecipeIdentity.recipeHash(a, UnitLocale.METRIC), RecipeIdentity.recipeHash(b, UnitLocale.METRIC))
        // Which line of the page it was read from, and how sure the reader was, are not what it says.
        val moved = a.map { it.copy(sourceLine = 40, check = true, checkReason = "x", estimated = true) }
        assertEquals(RecipeIdentity.keys(a, UnitLocale.METRIC), RecipeIdentity.keys(moved, UnitLocale.METRIC))
        assertEquals(32, RecipeIdentity.lineHash(a[0], UnitLocale.METRIC).length)
        val changed = lines("500g chicken breast", "For the rice:", "350g basmati rice")
        assertEquals(RecipeIdentity.lineHash(a[0], UnitLocale.METRIC), RecipeIdentity.lineHash(changed[0], UnitLocale.METRIC))
        assertFalse(RecipeIdentity.lineHash(a[1], UnitLocale.METRIC) == RecipeIdentity.lineHash(changed[1], UnitLocale.METRIC))
        assertFalse(RecipeIdentity.recipeHash(a, UnitLocale.METRIC) == RecipeIdentity.recipeHash(changed, UnitLocale.METRIC))
        assertFalse(RecipeIdentity.recipeHash(a, UnitLocale.METRIC) == RecipeIdentity.recipeHash(a, UnitLocale.US))
    }

    @Test
    fun anAgreementToWhatIsLeftOutIsToThatExactListAndNoOther() {
        val recipe = lines("100g cheddar", "1 tsp ground cumin", "50g parmesan, grated (optional)", "2 chicken breasts")
        val n = estimate(recipe)
        assertEquals(listOf(1, 2), n.omitted.map { it.index })
        // The parmesan is not eaten (you said so): settled, and only the cumin is left out by the app.
        val notEaten = edit(n, 2) { it.copy(excluded = true) }
        val one = estimate(recipe, edits = NutritionEdits(lines = listOf(notEaten)))
        assertEquals(listOf(1), one.omitted.map { it.index })
        assertNotEquals(n.omittedToken, one.omittedToken)
        // Agreed, to that list of one.
        val agreed = NutritionEdits(lines = listOf(notEaten), agreed = one.omittedToken)
        val settled = estimate(recipe, edits = agreed)
        assertTrue(settled.omittedConfirmed)
        assertEquals(emptyList<LineNutrition>(), settled.omitted)
        // It holds through a correction that changes nothing about what is left out: the chicken weighed.
        val weighed = estimate(recipe, edits = agreed.with(edit(n, 3) { it.copy(grams = "300") }))
        assertTrue(weighed.omittedConfirmed)
        assertEquals(Coverage.COMPLETE, weighed.coverage(Nutrient.ENERGY))
        // "Not eaten" taken back: the parmesan is left out by the app now, and nobody agreed to that. The list is
        // asked again, the cumin with it; the old agreement stays kept and unused.
        val reset = estimate(recipe, edits = agreed.without(n.lines[2].key))
        assertFalse(reset.omittedConfirmed)
        assertEquals(listOf(1, 2), reset.omitted.map { it.index })
        assertEquals(n.omittedToken, reset.omittedToken)
        assertEquals(Coverage.PARTIAL, reset.coverage(Nutrient.ENERGY))
        // And the other way: both agreed to, then the parmesan counted after all. One fewer is another list too.
        val both = NutritionEdits(agreed = n.omittedToken)
        assertTrue(estimate(recipe, edits = both).omittedConfirmed)
        assertFalse(estimate(recipe, edits = both.with(edit(n, 2) { it.copy(include = true) })).omittedConfirmed)
        // The recipe edited: the cumin line is the same line, in another recipe.
        val edited = lines("150g cheddar", "1 tsp ground cumin", "50g parmesan, grated (optional)", "2 potatoes")
        assertFalse(estimate(edited, edits = both).omittedConfirmed)
        // A new food table: it may read a line another way, so what it leaves out is shown again.
        val text = NutritionReferenceLoader::class.java.getResourceAsStream("/nutrition/reference.tsv")!!.bufferedReader().readText()
        val next = NutritionReference.parse(text.replace(Regex("#version\\t\\S+"), "#version\tcofid2021-next"))
        val later = NutritionCalculator(next).estimate(recipe, UnitLocale.METRIC, 4, both)
        assertEquals("cofid2021-next", later.referenceVersion)
        assertEquals(listOf(1, 2), later.omitted.map { it.index })
        assertFalse(later.omittedConfirmed)
        assertNotEquals(n.omittedToken, later.omittedToken)
        // Nothing left out: nothing to agree to, and an agreement kept from before is not one.
        val none = estimate(lines("100g cheddar"), edits = both)
        assertNull(none.omittedToken)
        assertFalse(none.omittedConfirmed)
    }

    @Test
    fun whatAnAgreementIsKnownByChangesWithTheLinesTheirReasonsTheRecipeAndTheTable() {
        val a = LineKey("0123456789abcdef0123456789abcdef", 0, 1)
        val b = LineKey("fedcba9876543210fedcba9876543210", 0, 1)
        val recipe = "00112233445566778899aabbccddeeff"
        val base = RecipeIdentity.omittedHash(recipe, "v1", listOf(a to "SEASONING", b to "OPTIONAL"))
        assertEquals(32, base.length)
        // The order they are listed in is not what was agreed to.
        assertEquals(base, RecipeIdentity.omittedHash(recipe, "v1", listOf(b to "OPTIONAL", a to "SEASONING")))
        val others =
            listOf(
                RecipeIdentity.omittedHash(recipe, "v1", listOf(a to "SEASONING")),
                RecipeIdentity.omittedHash(recipe, "v1", listOf(a to "SEASONING", b to "TO_SERVE")),
                RecipeIdentity.omittedHash(recipe, "v1", listOf(a to "SEASONING", b.copy(nth = 1, of = 2) to "OPTIONAL")),
                RecipeIdentity.omittedHash(recipe, "v2", listOf(a to "SEASONING", b to "OPTIONAL")),
                RecipeIdentity.omittedHash(recipe.reversed(), "v1", listOf(a to "SEASONING", b to "OPTIONAL")),
            )
        assertEquals(5, (others + base).toSet().size - 1)
        // Kept as text: only something that could be one is kept at all.
        assertNull(NutritionEdits(agreed = base).problem())
        for (bad in listOf("", "yes", recipe.uppercase(), "$recipe ", "../../x")) {
            assertEquals("An agreement to no list", NutritionEdits(agreed = bad).problem(), bad)
        }
        // What an earlier draft kept under another name is not an agreement, and is no reason to lose the rest.
        val old = NutritionEdits.decode("""{"v":1,"omitted":"$recipe","portions":{"recipe":"$recipe","portions":"5"}}""")!!
        assertNull(old.agreed)
        assertEquals("5", old.portions?.portions)
    }

    @Test
    fun aSeasoningTheRecipeWeighsIsAskedAboutLikeAnyOtherLine() {
        // Weighed, and one of two: a question, not paprika counted on the quiet.
        val either = one("10g paprika or cayenne pepper") as Outcome.Unresolved
        assertEquals(Gap.ALTERNATIVE, either.why)
        assertEquals(Gap.ALTERNATIVE, gap("15g fresh coriander or parsley"))
        // Weighed, and which mustard? A question, not left out.
        val which = one("10g mustard") as Outcome.Unresolved
        assertEquals(Gap.WHICH_FOOD, which.why)
        assertEquals(listOf("mustard", "wholegrain_mustard"), which.candidates.map { it.id })
        // The same doubts with no weight are not worth a question: left out, and listed.
        assertEquals(Skip.SEASONING, skip("1 tsp mustard"))
        assertEquals(Skip.SEASONING, skip("salt and pepper, to taste"))
        assertEquals(Skip.SEASONING, skip("2 garlic cloves or 1 tsp garlic granules"))
        // So a recipe with a weighed doubt in it is partial, never complete.
        val n = estimate(lines("100g cheddar", "10g paprika or cayenne pepper"))
        assertEquals(1, n.toReview.size)
        assertEquals(Coverage.PARTIAL, n.coverage(Nutrient.ENERGY))
        // An amount the reader guessed says so, weighed or by the clove.
        val ginger = estimate(listOf(parser.parse("20g fresh ginger").copy(estimated = true))).lines[0].outcome as Outcome.Counted
        assertEquals(setOf(Caveat.AMOUNT_GUESSED), ginger.caveats)
        val cloves = estimate(listOf(parser.parse("2 garlic cloves").copy(estimated = true))).lines[0].outcome as Outcome.Counted
        assertEquals(setOf(Caveat.PORTION, Caveat.AMOUNT_GUESSED), cloves.caveats)
        assertEquals(1, estimate(listOf(parser.parse("20g fresh ginger").copy(estimated = true))).estimatedAmounts)
        // Weighed as it comes: the edible part, by CoFID's proportion for it (0.87 of a chilli).
        val chilli = one("1 red chilli (about 15g)") as Outcome.Counted
        assertEquals(x("13.05"), chilli.grams)
        assertEquals(setOf(Caveat.EDIBLE_PART), chilli.caveats)
        // Weighed, with no figures at all in the table: counted, every nutrient unknown, and nothing made up.
        val flakes = estimate(lines("5g chilli flakes"))
        assertEquals(1, flakes.counted.size)
        for (nutrient in Nutrient.entries) assertEquals(Coverage.NONE, flakes.coverage(nutrient), nutrient.name)
        // "Chillies" are chillies: 30 g as they come, 0.87 of it eaten, at 26 kcal.
        assertEquals(x("6.786"), kcal("2 x 15g red chillies"))
    }
}
