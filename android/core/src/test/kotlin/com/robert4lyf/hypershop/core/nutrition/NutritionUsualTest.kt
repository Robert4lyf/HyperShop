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

/**
 * What you asked to be remembered for other recipes ([UsualEntry]): which food a name means, what one of something
 * weighs. Every weight below is made up for the test (58 g, 150 g): the app ships none of them, and none is a claim
 * about any egg. What is tested is where such a thing applies, and above all where it must not.
 */
class NutritionUsualTest {
    private val parser = RuleParser()
    private val ref = NutritionReferenceLoader.default
    private val calc = NutritionCalculator()

    private fun lines(vararg text: String): List<ParsedIngredient> = parser.parseLines(text.toList())

    private fun estimate(
        text: List<String>,
        usual: Usual = Usual.NONE,
        edits: NutritionEdits = NutritionEdits.NONE,
        locale: UnitLocale = UnitLocale.METRIC,
        with: NutritionCalculator = calc,
    ) = with.estimate(parser.parseLines(text), locale, 4, edits, usual)

    private fun one(
        text: String,
        usual: Usual = Usual.NONE,
        locale: UnitLocale = UnitLocale.METRIC,
    ) = estimate(listOf(text), usual, locale = locale).lines.single()

    private fun x(s: String) = Exact.parseDecimal(s)!!

    /** The weight of one, remembered from [text] as the screen would: the line's own scope, the food it is counted as. */
    private fun weight(
        text: String,
        each: String,
        locale: UnitLocale = UnitLocale.METRIC,
    ): UsualEntry {
        val l = one(text, locale = locale)
        val food = (l.outcome as? Outcome.Counted)?.food ?: (l.outcome as Outcome.Unresolved).food!!
        return UsualEntry.weight(l.memory.weight!!, food, each)!!
    }

    private fun food(
        text: String,
        id: String,
    ): UsualEntry = UsualEntry.food(one(text).memory.food!!, ref.food(id)!!)!!

    private fun grams(l: LineNutrition): Exact? = (l.outcome as? Outcome.Counted)?.grams

    private fun caveats(l: LineNutrition): Set<Caveat> = (l.outcome as Outcome.Counted).caveats

    private fun gap(l: LineNutrition): Gap = (l.outcome as Outcome.Unresolved).why

    /** The table has a typical weight for a medium egg: remembered, this comes before it. */
    private val egg = weight("2 medium eggs", "58")

    /** And none for a small one in a UK recipe: unaided it is asked. */
    private val small = weight("2 small eggs", "47")
    private val breast = weight("2 chicken breasts", "150")

    @Test
    fun aUkRecipesEggsAreAskedUntilYouSayWhatOneWeighsAndThenScaleExactly() {
        for (text in listOf("2 small eggs", "4 eggs", "4 eggs beaten")) assertEquals(Gap.NEEDS_WEIGHT, gap(one(text)), text)
        assertEquals(UsualKind.WEIGHT, small.kind)
        assertEquals(
            listOf("metric", "egg", "each", "small", "egg_raw", "47"),
            listOf(small.region, small.name, small.measure, small.size, small.food, small.grams),
        )
        val usual = Usual(listOf(small))
        // Two, four, half of one, one and a half: so many times 47, exactly. 131 kcal in 100 g.
        for ((text, g) in listOf(
            "2 small eggs" to "94",
            "4 small eggs" to "188",
            "1/2 small egg" to "23.5",
            "1 1/2 small eggs" to "70.5",
        )) {
            val l = one(text, usual)
            assertEquals(x(g), grams(l), text)
            assertEquals(setOf(Caveat.USUAL_WEIGHT), caveats(l), text)
            assertEquals(small, l.memory.usedWeight, text)
            assertEquals(Share.Known(x(g) * x("1.31")), (l.outcome as Outcome.Counted).shares.getValue(Nutrient.ENERGY), text)
            // Said to be yours, and an amount read from the recipe: never a weight the recipe gave.
            assertNull((l.outcome as Outcome.Counted).portion)
        }
        val n = estimate(listOf("4 small eggs", "200g caster sugar"), usual)
        assertEquals(1, n.estimatedAmounts)
        assertEquals(Coverage.COMPLETE, n.coverage(Nutrient.ENERGY))
        // A third of an egg is a third of 47, not a rounded one.
        assertEquals(Exact.of(47, 3), grams(one("1/3 small egg", usual)))
    }

