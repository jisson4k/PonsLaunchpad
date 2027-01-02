package app.flash.engine

import java.math.BigInteger

/**
 * Round 10 section 3.2: discrete ternary search for the loan size that maximises net profit.
 * Route output minus loan fee and gas is concave for a constant-product / v3 route, so ternary
 * narrowing on the integer amountIn finds the peak in O(log range) evaluations (no fixed ladder).
 */
object TernarySearch {
    private val TWO = BigInteger.valueOf(2)
    private val THREE = BigInteger.valueOf(3)
    private val FOUR = BigInteger.valueOf(4)

    suspend fun maxOn(
        lo: BigInteger,
        hi: BigInteger,
        iterations: Int = 32,
        f: suspend (BigInteger) -> Double
    ): BigInteger? {
        if (lo.signum() < 0 || hi < lo) return null
        if (lo == hi) return lo
        var l = lo
        var r = hi
        repeat(iterations.coerceAtLeast(1)) {
            if (r - l <= FOUR) return (l + r).divide(TWO)
            val third = (r - l).divide(THREE)
            if (third.signum() <= 0) return (l + r).divide(TWO)
            val m1 = l + third
            val m2 = r - third
            val f1 = f(m1)
            val f2 = f(m2)
            if (f1 < f2) l = m1 else r = m2
        }
        return (l + r).divide(TWO)
    }
}
