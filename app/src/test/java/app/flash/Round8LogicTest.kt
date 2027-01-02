package app.flash

import app.flash.crypto.EvmCrypto
import app.flash.crypto.ExecutorDiscovery
import app.flash.crypto.FlashAbi
import app.flash.crypto.TradeAbi
import app.flash.crypto.UniswapV3
import app.flash.data.FlashSettings
import app.flash.execution.ExecutionMath
import app.flash.execution.NonceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import kotlinx.coroutines.runBlocking

/**
 * Round 8 (v1.4.0) pure logic tests: A1 full-balance sizing and dust, A2 multi-asset net math,
 * A3 gas USD, sanity gates, green rule, B1 prior runtime hash list, B2 legacy selector fallback,
 * B4 executor version label, new executor calldata encoding and nonce cache.
 */
class Round8LogicTest {

    // ---------- A1: full-balance sizing and dust ----------

    @Test
    fun onlyUniswapV3SupportsFullBalance() {
        assertTrue(ExecutionMath.supportsFullBalance("uni"))
        assertFalse(ExecutionMath.supportsFullBalance("paraswap"))
        assertFalse(ExecutionMath.supportsFullBalance("kyber"))
    }

    @Test
    fun fullBalanceIntermediateCarriesNoDust() {
        // 3000 USDC quoted on the buy leg, and the next leg (Uniswap V3) spends the full balance.
        val noDust = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0, 1.0),
            slippageBps = 10,
            pricesUsd = listOf(1.0, 3000.0),
            fullBalanceNext = listOf(true, false)
        )
        // Only the second intermediate (final leg not full balance) adds dust: 1 WETH * 10 bps * $3000 = $3.
        assertEquals(3.0, noDust, 1e-9)
        // With full balance on both intermediates there is zero dust: no 10 bps haircut.
        val allFull = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0, 1.0),
            slippageBps = 10,
            pricesUsd = listOf(1.0, 3000.0),
            fullBalanceNext = listOf(true, true)
        )
        assertEquals(0.0, allFull, 0.0)
        // Option 1 (not full balance) keeps the real dust on the intermediate, valued at its own price.
        val option1 = ExecutionMath.routeDustLossUsd(
            quotedOutsHuman = listOf(3000.0, 1.0),
            slippageBps = 10,
            pricesUsd = listOf(1.0, 3000.0),
            fullBalanceNext = listOf(false, false)
        )
        assertEquals(3.0 + 3.0, option1, 1e-9)
    }

    @Test
    fun fullBalanceStepEncodedInExecutorCalldata() {
        val target = "0x2626664c2603336E57B271c5C0b26F421741e481"
        val token = "0x4200000000000000000000000000000000000006"
        val step = FlashAbi.ExecutorStep(
            target = target,
            approveToken = token,
            approveSpender = target,
            approveAmount = BigInteger.ZERO,
            dataHex = UniswapV3.exactInputSingleData(token, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", 500, target, BigInteger.ZERO, BigInteger.ONE),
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
        val expectedSel = EvmCrypto.functionSelectorHex("run(address,uint8,address,uint256,(address,address,address,uint256,bool,uint256,bytes)[],uint256)")
        assertEquals("0xe5f40d89", expectedSel)
        assertTrue(cd.startsWith(expectedSel))
        // bool true word and offset 132 word are present in the encoded step head.
        assertTrue(cd.contains(TradeAbi.wordBool(true)))
        assertTrue(cd.contains(TradeAbi.word(132L)))
        // FlashExecutor v2 version selector (cast sig "executorVersion()" = 0xd036772d).
        assertEquals("0xd036772d", FlashAbi.executorVersion())
    }

    @Test
    fun uniswapOffsetsMatchVerifiedLayout() {
        assertEquals(132, UniswapV3.EXACT_INPUT_SINGLE_AMOUNT_OFFSET)
        assertEquals(100, UniswapV3.EXACT_INPUT_AMOUNT_OFFSET)
        val amountIn = BigInteger.valueOf(123_456_789L)
        val single = UniswapV3.exactInputSingleData(
            "0x4200000000000000000000000000000000000006",
            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            500, "0x000000000000000000000000000000000000c0de", amountIn, BigInteger.ONE
        )
        // Word at byte offset 132 (selector 4 bytes included) is amountIn.
        val hex = single.removePrefix("0x")
        val at132 = hex.substring(132 * 2, 132 * 2 + 64)
        assertEquals(TradeAbi.word(amountIn), at132)
        val multi = UniswapV3.exactInputData(
            listOf("0x4200000000000000000000000000000000000006", "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"),
            listOf(500), "0x000000000000000000000000000000000000c0de", amountIn, BigInteger.ONE
        )
        val mhex = multi.removePrefix("0x")
        assertEquals("b858183f", mhex.substring(0, 8))
        assertEquals(TradeAbi.word(amountIn), mhex.substring(100 * 2, 100 * 2 + 64))
    }

    // ---------- A2: multi-asset net math ----------

    @Test
    fun multiAssetNetUsesLoanTokenPriceAndNativeGas() {
        // WETH in: 1 WETH ($3000) out 1.001 WETH, no fee, $0.05 gas, no dust.
        val wethNet = ExecutionMath.netUsd(1.001, 1.0, 3000.0, 0, 0.05, 0.0)
        assertEquals(3.0 - 0.05, wethNet, 1e-9)
        // USDC in: 1000 USDC out 1000.40 USDC, no fee, $0.05 gas, no dust.
        val usdcNet = ExecutionMath.netUsd(1000.40, 1000.0, 1.0, 0, 0.05, 0.0)
        assertEquals(0.40 - 0.05, usdcNet, 1e-9)
        // USDT in with a 5 bps Aave fee: 10,000 USDT out 10,001 USDT -> gross $1 - fee $5 - gas $0.05.
        val usdtNet = ExecutionMath.netUsd(10_001.0, 10_000.0, 1.0, 5, 0.05, 0.0)
        assertEquals(1.0 - 5.0 - 0.05, usdtNet, 1e-9)
        // Gas is always native USD, regardless of the loan token: 250k gas * 2 gwei * $3000 = $1.50.
        val gas = ExecutionMath.gasUsd(250_000L, BigInteger.valueOf(2_000_000_000L), 3000.0)
        assertEquals(1.5, gas, 1e-9)
        // Green rule: any net above $0 is green (no floor).
        assertTrue(ExecutionMath.isGreen(0.0001))
        assertFalse(ExecutionMath.isGreen(0.0))
        assertFalse(ExecutionMath.isGreen(-0.0001))
        // Sanity gates still drop impossible rows.
        assertNotNull(ExecutionMath.sanityFailure(1447.0, 1500.0, 1000.0, 6, 18, 6, 18, true))
        assertNull(ExecutionMath.sanityFailure(0.40, 0.50, 1000.0, 6, 18, 6, 18, true))
    }

    // ---------- B1/B2/B4: prior runtime hash, legacy selectors, version ----------

    @Test
    fun priorRuntimeHashListRecognisesV130Build() {
        // flash-v1.3.0 / flash-v1.2.0 runtime keccak (solc 0.8.24, optimizer 200, cancun, owner zeroed).
        val v130 = "0x3c674924e35a1af987b9656fa969dec216db106a0be7386daa084db64289561b"
        assertTrue(ExecutorDiscovery.PRIOR_RUNTIME_CODE_HASHES.contains(v130))
        assertEquals(
            v130,
            ExecutorDiscovery.normalizeHash("0x3C674924E35A1AF987B9656FA969DEC216DB106A0BE7386DAA084DB64289561B")
        )
        // Owner immutable word is zeroed before hashing, so two owners give the same hash.
        val ownerA = "0x1111111111111111111111111111111111111111"
        val ownerB = "0x2222222222222222222222222222222222222222"
        val codeA = "0x6000" + "0".repeat(24) + ownerA.removePrefix("0x")
        val codeB = "0x6000" + "0".repeat(24) + ownerB.removePrefix("0x")
        assertEquals(
            ExecutorDiscovery.runtimeCodeKeccak(codeA, ownerA),
            ExecutorDiscovery.runtimeCodeKeccak(codeB, ownerB)
        )
    }

    @Test
    fun legacyExecutorsAreRecognisedByFunctionSelectors() {
        // Runtime carrying sweep(), setAllowedTargets(), allowedTargets() and the v1 run() selector.
        val legacyCode = "0x6080" + "b8dc491b" + "01e2ae55" + "b8fe8d5f" + "ba58b4a0" + "00".repeat(40)
        assertTrue(ExecutorDiscovery.hasExecutorSelectors(legacyCode))
        val v2Code = "0x6080" + "b8dc491b" + "01e2ae55" + "b8fe8d5f" + "e5f40d89" + "d036772d" + "00".repeat(40)
        assertTrue(ExecutorDiscovery.hasExecutorSelectors(v2Code))
        // Missing run() or the view selectors -> not an executor.
        assertFalse(ExecutorDiscovery.hasExecutorSelectors("0x6080" + "b8dc491b" + "01e2ae55" + "b8fe8d5f"))
        assertFalse(ExecutorDiscovery.hasExecutorSelectors("0x" + "12".repeat(200)))
        val old = ExecutorDiscovery.DiscoveryResult("base", "0xabc", 3, 1, note = "Older executor found", version = 1, isLegacy = true)
        assertEquals("v1 (older)", old.versionLabel)
        val current = ExecutorDiscovery.DiscoveryResult("base", "0xabc", 4, 2, note = "Executor found on-chain", version = 2)
        assertEquals("v2", current.versionLabel)
    }

    @Test
    fun nonceCacheIncrementsLocallyAndResyncsOnError() = runBlocking {
        var fetchCount = 0
        val nm = NonceManager { _, _, _ -> fetchCount++; BigInteger.valueOf(100) }
        assertEquals(BigInteger.valueOf(100), nm.next(8453L, "rpc", "0xAbC"))
        assertEquals(BigInteger.valueOf(101), nm.next(8453L, "rpc", "0xabc"))
        assertEquals(1, fetchCount)
        nm.resync(8453L, "0xabc")
        assertEquals(BigInteger.valueOf(100), nm.next(8453L, "rpc", "0xabc"))
        assertEquals(2, fetchCount)
    }

    @Test
    fun versionIsBumpedEverywhere() {
        assertEquals("1.6.0", FlashSettings.APP_VERSION)
        assertEquals(23, FlashSettings.VERSION_CODE)
    }
}