    @Test
    fun aSizeIsThatSizeAndNoOther() {
        val usual = Usual(listOf(egg))
        // Large, extra large, small, and no size said: none of them is a medium egg.
        for (text in listOf("2 extra large eggs", "2 small eggs", "2 eggs", "4 eggs beaten")) {
            val l = one(text, usual)
            assertEquals(Gap.NEEDS_WEIGHT, gap(l), text)
            assertNull(l.memory.usedWeight, text)
            assertNull(l.memory.offeredWeight, text)
        }
        // A large one has the table's own weight for a large one, and still not yours for a medium one.
        val big = one("2 large eggs", usual)
        assertEquals(x("115.362"), grams(big))
        assertEquals(setOf(Caveat.PORTION), caveats(big))
        assertNull(big.memory.usedWeight)
        // Each has a weight of its own to remember, under a key of its own.
        val unsized = weight("4 eggs beaten", "60")
        val large = weight("2 large eggs", "68")
        assertEquals(3, setOf(egg.key, unsized.key, large.key).size)
        val all = Usual(listOf(egg, unsized, large))
        assertEquals(x("116"), grams(one("2 medium eggs", all)))
        assertEquals(x("120"), grams(one("2 eggs", all)))
        assertEquals(x("136"), grams(one("2 large eggs", all)))
        // Beaten or not, an egg is an egg; a duck's is not a hen's.
        assertEquals(x("240"), grams(one("4 eggs, lightly beaten", all)))
        assertTrue(one("2 duck eggs", all).outcome is Outcome.Unresolved)
    }

    @Test
    fun soManyChickenBreastsAreThatManyTimesOneAndNothingElseIs() {
        val usual = Usual(listOf(breast, egg))
        for ((text, g) in listOf(
            "2 chicken breasts" to "300",
            "2 chicken breasts finely sliced" to "300",
            "3 chicken breasts, diced" to "450",
        )) {
            val l = one(text, usual)
            assertEquals(x(g), grams(l), text)
            assertEquals("chicken_breast_raw", (l.outcome as Outcome.Counted).food?.id)
            // The edible part already: CoFID's edible proportion is not taken off it as well.
            assertEquals(setOf(Caveat.USUAL_WEIGHT), caveats(l), text)
        }
        // Cooked is another food; a cup of it diced is another measure; a fillet, a mini fillet and a thigh are other things.
        val others =
            listOf(
                "2 cooked chicken breasts", "1 cup diced chicken breast", "2 chicken breast fillets", "2 chicken mini fillets",
                "2 chicken thighs", "2 smoked chicken breasts", "2 large chicken breasts", "2 packs chicken breasts",
                "2 frozen chicken breasts", "2 turkey breasts", "2 new potatoes", "8 tortillas",
            )
        for (text in others) {
            val l = one(text, usual)
            assertTrue(l.outcome is Outcome.Unresolved, text)
            assertNull(l.memory.usedWeight, text)
        }
        // And unaided, each of those reads exactly as it does with nothing remembered.
        for (text in others) assertEquals(one(text).outcome, one(text, usual).outcome, text)
    }

    @Test
    fun aWeightInTheRecipeAlwaysWins() {
        val usual = Usual(listOf(breast, egg))
        // Weighed: the recipe's own grams, and no word of yours.
        val weighed = one("500g chicken breast", usual)
        assertEquals(x("500"), grams(weighed))
        assertEquals(emptySet<Caveat>(), caveats(weighed))
        assertEquals(LineMemory.NONE.usedWeight, weighed.memory.usedWeight)
        assertNull(weighed.memory.weight)
        // "2 x 170g chicken breasts": what each weighs is said.
        val each = one("2 x 170g chicken breasts", usual)
        assertEquals(x("340"), grams(each))
        assertFalse(Caveat.USUAL_WEIGHT in caveats(each))
        // "(about 300g)": each, or both? The recipe has a weight of its own that can't be used. Yours is not put over it:
        // it is offered, and the line is still asked.
        val about = one("2 chicken breasts (about 300g)", usual)
        assertEquals(Gap.NEEDS_WEIGHT, gap(about))
        assertNull(about.memory.usedWeight)
        assertEquals(breast, about.memory.offeredWeight)
        assertFalse(about.memory.weight!!.learnable)
        // A recipe's metric figure beside its cups is the recipe's.
        val cup = weight("1 cup chopped green onions", "50", UnitLocale.US)
        val said = estimate(listOf("1 cup chopped green onions (60g)"), Usual(listOf(cup)), locale = UnitLocale.US).lines.single()
        assertEquals(x("60"), grams(said))
        assertFalse(Caveat.USUAL_WEIGHT in caveats(said))
    }

