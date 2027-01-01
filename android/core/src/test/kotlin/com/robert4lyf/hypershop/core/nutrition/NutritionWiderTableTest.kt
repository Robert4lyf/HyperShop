package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.ParsedIngredient
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Stage 4E: a wider food table (more of CoFID; USDA FoodData Central where CoFID has no row or no figures), spoon
 * weights for dried herbs and spices, UK measured weights for some produce, and "A or B" lines that are chosen, never
 * added up and never guessed. The first test is the recipe this was done for, by the lines that were visible on its
 * review; the rest hold each rule to one thing it must and one thing it must not do.
 */
class NutritionWiderTableTest {
    private val parser = RuleParser()
    private val ref = NutritionReferenceLoader.default
    private val calc = NutritionCalculator()

    private fun x(s: String) = Exact.parseCell(s)!!

    private fun lines(vararg text: String) = parser.parseLines(text.toList())

    private fun estimate(
        recipe: List<ParsedIngredient>,
        edits: NutritionEdits = NutritionEdits.NONE,
        usual: Usual = Usual.NONE,
        locale: UnitLocale = UnitLocale.METRIC,
        servings: Int? = 4,
    ) = calc.estimate(recipe, locale, servings, edits, usual)

    private fun one(
        text: String,
        locale: UnitLocale = UnitLocale.METRIC,
    ) = estimate(lines(text), locale = locale).lines.single()

    private fun counted(
        text: String,
        locale: UnitLocale = UnitLocale.METRIC,
    ) = one(text, locale).outcome as Outcome.Counted

    private fun asked(
        text: String,
        locale: UnitLocale = UnitLocale.METRIC,
    ) = one(text, locale).outcome as Outcome.Unresolved

    private fun edit(
        n: RecipeNutrition,
        i: Int,
        change: (LineEdit) -> LineEdit,
    ) = n.lines[i].key.let { change(LineEdit(line = it.hash, nth = it.nth, of = it.of)) }

    private fun known(
        o: Outcome,
        n: Nutrient,
    ) = ((o as Outcome.Counted).shares.getValue(n) as Share.Known).amount

    /** The ten lines that were visible on the recipe's review: five asked, four counted, one of the eight left out. */
    private val chilli =
        lines(
            "4 boneless, skinless chicken thighs",
            "3 tbsp chipotle in adobo or 1 tsp chipotle paste",
            "350g passata",
            "½ chicken stock shot or cube",
            "400g can black beans drained but not rinsed",
            "2 tbsp sunflower oil",
            "2 onions sliced",
            "3 garlic cloves finely chopped",
            "½ lime juiced",
            "1 tbsp oregano",
        )

    @Test
    fun theChilliAsItIsReadBeforeAnythingIsSaid() {
        val n = estimate(chilli)
        // Passata is a food now, and a tablespoon of oregano is weighed: six counted where there were four.
        assertEquals(listOf(2, 5, 6, 7, 8, 9), n.counted.map { it.index })
        assertEquals(listOf(0, 1, 3, 4), n.toReview.map { it.index })
        assertEquals(emptyList<Int>(), n.omitted.map { it.index })
        // Thighs: the food is known and nothing measured in the UK says what one weighs. Not an American bird's 149 g.
        val thighs = n.lines[0].outcome as Outcome.Unresolved
        assertEquals(listOf(Gap.NEEDS_WEIGHT, "chicken_thigh_raw"), listOf(thighs.why, thighs.food?.id))
        assertTrue(n.lines[0].memory.weight!!.learnable)
        // Chipotle and the stock: one of two, each side with its own amount, and neither taken.
        val chipotle = n.lines[1].outcome as Outcome.Unresolved
        assertEquals(Gap.ALTERNATIVE, chipotle.why)
        assertEquals(listOf("3 tbsp chipotle in adobo", "1 tsp chipotle paste"), chipotle.choices.map { it.text })
        val stock = n.lines[3].outcome as Outcome.Unresolved
        assertEquals(Gap.ALTERNATIVE, stock.why)
        assertEquals(listOf("½ chicken stock shot", "½ chicken stock cube"), stock.choices.map { it.text })
        // A 400 g can is the can, liquid and all: black beans have no sourced drained proportion, so it is asked.
        val beans = n.lines[4].outcome as Outcome.Unresolved
        assertEquals(listOf(Gap.NEEDS_EDIBLE_WEIGHT, "black_beans_canned_drained"), listOf(beans.why, beans.food?.id))
        // Passata is FoodData Central's sieved tomato, at its own figures: 350 g at 34.76031875 kcal.
        val passata = n.lines[2].outcome as Outcome.Counted
        assertEquals(listOf("passata", "2685582", FoodSource.FDC), passata.food!!.let { listOf(it.id, it.fdcId, it.source) })
        assertEquals(x("121.661115625"), known(passata, Nutrient.ENERGY))
        assertEquals(emptySet<Caveat>(), passata.caveats)
        // Oregano: a tablespoon of dried leaves, by the source's teaspoon of leaves (1 g) and the spoons' millilitres.
        val oregano = n.lines[9].outcome as Outcome.Counted
        assertEquals("spice_oregano", oregano.food!!.id)
        assertEquals(setOf(Caveat.PORTION), oregano.caveats)
        assertEquals("3.04", oregano.grams!!.rounded(2).toPlainString())
        assertEquals("171328", oregano.portion!!.fdcId)
        // It is partial, and says so; nothing of the four asked is in the sum.
        assertEquals(Coverage.PARTIAL, n.coverage(Nutrient.ENERGY))
        assertEquals(n.counted.map { known(it.outcome, Nutrient.ENERGY) }.sum(), n.batch[Nutrient.ENERGY].amount)
    }

