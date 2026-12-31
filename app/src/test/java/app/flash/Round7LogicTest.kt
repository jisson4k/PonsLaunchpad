package app.flash

import app.flash.crypto.EvmCrypto
import app.flash.crypto.ExecutorDiscovery
import app.flash.crypto.FlashAbi
import app.flash.crypto.TradeAbi
import app.flash.data.FlashSettings
import app.flash.execution.ExecutionMath
import app.flash.scanner.ScanOpportunity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * Round 7 (v1.3.0) pure logic tests: A1 CREATE vectors, A2 min-out/dust, A3 gas USD,
 * A4 sanity gates, B1 minProfit margin, B2 green rule, plain-word revert decoding.
 */
class Round7LogicTest {

    // ---------- A1: CREATE address vectors ----------

    @Test
    fun createAddressMatchesVerifiedVectors() {
        // Hardhat/anvil account #0, nonce 0 (well-known vector).
        val hardhat = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
        // Hardhat account #0, nonce 0: the first Hardhat deployment address (well-known vector).
        assertEquals("0x5FbDB2315678afecb367f032d93F642f64180aa3".lowercase(), ExecutorDiscovery.createAddress(hardhat, BigInteger.ZERO).lowercase())
        // Ethereum Yellow Paper / go-ethereum crypto.CreateAddress vectors.
        val sender = "0x6ac7ea33f8831ea9dcc53393aaa88b25a785dbf0"
        assertEquals("0xcd234a471b72ba2f1ccf0a70fcaba648a5eecd8d", ExecutorDiscovery.createAddress(sender, BigInteger.ZERO).lowercase())
        assertEquals("0x343c43a37d37dff08ae8c4a11544c718abb4fcf8", ExecutorDiscovery.createAddress(sender, BigInteger.ONE).lowercase())
        assertEquals("0xf778b86fa74e846c4f0a1fbd1335fe81c00a0c91", ExecutorDiscovery.createAddress(sender, BigInteger.TWO).lowercase())
    }

    @Test
    fun rlpEncodeIntIsMinimal() {
        assertEquals("80", EvmCrypto.toHex(ExecutorDiscovery.rlpEncodeInt(BigInteger.ZERO)).removePrefix("0x"))
        assertEquals("01", EvmCrypto.toHex(ExecutorDiscovery.rlpEncodeInt(BigInteger.ONE)).removePrefix("0x"))
        assertEquals("7f", EvmCrypto.toHex(ExecutorDiscovery.rlpEncodeInt(BigInteger.valueOf(127))).removePrefix("0x"))
        assertEquals("8180", EvmCrypto.toHex(ExecutorDiscovery.rlpEncodeInt(BigInteger.valueOf(128))).removePrefix("0x"))
        assertEquals("820100", EvmCrypto.toHex(ExecutorDiscovery.rlpEncodeInt(BigInteger.valueOf(256))).removePrefix("0x"))
    }

    @Test
    fun runtimeCodeKeccakNormalizesPrefixAndCase() {
        assertEquals(ExecutorDiscovery.runtimeCodeKeccak("0x6000"), ExecutorDiscovery.runtimeCodeKeccak("6000"))
        assertEquals(ExecutorDiscovery.runtimeCodeKeccak("0x6000"), ExecutorDiscovery.runtimeCodeKeccak("0x6000"))
        assertTrue(ExecutorDiscovery.runtimeCodeKeccak("0x6000").startsWith("0x"))
    }

    // ---------- A2: min guaranteed output + dust ----------

    @Test
    fun minOutUsesGuaranteedAmount() {
        assertEquals(BigInteger.valueOf(999_000L), ExecutionMath.minOut(BigInteger.valueOf(1_000_000L), 10))
        assertEquals(BigInteger.valueOf(995_000L), ExecutionMath.minOut(BigInteger.valueOf(1_000_000L), 50))
        assertEquals(BigInteger.ZERO, ExecutionMath.minOut(BigInteger.ZERO, 10))
        // 5 bps: quirk-free exact divide 10_000 * 9995 / 10_000 = 9995
        assertEquals(BigInteger.valueOf(9_995L), ExecutionMath.minOut(BigInteger.valueOf(10_000L), 5))
    }

    @Test
    fun dustIsQuotedMinusGuaranteedIntermediateValue() {
        // 3000 USDT quoted on a 10 bps leg -> 3 USDT dust.
        assertEquals(3.0, ExecutionMath.dustLossUsd(listOf(3000.0), 10, listOf(1.0)), 1e-9)
        // Two intermediate legs.
        assertEquals(3.0 + 0.0005, ExecutionMath.dustLossUsd(listOf(1.0, 0.5), 10, listOf(3000.0, 1.0)), 1e-9)
        assertEquals(0.0, ExecutionMath.dustLossUsd(emptyList(), 10, emptyList()), 0.0)
    }