    @Test
    fun whatYouSaidAboutThisRecipeWinsOverWhatIsRemembered() {
        val usual = Usual(listOf(breast, food("125ml milk", "whole_milk")))
        val text = listOf("2 chicken breasts", "125ml milk")
        val plain = estimate(text, usual)
        assertEquals(x("300"), grams(plain.lines[0]))
        assertEquals("whole_milk", (plain.lines[1].outcome as Outcome.Counted).food?.id)
        val edits =
            NutritionEdits(
                lines =
                    listOf(
                        plain.lines[0].key.let { LineEdit(it.hash, it.nth, it.of, grams = "410") },
                        plain.lines[1].key.let { LineEdit(it.hash, it.nth, it.of, food = "skimmed_milk") },
                    ),
            )
        val local = estimate(text, usual, edits)
        assertEquals(x("410"), grams(local.lines[0]))
        assertEquals(setOf(Caveat.CORRECTED), caveats(local.lines[0]))
        assertNull(local.lines[0].memory.usedWeight)
        assertEquals("skimmed_milk", (local.lines[1].outcome as Outcome.Counted).food?.id)
        assertFalse(Caveat.USUAL_FOOD in caveats(local.lines[1]))
        assertNull(local.lines[1].memory.usedFood)
        // Forgotten: the recipe's own corrections are exactly as they were, and the rest goes by the table again.
        assertEquals(local.lines.map { it.outcome }, estimate(text, Usual.NONE, edits).lines.map { it.outcome })
        assertEquals(listOf(Gap.NEEDS_WEIGHT, Gap.WHICH_FOOD), estimate(text).lines.map(::gap))
        // "Not eaten" and a label are of this recipe too, and nothing remembered touches them.
        val out = NutritionEdits(lines = listOf(plain.lines[0].key.let { LineEdit(it.hash, it.nth, it.of, excluded = true) }))
        assertEquals(Outcome.NotCounted(Skip.EXCLUDED), estimate(text, usual, out).lines[0].outcome)
    }

    @Test
    fun aCupIsNotOneAndACupChoppedIsNotACupSliced() {
        val cup = weight("1/2 cup chopped green onions", "50", UnitLocale.US)
        assertEquals(
            listOf("us", "green onion", "cup", "", listOf("chopped")),
            listOf(cup.region, cup.name, cup.measure, cup.size, cup.prep),
        )
        val usual = Usual(listOf(cup))
        assertEquals(x("25"), grams(one("1/2 cup chopped green onions", usual, UnitLocale.US)))
        assertEquals(x("75"), grams(one("1 1/2 cups green onions, chopped", usual, UnitLocale.US)))
        for (text in listOf(
            "3/4 cup green onions (, finely sliced)",
            "1 cup green onions",
            "1 cup finely chopped green onions",
            "1 cup packed chopped green onions",
            "2 tbsp chopped green onions",
            "4 green onions, chopped",
            "1 cup chopped red onion",
        )) {
            assertNull(one(text, usual, UnitLocale.US).memory.usedWeight, text)
            assertEquals(one(text, locale = UnitLocale.US).outcome, one(text, usual, UnitLocale.US).outcome, text)
        }
        // An American cup is not a metric one: the same words in a metric recipe are another thing to remember.
        assertEquals(Gap.NEEDS_WEIGHT, gap(one("1/2 cup chopped green onions", usual, UnitLocale.METRIC)))
        assertNotEquals(cup.key, weight("1/2 cup chopped green onions", "50", UnitLocale.METRIC).key)
        // How one of something was cut changes nothing about what one weighs; it is kept for cups and spoons only.
        assertEquals(emptyList<String>(), breast.prep)
        assertEquals("A cut that isn't one", breast.copy(prep = listOf("diced")).problem())
    }

    @Test
    fun yoursComesBeforeATypicalWeightAndIsSaidToBeYours() {
        // Unaided, an onion is USDA's 143 g.
        val typical = one("1 onion")
        assertEquals(x("143"), grams(typical))
        assertEquals(setOf(Caveat.PORTION), caveats(typical))
        val onion = weight("1 onion", "180")
        val mine = one("2 onions, finely chopped", Usual(listOf(onion)))
        assertEquals(x("360"), grams(mine))
        assertEquals(setOf(Caveat.USUAL_WEIGHT), caveats(mine))
        assertNull((mine.outcome as Outcome.Counted).portion)
        // A large one is still the table's large one: yours was for an onion of no stated size.
        assertEquals(x("300"), grams(one("2 large onions", Usual(listOf(onion)))))
        // An American recipe's eggs have USDA's grades; yours, for an American recipe, comes first there too.
        val us = weight("2 large eggs", "57", UnitLocale.US)
        assertEquals(setOf(Caveat.PORTION), caveats(one("2 large eggs", locale = UnitLocale.US)))
        assertEquals(x("114"), grams(one("2 large eggs", Usual(listOf(us)), UnitLocale.US)))
        // And in a UK recipe yours for an American one is nobody's: a UK large egg's own weight, and no US grade.
        val uk = one("2 large eggs", Usual(listOf(us)))
        assertEquals(listOf(x("115.362"), "eggs2012"), listOf(grams(uk), (uk.outcome as Outcome.Counted).portion?.ukReport))
        // Yours for a medium egg comes before the table's (59.2 g whole, 0.87 of it eaten), and forgotten, the table's is back.
        assertEquals(x("116"), grams(one("2 medium eggs", Usual(listOf(egg)))))
        assertEquals(x("103.008"), grams(one("2 medium eggs")))
        // Oil by the spoon goes by CoFID's density, unless you said what a spoon of yours weighs.
        val oil = weight("2 tbsp olive oil", "13")
        assertEquals(x("26"), grams(one("2 tbsp olive oil", Usual(listOf(oil)))))
    }