    @Test
    fun theChilliOnceEachQuestionIsAnswered() {
        val before = estimate(chilli)
        val said =
            NutritionEdits(
                lines =
                    listOf(
                        // Four thighs weighed 400 g; the tin says 240 g drained; the paste and the cube were what was used.
                        edit(before, 0) { it.copy(grams = "400") },
                        edit(before, 1) { it.copy(option = "1 tsp chipotle paste") },
                        edit(before, 3) { it.copy(option = "½ chicken stock cube") },
                        edit(before, 4) { it.copy(grams = "240") },
                    ),
            )
        assertNull(said.problem())
        val n = estimate(chilli, NutritionEdits.decode(said.encode())!!)
        // Thighs: 400 g of dark meat at 109 kcal and 20.9 g protein.
        assertEquals(listOf(x("436"), x("83.6")), listOf(Nutrient.ENERGY, Nutrient.PROTEIN).map { known(n.lines[0].outcome, it) })
        // The beans are the 240 g the label gives: not drained again.
        val beans = n.lines[4].outcome as Outcome.Counted
        assertEquals(x("240"), beans.grams)
        assertEquals(setOf(Caveat.CORRECTED), beans.caveats)
        assertEquals(x("276.677592"), known(beans, Nutrient.ENERGY))
        assertEquals(x("16.59"), known(beans, Nutrient.PROTEIN))
        // Chosen, the paste is the paste: its own teaspoon, and still not a food the table has. Never the 3 tbsp.
        val paste = n.lines[1]
        assertEquals("1 tsp chipotle paste", paste.option?.text)
        assertEquals(Gap.UNKNOWN_FOOD, (paste.outcome as Outcome.Unresolved).why)
        assertEquals("chipotle paste", paste.option!!.line.name)
        // Chosen, half a stock cube is a seasoning with no weight: left out and listed, not counted on the quiet.
        assertEquals(Skip.SEASONING, (n.lines[3].outcome as Outcome.NotCounted).why)
        assertEquals(listOf(3), n.omitted.map { it.index })
        assertEquals(listOf(1), n.toReview.map { it.index })
        assertEquals(Coverage.PARTIAL, n.coverage(Nutrient.ENERGY))
        // The paste from its pack (10 kcal in the teaspoon) and the list agreed: now it is all there, and says "About".
        val labelled =
            said.with(
                edit(before, 1) { it.copy(label = LabelEdit(LabelBasis.PER_PORTION, "10", "0.3", "0.2", "1.5", "0.5", "1")) },
            )
        val agreed = labelled.copy(agreed = estimate(chilli, labelled).omittedToken)
        val whole = estimate(chilli, agreed)
        assertEquals(emptyList<Int>(), whole.toReview.map { it.index })
        assertEquals(Coverage.COMPLETE, whole.coverage(Nutrient.ENERGY))
        assertEquals(Coverage.COMPLETE, whole.coverage(Nutrient.PROTEIN))
        // The sum is the lines', exactly, and a portion is a quarter of it.
        val energy = whole.counted.map { known(it.outcome, Nutrient.ENERGY) }.sum()
        assertEquals(energy, whole.batch[Nutrient.ENERGY].amount)
        assertEquals(energy / Exact.of(4), whole.perPortion!![Nutrient.ENERGY].amount)
        // 436 (thighs) + 10 (paste) + 121.66 (passata) + 276.68 (beans) + 248.06 (oil) + 100.1 (onions) + 8.82 (garlic)
        // + 1.98 (lime juice) + 8.06 (oregano).
        assertEquals("1211.4", energy.rounded(1).toPlainString())
        assertEquals("303", whole.perPortion!![Nutrient.ENERGY].amount.rounded().toPlainString())
        assertEquals("27.5", whole.perPortion!![Nutrient.PROTEIN].amount.rounded(1).toPlainString())
    }

