package app.flash.engine

import app.flash.crypto.TradeAbi
import java.math.BigInteger

/**
 * Round 10 section 3.1: decode the pool state logs that the engine keeps in memory in sync with.
 *
 * Topics verified with `cast keccak` from the official Uniswap event signatures:
 *  - Uniswap v3 pool Swap(address,address,int256,int256,uint160,uint128,int24)
 *    -> 0xc42079f94a6350d7e6235f29174924f928cc2ac818eb64fed8004e115fbcca67
 *  - Uniswap v3 pool Mint(address,address,int24,int24,uint128,uint256,uint256)
 *    -> 0x7a53080ba414158be7ec69b987b5fb7d07dee101fe85488f0853ae16239d0bde
 *  - Uniswap v3 pool Burn(address,int24,int24,uint128,uint256,uint256)
 *    -> 0x0c396cd989a39f4459b5fa1aed6a9a8dcdbc45908acfd67e028cd568da98982c
 *  - Uniswap v2 pair Sync(uint112,uint112)
 *    -> 0x1c411e9a96e071241c2f21f7726b17ae89e3cab4c78be50e062b03a9fffbbad1
 *
 * Swap data words (Uniswap v3-core UniswapV3Pool.sol): amount0, amount1, sqrtPriceX96, liquidity, tick.
 * Sync data words (Uniswap v2-core UniswapV2Pair.sol): reserve0, reserve1.
 */
object PoolLogs {
    const val TOPIC_V3_SWAP = "0xc42079f94a6350d7e6235f29174924f928cc2ac818eb64fed8004e115fbcca67"
    const val TOPIC_V3_MINT = "0x7a53080ba414158be7ec69b987b5fb7d07dee101fe85488f0853ae16239d0bde"
    const val TOPIC_V3_BURN = "0x0c396cd989a39f4459b5fa1aed6a9a8dcdbc45908acfd67e028cd568da98982c"
    const val TOPIC_V2_SYNC = "0x1c411e9a96e071241c2f21f7726b17ae89e3cab4c78be50e062b03a9fffbbad1"

    data class V3Swap(val sqrtPriceX96: BigInteger, val liquidity: BigInteger, val tick: Int)

    data class V2Sync(val reserve0: BigInteger, val reserve1: BigInteger)

    fun decodeV3Swap(data: String?): V3Swap? {
        val w = TradeAbi.words(data)
        if (w.size < 5) return null
        val sqrt = w[2]
        if (sqrt.signum() <= 0) return null
        val liquidity = w[3]
        val tick = signed(w[4]).toInt()
        if (tick < UniswapV3Math.MIN_TICK || tick > UniswapV3Math.MAX_TICK) return null
        return V3Swap(sqrt, liquidity, tick)
    }

    fun decodeV2Sync(data: String?): V2Sync? {
        val w = TradeAbi.words(data)
        if (w.size < 2) return null
        return V2Sync(w[0], w[1])
    }

    private fun signed(w: BigInteger): BigInteger =
        if (w.testBit(255)) w.subtract(BigInteger.ONE.shiftLeft(256)) else w
}
