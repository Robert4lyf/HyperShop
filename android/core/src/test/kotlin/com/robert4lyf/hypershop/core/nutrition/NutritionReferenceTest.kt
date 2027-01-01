package com.robert4lyf.hypershop.core.nutrition

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The bundled food table against CoFID 2021. The figures below were read off the published workbook's "1.3 Proximates"
 * and "1.2 Factors" sheets and typed here by code and food name; `tools/nutrition/verify_reference.py` compares every
 * figure in the table with the workbook a second way (docs/reports/stage-4a-reference.md).
 */
class NutritionReferenceTest {
    private val ref = NutritionReferenceLoader.default

    /**
     * id, CoFID code, CoFID food name; kcal, protein, fat, carbohydrate, starch and total sugars (all three as
     * monosaccharide), AOAC fibre, NSP; edible proportion, specific gravity.
     */
    private val workbook =
        listOf(
            "chicken_breast_raw|18-290|Chicken, light meat, raw|106|24.0|1.1|0.0|0.0|0.0|0.0|0.0|1.00|",
            "chicken_whole_raw_with_bone|18-298|Chicken, whole, raw, meat and skin, weighed with bone|131|12.4|9.0|0.0|0.0|0.0||0.0|0.65|",
            "beef_mince_raw|18-469|Beef, mince, raw|225|19.7|16.2|0.0|0.0|0.0|0.0|0.0|1.00|",
            "tuna_in_brine_drained|16-416|Tuna, canned in brine, drained|109|24.9|1.0|0.0|0.0|0.0|0.0|0.0|0.62|",
            "red_lentils_dried|13-657|Lentils, red, split, dried, raw|311|25.6|1.8|51.2|49.9|1.3|17.4|4.9|1|",
            "chickpeas_canned_drained|13-670|Beans, chick peas, canned, re-heated, drained|129|8.4|3|18.3|17.6|0.7|7.1|4.3|0.62|",
            "kidney_beans_canned_drained|13-660|Beans, red kidney, canned in water, re-heated, drained" +
                "|100|8.6|1|15.1|14.3|0.8|6.8|6.7|0.66|",
            "tofu|13-570|Tofu, soya bean, steamed|73|8.1|4.2|0.7|0.3|0.3|N|N|1.00|",
            "basmati_rice_raw|11-857|Rice, white, basmati, raw|351|8.1|0.5|83.7|83.6|0.1|1.1|0.9|1.00|",
            "basmati_rice_boiled|11-858|Rice, white, basmati, boiled in unsalted water|117|2.8|0.7|26.5|26.5|Tr|0.6|0.6|1.00|",
            "pasta_dried|11-716|Pasta, white, dried, raw|343|11.3|1.6|75.6|73.5|2.1|N|3.7|1.00|",
            "egg_raw|12-937|Eggs, chicken, whole, raw|131|12.6|9.0|Tr|0.0|Tr|0.0|0.0|1.00|",
            "semi_skimmed_milk|12-313|Milk, semi-skimmed, pasteurised, average|46|3.5|1.7|4.7|0.0|4.7|0.0|0.0|1.00|1.03",
            "double_cream|12-334|Cream, fresh, double, including Jersey cream|496|1.6|53.7|1.7|0.0|1.7|0.0|0.0|1.00|0.94",
            "butter|17-661|Butter, unsalted|744|0.6|82.2|0.6|0.0|0.6|0.0|0.0|1.00|",
            "cheddar|12-346|Cheese, Cheddar, English|416|25.4|34.9|0.1|0.0|0.1|0.0|0.0|1.00|",
            "onion|13-499|Onions, raw|35|1.0|0.1|8.0|Tr|6.2|2.2|1.1|0.90|",
            "potato|13-489|Potatoes, old, raw, flesh only|82|1.9|0.1|19.6|18.7|0.9|2.0|0.8|0.85|",
            "canned_tomatoes|13-530|Tomatoes, canned, whole contents|19|1.1|0.1|3.8|Tr|3.8|0.8|0.7|1.00|",
            "butternut_squash|13-355|Squash, butternut, raw|36|1.1|0.1|8.3|3.4|4.5||1.6|0.82|",
            "banana_with_skin|14-347|Bananas, raw, flesh only, weighed with skin|51|0.8|Tr|12.8|1.4|11.4|0.9|0.5|0.63|",
            // The workbook's cell is the number 1.7999999999999998; it is kept as 1.8.
            "avocado|14-386|Avocado, Hass, flesh only|171|1.8|17.4|1.8|Tr|0.4|3.1|3.4|1|",
            "olive_oil|17-038|Oil, olive|899|Tr|99.9|0.0|0.0|0.0|0.0|0.0|1.00|",
            "white_sugar|17-063|Sugar, white|394|Tr|0.0|105.0|0.0|105.0|0.0|0.0|1.00|",
            "soy_sauce|17-721|Soy sauce, light and dark varieties|79|3.0|Tr|17.9|1.5|16.4|Tr|0.0|1.00|",
            "chicken_stock_cube|17-726|Stock cubes, chicken|N|15.4|15.4|N|N|N|0.6|N|1.00|",
            "salt|17-367|Salt|0|0.0|0.0|0.0|0.0|0.0|0.0|0.0|1.00|",
            // The workbook gives this code to roasted aubergine as well: a row is its code and its name.
            "watercress|13-669|Watercress, raw|10|1.9|0.3|Tr|Tr|Tr|1.5|1.5|1|",
        )