    @Test
    fun aFoodFromFoodDataCentralIsReadByItsOwnRules() {
        // Carbohydrate "by difference" has the fibre in it: taken out, and never divided by CoFID's 1.05 or 1.10.
        val passata = ref.food("passata")!!
        assertEquals(Figure.Amount(x("8.036875")), passata.carbohydrateByDifference)
        assertEquals(Figure.Amount(x("6.065875")), passata.carbohydrate)
        assertEquals(Figure.Amount(x("1.971")), passata.fibre)
        val beans = ref.food("black_beans_canned_drained")!!
        assertEquals(Figure.Amount(x("13.1255")), beans.carbohydrate)
        assertEquals(Figure.Amount(x("6.688")), beans.fibre)
        assertEquals(Figure.Amount(x("115.28233")), beans.energyKcal)
        // CoFID's own are read as they always were: tomato puree's 12.9 as monosaccharide is 12.9 / 1.05 by weight.
        val puree = ref.food("tomato_puree")!!
        assertEquals(FoodSource.COFID, puree.source)
        assertEquals(Figure.Amount(x("12.9") / x("1.05")), puree.carbohydrate)
        assertEquals(Figure.Amount(x("4.7")), puree.fibre)
        // No fibre figure: nothing to take out, so its carbohydrate is not known. Its energy is. Neither is a nought.
        val balsamic = ref.food("balsamic_vinegar")!!
        assertEquals(Figure.Missing, balsamic.fibre)
        assertEquals(Figure.NotKnown, balsamic.carbohydrate)
        assertEquals(Figure.Amount(x("88")), balsamic.energyKcal)
        val spoon = estimate(lines("1 tbsp balsamic vinegar", "100g cheddar"))
        assertEquals(Coverage.COMPLETE, spoon.coverage(Nutrient.ENERGY))
        assertEquals(Coverage.PARTIAL, spoon.coverage(Nutrient.CARBOHYDRATE))
        assertEquals(Coverage.PARTIAL, spoon.coverage(Nutrient.FIBRE))
        // A nought the source measured is a nought: avocado oil's protein. That is not the same as having no figure.
        val oil = ref.food("avocado_oil")!!
        assertEquals(Figure.Amount(Exact.ZERO), oil.protein)
        assertEquals(Figure.Amount(Exact.ZERO), oil.carbohydrate)
        assertNotEquals(Figure.Missing, oil.fibre)
        // Every such food names its row, and no CoFID cell is borrowed for it.
        for (f in ref.foods.filter { it.source == FoodSource.FDC }) {
            val cofidOnly = listOf(f.carbohydrateMonosaccharide, f.fibreAoac, f.edibleProportion)
            assertEquals(listOf(Figure.Missing, Figure.Missing, Figure.Missing), cofidOnly, f.id)
            assertNull(f.density, f.id)
        }
    }

