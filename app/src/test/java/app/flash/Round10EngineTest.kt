package app.flash

import app.flash.engine.PoolLogs
import app.flash.engine.PoolStateStream
import app.flash.engine.TernarySearch
import app.flash.engine.UniswapV2Math
import app.flash.engine.UniswapV2Venues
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

    @Test
    fun uniswapV2AmountOutGoldenVectors() {
        // Closed form UniswapV2Library.getAmountOut: in=1e18, reserves 1e21/1e21, fee 30 bps ->
        // 0.997e18 * 1e21 / (1e21 + 0.997e18) = 0.996006981...e18.
        val out = UniswapV2Math.amountOut(
            BigInteger.TEN.pow(18), BigInteger.TEN.pow(21), BigInteger.TEN.pow(21), 30
        )
        assertEquals("996006981039903216", out.toString())
        // PancakeSwap v2 25 bps fee on the same reserves.
        val outCake = UniswapV2Math.amountOut(
            BigInteger.TEN.pow(18), BigInteger.TEN.pow(21), BigInteger.TEN.pow(21), 25
        )
        assertEquals("996505985279683515", outCake.toString())
        // Zero / empty reserves never produce an output.
        assertEquals(BigInteger.ZERO, UniswapV2Math.amountOut(BigInteger.TEN, BigInteger.ZERO, BigInteger.TEN, 30))
        assertEquals(BigInteger.ZERO, UniswapV2Math.amountOut(BigInteger.TEN, BigInteger.TEN, BigInteger.ZERO, 30))
    }

    @Test
    fun uniswapV2SwapCalldataMatchesRouterAbi() {
        val data = UniswapV2Math.swapExactTokensForTokensData(
            "0x0000000000000000000000000000000000000011",
            "0x0000000000000000000000000000000000000022",
            BigInteger.valueOf(1000), BigInteger.valueOf(900),
            "0x0000000000000000000000000000000000000033"
        )
        // selector + 8 words: amountIn, minOut, offset 160, recipient, deadline(max), len 2, tokenIn, tokenOut.
        assertEquals(10 + 64 * 8, data.length)
        assertTrue(data.startsWith("0x38ed1739"))
        val words = app.flash.crypto.TradeAbi.words("0x" + data.removePrefix("0x38ed1739"))
        assertEquals(BigInteger.valueOf(1000), words[0])
        assertEquals(BigInteger.valueOf(900), words[1])
        assertEquals(BigInteger.valueOf(160), words[2])
        assertEquals(BigInteger.valueOf(2), words[5])
        assertEquals(BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE), words[4])
    }

    @Test
    fun v2VenuesAreVerifiedPerChain() {
        // Every venue id is unique per chain and every entry has a router and a factory address.
        for ((chain, venues) in UniswapV2Venues.BY_CHAIN) {
            assertTrue("$chain has no v2 venue", venues.isNotEmpty())
            assertEquals(venues.size, venues.map { it.id }.distinct().size)
            for (v in venues) {
                assertTrue("$chain/${v.id} router", v.router.startsWith("0x") && v.router.length == 42)
                assertTrue("$chain/${v.id} factory", v.factory.startsWith("0x") && v.factory.length == 42)
                assertTrue("$chain/${v.id} fee", v.feeBps in 1..99)
            }
        }
        assertNotNull(UniswapV2Venues.venueById("eth", "uni2"))
        assertNotNull(UniswapV2Venues.venueById("eth", "sushi2"))
        assertNotNull(UniswapV2Venues.venueById("arb", "sushi2"))
        assertNotNull(UniswapV2Venues.venueById("base", "baseswap"))
        assertNotNull(UniswapV2Venues.venueById("bnb", "cake2"))
    }

    @Test
    fun poolLogTopicsAndDecoding() {
        // Topics from `cast keccak` of the official Uniswap v3/v2 event signatures.
        assertEquals("0xc42079f94a6350d7e6235f29174924f928cc2ac818eb64fed8004e115fbcca67", PoolLogs.TOPIC_V3_SWAP)
        assertEquals("0x1c411e9a96e071241c2f21f7726b17ae89e3cab4c78be50e062b03a9fffbbad1", PoolLogs.TOPIC_V2_SYNC)
        // Swap data: amount0, amount1, sqrtPriceX96, liquidity, tick.
        val sqrt = UniswapV3Math.Q96
        val data = "0x" + app.flash.crypto.TradeAbi.word(-500L) + app.flash.crypto.TradeAbi.word(1000L) +
            app.flash.crypto.TradeAbi.word(sqrt) + app.flash.crypto.TradeAbi.word(BigInteger.TEN.pow(18)) +
            app.flash.crypto.TradeAbi.word(-203022L)
        val swap = PoolLogs.decodeV3Swap(data)
        assertNotNull(swap)
        assertEquals(sqrt, swap!!.sqrtPriceX96)
        assertEquals(BigInteger.TEN.pow(18), swap.liquidity)
        assertEquals(-203022, swap.tick)
        assertTrue(PoolLogs.decodeV3Swap("0x") == null)
        // Sync data: reserve0, reserve1.
        val syncData = "0x" + app.flash.crypto.TradeAbi.word(123456789L) + app.flash.crypto.TradeAbi.word(987654321L)
        val sync = PoolLogs.decodeV2Sync(syncData)
        assertNotNull(sync)
        assertEquals(BigInteger.valueOf(123456789L), sync!!.reserve0)
        assertEquals(BigInteger.valueOf(987654321L), sync.reserve1)
    }

    @Test
    fun poolStreamOnlyUpgradesVerifiedPublicHosts() {
        assertEquals("wss://ethereum-rpc.publicnode.com", PoolStateStream.endpointFor("https://ethereum-rpc.publicnode.com"))
        assertEquals("wss://base-rpc.publicnode.com", PoolStateStream.endpointFor("https://base-rpc.publicnode.com/"))
        assertEquals("wss://arbitrum-one-rpc.publicnode.com", PoolStateStream.endpointFor("https://arbitrum-one-rpc.publicnode.com"))
        // Fork / local / arbitrary RPCs never get a WebSocket stream.
        assertTrue(PoolStateStream.endpointFor("http://127.0.0.1:8547") == null)
        assertTrue(PoolStateStream.endpointFor("https://example.invalid/rpc") == null)
    }

    @Test
    fun ternarySearchFindsConcavePeak() = kotlinx.coroutines.runBlocking {
        // f(x) = -(x - 500)^2 + 100 on [0, 10000]: the discrete peak is at x = 500.
        val best = TernarySearch.maxOn(BigInteger.ZERO, BigInteger.valueOf(10000), 48) { x ->
            val d = x.toDouble() - 500.0
            -(d * d) + 100.0
        }
        assertNotNull(best)
        assertTrue("best=$best", best!! >= BigInteger.valueOf(497) && best <= BigInteger.valueOf(503))
        // A flat objective still returns a point inside the range.
        val flat = TernarySearch.maxOn(BigInteger.ONE, BigInteger.valueOf(100), 16) { 1.0 }
        assertNotNull(flat)
        assertTrue(flat!! >= BigInteger.ONE && flat <= BigInteger.valueOf(100))
        // Invalid ranges return null.
        assertTrue(TernarySearch.maxOn(BigInteger.valueOf(-1), BigInteger.TEN) { 1.0 } == null)
        assertTrue(TernarySearch.maxOn(BigInteger.TEN, BigInteger.ONE) { 1.0 } == null)
    }

    @Test
    fun executorCapabilitiesGateStrategiesOnVersionAndRuntime() {
        // Selectors verified with `cast sig` on contracts/src/FlashExecutor.sol v4.
        val v4Runtime = "0x6080" + app.flash.crypto.ExecutorCapabilities.SEL_UNI_V2_CALLBACK +
            app.flash.crypto.ExecutorCapabilities.SEL_UNI_V3_FLASH_CALLBACK +
            app.flash.crypto.ExecutorCapabilities.SEL_ERC3156_ON_FLASH_LOAN + "00".repeat(60)
        assertTrue(app.flash.crypto.ExecutorCapabilities.isV4Runtime(v4Runtime))
        assertTrue(!app.flash.crypto.ExecutorCapabilities.isV4Runtime("0x6080"))
        // v4 with all callbacks -> every strategy; old v3 -> Arbitrage/Triangle only.
        assertEquals(
            app.flash.data.FlashStrategy.entries.toSet(),
            app.flash.crypto.ExecutorCapabilities.strategiesFor(4, true)
        )
        assertEquals(
            setOf(app.flash.data.FlashStrategy.ARBITRAGE, app.flash.data.FlashStrategy.TRIANGULAR),
            app.flash.crypto.ExecutorCapabilities.strategiesFor(3, false)
        )
        // A v4 number without the runtime selectors stays gated (no false capability claim).
        assertEquals(2, app.flash.crypto.ExecutorCapabilities.strategiesFor(4, false).size)
        assertTrue(app.flash.crypto.ExecutorCapabilities.missingFeatures(4, true).isEmpty())
        assertTrue(app.flash.crypto.ExecutorCapabilities.missingFeatures(3, false).isNotEmpty())
        assertNotNull(
            app.flash.crypto.ExecutorCapabilities.blockReason(app.flash.data.FlashStrategy.PEG, 3, "Base", false)
        )
        assertTrue(
            app.flash.crypto.ExecutorCapabilities.blockReason(app.flash.data.FlashStrategy.PEG, 4, "Base", true) == null
        )
    }
}
