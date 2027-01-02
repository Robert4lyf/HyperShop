package com.robert4lyf.hypershop.core.nutrition

import com.robert4lyf.hypershop.core.model.Rational
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * An exact fraction for nutrition sums. [Rational] is exact too, but on `Long`: grams times a figure per 100 g, over
 * a few hundred lines and then by portions, is not a place to find out where a `Long` ends. Nothing here rounds;
 * [rounded] is for showing a number, and is the only place a digit is dropped.
 */
class Exact private constructor(
    val num: BigInteger,
    val den: BigInteger,
) : Comparable<Exact> {
    operator fun plus(o: Exact): Exact = of(num * o.den + o.num * den, den * o.den)

    operator fun minus(o: Exact): Exact = of(num * o.den - o.num * den, den * o.den)

    operator fun times(o: Exact): Exact = of(num * o.num, den * o.den)

    operator fun div(o: Exact): Exact {
        require(o.num.signum() != 0) { "division by zero" }
        return of(num * o.den, den * o.num)
    }

    val isZero: Boolean get() = num.signum() == 0
    val isPositive: Boolean get() = num.signum() > 0

    /** For showing: [places] decimal places, halves away from zero. */
    fun rounded(places: Int = 0): BigDecimal = BigDecimal(num).divide(BigDecimal(den), places, RoundingMode.HALF_UP)

    /** As a decimal when it is one in at most [MAX_PLACES] places ("248", "12.5"); null for a third. */
    fun decimalText(): String? {
        val d = runCatching { BigDecimal(num).divide(BigDecimal(den), MAX_PLACES, RoundingMode.UNNECESSARY) }.getOrNull() ?: return null
        return d.stripTrailingZeros().toPlainString()
    }

    override fun compareTo(other: Exact): Int = (num * other.den).compareTo(other.num * den)

    override fun equals(other: Any?): Boolean = other is Exact && other.num == num && other.den == den

    override fun hashCode(): Int = 31 * num.hashCode() + den.hashCode()

    override fun toString(): String = if (den == BigInteger.ONE) "$num" else "$num/$den"

    companion object {
        val ZERO = Exact(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Exact(BigInteger.ONE, BigInteger.ONE)
        val HUNDRED = of(100)
        private const val MAX_PLACES = 6

        /** What [parseDecimal] reads: up to nine digits, then up to four after a point. No sign, no exponent, no comma. */
        private val DECIMAL = Regex("""\d{1,9}(?:\.\d{1,4})?""")
        private val CELL = Regex("""\d{1,9}(?:\.\d{1,12})?""")

        private fun of(
            num: BigInteger,
            den: BigInteger,
        ): Exact {
            require(den.signum() != 0) { "zero denominator" }
            if (num.signum() == 0) return ZERO
            val g = num.gcd(den)
            val sign = if (den.signum() < 0) BigInteger.ONE.negate() else BigInteger.ONE
            return Exact(sign * num / g, sign * den / g)
        }

        fun of(n: Long): Exact = of(BigInteger.valueOf(n), BigInteger.ONE)

        fun of(
            num: Long,
            den: Long,
        ): Exact = of(BigInteger.valueOf(num), BigInteger.valueOf(den))

        fun of(r: Rational): Exact = of(BigInteger.valueOf(r.num), BigInteger.valueOf(r.den))

        /**
         * A plain decimal as typed or as a table prints it ("12", "0.5", "105.0"), exactly; null for anything else:
         * a sign, "1,5", "1e3", "NaN", an empty text. Never a guess at what was meant.
         */
        fun parseDecimal(text: String): Exact? {
            val t = text.trim()
            if (!DECIMAL.matches(t)) return null
            val d = BigDecimal(t)
            return of(d.unscaledValue(), BigInteger.TEN.pow(d.scale()))
        }

        /**
         * A table's cell, exactly, however many places it is printed to: FoodData Central prints "34.76031875". For a
         * source's own figures only; what a person types goes through [parseDecimal], which takes no such number.
         */
        fun parseCell(text: String): Exact? {
            val t = text.trim()
            if (!CELL.matches(t)) return null
            val d = BigDecimal(t)
            return of(d.unscaledValue(), BigInteger.TEN.pow(d.scale()))
        }
    }
}

fun Iterable<Exact>.sum(): Exact = fold(Exact.ZERO) { a, b -> a + b }