    @Test
    fun namesThatLookAlikeAreDifferentFoods() {
        // Passata is sieved tomato; tomato puree and paste are the concentrate.
        assertEquals("passata", counted("350g passata").food!!.id)
        assertEquals("tomato_puree", counted("50g tomato puree").food!!.id)
        assertEquals("tomato_puree", counted("50g tomato paste").food!!.id)
        assertEquals("canned_tomatoes", counted("400g chopped tomatoes").food!!.id)
        // Black beans are not black-eyed beans, whichever way the eye is spelt.
        assertEquals("black_beans_dried", counted("200g dried black beans").food!!.id)
        for (text in listOf("200g dried black-eyed beans", "200g dried black eyed peas", "200g dried blackeye beans")) {
            assertEquals("black_eyed_beans_dried", counted(text).food!!.id, text)
        }
        // Dried, cooked and tinned are three foods, and a line that doesn't say which is asked.
        assertEquals("black_beans_boiled", counted("200g cooked black beans").food!!.id)
        assertEquals(Gap.WHICH_FOOD, asked("200g black beans").why)
        assertEquals(
            listOf("black_beans_canned_drained", "black_beans_dried", "black_beans_boiled"),
            asked("200g black beans").candidates.map { it.id },
        )
        // Soured cream is not double cream; American heavy cream is neither.
        assertEquals("soured_cream", counted("100g soured cream").food!!.id)
        assertEquals("heavy_cream", counted("100g heavy cream").food!!.id)
        assertEquals("double_cream", counted("100g double cream").food!!.id)
        // A word that makes it another food still has to be a name the table has.
        assertEquals(Gap.WHICH_FOOD, asked("350g smoked passata").why)
        assertEquals(Gap.UNKNOWN_FOOD, asked("3 tbsp chipotle in adobo").why)
    }

    @Test
    fun aDrainedWeightIsNotDrainedAgainAndACanIsNotItsContents() {
        // "Drained" straight after the weight is a weight of what was drained: as it is.
        val stated = counted("240g drained chickpeas")
        assertEquals(listOf(x("240"), emptySet<Caveat>()), listOf(stated.grams, stated.caveats))
        assertEquals(x("240"), counted("240g drained black beans").grams)
        // A can's weight is the can's: drained by CoFID's own proportion for that food (chickpeas, 0.62), once.
        val can = counted("400g can chickpeas, drained")
        assertEquals(listOf(x("248"), setOf(Caveat.DRAINED)), listOf(can.grams, can.caveats))
        assertEquals(x("248"), counted("1 x 400g tin chickpeas").grams)
        // The label's drained weight on the line is used as it is.
        assertEquals(x("240"), counted("400g tin chickpeas (240g drained weight)").grams)
        // No sourced proportion for the food: the can is asked about, and kidney beans' is not borrowed.
        for (text in listOf("400g can black beans", "1 x 400g tin black beans, drained", "400g tin pinto beans, drained and rinsed")) {
            assertEquals(Gap.NEEDS_EDIBLE_WEIGHT, asked(text).why, text)
        }
        assertEquals(Figure.Missing, ref.food("black_beans_canned_drained")!!.edibleProportion)
        // Whole contents are the whole can: baked beans in their sauce.
        assertEquals(x("415"), counted("415g tin baked beans").grams)
    }