    @Test
    fun aRangeIsCountedHalfWayAndNothingIsLearntFromOne() {
        val unsized = weight("2 eggs", "60")
        val l = one("1-2 eggs", Usual(listOf(unsized)))
        assertEquals(x("90"), grams(l))
        assertEquals(setOf(Caveat.USUAL_WEIGHT, Caveat.RANGE), caveats(l))
        val scope = one("1-2 eggs").memory.weight!!
        assertTrue(scope.uncertain && !scope.learnable)
        assertNull(UsualEntry.weight(scope, ref.food("egg_raw")!!, "60"))
    }

    @Test
    fun aNameTheTableDoesNotSettleIsTheFoodYouSaidAndOnlyThatName() {
        assertEquals(Gap.WHICH_FOOD, gap(one("125ml milk")))
        val milk = food("125ml milk", "whole_milk")
        assertEquals(
            listOf(UsualKind.FOOD, "metric", "milk", "whole_milk", "12-596", "PLAIN"),
            listOf(milk.kind, milk.region, milk.name, milk.food, milk.cofid, milk.state),
        )
        val usual = Usual(listOf(milk))
        val l = one("2 tbsp milk", usual)
        assertEquals("whole_milk", (l.outcome as Outcome.Counted).food?.id)
        assertTrue(Caveat.USUAL_FOOD in caveats(l))
        assertEquals(milk, l.memory.usedFood)
        // Names that say more are other names, and the table's own reading of a name always comes first.
        assertEquals("skimmed_milk", (one("125ml skimmed milk", usual).outcome as Outcome.Counted).food?.id)
        assertFalse(Caveat.USUAL_FOOD in caveats(one("125ml skimmed milk", usual)))
        for (text in listOf(
            "125ml oat milk",
            "125ml milk (oat)",
            "125ml goat's milk",
            "125ml coconut milk drink",
            "125ml milk powder",
            "125ml warm soya milk",
        )) {
            assertNull(one(text, usual).memory.usedFood, text)
            assertEquals(one(text).outcome, one(text, usual).outcome, text)
        }
        // Warm milk is milk.
        assertEquals("whole_milk", (one("125ml warm milk", usual).outcome as Outcome.Counted).food?.id)
        // In an American recipe the same word is not assumed to mean the same thing.
        assertEquals(Gap.WHICH_FOOD, gap(one("1/2 cup milk", usual, UnitLocale.US)))
        // A food you chose for a name, then so many of it: each is remembered for what it is.
        val tortilla = weight("8 tortillas", "62")
        val both = estimate(listOf("8 tortillas", "125ml milk"), Usual(listOf(milk, tortilla)))
        assertEquals(x("496"), grams(both.lines[0]))
        assertTrue(both.toReview.isEmpty())
    }

    @Test
    fun nothingIsLearntFromOrAppliedToALineThatIsOptionalAPinchOrOneOfTwo() {
        val unsized = weight("2 eggs", "60")
        val usual = Usual(listOf(unsized, egg, food("125ml milk", "whole_milk")))
        for (text in listOf(
            "2 eggs (optional)",
            "2 eggs or 3 egg whites",
            "a pinch of sugar",
            "milk, to serve",
            "125ml milk or cream",
            "2 eggs, optional",
        )) {
            val with = one(text, usual)
            assertEquals(one(text).outcome, with.outcome, text)
            assertNull(with.memory.food, text)
            assertNull(with.memory.weight, text)
            assertNull(with.memory.usedWeight, text)
            assertNull(with.memory.usedFood, text)
            assertNull(with.memory.offeredWeight, text)
        }
        // A seasoning with no weight is left out, and listed; no weight of one is kept for a seasoning, salt or water.
        for (text in listOf("1 tsp ground cumin", "2 garlic cloves", "1 tsp salt", "1 cup water")) {
            val l = one(text)
            val f =
                (l.outcome as? Outcome.Counted)?.food ?: ref.food(
                    if ("cumin" in text) {
                        "cumin"
                    } else if ("salt" in text) {
                        "salt"
                    } else {
                        "water"
                    },
                )
            val scope = WeightScope(Said("metric", "x", emptyList()), "tsp", "", emptyList(), Exact.ONE, doubt = false, uncertain = false)
            if (f != null) assertNull(UsualEntry.weight(l.memory.weight ?: scope, f, "5"), text)
        }
        // Weighed with its bone: what is eaten of it is said for that recipe, and never remembered for the next.
        for (text in listOf("2 bone-in chicken thighs", "4 chicken thighs, skin on", "2 eggs in their shells")) {
            assertNull(one(text).memory.weight, text)
            assertNull(one(text).memory.food, text)
        }
        // A tin, a jar and a packet are the shop's sizes.
        for (text in listOf("1 tin chickpeas", "2 packs chicken breasts", "1 jar pesto")) assertNull(one(text).memory.weight, text)
    }

