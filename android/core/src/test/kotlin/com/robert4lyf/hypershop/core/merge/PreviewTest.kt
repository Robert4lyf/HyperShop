package com.robert4lyf.hypershop.core.merge

import com.robert4lyf.hypershop.core.model.QtyUnit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PreviewTest {
    @Test
    fun revCheckOnConfirm() {
        val (l, _) = add(ShoppingList(), listOf("2 onions"))
        val p = merger.preview(l, recipe(listOf("1 onion", "1 carrot")), emptyMap())
        val ticked = l.tick(l.itemByKey("cat:onion")!!.id, 9)!!
        assertEquals(ApplyResult.Stale, merger.apply(ticked, p, 10))
        // An item that appeared since the preview is a change too.
        val (withCarrot, _) = add(l, listOf("1 carrot"))
        assertEquals(ApplyResult.Stale, merger.apply(withCarrot, p, 10))
        assertTrue(merger.apply(l, p, 10) is ApplyResult.Applied)
    }

    @Test
    fun aRowCarriesTheUnitsOfWhatIsOnTheListAlready() {
        // So the review can show "4 cloves + 1tbsp" of garlic, as the list row will, and not "4 cloves + 15ml".
        val (l, _) = add(ShoppingList(), listOf("4 cloves garlic"))
        val p = merger.preview(l, recipe(listOf("1 tbsp minced garlic", "1 carrot")), emptyMap())
        assertEquals(listOf(QtyUnit.CLOVE), p.rows.single { it.target.mergeKey == "cat:garlic" }.listHints)
        assertEquals(emptyList<QtyUnit?>(), p.rows.single { it.target.mergeKey == "cat:carrot" }.listHints)
    }
}
