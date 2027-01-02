package app.flash.engine

import java.math.BigInteger

/**
 * Exact Uniswap v3 swap math on BigInteger, for local route discovery (Round 10 section 3.2).
 * Ported from the public Uniswap v3-core algorithms:
 *  - TickMath.getSqrtRatioAtTick (constants and rounding from
 *    Uniswap/v3-core contracts/libraries/TickMath.sol)
 *  - SqrtPriceMath.getAmount0Delta / getAmount1Delta (contracts/libraries/SqrtPriceMath.sol)
 *  - SwapMath / Pool.swap tick-crossing loop (contracts/UniswapV3Pool.sol)
 * No external quote is used for discovery. A final candidate is always checked with the exact
 * executor calldata and eth_call at the latest block before it can turn green (section 3.3/3.7).
 */
object UniswapV3Math {
    val Q96: BigInteger = BigInteger.ONE.shiftLeft(96)
    val Q192: BigInteger = BigInteger.ONE.shiftLeft(192)
    const val MIN_TICK = -887272
    const val MAX_TICK = 887272
    val MIN_SQRT_RATIO: BigInteger = BigInteger.valueOf(4295128739L)
    val MAX_SQRT_RATIO: BigInteger = BigInteger("1461446703485210103287273052203988822378723970342")

    private val TWO_256: BigInteger = BigInteger.ONE.shiftLeft(256)
    private val MAX_UINT256: BigInteger = TWO_256.subtract(BigInteger.ONE)

    /** floor division for negative numbers (Kotlin / truncates toward zero). */
    fun floorDiv(a: Int, b: Int): Int {
        var q = a / b
        if ((a xor b) < 0 && q * b != a) q -= 1
        return q
    }

    /** TickMath.getSqrtRatioAtTick: sqrt(1.0001^tick) * 2^96. */
    fun getSqrtRatioAtTick(tick: Int): BigInteger {
        require(tick in MIN_TICK..MAX_TICK) { "tick out of range: $tick" }
        val absTick = if (tick < 0) -tick else tick
        var ratio: BigInteger = if ((absTick and 1) != 0)
            BigInteger("fffcb933bd6fad37aa2d162d1a594001", 16)
        else
            BigInteger("100000000000000000000000000000000", 16)
        val magic = arrayOf(
            "fff97272373d413259a46990580e213a",
            "fff2e50f5f656932ef12357cf3c7fdcc",
            "ffe5caca7e10e4e61c3624eaa0941cd0",
            "ffcb9843d60f6159c9db58835c926644",
            "ff973b41fa98c081472e6896dfb254c0",
            "ff2ea16466c96a3843ec78b326b52861",
            "fe5dee046a99a2a811c461f1969c3053",
            "fcbe86c7900a88aedcffc83b479aa3a4",
            "f987a7253ac413176f2b074cf7815e54",
            "f3392b0822b70005940c7a398e4b70f3",
            "e7159475a2c29b7443b29c7fa6e889d9",
            "d097f3bdfd2022b8845ad8f792aa5825",
            "a9f746462d870fdf8a65dc1f90e061e5",
            "70d869a156d2a1b890bb3df62baf32f7",
            "31be135f97d08fd981231505542fcfa6",
            "9aa508b5b7a84e1c677de54f3e99bc9",
            "5d6af8dedb81196699c329225ee604",
            "2216e584f5fa1ea926041bedfe98",
            "48a170391f7dc42444e8fa2"
        )
        for (i in magic.indices) {
            val bit = 1 shl (i + 1)
            if ((absTick and bit) != 0) {
                ratio = ratio.multiply(BigInteger(magic[i], 16)).shiftRight(128)
            }
        }
        if (tick > 0) ratio = MAX_UINT256.divide(ratio)
        return ratio.shiftRight(32).add(if (ratio.mod(BigInteger.ONE.shiftLeft(32)) == BigInteger.ZERO) BigInteger.ZERO else BigInteger.ONE)
    }

    /** amount0 delta between two sqrt prices, rounded up when [roundUp]. */
    fun amount0Delta(sqrtA: BigInteger, sqrtB: BigInteger, liquidity: BigInteger, roundUp: Boolean): BigInteger {
        if (liquidity.signum() == 0) return BigInteger.ZERO
        val low = if (sqrtA < sqrtB) sqrtA else sqrtB
        val high = if (sqrtA < sqrtB) sqrtB else sqrtA
        val numerator = liquidity.shiftLeft(96).multiply(high.subtract(low))
        val denominator = high.multiply(low)
        val q = numerator.divide(denominator)
        return if (roundUp && numerator.mod(denominator) != BigInteger.ZERO) q.add(BigInteger.ONE) else q
    }