    @Test
    fun aLineInDoubtIsOfferedWhatIsRememberedAndNeverGivenIt() {
        val checked = lines("2 chicken breasts").single().copy(check = true, checkReason = "unusual amount")
        val usual = Usual(listOf(breast))
        val n = calc.estimate(listOf(checked), UnitLocale.METRIC, 4, NutritionEdits.NONE, usual)
        val l = n.lines.single()
        assertEquals(Gap.CHECK, gap(l))
        assertNull(l.memory.usedWeight)
        assertEquals(breast, l.memory.offeredWeight)
        assertFalse(l.memory.weight!!.learnable)
        assertNull(UsualEntry.weight(l.memory.weight!!, ref.food("chicken_breast_raw")!!, "150"))
        // An amount the reader guessed is counted, and marked as guessed; nothing is learnt from it.
        val guessed = lines("2 chicken breasts").single().copy(estimated = true)
        val g = calc.estimate(listOf(guessed), UnitLocale.METRIC, 4, NutritionEdits.NONE, usual).lines.single()
        assertEquals(setOf(Caveat.USUAL_WEIGHT, Caveat.AMOUNT_GUESSED), caveats(g))
        assertFalse(g.memory.weight!!.learnable)
        // A name in doubt: the food remembered for it is offered too.
        val milk = food("125ml milk", "whole_milk")
        val doubted = lines("125ml milk").single().copy(check = true, checkReason = "unusual amount")
        val d = calc.estimate(listOf(doubted), UnitLocale.METRIC, 4, NutritionEdits.NONE, Usual(listOf(milk))).lines.single()
        assertEquals(Gap.CHECK, gap(d))
        assertEquals(milk, d.memory.offeredFood)
        assertNull(d.memory.usedFood)
        assertNull(UsualEntry.food(d.memory.food!!, ref.food("whole_milk")!!))
    }

    @Test
    fun whatWasRememberedForAFoodTheTableNoLongerHasThatWayIsNotUsed() {
        val text = NutritionReferenceLoader::class.java.getResourceAsStream("/nutrition/reference.tsv")!!.bufferedReader().readText()
        val milk = food("125ml milk", "whole_milk")
        val recipe = listOf("2 chicken breasts", "125ml milk", "2 small eggs")
        val usual = Usual(listOf(breast, milk, small))
        assertTrue(estimate(recipe, usual).toReview.isEmpty())

        fun later(table: String) = estimate(recipe, usual, with = NutritionCalculator(NutritionReference.parse(table)))
        // The same table under a new version: every food is still what it was, and what is remembered still applies.
        assertTrue(later(text.replace(Regex("#version\\t\\S+"), "#version\tcofid2021-next")).toReview.isEmpty())
        // The id now means another CoFID row: not the food the weight was said of. Asked again, not guessed.
        val moved = later(text.replace("F\tchicken_breast_raw\t18-290\t", "F\tchicken_breast_raw\t18-999\t"))
        assertEquals(Gap.NEEDS_WEIGHT, gap(moved.lines[0]))
        assertNull(moved.lines[0].memory.usedWeight)
        assertEquals(x("94"), grams(moved.lines[2]))
        // The same id in another state (raw became cooked).
        val cooked =
            later(
                text.replace(
                    "F\tegg_raw\t12-937\tEggs, chicken, whole, raw\tegg\traw\t",
                    "F\tegg_raw\t12-937\tEggs, chicken, whole, raw\tegg\tcooked\t",
                ),
            )
        assertNull(cooked.lines[2].memory.usedWeight)
        assertTrue(cooked.lines[2].outcome is Outcome.Unresolved)
        // The food gone from the table altogether: the name is a question again.
        val gone =
            later(
                text.lines().filterNot {
                    it.startsWith("F\twhole_milk\t") || it.startsWith("P\twhole_milk\t")
                }.joinToString("\n").replace("whole_milk|", ""),
            )
        assertTrue(gone.lines[1].outcome is Outcome.Unresolved)
        assertNull(gone.lines[1].memory.usedFood)
        // A table that has learnt the name reads it itself, and what was remembered for it is not consulted.
        val learnt = later(text.replace("N\tmilk\twhole_milk|semi_skimmed_milk|skimmed_milk", "N\tmilk\tsemi_skimmed_milk"))
        assertEquals("semi_skimmed_milk", (learnt.lines[1].outcome as Outcome.Counted).food?.id)
        assertFalse(Caveat.USUAL_FOOD in caveats(learnt.lines[1]))
        // Hand-made: another food's weight under this line's key, or two entries for one thing. Neither is used.
        val wrong = breast.copy(food = "potato", cofid = "13-489", foodName = "Potatoes")
        assertNotEquals(breast.key, wrong.key)
        assertEquals(Gap.NEEDS_WEIGHT, gap(one("2 chicken breasts", Usual(listOf(wrong)))))
        assertEquals(Gap.NEEDS_WEIGHT, gap(one("2 chicken breasts", Usual(listOf(breast, breast.copy(grams = "999"))))))
    }

