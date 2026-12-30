package com.robert4lyf.hypershop.core.parse

import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.UnitLocale

/** A whole user-entered amount, not an ingredient line with an ignored tail. */
object QuantityInput {
    /**
     * The unit of a bare number typed over an amount in [shown]: what is counted (cloves, tins, bunches), or measured by
     * the spoon or cup. Not grams or millilitres: "2" over "200g onions" is 2 onions.
     */
    fun keptUnit(shown: QtyUnit?): QtyUnit? =
        shown?.takeIf { it.dimension == Dimension.COUNT && it != QtyUnit.OTHER || it in setOf(QtyUnit.TSP, QtyUnit.TBSP, QtyUnit.CUP) }

    fun parse(text: String): QtyBase? {
        if (text.length > 100) return null
        val p = RuleParser().parse(text.trim() + " hypershopquantity")
        if (p.name != "hypershopquantity" || p.check || p.quantityMax != null || p.note != null) return null
        // Typed here, a pint is a British one, as in "Add item".
        return p.base(UnitLocale.UK).takeUnless { it.isPresence }
    }
}