    @Test
    fun oneOfTwoIsChosenNeverAddedAndNeverGuessed() {
        val recipe = lines("1 lemon, juiced, or 2 tbsp lemon juice", "100g cheddar")
        val n = estimate(recipe)
        val either = n.lines[0].outcome as Outcome.Unresolved
        assertEquals(Gap.ALTERNATIVE, either.why)
        assertEquals(listOf("1 lemon, juiced", "2 tbsp lemon juice"), either.choices.map { it.text })
        // Unchosen, neither side is in the sum.
        assertEquals(known(n.lines[1].outcome, Nutrient.ENERGY), n.batch[Nutrient.ENERGY].amount)
        assertEquals(Coverage.PARTIAL, n.coverage(Nutrient.ENERGY))
        // Each side is its own amount: a lemon's juice is 48 g, two tablespoons 30.94 g. Chosen, it is yours.
        val a = estimate(recipe, NutritionEdits(lines = listOf(edit(n, 0) { it.copy(option = "1 lemon, juiced") }))).lines[0]
        assertEquals(x("48"), (a.outcome as Outcome.Counted).grams)
        val b = estimate(recipe, NutritionEdits(lines = listOf(edit(n, 0) { it.copy(option = "2 tbsp lemon juice") }))).lines[0]
        assertEquals("30.94", (b.outcome as Outcome.Counted).grams!!.rounded(2).toPlainString())
        assertTrue(Caveat.CORRECTED in (b.outcome as Outcome.Counted).caveats)
        assertEquals(LineMemory.NONE, b.memory)
        // A choice of a side the line does not have is no choice: asked again.
        val stale = estimate(recipe, NutritionEdits(lines = listOf(edit(n, 0) { it.copy(option = "3 tbsp lemon juice") }))).lines[0]
        assertEquals(Gap.ALTERNATIVE, (stale.outcome as Outcome.Unresolved).why)
        // A weight typed on the chosen side is that side's weight.
        val weighed = NutritionEdits(lines = listOf(edit(n, 0) { it.copy(option = "2 tbsp lemon juice", grams = "25") }))
        assertEquals(x("25"), (estimate(recipe, weighed).lines[0].outcome as Outcome.Counted).grams)
        // Said before there was a choice to make (a food and a weight of your own): it stands as it was.
        val old = NutritionEdits(lines = listOf(edit(n, 0) { it.copy(food = "lemon_juice", grams = "40") }))
        val kept = estimate(recipe, old).lines[0].outcome as Outcome.Counted
        assertEquals(listOf("lemon_juice", x("40")), listOf(kept.food!!.id, kept.grams))
        // A side that leaves out what both are has it from the other, where the table has that name.
        val oils = asked("1 tbsp vegetable or sunflower oil").choices.map { it.text }
        assertEquals(listOf("1 tbsp vegetable oil", "1 tbsp sunflower oil"), oils)
        assertEquals(listOf("2 large onions", "3 small onions"), asked("2 large or 3 small onions").choices.map { it.text })
        // A side the table does not know is not made into the other side by borrowing its words: it stays what the
        // recipe called it, and the line is asked. (Found reading the held-out recipes: docs/reports/stage-4e.md.)
        val onions = asked("500g pearl onions or small shallots, peeled")
        assertEquals(Gap.ALTERNATIVE, onions.why)
        assertEquals(listOf("500g pearl onions", "500g small shallots, peeled"), onions.choices.map { it.text })
        assertEquals(listOf("pearl onions", "shallots"), onions.choices.map { it.line.name })
    }

    @Test
    fun whatIsNotAChoiceIsNotAsked() {
        // How it was cut, a range, and "or to taste" are not two things.
        assertEquals(x("286"), counted("2 onions, sliced or diced").grams)
        assertEquals(setOf(Caveat.RANGE, Caveat.PORTION), counted("1 or 2 onions").caveats)
        assertTrue(one("200g cheddar or to taste").options.isEmpty())
        // Either way it is the same food and the same weight: nothing to ask.
        assertEquals(listOf("peas_frozen", x("200")), counted("200g fresh or frozen peas").let { listOf(it.food!!.id, it.grams) })
        // "Or another like it": the recipe names one thing.
        assertEquals("pasta_dried", counted("8 oz linguine or other long strand pasta", UnitLocale.US).food!!.id)
        // Seasonings either way with nothing weighed: left out and listed, as before. Weighed, they are asked.
        assertEquals(Skip.SEASONING, (one("2 garlic cloves or 1 tsp garlic granules").outcome as Outcome.NotCounted).why)
        assertEquals(Gap.ALTERNATIVE, asked("10g paprika or cayenne pepper").why)
        // An optional line is left out first, whatever it offers.
        assertEquals(Skip.OPTIONAL, (one("1 tbsp butter or 2 tbsp olive oil (optional)").outcome as Outcome.NotCounted).why)
        // One line of the page read as two ingredients is not one ingredient's to split.
        val shared = lines("2 tbsp butter or 1 tbsp olive oil").single().copy(sourceLine = 3)
        val two = estimate(listOf(shared, shared.copy(name = "olive oil")))
        assertTrue(two.lines.all { it.options.isEmpty() })
    }