    @Test
    fun anAgreementToWhatIsLeftOutIsNotStretchedOverALineThatJoinsItByWhatIsRemembered() {
        val recipe = listOf("200g cheddar", "1 tsp ground cumin", "pepper")
        val unaided = estimate(recipe)
        assertEquals(Gap.WHICH_FOOD, gap(unaided.lines[2]))
        assertEquals(listOf(1), unaided.omitted.map { it.index })
        val agreed = NutritionEdits(agreed = unaided.omittedToken)
        assertTrue(estimate(recipe, edits = agreed).omittedConfirmed)
        // "pepper" is black pepper, you said: a seasoning with no weight, so it is now left out too. That list was never agreed to.
        val pepper = food("pepper", "black_pepper")
        val with = estimate(recipe, Usual(listOf(pepper)), agreed)
        assertEquals(Outcome.NotCounted(Skip.SEASONING), with.lines[2].outcome)
        assertEquals(pepper, with.lines[2].memory.usedFood)
        assertEquals(listOf(1, 2), with.omitted.map { it.index })
        assertFalse(with.omittedConfirmed)
        assertNotEquals(unaided.omittedToken, with.omittedToken)
        assertEquals(Coverage.SO_FAR, with.coverage(Nutrient.ENERGY))
        // Agreed to as it is now, and then forgotten: the old list is back, and the agreement to the new one is not to it.
        val again = NutritionEdits(agreed = with.omittedToken)
        assertTrue(estimate(recipe, Usual(listOf(pepper)), again).omittedConfirmed)
        assertFalse(estimate(recipe, Usual.NONE, again).omittedConfirmed)
        // What is remembered and touches no left-out line leaves an agreement standing.
        assertTrue(
            estimate(
                recipe + "2 medium eggs",
                Usual(listOf(egg)),
                NutritionEdits(agreed = estimate(recipe + "2 medium eggs").omittedToken),
            ).omittedConfirmed,
        )
    }

    @Test
    fun whatIsNotKnownStaysNotKnown() {
        // One line answered by what is remembered; the others are exactly as unknown as they were, and it says partial.
        val recipe = listOf("2 small eggs", "230g fresh salsa", "olive oil", "1 tsp ground cumin", "2 new potatoes")
        val unaided = estimate(recipe)
        val with = estimate(recipe, Usual(listOf(small, breast)))
        assertEquals(listOf(0, 1, 2, 4), unaided.toReview.map { it.index })
        assertEquals(listOf(1, 2, 4), with.toReview.map { it.index })
        for (i in listOf(1, 2, 3, 4)) assertEquals(unaided.lines[i].outcome, with.lines[i].outcome)
        assertEquals(Coverage.PARTIAL, with.coverage(Nutrient.ENERGY))
        assertEquals(unaided.omittedToken, with.omittedToken)
        // Nothing remembered: the estimate is the one there was before any of this existed.
        assertEquals(unaided, estimate(recipe, Usual.NONE))
        assertEquals(unaided.lines.map { it.outcome }, estimate(recipe, Usual(listOf(breast))).lines.map { it.outcome })
        // Two lines that say the same are both answered, each counted once.
        val twice = estimate(listOf("2 medium eggs", "2 medium eggs"), Usual(listOf(egg)))
        assertEquals(listOf(x("116"), x("116")), twice.lines.map(::grams))
        assertEquals(x("232") * x("1.31"), twice.batch[Nutrient.ENERGY].amount)
    }