    /** amount1 delta between two sqrt prices, rounded up when [roundUp]. */
    fun amount1Delta(sqrtA: BigInteger, sqrtB: BigInteger, liquidity: BigInteger, roundUp: Boolean): BigInteger {
        if (liquidity.signum() == 0) return BigInteger.ZERO
        val low = if (sqrtA < sqrtB) sqrtA else sqrtB
        val high = if (sqrtA < sqrtB) sqrtB else sqrtA
        val numerator = liquidity.multiply(high.subtract(low))
        val q = numerator.shiftRight(96)
        return if (roundUp && numerator.mod(Q96) != BigInteger.ZERO) q.add(BigInteger.ONE) else q
    }

    data class SwapResult(val amountOut: BigInteger, val amountInUsed: BigInteger)

    /**
     * Exact-input swap with tick crossing. [state] holds the pool snapshot; [bitmapWord] and
     * [liquidityNet] answer pool.tickBitmap(wordPos) and pool.ticks(tick).liquidityNet from the
     * in-memory index. Returns null when the index has no data for the path (caller falls back).
     */
    fun swapExactIn(
        state: V3PoolSnapshot,
        zeroForOne: Boolean,
        amountIn: BigInteger,
        bitmapWord: (Int) -> BigInteger?,
        liquidityNet: (Int) -> BigInteger?
    ): SwapResult? {
        if (amountIn.signum() <= 0 || state.liquidity.signum() <= 0) return null
        val fee = state.feePips
        // v3 takes the fee from the input: amountIn * (1e6 - fee) / 1e6.
        var remaining = amountIn.multiply(BigInteger.valueOf(1_000_000L - fee)).divide(BigInteger.valueOf(1_000_000L))
        if (remaining.signum() <= 0) return null
        val feePart = amountIn.subtract(remaining)
        var sqrt = state.sqrtPriceX96
        var tick = state.tick
        var liquidity = state.liquidity
        var out = BigInteger.ZERO
        val spacing = state.tickSpacing
        var guard = 0
        while (remaining.signum() > 0 && guard++ < 2000) {
            if (zeroForOne) {
                val (nextTick, initialized) = nextInitializedTickWithin(tick, true, spacing, bitmapWord) ?: return null
                var target = getSqrtRatioAtTick(nextTick)
                if (target < MIN_SQRT_RATIO) target = MIN_SQRT_RATIO
                val inToTarget = amount0Delta(target, sqrt, liquidity, roundUp = true)
                if (remaining >= inToTarget && initialized) {
                    out = out.add(amount1Delta(target, sqrt, liquidity, roundUp = false))
                    remaining = remaining.subtract(inToTarget)
                    sqrt = target
                    tick = nextTick
                    val net = liquidityNet(nextTick) ?: BigInteger.ZERO
                    liquidity = liquidity.add(net)
                    tick -= 1
                    if (remaining.signum() <= 0) break
                    if (sqrt <= MIN_SQRT_RATIO) break
                } else if (remaining >= inToTarget && !initialized && nextTick == MIN_TICK && inToTarget <= remaining) {
                    // Reached the end of the known bitmap (no more initialized ticks): price can move
                    // down to the min sqrt price with the current liquidity.
                    out = out.add(amount1Delta(target, sqrt, liquidity, roundUp = false))
                    sqrt = target
                    break
                } else if (inToTarget.signum() > 0 && remaining >= inToTarget && !initialized) {
                    out = out.add(amount1Delta(target, sqrt, liquidity, roundUp = false))
                    remaining = remaining.subtract(inToTarget)
                    sqrt = target
                    tick = nextTick
                    if (sqrt <= MIN_SQRT_RATIO) break
                } else {
                    // Partial step inside the current tick range: solve sqrt' from amount0 delta.
                    // remaining = L * Q96 * (sqrt - sqrt') / (sqrt * sqrt')
                    // sqrt' = L * Q96 * sqrt / (L * Q96 + remaining * sqrt)
                    val num = liquidity.multiply(Q96).multiply(sqrt)
                    val den = liquidity.multiply(Q96).add(remaining.multiply(sqrt))
                    if (den.signum() <= 0) break
                    val nextSqrt = num.divide(den)
                    if (nextSqrt >= sqrt || nextSqrt < target) break
                    out = out.add(amount1Delta(nextSqrt, sqrt, liquidity, roundUp = false))
                    sqrt = nextSqrt
                    remaining = BigInteger.ZERO
                }
            } else {
                val (nextTick, initialized) = nextInitializedTickWithin(tick, false, spacing, bitmapWord) ?: return null
                var target = getSqrtRatioAtTick(nextTick)
                if (target > MAX_SQRT_RATIO) target = MAX_SQRT_RATIO
                val inToTarget = amount1Delta(sqrt, target, liquidity, roundUp = true)
                if (remaining >= inToTarget && (initialized || nextTick == MAX_TICK)) {
                    out = out.add(amount0Delta(sqrt, target, liquidity, roundUp = false))
                    remaining = remaining.subtract(inToTarget)
                    sqrt = target
                    tick = nextTick
                    if (initialized) {
                        val net = liquidityNet(nextTick) ?: BigInteger.ZERO
                        liquidity = liquidity.add(net)
                    }
                    if (remaining.signum() <= 0 || sqrt >= MAX_SQRT_RATIO) break
                } else {
                    val nextSqrt = sqrt.add(remaining.shiftLeft(96).divide(liquidity))
                    if (nextSqrt <= sqrt || nextSqrt > target) break
                    out = out.add(amount0Delta(sqrt, nextSqrt, liquidity, roundUp = false))
                    sqrt = nextSqrt
                    remaining = BigInteger.ZERO
                }
            }
        }
        return SwapResult(out, feePart.add(amountIn.multiply(BigInteger.valueOf(1_000_000L - fee)).divide(BigInteger.valueOf(1_000_000L))))
    }

