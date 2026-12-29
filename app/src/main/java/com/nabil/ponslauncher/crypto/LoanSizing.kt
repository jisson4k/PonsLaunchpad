package com.nabil.ponslauncher.crypto

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor

/**
 * Loan size in USD: presets, USD-to-token conversion at a live price, and capping a
 * requested loan by the lender's real on-chain available liquidity.
 */
object LoanSizing {
    val PRESETS_USD: List<Double> = listOf(10.0, 100.0, 1_000.0, 10_000.0, 100_000.0, 1_000_000.0, 3_000_000.0)
    const val CUSTOM = -1.0

    data class Converted(
        val tokenAmount: Double,
        val rawAmount: BigInteger
    )

    data class LiquidityCap(
        val amountRaw: BigInteger,
        val amountHuman: Double,
        val capped: Boolean,
        val availableRaw: BigInteger,
        val availableHuman: Double
    )

    /** Converts a USD size to a token amount (human and raw units). Null when inputs are unusable. */
    fun usdToToken(usd: Double, priceUsd: Double, decimals: Int): Converted? {
        if (!usd.isFinite() || usd <= 0.0) return null
        if (!priceUsd.isFinite() || priceUsd <= 0.0) return null
        if (decimals !in 0..36) return null
        val tokenAmount = usd / priceUsd
        if (!tokenAmount.isFinite() || tokenAmount <= 0.0) return null
        val raw = runCatching {
            BigDecimal.valueOf(tokenAmount)
                .multiply(BigDecimal.TEN.pow(decimals))
                .setScale(0, RoundingMode.DOWN)
                .toBigIntegerExact()
        }.getOrNull() ?: return null
        if (raw.signum() <= 0) return null
        return Converted(tokenAmount, raw)
    }

    fun tokenToUsd(tokenAmount: Double, priceUsd: Double): Double? {
        if (!tokenAmount.isFinite() || tokenAmount < 0.0) return null
        if (!priceUsd.isFinite() || priceUsd <= 0.0) return null
        val usd = tokenAmount * priceUsd
        return usd.takeIf { it.isFinite() }
    }

    fun rawToHuman(raw: BigInteger, decimals: Int): Double {
        if (decimals !in 0..36) return 0.0
        return runCatching {
            BigDecimal(raw).divide(BigDecimal.TEN.pow(decimals), 18, RoundingMode.HALF_DOWN).toDouble()
        }.getOrDefault(0.0)
    }

    /**
     * Caps a requested loan when it is bigger than the liquidity the lender really holds on chain.
     * A zero or negative available balance is treated as "no liquidity": the loan becomes zero and capped.
     */
    fun capByLiquidity(
        requestedRaw: BigInteger,
        requestedHuman: Double,
        availableRaw: BigInteger,
        decimals: Int
    ): LiquidityCap {
        val available = if (availableRaw.signum() > 0) availableRaw else BigInteger.ZERO
        val availableHuman = rawToHuman(available, decimals)
        if (requestedRaw.signum() > 0 && requestedRaw <= available) {
            return LiquidityCap(requestedRaw, requestedHuman, false, available, availableHuman)
        }
        if (available.signum() <= 0) {
            return LiquidityCap(BigInteger.ZERO, 0.0, true, available, availableHuman)
        }
        return LiquidityCap(available, availableHuman, true, available, availableHuman)
    }

    fun formatPreset(usd: Double): String {
        if (!usd.isFinite()) return "$0"
        val nf = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 0 }
        return "$" + nf.format(floor(usd).toLong())
    }
}
