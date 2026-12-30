package app.flash.crypto

import java.math.BigInteger

/**
 * Direct Uniswap v3 QuoterV2 pricing and SwapRouter02 exactInputSingle calldata.
 * Verified live on 2026-12-30: QuoterV2 quoteExactInputSingle tuple call (0xc6a5026a) on
 * Ethereum/Base/Arbitrum returned a quote, and SwapRouter02 bytecode carries 0x04e45aaf.
 */
object UniswapV3 {
    val FEE_TIERS = listOf(500, 3000)

    const val SEL_QUOTE_V2 = "0xc6a5026a" // quoteExactInputSingle((address,address,uint256,uint24,uint160))
    const val SEL_EXACT_INPUT_SINGLE = "0x04e45aaf" // exactInputSingle((address,address,uint24,address,uint256,uint256,uint160))

    fun quoterCallData(tokenIn: String, tokenOut: String, amountIn: BigInteger, fee: Int): String =
        SEL_QUOTE_V2 +
            TradeAbi.wordAddr(tokenIn) +
            TradeAbi.wordAddr(tokenOut) +
            TradeAbi.word(amountIn) +
            TradeAbi.word(fee.toLong()) +
            TradeAbi.word(0)

    /** Decodes the first return word (amountOut) of QuoterV2.quoteExactInputSingle. */
    fun decodeQuote(hex: String?): BigInteger? = TradeAbi.words(hex).firstOrNull()

    fun exactInputSingleData(
        tokenIn: String,
        tokenOut: String,
        fee: Int,
        recipient: String,
        amountIn: BigInteger,
        minOut: BigInteger
    ): String =
        SEL_EXACT_INPUT_SINGLE +
            TradeAbi.wordAddr(tokenIn) +
            TradeAbi.wordAddr(tokenOut) +
            TradeAbi.word(fee.toLong()) +
            TradeAbi.wordAddr(recipient) +
            TradeAbi.word(amountIn) +
            TradeAbi.word(minOut) +
            TradeAbi.word(0)
}
