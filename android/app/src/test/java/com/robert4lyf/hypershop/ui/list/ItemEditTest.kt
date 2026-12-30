package com.robert4lyf.hypershop.ui.list

import com.robert4lyf.hypershop.core.model.BaseKey
import com.robert4lyf.hypershop.core.model.Dimension
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.QtyUnit
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The amount field's text reads back as the same total, and unit conversion preserves physical quantity. */
class ItemEditTest {
    private fun q(
        key: BaseKey,
        n: Rational,
    ) = QtyBase(mapOf(key.encode() to n))

    @Test
    fun theTotalAsTextReadsBackAsTheSameTotal() {
        val totals =
            listOf(
                q(BaseKey.MASS, Rational.of(400)),
                q(BaseKey.MASS, Rational.of(1500)),
                q(BaseKey.VOLUME, Rational.of(250)),
                q(BaseKey.ITEMS, Rational.of(3)),
                q(BaseKey(Dimension.COUNT, QtyUnit.JAR), Rational.of(2)),
            )
        assertEquals(listOf("400 g", "1.5 kg", "250 ml", "3", "2 jar"), totals.map(ItemEdit::text))
        for (t in totals) assertEquals(t, RuleParser().parse(ItemEdit.text(t) + " x").shopBase(UnitLocale.METRIC))
        assertEquals("", ItemEdit.text(q(BaseKey.ITEMS, Rational.of(2)) + q(BaseKey.MASS, Rational.of(200))))
        assertEquals("", ItemEdit.text(QtyBase.PRESENCE))
    }

    @Test
    fun aUsualPackIsReadHoweverItsSizeIsWritten() {
        for (t in listOf(
            "400 g",
            "400g",
            "400g tin",
            "1 x 400g",
            "400 g pack",
        )) assertEquals(t, q(BaseKey.MASS, Rational.of(400)), ItemEdit.pack(t))
        assertEquals(q(BaseKey.MASS, Rational.of(800)), ItemEdit.pack("2 x 400 g"))
        assertEquals(q(BaseKey.MASS, Rational.of(1000)), ItemEdit.pack("1kg bag"))
        assertEquals(q(BaseKey.VOLUME, Rational.of(750)), ItemEdit.pack("750ml bottle"))
        assertEquals(q(BaseKey.ITEMS, Rational.of(6)), ItemEdit.pack("6"))
        assertNull(ItemEdit.pack("a loaf"))
        // A fraction is not its last number, and a range is no one size.
        assertEquals(q(BaseKey.MASS, Rational.of(500)), ItemEdit.pack("1/2 kg"))
        assertEquals(q(BaseKey.VOLUME, Rational.of(1500)), ItemEdit.pack("1 1/2 l"))
        assertEquals(q(BaseKey.VOLUME, Rational.of(1500)), ItemEdit.pack("1½ l bottle"))
        assertEquals(q(BaseKey.MASS, Rational.of(500)), ItemEdit.pack("1/2 kg bag"))
        assertNull(ItemEdit.pack("100-150 g"))
        assertNull(ItemEdit.pack("100 to 150 g pack"))
    }

    @Test
    fun aUnitChipConvertsOnlyCompatibleMeasures() {
        assertEquals("0.4 kg", ItemEdit.withUnit("400 g", "kg"))
        assertEquals("0.25 l", ItemEdit.withUnit("250 ml", "l"))
        assertEquals("400 g", ItemEdit.withUnit("0.4 kg", "g"))
        assertNull(ItemEdit.withUnit("1 1/2 cups", "tin"))
        assertNull(ItemEdit.withUnit("2 packets", ItemEdit.EACH))
        assertNull(ItemEdit.withUnit("", "jar"))
        assertNull(ItemEdit.withUnit("400 g", "ml"))
        assertEquals("1/3000 kg", ItemEdit.withUnit("1/3 g", "kg"))
        assertEquals("packet", ItemEdit.unitOf("2 packets"))
        assertEquals(ItemEdit.EACH, ItemEdit.unitOf("3"))
        assertEquals("bunch", ItemEdit.unitOf("2 bunches"))
        assertNull(ItemEdit.unitOf("2 cups"))
        assertNull(ItemEdit.unitOf("lots"))
    }
}