    @Test
    fun onlyWhatTheLineAllowsMayBeRemembered() {
        val recipe =
            listOf("2 medium eggs", "125ml milk", "2 eggs (optional)", "500g chicken breast", "1-2 eggs", "2 chicken breasts (about 300g)")
        val n = estimate(recipe)

        fun said(
            i: Int,
            f: (LineEdit) -> LineEdit,
        ) = estimate(recipe, edits = NutritionEdits(lines = listOf(n.lines[i].key.let { f(LineEdit(it.hash, it.nth, it.of)) }))).lines[i]
        val eggs = said(0) { it.copy(grams = "116") }
        assertTrue(calc.mayRemember(eggs, egg))
        // Another weight for one is yours to say; another scope is not this line's.
        assertTrue(calc.mayRemember(eggs, egg.copy(grams = "61.5")))
        assertFalse(calc.mayRemember(eggs, egg.copy(size = "large")))
        assertFalse(calc.mayRemember(eggs, egg.copy(name = "duck egg")))
        assertFalse(calc.mayRemember(eggs, egg.copy(region = "us")))
        assertFalse(calc.mayRemember(eggs, egg.copy(food = "potato")))
        assertFalse(calc.mayRemember(eggs, egg.copy(grams = "0")))
        assertFalse(calc.mayRemember(eggs, breast))
        // Saved without a weight of its own, left out, or from a label: nothing to remember a weight from.
        assertFalse(calc.mayRemember(n.lines[0], egg))
        assertFalse(calc.mayRemember(said(0) { it.copy(excluded = true) }, egg))
        assertFalse(calc.mayRemember(said(0) { it.copy(label = LabelEdit(LabelBasis.PER_PORTION, "80", "7", portions = "2")) }, egg))
        // A food, only when it was chosen here and is the one chosen.
        val milk = food("125ml milk", "whole_milk")
        assertTrue(calc.mayRemember(said(1) { it.copy(food = "whole_milk") }, milk))
        assertFalse(calc.mayRemember(said(1) { it.copy(food = "skimmed_milk") }, milk))
        assertFalse(calc.mayRemember(said(1) { it.copy(grams = "129") }, milk))
        // Optional, weighed by the recipe, a range, a weight of the recipe's own in the way: never.
        val unsized = egg.copy(size = "")
        assertFalse(calc.mayRemember(said(2) { it.copy(grams = "120", include = true) }, unsized))
        assertFalse(calc.mayRemember(said(3) { it.copy(grams = "450") }, breast))
        assertFalse(calc.mayRemember(said(4) { it.copy(grams = "90") }, unsized))
        assertFalse(calc.mayRemember(said(5) { it.copy(grams = "300") }, breast))
    }

    @Test
    fun whatCannotBeOneIsNotKeptAndRubbishReadsAsNothing() {
        assertNull(egg.problem())
        assertEquals(egg, UsualEntry.decode(egg.encode()))
        assertEquals(32, egg.key.length)
        val bad =
            listOf(
                egg.copy(v = 2), egg.copy(region = "uk"), egg.copy(name = ""), egg.copy(name = "Egg"), egg.copy(name = "eggs"),
                egg.copy(name = "egg; drop table"), egg.copy(name = "../../egg"), egg.copy(marks = listOf("b", "a")),
                egg.copy(marks = listOf("a", "a")), egg.copy(marks = List(13) { "m$it" }.sorted()), egg.copy(marks = listOf("Smoked")),
                egg.copy(food = "Egg Raw"), egg.copy(food = ""), egg.copy(state = "BOILED"), egg.copy(state = "WITH_WASTE"),
                egg.copy(measure = "tin"), egg.copy(measure = "packet"), egg.copy(measure = "jar"), egg.copy(measure = null),
                egg.copy(size = "huge"), egg.copy(size = null), egg.copy(grams = null), egg.copy(grams = "0"), egg.copy(grams = "-58"),
                egg.copy(grams = "5001"), egg.copy(grams = "1e3"), egg.copy(grams = "58g"), egg.copy(prep = listOf("chopped")),
                egg.copy(foodName = "x".repeat(201)), egg.copy(cofid = "x".repeat(21)),
                egg.copy(kind = UsualKind.FOOD),
            )
        for (e in bad) {
            assertTrue(e.problem() != null, e.toString())
            assertNull(UsualEntry.decode(e.encode()), e.toString())
        }
        for (text in listOf(
            null,
            "",
            "{not json",
            "[]",
            "{}",
            """{"kind":"FOOD"}""",
            """{"kind":"LABEL","region":"metric","name":"egg","food":"egg_raw","state":"RAW"}""",
            "x".repeat(UsualEntry.MAX_JSON + 1),
        )) {
            assertNull(UsualEntry.decode(text), text?.take(30))
        }
        // A key made of what it applies to: the weight, the food's name and its CoFID row are not in it.
        assertEquals(egg.key, egg.copy(grams = "61", foodName = "Egg", cofid = null).key)
        val milk = food("125ml milk", "whole_milk")
        assertEquals(milk.key, milk.copy(food = "skimmed_milk").key)
        assertNotEquals(milk.key, weight("2 tbsp whole milk", "31").key)
        // One that cannot be kept is not read either, whatever else is.
        assertEquals(x("116"), grams(one("2 medium eggs", Usual(listOf(egg, egg.copy(name = "Egg"), breast.copy(grams = "-1"))))))
    }

