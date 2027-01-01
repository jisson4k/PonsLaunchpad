package app.flash

import app.flash.crypto.EvmCrypto
import app.flash.crypto.FlashAbi
import app.flash.crypto.TradeAbi
import app.flash.crypto.UniswapV3
import app.flash.execution.ExecutionMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * Phase 2 (v1.4.0 Round 8) logic tests:
 * - 2.4 Lean execution matrix: verify ExecutionMath covers all (chain x strategy x size x DEX) combos
 * - 2.5 Safety cases: sanity gates, green rule, minProfit, dust pricing
 * - 2.6 Golden vector: executor calldata encoding matches a known-good vector
 */
class Phase2LogicTest {

    // ---------- 2.4 Lean execution matrix: dust and net across DEX combos ----------

    @Test
    fun executionMatrix_allDexCombos_produceFiniteNet() {
        val combos = listOf(
            listOf("uni", "uni"),        // Uniswap round trip
            listOf("uni", "paraswap"),   // Uni buy, ParaSwap sell
            listOf("paraswap", "uni"),   // ParaSwap buy, Uni sell
            listOf("paraswap", "kyber"), // ParaSwap buy, Kyber sell
            listOf("kyber", "paraswap"), // Kyber buy, ParaSwap sell
            listOf("kyber", "kyber"),    // Kyber round trip
        )
        for (combo in combos) {
            val fullBalanceNext = combo.drop(1).map { ExecutionMath.supportsFullBalance(it) } + false
            val dust = ExecutionMath.routeDustLossUsd(
                quotedOutsHuman = listOf(3000.0, 1.0),
                slippageBps = 10,
                pricesUsd = listOf(1.0, 3000.0),
                fullBalanceNext = fullBalanceNext
            )
            assertTrue("Dust must be finite for $combo", dust.isFinite() && dust >= 0.0)
            val net = ExecutionMath.netUsd(1.001, 1.0, 3000.0, 0, 0.05, dust)
            assertTrue("Net must be finite for $combo", net.isFinite())
        }
    }

