package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.model.Rational
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A recipe's lines at another size, for the cooking view. */
class LineScalerTest {
    private val scaler = LineScaler()
    private val twice = Rational.of(2)

    private fun check(
        by: Rational,
        vararg lines: Pair<String, String>,
    ) = assertEquals(lines.map { it.second }, lines.map { (raw, _) -> scaler.scale(raw, by).also { assertTrue(!it.asWritten, raw) }.text })

    private fun stays(vararg lines: String) =
        assertEquals(lines.map { ScaledLine(it, asWritten = true) }, lines.map { scaler.scale(it, twice) })

    @Test
    fun theAmountGrowsAndTheRestIsTheRecipesOwnWords() =
        check(
            twice,
            "200g red lentils" to "400g red lentils",
            "1 onion, finely chopped" to "2 onions, finely chopped",
            "½ tsp smoked paprika" to "1 tsp smoked paprika",
            "1 1/2 cups milk" to "3 cups milk",
            "2-3 spring onions, sliced" to "4-6 spring onions, sliced",
            "1 garlic clove" to "2 garlic cloves",
            "a pinch of sea salt" to "2 pinches of sea salt",
            "Pinch of cayenne" to "2 pinches of cayenne",
            "zest and juice of 1 lemon" to "zest and juice of 2 lemons",
            "Whole milk 1 quart" to "Whole milk 2 quarts",
            "1 fresh red chilli" to "2 fresh red chillies",
            "1 black cardamom pod" to "2 black cardamom pods",
        )

    @Test
    fun aTemperatureStays() =
        check(
            twice,
            "300ml lukewarm water (about 40C)" to "600ml lukewarm water (about 40C)",
            "300ml water at 40C" to "600ml water at 40C",
            "1 cup warm water (about 110F)" to "2 cups warm water (about 110F)",
            "1 cup flour, plus 1 C sugar" to "2 cups flour, plus 2 C sugar",
        )

    @Test
    fun theSizeOfEachOneAndAPortionStay() =
        check(
            twice,
            "2 sirloin steaks, each about 200g" to "4 sirloin steaks, each about 200g",
            "2 salmon fillets (each 150g)" to "4 salmon fillets (each 150g)",
            "300g spaghetti, 75g per person" to "600g spaghetti, 75g per person",
            "two x 150g salmon fillets" to "4 x 150g salmon fillets",
            "one x 1.5kg chicken" to "2 x 1.5kg chicken",
        )

    @Test
    fun cutSizesInInchesStay() =
        check(
            twice,
            "750g/1lb 10oz stewing beef, cut into 2.5cm/1in cubes" to "1500g/2lb 20oz stewing beef, cut into 2.5cm/1in cubes",
            "2 carrots, cut into 1cm/½in dice" to "4 carrots, cut into 1cm/½in dice",
            "320g sheet puff pastry (about 35 x 23cm)" to "2 x 320g sheets puff pastry (about 35 x 23cm)",
            // Six leaves of one pack, whose weight is all of theirs; and two pieces, not a size.
            "6 sheets filo pastry (about 270g)" to "12 sheets filo pastry (about 540g)",
            "1 lemongrass stalk, plus 2 x 5cm pieces ginger" to "2 lemongrass stalks, plus 4 x 5cm pieces ginger",
            "500g puff pastry, rolled to a 30 x 20cm piece" to "1000g puff pastry, rolled to a 30 x 20cm piece",
            // The size of one, in ounces too.
            "4 x 115g/4oz chicken breasts" to "8 x 115g/4oz chicken breasts",
            "4 x 150g/5½oz salmon fillets" to "8 x 150g/5½oz salmon fillets",
            "2 x 500g/1lb 2oz packs beef mince" to "4 x 500g/1lb 2oz packs beef mince",
        )

    @Test
    fun aTinSaidInTwoMeasuresIsTwoTins() =
        check(
            twice,
            "400g/14oz tin chopped tomatoes" to "2 x 400g/14oz tins chopped tomatoes",
            "500g/1lb 2oz pack beef mince" to "2 x 500g/1lb 2oz packs beef mince",
            "75cl bottle red wine" to "2 x 75cl bottles red wine",
        )

    @Test
    fun anOddLineNeverThrows() {
        for (l in listOf(
            "half a- 1 sprig garlic clove, 1 clove crushed",
            "one x 1 tin tomatoes",
            "one x 1 x 1 tin",
            "a 1 a 1",
            "two two x 2",
        )) {
            for (by in listOf(2, 3, 4)) scaler.scale(l, Rational.of(by.toLong()))
        }
    }

    @Test
    fun onlyTheExtraForDustingIsUnmeasured() {
        check(
            twice,
            "300g plain flour, plus extra for dusting" to "600g plain flour, plus extra for dusting",
            "25g butter, plus a little extra for greasing" to "50g butter, plus a little extra for greasing",
        )
        stays("2 tbsp oil, for frying")
    }