    @Test
    fun theFiguresAreTheWorkbooks() {
        for (row in workbook) {
            val f = row.split('|')
            val food = requireNotNull(ref.food(f[0])) { f[0] }
            assertEquals(f[1], food.cofidCode, f[0])
            assertEquals(f[2], food.cofidName, f[0])
            val read =
                listOf(
                    food.energyKcal,
                    food.protein,
                    food.fat,
                    food.carbohydrateMonosaccharide,
                    food.starchMonosaccharide,
                    food.totalSugarsMonosaccharide,
                    food.fibreAoac,
                    food.fibreNsp,
                    food.edibleProportion,
                    food.specificGravity,
                )
            assertEquals(f.drop(3).map(Figure::parse), read, f[0])
        }
        assertEquals(28, workbook.size)
    }

    @Test
    fun itSaysWhatItIsAndWhereItCameFrom() {
        assertTrue(ref.version.startsWith("cofid2021-"), ref.version)
        assertEquals("CoFID 2021", ref.edition)
        assertTrue("Open Government Licence v3.0" in ref.source && "Public Health England" in ref.source, ref.source)
        // Every food with figures names its row: in CoFID by code and by name, in FoodData Central by id and by name.
        // One with neither has no figure at all.
        for (f in ref.foods) {
            assertEquals(f.cofidCode == null, f.cofidName == null, f.id)
            assertEquals(f.source == FoodSource.FDC, f.fdcId != null && f.fdcName != null && f.fdcDataset != null, f.id)
            when {
                f.source == FoodSource.FDC -> {
                    assertNull(f.cofidCode, f.id)
                    assertTrue(f.fdcDataset in setOf("foundation", "sr_legacy") && f.fdcId!!.all(Char::isDigit), f.id)
                    assertTrue(f.energyKcal is Figure.Amount && f.protein is Figure.Amount, f.id)
                    assertEquals("fdc:${f.fdcId}", f.row)
                }
                f.cofidCode == null -> assertTrue(Nutrient.entries.all { f[it] == Figure.Missing } && f.row == null, f.id)
                else -> assertTrue(Regex("""\d{2}-\d{3,4}""").matches(f.cofidCode!!) && f.row == f.cofidCode, f.id)
            }
        }
        // 460 foods chosen for what recipes say (450 of them a CoFID row), 53 from FoodData Central where CoFID has no
        // row or no figures, and the rest of CoFID to be found by name and chosen by hand: no alcoholic drink among them.
        val curated = ref.foods.filter { it.curated }
        assertEquals(513, curated.size)
        assertEquals(450, curated.count { it.cofidCode != null })
        assertEquals(53, curated.count { it.source == FoodSource.FDC })
        val unchosen = ref.foods.filter { !it.curated }
        assertEquals(2406, unchosen.size)
        // Alcoholic drinks are per 100 ml in CoFID: none is here, whatever group it is in.
        for (drink in listOf("Coffee, Irish", "Cider, dry", "Shandy", "Sherry")) {
            assertTrue(ref.foods.none { it.label.startsWith(drink) }, drink)
        }
        assertTrue(unchosen.all { it.cofidCode != null && it.id.startsWith("cofid_") && !it.isDefault && !it.seasoning })
        assertTrue(ref.foods.none { it.label.startsWith("Wine,") || it.label.startsWith("Beer,") })
        // A row nobody chose is never what a line is read as: it has no name but its own, and is found by searching.
        assertEquals(emptyList<String>(), ref.concepts(FoodNames.key("Ackee, canned, drained")))
        assertEquals("cofid_13_145", ref.search("ackee").single().id)
        assertEquals(FoodState.CANNED_DRAINED, ref.food("cofid_13_145")!!.state)
        // The foods chosen for recipes come first in a search.
        assertEquals("passata", ref.search("passata").first().id)
        assertTrue(ref.search("chicken", limit = 12).all { it.curated })
    }