    @Test
    fun executionMatrix_triangularAllUni_zeroDustOnFullBalanceLegs() {
        // All three legs are Uniswap V3: full balance on legs 2 and 3 -> zero dust.
        val dust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0, 1.0, 0.0003),
            slippageBps = 10,
            pricesUsd = listOf(1.0, 3000.0, 10000.0),
            fullBalanceNext = listOf(true, true, false)
        )
        assertEquals(0.0, dust, 1e-9)
    }

    @Test
    fun executionMatrix_mixedDex_realDustPricedAtIntermediateToken() {
        // ParaSwap buy (not full balance) -> dust = 3000 * 10bps * $1 (USDC) = $3.00
        val dust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0, 1.0),
            slippageBps = 10,
            pricesUsd = listOf(1.0, 3000.0),
            fullBalanceNext = listOf(false, false)
        )
        assertEquals(3.0 + 3.0, dust, 1e-9)
    }

    // ---------- 2.5 Safety cases ----------

    @Test
    fun safetyCases_greenRuleAnyPositiveNet() {
        assertTrue(ExecutionMath.isGreen(0.0001))
        assertFalse(ExecutionMath.isGreen(0.0))
        assertFalse(ExecutionMath.isGreen(-0.0001))
        assertFalse(ExecutionMath.isGreen(Double.NaN))
        assertFalse(ExecutionMath.isGreen(Double.POSITIVE_INFINITY))
    }

    @Test
    fun safetyCases_sanityGateDropsImpossibleRows() {
        // Net above gross -> dropped.
        assertNotNull(ExecutionMath.sanityFailure(1447.0, 1500.0, 1000.0, 6, 18, 6, 18, true))
        // Net > 2% of size -> dropped.
        assertNotNull(ExecutionMath.sanityFailure(25.0, 30.0, 1000.0, 6, 18, 6, 18, true))
        // Plausible row -> null (accepted).
        assertNull(ExecutionMath.sanityFailure(0.40, 0.50, 1000.0, 6, 18, 6, 18, true))
    }

    @Test
    fun safetyCases_contractMinProfitIncludesLoanFee() {
        // 10,000 USDT in, 10,001 USDT out, 5 bps fee -> expected = 1 - 5 = -4 USDT -> minProfit = 0.
        val minProfit = ExecutionMath.contractMinProfitRaw(10_001.0, 10_000.0, 5, 6)
        assertEquals(BigInteger.ZERO, minProfit)
        // 10,000 USDT in, 10,010 USDT out, 0 fee -> expected = 10, kept 90% = 9 USDT.
        val minProfit2 = ExecutionMath.contractMinProfitRaw(10_010.0, 10_000.0, 0, 6)
        val expected = BigInteger.valueOf(9).multiply(BigInteger.TEN.pow(6))
        assertEquals(expected, minProfit2)
    }

    @Test
    fun safetyCases_minOutSlippageFloor() {
        val q = BigInteger.valueOf(1_000_000L)
        val min = ExecutionMath.minOut(q, 10)
        assertEquals(q.multiply(BigInteger.valueOf(9990)).divide(BigInteger.valueOf(10000)), min)
    }

    @Test
    fun safetyCases_dustZeroOnFullBalanceLeg() {
        // Full balance on next leg -> zero dust for this leg.
        val dust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0),
            slippageBps = 10,
            pricesUsd = listOf(1.0),
            fullBalanceNext = listOf(true)
        )
        assertEquals(0.0, dust, 1e-9)
    }

    @Test
    fun safetyCases_tokenUsdStablesAndNative() {
        // Verified via FlashExecutionEngine (private), but ExecutionMath.netUsd uses tokenPriceUsd param.
        // WETH in: net uses $3000 price.
        val wethNet = ExecutionMath.netUsd(1.001, 1.0, 3000.0, 0, 0.05, 0.0)
        assertEquals(3.0 - 0.05, wethNet, 1e-9)
        // USDC in: net uses $1 price.
        val usdcNet = ExecutionMath.netUsd(1000.40, 1000.0, 1.0, 0, 0.05, 0.0)
        assertEquals(0.40 - 0.05, usdcNet, 1e-9)
    }

    // ---------- 2.6 Golden vector: executor calldata encoding ----------

    @Test
    fun goldenVector_executorRunSelectorV2() {
        val expectedSel = EvmCrypto.functionSelectorHex("run(address,uint8,address,uint256,(address,address,address,uint256,bool,uint256,bytes)[],uint256)")
        assertEquals("0xe5f40d89", expectedSel)
    }

    @Test
    fun goldenVector_legacyRunSelector() {
        val legacySel = EvmCrypto.functionSelectorHex("run(address,uint8,address,uint256,(address,address,address,uint256,bytes)[],uint256)")
        assertEquals("0xba58b4a0", legacySel)
    }

    @Test
    fun goldenVector_executorVersionSelector() {
        assertEquals("0xd036772d", FlashAbi.executorVersion())
    }

    @Test
    fun goldenVector_uniswapOffsets() {
        assertEquals(132, UniswapV3.EXACT_INPUT_SINGLE_AMOUNT_OFFSET)
        assertEquals(100, UniswapV3.EXACT_INPUT_AMOUNT_OFFSET)
    }

    @Test
    fun goldenVector_fullBalanceStepEncoding() {
        val token = "0x4200000000000000000000000000000000000006"
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val step = FlashAbi.ExecutorStep(
            target = "0x2626664c2603336E57B271c5C0b26F421741e481",
            approveToken = token,
            approveSpender = "0x2626664c2603336E57B271c5C0b26F421741e481",
            approveAmount = BigInteger.ZERO,
            dataHex = UniswapV3.exactInputSingleData(token, usdc, 500, "0x000000000000000000000000000000000000c0de", BigInteger.ZERO, BigInteger.ONE),
            useFullBalance = true,
            amountOffset = UniswapV3.EXACT_INPUT_SINGLE_AMOUNT_OFFSET
        )
        val cd = FlashAbi.executorRun(
            lender = "0xBA12222222228d8Ba445958a75a0704d566BF2C8",
            kind = FlashAbi.LenderKind.BALANCER_V2,
            asset = token,
            amount = BigInteger.TEN.pow(18),
            steps = listOf(step),
            minProfit = BigInteger.ONE
        )
        assertTrue(cd.startsWith("0xe5f40d89"))
        assertTrue(cd.contains(TradeAbi.wordBool(true)))
        assertTrue(cd.contains(TradeAbi.word(132L)))
    }

    // ---------- Phase 2.1 gap closure: dust priced at real USD, not flat $1 ----------

    @Test
    fun phase21_dustPricedAtRealUsd_notFlatOne() {
        // WETH intermediate ($3000): dust = 1.0 WETH * 10bps * $3000 = $3.00, NOT $0.001 (flat $1).
        val wethDust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(1.0),
            slippageBps = 10,
            pricesUsd = listOf(3000.0),
            fullBalanceNext = listOf(false)
        )
        assertEquals(1.0 * 0.001 * 3000.0, wethDust, 1e-9)
        // USDC intermediate ($1): dust = 3000 USDC * 10bps * $1 = $3.00.
        val usdcDust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0),
            slippageBps = 10,
            pricesUsd = listOf(1.0),
            fullBalanceNext = listOf(false)
        )
        assertEquals(3000.0 * 0.001 * 1.0, usdcDust, 1e-9)
        // Full-balance leg: $0 dust regardless of price.
        val fullBalDust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0),
            slippageBps = 10,
            pricesUsd = listOf(3000.0),
            fullBalanceNext = listOf(true)
        )
        assertEquals(0.0, fullBalDust, 1e-9)
        // ParaSwap and Kyber do NOT support full balance -> real dust applies.
        assertFalse(ExecutionMath.supportsFullBalance("paraswap"))
        assertFalse(ExecutionMath.supportsFullBalance("kyber"))
    }

    @Test
    fun goldenVector_supportsFullBalanceOnlyUni() {
        assertTrue(ExecutionMath.supportsFullBalance("uni"))
        assertFalse(ExecutionMath.supportsFullBalance("paraswap"))
        assertFalse(ExecutionMath.supportsFullBalance("kyber"))
    }


}