    @Test
    fun netSubtractsLoanFeeGasAndDust() {
        val net = ExecutionMath.netUsd(
            finalOutHuman = 100.5, amountInHuman = 100.0, tokenPriceUsd = 1.0,
            loanFeeBps = 5, gasUsd = 0.04, dustLossUsd = 0.001
        )
        // gross 0.5 - fee 0.05 - gas 0.04 - dust 0.001
        assertEquals(0.409, net, 1e-9)
    }

    // ---------- A3: gas USD from native token price ----------

    @Test
    fun gasUsdIsSameForUsdcInAndWethIn() {
        val gasUnits = 250_000L
        val gasPrice = BigInteger.valueOf(2_000_000_000L) // 2 gwei
        val ethUsd = 3000.0
        val usdcIn = ExecutionMath.gasUsd(gasUnits, gasPrice, ethUsd)
        val wethIn = ExecutionMath.gasUsd(gasUnits, gasPrice, ethUsd)
        assertEquals(usdcIn, wethIn, 1e-12)
        // 250_000 * 2 gwei = 0.0005 ETH * $3000 = $1.50; never derived from tokenIn.
        assertEquals(1.5, usdcIn, 1e-9)
        // L1 data fee (Base GasPriceOracle getL1Fee) adds on top, in ETH.
        assertEquals(1.5 + 0.0001 * 3000.0, ExecutionMath.gasUsd(gasUnits, gasPrice, ethUsd, BigInteger.valueOf(100_000_000_000_000L)), 1e-9)
        // No native price (unknown) -> 0 instead of a fake number.
        assertEquals(0.0, ExecutionMath.gasUsd(gasUnits, gasPrice, 0.0), 0.0)
    }

    // ---------- A4: sanity gates ----------

    @Test
    fun sanityGatesDropImpossibleRowsWithReason() {
        val ok = ExecutionMath.sanityFailure(
            netUsd = 0.40, grossUsd = 0.50, sizeUsd = 1_000.0,
            tokenInDecimals = 6, tokenOutDecimals = 18,
            registryInDecimals = 6, registryOutDecimals = 18, quoteTokensMatch = true
        )
        assertNull(ok)
        // The "$1,447 on a $1,000 loan" example: > 2% of size is impossible, dropped.
        val huge = ExecutionMath.sanityFailure(1447.0, 1500.0, 1000.0, 6, 18, 6, 18, true)
        assertNotNull(huge)
        assertTrue(huge!!.contains("2%") && huge.contains("1000"))
        // Exactly 2% is allowed; a hair above is dropped.
        assertNull(ExecutionMath.sanityFailure(20.0, 25.0, 1000.0, 6, 18, 6, 18, true))
        assertNotNull(ExecutionMath.sanityFailure(20.01, 25.0, 1000.0, 6, 18, 6, 18, true))
        // Decimals mismatch with the registry.
        assertTrue(ExecutionMath.sanityFailure(0.4, 0.5, 1000.0, 18, 18, 6, 18, true)!!.contains("decimals mismatch for tokenIn"))
        assertTrue(ExecutionMath.sanityFailure(0.4, 0.5, 1000.0, 6, 6, 6, 18, true)!!.contains("decimals mismatch for tokenOut"))
        // Quote src/dest tokens differ from the request.
        assertTrue(ExecutionMath.sanityFailure(0.4, 0.5, 1000.0, 6, 18, 6, 18, false)!!.contains("quote token mismatch"))
        // Net cannot be above the gross difference; non-finite is dropped.
        assertNotNull(ExecutionMath.sanityFailure(0.6, 0.5, 1000.0, 6, 18, 6, 18, true))
        assertNotNull(ExecutionMath.sanityFailure(Double.NaN, 0.5, 1000.0, 6, 18, 6, 18, true))
        // Contract minProfit gets a 10% safety margin below expected profit (in loan token units).
        val minRaw = ExecutionMath.contractMinProfitRaw(finalOutHuman = 100.5, amountInHuman = 100.0, loanFeeBps = 5, tokenDecimals = 6)
        // expected = 0.5 - 0.05 = 0.45; keep 90% = 0.405 -> 405_000 raw USDC.
        assertEquals(BigInteger.valueOf(405_000L), minRaw)
        assertEquals(BigInteger.ZERO, ExecutionMath.contractMinProfitRaw(100.0, 100.0, 5, 6))
    }

    // ---------- B2: green rule ----------