    @Test
    fun whatALineSaysIsEveryWordNotKnownToSayNothing() {
        val reader = LineReader(ref)

        fun said(text: String) = reader.said(lines(text).single(), UnitLocale.METRIC)!!
        assertEquals(Said("metric", "egg", emptyList()), said("4 eggs, lightly beaten, at room temperature"))
        assertEquals(said("2 eggs"), said("2 medium eggs"))
        assertEquals(said("2 eggs"), said("two eggs"))
        assertEquals(said("2 chicken breasts"), said("2 chicken breasts, cut into bite-sized chunks"))
        // Each of these says something the reader cannot call nothing.
        for (text in listOf(
            "2 free-range eggs", "2 duck eggs", "2 eggs, hard-boiled", "2 frozen chicken breasts", "2 chicken breasts, skin removed",
            "2 mini chicken breasts", "2 chicken breasts, cooked", "2 organic chicken breasts", "2 chicken breasts or thighs",
        )) {
            val base = if ("egg" in text) said("2 eggs") else said("2 chicken breasts")
            assertNotEquals(base, said(text), text)
        }
        assertEquals(listOf("tinned"), said("1 tin chickpeas").marks)
        assertEquals("us", reader.said(lines("2 eggs").single(), UnitLocale.US)!!.region)
        assertEquals("metric", reader.said(lines("2 eggs").single(), UnitLocale.UK)!!.region)
        assertTrue(reader.saysAWeight(lines("2 chicken breasts (about 300g)").single()))
        assertFalse(reader.saysAWeight(lines("2 large chicken breasts").single()))
    }

    /** Review of fb330f6: a count of halves or pieces is not a count of whole things, and a second number is a doubt. */
    @Test
    fun soManyPartsAreNotSoManyWholeOnesAndARealFractionStillIs() {
        val usual = Usual(listOf(breast, weight("2 eggs", "60")))
        // A fraction the recipe itself counts: the count is the fraction, and one of it is still one.
        for ((text, n) in listOf(
            "½ chicken breast" to Exact.of(1, 2),
            "1/2 chicken breast" to Exact.of(1, 2),
            "half a chicken breast" to Exact.of(1, 2),
            "1 1/2 chicken breasts" to Exact.of(3, 2),
            "half a dozen eggs" to Exact.of(6),
            "a dozen eggs" to Exact.of(12),
            "two eggs" to Exact.of(2),
        )) {
            val l = one(text, usual)
            assertEquals(n, l.memory.weight?.count, text)
            assertTrue(l.memory.weight!!.learnable, text)
            assertEquals(n * Exact.of(if ("egg" in text) 60 else 150), grams(l), text)
        }
        // Whole ones, cut up afterwards: still so many whole ones.
        for (text in listOf(
            "2 chicken breasts, halved",
            "2 chicken breasts, cut in half",
            "2 chicken breasts, cut into 8 strips",
            "2 chicken breasts, cut into bite-sized pieces",
            "2 chicken breasts (see Note 1)",
        )) {
            assertEquals(x("300"), grams(one(text, usual)), text)
            assertTrue(one(text).memory.weight!!.learnable, text)
        }
        // So many halves or pieces: nobody can say how many whole ones. Not learnt from, not applied, not offered.
        for (text in listOf(
            "2 chicken breasts (halves)",
            "2 chicken breasts, 4 pieces",
            "3 chicken breasts (6 halves)",
            "4 chicken breasts, halves",
            "2 chicken breasts, half sliced and half diced",
        )) {
            val l = one(text, usual)
            assertNull(l.memory.weight, text)
            assertNull(l.memory.usedWeight, text)
            assertNull(l.memory.offeredWeight, text)
            assertEquals(one(text).outcome, l.outcome, text)
        }
        // Another amount on the line ("3 if small"): in doubt. Offered, never applied, nothing learnt.
        for (text in listOf("2 chicken breasts (3 if they are thin)", "2 chicken breasts, or 3")) {
            val l = one(text, usual)
            assertNull(l.memory.usedWeight, text)
            assertTrue(l.memory.weight?.learnable != true, text)
            assertTrue(l.outcome is Outcome.Unresolved, text)
        }
        // A part named as the thing itself is another thing by name, and its own to remember.
        assertNotEquals(one("2 chicken breasts").memory.weight!!.said, one("2 chicken breast halves").memory.weight?.said)
    }
}