    @Test
    fun aSpoonOfASpiceIsWeighedAsTheSourceWeighedItOrNotAtAll() {
        // Dried leaves by the leaves; ground by the ground; whole by the whole. The other way round is not weighed.
        assertEquals("1.01", counted("1 tsp dried oregano").grams!!.rounded(2).toPlainString())
        assertEquals(Skip.SEASONING, (one("1 tsp ground oregano").outcome as Outcome.NotCounted).why)
        assertEquals("2.13", counted("1 tsp cumin seeds").grams!!.rounded(2).toPlainString())
        assertEquals(Skip.SEASONING, (one("1 tsp ground cumin").outcome as Outcome.NotCounted).why)
        assertEquals(Skip.SEASONING, (one("1 tsp cumin").outcome as Outcome.NotCounted).why)
        assertEquals("2.33", counted("1 tsp ground black pepper").grams!!.rounded(2).toPlainString())
        assertEquals("2.94", counted("1 tsp black peppercorns").grams!!.rounded(2).toPlainString())
        assertEquals(Skip.SEASONING, (one("1 tsp black pepper").outcome as Outcome.NotCounted).why)
        // An American teaspoon is the teaspoon that was weighed: 2.3 g of paprika.
        assertEquals(x("2.3"), counted("1 tsp paprika", UnitLocale.US).grams)
        // Counted, its energy is known: the row is FoodData Central's, where CoFID's own row has none.
        val paprika = counted("2 tsp smoked paprika")
        assertEquals(listOf("spice_paprika", FoodSource.FDC), listOf(paprika.food!!.id, paprika.food!!.source))
        assertTrue(paprika.shares.getValue(Nutrient.ENERGY) is Share.Known)
        assertEquals(Figure.NotKnown, ref.food("paprika")!!.energyKcal)
        // A stock cube is a seasoning: no weight, left out and listed; weighed, counted with what CoFID has for it.
        assertEquals(Skip.SEASONING, (one("1 chicken stock cube").outcome as Outcome.NotCounted).why)
        assertEquals(Share.Unknown, counted("10g chicken stock cube").shares.getValue(Nutrient.ENERGY))
        // A recipe of seasonings that are weighed is not called complete before its time, and nothing is hidden.
        val n = estimate(lines("100g cheddar", "1 tsp dried thyme", "1 tsp ground cumin"))
        assertEquals(listOf(2), n.omitted.map { it.index })
        assertEquals(Coverage.SO_FAR, n.coverage(Nutrient.ENERGY))
    }

    @Test
    fun whatOneWeighsIsMeasuredWhereTheRecipeIsFrom() {
        // A potato, weighed whole in UK shops (161.2 g) and 0.85 of it eaten: both the report's own figures.
        val potatoes = counted("2 potatoes")
        assertEquals(x("274.04"), potatoes.grams)
        assertEquals(setOf(Caveat.PORTION), potatoes.caveats)
        val measured = potatoes.portion!!.let { listOf(it.ukReport, it.wholeGrams, it.edibleProportion) }
        assertEquals(listOf("fv2013", x("161.2"), x("0.85")), measured)
        assertEquals(x("498.2"), counted("1 head of cauliflower").grams)
        assertEquals(x("109.05"), counted("1 parsnip").grams)
        // Not for a recipe read as American, and not for another kind of potato.
        assertEquals(Gap.NEEDS_WEIGHT, asked("2 potatoes", UnitLocale.US).why)
        assertEquals(Gap.NEEDS_WEIGHT, asked("2 new potatoes").why)
        // So many halves or pieces are not so many whole ones.
        assertEquals(Gap.NEEDS_WEIGHT, asked("2 potatoes (halves)").why)
        // A chicken thigh or breast: nothing measured in the UK. An American bird's only for an American recipe.
        for (text in listOf("4 boneless, skinless chicken thighs", "2 chicken breasts", "6 chicken thigh fillets")) {
            assertEquals(Gap.NEEDS_WEIGHT, asked(text).why, text)
        }
        assertEquals(x("596"), counted("4 boneless, skinless chicken thighs", UnitLocale.US).grams)
        assertEquals(Gap.NEEDS_WEIGHT, asked("2 chicken breasts (halves)", UnitLocale.US).why)
    }

