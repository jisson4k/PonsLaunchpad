package app.flash.engine

import app.flash.crypto.TradeAbi
import java.math.BigInteger

/**
 * Round 10 section 3.2: exact Uniswap v2-pair constant-product math (UniswapV2Library.getAmountOut)
 * plus SwapRouter02-style v2 router calldata (swapExactTokensForTokens).
 *
 * getAmountOut: amountInWithFee = amountIn * (10000 - feeBps) (Uniswap/Sushi 30 = 997/1000,
 * PancakeSwap v2 25 = 9975/10000); out = amountInWithFee * reserveOut / (reserveIn * 10000 + amountInWithFee).
 * Router selector 0x38ed1739 = swapExactTokensForTokens(uint256,uint256,address[],address,uint256)
 * (verified with `cast sig` on the verified router ABIs).
 */
object UniswapV2Math {
    private val TEN_THOUSAND = BigInteger.valueOf(10_000L)

    const val SEL_SWAP_EXACT_TOKENS_FOR_TOKENS = "0x38ed1739"
    const val SEL_GET_RESERVES = "0x0902f1ac" // getReserves()

    fun amountOut(amountIn: BigInteger, reserveIn: BigInteger, reserveOut: BigInteger, feeBps: Int): BigInteger {
        if (amountIn.signum() <= 0 || reserveIn.signum() <= 0 || reserveOut.signum() <= 0) return BigInteger.ZERO
        val feeFactor = 10_000 - feeBps
        if (feeFactor <= 0) return BigInteger.ZERO
        val amountInWithFee = amountIn.multiply(BigInteger.valueOf(feeFactor.toLong()))
        val numerator = amountInWithFee.multiply(reserveOut)
        val denominator = reserveIn.multiply(TEN_THOUSAND).add(amountInWithFee)
        return numerator.divide(denominator)
    }

    /** Router calldata for a 2-token exact-input swap; deadline is max uint256 (no expiry). */
    fun swapExactTokensForTokensData(
        tokenIn: String,
        tokenOut: String,
        amountIn: BigInteger,
        minOut: BigInteger,
        recipient: String
    ): String {
        val deadline = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)
        return SEL_SWAP_EXACT_TOKENS_FOR_TOKENS +
            TradeAbi.word(amountIn) +
            TradeAbi.word(minOut) +
            TradeAbi.word(160L) +
            TradeAbi.wordAddr(recipient) +
            TradeAbi.word(deadline) +
            TradeAbi.word(2L) +
            TradeAbi.wordAddr(tokenIn) +
            TradeAbi.wordAddr(tokenOut)
    }
}