    @Test
    fun everyAmountOnTheLineGrowsNotOnlyTheFirst() =
        check(
            twice,
            "2 cups (500ml) milk" to "4 cups (1000ml) milk",
            "400g/14oz beef mince" to "800g/28oz beef mince",
            "3 tbsp chipotle in adobo or 1 tsp chipotle paste" to "6 tbsp chipotle in adobo or 2 tsp chipotle paste",
            "3 tablespoons plus 1/2 teaspoon sugar" to "6 tablespoons plus 1 teaspoon sugar",
            "2 tablespoons lemon juice (from 1 lemon)" to "4 tablespoons lemon juice (from 2 lemons)",
            "1 onion (about 150g), finely chopped" to "2 onions (about 300g), finely chopped",
            "1 1/2 cups diced carrots (about 3)" to "3 cups diced carrots (about 6)",
            "1 large egg, plus 1 egg yolk" to "2 large eggs, plus 2 egg yolk",
        )

    @Test
    fun aSizeIsNotAnAmount() =
        check(
            twice,
            "2 x 400g tins chickpeas" to "4 x 400g tins chickpeas",
            "1 x 400g tin chickpeas" to "2 x 400g tins chickpeas",
            "400g tin chopped tomatoes" to "2 x 400g tins chopped tomatoes",
            "125g ball mozzarella" to "2 x 125g balls mozzarella",
            "5cm piece of ginger" to "2 x 5cm pieces of ginger",
            "1 28-ounce can tomatoes" to "2 28-ounce cans tomatoes",
            "1 (14.5-oz) can diced tomatoes" to "2 (14.5-oz) cans diced tomatoes",
            "4 (6-oz.) tilapia fillets" to "8 (6-oz.) tilapia fillets",
            "1 block (350g) tofu" to "2 blocks (350g) tofu",
            "4 chicken thighs (250g/8oz each)" to "8 chicken thighs (250g/8oz each)",
            "8 chicken breasts, cut into 2.5cm cubes" to "16 chicken breasts, cut into 2.5cm cubes",
            "1 pound 93% lean turkey" to "2 pounds 93% lean turkey",
            "1/4 cup brandy (Note 2)" to "½ cup brandy (Note 2)",
            "200g feta, from a 250g block" to "400g feta, from a 250g block",
            "200g water (70 degrees)" to "400g water (70 degrees)",
        )

    @Test
    fun amountsAreSaidAsACookWouldSayThem() {
        check(
            Rational.of(3, 4),
            "2 tins chickpeas" to "1½ tins chickpeas",
            "½ tsp paprika" to "⅜ tsp paprika",
            "250g flour" to "188g flour",
            "1 onion" to "¾ onion",
            "1.5 litres stock" to "1.13 litres stock",
        )
        check(Rational.of(1, 2), "2 onions" to "1 onion", "2 tins chickpeas" to "1 tin chickpeas", "7g yeast" to "3.5g yeast")
        check(Rational.of(4, 3), "1 tbsp oil" to "1⅓ tbsp oil", "100g butter" to "133g butter")
        // No kitchen fraction is near enough: a decimal, not a rounder amount that is wrong.
        check(Rational.of(6, 5), "½ tsp salt flakes" to "0.6 tsp salt flakes")
    }

    @Test
    fun whatCannotBeReadForSureStaysAsWrittenAndSaysSo() =
        stays(
            // Not scaled by the list either.
            "2 tbsp oil, for frying",
            "1 tsp salt, or to taste",
            // A bare number that could be anything, and amounts for something else.
            "1 tin tomatoes (2)",
            "1 tsp cumin, plus 1 tsp each salt and pepper",
            "3 cups shredded chicken (from about a 2 lb chicken)",
            "3 (about 500g) courgettes",
            "small pack basil, ¾ finely chopped",
        )

    /** [hunt-23] "2 tins (800g)" is what both hold, as the list reads it: half is not "1 tin (800g)". One tin's size is its own. */
    @Test
    fun aSizeInBracketsAfterSeveralIsNotVouchedFor() {
        stays("2 tins (800g) chopped tomatoes", "2 tins chickpeas (480g drained weight)", "3 cartons (1.5kg) passata")
        check(twice, "1 block (350g) tofu" to "2 blocks (350g) tofu", "1 tin (400g) chopped tomatoes" to "2 tins (400g) chopped tomatoes")
    }

    @Test
    fun aLineWithNoAmountAndTheRecipesOwnSizeAreLeftAlone() {
        for (raw in listOf("Kosher salt", "handful of rocket, to serve", "")) assertEquals(ScaledLine(raw), scaler.scale(raw, twice))
        for (raw in listOf("200g red lentils", "2 tbsp oil, for frying")) assertEquals(ScaledLine(raw), scaler.scale(raw, Rational.ONE))
    }

    @Test
    fun hostileLinesAreHarmless() {
        val hostile =
            listOf(
                "9".repeat(400),
                "1/0 cup milk",
                "(((((1 (2 (3",
                "1 ".repeat(250),
                "999999999 999999999/7 kg flour",
                "a".repeat(5_000),
                "1-2-3-4 eggs",
                "½½½ egg",
                "- - 2 x x 3",
            )
        for (raw in hostile) for (by in listOf(twice, Rational.of(99), Rational.of(1, 99), Rational.of(97, 98))) scaler.scale(raw, by)
    }
}
