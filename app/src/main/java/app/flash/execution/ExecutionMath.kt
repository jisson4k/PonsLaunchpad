package app.flash.execution

import app.flash.data.FlashSettings
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/**
 * Pure money math shared by the scanner (pre-filter) and the executor (send decision), so the
 * number on the card and the number the executor sends for come from the same formulas.
 *
 * A2 sizing (Option 1, no contract change): each leg is sized on the previous leg's minimum
 * guaranteed output (quoted out x (1 - slippage)), never on the quoted output. The difference
 * between quoted and guaranteed output stays in the executor as dust (recoverable later with
 * sweep()), so it is counted as a loss in the net math. FlashExecutor._executeSteps runs fixed
 * calldata, so this is the only safe sizing that cannot revert with StepFailed(index=1).
 */
object ExecutionMath {
    private val BPS = BigDecimal.valueOf(10_000L)

    /** Minimum guaranteed output of a leg: quoted out x (1 - slippageBps/10000), floor. */
    fun minOut(quotedOut: BigInteger, slippageBps: Int): BigInteger {
        if (quotedOut.signum() <= 0) return BigInteger.ZERO
        val keep = (10_000 - slippageBps.coerceIn(0, 9_999)).toLong()
        return quotedOut.multiply(BigInteger.valueOf(keep)).divide(BigInteger.valueOf(10_000L))
    }

    fun loanFeeTokens(amountHuman: Double, loanFeeBps: Int): Double =
        if (loanFeeBps <= 0) 0.0 else amountHuman * (loanFeeBps / 10_000.0)

