package com.robert4lyf.hypershop.core.nutrition

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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

    /** id, CoFID code, CoFID food name; kcal, protein, fat, carbohydrate, AOAC fibre, NSP; edible proportion, specific gravity. */
    private val workbook =
        listOf(
            "chicken_breast_raw|18-290|Chicken, light meat, raw|106|24.0|1.1|0.0|0.0|0.0|1.00|",
            "chicken_whole_raw_with_bone|18-298|Chicken, whole, raw, meat and skin, weighed with bone|131|12.4|9.0|0.0||0.0|0.65|",
            "beef_mince_raw|18-469|Beef, mince, raw|225|19.7|16.2|0.0|0.0|0.0|1.00|",
            "tuna_in_brine_drained|16-416|Tuna, canned in brine, drained|109|24.9|1.0|0.0|0.0|0.0|0.62|",
            "red_lentils_dried|13-657|Lentils, red, split, dried, raw|311|25.6|1.8|51.2|17.4|4.9|1|",
            "chickpeas_canned_drained|13-670|Beans, chick peas, canned, re-heated, drained|129|8.4|3|18.3|7.1|4.3|0.62|",
            "kidney_beans_canned_drained|13-660|Beans, red kidney, canned in water, re-heated, drained|100|8.6|1|15.1|6.8|6.7|0.66|",
            "tofu|13-570|Tofu, soya bean, steamed|73|8.1|4.2|0.7|N|N|1.00|",
            "basmati_rice_raw|11-857|Rice, white, basmati, raw|351|8.1|0.5|83.7|1.1|0.9|1.00|",
            "basmati_rice_boiled|11-858|Rice, white, basmati, boiled in unsalted water|117|2.8|0.7|26.5|0.6|0.6|1.00|",
            "pasta_dried|11-716|Pasta, white, dried, raw|343|11.3|1.6|75.6|N|3.7|1.00|",
            "egg_raw|12-937|Eggs, chicken, whole, raw|131|12.6|9.0|Tr|0.0|0.0|1.00|",
            "semi_skimmed_milk|12-313|Milk, semi-skimmed, pasteurised, average|46|3.5|1.7|4.7|0.0|0.0|1.00|1.03",
            "double_cream|12-334|Cream, fresh, double, including Jersey cream|496|1.6|53.7|1.7|0.0|0.0|1.00|0.94",
            "butter|17-661|Butter, unsalted|744|0.6|82.2|0.6|0.0|0.0|1.00|",
            "cheddar|12-346|Cheese, Cheddar, English|416|25.4|34.9|0.1|0.0|0.0|1.00|",
            "onion|13-499|Onions, raw|35|1.0|0.1|8.0|2.2|1.1|0.90|",
            "canned_tomatoes|13-530|Tomatoes, canned, whole contents|19|1.1|0.1|3.8|0.8|0.7|1.00|",
            "butternut_squash|13-355|Squash, butternut, raw|36|1.1|0.1|8.3||1.6|0.82|",
            "banana_with_skin|14-347|Bananas, raw, flesh only, weighed with skin|51|0.8|Tr|12.8|0.9|0.5|0.63|",
            // The workbook's cell is the number 1.7999999999999998; it is kept as 1.8.
            "avocado|14-386|Avocado, Hass, flesh only|171|1.8|17.4|1.8|3.1|3.4|1|",
            "olive_oil|17-038|Oil, olive|899|Tr|99.9|0.0|0.0|0.0|1.00|",
            "white_sugar|17-063|Sugar, white|394|Tr|0.0|105.0|0.0|0.0|1.00|",
            "soy_sauce|17-721|Soy sauce, light and dark varieties|79|3.0|Tr|17.9|Tr|0.0|1.00|",
            "chicken_stock_cube|17-726|Stock cubes, chicken|N|15.4|15.4|N|0.6|N|1.00|",
            "salt|17-367|Salt|0|0.0|0.0|0.0|0.0|0.0|1.00|",
            // The workbook gives this code to roasted aubergine as well: a row is its code and its name.
            "watercress|13-669|Watercress, raw|10|1.9|0.3|Tr|1.5|1.5|1|",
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
                    food.carbohydrate,
                    food.fibreAoac,
                    food.fibreNsp,
                    food.edibleProportion,
                    food.specificGravity,
                )
            assertEquals(f.drop(3).map(Figure::parse), read, f[0])
        }
        assertEquals(27, workbook.size)
    }

    @Test
    fun itSaysWhatItIsAndWhereItCameFrom() {
        assertTrue(ref.version.startsWith("cofid2021-"), ref.version)
        assertEquals("CoFID 2021", ref.edition)
        assertTrue("Open Government Licence v3.0" in ref.source && "Public Health England" in ref.source, ref.source)
        // Every food with figures names its row in CoFID, by code and by name; one with neither has no figure at all.
        for (f in ref.foods) {
            assertEquals(f.cofidCode == null, f.cofidName == null, f.id)
            if (f.cofidCode == null) {
                assertTrue(Nutrient.entries.all { f[it] == Figure.Missing }, f.id)
            } else {
                assertTrue(Regex("""\d{2}-\d{3,4}""").matches(f.cofidCode!!), f.id)
            }
        }
        assertEquals(212, ref.foods.size)
        assertEquals(199, ref.foods.count { it.cofidCode != null })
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
        for (bad in listOf("-1", "-0.5", "(12)", "1,5", "abc", "1e3", "NaN", "Infinity", "12.34567", "99999", "tr", "n", "1.")) {
            assertEquals(Figure.Unreadable(bad), Figure.parse(bad), bad)
        }
    }

    @Test
    fun fibreIsAoacAndSaysWhenItIsOnlyNsp() {
        val lentils = ref.food("red_lentils_dried")!!
        assertEquals(Figure.parse("17.4"), lentils.fibre)
        assertFalse(lentils.fibreIsNsp)
        // No AOAC figure: the older NSP one, which is less, and the total says "at least".
        val pasta = ref.food("pasta_dried")!!
        assertEquals(Figure.parse("3.7"), pasta.fibre)
        assertTrue(pasta.fibreIsNsp)
        // Meat: no AOAC cell, NSP nought. Nought by either.
        val chicken = ref.food("chicken_whole_raw_with_bone")!!
        assertEquals(Figure.parse("0.0"), chicken.fibre)
        assertFalse(chicken.fibreIsNsp)
        assertEquals(Figure.NotKnown, ref.food("tofu")!!.fibre)
        assertEquals(Figure.Missing, ref.food("pearl_barley_raw")!!.fibre)
    }

    @Test
    fun aDensityIsOnlyEverAMeasuredOneForThatFood() {
        // CoFID's own specific gravity first.
        assertEquals(Exact.of(103, 100), ref.food("semi_skimmed_milk")!!.density)
        assertEquals(Exact.of(94, 100), ref.food("double_cream")!!.density)
        // Then the few from the FAO/INFOODS density database, each named.
        assertEquals(Exact.of(92, 100), ref.food("olive_oil")!!.density)
        assertEquals("DK", ref.food("olive_oil")!!.densitySource)
        // And otherwise none: nothing is taken to be like water.
        for (id in listOf("honey", "chicken_stock", "lemon_juice", "coconut_milk", "tomato_puree", "plain_flour", "basmati_rice_raw")) {
            assertNull(ref.food(id)!!.density, id)
        }
        assertEquals(14, ref.foods.count { it.density != null })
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
        assertTrue(ref.search("chick").any { it.id == "chickpeas_canned_drained" })
        assertTrue(ref.search("spaghetti").any { it.id == "pasta_dried" })
        assertEquals(emptyList<Food>(), ref.search("  "))
        assertEquals(emptyList<Food>(), ref.search("zzzz"))
    }

    @Test
    fun aDamagedTableIsRefusedNotHalfRead() {
        val head = "#version\tt-1\n"
        val food = "F\tx\t\t\tx\tplain\tyes\t\t\t\t\t\t\t\t\t\t\t"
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