    @Test
    fun aTraceAnUnknownAndAnEmptyCellAreNotZero() {
        val zero = Figure.Amount(Exact.ZERO)
        assertEquals(Figure.Trace, ref.food("olive_oil")!!.protein)
        assertEquals(Figure.NotKnown, ref.food("chicken_stock_cube")!!.energyKcal)
        assertEquals(Figure.Missing, ref.food("chicken_whole_raw_with_bone")!!.fibreAoac)
        for (f in listOf(Figure.Trace, Figure.NotKnown, Figure.Missing)) assertNotEquals(zero, f)
        assertEquals(zero, ref.food("salt")!!.energyKcal)
        assertEquals(Figure.Trace, Figure.parse("Tr"))
        assertEquals(Figure.NotKnown, Figure.parse("N"))
        assertEquals(Figure.Missing, Figure.parse(""))
        assertEquals(Figure.Amount(Exact.of(1055, 10)), Figure.parse("105.5"))
    }

    @Test
    fun aCellThatIsNotANumberIsKeptAsItIs() {
        for (bad in listOf("-1", "-0.5", "(12)", "1,5", "abc", "1e3", "NaN", "Infinity", "99999", "tr", "n", "1.", "1.0000000000001")) {
            assertEquals(Figure.Unreadable(bad), Figure.parse(bad), bad)
        }
        // FoodData Central prints a figure to as many places as it has: read exactly. What a person types never is.
        assertEquals(Figure.Amount(Exact.of(3476031875, 100000000)), Figure.parse("34.76031875"))
        assertNull(Exact.parseDecimal("34.76031875"))
    }

    @Test
    fun fibreIsAoacAndAnNspFigureIsNotPassedOffAsOne() {
        assertEquals(Figure.parse("17.4"), ref.food("red_lentils_dried")!!.fibre)
        // No AOAC figure, and an NSP one of 3.7: NSP leaves out resistant starch and lignin, and is not label fibre.
        val pasta = ref.food("pasta_dried")!!
        assertEquals(Figure.NotKnown, pasta.fibre)
        assertEquals(Figure.parse("3.7"), pasta.fibreNsp)
        assertEquals(Figure.NotKnown, ref.food("butternut_squash")!!.fibre)
        // Meat: no AOAC cell, NSP nought. Nought by either method.
        assertEquals(Figure.parse("0.0"), ref.food("chicken_whole_raw_with_bone")!!.fibre)
        assertEquals(Figure.NotKnown, ref.food("tofu")!!.fibre)
        assertEquals(Figure.NotKnown, ref.food("pearl_barley_raw")!!.fibre)
        assertEquals(Figure.Missing, ref.food("salt_and_pepper")!!.fibre)
    }