    /** A3: gas USD = gasUnits x effectiveGasPrice / 1e18 x live native-token USD price (+ L1 data fee). */
    fun gasUsd(gasUnits: Long, effectiveGasPriceWei: BigInteger, nativePriceUsd: Double, l1FeeWei: BigInteger = BigInteger.ZERO): Double {
        if (gasUnits <= 0 || nativePriceUsd <= 0.0 || !nativePriceUsd.isFinite()) return 0.0
        val l2Eth = effectiveGasPriceWei.toBigDecimal().multiply(BigDecimal.valueOf(gasUnits))
            .divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64)
        val l1Eth = l1FeeWei.toBigDecimal().divide(BigDecimal.TEN.pow(18), MathContext.DECIMAL64)
        return l2Eth.add(l1Eth).multiply(BigDecimal.valueOf(nativePriceUsd)).toDouble()
    }

    /** Net after loan fee, gas and dust loss (all USD). B2 green rule uses this number. */
    fun netUsd(
        finalOutHuman: Double,
        amountInHuman: Double,
        tokenPriceUsd: Double,
        loanFeeBps: Int,
        gasUsd: Double,
        dustLossUsd: Double,
        intermediatePriceUsd: Double = 1.0
    ): Double {
        val gross = (finalOutHuman - amountInHuman) * tokenPriceUsd
        val fee = loanFeeTokens(amountInHuman, loanFeeBps) * tokenPriceUsd
        return gross - fee - gasUsd - dustLossUsd
    }

    /**
     * Dust loss in USD: the value of each intermediate leg's (quoted - guaranteed) output that
     * remains in the executor and is not used by the next swap in this transaction.
     */
    fun dustLossUsd(legQuotedOutHuman: List<Double>, slippageBps: Int, pricesUsd: List<Double>): Double {
        val keep = (10_000 - slippageBps.coerceIn(0, 9_999)) / 10_000.0
        var total = 0.0
        for (i in legQuotedOutHuman.indices) {
            val price = pricesUsd.getOrElse(i) { 1.0 }
            total += legQuotedOutHuman[i] * (1.0 - keep) * price
        }
        return total
    }

    /** A1: sources whose router amountIn offset is verified (Uniswap V3 SwapRouter02) can spend the
     *  full balance the previous leg delivered, so that intermediate leg carries no dust loss.
     *
     *  ParaSwap Augustus v6: swapExactAmountIn takes GenericData with fromAmount. The Aave protocol
     *  docs confirm a swapAllBalanceOffset parameter exists for this purpose. The fromAmount field
     *  sits at byte offset 100 in the calldata (selector 4 + executor 32 + srcToken 32 + destToken 32).
     *  However, the calldata returned by the ParaSwap API includes additional dynamic fields
     *  (partnerAndFee, permit, executorData) whose offsets vary per quote, and the fromAmount
     *  position depends on the specific swap type (swapExactAmountIn vs swapExactAmountOut).
     *  We cannot verify a fixed offset from the deployed bytecode without a live trace, so
     *  ParaSwap legs are NOT patched and carry real dust loss.
     *  Sources: Aave Swap Features docs (swapAllBalanceOffset), IParaSwapV6AugustusSwapper.sol
     *  (IParaSwapV6AugustusSwapper.GenericData.fromAmount), VeloraDEX/paraswap-dex-lib.
     *
     *  KyberSwap MetaRouter V2: swap() takes a SwapDescription with amount and minReturnAmount.
     *  The symbiosis SDK computes offsets dynamically (srcAmounts[0] at a variable offset).
     *  The MetaRouter's srcAmounts[0] field is patched at a dynamic offset that depends on the
     *  route structure (single path vs multi-hop, split amounts). We cannot verify a fixed offset
     *  from the deployed bytecode, so KyberSwap legs are NOT patched and carry real dust loss.
     *  Sources: KyberSwap MetaAggregationRouterV2 ABI, symbiosis-finance/js-sdk kyberSwapTrade.ts.
     */
    fun supportsFullBalance(sourceId: String): Boolean = sourceId == "uni"

    /**
     * Dust for a whole route: for each intermediate leg i (0..n-2) the leftover is zero when leg i+1
     * can spend the full balance (fullBalanceNext[i] == true); otherwise leg i+1 is sized on leg i's
     * minimum guaranteed output and the (quoted - minimum) amount stays behind as dust (real USD price).
     */
    fun routeDustLossUsd(
        quotedOutsHuman: List<Double>,
        slippageBps: Int,
        pricesUsd: List<Double>,
        fullBalanceNext: List<Boolean>
    ): Double {
        val keep = (10_000 - slippageBps.coerceIn(0, 9_999)) / 10_000.0
        var total = 0.0
        for (i in quotedOutsHuman.indices) {
            if (i >= fullBalanceNext.size) break
            if (fullBalanceNext[i]) continue
            val price = pricesUsd.getOrElse(i) { 1.0 }
            total += quotedOutsHuman[i] * (1.0 - keep) * price
        }
        return total
    }

    /** B2 owner rule: any net above $0 after loan fee and gas is green and sendable. */
    fun isGreen(netUsd: Double): Boolean =
        netUsd.isFinite() && netUsd > FlashSettings.GREEN_MIN_NET_USD

    /**
     * A4 sanity gates. Returns null when the row is plausible, or a short reason when it must be
     * dropped and logged in the scan status sheet.
     */
    fun sanityFailure(
        netUsd: Double,
        grossUsd: Double,
        sizeUsd: Double,
        tokenInDecimals: Int,
        tokenOutDecimals: Int,
        registryInDecimals: Int?,
        registryOutDecimals: Int?,
        quoteTokensMatch: Boolean
    ): String? {
        if (!sizeUsd.isFinite() || sizeUsd <= 0.0) return "size is not positive"
        if (!netUsd.isFinite() || !grossUsd.isFinite()) return "non-finite result"
        if (registryInDecimals != null && tokenInDecimals != registryInDecimals) {
            return "decimals mismatch for tokenIn (quote $tokenInDecimals, registry $registryInDecimals)"
        }
        if (registryOutDecimals != null && tokenOutDecimals != registryOutDecimals) {
            return "decimals mismatch for tokenOut (quote $tokenOutDecimals, registry $registryOutDecimals)"
        }
        if (!quoteTokensMatch) return "quote token mismatch (src/dest token differs from request)"
        if (netUsd > grossUsd + 0.01) return "net above gross diff"
        val maxNet = sizeUsd * (FlashSettings.MAX_NET_PCT_OF_SIZE / 100.0)
        if (netUsd > maxNet) return "net ${"%.2f".format(netUsd)} exceeds 2% of size ${"%.2f".format(sizeUsd)}"
        return null
    }

    /**
     * B1 step 5: contract minProfit = expected token profit minus a safety margin (10%).
     * Profit in the contract is measured in the loan asset: final out - loan - loan fee.
     */
    fun contractMinProfitRaw(finalOutHuman: Double, amountInHuman: Double, loanFeeBps: Int, tokenDecimals: Int, marginPct: Double = 10.0): BigInteger {
        val fee = loanFeeTokens(amountInHuman, loanFeeBps)
        val expected = finalOutHuman - amountInHuman - fee
        if (!expected.isFinite() || expected <= 0.0) return BigInteger.ZERO
        val kept = expected * (1.0 - marginPct.coerceIn(0.0, 99.0) / 100.0)
        return BigDecimal.valueOf(kept).multiply(BigDecimal.TEN.pow(tokenDecimals))
            .setScale(0, RoundingMode.DOWN).toBigInteger().max(BigInteger.ZERO)
    }
}