    @Test
    fun whatYouSaidComesBeforeAnyNewTypicalWeight() {
        val recipe = lines("2 potatoes", "1 tbsp oregano", "350g passata")
        val n = estimate(recipe)
        assertEquals(listOf(0, 1, 2), n.counted.map { it.index })
        // A weight of your own for this recipe.
        val weighed = NutritionEdits(lines = listOf(edit(n, 0) { it.copy(grams = "300") }, edit(n, 1) { it.copy(grams = "2") }))
        val mine = estimate(recipe, weighed)
        assertEquals(listOf(x("300"), x("2")), mine.lines.take(2).map { (it.outcome as Outcome.Counted).grams })
        val two = mine.lines.take(2).map { it.outcome as Outcome.Counted }
        assertTrue(two.all { Caveat.CORRECTED in it.caveats && it.portion == null })
        // What you asked to be remembered for a potato: before the typical one, and said to be yours.
        val usual = UsualEntry.weight(n.lines[0].memory.weight!!, ref.food("potato")!!, "180")!!
        val remembered = estimate(recipe, usual = Usual(listOf(usual))).lines[0].outcome as Outcome.Counted
        assertEquals(listOf(x("360"), setOf(Caveat.USUAL_WEIGHT)), listOf(remembered.grams, remembered.caveats))
        // And this recipe's own weight before that.
        assertEquals(x("300"), (estimate(recipe, weighed, Usual(listOf(usual))).lines[0].outcome as Outcome.Counted).grams)
        // A food chosen by hand stays the food chosen: CoFID's tinned tomatoes for the passata, not the new default.
        val chosen = NutritionEdits(lines = listOf(edit(n, 2) { it.copy(food = "canned_tomatoes") }))
        assertEquals("canned_tomatoes", (estimate(recipe, chosen).lines[2].outcome as Outcome.Counted).food!!.id)
        // What is kept about a recipe written before there were choices still reads, and says nothing new.
        val old = """{"v":1,"lines":[{"line":"${n.lines[0].key.hash}","grams":"300"}]}"""
        assertEquals(x("300"), (estimate(recipe, NutritionEdits.decode(old)!!).lines[0].outcome as Outcome.Counted).grams)
        assertNull(NutritionEdits.decode(old)!!.lines.single().option)
    }

    @Test
    fun everyFoodOfTheOldTableIsStillTheFoodItWas() {
        // The Stage 4A table, by id, row and state (testdata/nutrition/stage-4a-foods.tsv, written from the table as it
        // was). A correction or something remembered names a food by these: none has gone or become another food.
        val old = File("../../testdata/nutrition/stage-4a-foods.tsv").readLines().filter { it.isNotBlank() }.map { it.split('\t') }
        assertEquals(224, old.size)
        // Three names had no row and have CoFID's own now: nothing could be counted by them before.
        val given = mapOf("fresh_chives" to "13-887", "fresh_dill" to "13-824", "mixed_herbs" to "13-884")
        for ((id, code, state, cls) in old) {
            val f = ref.food(id) ?: error("$id is gone")
            assertEquals(given[id] ?: code.ifEmpty { null }, f.cofidCode, id)
            assertEquals(state, f.state.name.lowercase(), id)
            assertEquals(FoodSource.COFID, f.source, id)
            assertTrue(f.curated, id)
            // A stock cube is a seasoning now; nothing else changed what it is left out as.
            assertEquals(cls == "seasoning" || id.endsWith("_stock_cube"), f.seasoning, id)
        }
        // A correction that named CoFID's oregano keeps CoFID's oregano, though "oregano" now reads as another row.
        val n = estimate(lines("10g oregano"))
        assertEquals("spice_oregano", (n.lines[0].outcome as Outcome.Counted).food!!.id)
        val kept = estimate(lines("10g oregano"), NutritionEdits(lines = listOf(edit(n, 0) { it.copy(food = "dried_oregano") })))
        assertEquals("dried_oregano", (kept.lines[0].outcome as Outcome.Counted).food!!.id)
        // Something remembered names its row: for a FoodData Central food, by that id.
        val scope = estimate(lines("2 tbsp mystery paste")).lines[0].memory.food!!
        val entry = UsualEntry.food(scope, ref.food("miso")!!)!!
        assertEquals("fdc:172442", entry.cofid)
        assertNull(entry.problem())
        assertTrue(entry.isOf(ref.food("miso")!!))
        assertFalse(entry.copy(cofid = "fdc:1").isOf(ref.food("miso")!!))
    }
}