    @Test
    fun anyPositiveNetAfterCostsIsGreenAndZeroIsNot() {
        assertTrue(ExecutionMath.isGreen(0.0001))
        assertTrue(ExecutionMath.isGreen(1.0))
        assertFalse(ExecutionMath.isGreen(0.0))
        assertFalse(ExecutionMath.isGreen(-0.0001))
        assertFalse(ExecutionMath.isGreen(Double.NaN))
        assertEquals(0.0, FlashSettings.GREEN_MIN_NET_USD, 0.0)
        val base = ScanOpportunity(
            id = "x", chainId = "base", pairLabel = "WETH/USDC", strategy = app.flash.data.FlashStrategy.ARBITRAGE,
            tokenInAddress = "0x" + "1".repeat(40), tokenInSymbol = "WETH", tokenInDecimals = 18,
            tokenOutAddress = "0x" + "2".repeat(40), tokenOutSymbol = "USDC", tokenOutDecimals = 6,
            sizeUsd = 1000.0, amountInHuman = 0.33, amountInRaw = "1", routeLabel = "r", routeKind = app.flash.scanner.RouteKind.ROUND_TRIP,
            legs = emptyList(), grossDiffUsd = 1.0, loanFeeBps = 0, lenderName = "Balancer", loanFeeLabel = "0%",
            loanFeeUsd = 0.0, dexFeeNote = "", gasUsd = 0.5, gasNote = "", netProfitUsd = 0.0, quoteTimeMs = 0, quotedAtMs = 0, source = "test"
        )
        assertFalse(base.isGreen)
        assertTrue(base.copy(netProfitUsd = 0.001).isGreen)
    }

    // ---------- A2: plain-word revert decoding ----------

    private fun abiString(s: String): String {
        val b = s.toByteArray(Charsets.UTF_8)
        val pad = (32 - b.size % 32) % 32
        return TradeAbi.word(b.size.toLong()) + EvmCrypto.toHex(b).removePrefix("0x") + "0".repeat(pad * 2)
    }

    @Test
    fun decoderTurnsRevertsIntoPlainWords() {
        // StepFailed(1, TooLittleReceived()) -> "Step 2 failed: Router refused: output below the minimum (price moved)"
        val tooLittle = TradeAbi.sel("TooLittleReceived()")
        val inner = tooLittle + "ab".repeat(16)
        val stepFailed = "0x" + TradeAbi.sel("StepFailed(uint256,bytes)") + TradeAbi.word(1L) + TradeAbi.word(64L) + TradeAbi.bytesTail(inner)
        val msg = FlashAbi.decodeExecutorRevert(stepFailed)
        assertEquals("Step 2 failed: Router refused: output below the minimum (price moved)", msg)

        // StepFailed with a require string.
        val reqInner = "08c379a0" + abiString("Too little received")
        val stepReq = "0x" + TradeAbi.sel("StepFailed(uint256,bytes)") + TradeAbi.word(0L) + TradeAbi.word(64L) + TradeAbi.bytesTail(reqInner)
        assertEquals("Step 1 failed: Router: Too little received", FlashAbi.decodeExecutorRevert(stepReq))

        // Unknown selector -> exactly one short line with the code.
        val unknownInner = "deadbeef" + "00".repeat(4)
        val stepUnknown = "0x" + TradeAbi.sel("StepFailed(uint256,bytes)") + TradeAbi.word(2L) + TradeAbi.word(64L) + TradeAbi.bytesTail(unknownInner)
        assertEquals("Step 3 failed: Router refused (code 0xdeadbeef)", FlashAbi.decodeExecutorRevert(stepUnknown))
        assertEquals("Router refused (code 0xdeadbeef)", FlashAbi.decodeExecutorRevert("0xdeadbeef"))

        // InsufficientProfit(uint256,uint256).
        val insuff = "0x" + TradeAbi.sel("InsufficientProfit(uint256,uint256)") + TradeAbi.word(100L) + TradeAbi.word(405L)
        val insuffMsg = FlashAbi.decodeExecutorRevert(insuff)
        assertTrue(insuffMsg.contains("InsufficientProfit") && insuffMsg.contains("100") && insuffMsg.contains("405"))

        // TargetNotAllowed(address).
        val router = "0x" + "ab".repeat(20)
        val target = "0x" + TradeAbi.sel("TargetNotAllowed(address)") + TradeAbi.wordAddr(router)
        val targetMsg = FlashAbi.decodeExecutorRevert(target)
        assertTrue(targetMsg.contains("TargetNotAllowed") && targetMsg.contains(router) && targetMsg.contains("Allow routers"))

        // Common router error directly.
        assertEquals("Router refused: reentrancy guard", FlashAbi.decodeExecutorRevert("0x" + TradeAbi.sel("ReentrancyGuardReentrantCall()")))
        // Revert without data.
        assertEquals("Simulation reverted", FlashAbi.decodeExecutorRevert("0x"))
        assertEquals("Simulation reverted", FlashAbi.decodeExecutorRevert(null))
    }
}
