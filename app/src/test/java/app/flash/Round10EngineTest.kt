package app.flash

import app.flash.engine.UniswapV3Math
import app.flash.engine.V3PoolSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * Round 10 section 3.2: golden vectors for the local Uniswap v3 math used for route discovery.
 * TickMath constants come from Uniswap/v3-core TickMath.sol; the min/max sqrt ratio values are
 * the contract's MIN_SQRT_RATIO and MAX_SQRT_RATIO bound checks.
 */
class Round10EngineTest {

    @Test
    fun tickMathGoldenVectors() {
        assertEquals(BigInteger.ONE.shiftLeft(96), UniswapV3Math.getSqrtRatioAtTick(0))
        assertEquals(BigInteger.valueOf(4295128739L), UniswapV3Math.getSqrtRatioAtTick(-887272))
        // TickMath.MAX_SQRT_RATIO = getSqrtRatioAtTick(MAX_TICK) in Uniswap v3-core TickMath.sol.
        assertEquals(
            BigInteger("1461446703485210103287273052203988822378723970342"),
            UniswapV3Math.getSqrtRatioAtTick(887272)
        )
        // Price at tick 60 is 1.0001^60 = 1.006018... -> sqrt = 1.0030045...
        val r60 = UniswapV3Math.getSqrtRatioAtTick(60).toBigDecimal()
            .divide(BigInteger.ONE.shiftLeft(96).toBigDecimal(), java.math.MathContext.DECIMAL64)
            .toDouble()
        assertEquals(1.0030043541, r60, 1e-8)
        assertEquals(
            UniswapV3Math.getSqrtRatioAtTick(60).multiply(UniswapV3Math.getSqrtRatioAtTick(-60))
                .divide(UniswapV3Math.Q96).toDouble(),
            UniswapV3Math.Q96.toDouble(),
            UniswapV3Math.Q96.toDouble() * 1e-12
        )
    }

    @Test
    fun swapSingleRangeMatchesClosedForm() {
        val liquidity = BigInteger.TEN.pow(20)
        val sqrt = UniswapV3Math.Q96
        val fee = 3000
        // No initialized ticks in the bitmap window: a zero word is a valid empty word.
        val snap = V3PoolSnapshot(
            address = "0x0000000000000000000000000000000000000001",
            token0 = "0x0000000000000000000000000000000000000002",
            token1 = "0x0000000000000000000000000000000000000003",
            feePips = fee,
            tickSpacing = 60,
            sqrtPriceX96 = sqrt,
            tick = 0,
            liquidity = liquidity,
            block = 1L,
            bitmapWords = HashMap<Int, BigInteger>().apply {
                for (i in -100..100) put(i, BigInteger.ZERO)
            },
            liquidityNet = emptyMap()
        )
        val amountIn = BigInteger.TEN.pow(18)
        // zeroForOne: token0 in, token1 out. Price 1, 0.3% fee -> out slightly below 0.997e18.
        val res = UniswapV3Math.swapExactIn(snap, true, amountIn, { snap.bitmapWord(it) }, { snap.liquidityNetAt(it) })
        assertNotNull(res)
        val outHuman = res!!.amountOut.toDouble() / 1e18
        // L=1e20 and 1e18 in moves price ~2% (sqrt price ~1%), so out ~0.987.
        assertTrue("out=$outHuman", outHuman > 0.985 && outHuman < 0.989)
        // oneForZero: token1 in, token0 out, price up. Same closed form near price 1.
        val res2 = UniswapV3Math.swapExactIn(snap, false, amountIn, { snap.bitmapWord(it) }, { snap.liquidityNetAt(it) })
        assertNotNull(res2)
        val out2 = res2!!.amountOut.toDouble() / 1e18
        assertTrue("out2=$out2", out2 > 0.985 && out2 < 0.989)
    }

    @Test
    fun swapCrossesInitializedTick() {
        val liquidity = BigInteger.TEN.pow(20)
        val sqrt = UniswapV3Math.Q96
        // Bitmap: current compressed tick 0 is initialized at tick 0 (bit 0 of word 0) with
        // liquidityNet = -L/2, so crossing tick 0 halves the active liquidity.
        val words = HashMap<Int, BigInteger>()
        for (i in -100..100) words[i] = BigInteger.ZERO
        words[0] = BigInteger.ONE
        val snap = V3PoolSnapshot(
            address = "0x0000000000000000000000000000000000000001",
            token0 = "0x0000000000000000000000000000000000000002",
            token1 = "0x0000000000000000000000000000000000000003",
            feePips = 500,
            tickSpacing = 60,
            sqrtPriceX96 = sqrt,
            tick = 0,
            liquidity = liquidity,
            block = 1L,
            bitmapWords = words,
            liquidityNet = mapOf(0 to liquidity.negate().divide(BigInteger.TWO))
        )
        val amountIn = BigInteger.TEN.pow(18)
        val res = UniswapV3Math.swapExactIn(snap, true, amountIn, { snap.bitmapWord(it) }, { snap.liquidityNetAt(it) })
        assertNotNull(res)
        // Crossing tick 0 itself costs zero amount at price 1; the swap then runs with L/2,
        // so the price impact doubles and out is ~0.980.
        val out = res!!.amountOut.toDouble() / 1e18
        assertTrue("out=$out", out > 0.978 && out < 0.982)
    }
}