    @Test
    fun carbohydrateIsTurnedFromMonosaccharideIntoWeightByTheGuidesFactors() {
        fun weight(id: String) = (ref.food(id)!!.carbohydrate as Figure.Amount).value
        val starch = Exact.of(110, 100)
        val rest = Exact.of(105, 100)
        // Sugar: 105.0 as monosaccharide, no starch: 105 / 1.05 = 100 g in 100 g, which is what sugar is.
        assertEquals(Exact.of(100), weight("white_sugar"))
        // Basmati: starch 83.6 / 1.10 = 76, and the 0.1 of sugars / 1.05.
        assertEquals(Exact.of(76) + Exact.of(1, 10) / rest, weight("basmati_rice_raw"))
        assertEquals("76.1", weight("basmati_rice_raw").rounded(1).toPlainString())
        // Potato: 18.7 / 1.10 = 17, and 0.9 / 1.05.
        assertEquals(Exact.of(17) + Exact.of(9, 10) / rest, weight("potato"))
        // Milk: all lactose, 4.7 / 1.05.
        assertEquals(Exact.of(47, 10) / rest, weight("semi_skimmed_milk"))
        // A trace of starch is no starch: onion 8.0 / 1.05.
        assertEquals(Exact.of(80, 10) / rest, weight("onion"))
        // The source cell is kept beside it, and is not what is added up.
        assertEquals(Figure.parse("83.7"), ref.food("basmati_rice_raw")!!.carbohydrateMonosaccharide)
        // Nought, a trace and "N" stay what they are.
        assertEquals(Figure.parse("0.0"), ref.food("olive_oil")!!.carbohydrate)
        assertEquals(Figure.Trace, ref.food("egg_raw")!!.carbohydrate)
        assertEquals(Figure.NotKnown, ref.food("chicken_stock_cube")!!.carbohydrate)
        // A total with no starch figure: which factor? Not known, rather than a guess between 1.05 and 1.10.
        assertEquals(Figure.parse("26.1"), ref.food("curry_powder")!!.carbohydrateMonosaccharide)
        assertEquals(Figure.NotKnown, ref.food("curry_powder")!!.carbohydrate)
        // Every weight is below its monosaccharide figure and no lower than it over 1.10.
        for (f in ref.foods) {
            val mono = (f.carbohydrateMonosaccharide as? Figure.Amount)?.value?.takeIf { it.isPositive } ?: continue
            val w = (f.carbohydrate as? Figure.Amount)?.value ?: continue
            assertTrue(w < mono && w >= mono / starch, f.id)
        }
    }

    @Test
    fun aVolumeIsOnlyWeighedByAFigureForThatFood() {
        // CoFID's own specific gravity, for the eleven foods chosen here that have one.
        assertEquals(Exact.of(103, 100), ref.food("semi_skimmed_milk")!!.density)
        assertEquals(Exact.of(94, 100), ref.food("double_cream")!!.density)
        assertEquals(11, ref.foods.count { it.curated && it.density != null })
        // Otherwise a FoodData Central portion of the same food, by its ids. Olive oil: 100 ml weighed 90.7 g.
        val oil = ref.portions("olive_oil").single()
        assertEquals(Measure.ML, oil.measure)
        assertEquals(Exact.of(100), oil.amount)
        assertEquals(Exact.of(907, 10), oil.grams)
        assertEquals(listOf("748608", "foundation", "Oil, olive, extra virgin"), listOf(oil.fdcId, oil.fdcDataset, oil.fdcDescription))
        // And otherwise none: nothing is taken to be like water.
        for (id in listOf("coconut_oil", "basmati_rice_raw", "brown_sugar", "icing_sugar", "cheddar", "chickpeas_dried")) {
            assertNull(ref.food(id)!!.density, id)
            assertTrue(ref.portions(id).isEmpty(), id)
        }
        // A US cup is 236.5882365 ml, a tablespoon a sixteenth of it, a teaspoon a third of that.
        assertEquals("236.5882", Measure.CUP.ml!!.rounded(4).toPlainString())
        assertEquals(Measure.CUP.ml!!, Measure.TBSP.ml!! * Exact.of(16))
        assertEquals(Measure.TBSP.ml!!, Measure.TSP.ml!! * Exact.of(3))
    }

