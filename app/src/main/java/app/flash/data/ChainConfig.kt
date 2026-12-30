package app.flash.data

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor

/**
 * The scanner always quotes the full ladder: one whole wrapped token (the round-4 default that
 * found greens), then these USD sizes, each capped by the lender's live liquidity.
 * The scanner never reads owner settings for sizes.
 */
object ScanSizes {
    val LADDER_USD: List<Double> = listOf(1_000.0, 3_000.0, 10_000.0, 30_000.0, 100_000.0)

    /** One whole wrapped token (1 WETH, 1 WPOL, ...). */
    const val ONE_TOKEN_AMOUNT = 1.0

    fun format(usd: Double): String {
        if (!usd.isFinite()) return "$0"
        val whole = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 0 }
        if (floor(usd) == usd) return "$" + whole.format(usd.toLong())
        val nf = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 4 }
        return "$" + nf.format(usd)
    }
}