    /**
     * Uniswap v3 TickBitmap.nextInitializedTickWithinOneWord semantics.
     * Returns (tick, initialized) or null when the bitmap has zero words at all (caller falls back).
     */
    fun nextInitializedTickWithin(
        tick: Int,
        lte: Boolean,
        tickSpacing: Int,
        bitmapWord: (Int) -> BigInteger?
    ): Pair<Int, Boolean>? {
        val compressed = floorDiv(tick, tickSpacing)
        if (lte) {
            val wordPos = compressed shr 8
            val bitPos = compressed and 0xff
            val mask = BigInteger.ONE.shiftLeft(bitPos + 1).subtract(BigInteger.ONE)
            val firstWord = bitmapWord(wordPos) ?: return null
            val masked = firstWord.and(mask)
            if (masked.signum() != 0) {
                val bit = masked.bitLength() - 1
                val next = (wordPos * 256 + bit) * tickSpacing
                return next to (next == tick && isTickInitialized(bitmapWord, compressed, tickSpacing))
            }
            // No initialized tick in the rest of this word; search lower words. If the pool has no
            // bitmap words at all, fall back (null); a zero word is a valid "empty word".
            var pos = wordPos - 1
            var steps = 0
            while (steps++ < 7000) {
                val w = bitmapWord(pos)
                if (w == null) {
                    // Unknown word: treat as the end of the pool's loaded range (min tick).
                    return MIN_TICK to false
                }
                if (w.signum() != 0) {
                    val bit = w.bitLength() - 1
                    val next = (pos * 256 + bit) * tickSpacing
                    return next to isTickInitialized(bitmapWord, next / tickSpacing, tickSpacing)
                }
                if (pos <= -32768) break
                pos -= 1
            }
            return MIN_TICK to false
        } else {
            val c = compressed + 1
            val wordPos = c shr 8
            val bitPos = c and 0xff
            val mask = MAX_UINT256.shiftLeft(bitPos)
            val firstWord = bitmapWord(wordPos) ?: return null
            val masked = firstWord.and(mask)
            if (masked.signum() != 0) {
                val bit = lowestBit(masked)
                val next = (wordPos * 256 + bit) * tickSpacing
                return next to isTickInitialized(bitmapWord, next / tickSpacing, tickSpacing)
            }
            var pos = wordPos + 1
            var steps = 0
            while (steps++ < 7000) {
                val w = bitmapWord(pos)
                if (w == null) return MAX_TICK to false
                if (w.signum() != 0) {
                    val bit = lowestBit(w)
                    val next = (pos * 256 + bit) * tickSpacing
                    return next to isTickInitialized(bitmapWord, next / tickSpacing, tickSpacing)
                }
                if (pos >= 32767) break
                pos += 1
            }
            return MAX_TICK to false
        }
    }

    private fun isTickInitialized(bitmapWord: (Int) -> BigInteger?, compressed: Int, tickSpacing: Int): Boolean {
        val w = bitmapWord(compressed shr 8) ?: return false
        return w.testBit(compressed and 0xff)
    }

    private fun lowestBit(v: BigInteger): Int {
        var i = 0
        var x = v
        while (x.and(BigInteger.ONE).signum() == 0) {
            x = x.shiftRight(1)
            i++
        }
        return i
    }
}

/** In-memory Uniswap v3 pool state at one block (section 3.1). */
data class V3PoolSnapshot(
    val address: String,
    val token0: String,
    val token1: String,
    val feePips: Int,
    val tickSpacing: Int,
    val sqrtPriceX96: BigInteger,
    val tick: Int,
    val liquidity: BigInteger,
    val block: Long,
    /** wordPos -> bitmap word (uint256). Loaded from pool.tickBitmap(int16). */
    val bitmapWords: Map<Int, BigInteger> = emptyMap(),
    /** initialized tick -> liquidityNet (from pool.ticks(int24)). */
    val liquidityNet: Map<Int, BigInteger> = emptyMap()
) {
    fun bitmapWord(pos: Int): BigInteger? = bitmapWords[pos]
    fun liquidityNetAt(tick: Int): BigInteger? = liquidityNet[tick]
    fun tokenFor(zeroForOne: Boolean): String = if (zeroForOne) token1 else token0
}