    @Test
    fun whatOneOfSomethingWeighsIsAUsdaPortionOfThatFoodAndSize() {
        fun each(
            id: String,
            size: String = "",
        ) = ref.portions(id).single { it.measure == Measure.EACH && it.size == size }
        // An onion of no stated size: Foundation Foods' yellow onion, edible part.
        val onion = each("onion")
        assertEquals(Exact.of(143), onion.grams)
        assertEquals(listOf("790646", "Onions, yellow, raw", "Onion Edible"), listOf(onion.fdcId, onion.fdcDescription, onion.wording))
        assertEquals(Exact.of(197), each("red_onion").grams)
        assertEquals(listOf(Exact.of(70), Exact.of(110), Exact.of(150)), listOf("small", "medium", "large").map { each("onion", it).grams })
        assertEquals("medium (2-1/2\" dia)", each("onion", "medium").wording)
        assertEquals(Exact.of(61), each("carrot", "medium").grams)
        assertEquals(Exact.of(119), each("red_pepper", "medium").grams)
        assertEquals(Exact.of(3), ref.portions("garlic").single().grams)
        // FoodData Central's egg sizes are US grades. A UK medium and a UK large egg were weighed in the UK: each its own
        // column of the report's one line, whole, and how much of it is eaten.
        val (uk, us) = ref.portions("egg_raw").partition { it.ukOnly }
        assertTrue(us.all { it.usOnly })
        assertEquals(Exact.of(503, 10), us.single { it.size.isEmpty() }.grams)
        assertEquals(
            mapOf("medium" to Exact.of(51504, 1000), "large" to Exact.of(57681, 1000)),
            uk.associate { it.size to it.grams },
        )
        assertEquals(mapOf("medium" to Exact.of(592, 10), "large" to Exact.of(663, 10)), uk.associate { it.size to it.wholeGrams })
        assertTrue(uk.all { it.edibleProportion == Exact.of(87, 100) && it.ukReport == "eggs2012" && "eggs" in it.ukCitation })
        // Two tablespoons of peanut butter weigh 32 g: 16 g each.
        assertEquals(Exact.of(16), ref.portions("peanut_butter").single { it.measure == Measure.TBSP }.gramsEach)
        // Nothing here says what a tin weighs; and a chicken breast or thigh only for an American recipe, by an American bird.
        for (id in listOf("chickpeas_canned_drained", "canned_tomatoes", "black_beans_canned_drained")) {
            assertTrue(ref.portions(id).isEmpty(), id)
        }
        for (id in listOf("chicken_breast_raw", "chicken_thigh_raw")) {
            assertTrue(ref.portions(id).single().usOnly, id)
        }
        assertEquals(Exact.of(149), each("chicken_thigh_raw").grams)
        // A potato was weighed in UK shops, whole, and the report says how much of it is eaten: both its own figures.
        val potato = each("potato")
        assertEquals(listOf(Exact.of(1612, 10), Exact.of(85, 100)), listOf(potato.wholeGrams, potato.edibleProportion))
        assertEquals(Exact.of(13702, 100), potato.grams)
        assertEquals("fv2013", potato.ukReport)
        assertEquals("Average weight of whole potato = 161.2g", potato.wording)
        assertTrue(potato.ukOnly && !potato.usOnly)
        assertTrue("Department of Health" in ref.ukReports.getValue("fv2013") && "2013" in ref.ukReports.getValue("fv2013"))
        assertEquals(setOf("fv2013", "fv2017", "eggs2012"), ref.ukReports.keys)
        assertEquals(15, ref.portions.count { it.ukOnly })
        // A spoon of a spice is of the spice as the source weighed it.
        assertEquals(
            mapOf(PortionForm.GROUND to Exact.of(23, 10), PortionForm.WHOLE to Exact.of(29, 10)),
            ref.portions("spice_black_pepper").filter { it.measure == Measure.TSP }.associate { it.form to it.grams },
        )
        assertEquals(PortionForm.LEAVES, ref.portions("spice_oregano").single().form)
        assertEquals(PortionForm.ANY, ref.portions("spice_paprika").first().form)
        assertEquals(220, ref.portions.size)
        assertTrue("FoodData Central" in ref.portionSource && "CC0" in ref.portionSource, ref.portionSource)
        // Every portion names its FDC food and portion row.
        for (p in ref.portions.filterNot { it.ukOnly }) {
            assertTrue(p.fdcId.isNotEmpty() && p.fdcId.all(Char::isDigit) && p.fdcPortionId.all(Char::isDigit), p.foodId)
            assertTrue(p.fdcDescription.isNotEmpty(), p.foodId)
        }
        // And every UK weight its report, the report's own line, and how that report is cited.
        for (p in ref.portions.filter { it.ukOnly }) {
            assertTrue(p.ukReport in ref.ukReports && p.ukCitation == ref.ukReports[p.ukReport], p.foodId)
            assertTrue(p.wording.startsWith("Average "), p.foodId)
            assertEquals(p.wholeGrams!! * p.edibleProportion!!, p.grams, p.foodId)
        }
    }

    @Test
    fun everyNameLeadsToAFoodAndEveryConceptHasAtMostOneDefault() {
        for (f in ref.foods) assertTrue(ref.variants(f.concept).count { it.isDefault } <= 1, f.concept)
        assertEquals(listOf("chickpeas"), ref.concepts(FoodNames.key("Chickpeas")))
        assertEquals(listOf("chickpeas"), ref.concepts(FoodNames.key("chick peas")))
        assertEquals(listOf("whole_milk", "semi_skimmed_milk", "skimmed_milk"), ref.concepts("milk"))
        assertEquals(emptyList<String>(), ref.concepts(FoodNames.key("Heinz baked beans")))
        // The shopping catalogue buys lemon juice as lemons. Here they are two foods.
        assertEquals(listOf("lemon_juice"), ref.concepts(FoodNames.key("lemon juice")))
        assertEquals(listOf("lemon"), ref.concepts(FoodNames.key("lemons")))
    }

