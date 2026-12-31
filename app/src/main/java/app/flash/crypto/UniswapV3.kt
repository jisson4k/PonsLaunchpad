package app.flash.crypto

import java.math.BigInteger

/**
 * Direct Uniswap v3 QuoterV2 pricing and SwapRouter02 exactInputSingle calldata.
 * Verified live on 2026-12-30: QuoterV2 quoteExactInputSingle tuple call (0xc6a5026a) on
 * Ethereum/Base/Arbitrum returned a quote, and SwapRouter02 bytecode carries 0x04e45aaf.
 */
object UniswapV3 {
    val FEE_TIERS = listOf(100, 500, 3000, 10000)

    const val SEL_QUOTE_V2 = "0xc6a5026a" // quoteExactInputSingle((address,address,uint256,uint24,uint160))
    const val SEL_EXACT_INPUT_SINGLE = "0x04e45aaf" // exactInputSingle((address,address,uint24,address,uint256,uint256,uint160))
    const val SEL_EXACT_INPUT = "0xb858183f" // exactInput((bytes,address,uint256,uint256))

    // A1 verified amountIn word offsets (bytes from start of calldata, selector included):
    // - exactInputSingle: selector(4) + tokenIn,tokenOut,fee,recipient (4 words = 128) -> 132
    //   (Uniswap/swap-router-contracts IV3SwapRouter.sol ExactInputSingleParams).
    // - exactInput: selector(4) + outer tuple offset(32) + path offset(32) + recipient(32) -> 100
    //   (IV3SwapRouter.sol ExactInputParams; selector 0xb858183f found in live SwapRouter02 bytecode).
    const val EXACT_INPUT_SINGLE_AMOUNT_OFFSET = 132
    const val EXACT_INPUT_AMOUNT_OFFSET = 100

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

    /** Multi-hop exactInput((bytes path, address recipient, uint256 amountIn, uint256 amountOutMinimum)). */
    fun exactInputData(
        pathTokens: List<String>,
        fees: List<Int>,
        recipient: String,
        amountIn: BigInteger,
        minOut: BigInteger
    ): String {
        require(pathTokens.size >= 2 && fees.size == pathTokens.size - 1) { "bad path" }
        val pathHex = buildString {
            pathTokens.forEachIndexed { i, token ->
                append(token.removePrefix("0x").removePrefix("0X").lowercase())
                if (i < fees.size) append(fees[i].toString(16).padStart(6, '0'))
            }
        }
        // selector + tuple offset (0x20) + [path offset 0x80, recipient, amountIn, minOut] + path tail
        return SEL_EXACT_INPUT +
            TradeAbi.word(32L) +
            TradeAbi.word(128L) +
            TradeAbi.wordAddr(recipient) +
            TradeAbi.word(amountIn) +
            TradeAbi.word(minOut) +
            TradeAbi.bytesTail("0x$pathHex")
    }
}