    @Test
    fun namesAreLookedUpWithoutAccentsCaseOrPlurals() {
        assertEquals("creme fraiche", FoodNames.key("Crème fraîche"))
        assertEquals("tomato puree", FoodNames.key("Tomato purée"))
        assertEquals("tomato", FoodNames.key("tomatoes"))
        assertEquals("blueberry", FoodNames.key("Blueberries"))
        assertEquals("bay leaf", FoodNames.key("bay leaves"))
        assertEquals("semi skimmed milk", FoodNames.key("semi-skimmed milk"))
        assertEquals("couscous", FoodNames.key("couscous"))
    }

    @Test
    fun searchFindsAFoodByItsTableNameOrWhatARecipeCallsIt() {
        assertEquals("chicken_thigh_raw", ref.search("chicken thigh").first().id)
        assertTrue(ref.search("chickpea").any { it.id == "chickpeas_canned_drained" })
        assertTrue(ref.search("spaghetti").any { it.id == "pasta_dried" })
        assertEquals(emptyList<Food>(), ref.search("  "))
        assertEquals(emptyList<Food>(), ref.search("zzzz"))
    }

    @Test
    fun aDamagedTableIsRefusedNotHalfRead() {
        val head = "#version\tt-1\n"
        val food = "F\tx\t\t\tx\tplain\tyes\t\t\t\t\t\t\t\t\t\t\t"
        val portion = "P\tx\teach\t\t\t\t1\t50\t123\tsr_legacy\t456\tSomething, raw\tundetermined\tmedium"
        assertEquals(Exact.of(50), NutritionReference.parse(head + food + "\n" + portion).portions("x").single().gramsEach)
        // A portion of no food, of nought grams, or of a measure nobody knows.
        assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(head + portion) }
        for (bad in listOf(portion.replace("\t50\t", "\t0\t"), portion.replace("each", "handful"))) {
            assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(head + food + "\n" + bad) }
        }
        assertEquals(1, NutritionReference.parse(head + food).foods.size)
        assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(head + food.dropLast(1)) }
        assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(head + food + "\n" + food) }
        assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(food) }
        assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(head + "X\tsomething") }
        assertThrows(IllegalArgumentException::class.java) { NutritionReference.parse(head + food.replace("plain", "fried")) }
        // A negative or unreadable figure in a table is kept as unreadable, and is never a number.
        val bad = NutritionReference.parse(head + "F\tx\t\t\tx\tplain\tyes\t\t-5\t(3)\t1,2\t\t\t\t\t\t\t").foods.single()
        assertEquals(Figure.Unreadable("-5"), bad.energyKcal)
        assertEquals(Figure.Unreadable("(3)"), bad.protein)
        assertEquals(Figure.Unreadable("1,2"), bad.fat)
    }

    @Test
    fun exactArithmeticIsExact() {
        val third = Exact.of(1, 3)
        assertEquals(Exact.ONE, third + third + third)
        assertEquals(Exact.of(1, 2), Exact.parseDecimal("0.5"))
        assertEquals(Exact.of(105), Exact.parseDecimal("105.0"))
        for (bad in listOf("", " ", "-1", "+1", "1e3", "1,5", ".5", "NaN", "1234567890", "1.23456")) assertNull(
            Exact.parseDecimal(bad),
            bad,
        )
        // Shown rounded, halves up; never rounded on the way.
        assertEquals("477", Exact.parseDecimal("476.781")!!.rounded().toPlainString())
        assertEquals("0.5", Exact.parseDecimal("0.45")!!.rounded(1).toPlainString())
        assertEquals("3", Exact.parseDecimal("2.5")!!.rounded().toPlainString())
        assertEquals("248", (Exact.of(400) * Exact.of(62, 100)).decimalText())
        assertNull(third.decimalText())
        // Far past where a Long would have wrapped.
        var big = Exact.ONE
        repeat(40) { big *= Exact.of(1_000_003, 7) }
        assertEquals(Exact.ONE, big / big)
    }
}
